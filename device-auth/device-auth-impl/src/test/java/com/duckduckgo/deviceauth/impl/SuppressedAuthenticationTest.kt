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

import com.duckduckgo.deviceauth.api.AuthScope
import com.duckduckgo.deviceauth.api.DeviceAuthenticator
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.EnrollText
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Response.Allowed
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Response.Canceled
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.TestTimeSource

class SuppressedAuthenticationTest {
    private val clock = TestTimeSource()
    private val checker = FakeDeviceAuthChecker()
    private val deviceSecurity = newDeviceSecurity(clock, checker)

    @Test
    fun `authenticate is suppressed without a prompt`() = runTest {
        val authenticator = newAuthenticator(passwordsScope)
        authenticator.suppressAuthentication(3.minutes)

        assertEquals(Allowed.AuthenticationSuppressed, authenticator.authenticate(request))
        assertNull(authenticator.shownPrompt())
    }

    @Test
    fun `requireAuthentication still prompts while suppressed and returns the user's answer`() = runTest {
        val authenticator = newAuthenticator(passwordsScope)
        authenticator.suppressAuthentication(3.minutes)

        verify(authenticator, force = true)
        val canceled = async { authenticator.requireAuthentication(request) }
        authenticator.verifyPrompt().onCanceled()
        assertEquals(Canceled.ByUser, canceled.await())
    }

    @Test
    fun `requireAuthentication prompt showing when suppression starts stays`() = runTest {
        val authenticator = newAuthenticator(passwordsScope)
        val attempt = async { authenticator.requireAuthentication(request) }
        val prompt = authenticator.verifyPrompt()

        authenticator.suppressAuthentication(3.minutes)
        runCurrent()

        assertEquals(prompt, authenticator.shownPrompt())
        prompt.onVerified()
        assertEquals(Allowed.UserVerified, attempt.await())
    }

    @Test
    fun `another authenticator of the same scope still prompts`() = runTest {
        val other = newAuthenticator(passwordsScope)
        newAuthenticator(passwordsScope).suppressAuthentication(3.minutes)

        verify(other)
        verify(other, force = true)
    }

    @Test
    fun `another authenticator's prompt in the same scope stays when suppression starts`() = runTest {
        val other = newAuthenticator(passwordsScope)
        val attempt = async { other.authenticate(request) }
        val prompt = other.verifyPrompt()

        newAuthenticator(passwordsScope).suppressAuthentication(3.minutes)
        runCurrent()

        assertEquals(prompt, other.shownPrompt())
        prompt.onVerified()
        assertEquals(Allowed.UserVerified, attempt.await())
    }

    @Test
    fun `suppression does not cover other scopes`() = runTest {
        val sync = newAuthenticator(syncScope)
        newAuthenticator(passwordsScope).suppressAuthentication(3.minutes)

        verify(sync)
    }

    @Test
    fun `device without a screen lock gets no enrollment prompt while suppressed`() = runTest {
        checker.enrolled = false
        val authenticator = newAuthenticator(passwordsScope)
        authenticator.suppressAuthentication(3.minutes)

        assertEquals(Allowed.AuthenticationSuppressed, authenticator.authenticate(request.copy(enrollText = EnrollText(3, 4, 5))))
        assertNull(authenticator.shownPrompt())
    }

    @Test
    fun `suppressed calls leave nothing to reuse after the suppression ends`() = runTest {
        val authenticator = newAuthenticator(passwordsScope)
        val suppression = authenticator.suppressAuthentication(3.minutes)
        authenticator.authenticate(request)
        suppression.end()

        verify(newAuthenticator(passwordsScope))
    }

    @Test
    fun `suppression ends after its max duration`() = runTest {
        val authenticator = newAuthenticator(passwordsScope)
        authenticator.suppressAuthentication(3.minutes)

        clock += 3.minutes - 1.nanoseconds
        assertEquals(Allowed.AuthenticationSuppressed, authenticator.authenticate(request))

        clock += 1.nanoseconds
        verify(authenticator)
    }

    @Test
    fun `device lock ends every suppression`() = runTest {
        val deviceLock = FakeDeviceLockEvents()
        val deviceSecurity = newDeviceSecurity(clock, checker, deviceLockEvents = deviceLock)
        val passwords = deviceSecurity.newAuthenticator(passwordsScope, backgroundScope)
        val sync = deviceSecurity.newAuthenticator(syncScope, backgroundScope)
        passwords.suppressAuthentication(30.minutes)
        sync.suppressAuthentication(30.minutes)

        deviceLock.lock()

        verify(sync)
        verify(passwords)
    }

    @Test
    fun `going to the background does not end a suppression`() = runTest {
        val authenticator = newAuthenticator(passwordsScope)
        authenticator.suppressAuthentication(30.minutes)

        deviceSecurity.onAppBackgrounded()
        clock += 10.minutes

        assertEquals(Allowed.AuthenticationSuppressed, authenticator.authenticate(request))
    }

