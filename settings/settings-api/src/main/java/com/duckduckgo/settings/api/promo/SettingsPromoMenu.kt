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

package com.duckduckgo.settings.api.promo

import com.duckduckgo.app.browser.menu.BrowserViewMode

/** The browser menu's side of the live promo. */
interface SettingsPromoMenu {

    /**
     * Whether the menu's Settings button shows the promo dot. Called synchronously by the browser menu view-state
     * factory each time it builds a menu, so it returns a cached value and never blocks.
     */
    fun showSettingsDot(): Boolean

    /**
     * Called by the browser menu acknowledgement each time the menu is shown in [mode]. Clears the promo's
     * menu-button dot in the modes that show it. It never ends the promo.
     */
    fun onMenuOpened(mode: BrowserViewMode)
}
