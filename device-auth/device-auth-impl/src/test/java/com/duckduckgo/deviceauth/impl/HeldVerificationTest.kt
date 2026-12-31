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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

class HeldVerificationTest {
    private val clock = TestTimeSource()
    private val deviceSecurity = newDeviceSecurity(
        clock,
        configurations = setOf(
            AuthScope.Configuration(passwordsScope, maxAge = 15.seconds, maxAgeWhileHeld = 5.minutes),
            AuthScope.Configuration(syncScope, maxAge = 1.minutes, maxAgeWhileHeld = 10.seconds),
            AuthScope.Configuration(otherScope, trustedScopes = mapOf(passwordsScope to 30.seconds)),
        ),
    )

    @Test
    fun `verification is reused until maxAgeWhileHeld while the authenticator that obtained it is alive`() = runTest {
        val passwords = newAuthenticator(passwordsScope)
        verify(passwords)
        clock += 5.minutes - 1.nanoseconds

        assertEquals(Allowed.VerificationReused, passwords.authenticate(request))

        clock += 1.nanoseconds
        verify(passwords)
    }

    @Test
    fun `verification is reused only until max age once no authenticator that obtained it is alive`() = runTest {
        val owner = Job()
        verify(newAuthenticator(passwordsScope, owner))
        clock += 15.seconds
        owner.cancel()

        verify(newAuthenticator(passwordsScope))
    }

    @Test
    fun `max age after the close counts from the verification`() = runTest {
        val owner = Job()
        verify(newAuthenticator(passwordsScope, owner))
        clock += 14.seconds
        owner.cancel()
        val details = newAuthenticator(passwordsScope, Job())
        clock += 1.seconds

        verify(details)
    }

    @Test
    fun `authenticator that reuses the verification keeps it held after the first one ends`() = runTest {
        val owner = Job()
        verify(newAuthenticator(passwordsScope, owner))
        clock += 10.seconds
        val details = newAuthenticator(passwordsScope)
        assertEquals(Allowed.VerificationReused, details.authenticate(request))
        owner.cancel()
        clock += 1.minutes

        assertEquals(Allowed.VerificationReused, details.authenticate(request))
    }

    @Test
    fun `suppressed call does not hold the verification`() = runTest {
        val owner = Job()
        verify(newAuthenticator(passwordsScope, owner))
        val importer = newAuthenticator(passwordsScope)
        importer.suppressAuthentication(10.minutes)
        assertEquals(Allowed.AuthenticationSuppressed, importer.authenticate(request))
        owner.cancel()
        clock += 15.seconds

        verify(newAuthenticator(passwordsScope))
    }

    @Test
    fun `maxAgeWhileHeld shorter than max age applies while held`() = runTest {
        val sync = newAuthenticator(syncScope)
        verify(sync)
        clock += 10.seconds

        verify(sync)
    }

    @Test
    fun `maxAgeWhileHeld shorter than max age applies once no longer held`() = runTest {
        val owner = Job()
        verify(newAuthenticator(syncScope, owner))
        owner.cancel()
        clock += 10.seconds

        verify(newAuthenticator(syncScope))
    }

    @Test
    fun `trusting scope reuses a held verification only until its trusted age`() = runTest {
        verify(newAuthenticator(passwordsScope))
        clock += 30.seconds

        verify(newAuthenticator(otherScope))
    }

    private fun TestScope.newAuthenticator(scope: AuthScope, owner: Job? = null): DeviceAuthenticator {
        val ownerScope = if (owner == null) backgroundScope else CoroutineScope(backgroundScope.coroutineContext + owner)
        return deviceSecurity.newAuthenticator(scope, ownerScope)
    }
}
