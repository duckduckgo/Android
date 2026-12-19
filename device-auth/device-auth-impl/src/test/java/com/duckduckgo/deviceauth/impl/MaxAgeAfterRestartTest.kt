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

import com.duckduckgo.common.test.api.InMemorySharedPreferences
import com.duckduckgo.deviceauth.api.AuthScope
import com.duckduckgo.deviceauth.api.DeviceAuthenticator
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Response.Allowed
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Response.Canceled
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.TestTimeSource

class MaxAgeAfterRestartTest {
    private val io = StandardTestDispatcher(TestCoroutineScheduler())
    private val clock = TestTimeSource()
    private var bootedAt = clock.markNow()
    private val savedPreferences = InMemorySharedPreferences()
    private val providerScope = AuthScope("provider")
    private val trustingScope = AuthScope("trusting")
    private val shortRestartScope = AuthScope("short-restart")
    private val configurations = setOf(
        AuthScope.Configuration(providerScope, maxAge = 3.minutes, maxAgeAfterBackground = 3.minutes, maxAgeAfterRestart = 3.minutes),
        AuthScope.Configuration(trustingScope, trustedScopes = mapOf(providerScope to 3.minutes)),
        AuthScope.Configuration(passwordsScope, maxAge = 3.minutes, maxAgeAfterBackground = 3.minutes),
        AuthScope.Configuration(shortRestartScope, maxAge = 3.minutes, maxAgeAfterBackground = 3.minutes, maxAgeAfterRestart = 1.minutes),
    )
    private var deviceLock = FakeDeviceLockEvents()
    private var deviceSecurity: RealDeviceSecurity

    init {
        clock += 1.hours
        deviceSecurity = startProcess()
    }

    @Test
    fun `verification is reused after a restart within the window`() = runTest {
        verify(newAuthenticator(providerScope))
        clock += 3.minutes - 1.nanoseconds

        deviceSecurity = startProcess()

        assertEquals(Allowed.VerificationReused, newAuthenticator(providerScope).authenticate(request))
    }

    @Test
    fun `window after a restart counts from the verification`() = runTest {
        verify(newAuthenticator(providerScope))
        clock += 3.minutes

        deviceSecurity = startProcess()

        assertPrompts(newAuthenticator(providerScope))
    }

    @Test
    fun `restored verification is reused only while younger than maxAgeAfterRestart`() = runTest {
        verify(newAuthenticator(shortRestartScope))
        clock += 1.minutes - 1.nanoseconds

        deviceSecurity = startProcess()
        assertEquals(Allowed.VerificationReused, newAuthenticator(shortRestartScope).authenticate(request))

        clock += 1.nanoseconds
        deviceSecurity = startProcess()
        assertPrompts(newAuthenticator(shortRestartScope))
    }

    @Test
    fun `maxAgeAfterRestart does not shorten max age in the process that verified`() = runTest {
        val authenticator = newAuthenticator(shortRestartScope)
        verify(authenticator)
        clock += 2.minutes

        assertEquals(Allowed.VerificationReused, authenticator.authenticate(request))
    }

    @Test
    fun `verification from before a device restart is not reused`() = runTest {
        verify(newAuthenticator(providerScope))
        bootedAt = clock.markNow()
        clock += 1.minutes

        deviceSecurity = startProcess()

        assertPrompts(newAuthenticator(providerScope))
    }

    @Test
    fun `verification discarded by a required verification is not reused after a restart`() = runTest {
        val authenticator = newAuthenticator(providerScope)
        verify(authenticator)
        val required = async { authenticator.requireAuthentication(request) }
        authenticator.verifyPrompt().onCanceled()
        assertEquals(Canceled.ByUser, required.await())

        deviceSecurity = startProcess()

        assertPrompts(newAuthenticator(providerScope))
    }

    @Test
    fun `verification discarded by a device lock is not reused after a restart`() = runTest {
        verify(newAuthenticator(providerScope))
        deviceLock.lock()

        deviceSecurity = startProcess()

        assertPrompts(newAuthenticator(providerScope))
    }

    @Test
    fun `device lock seen by another process discards the verification saved by this one`() = runTest {
        verify(newAuthenticator(providerScope))
        val otherProcessLock = FakeDeviceLockEvents()
        newDeviceSecurity(
            clock = clock,
            configurations = configurations,
            savedPreferences = savedPreferences,
            deviceLockEvents = otherProcessLock,
            ioDispatcher = io,
        )
        otherProcessLock.lock()

        deviceSecurity = startProcess()

        assertPrompts(newAuthenticator(providerScope))
    }

    @Test
    fun `device lock discards the verification in the running process`() = runTest {
        verify(newAuthenticator(providerScope))
        deviceLock.lock()

        assertPrompts(newAuthenticator(providerScope))
    }

    @Test
    fun `restored verification is not offered to trusting scopes`() = runTest {
        verify(newAuthenticator(providerScope))

        deviceSecurity = startProcess()

        assertPrompts(newAuthenticator(trustingScope))
    }

    @Test
    fun `scope without maxAgeAfterRestart is not restored`() = runTest {
        verify(newAuthenticator(passwordsScope))

        deviceSecurity = startProcess()

        assertPrompts(newAuthenticator(passwordsScope))
    }

    @Test
    fun `authenticate started during the restore waits for it and reuses the restored verification`() = runTest {
        verify(newAuthenticator(providerScope))

        deviceSecurity = startProcess(restore = false)
        val authenticator = newAuthenticator(providerScope)
        val attempt = async { authenticator.authenticate(request) }
        runCurrent()
        assertNull((authenticator as RealDeviceAuthenticator).prompt.value)

        io.scheduler.runCurrent()

        assertEquals(Allowed.VerificationReused, attempt.await())
    }

    @Test
    fun `device lock during the restore discards the restored verification`() = runTest {
        verify(newAuthenticator(providerScope))

        deviceSecurity = startProcess(restore = false)
        deviceLock.lock()
        io.scheduler.runCurrent()

        assertFalse(savedPreferences.contains(providerScope.id))
        assertPrompts(newAuthenticator(providerScope))
    }

    @Test
    fun `device lock before the verification is saved leaves nothing saved`() = runTest {
        verify(newAuthenticator(providerScope))
        deviceLock.lock()

        io.scheduler.runCurrent()

        assertFalse(savedPreferences.contains(providerScope.id))
    }

    private fun startProcess(restore: Boolean = true): RealDeviceSecurity {
        io.scheduler.runCurrent()
        deviceLock = FakeDeviceLockEvents()
        return newDeviceSecurity(
            clock = clock,
            configurations = configurations,
            savedPreferences = savedPreferences,
            elapsedSinceBoot = { bootedAt.elapsedNow() },
            deviceLockEvents = deviceLock,
            ioDispatcher = io,
        ).also { if (restore) io.scheduler.runCurrent() }
    }

    private fun TestScope.newAuthenticator(scope: AuthScope): DeviceAuthenticator = deviceSecurity.newAuthenticator(scope, backgroundScope)

    private fun TestScope.assertPrompts(authenticator: DeviceAuthenticator) {
        val attempt = async { authenticator.authenticate(request) }
        runCurrent()

        assertTrue((authenticator as RealDeviceAuthenticator).prompt.value is Prompt.Verify)
        attempt.cancel()
    }
}
