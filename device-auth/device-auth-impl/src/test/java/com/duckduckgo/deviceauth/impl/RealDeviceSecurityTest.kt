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
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

class RealDeviceSecurityTest {
    private val clock = TestTimeSource()
    private val checker = FakeDeviceAuthChecker()

    @Test
    fun `build without the requirement allows every call without a prompt`() = runTest {
        checker.enrolled = false
        val authenticator = newDeviceSecurity(clock, checker, isAuthRequired = false).newAuthenticator(passwordsScope, backgroundScope)

        assertEquals(Allowed.NotRequiredForBuild, authenticator.authenticate(request))
        assertEquals(Allowed.NotRequiredForBuild, authenticator.requireAuthentication(request))
    }

    @Test
    fun `screen lock check ignores whether the build requires authentication`() {
        checker.enrolled = false
        assertFalse(newDeviceSecurity(clock, checker).isScreenLockSet())
        assertFalse(newDeviceSecurity(clock, checker, isAuthRequired = false).isScreenLockSet())

        checker.enrolled = true
        assertTrue(newDeviceSecurity(clock, checker).isScreenLockSet())
    }

    @Test
    fun `authentication requirement follows the build`() {
        assertTrue(newDeviceSecurity(clock).isAuthenticationRequired())
        assertFalse(newDeviceSecurity(clock, isAuthRequired = false).isAuthenticationRequired())
    }

    @OptIn(DelicateCoroutinesApi::class)
    @Test(expected = IllegalArgumentException::class)
    fun `owner scope without a job is rejected`() {
        newDeviceSecurity(clock).newAuthenticator(passwordsScope, GlobalScope)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `configurations registered twice for the same scope are rejected`() {
        newDeviceSecurity(clock, configurations = listOf(AuthScope.Configuration(passwordsScope), AuthScope.Configuration(passwordsScope)))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `different configurations for equal scopes are rejected`() {
        newDeviceSecurity(
            clock,
            configurations = listOf(AuthScope.Configuration(passwordsScope), AuthScope.Configuration(AuthScope("passwords"), maxAge = 1.minutes)),
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `scope that trusts itself is rejected`() {
        AuthScope.Configuration(passwordsScope, trustedScopes = mapOf(passwordsScope to 1.seconds))
    }
}
