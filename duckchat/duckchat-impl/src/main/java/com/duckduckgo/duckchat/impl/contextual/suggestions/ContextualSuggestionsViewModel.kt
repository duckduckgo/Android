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

package com.duckduckgo.duckchat.impl.contextual.suggestions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.duckduckgo.codegen.annotations.ContributesViewModel
import com.duckduckgo.di.scopes.ViewScope
import com.duckduckgo.duckchat.impl.DuckChatConstants.PDF_MIME_TYPE
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixels
import com.duckduckgo.duckchat.impl.wideevents.DuckAiSelectionJourneyWideEvent
import com.duckduckgo.duckchat.impl.wideevents.SelectionSubmissionAction
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.Locale
import javax.inject.Inject

@ContributesViewModel(ViewScope::class)
class ContextualSuggestionsViewModel @Inject constructor(
    private val suggestedPromptsProvider: ContextualSuggestedPromptsProvider,
    private val duckChatPixels: DuckChatPixels,
    private val selectionJourney: DuckAiSelectionJourneyWideEvent,
) : ViewModel() {

    data class ViewState(
        val suggestions: List<ContextualSuggestedPrompt> = emptyList(),
        val loading: Boolean = false,
    )

    private val _viewState = MutableStateFlow(ViewState())
    val viewState: StateFlow<ViewState> = _viewState.asStateFlow()

    private var loadJob: Job? = null
    private var resolvedSuggestions: List<ContextualSuggestedPrompt> = emptyList()
    private var maxSuggestedPrompts: Int = 1
    private var prioritySuggestionIds: Set<String> = emptySet()
    private var reservedQuickActionSlots: Int = 0
    private var pageType: SuggestionsPageType = SuggestionsPageType.NONE
    private var isSmart: Boolean = false
    private var suggestionsVisible = false
    private var textSelectionCount: Int = 0
    private var textSelectionsTabId: String? = null
    private var imageCount: Int = 0
    private var otherAttachmentCount: Int = 0
    private var lastInput: ResolvePageSuggestionsInput? = null

    fun load() {
        loadJob?.cancel()
        resetResolvedState()
        loadJob = viewModelScope.launch {
            _viewState.value = ViewState(suggestions = emptyList(), loading = true)
            delay(TIMEOUT_MS)
            if (_viewState.value.loading) {
                duckChatPixels.reportContextualSuggestionsContextCollectionTimedOut()
                resolve(url = null, pageTypeSignals = null)
            }
        }
    }

    fun onSuggestionSelected(suggestionId: String) {
        duckChatPixels.reportContextualSuggestionSelected(suggestionId, pageType.pixelValue)
        when (suggestionId) {
            "summarize-selection" -> reportSuggestionSelected(SelectionSubmissionAction.SUMMARIZE)
            "translate-selection" -> reportSuggestionSelected(SelectionSubmissionAction.TRANSLATE)
        }
    }

    private fun reportSuggestionSelected(action: SelectionSubmissionAction) {
        textSelectionsTabId?.let { selectionJourney.onSuggestionSelected(it, action) }
    }

    fun currentPageType(): SuggestionsPageType = pageType

    fun onPageContextUpdated(serializedPageContext: String) {
        val json = runCatching { JSONObject(serializedPageContext) }.getOrNull() ?: return
        if (json.optString("title").isBlank()) return
        if (json.optString("content").isBlank() && json.optString("mimeType") != PDF_MIME_TYPE) return
        val pageTypeSignals = parsePageTypeSignals(json)
        pageType = ContextualSuggestionsMatcher.classifyPageType(pageTypeSignals)
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            resolve(
                url = json.optString("url").takeIf { it.isNotBlank() },
                pageTypeSignals = pageTypeSignals,
            )
        }
    }

    fun clear() {
        loadJob?.cancel()
        resolvedSuggestions = emptyList()
        textSelectionCount = 0
        imageCount = 0
        otherAttachmentCount = 0
        hideSuggestions()
    }

    fun onAttachmentsChanged(
        textSelections: Int,
        otherAttachments: Int,
        textSelectionsTabId: String? = null,
        images: Int = 0,
    ) {
        val previousMode = mode()
        textSelectionCount = textSelections
        this.textSelectionsTabId = textSelectionsTabId
        imageCount = images
        otherAttachmentCount = otherAttachments
        val modeChanged = mode() != previousMode
        if (!modeChanged) {
            _viewState.update { it.copy(suggestions = visibleSuggestions()) }
            return
        }
        loadJob?.cancel()
        // Clear the old suggestions right away. If one were tapped while the new ones load, it would send the wrong prompt.
        resolvedSuggestions = emptyList()
        _viewState.update { it.copy(suggestions = emptyList()) }
        loadJob = viewModelScope.launch { loadSuggestions() }
    }

    private suspend fun loadSuggestions() {
        when (mode()) {
            SuggestionsMode.TEXT_SELECTION -> resolveTextSelectionSuggestions()
            SuggestionsMode.IMAGE -> resolveImageSuggestions()
            SuggestionsMode.PAGE -> resolvePageSuggestions()
        }
    }

    // When the only attachment is one image, the suggestions are about the image.
    private fun mode(): SuggestionsMode = when {
        textSelectionCount > 0 -> SuggestionsMode.TEXT_SELECTION
        imageCount == 1 && otherAttachmentCount == 0 -> SuggestionsMode.IMAGE
        else -> SuggestionsMode.PAGE
    }

    private suspend fun resolvePageSuggestions() {
        fetchSuggestions(lastInput?.url, lastInput?.pageTypeSignals)
        showSuggestions()
    }

    private suspend fun resolveTextSelectionSuggestions() {
        resolvedSuggestions = suggestedPromptsProvider.resolveTextSelectionSuggestions(currentInput())
        showSuggestions()
    }

    private suspend fun resolveImageSuggestions() {
        resolvedSuggestions = suggestedPromptsProvider.resolveImageSuggestions(currentInput())
        showSuggestions()
    }

    private fun currentInput(): ResolvePageSuggestionsInput =
        lastInput ?: ResolvePageSuggestionsInput(
            pageTypeSignals = null,
            url = null,
            uiLocale = Locale.getDefault().toLanguageTag(),
        )

    fun onReservedQuickActionSlotsChanged(count: Int) {
        if (reservedQuickActionSlots == count) return
        reservedQuickActionSlots = count
        _viewState.update { it.copy(suggestions = visibleSuggestions()) }
    }

    private fun visibleSuggestions(): List<ContextualSuggestedPrompt> {
        if (textSelectionCount + imageCount + otherAttachmentCount > 1) return emptyList()
        when (mode()) {
            SuggestionsMode.TEXT_SELECTION -> return resolvedSuggestions.take(MAX_TEXT_SELECTION_SUGGESTIONS)
            SuggestionsMode.IMAGE -> return resolvedSuggestions
            SuggestionsMode.PAGE -> Unit
        }
        val capacity = (maxSuggestedPrompts - reservedQuickActionSlots).coerceAtLeast(0)
        if (resolvedSuggestions.size <= capacity) return resolvedSuggestions
        val prioritySuggestions = resolvedSuggestions.filter { it.id in prioritySuggestionIds }
        val regularSuggestions = resolvedSuggestions.filterNot { it.id in prioritySuggestionIds }
        val priorityCount = minOf(prioritySuggestions.size, capacity)
        return regularSuggestions.take(capacity - priorityCount) + prioritySuggestions.take(priorityCount)
    }

    private suspend fun resolve(
        url: String?,
        pageTypeSignals: PageTypeSignals?,
    ) {
        lastInput = ResolvePageSuggestionsInput(
            pageTypeSignals = pageTypeSignals,
            url = url,
            uiLocale = Locale.getDefault().toLanguageTag(),
        )
        loadSuggestions()
    }

    private suspend fun fetchSuggestions(
        url: String?,
        pageTypeSignals: PageTypeSignals?,
    ) {
        val input = ResolvePageSuggestionsInput(
            pageTypeSignals = pageTypeSignals,
            url = url,
            uiLocale = Locale.getDefault().toLanguageTag(),
        )
        lastInput = input
        val resolved = suggestedPromptsProvider.resolveSuggestions(input)
        maxSuggestedPrompts = suggestedPromptsProvider.maxSuggestedPrompts()
        prioritySuggestionIds = suggestedPromptsProvider.prioritySuggestionIds()
        resolvedSuggestions = resolved.suggestions
        pageType = resolved.pageType
        isSmart = resolved.isSmart
    }

    private fun showSuggestions() {
        val suggestions = visibleSuggestions()
        _viewState.value = ViewState(suggestions = suggestions, loading = false)
        if (suggestions.isEmpty()) {
            suggestionsVisible = false
        } else if (!suggestionsVisible) {
            suggestionsVisible = true
            duckChatPixels.reportContextualSuggestionsViewed(isSmart, pageType.pixelValue)
            if (textSelectionCount > 0) textSelectionsTabId?.let { selectionJourney.onSuggestionsViewed(it) }
        }
    }

    private fun hideSuggestions() {
        resetResolvedState()
        _viewState.value = ViewState(suggestions = emptyList(), loading = false)
    }

    private fun resetResolvedState() {
        suggestionsVisible = false
        pageType = SuggestionsPageType.NONE
        isSmart = false
    }

    private fun parsePageTypeSignals(pageContextJson: JSONObject): PageTypeSignals? {
        val signals = pageContextJson.optJSONObject("pageTypeSignals") ?: return null
        val jsonLdArray = signals.optJSONArray("jsonLdType")
        val jsonLdType = buildList {
            if (jsonLdArray != null) {
                for (i in 0 until jsonLdArray.length()) {
                    add(jsonLdArray.optString(i))
                }
            }
        }
        return PageTypeSignals(
            jsonLdType = jsonLdType,
            ogType = signals.optString("ogType").takeIf { it.isNotBlank() },
            lang = signals.optString("lang"),
        )
    }

    private enum class SuggestionsMode { PAGE, TEXT_SELECTION, IMAGE }

    companion object {
        private const val TIMEOUT_MS = 5_000L
        private const val MAX_TEXT_SELECTION_SUGGESTIONS = 2
    }
}
