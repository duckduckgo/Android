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

package com.duckduckgo.app.browser.placebar

import android.content.SharedPreferences
import androidx.core.content.edit
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.appbuildconfig.api.BuildFlavor
import com.duckduckgo.data.store.api.SharedPreferencesProvider
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import javax.inject.Inject

/**
 * The browser structure explorations, picked on the internal dev settings screen.
 * Anything but [Off] shows the Web | Duck.ai toggle; a variant without its own code yet falls back to the toggle alone.
 */
enum class BrowserStructureVariant(val label: String) {
    Off("Off (production)"),
    TabsButton("a. Tabs button"),
    SingleRow("b. Single row"),
    SplitToolbar("c. Split toolbar"),
    FloatingToggle("d. Floating toggle"),
    PagesInDuckAi("e. Pages in Duck.ai"),
    BottomNav("Bottom nav"),
    ;

    val showsPlaceToggle: Boolean get() = this != Off
    val showsTabsFab: Boolean get() = this == TabsButton || this == PagesInDuckAi
}

/** Read the picked variant on every decision rather than caching it, so the picker applies without a restart where the UI re-renders. */
interface BrowserStructureVariants {
    var current: BrowserStructureVariant
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class RealBrowserStructureVariants @Inject constructor(
    private val sharedPreferencesProvider: SharedPreferencesProvider,
    private val appBuildConfig: AppBuildConfig,
) : BrowserStructureVariants {

    private val preferences: SharedPreferences by lazy {
        sharedPreferencesProvider.getSharedPreferences(FILENAME, multiprocess = false, migrate = false)
    }

    override var current: BrowserStructureVariant
        get() = preferences.getString(KEY_VARIANT, null)
            ?.let { stored -> BrowserStructureVariant.entries.firstOrNull { it.name == stored } }
            ?: if (appBuildConfig.flavor == BuildFlavor.INTERNAL) BrowserStructureVariant.TabsButton else BrowserStructureVariant.Off
        set(value) = preferences.edit(commit = true) { putString(KEY_VARIANT, value.name) }

    private companion object {
        const val FILENAME = "com.duckduckgo.app.browser.structure.variants"
        const val KEY_VARIANT = "variant"
    }
}
