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

package com.duckduckgo.widget

import android.content.SharedPreferences
import androidx.core.content.edit
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.widget.ui.WidgetCapabilities
import com.duckduckgo.data.store.api.SharedPreferencesProvider
import com.duckduckgo.widget.api.HomeScreenWidgetLifecycle
import javax.inject.Inject

class SearchWidgetLifecycleDelegate @Inject constructor(
    private val homeScreenWidgetLifecycle: HomeScreenWidgetLifecycle,
    private val pixel: Pixel,
    private val widgetCapabilities: WidgetCapabilities,
    private val sharedPreferencesProvider: SharedPreferencesProvider,
) {

    // Kept out of AppInstallStore, whose file is copied by device transfer: the new phone would start with the old phone's widgets.
    private val preferences: SharedPreferences by lazy { sharedPreferencesProvider.getSharedPreferences(FILENAME) }

    /**
     * Call synchronously from `onEnabled`, so that the state is saved before [handleOnWidgetUpdated] reads it.
     * Android also calls `onEnabled` after every reboot while a widget is placed.
     */
    fun handleOnWidgetEnabled(type: SearchWidgetType) {
        handleOnWidgetEnabled()
        if (isInstalled(type) != true) {
            setInstalled(type, true)
            pixel.fire(type.addedPixel)
        }
    }

    /**
     * Records a widget placed before this state existed, without a pixel. Android updates placed widgets after an app
     * update, and a new widget is always enabled before its first update, so a missing state here means an older widget.
     */
    fun handleOnWidgetUpdated(type: SearchWidgetType) {
        if (isInstalled(type) == null) {
            setInstalled(type, true)
        }
    }

    fun handleOnWidgetDisabled(type: SearchWidgetType) {
        handleOnWidgetDisabled()
        if (isInstalled(type) != false && !widgetCapabilities.hasInstalledWidgets(type.providers)) {
            setInstalled(type, false)
            pixel.fire(type.deletedPixel)
        }
    }

    fun handleOnWidgetEnabled() = homeScreenWidgetLifecycle.onWidgetEnabled()

    fun handleOnWidgetDisabled() = homeScreenWidgetLifecycle.onWidgetDisabled()

    /** Null when no state was ever saved for [type]. */
    private fun isInstalled(type: SearchWidgetType): Boolean? =
        if (preferences.contains(type.installedKey)) preferences.getBoolean(type.installedKey, false) else null

    private fun setInstalled(
        type: SearchWidgetType,
        installed: Boolean,
    ) = preferences.edit { putBoolean(type.installedKey, installed) }

    private companion object {
        const val FILENAME = "com.duckduckgo.widget.installed_types"
    }
}
