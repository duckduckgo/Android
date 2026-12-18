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

import android.content.SharedPreferences
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.common.test.api.InMemorySharedPreferences
import com.duckduckgo.deviceauth.api.AuthScope
import com.duckduckgo.deviceauth.api.DeviceAuthenticator
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Request
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Response.Allowed
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.VerifyText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

internal val passwordsScope = AuthScope("passwords")
internal val syncScope = AuthScope("sync")
internal val otherScope = AuthScope("other")

internal val request = Request(VerifyText(1, 2))

internal val defaultConfigurations = setOf(
    AuthScope.Configuration(passwordsScope, maxAge = 15.seconds),
    AuthScope.Configuration(syncScope, maxAge = 15.seconds, trustedScopes = mapOf(passwordsScope to 30.seconds)),
    AuthScope.Configuration(otherScope, maxAge = 15.seconds, trustedScopes = mapOf(syncScope to 30.seconds)),
)

internal fun newDeviceSecurity(
    clock: TestTimeSource,
    checker: FakeDeviceAuthChecker = FakeDeviceAuthChecker(),
    configurations: Collection<AuthScope.Configuration> = defaultConfigurations,
    isAuthRequired: Boolean = true,
    promptBinder: PromptBinder = PromptBinder { _, _, _ -> error("No UI in unit tests") },
    savedPreferences: SharedPreferences = InMemorySharedPreferences(),
    elapsedSinceBoot: () -> Duration = { Duration.ZERO },
    deviceLockEvents: DeviceLockEvents = FakeDeviceLockEvents(),
    ioDispatcher: TestDispatcher = UnconfinedTestDispatcher(),
): RealDeviceSecurity {
    val appBuildConfig = mock<AppBuildConfig> { on { sdkInt } doReturn 30 }
    return RealDeviceSecurity(
        screenLock = ScreenLock(checker, appBuildConfig),
        promptBinder = promptBinder,
        timeSource = clock,
        configurations = configurations,
        isAuthRequired = isAuthRequired,
        savedVerifications = SavedVerifications(lazyOf(savedPreferences), CoroutineScope(ioDispatcher), ioDispatcher),
        elapsedSinceBoot = elapsedSinceBoot,
        deviceLockEvents = deviceLockEvents,
    )
}

internal suspend fun TestScope.verify(authenticator: DeviceAuthenticator, force: Boolean = false) {
    val operation = async {
        if (force) authenticator.requireAuthentication(request) else authenticator.authenticate(request)
    }
    authenticator.verifyPrompt().onVerified()

    assertEquals(Allowed.UserVerified, operation.await())
}

internal suspend fun DeviceAuthenticator.verifyPrompt(): Prompt.Verify =
    (this as RealDeviceAuthenticator).prompt.filterIsInstance<Prompt.Verify>().first()

internal suspend fun DeviceAuthenticator.enrollPrompt(): Prompt.Enroll =
    (this as RealDeviceAuthenticator).prompt.filterIsInstance<Prompt.Enroll>().first()

internal class FakeDeviceAuthChecker : SupportedDeviceAuthChecker {
    var enrolled = true
    var locked = false

    override fun supportsStrongAuthentication(): Boolean = enrolled

    override fun supportsLegacyAuthentication(): Boolean = enrolled

    override fun isDeviceLocked(): Boolean = locked
}

internal class FakeDeviceLockEvents : DeviceLockEvents {
    private val observers = mutableListOf<() -> Unit>()

    override fun observe(onLocked: () -> Unit) {
        observers += onLocked
    }

    fun lock() = observers.forEach { it() }
}
