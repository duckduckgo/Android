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

package com.duckduckgo.app.tabs.inactive

import com.duckduckgo.navigation.api.GlobalActivityStarter

/**
 * Finishes with [android.app.Activity.RESULT_OK] and one of these extras, or with no result when there is nothing left to show:
 * - [EXTRA_CLOSED_TAB_IDS]: the user closed all the inactive tabs. Those tabs are marked as deletable, and the caller owns offering
 *   Undo and deleting them.
 * - [EXTRA_UNDOABLE_TAB_ID]: the user closed this tab from its card and can still undo it. It is marked as deletable, and the caller
 *   owns offering Undo and deleting it.
 * - [EXTRA_OPENED_TAB_ID]: the user opened a tab. It is already selected, and the caller has to close to reveal the browser.
 * - [EXTRA_FIRE_ERROR_EVENT]: the tabs were deleted with the Fire Button, but their site data was not. The value is the
 *   [com.duckduckgo.dataclearing.api.fire.FireDialog] event, and the caller has to tell the user.
 */
data object InactiveTabsScreen : GlobalActivityStarter.ActivityParams {
    private fun readResolve(): Any = InactiveTabsScreen
}

data class InactiveTabsSettingsScreen(
    val source: InactiveTabsSettingsSource,
) : GlobalActivityStarter.ActivityParams

const val EXTRA_CLOSED_TAB_IDS = "closedTabIds"
const val EXTRA_UNDOABLE_TAB_ID = "undoableTabId"
const val EXTRA_OPENED_TAB_ID = "openedTabId"
const val EXTRA_FIRE_ERROR_EVENT = "fireErrorEvent"
