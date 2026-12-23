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

package com.duckduckgo.app.global.view

import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.duckduckgo.app.browser.R
import com.duckduckgo.app.browser.api.WebViewCapabilityChecker
import com.duckduckgo.app.browser.api.WebViewCapabilityChecker.WebViewCapability.DeleteBrowsingData
import com.duckduckgo.app.fire.ManualDataClearing
import com.duckduckgo.app.fire.store.FireDataStore
import com.duckduckgo.app.fire.wideevents.DataClearingWideEvent
import com.duckduckgo.app.fire.wideevents.DataClearingWideEvent.TabType
import com.duckduckgo.app.firebutton.FireButtonStore
import com.duckduckgo.app.global.events.db.UserEventKey
import com.duckduckgo.app.global.events.db.UserEventsStore
import com.duckduckgo.app.pixels.AppPixelName
import com.duckduckgo.app.pixels.AppPixelName.FIRE_DIALOG_ANIMATION
import com.duckduckgo.app.pixels.AppPixelName.FIRE_DIALOG_CLEAR_PRESSED
import com.duckduckgo.app.pixels.AppPixelName.PRODUCT_TELEMETRY_SURFACE_DATA_CLEARING
import com.duckduckgo.app.settings.clear.FireClearOption
import com.duckduckgo.app.settings.clear.getPixelValue
import com.duckduckgo.app.settings.db.SettingsDataStore
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.statistics.pixels.Pixel.PixelParameter.FIRE_ANIMATION
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Daily
import com.duckduckgo.app.tabs.inactive.InactiveTabsFireSource
import com.duckduckgo.app.tabs.inactive.InactiveTabsPixelName
import com.duckduckgo.app.tabs.inactive.InactiveTabsPixelParameter
import com.duckduckgo.app.tabs.inactive.InactiveTabsPolicy
import com.duckduckgo.app.tabs.inactive.affectedTabsBucket
import com.duckduckgo.app.tabs.inactive.fireInactiveTabs
import com.duckduckgo.app.tabs.inactive.isInactive
import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.browsermode.api.BrowserModeDataProvider
import com.duckduckgo.browsermode.api.FireModeAvailability
import com.duckduckgo.codegen.annotations.ContributesViewModel
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.dataclearing.api.fire.FireDialogProvider.FireDialogOrigin
import com.duckduckgo.dataclearing.api.fire.FireDialogProvider.FireDialogOrigin.Browser
import com.duckduckgo.dataclearing.api.fire.FireDialogProvider.FireDialogOrigin.DuckAiContextualChat
import com.duckduckgo.dataclearing.api.fire.FireDialogProvider.FireDialogOrigin.Hatch
import com.duckduckgo.dataclearing.api.fire.FireDialogProvider.FireDialogOrigin.InactiveTabs
import com.duckduckgo.di.scopes.FragmentScope
import com.duckduckgo.downloads.api.DownloadsRepository
import com.duckduckgo.downloads.store.DownloadStatus
import com.duckduckgo.duckchat.api.DuckChat
import com.duckduckgo.duckchat.store.impl.DuckAiChatStore
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

