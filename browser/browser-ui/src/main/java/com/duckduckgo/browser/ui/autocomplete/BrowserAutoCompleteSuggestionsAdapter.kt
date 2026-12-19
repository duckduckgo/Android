/*
 * Copyright (c) 2025 DuckDuckGo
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

package com.duckduckgo.browser.ui.autocomplete

import android.view.View
import android.view.ViewGroup
import androidx.annotation.UiThread
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.duckduckgo.app.browser.omnibar.OmnibarType
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteSuggestion
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteSuggestion.AutoCompleteDefaultSuggestion
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteSuggestion.AutoCompleteHistoryRelatedSuggestion.AutoCompleteHistorySearchSuggestion
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteSuggestion.AutoCompleteHistoryRelatedSuggestion.AutoCompleteHistorySuggestion
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteSuggestion.AutoCompleteSearchSuggestion
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteSuggestion.AutoCompleteUrlSuggestion
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteSuggestion.AutoCompleteUrlSuggestion.AutoCompleteBookmarkSuggestion
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteSuggestion.AutoCompleteUrlSuggestion.AutoCompleteSwitchToTabSuggestion
import com.duckduckgo.browser.ui.R
import com.duckduckgo.browser.ui.autocomplete.AutoCompleteViewHolder.EmptySuggestionViewHolder

private sealed interface AutoCompleteItem {
    data class Suggestion(
        val value: AutoCompleteSuggestion,
    ) : AutoCompleteItem

    data object Divider : AutoCompleteItem
}

private val AutoCompleteSuggestion.isSearchItem: Boolean
    get() = this is AutoCompleteSearchSuggestion && !this.isAllowedInTopHits

class BrowserAutoCompleteSuggestionsAdapter(
    private val immediateSearchClickListener: (AutoCompleteSuggestion) -> Unit,
    private val editableSearchClickListener: (AutoCompleteSuggestion) -> Unit,
    private val autoCompleteDeleteClickListener: (AutoCompleteSuggestion) -> Unit,
    omnibarType: OmnibarType,
    private val hideEditQueryArrow: Boolean = false,
    private val hideSectionDividers: Boolean = false,
    private var isDeleteButtonVisible: Boolean = true,
) : RecyclerView.Adapter<AutoCompleteViewHolder>() {
    private val viewHolderFactoryMap: Map<Int, SuggestionViewHolderFactory> =
        mapOf(
            Type.EMPTY_TYPE to EmptySuggestionViewHolderFactory(),
            Type.SUGGESTION_TYPE to SearchSuggestionViewHolderFactory(omnibarType),
            Type.BOOKMARK_TYPE to BookmarkSuggestionViewHolderFactory(),
            Type.HISTORY_TYPE to HistorySuggestionViewHolderFactory(),
            Type.HISTORY_SEARCH_TYPE to HistorySearchSuggestionViewHolderFactory(),
            Type.DEFAULT_TYPE to DefaultSuggestionViewHolderFactory(omnibarType),
            Type.SWITCH_TO_TAB_TYPE to SwitchToTabSuggestionViewHolderFactory(),
            Type.DIVIDER_TYPE to DividerViewHolderFactory(),
            Type.DUCK_AI_PROMPT_TYPE to DuckAIPromptSuggestionViewHolderFactory(::duckAiPromptRowStyle) { listAppearance },
            Type.DEVICE_APP to DeviceAppSuggestionViewHolderFactory(),
        )

    private var phrase = ""
    private var isAskDuckAiHighlightEnabled = false
    private var listAppearance = 0
    private var items: List<AutoCompleteItem> = emptyList()

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): AutoCompleteViewHolder = viewHolderFactoryMap.getValue(viewType).onCreateViewHolder(parent)

    override fun getItemViewType(position: Int): Int {
        if (items.isEmpty() && phrase.isNotBlank()) {
            return Type.EMPTY_TYPE
        }

        return when (val item = items[position]) {
            is AutoCompleteItem.Divider -> Type.DIVIDER_TYPE
            is AutoCompleteItem.Suggestion ->
                when (item.value) {
                    is AutoCompleteBookmarkSuggestion -> Type.BOOKMARK_TYPE
                    is AutoCompleteHistorySuggestion -> Type.HISTORY_TYPE
                    is AutoCompleteHistorySearchSuggestion -> Type.HISTORY_SEARCH_TYPE
                    is AutoCompleteDefaultSuggestion -> Type.DEFAULT_TYPE
                    is AutoCompleteSwitchToTabSuggestion -> Type.SWITCH_TO_TAB_TYPE
                    is AutoCompleteUrlSuggestion -> Type.SWITCH_TO_TAB_TYPE
                    is AutoCompleteSuggestion.AutoCompleteDuckAIPrompt -> Type.DUCK_AI_PROMPT_TYPE
                    is AutoCompleteSuggestion.AutoCompleteDeviceAppSuggestion -> Type.DEVICE_APP
                    else -> Type.SUGGESTION_TYPE
                }
        }
    }

    override fun onBindViewHolder(
        holder: AutoCompleteViewHolder,
        position: Int,
    ) {
        if (holder is EmptySuggestionViewHolder) return

        when (val item = items[position]) {
            AutoCompleteItem.Divider -> return
            is AutoCompleteItem.Suggestion -> {
                viewHolderFactoryMap
                    .getValue(getItemViewType(position))
                    .onBindViewHolder(
                        holder,
                        item.value,
                        phrase,
                        immediateSearchClickListener,
                        editableSearchClickListener,
                        autoCompleteDeleteClickListener,
                    )
                if (hideEditQueryArrow) {
                    holder.itemView.findViewById<View>(R.id.editQueryImage)?.visibility = View.GONE
                }
                val deleteButton = holder.itemView.findViewById<View>(R.id.deleteSuggestionButton)
                deleteButton?.isVisible = isDeleteButtonVisible
                if (deleteButton != null && !isDeleteButtonVisible) {
                    // Kill switch off: restore the legacy long-press-to-delete on history rows.
                    holder.itemView.setOnLongClickListener {
                        autoCompleteDeleteClickListener(item.value)
                        true
                    }
                }
            }
        }
    }

    override fun onViewRecycled(holder: AutoCompleteViewHolder) {
        (holder as? AutoCompleteViewHolder.DuckAIPromptViewHolder)?.onRecycled()
    }

    override fun getItemCount(): Int {
        if (items.isEmpty() && phrase.isNotBlank()) {
            return 1 // Empty ViewHolder
        }
        return items.size
    }

    @UiThread
    fun setDeleteButtonVisible(visible: Boolean) {
        if (isDeleteButtonVisible != visible) {
            isDeleteButtonVisible = visible
            notifyDataSetChanged()
        }
    }

    @UiThread
    fun setAskDuckAiHighlightEnabled(enabled: Boolean) {
        if (isAskDuckAiHighlightEnabled != enabled) {
            isAskDuckAiHighlightEnabled = enabled
            notifyDataSetChanged()
        }
    }

    /**
     * Call when the list becomes visible after being hidden, so rows show their final style instead of animating
     * from what the previous appearance showed.
     */
    @UiThread
    fun onListShown() {
        listAppearance++
    }

    @UiThread
    fun updateData(
        newPhrase: String,
        newSuggestions: List<AutoCompleteSuggestion>,
    ) {
        if (phrase == newPhrase && getSuggestions() == newSuggestions) return
        phrase = newPhrase
        items = createItemsWithDividers(newSuggestions)
        notifyDataSetChanged()
    }

    private fun duckAiPromptRowStyle(): DuckAiPromptRowStyle =
        when {
            !isAskDuckAiHighlightEnabled -> DuckAiPromptRowStyle.QUERY_FIRST
            items.count { it is AutoCompleteItem.Suggestion } < MIN_SUGGESTIONS_FOR_ONE_COLOUR_LOGO -> DuckAiPromptRowStyle.ASK_FIRST_FULL_COLOUR_LOGO
            else -> DuckAiPromptRowStyle.ASK_FIRST
        }

    private fun getSuggestions() =
        items
            .filterIsInstance<AutoCompleteItem.Suggestion>()
            .map { it.value }

    private fun createItemsWithDividers(suggestions: List<AutoCompleteSuggestion>): List<AutoCompleteItem> =
        buildList {
            suggestions.zipWithNext { current, next ->
                add(AutoCompleteItem.Suggestion(current))
                if (needsDivider(current, next)) add(AutoCompleteItem.Divider)
            }
            if (suggestions.isNotEmpty()) add(AutoCompleteItem.Suggestion(suggestions.last()))
        }

    private fun needsDivider(
        current: AutoCompleteSuggestion,
        next: AutoCompleteSuggestion,
    ): Boolean = !hideSectionDividers && (
        (current.isSearchItem != next.isSearchItem) ||
            (current is AutoCompleteSuggestion.AutoCompleteDeviceAppSuggestion) != (next is AutoCompleteSuggestion.AutoCompleteDeviceAppSuggestion)
        )

    private companion object {
        const val MIN_SUGGESTIONS_FOR_ONE_COLOUR_LOGO = 5
    }

    object Type {
        const val EMPTY_TYPE = 1
        const val SUGGESTION_TYPE = 2
        const val BOOKMARK_TYPE = 3
        const val HISTORY_TYPE = 4
        const val HISTORY_SEARCH_TYPE = 5
        const val DEFAULT_TYPE = 7
        const val SWITCH_TO_TAB_TYPE = 8
        const val DIVIDER_TYPE = 9
        const val DUCK_AI_PROMPT_TYPE = 10
        const val DEVICE_APP = 11
    }
}
