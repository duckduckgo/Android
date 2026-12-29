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

package com.duckduckgo.browser.ui.tabs

import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.inactivetabs.api.InactiveTabs
import com.duckduckgo.inactivetabs.api.InactiveTabsState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

fun InactiveTabsState.inactiveTabIds(): Set<String> = when (this) {
    is InactiveTabsState.MoveAfter -> inactiveTabIds
    InactiveTabsState.NeverMove, InactiveTabsState.Unavailable -> emptySet()
}

/** The tabs that aren't inactive. Fire tabs never are, so this is safe to use in either browser mode. */
fun Flow<List<TabEntity>>.withoutInactive(inactiveTabs: InactiveTabs): Flow<List<TabEntity>> =
    combine(this, inactiveTabs.state) { tabs, state -> tabs.withoutInactive(state) }

fun List<TabEntity>.withoutInactive(state: InactiveTabsState): List<TabEntity> {
    val inactiveTabIds = state.inactiveTabIds()
    return filterNot { it.tabId in inactiveTabIds }
}