@ContributesViewModel(FragmentScope::class)
class SingleTabFireDialogViewModel @Inject constructor(
    private val fireDataStore: FireDataStore,
    private val dataClearing: ManualDataClearing,
    private val dataClearingWideEvent: DataClearingWideEvent,
    private val pixel: Pixel,
    private val settingsDataStore: SettingsDataStore,
    private val userEventsStore: UserEventsStore,
    private val fireButtonStore: FireButtonStore,
    private val dispatcherProvider: DispatcherProvider,
    private val tabRepository: TabRepository,
    private val tabRepositoryProvider: BrowserModeDataProvider<TabRepository>,
    private val fireModeAvailability: FireModeAvailability,
    private val webViewCapabilityChecker: WebViewCapabilityChecker,
    private val downloadsRepository: DownloadsRepository,
    private val duckChat: DuckChat,
    private val browserMode: BrowserMode,
    private val duckAiChatStore: DuckAiChatStore,
    private val inactiveTabsPolicy: InactiveTabsPolicy,
) : ViewModel() {

    private val isFireMode: Boolean get() = browserMode == BrowserMode.FIRE

    var shouldRestartAfterClearing: Boolean = true
        private set

    private val origin = MutableStateFlow<FireDialogOrigin?>(null)
    val viewState: StateFlow<ViewState> = origin
        .filterNotNull()
        .map { mapToViewState(it) }
        .flowOn(dispatcherProvider.io())
        .stateIn(viewModelScope, SharingStarted.Eagerly, ViewState.Loading)

    // Capacity set to 3 to handle the onDeleteAllClicked() command burst:
    // OnClearStarted -> PlayAnimation -> ClearingComplete
    private val command = Channel<Command>(3, BufferOverflow.DROP_OLDEST)

    fun commands(): Flow<Command> = command.receiveAsFlow()

    init {
        viewModelScope.launch {
            val state = viewState.filterIsInstance<ViewState.Loaded>().firstOrNull()
            onShow(state)
        }
    }

    fun setOrigin(dialogOrigin: FireDialogOrigin) {
        origin.update { dialogOrigin }
    }

    fun onCancel() {
        viewModelScope.launch {
            command.send(Command.OnCancel)
        }
    }

    fun onDeleteAllClicked() {
        if (isFireMode) {
            onDeleteAllClickedInFireMode()
        } else {
            onDeleteAllClickedInRegularMode()
        }
    }

    private fun onDeleteAllClickedInRegularMode() {
        viewModelScope.launch {
            command.send(Command.OnClearStarted)
            fireDataClearingSurfacePixels()
            pixel.enqueueFire(FIRE_DIALOG_CLEAR_PRESSED)
            pixel.enqueueFire(
                AppPixelName.FIRE_DIALOG_CLEAR_PRESSED_DAILY,
                mapOf(Pixel.PixelParameter.BROWSER_MODE to browserMode.name.lowercase()),
                type = Daily(),
            )

            playFireAnimationIfEnabled()

            withContext(dispatcherProvider.io()) {
                fireButtonStore.incrementFireButtonUseCount()
                userEventsStore.registerUserEvent(UserEventKey.FIRE_BUTTON_EXECUTED)
                val clearOptions = fireDataStore.getManualClearOptions()
                val stateData = (viewState.value as? ViewState.Loaded)?.stateData
                dataClearingWideEvent.start(
                    entryPoint = DataClearingWideEvent.EntryPoint.ALL_TABS_BURN,
                    clearOptions = clearOptions,
                    browserMode = browserMode,
                    tabType = stateData?.let { if (it.isDuckAiTab) TabType.AI else TabType.WEB },
                    tabCount = stateData?.tabCount,
                )
                try {
                    dataClearing.clearDataUsingManualFireOptions(browserMode = browserMode)
                    dataClearingWideEvent.finishSuccess()
                } catch (e: Exception) {
                    dataClearingWideEvent.finishFailure(e)
                    throw e
                }
            }

            command.send(Command.ClearingComplete)
        }
    }

    private fun onDeleteAllClickedInFireMode() {
        viewModelScope.launch {
            // Burning all Fire tabs deletes every Fire tab and its data, then lands the user on the
            // empty tab switcher in Fire mode (see EVENT_ON_FIRE_TABS_CLEARED)
            shouldRestartAfterClearing = false
            command.send(Command.OnClearStarted)
            fireDataClearingSurfacePixels()

            val fireAnimationEnabled = withContext(dispatcherProvider.io()) {
                settingsDataStore.fireAnimationEnabled
            }
            if (fireAnimationEnabled) {
                command.send(Command.PlayAnimation)
            }

            withContext(dispatcherProvider.io()) {
                val stateData = (viewState.value as? ViewState.Loaded)?.stateData
                dataClearingWideEvent.start(
                    entryPoint = DataClearingWideEvent.EntryPoint.ALL_TABS_BURN,
                    clearOptions = setOf(FireClearOption.TABS, FireClearOption.DATA, FireClearOption.DUCKAI_CHATS),
                    browserMode = browserMode,
                    tabType = stateData?.let { if (it.isDuckAiTab) TabType.AI else TabType.WEB },
                    tabCount = stateData?.tabCount,
                )
                try {
                    dataClearing.clearDataUsingManualFireOptions(browserMode = browserMode)
                    dataClearingWideEvent.finishSuccess()
                } catch (e: Exception) {
                    dataClearingWideEvent.finishFailure(e)
                    throw e
                }
            }

            command.send(Command.OnFireTabsClearComplete)
        }
    }

    fun onDeleteSelectedChatsClicked() {
        val selectedChatUrls = (origin.value as? FireDialogOrigin.ChatHistory)?.selectedChatUrls ?: return
        clearDuckAiChats(selectedChatUrls)
    }

    fun onDeleteSingleChatClicked() {
        val chatUrl = (origin.value as? FireDialogOrigin.ChatAutocomplete)?.chatUrl ?: return
        clearDuckAiChats(setOf(chatUrl))
    }

    private fun clearDuckAiChats(chatUrls: Set<String>) {
        viewModelScope.launch {
            shouldRestartAfterClearing = false
            command.send(Command.OnClearStarted)
            fireDataClearingSurfacePixels()

            val fireAnimationEnabled = withContext(dispatcherProvider.io()) {
                settingsDataStore.fireAnimationEnabled
            }
            if (fireAnimationEnabled) {
                command.send(Command.PlayAnimation)
            }

            withContext(dispatcherProvider.io()) {
                dataClearingWideEvent.start(
                    entryPoint = DataClearingWideEvent.EntryPoint.DUCKAI_CHAT_DELETION,
                    clearOptions = setOf(FireClearOption.DUCKAI_CHATS),
                    browserMode = browserMode,
                )
                try {
                    dataClearing.clearSelectedDuckAiChats(chatUrls, browserMode)
                    dataClearingWideEvent.finishSuccess()
                } catch (e: Exception) {
                    dataClearingWideEvent.finishFailure(e)
                    throw e
                }
            }

            // Distinct from ClearingComplete (which the restart paths use): this carries the origin
            // out to listeners once the chats are actually gone from the store, so callers can
            // reconcile UI (e.g. re-fetch the omnibar chat suggestions) against real state.
            command.send(Command.OnChatClearComplete)
        }
    }

    fun onDeleteThisTabClicked() {
        viewModelScope.launch {
            shouldRestartAfterClearing = false

            val target = withContext(dispatcherProvider.io()) { resolveTarget(origin.value) }
            val currentMode = target?.second ?: browserMode
            val browserModeParams = mapOf(Pixel.PixelParameter.BROWSER_MODE to currentMode.name.lowercase())

            pixel.enqueueFire(AppPixelName.FIRE_DIALOG_CLEAR_SINGLE_TAB_PRESSED, browserModeParams)
            pixel.enqueueFire(AppPixelName.FIRE_DIALOG_CLEAR_SINGLE_TAB_PRESSED_DAILY, browserModeParams, type = Daily())
            fireDataClearingSurfacePixels()

            command.send(Command.OnClearStarted)

            playFireAnimationIfEnabled()

            val isContextualChatClear = origin.value == DuckAiContextualChat
            val stateData = (viewState.value as? ViewState.Loaded)?.stateData
            val entryPoint = if (isContextualChatClear) {
                DataClearingWideEvent.EntryPoint.DUCKAI_CHAT_DELETION
            } else {
                DataClearingWideEvent.EntryPoint.SINGLE_TAB_BURN
            }
            val clearOptions = if (isContextualChatClear) {
                setOf(FireClearOption.DUCKAI_CHATS)
            } else {
                // Burning a tab always takes the tab, its site data and its chat
                setOf(
                    FireClearOption.TABS,
                    FireClearOption.DATA,
                    FireClearOption.DUCKAI_CHATS,
                )
            }

            val result = withContext(dispatcherProvider.io()) {
                dataClearingWideEvent.start(
                    entryPoint = entryPoint,
                    clearOptions = clearOptions,
                    browserMode = currentMode,
                    tabType = stateData?.let { if (it.isDuckAiTab) TabType.AI else TabType.WEB },
                    tabCount = openTabCountFor(currentMode),
                )

                if (target != null) {
                    val (tabId, mode) = target
                    try {
                        if (origin.value == DuckAiContextualChat) {
                            dataClearing.clearTabContextualChat(tabId, mode)
                        } else {
                            dataClearing.clearSingleTabData(
                                tabId = tabId,
                                replaceCurrentTab = origin.value !is Hatch,
                                browserMode = mode,
                            )
                        }
                    } catch (e: Exception) {
                        ClearDataResult.Error(e)
                    }
                } else {
                    null
                }
            }

            finishTabClear(result) {
                if (!isContextualChatClear) {
                    // in case of contextual chat the origin tab is never closed, don't need this
                    waitForTabsToUpdate(target?.first)
                }
            }
        }
    }

    fun onDeleteInactiveTabsClicked() {
        val inactiveTabs = origin.value as? InactiveTabs ?: return
        shouldRestartAfterClearing = false
        viewModelScope.launch {
            val tabIds = withContext(dispatcherProvider.io()) { stillInactive(inactiveTabs.tabIds) }
            if (tabIds.isEmpty()) {
                command.send(Command.OnCancel)
                return@launch
            }

            fireDataClearingSurfacePixels()
            pixel.fireInactiveTabs(
                InactiveTabsPixelName.DELETED,
                mapOf(
                    InactiveTabsPixelParameter.SOURCE to inactiveTabs.source.toFireSource().pixelValue,
                    InactiveTabsPixelParameter.COUNT_BUCKET to affectedTabsBucket(tabIds.size),
                ),
            )
            command.send(Command.OnClearStarted)
            playFireAnimationIfEnabled()

            // The host may finish as soon as its tabs are gone. Their chats and history still have to be deleted.
            withContext(NonCancellable) {
                val result = withContext(dispatcherProvider.io()) {
                    dataClearingWideEvent.start(
                        entryPoint = DataClearingWideEvent.EntryPoint.INACTIVE_TABS_BURN,
                        clearOptions = setOf(FireClearOption.TABS, FireClearOption.DATA, FireClearOption.DUCKAI_CHATS),
                        browserMode = BrowserMode.REGULAR,
                        tabCount = openTabCountFor(BrowserMode.REGULAR),
                    )
                    try {
                        dataClearing.clearTabsData(tabIds)
                    } catch (e: Exception) {
                        ClearDataResult.Error(e)
                    }
                }
                finishTabClear(result)
            }
        }
    }

    private suspend fun stillInactive(tabIds: List<String>): List<String> {
        val regularTabs = tabRepositoryProvider.forMode(BrowserMode.REGULAR)
        val cutoff = inactiveTabsPolicy.inactiveCutoff()
        val selectedTabId = regularTabs.getSelectedTab()?.tabId
        val sheetTabIds = tabIds.toSet()
        return regularTabs.getTabs()
            .filter { it.tabId in sheetTabIds && it.isInactive(cutoff, selectedTabId) }
            .map { it.tabId }
    }

    private fun InactiveTabs.Source.toFireSource() = when (this) {
        InactiveTabs.Source.TAB_SWITCHER -> InactiveTabsFireSource.BANNER_MENU
        InactiveTabs.Source.INACTIVE_TABS_SCREEN -> InactiveTabsFireSource.VIEW_FIRE_BUTTON
    }

    private suspend fun playFireAnimationIfEnabled() {
        val (selectedFireAnimation, fireAnimationEnabled) = withContext(dispatcherProvider.io()) {
            settingsDataStore.selectedFireAnimation to settingsDataStore.fireAnimationEnabled
        }

        pixel.enqueueFire(
            pixel = FIRE_DIALOG_ANIMATION,
            parameters = mapOf(FIRE_ANIMATION to selectedFireAnimation.getPixelValue()),
        )

        if (fireAnimationEnabled) {
            command.send(Command.PlayAnimation)
        }
    }

    private suspend fun finishTabClear(
        result: ClearDataResult?,
        beforeSuccess: suspend () -> Unit = {},
    ) {
        when (result) {
            is ClearDataResult.FeatureNotSupported -> {
                dataClearingWideEvent.finishFailure("feature_not_supported")
                command.send(Command.OnSingleTabClearFeatureNotSupported)
            }
            is ClearDataResult.Success -> {
                dataClearingWideEvent.finishSuccess()
                beforeSuccess()
                command.send(Command.OnSingleTabClearComplete)
            }
            else -> {
                val error = (result as? ClearDataResult.Error)?.exception
                if (error != null) {
                    dataClearingWideEvent.finishFailure(error)
                } else {
                    dataClearingWideEvent.finishFailure("tab_not_found")
                }
                command.send(Command.OnSingleTabClearError)
            }
        }
    }

    private suspend fun onShow(state: ViewState.Loaded?) {
        command.send(Command.OnShow)
        pixel.fire(AppPixelName.FIRE_DIALOG_SHOWN, mapOf(Pixel.PixelParameter.BROWSER_MODE to browserMode.name.lowercase()))

        withContext(dispatcherProvider.io()) {
            if (state?.isSiteDataSubtitleVisible == true && !state.isInactiveTabsDeletion) {
                settingsDataStore.singleTabFireDialogShownCount++
            }
            if (state?.isChatsSubtitleVisible == true) {
                settingsDataStore.fireDialogChatsSubtitleShownCount++
            }
        }
    }

    private suspend fun mapToViewState(dialogOrigin: FireDialogOrigin): ViewState.Loaded {
        // These origins skip the tab/download/WebView probes — the selected tab has no bearing on them.
        val isTabAware = dialogOrigin !is FireDialogOrigin.ChatHistory &&
            dialogOrigin !is FireDialogOrigin.ChatAutocomplete &&
            dialogOrigin !is InactiveTabs

        val isDuckAiChatsSelected =
            isTabAware && fireDataStore.isManualClearOptionSelected(FireClearOption.DUCKAI_CHATS)
        val isDeleteBrowsingDataSupported = isTabAware && webViewCapabilityChecker.isSupported(DeleteBrowsingData)
        val downloads = if (isTabAware) downloadsRepository.getDownloads() else emptyList()
        val targetTabUrl = if (isTabAware) resolveTargetTabUrl(dialogOrigin) else null
        val tabCount = if (isTabAware) tabRepository.getOpenTabCount() else 0
        val isDuckAiTab = dialogOrigin == DuckAiContextualChat ||
            targetTabUrl?.let { duckChat.isDuckChatUrl(it.toUri()) } == true
        val isDeleteThisTabAvailable = (isDeleteBrowsingDataSupported && dialogOrigin == Browser) ||
            dialogOrigin == DuckAiContextualChat ||
            dialogOrigin is Hatch
        val shownCount = settingsDataStore.singleTabFireDialogShownCount
        // Duck.ai tabs are excluded later in ViewState, where the Duck.ai-tab layout is decided.
        val isChatsSubtitleEligible = (dialogOrigin == Browser || dialogOrigin == FireDialogOrigin.TabSwitcher || dialogOrigin is Hatch) &&
            !isFireMode &&
            !isDuckAiChatsSelected &&
            settingsDataStore.fireDialogChatsSubtitleShownCount < CHATS_SUBTITLE_SHOWN_LIMIT &&
            duckChat.isEnabled() &&
            duckAiChatStore.hasChats()

        val titleSource: TitleSource = when (dialogOrigin) {
            is FireDialogOrigin.ChatHistory -> TitleSource.Plural(
                pluralsId = R.plurals.fireDialogDeleteCountTitle,
                count = dialogOrigin.count,
            )
            is InactiveTabs -> TitleSource.Plural(
                pluralsId = R.plurals.inactiveTabsFireDialogTitle,
                count = dialogOrigin.tabIds.size,
            )
            is FireDialogOrigin.ChatAutocomplete -> TitleSource.Static(R.string.singleTabFireDialogTitleDuckAi)
            else -> {
                val titleResId = when {
                    isDuckAiTab && isDeleteThisTabAvailable -> R.string.singleTabFireDialogTitleDuckAi
                    isFireMode -> R.string.singleTabFireDialogTitleFireMode
                    isDuckAiChatsSelected -> R.string.singleTabFireDialogTitleWithChats
                    else -> R.string.singleTabFireDialogTitle
                }
                TitleSource.Static(titleResId)
            }
        }

        return ViewState.Loaded(
            stateData = ViewState.Loaded.StateData(
                isDuckAiChatsSelected = isDuckAiChatsSelected,
                isSingleTabEnabled = isDeleteBrowsingDataSupported,
                isDuckAiTab = isDuckAiTab,
                tabCount = tabCount,
                isSiteDataSubtitleEligible = dialogOrigin is InactiveTabs ||
                    (isTabAware && shownCount < DIALOG_WARNING_MESSAGE_SHOWN_LIMIT),
                isDownloadsSubtitleEligible = downloads.any { download -> download.downloadStatus == DownloadStatus.STARTED },
                isFirePictogramVisible = settingsDataStore.fireAnimationEnabled,
                titleSource = titleSource,
                isChatsSubtitleEligible = isChatsSubtitleEligible,
            ),
            origin = dialogOrigin,
        )
    }

    private suspend fun resolveTarget(dialogOrigin: FireDialogOrigin?): Pair<String, BrowserMode>? = when (dialogOrigin) {
        is Hatch -> findTabAcrossModes(dialogOrigin.tabId)?.let { (mode, tab) -> tab.tabId to mode }
        else -> tabRepository.getSelectedTab()?.let { it.tabId to browserMode }
    }

    private suspend fun resolveTargetTabUrl(dialogOrigin: FireDialogOrigin): String? = when (dialogOrigin) {
        is Hatch -> findTabAcrossModes(dialogOrigin.tabId)?.second?.url
        else -> tabRepository.getSelectedTab()?.url
    }

    // The Hatch renders in Regular mode but can target either Regular or Fire mode
    private fun openTabCountFor(mode: BrowserMode): Int = tabRepositoryProvider.forMode(mode).getOpenTabCount()

    private suspend fun findTabAcrossModes(tabId: String): Pair<BrowserMode, TabEntity>? {
        val modes = if (fireModeAvailability.isAvailable()) BrowserMode.entries else listOf(BrowserMode.REGULAR)

        // The Hatch renders in Regular mode but can offer a Fire tab, so its tab must be looked up
        // across all repositories. Tab ids are unique across both, so at most one match exists.
        return modes.firstNotNullOfOrNull { mode ->
            tabRepositoryProvider.forMode(mode).getTab(tabId)?.let { mode to it }
        }
    }

    private suspend fun waitForTabsToUpdate(originalTabId: String?) {
        // wait for the tab selection to change before signaling completion
        withTimeoutOrNull(TAB_UPDATE_TIMEOUT_MS) {
            tabRepository.flowSelectedTab.firstOrNull { it?.tabId != originalTabId }
        }
        delay(500)
    }

    private fun fireDataClearingSurfacePixels() {
        pixel.enqueueFire(PRODUCT_TELEMETRY_SURFACE_DATA_CLEARING)
        pixel.enqueueFire(AppPixelName.PRODUCT_TELEMETRY_SURFACE_DATA_CLEARING_DAILY, type = Daily())
    }

    sealed class ViewState {
        data object Loading : ViewState()

        data class Loaded(
            val stateData: StateData,
            val origin: FireDialogOrigin,
        ) : ViewState() {
            val isDuckAiTabInBrowser: Boolean
                get() = (stateData.isDuckAiTab && (origin == Browser || origin is Hatch)) || origin == DuckAiContextualChat

            val isInChatSelectionMode: Boolean
                get() = origin is FireDialogOrigin.ChatHistory

            val isSingleChatDeletion: Boolean
                get() = origin is FireDialogOrigin.ChatAutocomplete

            val isInactiveTabsDeletion: Boolean
                get() = origin is InactiveTabs

            val isDeleteThisTabButtonVisible: Boolean
                get() = (stateData.isSingleTabEnabled && origin == Browser) ||
                    origin == DuckAiContextualChat ||
                    origin is Hatch

            val isDeleteAllButtonVisible: Boolean
                get() = origin != DuckAiContextualChat &&
                    origin !is Hatch &&
                    !(isDuckAiTabInBrowser && stateData.isSingleTabEnabled)

            val isSiteDataSubtitleVisible: Boolean
                get() = stateData.isSiteDataSubtitleEligible && !isDuckAiTabInBrowser

            val isDownloadsSubtitleVisible: Boolean
                get() = stateData.isDownloadsSubtitleEligible && !isDuckAiTabInBrowser

            /** Yields to the other subtitles, which carry the more urgent warning. */
            val isChatsSubtitleVisible: Boolean
                get() = stateData.isChatsSubtitleEligible &&
                    !isDuckAiTabInBrowser &&
                    !isSiteDataSubtitleVisible &&
                    !isDownloadsSubtitleVisible

            /**
             * Settings opens the sheet from Data Clearing itself, so the button would lead back to the same screen.
             * Deleting inactive tabs always takes the tabs and their site data, whatever the settings say.
             */
            val isDataClearingSettingsButtonVisible: Boolean
                get() = origin != FireDialogOrigin.Settings && !isInactiveTabsDeletion

            data class StateData(
                val isDuckAiChatsSelected: Boolean = false,
                val isSingleTabEnabled: Boolean = false,
                val isDuckAiTab: Boolean = false,
                val tabCount: Int = 0,
                val isSiteDataSubtitleEligible: Boolean = false,
                val isDownloadsSubtitleEligible: Boolean = false,
                val isFirePictogramVisible: Boolean = true,
                val titleSource: TitleSource = TitleSource.Static(R.string.singleTabFireDialogTitle),
                val isChatsSubtitleEligible: Boolean = false,
            )
        }
    }

    sealed class TitleSource {
        data class Static(val resId: Int) : TitleSource()
        data class Plural(val pluralsId: Int, val count: Int) : TitleSource()
    }

    sealed class Command {
        data object PlayAnimation : Command()
        data object ClearingComplete : Command()
        data object OnShow : Command()
        data object OnCancel : Command()
        data object OnClearStarted : Command()
        data object OnFireTabsClearComplete : Command()
        data object OnSingleTabClearComplete : Command()
        data object OnChatClearComplete : Command()
        data object OnSingleTabClearFeatureNotSupported : Command()
        data object OnSingleTabClearError : Command()
    }

    companion object {
        private const val DIALOG_WARNING_MESSAGE_SHOWN_LIMIT = 2
        private const val CHATS_SUBTITLE_SHOWN_LIMIT = 3
        private const val TAB_UPDATE_TIMEOUT_MS = 5000L
    }
}
