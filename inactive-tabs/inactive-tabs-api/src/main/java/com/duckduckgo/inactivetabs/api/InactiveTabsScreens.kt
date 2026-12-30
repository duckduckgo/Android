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

package com.duckduckgo.inactivetabs.api

import com.duckduckgo.navigation.api.GlobalActivityStarter

/**
 * Opens the Inactive Tabs view from the banner in the Tab Switcher.
 *
 * Start it for a result. With `RESULT_OK` the result has either [RESULT_CLOSED_TAB_IDS] or [RESULT_OPENED_TAB_ID].
 * With any other result code there is nothing to do.
 */
data object InactiveTabsScreen : GlobalActivityStarter.ActivityParams {
    /**
     * String array list with the ids of the tabs the user closed. They are already marked as deletable, but not deleted.
     * The caller offers Undo for exactly these tabs, and deletes them when Undo is no longer on offer.
     */
    const val RESULT_CLOSED_TAB_IDS = "RESULT_CLOSED_TAB_IDS"

    /** String with the id of the tab the user opened. It is already selected, so the caller only has to close to show it. */
    const val RESULT_OPENED_TAB_ID = "RESULT_OPENED_TAB_ID"

    private fun readResolve(): Any = InactiveTabsScreen
}

/**
 * Opens the Inactive Tabs settings.
 * @property source where the settings are opened from.
 */
data class InactiveTabsSettingsScreen(val source: Source) : GlobalActivityStarter.ActivityParams {
    /** The places that can open the Inactive Tabs settings. */
    enum class Source { GENERAL_SETTINGS, BANNER_MENU, INACTIVE_TABS_SCREEN }
}
