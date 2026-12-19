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

import android.animation.Animator
import android.animation.ObjectAnimator
import android.content.pm.PackageManager.NameNotFoundException
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.duckduckgo.app.browser.omnibar.OmnibarType
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteSuggestion
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteSuggestion.AutoCompleteDefaultSuggestion
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteSuggestion.AutoCompleteHistoryRelatedSuggestion.AutoCompleteHistorySearchSuggestion
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteSuggestion.AutoCompleteHistoryRelatedSuggestion.AutoCompleteHistorySuggestion
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteSuggestion.AutoCompleteSearchSuggestion
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteSuggestion.AutoCompleteUrlSuggestion.AutoCompleteBookmarkSuggestion
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteSuggestion.AutoCompleteUrlSuggestion.AutoCompleteSwitchToTabSuggestion
import com.duckduckgo.browser.ui.R
import com.duckduckgo.browser.ui.databinding.ItemAutocompleteBookmarkSuggestionBinding
import com.duckduckgo.browser.ui.databinding.ItemAutocompleteDefaultBinding
import com.duckduckgo.browser.ui.databinding.ItemAutocompleteDeviceAppSuggestionBinding
import com.duckduckgo.browser.ui.databinding.ItemAutocompleteDividerBinding
import com.duckduckgo.browser.ui.databinding.ItemAutocompleteDuckaiSuggestionBinding
import com.duckduckgo.browser.ui.databinding.ItemAutocompleteHistorySearchSuggestionBinding
import com.duckduckgo.browser.ui.databinding.ItemAutocompleteHistorySuggestionBinding
import com.duckduckgo.browser.ui.databinding.ItemAutocompleteSearchSuggestionBinding
import com.duckduckgo.browser.ui.databinding.ItemAutocompleteSwitchToTabSuggestionBinding
import com.duckduckgo.common.ui.isInNightMode
import com.duckduckgo.common.ui.view.text.DaxTextView.TextType
import com.duckduckgo.mobile.android.R as CommonR

interface SuggestionViewHolderFactory {
    fun onCreateViewHolder(parent: ViewGroup): AutoCompleteViewHolder

    fun onBindViewHolder(
        holder: AutoCompleteViewHolder,
        suggestion: AutoCompleteSuggestion,
        query: String,
        immediateSearchClickListener: (AutoCompleteSuggestion) -> Unit,
        editableSearchClickListener: (AutoCompleteSuggestion) -> Unit,
        deleteClickListener: (AutoCompleteSuggestion) -> Unit = {},
    )
}

class SearchSuggestionViewHolderFactory(
    private val omnibarType: OmnibarType,
) : SuggestionViewHolderFactory {
    override fun onCreateViewHolder(parent: ViewGroup): AutoCompleteViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        val binding = ItemAutocompleteSearchSuggestionBinding.inflate(inflater, parent, false)
        return AutoCompleteViewHolder.SearchSuggestionViewHolder(binding)
    }

    override fun onBindViewHolder(
        holder: AutoCompleteViewHolder,
        suggestion: AutoCompleteSuggestion,
        query: String,
        immediateSearchClickListener: (AutoCompleteSuggestion) -> Unit,
        editableSearchClickListener: (AutoCompleteSuggestion) -> Unit,
        deleteClickListener: (AutoCompleteSuggestion) -> Unit,
    ) {
        val searchSuggestionViewHolder = holder as AutoCompleteViewHolder.SearchSuggestionViewHolder
        searchSuggestionViewHolder.bind(
            suggestion as AutoCompleteSearchSuggestion,
            query,
            immediateSearchClickListener,
            editableSearchClickListener,
            omnibarType,
        )
    }
}

class HistorySuggestionViewHolderFactory : SuggestionViewHolderFactory {
    override fun onCreateViewHolder(parent: ViewGroup): AutoCompleteViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        val binding = ItemAutocompleteHistorySuggestionBinding.inflate(inflater, parent, false)
        return AutoCompleteViewHolder.HistorySuggestionViewHolder(binding)
    }

    override fun onBindViewHolder(
        holder: AutoCompleteViewHolder,
        suggestion: AutoCompleteSuggestion,
        query: String,
        immediateSearchClickListener: (AutoCompleteSuggestion) -> Unit,
        editableSearchClickListener: (AutoCompleteSuggestion) -> Unit,
        deleteClickListener: (AutoCompleteSuggestion) -> Unit,
    ) {
        val searchSuggestionViewHolder = holder as AutoCompleteViewHolder.HistorySuggestionViewHolder
        searchSuggestionViewHolder.bind(
            suggestion as AutoCompleteHistorySuggestion,
            immediateSearchClickListener,
            deleteClickListener,
        )
    }
}

