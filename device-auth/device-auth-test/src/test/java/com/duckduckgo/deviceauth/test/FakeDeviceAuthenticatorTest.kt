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

package com.duckduckgo.deviceauth.test

import com.duckduckgo.deviceauth.api.AuthScope
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Event
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.FailureReason
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Request
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Response
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.VerifyText
import com.duckduckgo.deviceauth.test.FakeDeviceAuthenticator.Call
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

class FakeDeviceAuthenticatorTest {
    private val request = Request(VerifyText(1, 2))
    private val passwordsScope = AuthScope("passwords")

    @Test
    fun `calls answer with the scripted response, replay events and are recorded`() = runTest {
        val authenticator = newAuthenticator()
        authenticator.response = Response.Canceled.ByUser
        authenticator.events = listOf(Event.VerificationShown)
        val received = mutableListOf<Event>()

        assertEquals(Response.Canceled.ByUser, authenticator.authenticate(request, received::add))
        assertEquals(Response.Canceled.ByUser, authenticator.requireAuthentication(request, received::add))

        assertEquals(listOf(Call(request, required = false), Call(request, required = true)), authenticator.calls)
        assertEquals(listOf(Event.VerificationShown, Event.VerificationShown), received)
    }

    @Test
    fun `held call answers with the response set before it is released`() = runTest {
        val authenticator = newAuthenticator()
        authenticator.holdResponse()
        val attempt = async { authenticator.authenticate(request) }
        runCurrent()
        assertFalse(attempt.isCompleted)

        authenticator.response = Response.NotEnrolled
        authenticator.releaseResponse()

        assertEquals(Response.NotEnrolled, attempt.await())
    }

    @Test
    fun `ending the owner scope cancels held calls and later ones`() = runTest {
        val owner = Job()
        val authenticator = FakeDeviceAuthenticator(passwordsScope, CoroutineScope(backgroundScope.coroutineContext + owner))
        authenticator.holdResponse()
        val attempt = async { runCatching { authenticator.requireAuthentication(request) } }
        runCurrent()

        owner.cancel()

        assertTrue(attempt.await().exceptionOrNull() is CancellationException)
        assertTrue(runCatching { authenticator.authenticate(request) }.exceptionOrNull() is CancellationException)
    }

    @Test
    fun `suppressed authenticate returns suppressed without recording while requireAuthentication still answers`() = runTest {
        val authenticator = newAuthenticator()
        authenticator.suppressAuthentication(3.minutes)

        assertEquals(Response.Allowed.AuthenticationSuppressed, authenticator.authenticate(request))
        assertEquals(Response.Allowed.UserVerified, authenticator.requireAuthentication(request))
        assertEquals(listOf(Call(request, required = true)), authenticator.calls)
    }

    @Test
    fun `held authenticate returns suppressed when a suppression starts and held requireAuthentication keeps waiting`() = runTest {
        val authenticator = newAuthenticator()
        authenticator.holdResponse()
        val held = async { authenticator.authenticate(request) }
        val required = async { authenticator.requireAuthentication(request) }
        runCurrent()

        authenticator.suppressAuthentication(3.minutes)

        assertEquals(Response.Allowed.AuthenticationSuppressed, held.await())
        runCurrent()
        assertFalse(required.isCompleted)
        authenticator.releaseResponse()
        assertEquals(Response.Allowed.UserVerified, required.await())
    }

    @Test
    fun `overlapping suppressions each end only through their own token`() = runTest {
        val authenticator = newAuthenticator()
        val first = authenticator.suppressAuthentication(3.minutes)
        val second = authenticator.suppressAuthentication(3.minutes)

        first.end()
        first.end()
        assertTrue(authenticator.isSuppressed)

        second.end()
        assertFalse(authenticator.isSuppressed)
        assertEquals(Response.Allowed.UserVerified, authenticator.authenticate(request))
    }

    @Test
    fun `suppression ends after its max duration`() = runTest {
        val authenticator = newAuthenticator()
        authenticator.suppressAuthentication(3.minutes)

        advanceTimeBy(3.minutes - 1.milliseconds)
        assertTrue(authenticator.isSuppressed)
        advanceTimeBy(1.milliseconds)
        runCurrent()

        assertFalse(authenticator.isSuppressed)
    }

    @Test
    fun `suppression ends with the owner scope`() = runTest {
        val owner = Job()
        val authenticator = FakeDeviceAuthenticator(passwordsScope, CoroutineScope(backgroundScope.coroutineContext + owner))
        authenticator.suppressAuthentication(3.minutes)

        owner.cancel()
        runCurrent()

        assertFalse(authenticator.isSuppressed)
    }

    @Test
    fun `suppression started after the owner scope ended has already ended`() = runTest {
        val owner = Job()
        val authenticator = FakeDeviceAuthenticator(passwordsScope, CoroutineScope(backgroundScope.coroutineContext + owner))
        owner.cancel()

        authenticator.suppressAuthentication(3.minutes)

        assertFalse(authenticator.isSuppressed)
    }

    @Test
    fun `suppression applies only to its own authenticator`() = runTest {
        val deviceSecurity = FakeDeviceSecurity()
        val suppressed = deviceSecurity.newAuthenticator(passwordsScope, backgroundScope)
        val other = deviceSecurity.newAuthenticator(passwordsScope, backgroundScope)

        suppressed.suppressAuthentication(3.minutes)

        assertEquals(Response.Allowed.UserVerified, other.authenticate(request))
        assertEquals(listOf(suppressed, other), deviceSecurity.authenticators)
    }

    @Test
    fun `canceled answer ends the suppressions of every authenticator of the device security`() = runTest {
        val deviceSecurity = FakeDeviceSecurity()
        val suppressed = deviceSecurity.newAuthenticator(passwordsScope, backgroundScope)
        val canceled = deviceSecurity.newAuthenticator(AuthScope("sync"), backgroundScope)
        suppressed.suppressAuthentication(3.minutes)
        canceled.response = Response.Canceled.ByUser

        assertEquals(Response.Canceled.ByUser, canceled.authenticate(request))

        assertFalse(suppressed.isSuppressed)
    }

    @Test
    fun `failed answer ends the suppressions of its own authenticator`() = runTest {
        val authenticator = newAuthenticator()
        authenticator.suppressAuthentication(3.minutes)
        authenticator.response = Response.Failed(FailureReason.Lockout, "Too many attempts")

        authenticator.requireAuthentication(request)

        assertFalse(authenticator.isSuppressed)
    }

    @Test
    fun `device lock ends the suppressions of every authenticator`() = runTest {
        val deviceSecurity = FakeDeviceSecurity()
        val authenticator = deviceSecurity.newAuthenticator(passwordsScope, backgroundScope)
        authenticator.suppressAuthentication(3.minutes)

        deviceSecurity.lockDevice()

        assertFalse(authenticator.isSuppressed)
    }

    private fun TestScope.newAuthenticator() = FakeDeviceAuthenticator(passwordsScope, backgroundScope)
}
