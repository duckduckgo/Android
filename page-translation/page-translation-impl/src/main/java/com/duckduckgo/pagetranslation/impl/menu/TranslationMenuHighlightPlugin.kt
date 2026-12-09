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

package com.duckduckgo.pagetranslation.impl.menu

import com.duckduckgo.app.browser.menu.BrowserMenuHighlightPlugin
import com.duckduckgo.app.browser.menu.BrowserViewMode
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.binding
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import javax.inject.Inject

@ContributesIntoSet(AppScope::class, binding = binding<BrowserMenuHighlightPlugin>())
class TranslationMenuHighlightPlugin @Inject constructor(
    private val tabMenus: TabMenus,
) : BrowserMenuHighlightPlugin {

    override fun isHighlighted(tabId: String, mode: BrowserViewMode): Flow<Boolean> {
        if (mode == BrowserViewMode.CustomTab) return flowOf(false)
        return tabMenus.viewState(tabId).map { (it as? TranslationMenuViewState.ShowOriginal)?.showDot == true }.distinctUntilChanged()
    }
}