class HistorySearchSuggestionViewHolderFactory : SuggestionViewHolderFactory {
    override fun onCreateViewHolder(parent: ViewGroup): AutoCompleteViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        val binding = ItemAutocompleteHistorySearchSuggestionBinding.inflate(inflater, parent, false)
        return AutoCompleteViewHolder.HistorySearchSuggestionViewHolder(binding)
    }

    override fun onBindViewHolder(
        holder: AutoCompleteViewHolder,
        suggestion: AutoCompleteSuggestion,
        query: String,
        immediateSearchClickListener: (AutoCompleteSuggestion) -> Unit,
        editableSearchClickListener: (AutoCompleteSuggestion) -> Unit,
        deleteClickListener: (AutoCompleteSuggestion) -> Unit,
    ) {
        val historySearchSuggestionViewHolder = holder as AutoCompleteViewHolder.HistorySearchSuggestionViewHolder
        historySearchSuggestionViewHolder.bind(
            suggestion as AutoCompleteHistorySearchSuggestion,
            immediateSearchClickListener,
            deleteClickListener,
        )
    }
}

class BookmarkSuggestionViewHolderFactory : SuggestionViewHolderFactory {
    override fun onCreateViewHolder(parent: ViewGroup): AutoCompleteViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        val binding = ItemAutocompleteBookmarkSuggestionBinding.inflate(inflater, parent, false)
        return AutoCompleteViewHolder.BookmarkSuggestionViewHolder(binding)
    }

    override fun onBindViewHolder(
        holder: AutoCompleteViewHolder,
        suggestion: AutoCompleteSuggestion,
        query: String,
        immediateSearchClickListener: (AutoCompleteSuggestion) -> Unit,
        editableSearchClickListener: (AutoCompleteSuggestion) -> Unit,
        deleteClickListener: (AutoCompleteSuggestion) -> Unit,
    ) {
        val bookmarkSuggestionViewHolder = holder as AutoCompleteViewHolder.BookmarkSuggestionViewHolder
        bookmarkSuggestionViewHolder.bind(
            suggestion as AutoCompleteBookmarkSuggestion,
            immediateSearchClickListener,
        )
    }
}

class SwitchToTabSuggestionViewHolderFactory : SuggestionViewHolderFactory {
    override fun onCreateViewHolder(parent: ViewGroup): AutoCompleteViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        val binding = ItemAutocompleteSwitchToTabSuggestionBinding.inflate(inflater, parent, false)
        return AutoCompleteViewHolder.SwitchToTabSuggestionViewHolder(binding)
    }

    override fun onBindViewHolder(
        holder: AutoCompleteViewHolder,
        suggestion: AutoCompleteSuggestion,
        query: String,
        immediateSearchClickListener: (AutoCompleteSuggestion) -> Unit,
        editableSearchClickListener: (AutoCompleteSuggestion) -> Unit,
        deleteClickListener: (AutoCompleteSuggestion) -> Unit,
    ) {
        val switchToTabSuggestionViewHolder = holder as AutoCompleteViewHolder.SwitchToTabSuggestionViewHolder
        switchToTabSuggestionViewHolder.bind(
            suggestion as AutoCompleteSwitchToTabSuggestion,
            immediateSearchClickListener,
        )
    }
}

class EmptySuggestionViewHolderFactory : SuggestionViewHolderFactory {
    override fun onCreateViewHolder(parent: ViewGroup): AutoCompleteViewHolder {
        val view = View(parent.context)
        view.layoutParams =
            RecyclerView.LayoutParams(
                RecyclerView.LayoutParams.MATCH_PARENT,
                RecyclerView.LayoutParams.WRAP_CONTENT,
            )
        return AutoCompleteViewHolder.EmptySuggestionViewHolder(view)
    }

    override fun onBindViewHolder(
        holder: AutoCompleteViewHolder,
        suggestion: AutoCompleteSuggestion,
        query: String,
        immediateSearchClickListener: (AutoCompleteSuggestion) -> Unit,
        editableSearchClickListener: (AutoCompleteSuggestion) -> Unit,
        deleteClickListener: (AutoCompleteSuggestion) -> Unit,
    ) {
        // do nothing
    }
}

