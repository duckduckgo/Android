/*
 * Copyright (c) 2025 DuckDuckGo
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

package com.duckduckgo.browser.ui.urldisplay

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.shareIn
import javax.inject.Inject

/**
 * Manages URL display preferences in the omnibar.
 *
 * Determines whether to show full URLs (e.g., `https://duckduckgo.com`) or shorter URLs (e.g., `duckduckgo.com`)
 * based on user preference, feature flags, and install type.
 */
interface UrlDisplayRepository {
    /**
     * Reactive flow of the URL display preference.
     * Emits when the preference changes via [setFullUrlEnabled].
     */
    val isFullUrlEnabled: Flow<Boolean>

    /**
     * Returns whether full URLs should be displayed.
     *
     * @return true for full URLs, false for shorter URLs
     */
    suspend fun isFullUrlEnabled(): Boolean

    /**
     * Sets the URL display preference and marks it as manually set by the user.
     *
     * @param enabled true for full URLs, false for shorter URLs
     */
    suspend fun setFullUrlEnabled(enabled: Boolean)
}

@ContributesBinding(
    scope = AppScope::class,
    binding = binding<UrlDisplayRepository>(),
)
@SingleIn(AppScope::class)
class RealUrlDisplayRepository @Inject constructor(
    private val context: Context,
    private val appBuildConfig: AppBuildConfig,
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
) : UrlDisplayRepository {
    private val refreshTrigger = MutableSharedFlow<Unit>(replay = 0)
    override val isFullUrlEnabled: Flow<Boolean> = flow {
        emit(isFullUrlEnabled())
        refreshTrigger.collect {
            emit(isFullUrlEnabled())
        }
    }
        .distinctUntilChanged()
        .shareIn(
            scope = appCoroutineScope,
            replay = 1,
            started = SharingStarted.WhileSubscribed(),
        )

    override suspend fun isFullUrlEnabled(): Boolean {
        // User manually set preference - honor it
        if (urlPreferenceSetByUser) {
            return storedFullUrlEnabled
        }

        // Treat as manual to preserve user's choice from old app
        if (hasUrlPreferenceSet() && !urlPreferenceMigrated) {
            urlPreferenceSetByUser = true
            urlPreferenceMigrated = true
            return storedFullUrlEnabled
        }

        // Preference was auto-assigned on first launch, we return cached value
        // to avoid recalculating from appBuildConfig.isNewInstall on every call
        // and keep the expected preference for future update where new user
        // won't be considered anymore as new user but has started to use the app
        // after the release of this migration feature.
        if (hasUrlPreferenceSet()) {
            return storedFullUrlEnabled
        }

        // First launch: calculate and persist for future consistency
        val isNewInstall = appBuildConfig.isNewInstall()
        val defaultValue = !isNewInstall
        storedFullUrlEnabled = defaultValue
        urlPreferenceMigrated = true
        return defaultValue
    }

    override suspend fun setFullUrlEnabled(enabled: Boolean) {
        urlPreferenceSetByUser = true
        urlPreferenceMigrated = true
        storedFullUrlEnabled = enabled
        refreshTrigger.emit(Unit)
    }

    private var storedFullUrlEnabled: Boolean
        get() = preferences.getBoolean(KEY_IS_FULL_URL_ENABLED, true)
        set(value) = preferences.edit { putBoolean(KEY_IS_FULL_URL_ENABLED, value) }

    private fun hasUrlPreferenceSet(): Boolean = preferences.contains(KEY_IS_FULL_URL_ENABLED)

    /**
     * Whether a choice made in an app version older than [urlPreferenceSetByUser] has been converted to it.
     */
    private var urlPreferenceMigrated: Boolean
        get() = preferences.getBoolean(URL_PREFERENCE_MIGRATED, false)
        set(value) = preferences.edit { putBoolean(URL_PREFERENCE_MIGRATED, value) }

    /**
     * Whether the user chose the value. [hasUrlPreferenceSet] can't tell, because [isFullUrlEnabled] also stores a default.
     */
    private var urlPreferenceSetByUser: Boolean
        get() = preferences.getBoolean(URL_PREFERENCE_SET_BY_USER, false)
        set(value) = preferences.edit { putBoolean(URL_PREFERENCE_SET_BY_USER, value) }

    // Shared with SettingsSharedPreferences in :app, where existing installs already have these values.
    @delegate:SuppressLint("DenyListedApi")
    private val preferences: SharedPreferences by lazy { context.getSharedPreferences(FILENAME, Context.MODE_PRIVATE) }

    private companion object {
        const val FILENAME = "com.duckduckgo.app.settings_activity.settings"
        const val KEY_IS_FULL_URL_ENABLED = "KEY_IS_FULL_URL_ENABLED"
        const val URL_PREFERENCE_MIGRATED = "URL_PREFERENCE_MIGRATED"
        const val URL_PREFERENCE_SET_BY_USER = "URL_PREFERENCE_SET_BY_USER"
    }
}
