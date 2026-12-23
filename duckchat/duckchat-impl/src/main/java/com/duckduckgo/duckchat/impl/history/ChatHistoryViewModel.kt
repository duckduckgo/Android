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

package com.duckduckgo.duckchat.impl.history

import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.browsermode.api.RegularMode
import com.duckduckgo.codegen.annotations.ContributesViewModel
import com.duckduckgo.dataclearing.api.plugin.ClearableData
import com.duckduckgo.dataclearing.api.plugin.DataClearingTrigger
import com.duckduckgo.di.scopes.FragmentScope
import com.duckduckgo.duckchat.api.DuckAiFeatureState
import com.duckduckgo.duckchat.api.DuckChatEntryPoint
import com.duckduckgo.duckchat.api.isDuckAiConversation
import com.duckduckgo.duckchat.impl.DuckChatInternal
import com.duckduckgo.duckchat.impl.history.ChatHistoryUiState.Loaded
import com.duckduckgo.duckchat.impl.history.ChatHistoryUiState.Mode
import com.duckduckgo.duckchat.impl.history.ChatHistoryUiState.PendingConfirmation
import com.duckduckgo.duckchat.impl.models.DuckAiModelManager
import com.duckduckgo.duckchat.impl.models.toModelDisplay
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName
import com.duckduckgo.duckchat.impl.pixel.fireCountAndDaily
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@ContributesViewModel(FragmentScope::class)
class ChatHistoryViewModel @Inject constructor(
    private val chatHistoryRepository: ChatHistoryRepository,
    @AppCoroutineScope private val appScope: CoroutineScope,
    private val duckChat: DuckChatInternal,
    private val dataClearingTrigger: DataClearingTrigger,
    private val duckAiFeatureState: DuckAiFeatureState,
    private val duckAiModelManager: DuckAiModelManager,
    @RegularMode private val tabRepository: TabRepository,
    private val pixel: Pixel,
    private val browserMode: BrowserMode,
    private val openChatRequestStore: OpenChatRequestStore,
) : ViewModel() {

    private val controls = MutableStateFlow(UiControls())

    private val navigationChannel = Channel<NavigationEvent>(capacity = Channel.BUFFERED, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val navigationEvents: Flow<NavigationEvent> = navigationChannel.receiveAsFlow()

    private val messageChannel = Channel<MessageEvent>(capacity = Channel.BUFFERED, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val messageEvents: Flow<MessageEvent> = messageChannel.receiveAsFlow()

    /** Cached snapshot so non-suspend action methods can read Recent without re-subscribing. */
    private var latestItems: List<ChatHistoryItem> = emptyList()

    val uiState: StateFlow<ChatHistoryUiState> = combine(
        chatHistoryRepository.observeChats().onEach { latestItems = it },
        controls,
        ::reduce,
    ).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = ChatHistoryUiState.Loading,
    )

    init {
        // Warm the models cache so a Download tap has provider/model labels ready;
        // failures are swallowed and exports fall back to the raw model id.
        viewModelScope.launch { duckAiModelManager.fetchModels() }
    }

    fun isSelectMode(): Boolean = controls.value.mode is Mode.Selecting

    fun onChatRowClicked(chatId: String, openedFromDuckAiTab: Boolean) {
        if (controls.value.mode is Mode.Selecting) {
            onSelectionToggled(chatId)
        } else {
            pixel.fireCountAndDaily(DuckChatPixelName.DUCK_CHAT_HISTORY_CHAT_OPENED_COUNT, DuckChatPixelName.DUCK_CHAT_HISTORY_CHAT_OPENED_DAILY)
            viewModelScope.launch {
                val sourceTab = tabRepository.getSelectedTab()
                // Fire mode has its own tabs, so only regular mode can return to the tab the user came from.
                val duckAiSourceTabId = sourceTab?.takeIf { tab ->
                    openedFromDuckAiTab &&
                        browserMode == BrowserMode.REGULAR &&
                        tab.url?.toUri()?.let { duckChat.isDuckChatUrl(it) } == true
                }?.tabId
                duckChat.reportDuckChatEntry(DuckChatEntryPoint.CHAT_HISTORY_OPEN_CHAT, opensNewTab = duckAiSourceTabId == null, hasPrompt = false)
                val url = duckChat.buildChatUrl(chatId)
                if (duckAiSourceTabId != null) {
                    // That tab's page opens the chat in place, and falls back to loading the URL there.
                    openChatRequestStore.request(OpenChatRequest(tabId = duckAiSourceTabId, chatId = chatId, fallbackUrl = url))
                    navigationChannel.trySend(NavigationEvent.OpenExistingTab(duckAiSourceTabId))
                } else {
                    // Open the chat as a new tab anchored to the tab the user was on, so closing it returns there.
                    navigationChannel.trySend(NavigationEvent.OpenChat(url = url, sourceTabId = sourceTab?.tabId))
                }
            }
        }
    }

    /** Long-press enters select mode with the row pre-selected; returns true to consume the event. */
    fun onChatRowLongClicked(chatId: String): Boolean {
        val wasDefault = controls.value.mode is Mode.Default
        controls.update { c ->
            val nextMode = when (val mode = c.mode) {
                is Mode.Selecting -> collapseEmpty(toggle(mode.selectedChatIds, chatId))
                Mode.Default -> Mode.Selecting(setOf(chatId))
            }
            c.copy(mode = nextMode)
        }
        if (wasDefault) {
            pixel.fireCountAndDaily(
                DuckChatPixelName.DUCK_CHAT_HISTORY_SELECT_MODE_ENTERED_COUNT,
                DuckChatPixelName.DUCK_CHAT_HISTORY_SELECT_MODE_ENTERED_DAILY,
            )
        }
        return true
    }

    private fun collapseEmpty(ids: Set<String>): Mode =
        if (ids.isEmpty()) Mode.Default else Mode.Selecting(ids)

    fun onOpenDuckAiClicked() {
        pixel.fireCountAndDaily(
            DuckChatPixelName.DUCK_CHAT_HISTORY_EMPTY_CTA_TAPPED_COUNT,
            DuckChatPixelName.DUCK_CHAT_HISTORY_EMPTY_CTA_TAPPED_DAILY,
        )
        openNewOrEmptyChat()
    }

    /** Toolbar "New chat" action. Kept separate from [onOpenDuckAiClicked] so the two surfaces stay independently instrumentable. */
    fun onNewChatRequested() {
        pixel.fireCountAndDaily(DuckChatPixelName.DUCK_CHAT_HISTORY_NEW_CHAT_TAPPED_COUNT, DuckChatPixelName.DUCK_CHAT_HISTORY_NEW_CHAT_TAPPED_DAILY)
        openNewOrEmptyChat()
    }

    /** Fire mode has its own tabs, so only regular mode looks for an empty chat in [tabRepository]. */
    private fun openNewOrEmptyChat() {
        viewModelScope.launch {
            val emptyChatTabId = if (browserMode == BrowserMode.REGULAR) findEmptyChatTabId() else null
            if (emptyChatTabId != null) {
                // Staying on the current tab isn't an entry, and an entry that switches to no tab would never be resolved.
                if (emptyChatTabId != tabRepository.getSelectedTab()?.tabId) {
                    duckChat.reportDuckChatEntry(DuckChatEntryPoint.CHAT_HISTORY_NEW_CHAT, opensNewTab = false, hasPrompt = false)
                }
                navigationChannel.trySend(NavigationEvent.OpenExistingTab(emptyChatTabId))
            } else {
                duckChat.openDuckChat(DuckChatEntryPoint.CHAT_HISTORY_NEW_CHAT)
            }
        }
    }

    private suspend fun findEmptyChatTabId(): String? {
        val emptyChats = tabRepository.getTabs().filter { tab ->
            tab.url?.toUri()?.let { duckChat.isDuckChatUrl(it) && !it.isDuckAiConversation(duckChat) } == true
        }
        val selectedTabId = tabRepository.getSelectedTab()?.tabId
        return (emptyChats.firstOrNull { it.tabId == selectedTabId } ?: emptyChats.firstOrNull())?.tabId
    }

    fun onFireIconClicked() {
        if (controls.value.mode is Mode.Selecting) {
            pixel.fireCountAndDaily(
                DuckChatPixelName.DUCK_CHAT_HISTORY_FIRE_SELECTED_TAPPED_COUNT,
                DuckChatPixelName.DUCK_CHAT_HISTORY_FIRE_SELECTED_TAPPED_DAILY,
            )
            onDeleteSelectedRequested()
        } else {
            pixel.fireCountAndDaily(
                DuckChatPixelName.DUCK_CHAT_HISTORY_FIRE_ALL_TAPPED_COUNT,
                DuckChatPixelName.DUCK_CHAT_HISTORY_FIRE_ALL_TAPPED_DAILY,
            )
            onFireAllRequested()
        }
    }

    fun onSearchActivated() {
        pixel.fireCountAndDaily(
            DuckChatPixelName.DUCK_CHAT_HISTORY_SEARCH_ACTIVATED_COUNT,
            DuckChatPixelName.DUCK_CHAT_HISTORY_SEARCH_ACTIVATED_DAILY,
        )
        controls.update { it.copy(search = it.search.copy(active = true)) }
    }

    fun onSearchQueryChanged(query: String) {
        controls.update { it.copy(search = it.search.copy(query = query)) }
    }

    fun onSearchClosed() {
        controls.update { it.copy(search = SearchState()) }
    }

    /** Fire-all wipes every Duck.ai chat including Pinned — always confirms via dialog before deleting. */
    fun onFireAllRequested() {
        val all = latestItems
        if (all.isEmpty()) return
        controls.update {
            it.copy(confirmation = PendingConfirmation.FireAll(chatIds = all.mapTo(mutableSetOf()) { i -> i.chatId }))
        }
    }

    /** Per-row Fire Button or overflow Delete — asks for confirmation before deleting. */
    fun onDeleteSingleChat(chatId: String) {
        if (!duckAiFeatureState.showClearDuckAIChatHistory.value) return
        // A second tap before the first sheet shows would retarget state while the sheet still deletes the first chat.
        if (controls.value.confirmation != null) return
        controls.update { it.copy(confirmation = PendingConfirmation.DeleteSingle(chatId = chatId)) }
    }

    /** The dialog drives the actual deletion of the single chat surfaced by [chatUrlsForDialog]. */
    fun onDeleteSingleConfirmed() {
        if (controls.value.confirmation !is PendingConfirmation.DeleteSingle) return
        pixel.fireCountAndDaily(DuckChatPixelName.DUCK_CHAT_HISTORY_CHAT_DELETED_COUNT, DuckChatPixelName.DUCK_CHAT_HISTORY_CHAT_DELETED_DAILY)
        controls.update { it.copy(confirmation = null) }
    }

    fun onRenameRequested(chatId: String, currentTitle: String) {
        pixel.fireCountAndDaily(DuckChatPixelName.DUCK_CHAT_HISTORY_RENAME_OPENED_COUNT, DuckChatPixelName.DUCK_CHAT_HISTORY_RENAME_OPENED_DAILY)
        navigationChannel.trySend(NavigationEvent.OpenRename(chatId = chatId, currentTitle = currentTitle))
    }

    fun onTogglePin(chatId: String) {
        val current = latestItems.firstOrNull { it.chatId == chatId } ?: return
        val wasPinned = current.pinned
        if (wasPinned) {
            pixel.fireCountAndDaily(DuckChatPixelName.DUCK_CHAT_HISTORY_PIN_REMOVED_COUNT, DuckChatPixelName.DUCK_CHAT_HISTORY_PIN_REMOVED_DAILY)
        } else {
            pixel.fireCountAndDaily(DuckChatPixelName.DUCK_CHAT_HISTORY_PIN_ADDED_COUNT, DuckChatPixelName.DUCK_CHAT_HISTORY_PIN_ADDED_DAILY)
        }
        appScope.launch { chatHistoryRepository.setPinned(chatId, !wasPinned) }
        messageChannel.trySend(MessageEvent.PinToggled(chatId = chatId, wasPinned = wasPinned))
    }

    fun onUndoTogglePin(chatId: String, restorePinned: Boolean) {
        appScope.launch { chatHistoryRepository.setPinned(chatId, restorePinned) }
    }

    fun onDownloadRequested(chatId: String) {
        val item = latestItems.firstOrNull { it.chatId == chatId }
        if (item != null) {
            pixel.fireCountAndDaily(
                DuckChatPixelName.DUCK_CHAT_HISTORY_DOWNLOAD_STARTED_COUNT,
                DuckChatPixelName.DUCK_CHAT_HISTORY_DOWNLOAD_STARTED_DAILY,
            )
        }
        // Snapshot-read the models cache; null when the model isn't cached and the exporter
        // falls back to the raw model id.
        val modelDisplay = item?.model
            ?.let { id -> duckAiModelManager.modelState.value.models.firstOrNull { it.id == id } }
            ?.toModelDisplay()
        viewModelScope.launch {
            runCatching { chatHistoryRepository.exportChat(chatId, modelDisplay) }
                .onSuccess { file -> navigationChannel.trySend(NavigationEvent.ShowDownloadComplete(file.name)) }
                .onFailure { navigationChannel.trySend(NavigationEvent.ShowExportError) }
        }
    }

    fun onDownloadSelectedRequested() {
        val selected = (controls.value.mode as? Mode.Selecting)?.selectedChatIds.orEmpty()
        if (selected.isEmpty()) return
        pixel.fireCountAndDaily(
            DuckChatPixelName.DUCK_CHAT_HISTORY_DOWNLOAD_SELECTED_COUNT,
            DuckChatPixelName.DUCK_CHAT_HISTORY_DOWNLOAD_SELECTED_DAILY,
        )
        viewModelScope.launch {
            val requests = selected.map { chatId ->
                val modelId = latestItems.firstOrNull { it.chatId == chatId }?.model
                val modelDisplay = modelId
                    ?.let { id -> duckAiModelManager.modelState.value.models.firstOrNull { it.id == id } }
                    ?.toModelDisplay()
                ChatExportRequest(chatId, modelDisplay)
            }
            // Atomic: any failure writes no files, so we report a single bulk error rather than a misleading success.
            runCatching { chatHistoryRepository.exportChats(requests) }
                .onSuccess { files -> navigationChannel.trySend(NavigationEvent.ShowBulkDownloadComplete(count = files.size)) }
                .onFailure { navigationChannel.trySend(NavigationEvent.ShowBulkDownloadError) }
            controls.update { it.copy(mode = Mode.Default) }
        }
    }

    private fun dispatchSelectedClear(chatIds: Set<String>) {
        if (chatIds.isEmpty()) return
        if (!duckAiFeatureState.showClearDuckAIChatHistory.value) return
        val urls = chatIds.mapTo(mutableSetOf()) { duckChat.buildChatUrl(it) }
        appScope.launch {
            dataClearingTrigger.clearData(setOf(ClearableData.DuckChats.SelectedForMode(urls, browserMode)))
        }
    }

    /** The dialog drives the actual deletion via the URL set surfaced by [chatUrlsForDialog]. */
    fun onFireAllConfirmed() {
        val count = controls.value.confirmation?.chatIds?.size ?: 0
        if (count > 0) {
            pixel.fireCountAndDaily(
                DuckChatPixelName.DUCK_CHAT_HISTORY_FIRE_ALL_CONFIRMED_COUNT,
                DuckChatPixelName.DUCK_CHAT_HISTORY_FIRE_ALL_CONFIRMED_DAILY,
            )
        }
        controls.update { it.copy(confirmation = null) }
    }

    fun onConfirmationCancelled() {
        controls.update { it.copy(confirmation = null) }
    }

    fun onSelectionToggled(chatId: String) {
        controls.update { c ->
            val mode = c.mode as? Mode.Selecting ?: return@update c
            c.copy(mode = collapseEmpty(toggle(mode.selectedChatIds, chatId)))
        }
    }

    fun onSelectAllToggled() {
        if (controls.value.mode !is Mode.Selecting) return
        pixel.fireCountAndDaily(
            DuckChatPixelName.DUCK_CHAT_HISTORY_SELECT_ALL_TOGGLED_COUNT,
            DuckChatPixelName.DUCK_CHAT_HISTORY_SELECT_ALL_TOGGLED_DAILY,
        )
        controls.update { c ->
            val mode = c.mode as? Mode.Selecting ?: return@update c
            val visibleIds = visibleChatIds(c.search)
            // Filter to live ids — selection can lag deletes and skew the comparison.
            val effectiveSelected = mode.selectedChatIds intersect latestItems.mapTo(mutableSetOf()) { it.chatId }
            val next = if (effectiveSelected == visibleIds) emptySet() else visibleIds
            c.copy(mode = collapseEmpty(next))
        }
    }

    fun onSelectModeCancelled() {
        controls.update { it.copy(mode = Mode.Default) }
    }

    fun onDeleteSelectedRequested() {
        val current = controls.value.mode as? Mode.Selecting ?: return
        val ids = current.selectedChatIds
        when {
            ids.isEmpty() -> Unit
            ids.size == 1 -> {
                pixel.fireCountAndDaily(
                    DuckChatPixelName.DUCK_CHAT_HISTORY_FIRE_SELECTED_CONFIRMED_COUNT,
                    DuckChatPixelName.DUCK_CHAT_HISTORY_FIRE_SELECTED_CONFIRMED_DAILY,
                )
                controls.update { it.copy(mode = Mode.Default) }
                dispatchSelectedClear(ids)
            }
            else -> controls.update {
                it.copy(confirmation = PendingConfirmation.DeleteSelected(chatIds = ids))
            }
        }
    }

    /**
     * The dialog drives the actual deletion via the URL set surfaced by [chatUrlsForDialog].
     * Both fields update atomically (one frame, not two) — keeps the test contract simple.
     */
    fun onDeleteSelectedConfirmed() {
        val count = controls.value.confirmation?.chatIds?.size ?: 0
        if (count > 0) {
            pixel.fireCountAndDaily(
                DuckChatPixelName.DUCK_CHAT_HISTORY_FIRE_SELECTED_CONFIRMED_COUNT,
                DuckChatPixelName.DUCK_CHAT_HISTORY_FIRE_SELECTED_CONFIRMED_DAILY,
            )
        }
        controls.update { it.copy(confirmation = null, mode = Mode.Default) }
    }

    /** Snapshot of the captured chat IDs (resolved to URLs) for the pending confirmation. */
    fun chatUrlsForDialog(): Set<String>? {
        val ids = controls.value.confirmation?.chatIds ?: return null
        if (ids.isEmpty()) return null
        return ids.mapTo(mutableSetOf()) { duckChat.buildChatUrl(it) }
    }

    private fun visibleChatIds(search: SearchState): Set<String> =
        latestItems
            .asSequence()
            .filter { item -> !search.active || search.query.isEmpty() || item.displayTitle.contains(search.query, ignoreCase = true) }
            .mapTo(mutableSetOf()) { it.chatId }

    private fun reduce(
        items: List<ChatHistoryItem>,
        controls: UiControls,
    ): ChatHistoryUiState {
        if (items.isEmpty()) return ChatHistoryUiState.Empty
        val (pinned, recent) = items.partition { it.pinned }
        val effectiveMode = when (val mode = controls.mode) {
            // Keep Selecting even when the reconciled selection is empty — controls is still in select
            // mode, and collapsing only the derived mode would desync it from isSelectMode() and back handling.
            is Mode.Selecting -> Mode.Selecting(mode.selectedChatIds intersect items.mapTo(mutableSetOf()) { it.chatId })
            Mode.Default -> Mode.Default
        }
        return Loaded(
            pinned = pinned.sortedByDate().filterBy(controls.search),
            recent = recent.sortedByDate().filterBy(controls.search),
            searchQuery = controls.search.query,
            searchActive = controls.search.active,
            mode = effectiveMode,
            confirmation = controls.confirmation,
        )
    }

    private fun toggle(current: Set<String>, chatId: String): Set<String> =
        if (chatId in current) current - chatId else current + chatId

    private fun List<ChatHistoryItem>.filterBy(search: SearchState): List<ChatHistoryItem> =
        if (!search.active || search.query.isEmpty()) {
            this
        } else {
            filter { it.displayTitle.contains(search.query, ignoreCase = true) }
        }

    private fun List<ChatHistoryItem>.sortedByDate(): List<ChatHistoryItem> =
        sortedByDescending { it.lastEditMillis }

    private data class UiControls(
        val search: SearchState = SearchState(),
        val confirmation: PendingConfirmation? = null,
        val mode: Mode = Mode.Default,
    )

    private data class SearchState(
        val active: Boolean = false,
        val query: String = "",
    )

    sealed interface NavigationEvent {
        data class OpenChat(val url: String, val sourceTabId: String?) : NavigationEvent
        data class OpenExistingTab(val tabId: String) : NavigationEvent
        data class OpenRename(val chatId: String, val currentTitle: String) : NavigationEvent
        data class ShowDownloadComplete(val fileName: String) : NavigationEvent
        data class ShowBulkDownloadComplete(val count: Int) : NavigationEvent
        data object ShowExportError : NavigationEvent
        data object ShowBulkDownloadError : NavigationEvent
    }

    sealed interface MessageEvent {
        data class PinToggled(val chatId: String, val wasPinned: Boolean) : MessageEvent
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
