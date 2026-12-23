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

package com.duckduckgo.app.tabs.ui

import android.content.res.Resources
import com.duckduckgo.app.browser.R
import com.duckduckgo.app.tabs.ui.TabSwitcherItem.InactiveTabsBanner

/** The actions in the banner's long-press menu, which are also the banner's accessibility actions. */
enum class InactiveTabsBannerAction {
    RESTORE,
    CLOSE,
    DELETE,
    SETTINGS,
}

val InactiveTabsBanner.availableActions: List<InactiveTabsBannerAction>
    get() = InactiveTabsBannerAction.entries.filter { it != InactiveTabsBannerAction.DELETE || canDeleteSiteData }

fun InactiveTabsBannerAction.label(
    resources: Resources,
    tabCount: Int,
): String = when (this) {
    InactiveTabsBannerAction.RESTORE -> resources.getQuantityString(R.plurals.inactiveTabsBannerRestoreMenuItem, tabCount, tabCount)
    InactiveTabsBannerAction.CLOSE -> resources.getQuantityString(R.plurals.closeTabsMenuItem, tabCount, tabCount)
    InactiveTabsBannerAction.DELETE -> resources.getQuantityString(R.plurals.inactiveTabsBannerDeleteMenuItem, tabCount, tabCount)
    InactiveTabsBannerAction.SETTINGS -> resources.getString(R.string.inactiveTabsBannerSettingsMenuItem)
}

interface InactiveTabsBannerListener {
    fun onInactiveTabsBannerClicked()
    fun onInactiveTabsBannerLongClicked(banner: InactiveTabsBanner)
    fun onInactiveTabsBannerActionSelected(banner: InactiveTabsBanner, action: InactiveTabsBannerAction)
}
