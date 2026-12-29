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

/** The tabs the tab picker offers, which of them are attached already, and how many one message can carry. */
data class TabPickerContent(
    val candidates: List<TabAttachment>,
    val currentTabId: String,
    val attachedTabIds: Set<String>,
    val limit: Int,
)

/**
 * The [candidates] that match the picker's search [query], ordered as on iOS: a tab whose title and URL both match comes
 * first, then title matches, then URL matches, each group in the order given. The current tab leads whenever it matches.
 */
fun filterTabPickerCandidates(
    candidates: List<TabAttachment>,
    query: String,
    currentTabId: String?,
): List<TabAttachment> {
    if (query.isEmpty()) return candidates
    return candidates
        .map { tab ->
            val titleScore = if (tab.title.contains(query, ignoreCase = true)) 2 else 0
            val urlScore = if (tab.url.contains(query, ignoreCase = true)) 1 else 0
            tab to titleScore + urlScore
        }
        .filter { (_, score) -> score > 0 }
        .sortedByDescending { (_, score) -> score }
        .map { (tab, _) -> tab }
        .sortedByDescending { it.tabId == currentTabId }
}
