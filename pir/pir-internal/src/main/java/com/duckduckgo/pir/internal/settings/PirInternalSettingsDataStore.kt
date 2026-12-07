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

package com.duckduckgo.pir.internal.settings

import android.content.SharedPreferences
import androidx.core.content.edit
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.data.store.api.SharedPreferencesProvider
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesBinding
import javax.inject.Inject

interface PirInternalSettingsDataStore {
    var customDashboardUrl: String?
    var isFreemiumEligibilityForced: Boolean
    var environment: PirEnvironment
}

@ContributesBinding(AppScope::class)
class RealPirInternalSettingsDataStore @Inject constructor(
    private val sharedPreferencesProvider: SharedPreferencesProvider,
    private val appBuildConfig: AppBuildConfig,
) : PirInternalSettingsDataStore {

    private val preferences: SharedPreferences by lazy {
        sharedPreferencesProvider.getSharedPreferences(
            FILENAME,
            multiprocess = true,
            migrate = true,
        )
    }

    override var customDashboardUrl: String?
        get() = preferences.getString(KEY_CUSTOM_DASHBOARD_URL, null)?.takeIf { it.isNotBlank() }
        set(value) = preferences.edit { putString(KEY_CUSTOM_DASHBOARD_URL, value) }

    override var isFreemiumEligibilityForced: Boolean
        get() = preferences.getBoolean(KEY_FREEMIUM_ELIGIBILITY_FORCED, false)
        set(value) = preferences.edit { putBoolean(KEY_FREEMIUM_ELIGIBILITY_FORCED, value) }

    override var environment: PirEnvironment
        get() = preferences.getString(KEY_ENVIRONMENT, null)
            ?.let { stored -> PirEnvironment.entries.firstOrNull { it.name == stored } }
            ?: if (appBuildConfig.isDebug) PirEnvironment.STAGING else PirEnvironment.PRODUCTION
        set(value) = preferences.edit { putString(KEY_ENVIRONMENT, value.name) }

    companion object {
        private const val FILENAME = "com.duckduckgo.pir.internal.settings"
        private const val KEY_CUSTOM_DASHBOARD_URL = "KEY_CUSTOM_DASHBOARD_URL"
        private const val KEY_FREEMIUM_ELIGIBILITY_FORCED = "KEY_FREEMIUM_ELIGIBILITY_FORCED"
        private const val KEY_ENVIRONMENT = "KEY_ENVIRONMENT"
    }
}
