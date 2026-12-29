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

import kotlinx.coroutines.flow.Flow

/** Tells which tabs are inactive, so screens can leave them out of tab lists and counts. Inactive tabs are hidden, never deleted. */
interface InactiveTabs {
    /** The current setting and the tabs that are inactive now. Emits again when either changes. */
    val state: Flow<InactiveTabsState>

    /** True when there are inactive tabs and the first-time tip hasn't been shown yet. */
    val shouldShowFirstTimeTip: Flow<Boolean>

    /** Call when the tip is shown, so it doesn't show again on a later visit. */
    suspend fun onFirstTimeTipShown()
}

/** Whether tabs can become inactive, and which ones are. */
sealed interface InactiveTabsState {
    /** The feature isn't available. */
    data object Unavailable : InactiveTabsState

    /** The user chose never to move tabs to Inactive Tabs. */
    data object NeverMove : InactiveTabsState

    /**
     * Tabs move to Inactive Tabs after [days] days without use.
     * @property inactiveTabIds regular-mode tabs that are inactive now. Can be empty. Never includes the selected tab.
     */
    data class MoveAfter(
        val days: Int,
        val inactiveTabIds: Set<String>,
    ) : InactiveTabsState
}
