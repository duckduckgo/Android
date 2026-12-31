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

import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock

class ScreenLockTest {
    private val checker = mock<SupportedDeviceAuthChecker> {
        on { supportsStrongAuthentication() } doReturn true
        on { supportsLegacyAuthentication() } doReturn false
    }

    @Test
    fun `on API 28 the screen lock uses the legacy check`() {
        assertFalse(screenLockOn(sdkInt = 28).isSet())
    }

    @Test
    fun `on API 29 the screen lock uses the legacy check`() {
        assertFalse(screenLockOn(sdkInt = 29).isSet())
    }

    @Test
    fun `on API 30 the screen lock uses the strong check`() {
        assertTrue(screenLockOn(sdkInt = 30).isSet())
    }

    private fun screenLockOn(sdkInt: Int): ScreenLock {
        val appBuildConfig = mock<AppBuildConfig> { on { this.sdkInt } doReturn sdkInt }
        return ScreenLock(checker, appBuildConfig)
    }
}
