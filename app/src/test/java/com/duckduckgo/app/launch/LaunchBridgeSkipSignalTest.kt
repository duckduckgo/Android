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

package com.duckduckgo.app.launch

import android.content.Intent
import android.os.Bundle
import com.duckduckgo.common.test.api.InMemorySharedPreferences
import com.duckduckgo.data.store.api.SharedPreferencesProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock

class LaunchBridgeSkipSignalTest {

    private val testee = LaunchBridgeSkipSignal(
        mock<SharedPreferencesProvider> { on { getSharedPreferences(any(), any(), any()) } doReturn InMemorySharedPreferences() },
    )

    private val launcherIntent = mock<Intent> { on { action } doReturn Intent.ACTION_MAIN }

    @Test
    fun whenOnboardingNotSettledThenLauncherStartOpensBridge() {
        assertTrue(testee.mustOpenLaunchBridge(launcherIntent))
    }

    @Test
    fun whenOnboardingSettledThenLauncherStartSkipsBridge() {
        testee.markOnboardingSettled()

        assertFalse(testee.mustOpenLaunchBridge(launcherIntent))
    }

    @Test
    fun whenLauncherStartCarriesExtrasThenItOpensBridgeEvenWhenSettled() {
        testee.markOnboardingSettled()
        val extras = mock<Bundle> { on { isEmpty } doReturn false }
        val seedingIntent = mock<Intent> {
            on { action } doReturn Intent.ACTION_MAIN
            on { getExtras() } doReturn extras
        }

        assertTrue(testee.mustOpenLaunchBridge(seedingIntent))
    }

    @Test
    fun whenIntentIsNotALauncherStartThenItNeverOpensBridge() {
        assertFalse(testee.mustOpenLaunchBridge(mock<Intent>()))
        assertFalse(testee.mustOpenLaunchBridge(null))
    }

    @Test
    fun whenClearedThenLauncherStartOpensBridgeAgain() {
        testee.markOnboardingSettled()

        testee.clear()

        assertTrue(testee.mustOpenLaunchBridge(launcherIntent))
    }
}
