/*
 * Copyright (c) 2018 DuckDuckGo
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

package com.duckduckgo.app.tabs.ui

import androidx.core.net.toUri
import androidx.lifecycle.LiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.asLiveData
import androidx.lifecycle.viewModelScope
import com.duckduckgo.app.browser.api.OmnibarRepository
import com.duckduckgo.app.browser.duckchat.isEmptyDuckAiChat
import com.duckduckgo.app.browser.favicon.FaviconManager
import com.duckduckgo.app.browser.omnibar.OmnibarType
import com.duckduckgo.app.browser.tabs.transition.NewTabMotion
import com.duckduckgo.app.browser.tabs.transition.NewTabTransitionConfigProvider
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.fire.promo.FireTabsPromos
import com.duckduckgo.app.pixels.AppPixelName
import com.duckduckgo.app.pixels.AppPixelName.TAB_MANAGER_GRID_VIEW_BUTTON_CLICKED
import com.duckduckgo.app.pixels.AppPixelName.TAB_MANAGER_LIST_VIEW_BUTTON_CLICKED
import com.duckduckgo.app.pixels.BrowserModeSwitchSource
import com.duckduckgo.app.pixels.duckchat.createWasUsedBeforePixelParams
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Daily
import com.duckduckgo.app.tabs.TabManagerFeatureFlags
import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.app.tabs.model.TabSwitcherData.LayoutType
import com.duckduckgo.app.tabs.model.TabSwitcherData.LayoutType.GRID
import com.duckduckgo.app.tabs.model.TabSwitcherData.LayoutType.LIST
import com.duckduckgo.app.tabs.store.TabSwitcherDataStore
import com.duckduckgo.app.tabs.ui.TabSwitcherItem.Tab
import com.duckduckgo.app.tabs.ui.TabSwitcherItem.Tab.DuckAiTab
import com.duckduckgo.app.tabs.ui.TabSwitcherItem.Tab.NormalTab
import com.duckduckgo.app.tabs.ui.TabSwitcherItem.Tab.SelectableTab
import com.duckduckgo.app.tabs.ui.TabSwitcherItem.TrackersAnimationInfoPanel
import com.duckduckgo.app.tabs.ui.TabSwitcherItem.TrackersAnimationInfoPanel.Companion.TRACKER_ANIMATION_PANEL_ID
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.Command.BookmarkTabsRequest
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.Command.DismissAnimatedTileDismissalDialog
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.Command.ShareLink
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.Command.ShareLinks
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.Command.ShowAnimatedTileDismissalDialog
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.Command.ShowUndoBookmarkMessage
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.ViewState.Mode
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.ViewState.Mode.Normal
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.ViewState.Mode.Selection
import com.duckduckgo.app.trackerdetection.WebTrackersBlockedHistory
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.browsermode.api.BrowserModeDataProvider
import com.duckduckgo.browsermode.api.BrowserModeStateHolder
import com.duckduckgo.browsermode.api.FireModeAvailability
import com.duckduckgo.codegen.annotations.ContributesViewModel
import com.duckduckgo.common.ui.tabs.SwipingTabsFeatureProvider
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.common.utils.SingleLiveEvent
import com.duckduckgo.common.utils.baseHost
import com.duckduckgo.common.utils.extensions.combine
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.duckchat.api.AskAboutTabsResult
import com.duckduckgo.duckchat.api.DuckAiAskActions
import com.duckduckgo.duckchat.api.DuckAiFeatureState
import com.duckduckgo.duckchat.api.DuckAiSessionCallback
import com.duckduckgo.duckchat.api.DuckAiSessionExitTrigger
import com.duckduckgo.duckchat.api.DuckChat
import com.duckduckgo.duckchat.api.DuckChatEntryPoint
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName
import com.duckduckgo.remote.messaging.api.RemoteMessageModel
import com.duckduckgo.savedsites.api.SavedSitesRepository
import com.duckduckgo.savedsites.api.models.SavedSite.Bookmark
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@ContributesViewModel(ActivityScope::class)
class TabSwitcherViewModel @Inject constructor(
    private val tabRepositoryProvider: BrowserModeDataProvider<TabRepository>,
    private val browserModeStateHolder: BrowserModeStateHolder,
    private val fireModeAvailability: FireModeAvailability,
    private val dispatcherProvider: DispatcherProvider,
    private val pixel: Pixel,
    private val swipingTabsFeature: SwipingTabsFeatureProvider,
    private val duckChat: DuckChat,
    private val duckAiFeatureState: DuckAiFeatureState,
    private val webTrackersBlockedHistory: WebTrackersBlockedHistory,
    private val tabSwitcherDataStore: TabSwitcherDataStore,
    private val faviconManager: FaviconManager,
    private val savedSitesRepository: SavedSitesRepository,
    private val trackersAnimationInfoPanelPixels: TrackersAnimationInfoPanelPixels,
    private val omnibarRepository: OmnibarRepository,
    private val tabTitleResolver: TabTitleResolver,
    private val duckAiSessionCallback: DuckAiSessionCallback,
    @param:AppCoroutineScope private val appCoroutineScope: CoroutineScope,
    private val fireTabsPromos: FireTabsPromos,
    private val remoteMessageModel: RemoteMessageModel,
    private val tabManagerFeatureFlags: TabManagerFeatureFlags,
    private val newTabTransitionConfigProvider: NewTabTransitionConfigProvider,
) : ViewModel() {

    private val fireModeAvailable = fireModeAvailability.isAvailable()

    // Mode-switch orchestrator: observes the mode it also writes via switchTo().
    @Suppress("DenyListedApi")
    val currentMode: StateFlow<BrowserMode> =
        if (fireModeAvailable) {
            browserModeStateHolder.currentMode
        } else {
            MutableStateFlow(BrowserMode.REGULAR)
        }

    private val tabRepositoryFlow = currentMode.mapLatest {
        tabRepositoryProvider.forMode(it)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(),
        tabRepositoryProvider.forMode(currentMode.value),
    )

    private val tabRepository: TabRepository
        get() = tabRepositoryFlow.value

    val command: SingleLiveEvent<Command> = SingleLiveEvent()

    private val _viewState = MutableStateFlow(
        ViewState(
            isSplitOmnibarEnabled = omnibarRepository.omnibarType == OmnibarType.SPLIT,
            isBrowserModeToggleVisible = fireModeAvailable,
            browserMode = currentMode.value,
        ),
    )

    private var tabSwitcherPromoHandled = false

    private var isTabLongPressMenuEnabled = false
    private var isTabHeld = false
    private var isLongPressPixelPending = false
    private var longPressMenuShowsAskDuckAi = false
    private var isSelectionMenuShownPixelPending = false

    // Not injected: the actions are bound to one activity's browser mode, and this view model outlives the activity
    // that a mode toggle recreates, so it would keep asking in the mode the tab manager opened in.
    private val duckAiAskActions = MutableStateFlow<DuckAiAskActions?>(null)
    private val selectionMenuOpens = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    init {
        viewModelScope.launch {
            val showPromo = withContext(dispatcherProvider.io()) {
                val activeMessage = remoteMessageModel.getActiveMessage()
                val isFireTabsCampaign = activeMessage?.id == FireTabsPromos.FIRE_TABS_PROMO_MESSAGE_ID
                isFireTabsCampaign &&
                    currentMode.value == BrowserMode.REGULAR &&
                    fireTabsPromos.canShowTabSwitcherPromo()
            }
            // Re-check the dismiss flag after the suspending read: the user may have toggled modes meanwhile.
            if (showPromo && !tabSwitcherPromoHandled) {
                tabSwitcherPromoHandled = true
                fireTabsPromos.onTabSwitcherPromoShown()
                pixel.fire(AppPixelName.FIRE_TABS_PROMO_TAB_SWITCHER_SHOWN)
                _viewState.update { it.copy(isFireTabsPromoVisible = true) }
            }
        }
        viewModelScope.launch {
            val isDuckAiChatsMenuEnabled = withContext(dispatcherProvider.io()) {
                tabManagerFeatureFlags.duckAiChatsMenu().isEnabled()
            }
            _viewState.update { it.copy(isDuckAiChatsMenuEnabled = isDuckAiChatsMenuEnabled) }
        }
        viewModelScope.launch {
            isTabLongPressMenuEnabled = withContext(dispatcherProvider.io()) {
                tabManagerFeatureFlags.tabLongPressMenu().isEnabled()
            }
        }
        viewModelScope.launch {
            val selectedTabs = _viewState.map { (it.mode as? Selection)?.selectedTabs.orEmpty() }.distinctUntilChanged()
            // Page saves don't emit, so opening the menu checks again for a page saved since the selection last changed.
            val menuOpens = selectionMenuOpens.onStart { emit(Unit) }
            combine(duckAiAskActions.filterNotNull(), selectedTabs, menuOpens) { askActions, tabIds, _ -> askActions to tabIds }
                .collectLatest { (askActions, tabIds) ->
                    val canAsk = tabIds.isNotEmpty() && askActions.canAskAboutTabs(tabIds)
                    _viewState.update { it.copy(canAskAboutSelectedTabs = canAsk) }
                    if (isSelectionMenuShownPixelPending) {
                        isSelectionMenuShownPixelPending = false
                        if (canAsk) fireAskDuckAiShownPixels(AskDuckAiMenu.MORE)
                    }
                }
        }
    }

    private val tabSwitcherItemsFlow: Flow<TabItems> = tabRepositoryFlow.flatMapLatest { repo ->
        combine(
            repo.flowTabs.debounce(100.milliseconds),
            repo.flowSelectedTab,
            // Only the mode shapes the items; other view state changes would otherwise rebuild the whole list.
            _viewState.map { it.mode }.distinctUntilChanged(),
            tabSwitcherDataStore.isTrackersAnimationInfoTileHidden(),
            currentMode,
            repo.tabSwitcherData.map { it.layoutType }.distinctUntilChanged(),
        ) { tabEntities, activeTab, mode, isAnimationTileDismissed, browserMode, layoutType ->
            getTabItems(tabEntities, activeTab, isAnimationTileDismissed, mode, browserMode, layoutType)
        }
            .map<List<TabSwitcherItem>, TabItems> { TabItems.Loaded(it) }
            .onStart { emit(TabItems.NotInitialized) }
    }

    val tabSwitcherItemsLiveData: LiveData<List<TabSwitcherItem>> = tabSwitcherItemsFlow.map { it.itemsOrEmpty }.asLiveData()

    val viewState = combine(
        _viewState,
        tabSwitcherItemsFlow,
        tabRepositoryFlow.flatMapLatest { it.tabSwitcherData },
        duckAiFeatureState.showOmnibarShortcutOnNtpAndOnFocus,
        currentMode,
        tabRepositoryProvider.forMode(BrowserMode.REGULAR).flowTabs.map { it.size },
    ) { viewState, tabItems, tabSwitcherData, showDuckAiButton, browserMode, regularTabCount ->
        viewState.copy(
            tabItems = tabItems,
            layoutType = tabSwitcherData.layoutType,
            isDuckAIButtonVisible = showDuckAiButton,
            browserMode = browserMode,
            regularTabCount = regularTabCount,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(),
        initialValue = _viewState.value,
    )

    // all tab items, including the animated tile
    val tabSwitcherItems: List<TabSwitcherItem>
        get() = viewState.value.tabSwitcherItems

    // only the actual browser tabs
    val tabs: List<Tab>
        get() = tabSwitcherItems.filterIsInstance<Tab>()

    private val recentlySavedBookmarks = mutableListOf<Bookmark>()

    // to be used in places where selection mode is required
    private val selectionMode: Selection
        get() = requireNotNull(viewState.value.mode as Selection)

    sealed class Command {
        data object Close : Command()
        data class CloseAndSelectTab(val tabId: String) : Command()
        data class CloseAndShowUndoMessage(val deletedTabIds: List<String>) : Command()
        data class CloseTabsRequest(
            val tabIds: List<String>,
            val isClosingOtherTabs: Boolean = false,
        ) : Command()

        data class CloseAllTabsRequest(val numTabs: Int) : Command()
        data object ShowAnimatedTileDismissalDialog : Command()
        data object DismissAnimatedTileDismissalDialog : Command()
        data class ShareLink(
            val link: String,
            val title: String,
        ) : Command()

        data class ShareLinks(val links: List<String>) : Command()
        data class BookmarkTabsRequest(val tabIds: List<String>) : Command()
        data class ShowUndoBookmarkMessage(val numBookmarks: Int) : Command()
        data class ShowUndoDeleteTabsMessage(val tabIds: List<String>) : Command()
        data object ShowFireBottomSheet : Command()
        data object DismissSnackbar : Command()
        data object SwitchToRegularModeAndClose : Command()
        data object ShowDuckAiChatsMenu : Command()
        data object ShowTabsNotAttachableMessage : Command()

        /**
         * Closes the tab manager and shows [tabId], growing it in with [motion].
         *
         * [requestId] is the id of the tap that opened the tab. When [motion] is null, the tab shows without the transition.
         */
        data class CloseToNewTab(
            val requestId: Long,
            val tabId: String,
            val motion: NewTabMotion?,
        ) : Command()
    }

    fun onNewTabRequested(
        fromOverflowMenu: Boolean = false,
        newTabRequestId: Long? = null,
    ) = viewModelScope.launch {
        tabRepository.getSelectedTab()?.tabId?.let { tabId ->
            duckAiSessionCallback.onExitIntent(tabId, DuckAiSessionExitTrigger.NEW_TAB_OPENED)
        }
        val reusedTab = if (swipingTabsFeature.isEnabled) {
            tabs.firstOrNull { tabItem ->
                tabItem.isNewTabPage && !tabItem.hasSourceTab
            }
        } else {
            null
        }
        val tabId = if (reusedTab != null) {
            tabRepository.select(tabId = reusedTab.id)
            reusedTab.id
        } else {
            tabRepository.add()
        }

        closeToTab(tabId, newTabRequestId, reused = reusedTab != null)
        val browserModeParam = mapOf(Pixel.PixelParameter.BROWSER_MODE to currentMode.value.name.lowercase())
        if (fromOverflowMenu) {
            pixel.fire(AppPixelName.TAB_MANAGER_MENU_NEW_TAB_PRESSED, browserModeParam)
        } else {
            pixel.fire(AppPixelName.TAB_MANAGER_NEW_TAB_CLICKED, browserModeParam)
        }
    }

    fun onFireButtonTapped() {
        val params = mapOf(Pixel.PixelParameter.BROWSER_MODE to currentMode.value.name.lowercase())
        pixel.fire(AppPixelName.FORGET_ALL_PRESSED_TABSWITCHING, params)
        pixel.fire(AppPixelName.FORGET_ALL_PRESSED_TABSWITCHING_DAILY, params, type = Daily())
        command.value = Command.ShowFireBottomSheet
    }

    fun onBrowserModeToggled(mode: BrowserMode, source: BrowserModeSwitchSource) {
        val previousMode = currentMode.value
        if (!fireModeAvailable || mode == previousMode) return

        val repo = tabRepository
        appCoroutineScope.launch { repo.purgeDeletableTabs() }

        command.value = Command.DismissSnackbar

        browserModeStateHolder.switchTo(mode)

        val browserModeParam = mapOf(Pixel.PixelParameter.BROWSER_MODE to mode.name.lowercase())
        pixel.fire(
            pixel = AppPixelName.BROWSER_MODE_SWITCHED,
            parameters = browserModeParam + (Pixel.PixelParameter.SOURCE to source.value),
        )

        // The promo banner has served its purpose once the user toggles modes; dismiss it so it does not
        // reappear when returning to regular mode (this ViewModel survives the toggle-triggered recreate).
        tabSwitcherPromoHandled = true
        _viewState.update { it.copy(isFireTabsPromoVisible = false) }
    }

    suspend fun onTabSelected(tabId: String) {
        val mode = viewState.value.mode as? Selection ?: Normal
        if (mode is Selection) {
            if (tabId in mode.selectedTabs) {
                pixel.fire(AppPixelName.TAB_MANAGER_TAB_DESELECTED)
                unselectTab(tabId)
            } else {
                pixel.fire(AppPixelName.TAB_MANAGER_TAB_SELECTED)
                selectTab(tabId)
            }
        } else {
            if (viewState.value.tabSwitcherItems.find { it.id == tabId } is DuckAiTab) {
                duckChat.reportDuckChatEntry(DuckChatEntryPoint.TAB_SWITCHER_EXISTING_CHAT, opensNewTab = false, hasPrompt = false)
                pixel.fire(DuckChatPixelName.DUCK_CHAT_TAB_SWITCHER_SWITCH_TO_AI_TAB_COUNT)
                pixel.fire(DuckChatPixelName.DUCK_CHAT_TAB_SWITCHER_SWITCH_TO_AI_TAB_DAILY, type = Daily())
            }
            tabRepository.select(tabId)
            command.value = Command.CloseAndSelectTab(tabId)
            pixel.fire(
                AppPixelName.TAB_MANAGER_SWITCH_TABS,
                mapOf(Pixel.PixelParameter.BROWSER_MODE to currentMode.value.name.lowercase()),
            )
        }
    }

    suspend fun onUndoDeleteSnackbarDismissed(tabIds: List<String>) {
        // delete only recently deleted tabs, because others may need to be preserved for restoring
        deleteTabs(tabIds)
    }

    private suspend fun deleteTabs(tabIds: List<String>) {
        tabRepository.deleteTabs(tabIds.filterNot { it == TRACKER_ANIMATION_PANEL_ID })
    }

    private fun triggerEmptySelectionMode() {
        _viewState.update { it.copy(mode = Selection(emptyList())) }
    }

    private fun triggerNormalMode() {
        _viewState.update { it.copy(mode = Normal) }
    }

    fun onSelectAllTabs() {
        pixel.fire(AppPixelName.TAB_MANAGER_SELECT_MODE_MENU_SELECT_ALL)
        pixel.fire(AppPixelName.TAB_MANAGER_SELECT_MODE_MENU_SELECT_ALL_DAILY, type = Daily())

        _viewState.update { it.copy(mode = Selection(selectedTabs = tabs.map { tab -> tab.id })) }
    }

    fun onDeselectAllTabs() {
        pixel.fire(AppPixelName.TAB_MANAGER_SELECT_MODE_MENU_DESELECT_ALL)
        pixel.fire(AppPixelName.TAB_MANAGER_SELECT_MODE_MENU_DESELECT_ALL_DAILY, type = Daily())

        triggerEmptySelectionMode()
    }

    fun onShareSelectedTabs() {
        pixel.fire(AppPixelName.TAB_MANAGER_SELECT_MODE_MENU_SHARE_LINKS)
        pixel.fire(AppPixelName.TAB_MANAGER_SELECT_MODE_MENU_SHARE_LINKS_DAILY, type = Daily())

        val selectedTabs = tabs
            .filterIsInstance<SelectableTab>()
            .filter { it.isSelected && !it.isNewTabPage }

        shareTabs(selectedTabs)
    }

    private fun shareTabs(tabs: List<Tab>) {
        if (tabs.size == 1) {
            val entity = tabs.first().tabEntity
            command.value = ShareLink(
                link = entity.url.orEmpty(),
                title = entity.title.orEmpty(),
            )
        } else {
            val links = tabs.mapNotNull { it.tabEntity.url }
            command.value = ShareLinks(links)
        }
    }

    fun onBookmarkSelectedTabs() {
        pixel.fire(AppPixelName.TAB_MANAGER_SELECT_MODE_MENU_BOOKMARK_TABS)
        pixel.fire(AppPixelName.TAB_MANAGER_SELECT_MODE_MENU_BOOKMARK_TABS_DAILY, type = Daily())

        (viewState.value.mode as? Selection)?.let { mode ->
            command.value = BookmarkTabsRequest(mode.selectedTabs)
        }
    }

    fun onAskAboutSelectedTabs() {
        fireAskDuckAiPixels(AppPixelName.TAB_SWITCHER_ASK_DUCK_AI_CLICKED, AppPixelName.TAB_SWITCHER_ASK_DUCK_AI_CLICKED_DAILY, AskDuckAiMenu.MORE)

        (viewState.value.mode as? Selection)?.let { mode ->
            askAboutTabs(mode.selectedTabs, DuckChatEntryPoint.TAB_SWITCHER_SELECT_MODE)
        }
    }

    fun undoBookmarkAction() {
        viewModelScope.launch(dispatcherProvider.io()) {
            recentlySavedBookmarks.forEach { bookmark ->
                savedSitesRepository.delete(bookmark)
            }

            recentlySavedBookmarks.clear()
        }
    }

    fun finishBookmarkAction() {
        recentlySavedBookmarks.clear()
    }

    fun onBookmarkTabsConfirmed(tabIds: List<String>) {
        viewModelScope.launch {
            recentlySavedBookmarks.addAll(bookmarkTabs(tabIds))
            command.value = ShowUndoBookmarkMessage(recentlySavedBookmarks.size)
        }
    }

    private suspend fun bookmarkTabs(tabIds: List<String>): List<Bookmark> {
        val results = tabIds.map { tabId ->
            viewModelScope.async {
                saveSiteBookmark(tabId)
            }
        }
        return results.awaitAll().filterNotNull()
    }

    fun onSelectionModeRequested() {
        pixel.fire(AppPixelName.TAB_MANAGER_MENU_SELECT_TABS)
        pixel.fire(AppPixelName.TAB_MANAGER_MENU_SELECT_TABS_DAILY, type = Daily())

        triggerEmptySelectionMode()
    }

    // user has indicated they want to close all tabs
    fun onCloseAllTabsRequested() {
        command.value = Command.CloseAllTabsRequest(tabs.size)

        pixel.fire(AppPixelName.TAB_MANAGER_MENU_CLOSE_ALL_TABS_PRESSED)
        pixel.fire(AppPixelName.TAB_MANAGER_MENU_CLOSE_ALL_TABS_PRESSED_DAILY, type = Daily())
    }

    // user has indicated they want to close selected tabs
    fun onCloseSelectedTabsRequested(fromOverflowMenu: Boolean = false) {
        if (fromOverflowMenu) {
            pixel.fire(AppPixelName.TAB_MANAGER_SELECT_MODE_MENU_CLOSE_TABS)
            pixel.fire(AppPixelName.TAB_MANAGER_SELECT_MODE_MENU_CLOSE_TABS_DAILY, type = Daily())
        } else {
            pixel.fire(AppPixelName.TAB_MANAGER_CLOSE_TABS)
            pixel.fire(AppPixelName.TAB_MANAGER_CLOSE_TABS_DAILY, type = Daily())
        }

        val selectedTabs = selectionMode.selectedTabs
        val allTabsCount = tabs.size
        command.value = if (allTabsCount == selectedTabs.size) {
            Command.CloseAllTabsRequest(allTabsCount)
        } else {
            Command.CloseTabsRequest(selectedTabs)
        }
    }

    // user has indicated they want to close all tabs except the selected ones
    fun onCloseOtherTabsRequested() {
        pixel.fire(AppPixelName.TAB_MANAGER_SELECT_MODE_MENU_CLOSE_OTHER_TABS)
        pixel.fire(AppPixelName.TAB_MANAGER_SELECT_MODE_MENU_CLOSE_OTHER_TABS_DAILY, type = Daily())

        closeOtherTabs(selectionMode.selectedTabs)
    }

    private fun closeOtherTabs(keptTabIds: List<String>) {
        val otherTabsIds = (tabs.map { it.id }) - keptTabIds.toSet()
        if (otherTabsIds.isNotEmpty()) {
            command.value = Command.CloseTabsRequest(otherTabsIds, isClosingOtherTabs = true)
        }
    }

    /** Called by every activity instance that hosts this view model, with the actions of that activity's browser mode. */
    fun onDuckAiAskActionsAvailable(askActions: DuckAiAskActions) {
        duckAiAskActions.value = askActions
    }

    fun hasTabContextMenu(tabId: String): Boolean =
        isTabLongPressMenuEnabled && viewState.value.mode !is Selection && tabs.any { it.id == tabId }

    suspend fun tabContextMenu(tabId: String): TabContextMenu? {
        if (!hasTabContextMenu(tabId)) return null
        val tab = tabs.firstOrNull { it.id == tabId } ?: return null
        return TabContextMenu(
            tabId = tabId,
            host = tab.tabEntity.url?.toUri()?.baseHost,
            showShare = !tab.isNewTabPage,
            showBookmark = !tab.isNewTabPage,
            showCloseOthers = tabs.size > 1,
            showAskAboutPage = duckAiAskActions.value?.canAskAboutTabs(listOf(tabId)) == true,
        )
    }

    fun onTabContextMenuShown(showsAskDuckAi: Boolean) {
        longPressMenuShowsAskDuckAi = showsAskDuckAi
        // The menu opens while the tab is still held, and a drag closes it, so it only counts as used once the tab is let go without one.
        if (isTabHeld) {
            isLongPressPixelPending = true
        } else {
            fireLongPressPixels()
        }
    }

    private fun fireLongPressPixels() {
        val params = mapOf(Pixel.PixelParameter.BROWSER_MODE to currentMode.value.name.lowercase())
        pixel.fire(AppPixelName.TAB_MANAGER_LONG_PRESS, params)
        pixel.fire(AppPixelName.TAB_MANAGER_LONG_PRESS_DAILY, params, type = Daily())
        if (longPressMenuShowsAskDuckAi) fireAskDuckAiShownPixels(AskDuckAiMenu.TAB_LONG_PRESS)
    }

    private fun fireAskDuckAiShownPixels(menu: AskDuckAiMenu) =
        fireAskDuckAiPixels(AppPixelName.TAB_SWITCHER_ASK_DUCK_AI_SHOWN, AppPixelName.TAB_SWITCHER_ASK_DUCK_AI_SHOWN_DAILY, menu)

    private fun fireAskDuckAiPixels(
        pixelName: AppPixelName,
        dailyPixelName: AppPixelName,
        menu: AskDuckAiMenu,
    ) {
        val params = mapOf("surface" to menu.pixelValue)
        pixel.fire(pixelName, params)
        pixel.fire(dailyPixelName, params, type = Daily())
    }

    private enum class AskDuckAiMenu(val pixelValue: String) {
        TAB_LONG_PRESS("tab_long_press"),
        MORE("more"),
    }

    fun onTabContextMenuItemClicked(
        tabId: String,
        action: TabContextMenuAction,
    ) {
        pixel.fire(AppPixelName.TAB_MANAGER_LONG_PRESS_MENU_ITEM_CLICKED, mapOf("action" to action.pixelValue))

        val tab = tabs.firstOrNull { it.id == tabId } ?: return
        when (action) {
            TabContextMenuAction.SHARE -> shareTabs(listOf(tab))
            TabContextMenuAction.BOOKMARK -> command.value = BookmarkTabsRequest(listOf(tabId))
            TabContextMenuAction.ASK_ABOUT_PAGE -> {
                fireAskDuckAiPixels(
                    AppPixelName.TAB_SWITCHER_ASK_DUCK_AI_CLICKED,
                    AppPixelName.TAB_SWITCHER_ASK_DUCK_AI_CLICKED_DAILY,
                    AskDuckAiMenu.TAB_LONG_PRESS,
                )
                askAboutTabs(listOf(tabId), DuckChatEntryPoint.TAB_SWITCHER_LONG_PRESS)
            }
            TabContextMenuAction.SELECT -> _viewState.update { it.copy(mode = Selection(selectedTabs = listOf(tabId))) }
            TabContextMenuAction.CLOSE -> onTabCloseInNormalModeRequested(tab, firesClosePixel = false)
            TabContextMenuAction.CLOSE_OTHERS -> closeOtherTabs(listOf(tabId))
        }
    }

    private fun askAboutTabs(
        tabIds: List<String>,
        entryPoint: DuckChatEntryPoint,
    ) {
        val askActions = duckAiAskActions.value ?: return
        viewModelScope.launch {
            when (askActions.askAboutTabs(tabIds, entryPoint)) {
                AskAboutTabsResult.Opened -> command.value = Command.Close
                // The menu only offers the row up to the limit, so going past it means the pages changed since it opened.
                AskAboutTabsResult.TooMany -> Unit
                AskAboutTabsResult.NothingAttachable -> command.value = Command.ShowTabsNotAttachableMessage
            }
        }
    }

    // user has confirmed they want to close tabs
    fun onCloseTabsConfirmed(tabIds: List<String>) {
        viewModelScope.launch {
            if (viewState.value.mode is Selection) {
                unselectTabs(tabIds)
            }

            if (tabs.size == tabIds.size) {
                pixel.fire(AppPixelName.TAB_MANAGER_MENU_CLOSE_ALL_TABS_CONFIRMED)
                pixel.fire(AppPixelName.TAB_MANAGER_MENU_CLOSE_ALL_TABS_CONFIRMED_DAILY, type = Daily())

                tabRepository.markDeletable(tabIds)

                if (fireModeAvailable && currentMode.value == BrowserMode.FIRE) {
                    command.value = Command.ShowUndoDeleteTabsMessage(tabIds)
                } else {
                    // the undo snackbar will be displayed when the tab switcher is closed
                    command.value = Command.CloseAndShowUndoMessage(tabIds)
                }
            } else {
                pixel.fire(AppPixelName.TAB_MANAGER_CLOSE_TABS_CONFIRMED)
                pixel.fire(AppPixelName.TAB_MANAGER_CLOSE_TABS_CONFIRMED_DAILY, type = Daily())

                // mark tabs as deletable and show undo snackbar
                tabRepository.markDeletable(tabIds)
                command.value = Command.ShowUndoDeleteTabsMessage(tabIds)
            }
        }
    }

    // user has confirmed they want to close all tabs -> mark all tabs as deletable and show undo snackbar
    fun onCloseAllTabsConfirmed() {
        onCloseTabsConfirmed(tabs.map { it.id })
    }

    fun onTabCloseInNormalModeRequested(
        tab: Tab,
        swipeGestureUsed: Boolean = false,
        firesClosePixel: Boolean = true,
    ) {
        viewModelScope.launch {
            val isLastTab = tabs.size == 1
            if (isLastTab && currentMode.value != BrowserMode.FIRE) {
                // mark the tab as deletable, the undo snackbar will be shown after tab switcher is closed
                markTabAsDeletable(tab, swipeGestureUsed, firesClosePixel)
                command.value = Command.CloseAndShowUndoMessage(listOf(tab.id))
            } else {
                markTabAsDeletable(tab, swipeGestureUsed, firesClosePixel)
                command.value = Command.ShowUndoDeleteTabsMessage(listOf(tab.id))
            }
        }
    }

    private suspend fun markTabAsDeletable(
        tab: Tab,
        swipeGestureUsed: Boolean,
        firesClosePixel: Boolean,
    ) {
        tabRepository.markDeletable(tab.tabEntity)
        if (firesClosePixel) {
            val browserModeParams = mapOf(Pixel.PixelParameter.BROWSER_MODE to currentMode.value.name.lowercase())
            if (swipeGestureUsed) {
                pixel.fire(AppPixelName.TAB_MANAGER_CLOSE_TAB_SWIPED, browserModeParams)
            } else {
                pixel.fire(AppPixelName.TAB_MANAGER_CLOSE_TAB_CLICKED, browserModeParams)
            }
        }
        if (tab is DuckAiTab) {
            pixel.fire(DuckChatPixelName.DUCK_CHAT_TAB_SWITCHER_CLOSE_AI_TAB_COUNT)
            pixel.fire(DuckChatPixelName.DUCK_CHAT_TAB_SWITCHER_CLOSE_AI_TAB_DAILY, type = Daily())
        }

        if (viewState.value.mode is Selection) {
            unselectTab(tab.id)
        }
    }

    // user has tapped the Undo action -> restore the closed tab
    suspend fun onUndoDeleteTab(tab: TabEntity) {
        tabRepository.undoDeletable(tab)
    }

    // user has tapped the Undo action -> restore the closed tabs
    suspend fun onUndoDeleteTabs(tabIds: List<String>) {
        tabRepository.undoDeletable(tabIds)
    }

    // user has not tapped the Undo action -> purge the deletable tabs and remove all data
    suspend fun purgeDeletableTabs() {
        tabRepository.purgeDeletableTabs()
    }

    private fun unselectTab(tabId: String) = unselectTabs(listOf(tabId))

    private fun selectTab(tabId: String) = selectTabs(listOf(tabId))

    private fun unselectTabs(tabIds: List<String>) {
        _viewState.update {
            it.copy(mode = Selection(selectedTabs = selectionMode.selectedTabs - tabIds.toSet()))
        }
    }

    private fun selectTabs(tabIds: List<String>) {
        _viewState.update {
            it.copy(mode = Selection(selectedTabs = selectionMode.selectedTabs + tabIds.toSet()))
        }
    }

    fun onEmptyAreaClicked() {
        if (viewState.value.mode is Selection) {
            triggerNormalMode()
        }
    }

    fun onUpButtonPressed() {
        pixel.fire(AppPixelName.TAB_MANAGER_UP_BUTTON_PRESSED)

        if (viewState.value.mode is Selection) {
            triggerNormalMode()
        } else if (viewState.value.showFireTabsEmptyState) {
            command.value = Command.SwitchToRegularModeAndClose
        } else {
            command.value = Command.Close
        }
    }

    fun onBackButtonPressed() {
        pixel.fire(AppPixelName.TAB_MANAGER_BACK_BUTTON_PRESSED)

        if (viewState.value.mode is Selection) {
            triggerNormalMode()
        } else if (viewState.value.showFireTabsEmptyState) {
            command.value = Command.SwitchToRegularModeAndClose
        } else {
            command.value = Command.Close
        }
    }

    fun onMenuOpened() {
        if (viewState.value.mode is Selection) {
            // The menu checks the selection again as it opens, so whether it shows Ask Duck.ai is known once that check finishes.
            isSelectionMenuShownPixelPending = true
            selectionMenuOpens.tryEmit(Unit)
            pixel.fire(AppPixelName.TAB_MANAGER_SELECT_MODE_MENU_PRESSED)
        } else {
            pixel.fire(AppPixelName.TAB_MANAGER_MENU_PRESSED)
        }
    }

    fun onDownloadsMenuPressed() {
        pixel.fire(AppPixelName.TAB_MANAGER_MENU_DOWNLOADS_PRESSED)
    }

    fun onSettingsMenuPressed() {
        pixel.fire(AppPixelName.TAB_MANAGER_MENU_SETTINGS_PRESSED)
    }

    fun onTabMoved(
        fromIndex: Int,
        toIndex: Int,
    ) {
        // Capture the repo for the current mode and run on appCoroutineScope
        // so the DB write isn't canceled when the user immediately taps a tab to leave
        val repo = tabRepository
        appCoroutineScope.launch(dispatcherProvider.io()) {
            repo.updateTabPosition(fromIndex, toIndex)
        }
    }

    fun onTabDraggingStarted() {
        isTabHeld = true
        isLongPressPixelPending = false
        if (!isTabLongPressMenuEnabled) {
            fireRearrangeTabsPixel()
        }
    }

    fun onTabDragged() {
        isLongPressPixelPending = false
        // A long-press that only opens the tab menu is not a rearrange, so the pixel waits for the tab to move.
        if (isTabLongPressMenuEnabled) {
            fireRearrangeTabsPixel()
        }
    }

    fun onTabDraggingFinished() {
        isTabHeld = false
        if (isLongPressPixelPending) {
            isLongPressPixelPending = false
            fireLongPressPixels()
        }
    }

    private fun fireRearrangeTabsPixel() {
        viewModelScope.launch(dispatcherProvider.io()) {
            val params = mapOf("userState" to tabRepository.tabSwitcherData.first().userState.name)
            pixel.fire(AppPixelName.TAB_MANAGER_REARRANGE_TABS_DAILY, parameters = params, encodedParameters = emptyMap(), Daily())
        }
    }

    fun onListLayoutSelected() {
        viewModelScope.launch(dispatcherProvider.io()) {
            if (viewState.value.layoutType != LIST) {
                pixel.fire(TAB_MANAGER_LIST_VIEW_BUTTON_CLICKED)
                tabRepository.setTabLayoutType(LIST)
            }
        }
    }

    fun onGridLayoutSelected() {
        viewModelScope.launch(dispatcherProvider.io()) {
            if (viewState.value.layoutType != GRID) {
                pixel.fire(TAB_MANAGER_GRID_VIEW_BUTTON_CLICKED)
                tabRepository.setTabLayoutType(GRID)
            }
        }
    }

    private suspend fun saveSiteBookmark(tabId: String) = withContext(dispatcherProvider.io()) {
        val targetTab = tabs.firstOrNull { it.id == tabId }
        val targetTabUrl = targetTab?.tabEntity?.url
        val isUrlNotBlank = targetTabUrl?.isNotBlank() ?: false

        if (isUrlNotBlank) {
            // Only bookmark new sites
            savedSitesRepository.getBookmark(targetTabUrl!!) ?: run {
                faviconManager.persistCachedFavicon(tabId, targetTabUrl)
                return@withContext savedSitesRepository.insertBookmark(targetTabUrl, targetTab.tabEntity.title.orEmpty())
            }
        }
        return@withContext null
    }

    fun onDuckAIButtonClicked(newTabRequestId: Long? = null) {
        viewModelScope.launch {
            val params = duckChat.createWasUsedBeforePixelParams()
            pixel.fire(DuckChatPixelName.DUCK_CHAT_OPEN_TAB_SWITCHER_FAB, parameters = params)

            if (_viewState.value.isDuckAiChatsMenuEnabled) {
                command.value = Command.ShowDuckAiChatsMenu
            } else {
                openNewDuckAiChat(newTabRequestId)
            }
        }
    }

    fun onDuckAiNewChatSelected(newTabRequestId: Long? = null) {
        viewModelScope.launch { openNewDuckAiChat(newTabRequestId) }
    }

    private suspend fun openNewDuckAiChat(newTabRequestId: Long?) {
        val repository = tabRepository
        val currentTabId = repository.getSelectedTab()?.tabId
        val emptyChats = repository.getTabs().filter { duckChat.isEmptyDuckAiChat(it.url) }
        val emptyChat = emptyChats.firstOrNull { it.tabId == currentTabId } ?: emptyChats.firstOrNull()
        if (emptyChat != null) {
            repository.select(emptyChat.tabId)
            closeToTab(emptyChat.tabId, newTabRequestId, reused = true)
        } else {
            val url = duckChat.getDuckChatUrl("", false)
            duckChat.reportDuckChatEntry(DuckChatEntryPoint.TAB_SWITCHER, opensNewTab = true, hasPrompt = false)
            closeToTab(repository.add(url, true), newTabRequestId)
        }
    }

    fun onDuckAiChatSelected(
        chatUrl: String,
        newTabRequestId: Long? = null,
    ) {
        viewModelScope.launch {
            duckChat.reportDuckChatEntry(DuckChatEntryPoint.RECENT_CHAT_TAB_SWITCHER, opensNewTab = true, hasPrompt = false)
            closeToTab(tabRepository.add(chatUrl, true), newTabRequestId)
        }
    }

    private suspend fun closeToTab(
        tabId: String,
        newTabRequestId: Long?,
        reused: Boolean = false,
    ) {
        val config = newTabRequestId?.let { newTabTransitionConfigProvider.enabledConfig() }
        command.value = when {
            newTabRequestId == null || config == null -> Command.Close
            // A reused tab isn't new, so it opens without the transition. Still tagged with the request, so an older operation
            // can't close the tab manager on a newer tap's behalf.
            reused -> Command.CloseToNewTab(newTabRequestId, tabId, motion = null)
            else -> Command.CloseToNewTab(newTabRequestId, tabId, config.motionFor(config.tabManagerOrigin))
        }
    }

    fun onFireTabsPromoDismissed() {
        if (!_viewState.value.isFireTabsPromoVisible) return
        tabSwitcherPromoHandled = true
        pixel.fire(AppPixelName.FIRE_TABS_PROMO_TAB_SWITCHER_DISMISSED)
        _viewState.update { it.copy(isFireTabsPromoVisible = false) }
    }

    fun onTrackerAnimationInfoPanelClicked() {
        trackersAnimationInfoPanelPixels.fireInfoPanelTapped()
        command.value = ShowAnimatedTileDismissalDialog
    }

    fun onTrackerAnimationTilePositiveButtonClicked() {
        viewModelScope.launch {
            tabSwitcherDataStore.setTrackersAnimationInfoTileHidden(isHidden = true)
            trackersAnimationInfoPanelPixels.fireInfoPanelDismissed()
        }
    }

    fun onTrackerAnimationTileNegativeButtonClicked() {
        viewModelScope.launch {
            command.value = DismissAnimatedTileDismissalDialog
        }
    }

    fun onTrackerAnimationInfoPanelVisible() {
        trackersAnimationInfoPanelPixels.fireInfoPanelImpression()
    }

    private suspend fun getTabItems(
        tabEntities: List<TabEntity>,
        activeTab: TabEntity?,
        isTrackersAnimationInfoPanelHidden: Boolean,
        mode: Mode,
        browserMode: BrowserMode,
        layoutType: LayoutType,
    ): List<TabSwitcherItem> {
        val duckAiTabIds = tabEntities.filter { it.isDuckAi() }.map { it.tabId }.toSet()
        // Each rich card resolves its own content, so building the list never waits on chat storage.
        val shouldUseRichDuckAiCards = layoutType == GRID &&
            duckAiTabIds.isNotEmpty() &&
            withContext(dispatcherProvider.io()) { tabManagerFeatureFlags.richDuckAiGridTabItem().isEnabled() }

        if (mode is Selection) {
            return tabEntities.map { entity ->
                SelectableTab(
                    entity = entity,
                    isSelected = entity.tabId in mode.selectedTabs,
                    isDuckAi = entity.tabId in duckAiTabIds,
                    title = tabTitleResolver.resolveTitle(entity, browserMode),
                    isRichDuckAiCard = shouldUseRichDuckAiCards && entity.tabId in duckAiTabIds,
                )
            }
        }

        val tabs = tabEntities.map { entity ->
            val isActive = entity.tabId == activeTab?.tabId
            val title = tabTitleResolver.resolveTitle(entity, browserMode)
            if (entity.tabId in duckAiTabIds) {
                DuckAiTab(entity, isActive, title, isRichDuckAiCard = shouldUseRichDuckAiCards)
            } else {
                NormalTab(entity, isActive, title)
            }
        }

        return if (!isTrackersAnimationInfoPanelHidden && browserMode != BrowserMode.FIRE) {
            val trackerCountForLast7Days = webTrackersBlockedHistory.trackerCountForLast7Days()
            listOf(TrackersAnimationInfoPanel(trackerCountForLast7Days)) + tabs
        } else {
            tabs
        }
    }

    private fun TabEntity.isDuckAi(): Boolean {
        val uri = url?.toUri() ?: return false
        return duckChat.isDuckChatUrl(uri)
    }

    data class TabContextMenu(
        val tabId: String,
        val host: String?,
        val showShare: Boolean,
        val showBookmark: Boolean,
        val showCloseOthers: Boolean,
        val showAskAboutPage: Boolean = false,
    )

    enum class TabContextMenuAction(val pixelValue: String) {
        SHARE("share"),
        BOOKMARK("bookmark"),
        ASK_ABOUT_PAGE("ask_about_page"),
        SELECT("select"),
        CLOSE("close"),
        CLOSE_OTHERS("close_others"),
    }

    sealed class TabItems {
        data object NotInitialized : TabItems()
        data class Loaded(val items: List<TabSwitcherItem>) : TabItems()

        val itemsOrEmpty: List<TabSwitcherItem>
            get() = (this as? Loaded)?.items.orEmpty()
    }

    data class ViewState(
        val tabItems: TabItems = TabItems.NotInitialized,
        val mode: Mode = Normal,
        val layoutType: LayoutType? = null,
        val isDuckAIButtonVisible: Boolean = false,
        val isSplitOmnibarEnabled: Boolean = false,
        val browserMode: BrowserMode = BrowserMode.REGULAR,
        val regularTabCount: Int? = null,
        val isBrowserModeToggleVisible: Boolean = false,
        val isFireTabsPromoVisible: Boolean = false,
        val isDuckAiChatsMenuEnabled: Boolean = false,
        val canAskAboutSelectedTabs: Boolean = false,
    ) {
        val tabSwitcherItems: List<TabSwitcherItem> = tabItems.itemsOrEmpty
        val tabs: List<Tab> = tabSwitcherItems.filterIsInstance<Tab>()
        val numSelectedTabs: Int = (mode as? Selection)?.selectedTabs?.size ?: 0

        val showFireTabsEmptyState: Boolean = browserMode == BrowserMode.FIRE && tabItems is TabItems.Loaded && tabs.isEmpty()

        val dynamicInterface = when (mode) {
            is Normal -> {
                DynamicInterface(
                    isFireButtonVisible = !isSplitOmnibarEnabled,
                    isNewTabButtonVisible = !isSplitOmnibarEnabled,
                    isDuckAIButtonVisible = isDuckAIButtonVisible,
                    isMenuButtonVisible = !isSplitOmnibarEnabled,
                    isSelectAllVisible = false,
                    isDeselectAllVisible = false,
                    isSelectionActionsDividerVisible = false,
                    isShareSelectedLinksVisible = false,
                    isBookmarkSelectedTabsVisible = false,
                    isSelectTabsDividerVisible = true,
                    isSelectTabsVisible = true,
                    isCloseSelectedTabsVisible = false,
                    isCloseOtherTabsVisible = false,
                    isCloseAllTabsDividerVisible = true,
                    isCloseAllTabsVisible = true,
                    backButtonType = BackButtonType.ARROW,
                    layoutMenuMode = when (layoutType) {
                        GRID -> LayoutMode.LIST
                        LIST -> LayoutMode.GRID
                        else -> LayoutMode.HIDDEN
                    },
                    isBottomBarVisible = isSplitOmnibarEnabled,
                )
            }

            is Selection -> {
                val areAllTabsSelected = numSelectedTabs == tabs.size
                val isSomethingSelected = numSelectedTabs > 0
                val isNtpTheOnlySelectedTab = numSelectedTabs == 1 &&
                    tabs.any { it is SelectableTab && it.isSelected && it.isNewTabPage }
                val isSelectionActionable = isSomethingSelected && !isNtpTheOnlySelectedTab
                DynamicInterface(
                    isFireButtonVisible = false,
                    isNewTabButtonVisible = false,
                    isDuckAIButtonVisible = false,
                    isMenuButtonVisible = true,
                    isSelectAllVisible = !areAllTabsSelected,
                    isDeselectAllVisible = areAllTabsSelected,
                    isSelectionActionsDividerVisible = isSelectionActionable,
                    isShareSelectedLinksVisible = isSelectionActionable,
                    isBookmarkSelectedTabsVisible = isSelectionActionable,
                    isSelectTabsDividerVisible = false,
                    isSelectTabsVisible = false,
                    isCloseSelectedTabsVisible = isSomethingSelected,
                    isCloseOtherTabsVisible = isSomethingSelected && !areAllTabsSelected,
                    isCloseAllTabsDividerVisible = isSomethingSelected,
                    isCloseAllTabsVisible = false,
                    backButtonType = BackButtonType.CLOSE,
                    layoutMenuMode = LayoutMode.HIDDEN,
                    isBottomBarVisible = false,
                    isAskAboutSelectedTabsVisible = canAskAboutSelectedTabs,
                )
            }
        }

        data class DynamicInterface(
            val isFireButtonVisible: Boolean,
            val isNewTabButtonVisible: Boolean,
            val isDuckAIButtonVisible: Boolean,
            val isMenuButtonVisible: Boolean,
            val isSelectAllVisible: Boolean,
            val isDeselectAllVisible: Boolean,
            val isSelectionActionsDividerVisible: Boolean,
            val isShareSelectedLinksVisible: Boolean,
            val isBookmarkSelectedTabsVisible: Boolean,
            val isSelectTabsDividerVisible: Boolean,
            val isSelectTabsVisible: Boolean,
            val isCloseSelectedTabsVisible: Boolean,
            val isCloseOtherTabsVisible: Boolean,
            val isCloseAllTabsDividerVisible: Boolean,
            val isCloseAllTabsVisible: Boolean,
            val backButtonType: BackButtonType,
            val layoutMenuMode: LayoutMode,
            val isBottomBarVisible: Boolean,
            val isAskAboutSelectedTabsVisible: Boolean = false,
        )

        enum class BackButtonType {
            ARROW,
            CLOSE,
        }

        enum class LayoutMode {
            GRID,
            LIST,
            HIDDEN,
        }

        sealed interface Mode {
            data object Normal : Mode
            data class Selection(
                val selectedTabs: List<String> = emptyList(),
            ) : Mode
        }
    }
}
