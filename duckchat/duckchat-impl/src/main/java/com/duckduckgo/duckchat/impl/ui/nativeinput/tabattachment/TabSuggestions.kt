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

package com.duckduckgo.duckchat.impl.ui.nativeinput.tabattachment

/** A tab offered for an `@` mention. [enabled] is false when the tab is listed but can't be attached. */
data class TabSuggestion(
    val tab: TabAttachment,
    val enabled: Boolean,
)

const val MAX_TAB_SUGGESTIONS = 5

/**
 * The tabs to offer for the `@` [query], from [candidates] in most-recently-used order, best first. The list shows the first
 * [MAX_TAB_SUGGESTIONS] of them that can be attached.
 *
 * Attached tabs are left out. A tab matches when its title or URL contains [query], title matches first, and the current tab
 * leads whenever it is listed. Once [limit] tabs are attached the rows stay visible but disabled.
 */
fun tabSuggestions(
    candidates: List<TabAttachment>,
    currentTabId: String?,
    attachedTabIds: Set<String>,
    query: String,
    limit: Int,
): List<TabSuggestion> {
    val available = candidates.filterNot { it.tabId in attachedTabIds }
    val matching = if (query.isEmpty()) {
        available
    } else {
        val (titleMatches, others) = available.partition { it.title.contains(query, ignoreCase = true) }
        titleMatches + others.filter { it.url.contains(query, ignoreCase = true) }
    }
    val enabled = attachedTabIds.size < limit
    return matching
        .sortedByDescending { it.tabId == currentTabId }
        .map { TabSuggestion(tab = it, enabled = enabled) }
}
