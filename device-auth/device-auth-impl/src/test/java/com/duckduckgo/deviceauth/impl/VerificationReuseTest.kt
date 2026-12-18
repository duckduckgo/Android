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
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Response.Allowed
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Response.Canceled
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.time.Duration.Companion.INFINITE
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

class VerificationReuseTest {
    private val clock = TestTimeSource()
    private val checker = FakeDeviceAuthChecker()
    private val deviceSecurity = newDeviceSecurity(clock, checker)

    @Test
    fun `verification is reused until max age`() = runTest {
        val authenticator = newAuthenticator(passwordsScope)
        verify(authenticator)
        clock += 14.seconds

        assertEquals(Allowed.VerificationReused, authenticator.authenticate(request))

        clock += 1.seconds
        verify(authenticator)
    }

    @Test
    fun `another authenticator in the same scope reuses the verification until its original max age`() = runTest {
        verify(newAuthenticator(passwordsScope))
        val details = newAuthenticator(AuthScope("passwords"))
        clock += 14.seconds

        assertEquals(Allowed.VerificationReused, details.authenticate(request))

        clock += 1.seconds
        verify(details)
    }

    @Test
    fun `authenticators in the same scope share age and background state after the first owner ends`() = runTest {
        val deviceSecurity = newDeviceSecurity(
            clock,
            configurations = setOf(AuthScope.Configuration(syncScope, maxAge = 1.minutes, maxAgeAfterBackground = 10.seconds)),
        )
        val settingsOwner = Job()
        val settings = deviceSecurity.newAuthenticator(syncScope, CoroutineScope(backgroundScope.coroutineContext + settingsOwner))
        verify(settings)
        settingsOwner.cancel()
        clock += 1.seconds
        deviceSecurity.onAppBackgrounded()
        clock += 5.seconds

        val thisDevice = deviceSecurity.newAuthenticator(AuthScope("sync"), backgroundScope)
        assertEquals(Allowed.VerificationReused, thisDevice.authenticate(request))

        clock += 5.seconds
        verify(thisDevice)
        val settingsAgain = deviceSecurity.newAuthenticator(syncScope, backgroundScope)
        assertEquals(Allowed.VerificationReused, settingsAgain.authenticate(request))
    }

    @Test
    fun `scope without a configuration prompts every time`() = runTest {
        val unregistered = newAuthenticator(AuthScope("unregistered"))
        verify(unregistered)

        verify(unregistered)
    }

    @Test
    fun `trusted scope verification is reused until the trusted max age`() = runTest {
        verify(newAuthenticator(passwordsScope))
        clock += 20.seconds
        val sync = newAuthenticator(syncScope)

        assertEquals(Allowed.VerificationReused, sync.authenticate(request))

        clock += 11.seconds
        verify(sync)
    }

    @Test
    fun `reused verification does not count as a verification in the reusing scope`() = runTest {
        verify(newAuthenticator(passwordsScope))
        assertEquals(Allowed.VerificationReused, newAuthenticator(syncScope).authenticate(request))

        verify(newAuthenticator(otherScope))
    }

    @Test
    fun `infinite max ages still end on background and device lock`() = runTest {
        val deviceLock = FakeDeviceLockEvents()
        val deviceSecurity = newDeviceSecurity(
            clock,
            deviceLockEvents = deviceLock,
            configurations = setOf(
                AuthScope.Configuration(passwordsScope, maxAge = INFINITE),
                AuthScope.Configuration(syncScope, maxAge = 15.seconds, trustedScopes = mapOf(passwordsScope to INFINITE)),
            ),
        )
        val passwords = deviceSecurity.newAuthenticator(passwordsScope, backgroundScope)
        val sync = deviceSecurity.newAuthenticator(syncScope, backgroundScope)
        verify(passwords)
        clock += 10.minutes

        assertEquals(Allowed.VerificationReused, passwords.authenticate(request))
        assertEquals(Allowed.VerificationReused, sync.authenticate(request))
        verify(passwords, force = true)

        deviceSecurity.onAppBackgrounded()
        verify(passwords)

        deviceLock.lock()
        verify(sync)
    }

    @Test
    fun `required authentication refreshes the max age`() = runTest {
        val authenticator = newAuthenticator(passwordsScope)
        verify(authenticator)
        clock += 14.seconds
        verify(authenticator, force = true)
        clock += 14.seconds

        assertEquals(Allowed.VerificationReused, authenticator.authenticate(request))
    }

    @Test
    fun `canceled required authentication discards every scope's verification`() = runTest {
        val sync = newAuthenticator(syncScope)
        verify(sync)
        val other = newAuthenticator(otherScope)
        val forced = async { other.requireAuthentication(request) }
        other.verifyPrompt().onCanceled()

        assertEquals(Canceled.ByUser, forced.await())
        verify(other)
        verify(sync)
    }

    @Test
    fun `own verification is reused for max age after background measured from the first background`() = runTest {
        val deviceSecurity = newDeviceSecurity(
            clock,
            configurations = setOf(AuthScope.Configuration(passwordsScope, maxAge = 1.minutes, maxAgeAfterBackground = 10.seconds)),
        )
        val passwords = deviceSecurity.newAuthenticator(passwordsScope, backgroundScope)
        verify(passwords)
        clock += 1.seconds
        deviceSecurity.onAppBackgrounded()
        clock += 5.seconds
        deviceSecurity.onAppBackgrounded()

        assertEquals(Allowed.VerificationReused, passwords.authenticate(request))

        clock += 5.seconds
        verify(passwords)
    }

    @Test
    fun `trusted scope verification is not reused after background`() = runTest {
        val deviceSecurity = newDeviceSecurity(
            clock,
            configurations = setOf(
                AuthScope.Configuration(passwordsScope, maxAge = 15.seconds),
                AuthScope.Configuration(
                    syncScope,
                    maxAge = 15.seconds,
                    trustedScopes = mapOf(passwordsScope to 30.seconds),
                    maxAgeAfterBackground = INFINITE,
                ),
            ),
        )
        val passwords = deviceSecurity.newAuthenticator(passwordsScope, backgroundScope)
        val sync = deviceSecurity.newAuthenticator(syncScope, backgroundScope)
        verify(passwords)
        clock += 1.seconds
        deviceSecurity.onAppBackgrounded()

        verify(sync)
        deviceSecurity.onAppBackgrounded()
        assertEquals(Allowed.VerificationReused, sync.authenticate(request))
    }

    @Test
    fun `locked device cancels authentication without a prompt`() = runTest {
        val authenticator = newAuthenticator(passwordsScope)
        checker.locked = true

        assertEquals(Canceled.ByLifecycle, authenticator.authenticate(request))
        assertNull((authenticator as RealDeviceAuthenticator).prompt.value)
    }

    @Test
    fun `device lock found when checking reuse discards the verification`() = runTest {
        val authenticator = newAuthenticator(passwordsScope)
        verify(authenticator)
        checker.locked = true

        assertEquals(Canceled.ByLifecycle, authenticator.authenticate(request))

        checker.locked = false
        verify(authenticator)
    }

    private fun TestScope.newAuthenticator(scope: AuthScope): DeviceAuthenticator = deviceSecurity.newAuthenticator(scope, backgroundScope)
}