    @Test
    fun `ending a suppression again does nothing`() = runTest {
        val authenticator = newAuthenticator(passwordsScope)
        val ended = authenticator.suppressAuthentication(3.minutes)
        authenticator.suppressAuthentication(3.minutes)

        ended.end()
        ended.end()

        assertEquals(Allowed.AuthenticationSuppressed, authenticator.authenticate(request))
    }

    @Test
    fun `overlapping suppressions each end only through their own token`() = runTest {
        val authenticator = newAuthenticator(passwordsScope)
        val first = authenticator.suppressAuthentication(3.minutes)
        val second = authenticator.suppressAuthentication(3.minutes)

        first.end()
        assertEquals(Allowed.AuthenticationSuppressed, authenticator.authenticate(request))

        second.end()
        verify(authenticator)
    }

    @Test
    fun `overlapping suppression outlives an earlier one that expires`() = runTest {
        val authenticator = newAuthenticator(passwordsScope)
        authenticator.suppressAuthentication(1.minutes)
        val longer = authenticator.suppressAuthentication(3.minutes)

        clock += 2.minutes
        assertEquals(Allowed.AuthenticationSuppressed, authenticator.authenticate(request))

        longer.end()
        verify(authenticator)
    }

    @Test
    fun `prompt showing when suppression starts is dismissed and the call is suppressed`() = runTest {
        val authenticator = newAuthenticator(passwordsScope)
        val attempt = async { authenticator.authenticate(request) }
        val prompt = authenticator.verifyPrompt()

        val suppression = authenticator.suppressAuthentication(3.minutes)

        assertEquals(Allowed.AuthenticationSuppressed, attempt.await())
        assertNull(authenticator.shownPrompt())
        prompt.onVerified()
        suppression.end()
        verify(authenticator)
    }

    @Test
    fun `call waiting behind another scope's prompt is suppressed without waiting`() = runTest {
        val sync = newAuthenticator(syncScope)
        val passwords = newAuthenticator(passwordsScope)
        val syncAttempt = async { sync.authenticate(request) }
        val syncPrompt = sync.verifyPrompt()
        val waiting = async { passwords.authenticate(request) }
        runCurrent()

        passwords.suppressAuthentication(3.minutes)

        assertEquals(Allowed.AuthenticationSuppressed, waiting.await())
        syncPrompt.onVerified()
        assertEquals(Allowed.UserVerified, syncAttempt.await())
    }

    @Test
    fun `call waiting behind its own required prompt is suppressed and the required prompt stays`() = runTest {
        val authenticator = newAuthenticator(passwordsScope)
        val required = async { authenticator.requireAuthentication(request) }
        val requiredPrompt = authenticator.verifyPrompt()
        val waiting = async { authenticator.authenticate(request) }
        runCurrent()

        authenticator.suppressAuthentication(3.minutes)

        assertEquals(Allowed.AuthenticationSuppressed, waiting.await())
        assertEquals(requiredPrompt, authenticator.shownPrompt())
        requiredPrompt.onVerified()
        assertEquals(Allowed.UserVerified, required.await())
    }

    @Test
    fun `suppression ends with the owner scope`() = runTest {
        val owner = Job()
        val authenticator = deviceSecurity.newAuthenticator(passwordsScope, CoroutineScope(backgroundScope.coroutineContext + owner))
        authenticator.suppressAuthentication(3.minutes)

        owner.cancel()

        assertTrue(runCatching { authenticator.authenticate(request) }.exceptionOrNull() is CancellationException)
        verify(newAuthenticator(passwordsScope))
    }

    @Test
    fun `suppression started after the owner scope ended has already ended`() = runTest {
        val owner = Job()
        val authenticator = deviceSecurity.newAuthenticator(passwordsScope, CoroutineScope(backgroundScope.coroutineContext + owner))
        owner.cancel()

        val suppression = authenticator.suppressAuthentication(3.minutes)
        suppression.end()

        verify(newAuthenticator(passwordsScope))
    }

    @Test
    fun `suppression after the owner scope ended still rejects a max duration that is not positive`() = runTest {
        val owner = Job()
        val authenticator = deviceSecurity.newAuthenticator(passwordsScope, CoroutineScope(backgroundScope.coroutineContext + owner))
        owner.cancel()

        assertTrue(runCatching { authenticator.suppressAuthentication(Duration.ZERO) }.exceptionOrNull() is IllegalArgumentException)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `suppression without a positive max duration is rejected`() = runTest {
        newAuthenticator(passwordsScope).suppressAuthentication(Duration.ZERO)
    }

    @Test
    fun `build without the requirement keeps returning not required`() = runTest {
        val authenticator = newDeviceSecurity(clock, isAuthRequired = false).newAuthenticator(passwordsScope, backgroundScope)
        authenticator.suppressAuthentication(3.minutes)

        assertEquals(Allowed.NotRequiredForBuild, authenticator.authenticate(request))
    }

    private fun TestScope.newAuthenticator(scope: AuthScope): DeviceAuthenticator = deviceSecurity.newAuthenticator(scope, backgroundScope)

    private fun DeviceAuthenticator.shownPrompt(): Prompt? = (this as RealDeviceAuthenticator).prompt.value
}
