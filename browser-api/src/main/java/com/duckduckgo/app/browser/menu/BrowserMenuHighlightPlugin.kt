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

package com.duckduckgo.app.browser.menu

import kotlinx.coroutines.flow.Flow

/**
 * Plugin that contributes to the highlight of the browser menu icon blue dot.
 *
 * Implementations are collected via [PluginPoint] and aggregated by [BrowserMenuHighlight].
 */
interface BrowserMenuHighlightPlugin {
    /**
     * Emits `true` when this plugin wants the menu icon highlighted for the given [mode].
     *
     * Plugins for app-wide features ignore [tabId] and answer the same for every tab.
     *
     * @param tabId the tab that owns the menu icon
     * @param mode the current browser view mode
     */
    fun isHighlighted(tabId: String, mode: BrowserViewMode): Flow<Boolean>
}
