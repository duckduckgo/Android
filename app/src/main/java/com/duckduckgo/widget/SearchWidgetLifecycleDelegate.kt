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

import android.appwidget.AppWidgetProvider
import android.content.SharedPreferences
import androidx.core.content.edit
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.widget.ui.WidgetCapabilities
import com.duckduckgo.data.store.api.SharedPreferencesProvider
import com.duckduckgo.widget.api.HomeScreenWidgetLifecycle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject

class SearchWidgetLifecycleDelegate @Inject constructor(
    private val homeScreenWidgetLifecycle: HomeScreenWidgetLifecycle,
    private val pixel: Pixel,
    private val widgetCapabilities: WidgetCapabilities,
    private val sharedPreferencesProvider: SharedPreferencesProvider,
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
) {

    // Kept out of AppInstallStore, whose file is copied by device transfer: the new phone would start with the old phone's widgets.
    private val preferences: SharedPreferences by lazy { sharedPreferencesProvider.getSharedPreferences(FILENAME) }

    /**
     * Call synchronously from `onEnabled`, so that the state is saved before [handleOnWidgetUpdated] reads it.
     * Android also calls `onEnabled` after every reboot while a widget is placed.
     *
     * The shared bookkeeping has no such ordering need and stays off the main thread: its first read after a device
     * transfer can look up the default browser and write to disk.
     */
    fun handleOnWidgetEnabled(type: SearchWidgetType) {
        appCoroutineScope.launch { handleOnWidgetEnabled() }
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

    /**
     * Android delivers `onDisabled` with a lower priority than `onEnabled`. If the last widget is replaced quickly, the
     * replacement is already placed here, and its `onEnabled` may have run while the type still counted as installed.
     * So this counts both the removal and the replacement, and the replacement's `onEnabled` counts nothing.
     */
    fun handleOnWidgetDisabled(
        type: SearchWidgetType,
        provider: Class<out AppWidgetProvider>,
    ) {
        handleOnWidgetDisabled()
        if (isInstalled(type) == false || widgetCapabilities.hasInstalledWidgets(type.providers - provider)) return

        val isReplaced = widgetCapabilities.hasInstalledWidgets(listOf(provider))
        setInstalled(type, isReplaced)
        pixel.fire(type.deletedPixel)
        if (isReplaced) {
            pixel.fire(type.addedPixel)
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
