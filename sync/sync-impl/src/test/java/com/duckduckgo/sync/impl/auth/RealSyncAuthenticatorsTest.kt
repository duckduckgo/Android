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

package com.duckduckgo.sync.impl.auth

import com.duckduckgo.autofill.api.IN_APP_AUTOFILL_AUTH_SCOPE_ID
import com.duckduckgo.autofill.api.PASSWORDS_AUTH_SCOPE_ID
import com.duckduckgo.deviceauth.api.AuthScope
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Event
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.FailureReason
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Request
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Response
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.VerifyText
import com.duckduckgo.deviceauth.test.FakeDeviceAuthenticator
import com.duckduckgo.deviceauth.test.FakeDeviceSecurity
import com.duckduckgo.sync.api.SYNC_AUTH_SCOPE_ID
import com.duckduckgo.sync.impl.R
import com.duckduckgo.sync.impl.pixels.SyncPixels
import com.duckduckgo.sync.impl.pixels.SyncPixels.AuthenticationResult
import com.duckduckgo.sync.impl.pixels.SyncPixels.AuthenticationSource
import com.duckduckgo.sync.impl.wideevents.SyncSetupWideEvent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

class RealSyncAuthenticatorsTest {
    private val ownerScope = TestScope()
    private val deviceSecurity = FakeDeviceSecurity()
    private val syncPixels = mock<SyncPixels>()
    private val syncSetupWideEvent = mock<SyncSetupWideEvent>()

    private val testee = RealSyncAuthenticators(
        deviceSecurity = deviceSecurity,
        syncPixels = syncPixels,
        syncSetupWideEvent = syncSetupWideEvent,
    )
    private val syncAuthenticator = testee.newAuthenticator(ownerScope)
    private val authenticator = deviceSecurity.authenticators.single()

    @Test
    fun `new authenticators authenticate in the sync scope`() {
        assertEquals(SyncAuthScope, authenticator.authScope)
    }

    @Test
    fun `when the owner scope ends then authenticating is canceled`() = runTest {
        ownerScope.cancel()

        val result = runCatching { syncAuthenticator.authenticate(AuthenticationSource.THIS_DEVICE) }

        assertTrue(result.exceptionOrNull() is CancellationException)
    }

    @Test
    fun `sync reuses its own, Passwords and in-app autofill verifications for 15 seconds and never after background or restart`() {
        val expected = AuthScope.Configuration(
            scope = AuthScope(SYNC_AUTH_SCOPE_ID),
            trustedScopes = mapOf(
                AuthScope(PASSWORDS_AUTH_SCOPE_ID) to 15.seconds,
                AuthScope(IN_APP_AUTOFILL_AUTH_SCOPE_ID) to 15.seconds,
            ),
            maxAge = 15.seconds,
            maxAgeWhileHeld = 15.seconds,
            maxAgeAfterBackground = Duration.ZERO,
            maxAgeAfterRestart = Duration.ZERO,
        )

        assertEquals(expected, SyncAuthScopeConfigurationPlugin().configuration)
    }

    @Test
    fun `by default asks to unlock sync and offers to set up a screen lock`() = runTest {
        syncAuthenticator.authenticate(AuthenticationSource.THIS_DEVICE)

        val request = authenticator.calls.single().request
        assertEquals(VerifyText(R.string.sync_biometric_prompt_title, R.string.sync_auth_text_for_access), request.verifyText)
        assertEquals(R.string.sync_simplified_settings_require_passcode_dialog_title, request.enrollText?.title)
        assertEquals(R.string.sync_simplified_settings_require_passcode_dialog_body, request.enrollText?.message)
        assertEquals(R.string.sync_simplified_settings_require_passcode_dialog_primary_button, request.enrollText?.cta)
    }

    @Test
    fun `when user verifies then fire succeeded pixel`() = runTest {
        assertPixel(Response.Allowed.UserVerified, AuthenticationResult.SUCCEEDED)
    }

    @Test
    fun `when user dismisses verification then fire cancelled pixel`() = runTest {
        assertPixel(Response.Canceled.ByUser, AuthenticationResult.CANCELLED)
    }

    @Test
    fun `when verification fails then fire failed pixel`() = runTest {
        assertPixel(Response.Failed(FailureReason.HwUnavailable, "error"), AuthenticationResult.FAILED)
    }

    @Test
    fun `when device locks during verification then fire failed pixel`() = runTest {
        assertPixel(Response.Canceled.ByLifecycle, AuthenticationResult.FAILED)
    }

    @Test
    fun `when device has no screen lock then fire unconfigured pixel`() = runTest {
        assertPixel(Response.NotEnrolled, AuthenticationResult.UNCONFIGURED)
    }

