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

package com.duckduckgo.deviceauth.impl

import androidx.biometric.BiometricPrompt
import com.duckduckgo.deviceauth.api.AuthScope
import com.duckduckgo.deviceauth.api.DeviceAuthenticator
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.EnrollText
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Event
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.FailureReason
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Response
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Response.Allowed
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Response.Canceled
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.TestTimeSource

class PromptTest {
    private val clock = TestTimeSource()
    private val checker = FakeDeviceAuthChecker()
    private val deviceLock = FakeDeviceLockEvents()
    private val deviceSecurity = newDeviceSecurity(clock, checker, deviceLockEvents = deviceLock)

    @Test
    fun `canceled prompt returns canceled by user`() = runTest {
        val authenticator = newAuthenticator(passwordsScope)
        val attempt = async { authenticator.authenticate(request) }
        authenticator.verifyPrompt().onCanceled()

        assertEquals(Canceled.ByUser, attempt.await())
    }

    @Test
    fun `user cancellation maps to user canceled`() {
        assertEquals(AuthResult.UserCanceled, biometricErrorResult(BiometricPrompt.ERROR_USER_CANCELED, "Canceled"))
    }

    @Test
    fun `every biometric error maps to its failure reason`() {
        val failures = mapOf(
            BiometricPrompt.ERROR_NEGATIVE_BUTTON to FailureReason.NegativeButton,
            BiometricPrompt.ERROR_CANCELED to FailureReason.SystemCanceled,
            BiometricPrompt.ERROR_LOCKOUT to FailureReason.Lockout,
            BiometricPrompt.ERROR_LOCKOUT_PERMANENT to FailureReason.LockoutPermanent,
            BiometricPrompt.ERROR_NO_BIOMETRICS to FailureReason.NoBiometrics,
            BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL to FailureReason.NoDeviceCredential,
            BiometricPrompt.ERROR_HW_UNAVAILABLE to FailureReason.HwUnavailable,
            BiometricPrompt.ERROR_HW_NOT_PRESENT to FailureReason.HwNotPresent,
            BiometricPrompt.ERROR_UNABLE_TO_PROCESS to FailureReason.UnableToProcess,
            BiometricPrompt.ERROR_TIMEOUT to FailureReason.Timeout,
            BiometricPrompt.ERROR_NO_SPACE to FailureReason.NoSpace,
            BiometricPrompt.ERROR_VENDOR to FailureReason.Vendor,
            BiometricPrompt.ERROR_SECURITY_UPDATE_REQUIRED to FailureReason.SecurityUpdateRequired,
            Int.MAX_VALUE to FailureReason.Other,
        )

        assertEquals(FailureReason.entries.toSet(), failures.values.toSet())
        for ((errorCode, reason) in failures) {
            assertEquals(AuthResult.Error(reason, "message"), biometricErrorResult(errorCode, "message"))
        }
    }

    @Test
    fun `prompt error returns its reason and message`() = runTest {
        val failures = listOf(
            BiometricPrompt.ERROR_NEGATIVE_BUTTON to FailureReason.NegativeButton,
            BiometricPrompt.ERROR_CANCELED to FailureReason.SystemCanceled,
            BiometricPrompt.ERROR_LOCKOUT to FailureReason.Lockout,
            Int.MAX_VALUE to FailureReason.Other,
        )
        val authenticator = newAuthenticator(passwordsScope)

        for ((errorCode, reason) in failures) {
            val attempt = async { authenticator.authenticate(request) }
            val error = biometricErrorResult(errorCode, "error $errorCode") as AuthResult.Error
            authenticator.verifyPrompt().onError(error.reason, error.message)

            assertEquals(Response.Failed(reason, "error $errorCode"), attempt.await())
        }
    }

    @Test
    fun `verification shown is sent once per prompt`() = runTest {
        val authenticator = newAuthenticator(passwordsScope)
        val events = mutableListOf<Event>()
        val attempt = async { authenticator.authenticate(request, events::add) }
        val prompt = authenticator.verifyPrompt()

        prompt.onShown()
        prompt.onShown()

        assertEquals(listOf(Event.VerificationShown), events)
        prompt.onVerified()
        assertEquals(Allowed.UserVerified, attempt.await())
    }

    @Test
    fun `background during the prompt does not cancel it`() = runTest {
        val authenticator = newAuthenticator(passwordsScope)
        val attempt = async { authenticator.authenticate(request) }
        val prompt = authenticator.verifyPrompt()
        deviceSecurity.onAppBackgrounded()
        prompt.onVerified()

        assertEquals(Allowed.UserVerified, attempt.await())
        assertEquals(Allowed.VerificationReused, authenticator.authenticate(request))
    }

    @Test
    fun `device lock during the prompt cancels it`() = runTest {
        val authenticator = newAuthenticator(passwordsScope)
        val attempt = async { authenticator.authenticate(request) }
        val prompt = authenticator.verifyPrompt()
        deviceLock.lock()
        prompt.onVerified()

        assertEquals(Canceled.ByLifecycle, attempt.await())
    }

    @Test
    fun `background between the prompt result and recording it cancels the verification`() = runTest {
        val authenticator = newAuthenticator(passwordsScope)
        val attempt = async { authenticator.authenticate(request) }
        authenticator.verifyPrompt().onVerified()
        deviceSecurity.onAppBackgrounded()

        assertEquals(Canceled.ByLifecycle, attempt.await())
        verify(authenticator)
    }

    @Test
    fun `owner cancellation cancels the prompt and ignores a late result`() = runTest {
        val owner = Job()
        val authenticator = deviceSecurity.newAuthenticator(passwordsScope, CoroutineScope(backgroundScope.coroutineContext + owner))
        val attempt = async { authenticator.authenticate(request) }
        val prompt = authenticator.verifyPrompt()
        owner.cancel()
        attempt.join()
        prompt.onVerified()

        assertTrue(attempt.isCancelled)
        verify(newAuthenticator(passwordsScope))
    }

    @Test
    fun `device without a screen lock is not enrolled`() = runTest {
        checker.enrolled = false

        assertEquals(Response.NotEnrolled, newAuthenticator(passwordsScope).authenticate(request))
    }

    @Test
    fun `enrollment prompt sends its events and returns not enrolled when closed`() = runTest {
        checker.enrolled = false
        val authenticator = newAuthenticator(passwordsScope)
        val events = mutableListOf<Event>()
        val attempt = async { authenticator.authenticate(request.copy(enrollText = EnrollText(3, 4, 5)), events::add) }
        val prompt = authenticator.enrollPrompt()

        prompt.onShown()
        assertEquals(listOf(Event.EnrollmentNeeded, Event.EnrollmentShown), events)
        prompt.onSettingsRequested()
        assertEquals(listOf(Event.EnrollmentNeeded, Event.EnrollmentShown, Event.EnrollmentSettingsRequested), events)
        prompt.onClosed()

        assertEquals(Response.NotEnrolled, attempt.await())
        checker.enrolled = true
        verify(authenticator)
    }

    private fun TestScope.newAuthenticator(scope: AuthScope): DeviceAuthenticator = deviceSecurity.newAuthenticator(scope, backgroundScope)
}
