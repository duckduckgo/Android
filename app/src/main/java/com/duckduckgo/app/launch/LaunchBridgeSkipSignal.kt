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
import android.content.SharedPreferences
import androidx.core.content.edit
import com.duckduckgo.data.store.api.SharedPreferencesProvider
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.SingleIn
import javax.inject.Inject

/**
 * Decides whether a launcher tap can open BrowserActivity directly instead of going through [LaunchBridgeActivity].
 *
 * The bridge marks the install once it finds no onboarding owed or able to become owed, and the mark is read
 * synchronously while BrowserActivity is created. The file is not in the device-transfer backup rules, so a
 * migrated install goes through the bridge, and its migration flow, at least once.
 */
@SingleIn(AppScope::class)
class LaunchBridgeSkipSignal @Inject constructor(
    private val sharedPreferencesProvider: SharedPreferencesProvider,
) {
    private val preferences: SharedPreferences by lazy {
        sharedPreferencesProvider.getSharedPreferences(FILENAME)
    }

    /**
     * True when [intent] is a launcher start that has to go through the bridge. Intents with extras always do,
     * since the bridge passes them to the test scenario seeder.
     */
    fun mustOpenLaunchBridge(intent: Intent?): Boolean {
        if (intent?.action != Intent.ACTION_MAIN) return false
        return intent.extras?.isEmpty == false || !preferences.getBoolean(KEY_ONBOARDING_SETTLED, false)
    }

    fun markOnboardingSettled() {
        preferences.edit { putBoolean(KEY_ONBOARDING_SETTLED, true) }
    }

    fun clear() {
        preferences.edit { remove(KEY_ONBOARDING_SETTLED) }
    }

    private companion object {
        const val FILENAME = "com.duckduckgo.app.launch.bridge"
        const val KEY_ONBOARDING_SETTLED = "onboarding_settled"
    }
}