    @Test
    fun `when an earlier verification is reused then do not fire pixel`() = runTest {
        authenticator.response = Response.Allowed.VerificationReused

        syncAuthenticator.authenticate(AuthenticationSource.SETTINGS_NOT_SYNCED)

        verifyNoInteractions(syncPixels)
    }

    @Test
    fun `when authentication is suppressed then do not fire pixel`() = runTest {
        authenticator.response = Response.Allowed.AuthenticationSuppressed

        syncAuthenticator.authenticate(AuthenticationSource.SETTINGS_NOT_SYNCED)

        verifyNoInteractions(syncPixels)
    }

    @Test
    fun `when auth is not required for build then do not fire pixel`() = runTest {
        authenticator.response = Response.Allowed.NotRequiredForBuild

        syncAuthenticator.authenticate(AuthenticationSource.SETTINGS_NOT_SYNCED)

        verifyNoInteractions(syncPixels)
    }

    @Test
    fun `when authenticating then fire pixel with given source`() = runTest {
        AuthenticationSource.entries.forEach { source ->
            syncAuthenticator.authenticate(source)

            verify(syncPixels).fireSetupAuthenticationResult(AuthenticationResult.SUCCEEDED, source)
        }
    }

    @Test
    fun `when authenticating then return authenticator response`() = runTest {
        val expected = Response.Failed(FailureReason.HwUnavailable, "error")
        authenticator.response = expected

        val response = syncAuthenticator.authenticate(AuthenticationSource.SETTINGS_NOT_SYNCED)

        assertSame(expected, response)
    }

    @Test
    fun `when authenticating then forward request and events`() = runTest {
        val request = Request(VerifyText(1, 2))
        authenticator.events = listOf(Event.VerificationShown)
        val events = mutableListOf<Event>()

        syncAuthenticator.authenticate(AuthenticationSource.SETTINGS_NOT_SYNCED, request, onEvent = { events += it })

        assertEquals(listOf(FakeDeviceAuthenticator.Call(request, required = false)), authenticator.calls)
        assertEquals(listOf(Event.VerificationShown), events)
    }

    @Test
    fun `when a new verification is required then forward it as required and report the outcome`() = runTest {
        authenticator.events = listOf(Event.VerificationShown)

        val response = syncAuthenticator.requireAuthentication(AuthenticationSource.DEEP_LINK)

        assertEquals(Response.Allowed.UserVerified, response)
        assertEquals(listOf(FakeDeviceAuthenticator.Call(SyncAuthRequest, required = true)), authenticator.calls)
        verify(syncPixels).fireSetupAuthenticationResult(AuthenticationResult.SUCCEEDED, AuthenticationSource.DEEP_LINK)
        verify(syncSetupWideEvent).onUnifiedDeviceAuthShown()
        verify(syncSetupWideEvent).onUnifiedDeviceAuthFinished(Response.Allowed.UserVerified)
    }

    @Test
    fun `when verification prompt is shown then record device auth step`() = runTest {
        authenticator.events = listOf(Event.VerificationShown)

        syncAuthenticator.authenticate(AuthenticationSource.THIS_DEVICE)

        verify(syncSetupWideEvent).onUnifiedDeviceAuthShown()
    }

    @Test
    fun `when enrollment prompt is shown then do not record device auth step`() = runTest {
        authenticator.events = listOf(Event.EnrollmentNeeded, Event.EnrollmentShown, Event.EnrollmentSettingsRequested)
        authenticator.response = Response.NotEnrolled

        syncAuthenticator.authenticate(AuthenticationSource.THIS_DEVICE)

        verify(syncSetupWideEvent, never()).onUnifiedDeviceAuthShown()
    }

    @Test
    fun `reports every authentication response to the setup event`() = runTest {
        val responses = listOf(
            Response.Allowed.UserVerified,
            Response.Allowed.VerificationReused,
            Response.Allowed.NotRequiredForBuild,
            Response.Allowed.AuthenticationSuppressed,
            Response.Canceled.ByUser,
            Response.Canceled.ByLifecycle,
            Response.NotEnrolled,
            Response.Failed(FailureReason.Lockout, "error"),
        )

        responses.forEach { response ->
            authenticator.response = response
            syncAuthenticator.authenticate(AuthenticationSource.THIS_DEVICE)
            verify(syncSetupWideEvent).onUnifiedDeviceAuthFinished(response)
        }
    }

    private suspend fun assertPixel(response: Response, expected: AuthenticationResult) {
        authenticator.response = response

        syncAuthenticator.authenticate(AuthenticationSource.SETTINGS_NOT_SYNCED)

        verify(syncPixels).fireSetupAuthenticationResult(expected, AuthenticationSource.SETTINGS_NOT_SYNCED)
    }
}
