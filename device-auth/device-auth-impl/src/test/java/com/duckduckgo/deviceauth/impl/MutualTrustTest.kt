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
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Response.Allowed
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Response.Canceled
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

/** Two scopes that accept each other's verifications, next to a scope that trusts nothing, as Passwords and Sync do. */
class MutualTrustTest {
    private val clock = TestTimeSource()
    private val providerScope = AuthScope("provider")
    private val deviceLock = FakeDeviceLockEvents()
    private val deviceSecurity = newDeviceSecurity(
        clock,
        deviceLockEvents = deviceLock,
        configurations = setOf(
            AuthScope.Configuration(passwordsScope, trustedScopes = mapOf(syncScope to 15.seconds), maxAge = 15.seconds),
            AuthScope.Configuration(syncScope, trustedScopes = mapOf(passwordsScope to 15.seconds), maxAge = 15.seconds),
            AuthScope.Configuration(providerScope, maxAge = 3.minutes, maxAgeAfterBackground = 3.minutes),
        ),
    )

    @Test
    fun `passwords verification is reused in sync for 15 seconds`() = runTest {
        val sync = deviceSecurity.newAuthenticator(syncScope, backgroundScope)
        verify(deviceSecurity.newAuthenticator(passwordsScope, backgroundScope))

        clock += 15.seconds - 1.nanoseconds
        assertEquals(Allowed.VerificationReused, sync.authenticate(request))

        clock += 1.nanoseconds
        verify(sync)
    }

    @Test
    fun `sync verification is reused in passwords for 15 seconds`() = runTest {
        val passwords = deviceSecurity.newAuthenticator(passwordsScope, backgroundScope)
        verify(deviceSecurity.newAuthenticator(syncScope, backgroundScope))

        clock += 15.seconds - 1.nanoseconds
        assertEquals(Allowed.VerificationReused, passwords.authenticate(request))

        clock += 1.nanoseconds
        verify(passwords)
    }

    @Test
    fun `canceled required authentication in passwords stops it from reusing an earlier sync verification`() = runTest {
        val passwords = deviceSecurity.newAuthenticator(passwordsScope, backgroundScope)
        val sync = deviceSecurity.newAuthenticator(syncScope, backgroundScope)
        verify(sync)
        clock += 5.seconds
        val forced = async { passwords.requireAuthentication(request) }
        passwords.verifyPrompt().onCanceled()
        assertEquals(Canceled.ByUser, forced.await())

        clock += 3.seconds
        val reopened = async { passwords.authenticate(request) }
        passwords.verifyPrompt().onCanceled()
        assertEquals(Canceled.ByUser, reopened.await())

        verify(sync, force = true)
        assertEquals(Allowed.VerificationReused, passwords.authenticate(request))
    }

    @Test
    fun `canceled required authentication in sync stops it from reusing an earlier passwords verification`() = runTest {
        val sync = deviceSecurity.newAuthenticator(syncScope, backgroundScope)
        verify(deviceSecurity.newAuthenticator(passwordsScope, backgroundScope))
        clock += 5.seconds
        val forced = async { sync.requireAuthentication(request) }
        sync.verifyPrompt().onCanceled()
        assertEquals(Canceled.ByUser, forced.await())

        clock += 3.seconds
        verify(sync)
    }

    @Test
    fun `verification is not reused in the other scope after background`() = runTest {
        val passwords = deviceSecurity.newAuthenticator(passwordsScope, backgroundScope)
        val sync = deviceSecurity.newAuthenticator(syncScope, backgroundScope)
        verify(passwords)
        deviceSecurity.onAppBackgrounded()

        verify(sync)
        deviceSecurity.onAppBackgrounded()

        verify(passwords)
    }

    @Test
    fun `provider verification is not reused in sync or passwords`() = runTest {
        val provider = deviceSecurity.newAuthenticator(providerScope, backgroundScope)
        verify(provider)
        verify(deviceSecurity.newAuthenticator(syncScope, backgroundScope))

        deviceLock.lock()
        verify(provider)
        verify(deviceSecurity.newAuthenticator(passwordsScope, backgroundScope))
    }

    @Test
    fun `provider does not reuse passwords or sync verifications`() = runTest {
        verify(deviceSecurity.newAuthenticator(passwordsScope, backgroundScope))
        verify(deviceSecurity.newAuthenticator(syncScope, backgroundScope), force = true)

        verify(deviceSecurity.newAuthenticator(providerScope, backgroundScope))
    }
}
