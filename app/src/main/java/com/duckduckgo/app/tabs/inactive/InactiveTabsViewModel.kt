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

package com.duckduckgo.app.tabs.inactive

import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.duckduckgo.app.browser.api.WebViewCapabilityChecker
import com.duckduckgo.app.browser.api.WebViewCapabilityChecker.WebViewCapability.DeleteBrowsingData
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.tabs.inactive.InactiveTabsPixelName.AUTOCLOSE_PROMPT_DISMISSED
import com.duckduckgo.app.tabs.inactive.InactiveTabsPixelName.AUTOCLOSE_PROMPT_SHOWN
import com.duckduckgo.app.tabs.inactive.InactiveTabsPixelName.AUTOCLOSE_PROMPT_TURNED_ON
import com.duckduckgo.app.tabs.inactive.InactiveTabsPixelName.FIRE_SHOWN
import com.duckduckgo.app.tabs.inactive.InactiveTabsPixelName.VIEW_OPENED
import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.app.tabs.model.TabSwitcherData.LayoutType
import com.duckduckgo.app.tabs.ui.TabSwitcherItem.Tab
import com.duckduckgo.app.tabs.ui.TabSwitcherItem.Tab.DuckAiTab
import com.duckduckgo.app.tabs.ui.TabSwitcherItem.Tab.NormalTab
import com.duckduckgo.app.tabs.ui.TabTitleResolver
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.browsermode.api.BrowserModeDataProvider
import com.duckduckgo.codegen.annotations.ContributesViewModel
import com.duckduckgo.common.utils.CurrentTimeProvider
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.duckchat.api.DuckChat
import com.duckduckgo.duckchat.api.DuckChatEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@ContributesViewModel(ActivityScope::class)
class InactiveTabsViewModel @Inject constructor(
    tabRepositoryProvider: BrowserModeDataProvider<TabRepository>,
    private val inactiveTabs: InactiveTabs,
    private val settingsStore: InactiveTabsSettingsStore,
    private val tabTitleResolver: TabTitleResolver,
    private val duckChat: DuckChat,
    private val webViewCapabilityChecker: WebViewCapabilityChecker,
    private val timeProvider: CurrentTimeProvider,
    private val pixel: Pixel,
    private val dispatchers: DispatcherProvider,
    @param:AppCoroutineScope private val appCoroutineScope: CoroutineScope,
) : ViewModel() {

    data class ViewState(
        val tabs: List<Tab>,
        val layoutType: LayoutType,
        val thresholdDays: Int,
        val prompt: Prompt?,
        val isFireButtonVisible: Boolean,
    )

    sealed interface Prompt {
        data object Card : Prompt

        data class Reminder(val tabCount: Int) : Prompt
    }

    sealed interface Command {
        /**
         * Nothing is left to show.
         *
         * @param fireErrorEvent set when the tabs were burned but their site data was not.
         * @param undoableTabId a tab closed from its card that can still be brought back.
         */
        data class Close(
            val fireErrorEvent: String? = null,
            val undoableTabId: String? = null,
        ) : Command
        data class CloseWithOpenedTab(val tabId: String) : Command
        data class CloseWithClosedTabs(val tabIds: List<String>) : Command
        data class ShowUndoCloseTab(val tabId: String) : Command
        data class ShowFireDialog(val tabIds: List<String>) : Command
        data class ShowFireError(val event: String) : Command
        data object ShowAutoCloseTurnedOn : Command
        data object OpenSettings : Command
    }

    private enum class Phase {
        BROWSING,

        /** The dialog plays the burn animation over the view, so the view stays until the dialog is done, even with no tabs left. */
        FIRE_DIALOG,

        /** The tabs being opened or closed no longer count as inactive, but they stay on screen until the view is gone. */
        LEAVING,
    }

    private data class Content(
        val tabs: List<TabEntity>,
        val items: List<Tab>,
        val thresholdDays: Int,
        val layoutType: LayoutType,
        val closeThreshold: CloseThreshold,
    )

    private val tabRepository = tabRepositoryProvider.forMode(BrowserMode.REGULAR)

    private val _viewState = MutableStateFlow<ViewState?>(null)

    /** Null until there are tabs to show. */
    val viewState: StateFlow<ViewState?> = _viewState.asStateFlow()

    private val _commands = Channel<Command>(Channel.BUFFERED)
    val commands: Flow<Command> = _commands.receiveAsFlow()

    private var phase = Phase.BROWSING
    private var offeredPrompt: AutoClosePrompt? = null
    private var isFireButtonSupported = false
    private var undoableTabId: String? = null

    init {
        inactiveTabs.refresh()
        viewModelScope.launch {
            combine(
                inactiveTabs.state,
                tabRepository.flowTabs,
                tabRepository.tabSwitcherData.map { it.layoutType }.distinctUntilChanged(),
                settingsStore.closeThreshold,
                ::content,
            ).flowOn(dispatchers.io()).collect(::onContentChanged)
        }
    }

    private fun content(
        state: InactiveTabsState,
        allTabs: List<TabEntity>,
        layoutType: LayoutType,
        closeThreshold: CloseThreshold,
    ): Content {
        val on = state as? InactiveTabsState.On
        val tabs = allTabs
            .filter { it.tabId in on?.tabIds.orEmpty() }
            .sortedByDescending { it.lastAccessTime }
        return Content(
            tabs = tabs,
            items = tabs.map { it.toItem() },
            thresholdDays = on?.thresholdDays ?: 0,
            layoutType = layoutType,
            closeThreshold = closeThreshold,
        )
    }

    private fun TabEntity.toItem(): Tab {
        val title = tabTitleResolver.resolveTitle(this, BrowserMode.REGULAR)
        return if (url?.toUri()?.let(duckChat::isDuckChatUrl) == true) {
            DuckAiTab(this, isActive = false, title = title)
        } else {
            NormalTab(this, isActive = false, title = title)
        }
    }

    private suspend fun onContentChanged(content: Content) {
        if (phase == Phase.LEAVING) return
        if (content.tabs.isEmpty() && phase == Phase.BROWSING) {
            close()
            return
        }
        if (_viewState.value == null) onOpened(content)
        _viewState.value = ViewState(
            tabs = content.items,
            layoutType = content.layoutType,
            thresholdDays = content.thresholdDays,
            prompt = promptFor(content),
            isFireButtonVisible = isFireButtonSupported,
        )
    }

    private suspend fun onOpened(content: Content) {
        isFireButtonSupported = webViewCapabilityChecker.isSupported(DeleteBrowsingData)
        pixel.fireInactiveTabs(VIEW_OPENED, mapOf(InactiveTabsPixelParameter.COUNT_BUCKET to affectedTabsBucket(content.tabs.size)))
        offeredPrompt = choosePrompt(content)?.also { prompt ->
            if (prompt == AutoClosePrompt.REMINDER) settingsStore.setAutoCloseReminderShown()
            pixel.fireInactiveTabs(AUTOCLOSE_PROMPT_SHOWN, prompt.asParameter())
        }
    }

    private suspend fun choosePrompt(content: Content): AutoClosePrompt? = when {
        content.closeThreshold != CloseThreshold.NEVER -> null
        settingsStore.autoCloseCardDismissed.firstOrNull() == false -> AutoClosePrompt.CARD
        settingsStore.autoCloseReminderShown.firstOrNull() != false || content.countTabsDueForReminder() == 0 -> null
        else -> AutoClosePrompt.REMINDER
    }

    private fun promptFor(content: Content): Prompt? {
        if (content.closeThreshold != CloseThreshold.NEVER) return null
        return when (offeredPrompt) {
            AutoClosePrompt.CARD -> Prompt.Card
            AutoClosePrompt.REMINDER -> content.countTabsDueForReminder().takeIf { it > 0 }?.let(Prompt::Reminder)
            null -> null
        }
    }

    private fun Content.countTabsDueForReminder(): Int {
        val cutoff = timeProvider.localDateTimeNow().minusDays(REMINDER_AGE_DAYS)
        return tabs.count { it.isInactive(cutoff, selectedTabId = null) }
    }

    fun onTabSelected(tabId: String) {
        if (phase != Phase.BROWSING) return
        phase = Phase.LEAVING
        viewModelScope.launch {
            if (tabRepository.getTab(tabId) == null) {
                resumeBrowsing()
                return@launch
            }
            if (_viewState.value?.tabs?.find { it.id == tabId } is DuckAiTab) {
                duckChat.reportDuckChatEntry(DuckChatEntryPoint.TAB_SWITCHER_EXISTING_CHAT, opensNewTab = false, hasPrompt = false)
            }
            tabRepository.updateTabLastAccess(tabId)
            tabRepository.select(tabId)
            pixel.fireInactiveTabOpened(InactiveTabOpenedSource.VIEW)
            _commands.send(Command.CloseWithOpenedTab(tabId))
        }
    }

    fun onTabCloseClicked(tabId: String) {
        if (phase != Phase.BROWSING || tabId == undoableTabId) return
        undoableTabId = tabId
        viewModelScope.launch {
            val tab = tabRepository.getTab(tabId)
            if (tab == null) {
                onUndoOver(tabId)
                return@launch
            }
            tabRepository.markDeletable(tab)
            // Closing the last tab closes the view, and the tab switcher offers Undo instead.
            val hasOtherTabs = _viewState.value?.tabs.orEmpty().any { it.id != tabId }
            if (phase != Phase.LEAVING && hasOtherTabs) _commands.send(Command.ShowUndoCloseTab(tabId))
        }
    }

    fun onUndoCloseTab(tabId: String) {
        onUndoOver(tabId)
        appCoroutineScope.launch { tabRepository.undoDeletable(listOf(tabId)) }
    }

    fun onUndoCloseTabExpired(tabId: String) {
        onUndoOver(tabId)
        appCoroutineScope.launch { tabRepository.purgeDeletableTabs(listOf(tabId)) }
    }

    /** A recreated activity has lost its snackbar, so an undo that was still on offer is offered again. */
    fun onViewRecreated() {
        val tabId = undoableTabId ?: return
        if (phase == Phase.LEAVING) return
        viewModelScope.launch { _commands.send(Command.ShowUndoCloseTab(tabId)) }
    }

    private fun onUndoOver(tabId: String) {
        if (undoableTabId == tabId) undoableTabId = null
    }

    fun onCloseTabsClicked() {
        if (phase != Phase.BROWSING) return
        phase = Phase.LEAVING
        viewModelScope.launch {
            val tabIds = shownTabsStillInactive()
            if (tabIds.isEmpty()) {
                resumeBrowsing()
                return@launch
            }
            tabRepository.markDeletable(tabIds)
            _commands.send(Command.CloseWithClosedTabs(tabIds))
        }
    }

    fun onFireButtonClicked() {
        if (phase != Phase.BROWSING) return
        viewModelScope.launch {
            val tabIds = shownTabsStillInactive()
            if (tabIds.isEmpty()) return@launch
            pixel.fireInactiveTabs(FIRE_SHOWN, mapOf(InactiveTabsPixelParameter.SOURCE to InactiveTabsFireSource.VIEW_FIRE_BUTTON.pixelValue))
            _commands.send(Command.ShowFireDialog(tabIds))
        }
    }

    fun onFireDialogShown() {
        if (phase == Phase.BROWSING) phase = Phase.FIRE_DIALOG
    }

    /** @param errorEvent the event the dialog finished with, when the site data could not be deleted. */
    fun onFireDialogFinished(errorEvent: String? = null) {
        if (phase == Phase.LEAVING) return
        viewModelScope.launch { resumeBrowsing(errorEvent) }
    }

    fun onPromptDismissed() {
        val prompt = offeredPrompt ?: return
        removePrompt()
        pixel.fireInactiveTabs(AUTOCLOSE_PROMPT_DISMISSED, prompt.asParameter())
        viewModelScope.launch { settingsStore.setAutoCloseCardDismissed() }
    }

    fun onPromptAccepted() {
        val prompt = offeredPrompt ?: return
        removePrompt()
        pixel.fireInactiveTabs(AUTOCLOSE_PROMPT_TURNED_ON, prompt.asParameter())
        viewModelScope.launch {
            settingsStore.setCloseThreshold(CloseThreshold.DAYS_90)
            // The user has answered the question, so it isn't asked again if they later turn this off in settings.
            settingsStore.setAutoCloseCardDismissed()
            settingsStore.setAutoCloseReminderShown()
            _commands.send(Command.ShowAutoCloseTurnedOn)
        }
    }

    fun onSettingsClicked() {
        viewModelScope.launch { _commands.send(Command.OpenSettings) }
    }

    private fun removePrompt() {
        offeredPrompt = null
        _viewState.update { it?.copy(prompt = null) }
    }

    private suspend fun shownTabsStillInactive(): List<String> {
        val inactiveTabIds = currentInactiveTabIds()
        return _viewState.value?.tabs.orEmpty().map { it.id }.filter { it in inactiveTabIds }
    }

    private suspend fun currentInactiveTabIds(): Set<String> = (inactiveTabs.state.firstOrNull() as? InactiveTabsState.On)?.tabIds.orEmpty()

    private suspend fun resumeBrowsing(fireErrorEvent: String? = null) {
        if (currentInactiveTabIds().isEmpty()) {
            close(fireErrorEvent)
        } else {
            phase = Phase.BROWSING
            fireErrorEvent?.let { _commands.send(Command.ShowFireError(it)) }
        }
    }

    private suspend fun close(fireErrorEvent: String? = null) {
        phase = Phase.LEAVING
        _commands.send(Command.Close(fireErrorEvent, undoableTabId))
    }

    private fun AutoClosePrompt.asParameter() = mapOf(InactiveTabsPixelParameter.PROMPT to pixelValue)

    private companion object {
        const val REMINDER_AGE_DAYS = 90L
    }
}
