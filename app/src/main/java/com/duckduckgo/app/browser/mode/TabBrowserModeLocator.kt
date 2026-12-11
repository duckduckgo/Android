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

package com.duckduckgo.app.browser.mode

import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.browsermode.api.BrowserModeDataProvider
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesBinding
import javax.inject.Inject

/** Finds the browser mode that holds a tab. */
interface TabBrowserModeLocator {
    /** The mode whose tabs include [tabId], checking [currentMode] first, or null when no mode has it. */
    suspend fun modeHolding(tabId: String, currentMode: BrowserMode): BrowserMode?
}

@ContributesBinding(AppScope::class)
class TabBrowserModeLocatorImpl @Inject constructor(
    private val tabRepositories: BrowserModeDataProvider<TabRepository>,
) : TabBrowserModeLocator {

    // Finding a tab that may belong to either mode needs both modes' repositories, not the current mode's.
    @Suppress("DenyListedApi")
    override suspend fun modeHolding(tabId: String, currentMode: BrowserMode): BrowserMode? =
        (listOf(currentMode) + BrowserMode.entries.filter { it != currentMode })
            .firstOrNull { tabRepositories.forMode(it).getTab(tabId) != null }
}