class DefaultSuggestionViewHolderFactory(
    private val omnibarType: OmnibarType,
) : SuggestionViewHolderFactory {
    override fun onCreateViewHolder(parent: ViewGroup): AutoCompleteViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return AutoCompleteViewHolder.DefaultSuggestionViewHolder(
            ItemAutocompleteDefaultBinding.inflate(
                inflater,
                parent,
                false,
            ),
        )
    }

    override fun onBindViewHolder(
        holder: AutoCompleteViewHolder,
        suggestion: AutoCompleteSuggestion,
        query: String,
        immediateSearchClickListener: (AutoCompleteSuggestion) -> Unit,
        editableSearchClickListener: (AutoCompleteSuggestion) -> Unit,
        deleteClickListener: (AutoCompleteSuggestion) -> Unit,
    ) {
        val viewholder = holder as AutoCompleteViewHolder.DefaultSuggestionViewHolder
        viewholder.bind(suggestion as AutoCompleteDefaultSuggestion, query, immediateSearchClickListener, omnibarType)
    }
}

class DividerViewHolderFactory : SuggestionViewHolderFactory {
    override fun onCreateViewHolder(parent: ViewGroup): AutoCompleteViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        val binding = ItemAutocompleteDividerBinding.inflate(inflater, parent, false)
        return AutoCompleteViewHolder.DividerViewHolder(binding)
    }

    override fun onBindViewHolder(
        holder: AutoCompleteViewHolder,
        suggestion: AutoCompleteSuggestion,
        query: String,
        immediateSearchClickListener: (AutoCompleteSuggestion) -> Unit,
        editableSearchClickListener: (AutoCompleteSuggestion) -> Unit,
        deleteClickListener: (AutoCompleteSuggestion) -> Unit,
    ) {
        // do nothing
    }
}

class DuckAIPromptSuggestionViewHolderFactory internal constructor(
    private val rowStyle: () -> DuckAiPromptRowStyle,
    private val listAppearance: () -> Int,
) : SuggestionViewHolderFactory {
    override fun onCreateViewHolder(parent: ViewGroup): AutoCompleteViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        val binding = ItemAutocompleteDuckaiSuggestionBinding.inflate(inflater, parent, false)
        return AutoCompleteViewHolder.DuckAIPromptViewHolder(binding)
    }

    override fun onBindViewHolder(
        holder: AutoCompleteViewHolder,
        suggestion: AutoCompleteSuggestion,
        query: String,
        immediateSearchClickListener: (AutoCompleteSuggestion) -> Unit,
        editableSearchClickListener: (AutoCompleteSuggestion) -> Unit,
        deleteClickListener: (AutoCompleteSuggestion) -> Unit,
    ) {
        val viewHolder = holder as AutoCompleteViewHolder.DuckAIPromptViewHolder
        viewHolder.bind(
            suggestion as AutoCompleteSuggestion.AutoCompleteDuckAIPrompt,
            rowStyle(),
            listAppearance(),
            immediateSearchClickListener,
        )
    }
}

class DeviceAppSuggestionViewHolderFactory : SuggestionViewHolderFactory {
    override fun onCreateViewHolder(parent: ViewGroup): AutoCompleteViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        val binding = ItemAutocompleteDeviceAppSuggestionBinding.inflate(inflater, parent, false)
        return AutoCompleteViewHolder.DeviceAppViewHolder(binding)
    }

    override fun onBindViewHolder(
        holder: AutoCompleteViewHolder,
        suggestion: AutoCompleteSuggestion,
        query: String,
        immediateSearchClickListener: (AutoCompleteSuggestion) -> Unit,
        editableSearchClickListener: (AutoCompleteSuggestion) -> Unit,
        deleteClickListener: (AutoCompleteSuggestion) -> Unit,
    ) {
        val viewHolder = holder as AutoCompleteViewHolder.DeviceAppViewHolder
        viewHolder.bind(
            suggestion as AutoCompleteSuggestion.AutoCompleteDeviceAppSuggestion,
            immediateSearchClickListener,
        )
    }
}

