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

package com.duckduckgo.settings.impl.promo

import com.duckduckgo.app.browser.menu.BrowserMenuHighlightPlugin
import com.duckduckgo.app.browser.menu.BrowserViewMode
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.settings.api.promo.SettingsPromoMenu
import com.duckduckgo.settings.impl.promo.SettingsPromoState.Showing
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class, binding = binding<SettingsPromoMenu>())
@ContributesIntoSet(AppScope::class, binding = binding<BrowserMenuHighlightPlugin>())
class SettingsPromoMenuHighlightPlugin @Inject constructor(
    private val engine: SettingsPromoEngine,
    @AppCoroutineScope private val appScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
) : BrowserMenuHighlightPlugin, SettingsPromoMenu {

    override fun isHighlighted(tabId: String, mode: BrowserViewMode): Flow<Boolean> {
        if (mode !in MENU_BUTTON_DOT_MODES) return flowOf(false)
        return engine.state.map { (it as? Showing)?.showMenuButtonDot == true }.distinctUntilChanged()
    }

    override fun showSettingsDot(): Boolean = (engine.state.value as? Showing)?.showSettingsDot == true

    override fun onMenuOpened(mode: BrowserViewMode) {
        if (mode !in MENU_BUTTON_DOT_MODES) return
        appScope.launch(dispatchers.io()) { engine.clearMenuButtonDot() }
    }

    private companion object {
        val MENU_BUTTON_DOT_MODES = setOf(BrowserViewMode.Browser, BrowserViewMode.NewTab)
    }
}
