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

package com.duckduckgo.app.generalsettings.keyboard

import android.content.SharedPreferences
import androidx.core.content.edit
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.data.store.api.SharedPreferencesProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.settings.api.IncognitoKeyboard
import dev.zacsweers.metro.ContributesBinding
import javax.inject.Inject

@ContributesBinding(AppScope::class)
class RealIncognitoKeyboard @Inject constructor(
    private val sharedPreferencesProvider: SharedPreferencesProvider,
    private val appBuildConfig: AppBuildConfig,
) : IncognitoKeyboard {

    // Multi-process, because fields in the :autofill process read the value the main process writes.
    private val preferences: SharedPreferences by lazy {
        sharedPreferencesProvider.getSharedPreferences(FILENAME, multiprocess = true, migrate = false)
    }

    val isSettingAvailable: Boolean
        get() = !appBuildConfig.manufacturer.equals(SAMSUNG, ignoreCase = true)

    var isUserEnabled: Boolean
        get() = preferences.getBoolean(KEY_ENABLED, true)
        set(enabled) = preferences.edit(commit = true) { putBoolean(KEY_ENABLED, enabled) }

    // Where the setting is hidden, the stored value is ignored, so a value restored from another device can't switch it off unseen.
    override fun shouldRequestIncognitoKeyboard(mode: BrowserMode): Boolean =
        mode == BrowserMode.FIRE || !isSettingAvailable || isUserEnabled

    private companion object {
        const val SAMSUNG = "samsung"
        const val FILENAME = "com.duckduckgo.app.generalsettings.keyboard.incognito"
        const val KEY_ENABLED = "KEY_ENABLED"
    }
}