private fun boldSuggestionSuffix(phrase: String, query: String): CharSequence {
    if (query.isBlank() || !phrase.startsWith(query, ignoreCase = true)) return phrase
    val suffixStart = query.length
    if (suffixStart >= phrase.length) return phrase
    return SpannableStringBuilder(phrase).apply {
        setSpan(StyleSpan(Typeface.BOLD), suffixStart, phrase.length, SpannableStringBuilder.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
}

sealed class AutoCompleteViewHolder(
    itemView: View,
) : RecyclerView.ViewHolder(itemView) {
    class SearchSuggestionViewHolder(
        val binding: ItemAutocompleteSearchSuggestionBinding,
    ) : AutoCompleteViewHolder(binding.root) {
        fun bind(
            item: AutoCompleteSearchSuggestion,
            query: String,
            immediateSearchListener: (AutoCompleteSuggestion) -> Unit,
            editableSearchClickListener: (AutoCompleteSuggestion) -> Unit,
            omnibarType: OmnibarType,
        ) = with(binding) {
            phrase.text = boldSuggestionSuffix(item.phrase, query)

            val phraseOrUrlImage =
                if (item.isUrl) com.duckduckgo.mobile.android.R.drawable.ic_globe_24 else com.duckduckgo.mobile.android.R.drawable.ic_find_search_24
            phraseOrUrlIndicator.setImageResource(phraseOrUrlImage)

            editQueryImage.setOnClickListener { editableSearchClickListener(item) }
            root.setOnClickListener { immediateSearchListener(item) }

            if (omnibarType == OmnibarType.SINGLE_BOTTOM) {
                editQueryImage.setImageResource(R.drawable.ic_arrow_circle_down_left_16)
            }
        }
    }

    class HistorySearchSuggestionViewHolder(
        val binding: ItemAutocompleteHistorySearchSuggestionBinding,
    ) : AutoCompleteViewHolder(binding.root) {
        fun bind(
            item: AutoCompleteHistorySearchSuggestion,
            immediateSearchListener: (AutoCompleteSuggestion) -> Unit,
            deleteClickListener: (AutoCompleteSuggestion) -> Unit,
        ) = with(binding) {
            phrase.text = item.phrase

            root.setOnClickListener { immediateSearchListener(item) }
            deleteSuggestionButton.setOnClickListener { deleteClickListener(item) }
        }
    }

    class BookmarkSuggestionViewHolder(
        val binding: ItemAutocompleteBookmarkSuggestionBinding,
    ) : AutoCompleteViewHolder(binding.root) {
        fun bind(
            item: AutoCompleteBookmarkSuggestion,
            immediateSearchListener: (AutoCompleteSuggestion) -> Unit,
        ) = with(binding) {
            title.text = item.title
            url.text = item.phrase

            bookmarkIndicator.setImageResource(if (item.isFavorite) R.drawable.ic_bookmark_favorite_24 else CommonR.drawable.ic_bookmark_24)
            root.setOnClickListener { immediateSearchListener(item) }
        }
    }

    class HistorySuggestionViewHolder(
        val binding: ItemAutocompleteHistorySuggestionBinding,
    ) : AutoCompleteViewHolder(binding.root) {
        fun bind(
            item: AutoCompleteHistorySuggestion,
            immediateSearchListener: (AutoCompleteSuggestion) -> Unit,
            deleteClickListener: (AutoCompleteSuggestion) -> Unit,
        ) = with(binding) {
            title.text = item.title
            url.text = item.phrase

            root.setOnClickListener { immediateSearchListener(item) }
            deleteSuggestionButton.setOnClickListener { deleteClickListener(item) }
        }
    }

    class SwitchToTabSuggestionViewHolder(
        val binding: ItemAutocompleteSwitchToTabSuggestionBinding,
    ) : AutoCompleteViewHolder(binding.root) {
        fun bind(
            item: AutoCompleteSwitchToTabSuggestion,
            immediateSearchListener: (AutoCompleteSuggestion) -> Unit,
        ) = with(binding) {
            title.text = item.title
            url.text = root.context.getString(R.string.autocompleteSwitchToTab, item.phrase)

            root.setOnClickListener { immediateSearchListener(item) }
        }
    }

    class EmptySuggestionViewHolder(
        view: View,
    ) : AutoCompleteViewHolder(view)

    class DividerViewHolder(
        val binding: ItemAutocompleteDividerBinding,
    ) : AutoCompleteViewHolder(binding.root)

    class DefaultSuggestionViewHolder(
        val binding: ItemAutocompleteDefaultBinding,
    ) : AutoCompleteViewHolder(binding.root) {
        fun bind(
            item: AutoCompleteDefaultSuggestion,
            query: String,
            immediateSearchListener: (AutoCompleteSuggestion) -> Unit,
            omnibarType: OmnibarType,
        ) {
            binding.phrase.text = boldSuggestionSuffix(item.phrase, query)
            binding.root.setOnClickListener { immediateSearchListener(item) }

            if (omnibarType == OmnibarType.SINGLE_BOTTOM) {
                binding.editQueryImage.setImageResource(R.drawable.ic_arrow_circle_down_left_16)
            }
        }
    }

    class DuckAIPromptViewHolder(
        val binding: ItemAutocompleteDuckaiSuggestionBinding,
    ) : AutoCompleteViewHolder(binding.root) {
        private var logoFade: Animator? = null
        private var boundStyle: DuckAiPromptRowStyle? = null
        private var boundListAppearance: Int? = null

        internal fun bind(
            item: AutoCompleteSuggestion.AutoCompleteDuckAIPrompt,
            style: DuckAiPromptRowStyle,
            listAppearance: Int,
            itemClickListener: (AutoCompleteSuggestion) -> Unit,
        ) = with(binding) {
            logoFade?.cancel()
            logoFade = null
            val previousStyle = boundStyle.takeIf { boundListAppearance == listAppearance }
            boundStyle = style
            boundListAppearance = listAppearance
            when (style) {
                DuckAiPromptRowStyle.QUERY_FIRST -> {
                    duckAIIndicator.setImageResource(CommonR.drawable.ic_ai_chat_24)
                    duckAILogoFullColour.isVisible = false
                    title.text = item.phrase
                    message.setText(R.string.autocompleteDuckAiPrompt)
                    message.setTextColorStateList(TextType.Secondary)
                }
                DuckAiPromptRowStyle.ASK_FIRST,
                DuckAiPromptRowStyle.ASK_FIRST_FULL_COLOUR_LOGO,
                -> {
                    duckAIIndicator.setImageResource(oneColourLogo())
                    duckAILogoFullColour.isVisible = true
                    title.setText(R.string.autocompleteDuckAiPrompt)
                    message.text = item.phrase
                    message.setTextColorStateList(TextType.Primary)
                    showFullColourLogo(fullColour = style == DuckAiPromptRowStyle.ASK_FIRST_FULL_COLOUR_LOGO, previousStyle)
                }
            }

            root.setOnClickListener { itemClickListener(item) }
        }

        fun onRecycled() {
            logoFade?.cancel()
            logoFade = null
        }

        // Design wants the filled Dax on dark so the one colour logo keeps its tint as it fades into the full colour one.
        // The in-app theme can differ from the system's, so read the row's theme; isLightTheme only resolves from API 29.
        private fun oneColourLogo(): Int {
            val context = binding.root.context
            val isLightTheme = TypedValue()
            val isDarkTheme = if (context.theme.resolveAttribute(android.R.attr.isLightTheme, isLightTheme, true)) {
                isLightTheme.data == 0
            } else {
                context.isInNightMode()
            }
            return if (isDarkTheme) R.drawable.ic_duck_ai_on_dark_24 else CommonR.drawable.ic_duck_ai_menu_logo_24
        }

        private fun showFullColourLogo(
            fullColour: Boolean,
            previousStyle: DuckAiPromptRowStyle?,
        ) {
            val logo = binding.duckAILogoFullColour
            val targetAlpha = if (fullColour) 1f else 0f
            val wasAskFirst = previousStyle == DuckAiPromptRowStyle.ASK_FIRST || previousStyle == DuckAiPromptRowStyle.ASK_FIRST_FULL_COLOUR_LOGO
            // Fade only while this row stays on screen in the Ask Duck.ai layout; a new, restyled or reshown row snaps.
            if (wasAskFirst && logo.alpha != targetAlpha) {
                logoFade = ObjectAnimator.ofFloat(logo, View.ALPHA, targetAlpha).apply {
                    duration = LOGO_FADE_DURATION_MS
                    interpolator = DecelerateInterpolator()
                    start()
                }
            } else {
                logo.alpha = targetAlpha
            }
        }

        private companion object {
            const val LOGO_FADE_DURATION_MS = 400L
        }
    }

    class DeviceAppViewHolder(
        val binding: ItemAutocompleteDeviceAppSuggestionBinding,
    ) : AutoCompleteViewHolder(binding.root) {
        fun bind(
            item: AutoCompleteSuggestion.AutoCompleteDeviceAppSuggestion,
            itemClickListener: (AutoCompleteSuggestion) -> Unit,
        ) = with(binding) {
            binding.title.text = item.shortName
            try {
                val drawable = item.retrieveIcon(binding.icon.context.packageManager)
                binding.icon.setImageDrawable(drawable)
            } catch (e: NameNotFoundException) {
                binding.icon.setImageDrawable(null)
            }
            root.setOnClickListener { itemClickListener(item) }
        }
    }
}
