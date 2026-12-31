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
package com.duckduckgo.inactivetabs.impl.ui

import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.app.tabs.model.TabSwitcherData.LayoutType
import com.duckduckgo.app.tabs.model.isAboutBlank
import com.duckduckgo.browser.ui.tabs.TabTitleResolver
import com.duckduckgo.browser.ui.tabs.card.TabCard
import com.duckduckgo.browser.ui.tabs.card.TabCardType
import com.duckduckgo.browser.ui.urldisplay.UrlDisplayRepository
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.browsermode.api.RegularMode
import com.duckduckgo.codegen.annotations.ContributesViewModel
import com.duckduckgo.common.utils.CurrentTimeProvider
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.duckchat.api.DuckChat
import com.duckduckgo.duckchat.api.DuckChatEntryPoint
import com.duckduckgo.inactivetabs.api.InactiveTabs
import com.duckduckgo.inactivetabs.api.InactiveTabsState
import com.duckduckgo.inactivetabs.impl.InactiveTabsFeature
import com.duckduckgo.inactivetabs.impl.InactiveTabsThreshold
import com.duckduckgo.inactivetabs.impl.store.InactiveTabsSettingsStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import javax.inject.Inject

data class InactiveTabCard(
    val type: TabCardType,
    val card: TabCard,
)

