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

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.browsermode.api.BrowserModeDataProvider
import com.duckduckgo.codegen.annotations.ContributesViewModel
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.ViewScope
import com.duckduckgo.duckchat.api.nativeinput.NativeInputStateProvider
import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelSurface
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixels
import com.duckduckgo.duckchat.impl.pixel.TabAttachmentSource
import com.duckduckgo.duckchat.impl.pixel.TabPickerSource
import com.duckduckgo.duckchat.impl.ui.nativeinput.views.shouldShowPluginControls
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** The tabs to offer while the caret of a native input sits in an `@` mention. */
@OptIn(ExperimentalCoroutinesApi::class)
@ContributesViewModel(ViewScope::class)
class TabSuggestionsViewModel @Inject constructor(
    private val tabRepositoryProvider: BrowserModeDataProvider<TabRepository>,
    private val browserMode: BrowserMode,
    private val tabAttachmentRepository: TabAttachmentRepository,
    private val tabAttachmentResolver: TabAttachmentResolver,
    private val duckChatFeature: DuckChatFeature,
    private val dispatchers: DispatcherProvider,
    private val duckChatPixels: DuckChatPixels,
    private val nativeInputStateProvider: NativeInputStateProvider,
) : ViewModel() {

    /** [tag] is the mention [suggestions] answer. Null when there is no mention. */
    data class ViewState(
        val tag: TagQuery? = null,
        val suggestions: List<TabSuggestion> = emptyList(),
    )

    private data class Mention(
        val inputTabId: String,
        val tag: TagQuery,
    )

    /** [PICKED] is an open list a tab was picked from. It closes without counting as cancelled. */
    private enum class SuggestionList { CLOSED, OPEN, PICKED }

    private val mention = MutableStateFlow<Mention?>(null)

    private var list = SuggestionList.CLOSED

    private val surface: StateFlow<DuckChatPixelSurface> = nativeInputStateProvider.state
        .map { DuckChatPixelSurface.from(it.inputContext) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, DuckChatPixelSurface.ADDRESS_BAR)

    // The Search toggle shares the input field and a streaming chat takes no prompt, so a mention only counts where the
    // other Duck.ai controls show.
    val viewState: StateFlow<ViewState> = nativeInputStateProvider.state
        .map { it.shouldShowPluginControls() }
        .distinctUntilChanged()
        .flatMapLatest { showsControls -> if (showsControls) mention else flowOf(null) }
        .flatMapLatest { mention ->
            if (mention == null) {
                flowOf(ViewState())
            } else {
                tabAttachmentRepository.attachments(mention.inputTabId).mapLatest { attached ->
                    ViewState(tag = mention.tag, suggestions = suggestions(mention, attached))
                }
            }
        }
        .onEach { onListChanged(showsRows = it.suggestions.isNotEmpty()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), ViewState())

    /** Whether the input of [inputTabId] sits at the bottom of the screen, so the list opens above it rather than below. */
    fun isInputAtBottom(inputTabId: String): Boolean = nativeInputStateProvider.stateForTab(inputTabId).value.isBottom

    fun onInputChanged(
        inputTabId: String,
        text: String,
        selectionStart: Int,
        selectionEnd: Int,
    ) {
        mention.value = TagDetector.detect(text, selectionStart, selectionEnd)?.let { Mention(inputTabId, it) }
    }

    /**
     * Attaches the picked [tab] through [attach] and returns the mention to remove from the input. Null when the tab was refused
     * or the caret has left the mention, and the text then stays.
     */
    fun onSuggestionPicked(
        tab: TabAttachment,
        attach: (TabAttachment, TabAttachmentSource) -> Boolean,
    ): TagQuery? {
        // The rows on screen can trail the text by a keystroke, so the mention comes from the input and not from viewState.
        val tag = mention.value?.tag ?: return null
        // Attaching the last tab on offer empties the list before attach returns, and that close is not a cancel.
        val listBeforePick = list
        list = SuggestionList.PICKED
        if (attach(tab, TabAttachmentSource.MENTION)) return tag
        list = listBeforePick
        return null
    }

    // The query changes on every keystroke while the list stays open, so the pixels follow the list and not the query.
    private fun onListChanged(showsRows: Boolean) {
        when {
            showsRows && list == SuggestionList.CLOSED -> {
                list = SuggestionList.OPEN
                duckChatPixels.fireTabPickerShown(TabPickerSource.MENTION, surface.value)
            }
            !showsRows && list != SuggestionList.CLOSED -> {
                if (list == SuggestionList.OPEN) duckChatPixels.fireTabPickerCanceled(TabPickerSource.MENTION, surface.value)
                list = SuggestionList.CLOSED
            }
        }
    }

    private suspend fun suggestions(
        mention: Mention,
        attached: List<TabAttachment>,
    ): List<TabSuggestion> = withContext(dispatchers.io()) {
        if (!duckChatFeature.chatTabAttachments().isEnabled()) return@withContext emptyList()
        val recentTabs = tabRepositoryProvider.forMode(browserMode).getTabs().sortedWith(compareByDescending { it.lastAccessTime })
        // Matched on each tab's own title and URL, so only the pages of the tabs that make the list are read.
        val rows = tabSuggestions(
            candidates = recentTabs.map { TabAttachment(tabId = it.tabId, title = it.title.orEmpty(), url = it.url.orEmpty()) },
            currentTabId = mention.inputTabId,
            attachedTabIds = attached.mapTo(HashSet()) { it.tabId },
            query = mention.tag.query,
            limit = tabAttachmentRepository.limit(),
        )
        val pages = tabAttachmentResolver.firstAttachable(rows.map { it.tab.tabId }, MAX_TAB_SUGGESTIONS, browserMode).associateBy { it.tabId }
        rows.mapNotNull { row -> pages[row.tab.tabId]?.let { row.copy(tab = it) } }
    }
}
