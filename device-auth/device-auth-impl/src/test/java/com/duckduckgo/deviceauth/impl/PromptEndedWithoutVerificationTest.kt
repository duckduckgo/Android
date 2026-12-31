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
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.FailureReason
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Response.Allowed
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Response.Canceled
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Response.Failed
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TestTimeSource

class PromptEndedWithoutVerificationTest {
    private val clock = TestTimeSource()
    private val deviceSecurity = newDeviceSecurity(clock)
    private val unconfiguredScope = AuthScope("unconfigured")

    @Test
    fun `canceled prompt discards every scope's verification`() = runTest {
        val passwords = newAuthenticator(passwordsScope)
        val sync = newAuthenticator(syncScope)
        verify(sync)
        verify(passwords)

        assertEquals(Canceled.ByUser, cancelPrompt(newAuthenticator(unconfiguredScope)))

        verify(sync)
        verify(passwords)
    }

    @Test
    fun `failed prompt discards every scope's verification`() = runTest {
        val passwords = newAuthenticator(passwordsScope)
        verify(passwords)

        assertEquals(Failed(FailureReason.Lockout, "Too many attempts"), failPrompt(newAuthenticator(unconfiguredScope)))

        verify(passwords)
    }

    @Test
    fun `canceled prompt ends every authenticator's suppressions`() = runTest {
        val passwords = newAuthenticator(passwordsScope)
        val sync = newAuthenticator(syncScope)
        passwords.suppressAuthentication(30.minutes)
        sync.suppressAuthentication(30.minutes)

        cancelPrompt(newAuthenticator(unconfiguredScope))

        verify(sync)
        verify(passwords)
    }

    @Test
    fun `failed prompt ends every authenticator's suppressions`() = runTest {
        val passwords = newAuthenticator(passwordsScope)
        passwords.suppressAuthentication(30.minutes)

        failPrompt(newAuthenticator(unconfiguredScope))

        verify(passwords)
    }

    @Test
    fun `canceled required prompt ends the suppressions of its own authenticator`() = runTest {
        val passwords = newAuthenticator(passwordsScope)
        passwords.suppressAuthentication(30.minutes)
        val required = async { passwords.requireAuthentication(request) }
        passwords.verifyPrompt().onCanceled()
        assertEquals(Canceled.ByUser, required.await())

        verify(passwords)
    }

    @Test
    fun `suppression started after the canceled prompt stays`() = runTest {
        cancelPrompt(newAuthenticator(unconfiguredScope))
        val passwords = newAuthenticator(passwordsScope)
        passwords.suppressAuthentication(30.minutes)

        assertEquals(Allowed.AuthenticationSuppressed, passwords.authenticate(request))
    }

    private suspend fun TestScope.cancelPrompt(authenticator: DeviceAuthenticator): Any {
        val call = async { authenticator.authenticate(request) }
        authenticator.verifyPrompt().onCanceled()
        return call.await()
    }

    private suspend fun TestScope.failPrompt(authenticator: DeviceAuthenticator): Any {
        val call = async { authenticator.authenticate(request) }
        authenticator.verifyPrompt().onError(FailureReason.Lockout, "Too many attempts")
        return call.await()
    }

    private fun TestScope.newAuthenticator(scope: AuthScope): DeviceAuthenticator = deviceSecurity.newAuthenticator(scope, backgroundScope)
}
