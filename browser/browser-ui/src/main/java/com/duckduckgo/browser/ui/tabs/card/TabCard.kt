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

package com.duckduckgo.browser.ui.tabs.card

/**
 * What a tab card shows, whichever screen it is on.
 *
 * @param title the resolved tab title. For [TabCardType.DUCK_AI_LIST] it is the chat title, shown under the Duck.ai label.
 * @param isAboutBlank whether the page is about:blank. [title] can't tell, because a resolved title can read the same.
 * @param previewFile the name of the saved preview, or null when there is none.
 */
data class TabCard(
    val tabId: String,
    val title: String,
    val url: String?,
    val previewFile: String?,
    val viewed: Boolean,
    val isAboutBlank: Boolean,
    val selection: Selection = Selection.None,
) {
    sealed interface Selection {
        /** The card can't be selected, and shows its close button. */
        data object None : Selection

        /** The card shows whether it is selected, instead of its close button. */
        data class Selectable(val isSelected: Boolean) : Selection
    }
}

enum class TabCardType {
    GRID,
    LIST,
    DUCK_AI_GRID,
    DUCK_AI_LIST,
    ;

    internal val isDuckAi: Boolean
        get() = this == DUCK_AI_GRID || this == DUCK_AI_LIST
}

/**
 * Keys of the change payload that [TabCardBinder.update] reads. Only the presence of a key matters, not its value.
 */
object TabCardDiffKeys {
    const val DIFF_KEY_TITLE = "title"
    const val DIFF_KEY_URL = "url"
    const val DIFF_KEY_PREVIEW = "previewImage"
    const val DIFF_KEY_VIEWED = "viewed"
    const val DIFF_KEY_SELECTION = "selection"
}
