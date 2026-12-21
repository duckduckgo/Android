/*
 * Copyright (c) 2026 DuckDuckGo
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.duckduckgo.autofill.impl.deviceauth

import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.autofill.impl.pixel.AutofillPixelNames.AUTOFILL_DEVICE_AUTH_ERROR_HARDWARE_UNAVAILABLE
import com.duckduckgo.deviceauth.api.AuthScope
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.FailureReason
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Response
import com.duckduckgo.deviceauth.test.FakeDeviceSecurity
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class RealAutofillAuthenticatorsTest {

    private val deviceSecurity = FakeDeviceSecurity()
    private val pixel: Pixel = mock()
    private val appBuildConfig: AppBuildConfig = mock {
        whenever(it.manufacturer).thenReturn("Acme")
        whenever(it.model).thenReturn("Phone 1")
    }
    private val testee = RealAutofillAuthenticators(deviceSecurity, pixel, appBuildConfig)

    @Test
    fun whenPasswordsAuthenticatorCreatedThenItAuthenticatesInThePasswordsScope() = runTest {
        newPasswordsAuthenticator()

        assertEquals(AuthScope("passwords"), deviceSecurity.authenticators.single().authScope)
    }

    @Test
    fun whenInAppAutofillAuthenticatorCreatedThenItAuthenticatesInTheInAppAutofillScope() = runTest {
        testee.newInAppAutofillAuthenticator(backgroundScope)

        assertEquals(AuthScope("in-app-autofill"), deviceSecurity.authenticators.single().authScope)
    }

    @Test
    fun whenPasswordsConfigurationReadThenVerificationReusedFor15SecondsOpenOrNotAndNeverAfterBackgroundOrRestart() {
        assertEquals(
            AuthScope.Configuration(AuthScope("passwords"), maxAge = 15.seconds, maxAgeWhileHeld = 15.seconds),
            PasswordsAuthScopeConfigurationPlugin().configuration,
        )
    }

    @Test
    fun whenInAppAutofillConfigurationReadThenVerificationReusedFor15SecondsAndNeverAfterBackgroundOrRestart() {
        assertEquals(
            AuthScope.Configuration(AuthScope("in-app-autofill"), maxAge = 15.seconds, maxAgeWhileHeld = 15.seconds),
            InAppAutofillAuthScopeConfigurationPlugin().configuration,
        )
    }

    @Test
    fun whenProviderAuthenticatorCreatedThenItAuthenticatesInTheExternalAutofillScope() = runTest {
        testee.newProviderAuthenticator(backgroundScope)

        assertEquals(AuthScope("external-autofill"), deviceSecurity.authenticators.single().authScope)
    }

    @Test
    fun whenExternalAutofillConfigurationReadThenVerificationReusedFor3MinutesEvenAfterBackgroundOrRestart() {
        assertEquals(
            AuthScope.Configuration(
                AuthScope("external-autofill"),
                maxAge = 3.minutes,
                maxAgeAfterBackground = 3.minutes,
                maxAgeAfterRestart = 3.minutes,
            ),
            ExternalAutofillAuthScopeConfigurationPlugin().configuration,
        )
    }

    @Test
    fun whenProviderAuthenticateFailsBecauseHardwareIsMissingThenHardwareUnavailablePixelSent() = runTest {
        val authenticator = testee.newProviderAuthenticator(backgroundScope)
        deviceSecurity.authenticators.single().response = Response.Failed(FailureReason.HwNotPresent, "error")

        authenticator.authenticate(PASSWORDS_ACCESS_REQUEST)

        verify(pixel).fire(
            AUTOFILL_DEVICE_AUTH_ERROR_HARDWARE_UNAVAILABLE,
            mapOf("manufacturer" to "Acme", "model" to "Phone 1"),
            emptyMap(),
            PixelType.Unique(),
        )
    }

    @Test
    fun whenAuthenticateFailsBecauseHardwareIsMissingThenHardwareUnavailablePixelSentAsUnique() = runTest {
        val authenticator = newPasswordsAuthenticator()
        val missingHardware = Response.Failed(FailureReason.HwNotPresent, "error")
        deviceSecurity.authenticators.single().response = missingHardware

        assertEquals(missingHardware, authenticator.authenticate(PASSWORDS_ACCESS_REQUEST))

        verify(pixel).fire(
            AUTOFILL_DEVICE_AUTH_ERROR_HARDWARE_UNAVAILABLE,
            mapOf("manufacturer" to "Acme", "model" to "Phone 1"),
            emptyMap(),
            PixelType.Unique(),
        )
    }

    @Test
    fun whenRequireAuthenticationFailsBecauseHardwareIsMissingThenHardwareUnavailablePixelSent() = runTest {
        val authenticator = newPasswordsAuthenticator()
        deviceSecurity.authenticators.single().response = Response.Failed(FailureReason.HwNotPresent, "error")

        authenticator.requireAuthentication(DELETE_ALL_PASSWORDS_REQUEST)

        verify(pixel).fire(
            AUTOFILL_DEVICE_AUTH_ERROR_HARDWARE_UNAVAILABLE,
            mapOf("manufacturer" to "Acme", "model" to "Phone 1"),
            emptyMap(),
            PixelType.Unique(),
        )
    }

    @Test
    fun whenAuthenticateFailsForAnotherReasonThenNoPixelSent() = runTest {
        val authenticator = newPasswordsAuthenticator()
        deviceSecurity.authenticators.single().response = Response.Failed(FailureReason.HwUnavailable, "error")

        authenticator.authenticate(PASSWORDS_ACCESS_REQUEST)

        verify(pixel, never()).fire(any<Pixel.PixelName>(), any(), any(), any())
    }

    @Test
    fun whenSuppressedThenAuthenticateIsSuppressedThroughTheDecorator() = runTest {
        val authenticator = newPasswordsAuthenticator()

        authenticator.suppressAuthentication(3.minutes)

        assertEquals(Response.Allowed.AuthenticationSuppressed, authenticator.authenticate(PASSWORDS_ACCESS_REQUEST))
    }

    private fun TestScope.newPasswordsAuthenticator() = testee.newPasswordsAuthenticator(backgroundScope)
}