@OptIn(ExperimentalCoroutinesApi::class)
@ContributesViewModel(ActivityScope::class)
class InactiveTabsViewModel @Inject constructor(
    @RegularMode private val tabRepository: TabRepository,
    inactiveTabs: InactiveTabs,
    private val feature: InactiveTabsFeature,
    private val settingsStore: InactiveTabsSettingsStore,
    private val timeProvider: CurrentTimeProvider,
    private val tabTitleResolver: TabTitleResolver,
    private val duckChat: DuckChat,
    urlDisplayRepository: UrlDisplayRepository,
    dispatchers: DispatcherProvider,
) : ViewModel() {

    data class ViewState(
        val cards: List<InactiveTabCard>,
        val layoutType: LayoutType,
        val days: Int,
        val isFullUrlEnabled: Boolean,
    )

    sealed interface Command {
        data object Close : Command
        data class ShowUndoCloseTab(val tabId: String) : Command
    }

    sealed interface Result {
        data class ClosedTabs(val tabIds: List<String>) : Result
        data class OpenedTab(val tabId: String) : Result
    }

    private val _viewState = MutableStateFlow<ViewState?>(null)

    /** Null until the inactive tabs are loaded. */
    val viewState: StateFlow<ViewState?> = _viewState.asStateFlow()

    /** While true, the tabs stay on screen as they are, even though the ones being opened or closed are no longer inactive. */
    private val isLeaving = MutableStateFlow(false)

    /** The state that left nothing to show, or null while there are tabs. */
    private val emptyState = MutableStateFlow<InactiveTabsState?>(null)

    // Decided while the screen collects, so tabs that come back while it is covered, by the settings for example, keep it open.
    // Storing a new threshold and finding its inactive tabs takes a moment, so an empty state from the previous one doesn't count.
    private val closeWhenEmpty: Flow<Command> = combine(emptyState, isLeaving, settingsStore.hasPendingWrites) { state, leaving, isStoring ->
        state.takeIf { !leaving && !isStoring }
    }
        .mapLatest { state -> state != null && settingsStore.threshold.firstOrNull()?.let { state.isFor(it) } == true }
        .filter { it && isLeaving.compareAndSet(expect = false, update = true) }
        .map { Command.Close }

    private val _commands = Channel<Command>(Channel.BUFFERED)

    /** Collect only while the screen is visible. */
    val commands: Flow<Command> = merge(_commands.receiveAsFlow(), closeWhenEmpty)

    /** A closed tab stays in [viewState] until the database has caught up. */
    private val closedTabIds = mutableSetOf<String>()

    /** The tab whose Undo is on offer. Kept here so that the offer survives rotation. */
    var undoableTabId: String? = null
        private set

    /** Tabs whose close is on its way to the database. */
    private val closingTabIds = mutableSetOf<String>()

    private var leavingResult: Result? = null

    /** Once true, the caller owns the closed tabs and their Undo. */
    private var hasLeft = false

    init {
        val latestViewState = combine(
            inactiveTabs.state,
            tabRepository.flowTabs,
            tabRepository.tabSwitcherData.map { it.layoutType }.distinctUntilChanged(),
            urlDisplayRepository.isFullUrlEnabled,
        ) { state, tabs, layoutType, isFullUrlEnabled ->
            state to viewStateOrNull(state, tabs, layoutType, isFullUrlEnabled)
        }.flowOn(dispatchers.io())

        viewModelScope.launch {
            combine(latestViewState, isLeaving) { latest, _ -> latest }.collect { (state, latest) ->
                emptyState.value = state.takeIf { latest == null }
                if (latest != null && !isLeaving.value) _viewState.value = latest
            }
        }
    }

    fun onTabSelected(tabId: String) {
        if (tabId in closedTabIds) return
        leaveWith {
            val tab = tabRepository.getTab(tabId) ?: return@leaveWith null
            if (hasLeft) return@leaveWith null
            if (tab.isDuckAi()) {
                duckChat.reportDuckChatEntry(DuckChatEntryPoint.TAB_SWITCHER_EXISTING_CHAT, opensNewTab = false, hasPrompt = false)
            }
            tabRepository.updateTabLastAccess(tabId)
            tabRepository.select(tabId)
            Result.OpenedTab(tabId)
        }
    }

    fun onCloseTabsClicked() {
        leaveWith {
            val tabIds = closeInactive(shownTabIds() - closedTabIds).ifEmpty { return@leaveWith null }
            Result.ClosedTabs(tabIds)
        }
    }

    fun onTabCloseClicked(tabId: String) {
        if (hasLeft || isLeaving.value || !closedTabIds.add(tabId)) return
        val isLastTab = closedTabIds.containsAll(shownTabIds())
        if (isLastTab) {
            leaveWith {
                if (closeInactive(tabId)) Result.ClosedTabs(listOf(tabId)) else null
            }
        } else {
            viewModelScope.launch {
                if (!closeInactive(tabId)) return@launch
                undoableTabId = tabId
                _commands.send(Command.ShowUndoCloseTab(tabId))
            }
        }
    }

    /** Returns what to hand back to the caller, or null when there is nothing. */
    fun onLeave(): Result? {
        hasLeft = true
        // Nobody would offer Undo for these. Undone right away, so that it runs before the caller can delete the closed tabs.
        if (closingTabIds.isNotEmpty()) viewModelScope.launch { tabRepository.undoDeletable(closingTabIds.toList()) }
        return leavingResult ?: undoableTabId?.let { Result.ClosedTabs(listOf(it)) }
    }

    fun onUndoCloseTab(tabId: String) {
        if (hasLeft) return
        clearUndoableTab(tabId)
        closedTabIds.remove(tabId)
        viewModelScope.launch { tabRepository.undoDeletable(listOf(tabId)) }
    }

    fun onUndoCloseTabExpired(tabId: String) {
        // Undo can be tapped while the message is already on its way out, which still ends with a timeout.
        if (hasLeft || tabId !in closedTabIds) return
        clearUndoableTab(tabId)
        viewModelScope.launch { tabRepository.deleteTabs(listOf(tabId)) }
    }

    // A snackbar reports its end after its animation, when another tab may already be on offer.
    private fun clearUndoableTab(tabId: String) {
        if (undoableTabId == tabId) undoableTabId = null
    }

    /** Does nothing when already leaving. A null result means there was nothing to do after all, so the screen stays while it has tabs. */
    private fun leaveWith(result: suspend () -> Result?) {
        if (!isLeaving.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch {
            leavingResult = result()
            if (leavingResult != null) _commands.send(Command.Close) else isLeaving.value = false
        }
    }

    private suspend fun closeInactive(tabId: String): Boolean {
        val isClosed = closeInactive(listOf(tabId)).isNotEmpty()
        if (!isClosed) closedTabIds.remove(tabId)
        return isClosed
    }

    /** The view can be behind the database, so a tab the user just went back to is left alone. Returns the tabs that were closed. */
    private suspend fun closeInactive(tabIds: List<String>): List<String> {
        val cutoff = storedCutoff() ?: return emptyList()
        if (hasLeft) return emptyList()
        closingTabIds += tabIds
        val closed = tabRepository.markDeletableIfLastUsedBefore(tabIds, cutoff)
        closingTabIds -= tabIds.toSet()
        return if (hasLeft) emptyList() else closed
    }

    // InactiveTabsPolicy and the shown tabs can still follow the previous threshold, which could close tabs that are active again.
    private suspend fun storedCutoff(): LocalDateTime? {
        settingsStore.hasPendingWrites.firstOrNull { !it }
        val threshold = settingsStore.threshold.firstOrNull()
        // Checked last, because the feature can be turned off during the wait.
        if (!feature.self().isEnabled()) return null
        return threshold?.cutoff(timeProvider.localDateTimeNow())
    }

    private fun InactiveTabsState.isFor(threshold: InactiveTabsThreshold): Boolean = when (this) {
        InactiveTabsState.Unavailable -> true
        InactiveTabsState.NeverMove -> threshold == InactiveTabsThreshold.NEVER
        is InactiveTabsState.MoveAfter -> days == threshold.days
    }

    private fun shownTabIds(): List<String> = _viewState.value?.cards.orEmpty().map { it.card.tabId }

    private fun viewStateOrNull(
        state: InactiveTabsState,
        tabs: List<TabEntity>,
        layoutType: LayoutType,
        isFullUrlEnabled: Boolean,
    ): ViewState? {
        if (state !is InactiveTabsState.MoveAfter) return null
        val cards = tabs
            .filter { it.tabId in state.inactiveTabIds }
            .sortedByDescending { it.lastAccessTime }
            .map { it.toInactiveTabCard(layoutType) }
            .ifEmpty { return null }
        return ViewState(cards, layoutType, state.days, isFullUrlEnabled)
    }

    private fun TabEntity.toInactiveTabCard(layoutType: LayoutType): InactiveTabCard {
        val type = when (layoutType) {
            LayoutType.GRID -> if (isDuckAi()) TabCardType.DUCK_AI_GRID else TabCardType.GRID
            LayoutType.LIST -> if (isDuckAi()) TabCardType.DUCK_AI_LIST else TabCardType.LIST
        }
        val card = TabCard(
            tabId = tabId,
            title = if (type == TabCardType.DUCK_AI_LIST) title.orEmpty() else tabTitleResolver.resolveTitle(this, BrowserMode.REGULAR),
            url = url,
            previewFile = tabPreviewFile,
            viewed = viewed,
            isAboutBlank = isAboutBlank,
        )
        return InactiveTabCard(type, card)
    }

    private fun TabEntity.isDuckAi(): Boolean = url?.toUri()?.let(duckChat::isDuckChatUrl) == true
}
