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

@file:Suppress("RemoveExplicitTypeArguments")

package com.duckduckgo.app.tabs.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import androidx.lifecycle.Observer
import androidx.lifecycle.liveData
import app.cash.turbine.test
import com.duckduckgo.app.browser.api.OmnibarRepository
import com.duckduckgo.app.browser.favicon.FaviconManager
import com.duckduckgo.app.browser.omnibar.OmnibarType
import com.duckduckgo.app.browser.tabs.transition.NewTabTransitionConfig
import com.duckduckgo.app.browser.tabs.transition.NewTabTransitionConfigProvider
import com.duckduckgo.app.browser.tabs.transition.RealPendingNewTabTransitions
import com.duckduckgo.app.fire.promo.FireTabsPromos
import com.duckduckgo.app.pixels.AppPixelName
import com.duckduckgo.app.pixels.BrowserModeSwitchSource
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Daily
import com.duckduckgo.app.statistics.store.StatisticsDataStore
import com.duckduckgo.app.tabs.FakeInactiveTabs
import com.duckduckgo.app.tabs.TabManagerFeatureFlags
import com.duckduckgo.app.tabs.model.TabDataRepository
import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.app.tabs.model.TabSwitcherData
import com.duckduckgo.app.tabs.model.TabSwitcherData.LayoutType
import com.duckduckgo.app.tabs.model.TabSwitcherData.LayoutType.GRID
import com.duckduckgo.app.tabs.model.TabSwitcherData.LayoutType.LIST
import com.duckduckgo.app.tabs.model.TabSwitcherData.UserState
import com.duckduckgo.app.tabs.model.TabSwitcherData.UserState.EXISTING
import com.duckduckgo.app.tabs.model.TabSwitcherData.UserState.NEW
import com.duckduckgo.app.tabs.store.TabSwitcherDataStore
import com.duckduckgo.app.tabs.store.TabSwitcherPrefsDataStore
import com.duckduckgo.app.tabs.ui.TabSwitcherItem.InactiveTabsBanner
import com.duckduckgo.app.tabs.ui.TabSwitcherItem.Tab.DuckAiTab
import com.duckduckgo.app.tabs.ui.TabSwitcherItem.Tab.NormalTab
import com.duckduckgo.app.tabs.ui.TabSwitcherItem.Tab.SelectableTab
import com.duckduckgo.app.tabs.ui.TabSwitcherItem.TrackersAnimationInfoPanel
import com.duckduckgo.app.tabs.ui.TabSwitcherItem.TrackersAnimationInfoPanel.Companion.TRACKER_ANIMATION_PANEL_ID
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.Command
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.TabContextMenu
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.TabContextMenuAction
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.TabItems
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.ViewState
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.ViewState.BackButtonType
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.ViewState.DynamicInterface
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.ViewState.LayoutMode
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.ViewState.Mode.Normal
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.ViewState.Mode.Selection
import com.duckduckgo.app.trackerdetection.WebTrackersBlockedHistory
import com.duckduckgo.browser.api.UserBrowserProperties
import com.duckduckgo.browser.ui.tabs.TabTitleResolver
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.browsermode.api.BrowserModeDataProvider
import com.duckduckgo.browsermode.api.BrowserModeStateHolder
import com.duckduckgo.browsermode.api.FireModeAvailability
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.test.blockingObserve
import com.duckduckgo.common.ui.DuckDuckGoTheme
import com.duckduckgo.common.ui.tabs.SwipingTabsFeature
import com.duckduckgo.common.ui.tabs.SwipingTabsFeatureProvider
import com.duckduckgo.common.utils.swap
import com.duckduckgo.duckchat.api.DuckAiFeatureState
import com.duckduckgo.duckchat.api.DuckAiSessionCallback
import com.duckduckgo.duckchat.api.DuckAiSessionExitTrigger
import com.duckduckgo.duckchat.api.DuckChat
import com.duckduckgo.duckchat.api.DuckChatEntryPoint
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle.State
import com.duckduckgo.inactivetabs.api.InactiveTabsState
import com.duckduckgo.remote.messaging.api.Action
import com.duckduckgo.remote.messaging.api.Content
import com.duckduckgo.remote.messaging.api.RemoteMessage
import com.duckduckgo.remote.messaging.api.RemoteMessageModel
import com.duckduckgo.savedsites.api.SavedSitesRepository
import com.duckduckgo.savedsites.api.models.SavedSite.Bookmark
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.consumeAsFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.atLeastOnce
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.eq
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.annotation.Config
import java.io.IOException
import java.util.Date
import kotlin.Boolean
import kotlin.random.Random

@RunWith(androidx.test.ext.junit.runners.AndroidJUnit4::class)
@Config(sdk = [34])
@SuppressLint("DenyListedApi")
@OptIn(ExperimentalCoroutinesApi::class)
class TabSwitcherViewModelTest {

    @get:Rule
    @Suppress("unused")
    var instantTaskExecutorRule = InstantTaskExecutorRule()

    @get:Rule
    var coroutinesTestRule = CoroutineTestRule()

    private val mockCommandObserver: Observer<Command> = mock()

    private val mockTabSwitcherItemsObserver: Observer<List<TabSwitcherItem>> = mock()

    private val commandCaptor = argumentCaptor<Command>()

    private val mockTabRepository: TabRepository = mock()

    private val mockFireTabRepository: TabRepository = mock()

    @Suppress("UNCHECKED_CAST")
    private val mockTabRepositoryProvider: BrowserModeDataProvider<TabRepository> =
        mock<BrowserModeDataProvider<TabRepository>>()

    private val mockBrowserModeStateHolder: BrowserModeStateHolder = mock()

    private val mockFireModeAvailability: FireModeAvailability = mock()

    private val currentModeFlow = MutableStateFlow(BrowserMode.REGULAR)

    private val mockPixel: Pixel = mock()

    private val fireTabsPromos: FireTabsPromos = mock()

    private val remoteMessageModel: RemoteMessageModel = mock()

    private val statisticsDataStore: StatisticsDataStore = mock()

    private val duckChatMock: DuckChat = mock()

    private val duckAiFeatureStateMock: DuckAiFeatureState = mock()

    private val faviconManager: FaviconManager = mock()

    private val savedSitesRepository: SavedSitesRepository = mock()

    private val mockWebTrackersBlockedHistory: WebTrackersBlockedHistory = mock()

    private val mockTabSwitcherPrefsDataStore: TabSwitcherPrefsDataStore = mock()

    private val mockTrackersAnimationInfoPanelPixels: TrackersAnimationInfoPanelPixels = mock()

    private val mockOmnibarFeatureRepository: OmnibarRepository = mock()

    private val mockTabTitleResolver: TabTitleResolver = mock()

    private val mockDuckAiSessionCallback: DuckAiSessionCallback = mock()
    private val tabManagerFeatureFlags = FakeFeatureToggleFactory.create(TabManagerFeatureFlags::class.java)
    private val newTabTransitionConfigProvider: NewTabTransitionConfigProvider = mock()
    private val swipingTabsFeature = FakeFeatureToggleFactory.create(SwipingTabsFeature::class.java)

    private val swipingTabsFeatureProvider = SwipingTabsFeatureProvider(swipingTabsFeature)

    private lateinit var testee: TabSwitcherViewModel

    private var tabList = listOf(
        TabEntity("1", url = "https://cnn.com", position = 1),
        TabEntity("2", url = "http://test.com", position = 2),
        TabEntity("3", position = 3),
    )
    private val tabSwitcherItems
        get() = tabList.map { NormalTab(it, false) }
    private val repoDeletableTabs = Channel<List<TabEntity>>()
    private val tabSwitcherData = TabSwitcherData(NEW, GRID)

    @Before
    fun before() = runTest {
        MockitoAnnotations.openMocks(this)

        swipingTabsFeature.self().setRawStoredState(State(enable = false))
        swipingTabsFeature.enabledForUsers().setRawStoredState(State(enable = true))

        whenever(mockTabSwitcherPrefsDataStore.isTrackersAnimationInfoTileHidden()).thenReturn(flowOf(false))
        whenever(statisticsDataStore.variant).thenReturn("")
        whenever(mockTabRepository.flowDeletableTabs).thenReturn(repoDeletableTabs.consumeAsFlow())
        runBlocking {
            whenever(mockTabRepository.add()).thenReturn("TAB_ID")
            whenever(mockWebTrackersBlockedHistory.trackerCountForLast7Days()).thenReturn(0)
        }
        whenever(mockTabRepository.tabSwitcherData).thenReturn(flowOf(tabSwitcherData))

        whenever(duckAiFeatureStateMock.showOmnibarShortcutOnNtpAndOnFocus).thenReturn(MutableStateFlow(false))

        whenever(mockFireModeAvailability.isAvailable()).thenReturn(true)
        whenever(mockBrowserModeStateHolder.currentMode).thenReturn(currentModeFlow)
        whenever(mockTabRepositoryProvider.forMode(BrowserMode.REGULAR)).thenReturn(mockTabRepository)
        whenever(mockTabTitleResolver.resolveTitle(any(), any())).thenReturn("")
        whenever(fireTabsPromos.canShowTabSwitcherPromo()).thenReturn(false)
        whenever(remoteMessageModel.getActiveMessage()).thenReturn(null)

        initializeMockTabEntitesData()
        initializeViewModel()
        prepareSelectionMode()
    }

    private val inactiveTabs = FakeInactiveTabs()
    private val regularTabRepository: TabDataRepository = mock()

    private fun initializeMockTabEntitesData() {
        runBlocking { whenever(mockTabRepository.getTabs()).thenReturn(tabList) }
        whenever(mockTabRepository.flowTabs).thenReturn(flowOf(tabList))
        whenever(mockTabRepository.liveSelectedTab).thenReturn(liveData { tabList.first() })
        whenever(mockTabRepository.flowSelectedTab).thenReturn(flowOf(tabList.first()))
    }

    private fun initializeViewModel(tabSwitcherDataStore: TabSwitcherDataStore = mockTabSwitcherPrefsDataStore) {
        testee = createViewModel(tabSwitcherDataStore)
        testee.command.observeForever(mockCommandObserver)
        testee.tabSwitcherItemsLiveData.observeForever(mockTabSwitcherItemsObserver)
    }

    private fun givenDuckAiChatsMenuEnabled(enabled: Boolean) {
        tabManagerFeatureFlags.duckAiChatsMenu().setRawStoredState(State(enable = enabled))
    }

    private fun createViewModel(tabSwitcherDataStore: TabSwitcherDataStore = mockTabSwitcherPrefsDataStore): TabSwitcherViewModel {
        return TabSwitcherViewModel(
            mockTabRepositoryProvider,
            mockBrowserModeStateHolder,
            mockFireModeAvailability,
            coroutinesTestRule.testDispatcherProvider,
            mockPixel,
            swipingTabsFeatureProvider,
            duckChatMock,
            duckAiFeatureState = duckAiFeatureStateMock,
            mockWebTrackersBlockedHistory,
            tabSwitcherDataStore,
            faviconManager,
            savedSitesRepository,
            mockTrackersAnimationInfoPanelPixels,
            mockOmnibarFeatureRepository,
            mockTabTitleResolver,
            mockDuckAiSessionCallback,
            coroutinesTestRule.testScope,
            fireTabsPromos,
            remoteMessageModel,
            tabManagerFeatureFlags,
            newTabTransitionConfigProvider,
            inactiveTabs,
            regularTabRepository,
        )
    }

    private fun fireTabsRemoteMessage(): RemoteMessage = RemoteMessage(
        id = FireTabsPromos.FIRE_TABS_PROMO_MESSAGE_ID,
        content = Content.BigTwoActions(
            titleText = "",
            descriptionText = "",
            placeholder = Content.Placeholder.ANNOUNCE,
            primaryActionText = "",
            primaryAction = Action.Dismiss,
            secondaryActionText = "",
            secondaryAction = Action.Dismiss,
        ),
        matchingRules = emptyList(),
        exclusionRules = emptyList(),
        surfaces = emptyList(),
    )

    @After
    fun after() {
        repoDeletableTabs.close()
    }

    @Test
    fun whenNewTabRequestedFromOverflowMenuThenRepositoryNotifiedAndSwitcherClosedAndPixelSent() = runTest {
        testee.onNewTabRequested(fromOverflowMenu = true)
        verify(mockTabRepository).add()
        verify(mockCommandObserver).onChanged(commandCaptor.capture())
        verify(mockPixel).fire(AppPixelName.TAB_MANAGER_MENU_NEW_TAB_PRESSED, mapOf(Pixel.PixelParameter.BROWSER_MODE to "regular"))
        assertEquals(Command.Close, commandCaptor.lastValue)
    }

    @Test
    fun whenNewTabRequestedFromIconThenRepositoryNotifiedAndSwitcherClosedAndPixelSent() = runTest {
        testee.onNewTabRequested(fromOverflowMenu = false)
        verify(mockTabRepository).add()
        verify(mockCommandObserver).onChanged(commandCaptor.capture())
        verify(mockPixel).fire(AppPixelName.TAB_MANAGER_NEW_TAB_CLICKED, mapOf(Pixel.PixelParameter.BROWSER_MODE to "regular"))
        assertEquals(Command.Close, commandCaptor.lastValue)
    }

    @Test
    fun whenNewTabRequestedThenPendingNewTabOpenedExitRecordedForCurrentTabBeforeAdding() = runTest {
        whenever(mockTabRepository.getSelectedTab()).thenReturn(TabEntity("CURRENT_TAB", url = "https://duck.ai/"))

        testee.onNewTabRequested()

        val inOrder = inOrder(mockDuckAiSessionCallback, mockTabRepository)
        inOrder.verify(mockDuckAiSessionCallback).onExitIntent("CURRENT_TAB", DuckAiSessionExitTrigger.NEW_TAB_OPENED)
        inOrder.verify(mockTabRepository).add()
    }

    @Test
    fun whenNewTabRequestedAndSwipingTabsEnabledAndEmptyTabExistsThenSelectEmptyTab() = runTest {
        swipingTabsFeature.self().setRawStoredState(State(enable = true))
        swipingTabsFeature.enabledForUsers().setRawStoredState(State(enable = true))

        val emptyTab = TabEntity("EMPTY_TAB", url = "", sourceTabId = null, position = 0)
        val tabListWithEmptyTab = listOf(
            TabEntity("1", url = "https://cnn.com", position = 1),
            emptyTab,
        )
        tabList = tabListWithEmptyTab
        initializeMockTabEntitesData()
        initializeViewModel()
        prepareSelectionMode()

        whenever(mockTabRepository.getSelectedTab()).thenReturn(TabEntity("1", url = "https://duck.ai/"))

        testee.onNewTabRequested()

        val inOrder = inOrder(mockDuckAiSessionCallback, mockTabRepository)
        inOrder.verify(mockDuckAiSessionCallback).onExitIntent("1", DuckAiSessionExitTrigger.NEW_TAB_OPENED)
        inOrder.verify(mockTabRepository).select("EMPTY_TAB")
        verify(mockTabRepository, never()).add()
    }

    @Test
    fun whenNewTabRequestedAndSwipingTabsEnabledAndEmptyTabWithSourceTabExistsThenAddNewTab() = runTest {
        swipingTabsFeature.self().setRawStoredState(State(enable = true))
        swipingTabsFeature.enabledForUsers().setRawStoredState(State(enable = true))

        val tabListWithEmptyTabWithSource = listOf(
            TabEntity("1", url = "https://cnn.com", position = 1),
            TabEntity("EMPTY_TAB", url = "", sourceTabId = "SOURCE_TAB", position = 0),
        )
        tabList = tabListWithEmptyTabWithSource
        initializeMockTabEntitesData()
        initializeViewModel()
        prepareSelectionMode()

        testee.onNewTabRequested()

        verify(mockTabRepository, never()).select(any())
        verify(mockTabRepository).add()
    }

    @Test
    fun whenNewTabRequestedAndSwipingTabsEnabledAndNoEmptyTabExistsThenAddNewTab() = runTest {
        swipingTabsFeature.self().setRawStoredState(State(enable = true))
        swipingTabsFeature.enabledForUsers().setRawStoredState(State(enable = true))

        val tabListWithoutEmptyTab = listOf(
            TabEntity("1", url = "https://cnn.com", position = 1),
            TabEntity("2", url = "https://test.com", position = 2),
        )
        tabList = tabListWithoutEmptyTab
        initializeMockTabEntitesData()
        initializeViewModel()
        prepareSelectionMode()

        testee.onNewTabRequested()

        verify(mockTabRepository, never()).select(any())
        verify(mockTabRepository).add()
    }

    @Test
    fun whenNewTabRequestedAndTransitionsEnabledThenCloseToNewTabWithNewTabId() = runTest {
        givenNewTabTransitionsEnabled()

        testee.onNewTabRequested(newTabRequestId = 7L)

        verify(mockCommandObserver).onChanged(commandCaptor.capture())
        assertEquals(Command.CloseToNewTab(7L, "TAB_ID", tabManagerMotion()), commandCaptor.lastValue)
    }

    @Test
    fun whenNewTabRequestedWithoutRequestIdThenClose() = runTest {
        givenNewTabTransitionsEnabled()

        testee.onNewTabRequested()

        verify(mockCommandObserver).onChanged(commandCaptor.capture())
        assertEquals(Command.Close, commandCaptor.lastValue)
    }

    @Test
    fun whenNewTabRequestedWithSwipingAndBlankTabThenCloseToItWithoutMotion() = runTest {
        swipingTabsFeature.self().setRawStoredState(State(enable = true))
        swipingTabsFeature.enabledForUsers().setRawStoredState(State(enable = true))
        tabList = listOf(
            TabEntity("1", url = "https://cnn.com", position = 1),
            TabEntity("EMPTY_TAB", url = "", sourceTabId = null, position = 0),
        )
        initializeMockTabEntitesData()
        initializeViewModel()
        prepareSelectionMode()
        givenNewTabTransitionsEnabled()

        testee.onNewTabRequested(newTabRequestId = 7L)

        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        assertEquals(Command.CloseToNewTab(7L, "EMPTY_TAB", motion = null), commandCaptor.lastValue)
    }

    @Test
    fun whenNewTabRequestedAndTransitionsDisabledThenClose() = runTest {
        testee.onNewTabRequested(newTabRequestId = 7L)

        verify(mockCommandObserver).onChanged(commandCaptor.capture())
        assertEquals(Command.Close, commandCaptor.lastValue)
    }

    @Test
    fun whenDuckAiNewChatSelectedAndTransitionsEnabledThenCloseToNewTab() = runTest {
        givenNewTabTransitionsEnabled()
        whenever(duckChatMock.getDuckChatUrl(any(), any(), any())).thenReturn("https://duck.ai/")
        whenever(mockTabRepository.add("https://duck.ai/", true)).thenReturn("CHAT_TAB_ID")

        testee.onDuckAiNewChatSelected(newTabRequestId = 7L)

        verify(mockCommandObserver).onChanged(commandCaptor.capture())
        assertEquals(Command.CloseToNewTab(7L, "CHAT_TAB_ID", tabManagerMotion()), commandCaptor.lastValue)
    }

    @Test
    fun whenDuckAiChatSelectedAndTransitionsEnabledThenCloseToNewTab() = runTest {
        givenNewTabTransitionsEnabled()
        val chatUrl = "https://duck.ai/?chatID=chat-1"
        whenever(mockTabRepository.add(chatUrl, true)).thenReturn("CHAT_TAB_ID")

        testee.onDuckAiChatSelected(chatUrl, newTabRequestId = 7L)

        verify(mockCommandObserver).onChanged(commandCaptor.capture())
        assertEquals(Command.CloseToNewTab(7L, "CHAT_TAB_ID", tabManagerMotion()), commandCaptor.lastValue)
    }

    @Test
    fun whenDuckAiButtonOpensChatStraightAwayAndTransitionsEnabledThenCloseToNewTab() = runTest {
        givenDuckAiChatsMenuEnabled(false)
        givenNewTabTransitionsEnabled()
        whenever(duckChatMock.wasOpenedBefore()).thenReturn(false)
        whenever(duckChatMock.getDuckChatUrl(any(), any(), any())).thenReturn("https://duck.ai/")
        whenever(mockTabRepository.add("https://duck.ai/", true)).thenReturn("CHAT_TAB_ID")
        val testee = createViewModel()
        testee.command.observeForever(mockCommandObserver)

        testee.onDuckAIButtonClicked(newTabRequestId = 7L)

        verify(mockCommandObserver).onChanged(commandCaptor.capture())
        assertEquals(Command.CloseToNewTab(7L, "CHAT_TAB_ID", tabManagerMotion()), commandCaptor.lastValue)
    }

    @Test
    fun whenTabManagerIsRecreatedDuringNewTabRequestThenOnlyTheRecreatedTabManagersRequestGrows() = runTest {
        val earlierConfig = CompletableDeferred<NewTabTransitionConfig?>()
        val recreatedConfig = CompletableDeferred<NewTabTransitionConfig?>()
        val configs = ArrayDeque(listOf(earlierConfig, recreatedConfig))
        whenever(newTabTransitionConfigProvider.enabledConfig()).doSuspendableAnswer { configs.removeFirst().await() }
        whenever(mockTabRepository.add()).thenReturn("EARLIER_TAB", "RECREATED_TAB")
        val pendingTransitions = RealPendingNewTabTransitions(mock(), coroutinesTestRule.testScope, coroutinesTestRule.testDispatcherProvider)
        val earlierScope = TestScope(coroutinesTestRule.testDispatcher + Job())
        val earlier = TabSwitcherNewTabTransition(earlierScope, pendingTransitions) { CompletableDeferred(mock<Bitmap>()) }.apply { enabled = true }
        val recreated = TabSwitcherNewTabTransition(TestScope(coroutinesTestRule.testDispatcher + Job()), pendingTransitions) {
            CompletableDeferred(mock<Bitmap>())
        }.apply { enabled = true }
        var tabManager = earlier
        val finishes = mutableListOf<Pair<String, Boolean>>()
        testee.command.observeForever { command ->
            if (command is Command.CloseToNewTab) {
                tabManager.closeToNewTab(command.requestId, command.tabId, command.motion) { finishes += command.tabId to it }
            }
        }

        testee.onNewTabRequested(newTabRequestId = earlier.onNewTabTap())
        earlierScope.cancel()
        tabManager = recreated
        testee.onNewTabRequested(newTabRequestId = recreated.onNewTabTap())
        earlierConfig.complete(NewTabTransitionConfig.DEFAULT)
        recreatedConfig.complete(NewTabTransitionConfig.DEFAULT)

        assertEquals("RECREATED_TAB", pendingTransitions.tabManagerTabId())
        assertEquals(listOf("RECREATED_TAB" to true), finishes)
    }

    private suspend fun givenNewTabTransitionsEnabled() {
        whenever(newTabTransitionConfigProvider.enabledConfig()).thenReturn(NewTabTransitionConfig.DEFAULT)
    }

    private fun tabManagerMotion() = NewTabTransitionConfig.DEFAULT.let { it.motionFor(it.tabManagerOrigin) }

    @Test
    fun whenOtherTabsClosedThenCommandSentAndPixelSent() = runTest {
        prepareSelectionMode()

        testee.onSelectionModeRequested()
        testee.onTabSelected(tabList.first().tabId)
        testee.onCloseOtherTabsRequested()

        verify(mockPixel).fire(AppPixelName.TAB_MANAGER_SELECT_MODE_MENU_CLOSE_OTHER_TABS)
        verify(mockPixel).fire(AppPixelName.TAB_MANAGER_SELECT_MODE_MENU_CLOSE_OTHER_TABS_DAILY, type = Daily())
        verify(mockCommandObserver).onChanged(commandCaptor.capture())
        assertEquals(Command.CloseTabsRequest(tabList.drop(1).map { it.tabId }, true), commandCaptor.lastValue)
    }

    @Test
    fun whenTabsClosedThenCommandSentAndPixelSent() = runTest {
        prepareSelectionMode()

        testee.onSelectionModeRequested()
        testee.onTabSelected(tabList.first().tabId)
        testee.onCloseSelectedTabsRequested(true)

        verify(mockPixel).fire(AppPixelName.TAB_MANAGER_SELECT_MODE_MENU_CLOSE_TABS)
        verify(mockPixel).fire(AppPixelName.TAB_MANAGER_SELECT_MODE_MENU_CLOSE_TABS_DAILY, type = Daily())
        verify(mockCommandObserver).onChanged(commandCaptor.capture())
        assertEquals(Command.CloseTabsRequest(listOf(tabList.first().tabId)), commandCaptor.lastValue)
    }

    @Test
    fun whenTabSelectedThenRepositoryNotifiedAndSwitcherClosedAndPixelSent() = runTest {
        testee.onTabSelected("abc")
        verify(mockTabRepository).select(eq("abc"))
        verify(mockCommandObserver).onChanged(commandCaptor.capture())
        verify(mockPixel).fire(AppPixelName.TAB_MANAGER_SWITCH_TABS, mapOf(Pixel.PixelParameter.BROWSER_MODE to "regular"))
        assertEquals(Command.CloseAndSelectTab("abc"), commandCaptor.lastValue)
    }

    @Test
    fun whenExistingDuckAiTabSelectedThenEntryPointReported() = runTest {
        val duckAiUrl = "https://duck.ai/chat"
        tabList = listOf(TabEntity("duckai1", url = duckAiUrl, position = 1))
        whenever(duckChatMock.isDuckChatUrl(any())).thenReturn(true)
        initializeMockTabEntitesData()
        initializeViewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            testee.viewState.collect()
        }
        advanceUntilIdle()

        testee.onTabSelected("duckai1")

        verify(duckChatMock).reportDuckChatEntry(DuckChatEntryPoint.TAB_SWITCHER_EXISTING_CHAT, opensNewTab = false, hasPrompt = false)
    }

    @Test
    fun whenExistingRegularTabSelectedThenEntryPointNotReported() = runTest {
        testee.onTabSelected("abc")

        verify(duckChatMock, never()).reportDuckChatEntry(any(), any(), any(), any())
    }

    @Test
    fun whenInactiveDuckAiTabSelectedThenSwitchToAiTabPixelsSent() = runTest {
        val duckAiUrl = "https://duck.ai/chat"
        tabList = listOf(TabEntity("abc", url = "https://example.com", position = 0), TabEntity("duckai1", url = duckAiUrl, position = 1))
        whenever(duckChatMock.isDuckChatUrl(any())).thenAnswer { it.getArgument<Uri>(0).toString() == duckAiUrl }
        initializeMockTabEntitesData()
        initializeViewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            testee.viewState.collect()
        }
        advanceUntilIdle()

        testee.onTabSelected("duckai1")

        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_TAB_SWITCHER_SWITCH_TO_AI_TAB_COUNT)
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_TAB_SWITCHER_SWITCH_TO_AI_TAB_DAILY, type = Daily())
    }

    @Test
    fun whenActiveDuckAiTabSelectedThenSwitchToAiTabPixelsSent() = runTest {
        tabList = listOf(TabEntity("duckai1", url = "https://duck.ai/chat", position = 1))
        whenever(duckChatMock.isDuckChatUrl(any())).thenReturn(true)
        initializeMockTabEntitesData()
        initializeViewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            testee.viewState.collect()
        }
        advanceUntilIdle()

        testee.onTabSelected("duckai1")

        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_TAB_SWITCHER_SWITCH_TO_AI_TAB_COUNT)
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_TAB_SWITCHER_SWITCH_TO_AI_TAB_DAILY, type = Daily())
    }

    @Test
    fun whenRegularTabSelectedThenSwitchToAiTabPixelsNotSent() = runTest {
        testee.onTabSelected("abc")

        verify(mockPixel, never()).fire(DuckChatPixelName.DUCK_CHAT_TAB_SWITCHER_SWITCH_TO_AI_TAB_COUNT)
    }

    @Test
    fun whenTabSelectedAndDeselectedThenViewStateUpdatedAndPixelsSent() = runTest {
        prepareSelectionMode()

        testee.onSelectionModeRequested()
        assertEquals(testee.viewState.value.mode, Selection())
        val selectedTabId = tabList[1].tabId
        testee.onTabSelected(selectedTabId)
        verify(mockPixel).fire(AppPixelName.TAB_MANAGER_TAB_SELECTED)
        assertEquals(testee.viewState.value.mode, Selection(selectedTabs = listOf(selectedTabId)))

        testee.onTabSelected(selectedTabId)
        verify(mockPixel).fire(AppPixelName.TAB_MANAGER_TAB_DESELECTED)
        assertEquals(testee.viewState.value.mode, Selection())
    }

    @Test
    fun whenAllTabsClosedThenCloseAndShowUndoMessageCommandFired() = runTest {
        prepareSelectionMode()

        val tabIds = tabList.map { it.tabId }
        testee.onCloseTabsConfirmed(tabIds)

        verify(mockCommandObserver).onChanged(commandCaptor.capture())
        assertEquals(Command.CloseAndShowUndoMessage(tabIds), commandCaptor.lastValue)
    }

    @Test
    fun whenAllTabsSelectedAndDeselectedThenViewStateUpdatedAndPixelsSent() = runTest {
        prepareSelectionMode()

        testee.onSelectionModeRequested()
        testee.onSelectAllTabs()

        assertEquals(testee.viewState.value.mode, Selection(tabList.map { it.tabId }))
        verify(mockPixel).fire(AppPixelName.TAB_MANAGER_SELECT_MODE_MENU_SELECT_ALL)
        verify(mockPixel).fire(AppPixelName.TAB_MANAGER_SELECT_MODE_MENU_SELECT_ALL_DAILY, type = Daily())

        testee.onDeselectAllTabs()

        assertEquals(testee.viewState.value.mode, Selection())
        verify(mockPixel).fire(AppPixelName.TAB_MANAGER_SELECT_MODE_MENU_DESELECT_ALL)
        verify(mockPixel).fire(AppPixelName.TAB_MANAGER_SELECT_MODE_MENU_DESELECT_ALL_DAILY, type = Daily())
    }

    @Test
    fun whenShareLinksMenuTappedThenPixelsSent() = runTest {
        prepareSelectionMode()

        testee.onSelectionModeRequested()
        testee.onShareSelectedTabs()

        verify(mockPixel).fire(AppPixelName.TAB_MANAGER_SELECT_MODE_MENU_SHARE_LINKS)
        verify(mockPixel).fire(AppPixelName.TAB_MANAGER_SELECT_MODE_MENU_SHARE_LINKS_DAILY, type = Daily())
    }

    @Test
    fun whenShareSingleLinkThenShareLinkCommandSentAndPixelsSent() = runTest {
        prepareSelectionMode()

        val tab = tabList.first()

        testee.onSelectionModeRequested()
        testee.onTabSelected(tab.tabId)
        testee.onShareSelectedTabs()

        verify(mockCommandObserver).onChanged(commandCaptor.capture())
        assertEquals(Command.ShareLink(tab.url.orEmpty(), tab.title.orEmpty()), commandCaptor.lastValue)

        verify(mockPixel).fire(AppPixelName.TAB_MANAGER_SELECT_MODE_MENU_SHARE_LINKS)
        verify(mockPixel).fire(AppPixelName.TAB_MANAGER_SELECT_MODE_MENU_SHARE_LINKS_DAILY, type = Daily())
    }

    @Test
    fun whenShareMultipleLinksThenShareLinksCommandSentExcludingNewTabPageAndPixelsSent() = runTest {
        prepareSelectionMode()

        testee.onSelectionModeRequested()
        testee.onSelectAllTabs()
        testee.onShareSelectedTabs()

        verify(mockCommandObserver).onChanged(commandCaptor.capture())
        assertEquals(Command.ShareLinks(tabList.take(2).map { it.url.orEmpty() }), commandCaptor.lastValue)

        verify(mockPixel).fire(AppPixelName.TAB_MANAGER_SELECT_MODE_MENU_SHARE_LINKS)
        verify(mockPixel).fire(AppPixelName.TAB_MANAGER_SELECT_MODE_MENU_SHARE_LINKS_DAILY, type = Daily())
    }

    @Test
    fun whenBookmarkTabsMenuTappedThenBookmarkTabsRequestCommandSentAndPixelsSent() = runTest {
        prepareSelectionMode()

        testee.onSelectionModeRequested()
        testee.onSelectAllTabs()
        testee.onBookmarkSelectedTabs()

        verify(mockCommandObserver).onChanged(commandCaptor.capture())
        assertEquals(Command.BookmarkTabsRequest(tabList.map { it.tabId }), commandCaptor.lastValue)

        verify(mockPixel).fire(AppPixelName.TAB_MANAGER_SELECT_MODE_MENU_BOOKMARK_TABS)
        verify(mockPixel).fire(AppPixelName.TAB_MANAGER_SELECT_MODE_MENU_BOOKMARK_TABS_DAILY, type = Daily())
    }

    @Test
    fun whenBookmarkTabsConfirmedThenShowUndoBookmarkMessageCommandSentSkippingNewTabPage() = runTest {
        prepareSelectionMode()

        val tabIds = tabList.map { it.tabId }
        val bookmark = Bookmark(
            id = tabIds.first(),
            url = tabList.first().url.orEmpty(),
            title = tabList.first().title.orEmpty(),
            lastModified = null,
        )

        whenever(savedSitesRepository.insertBookmark(any(), any())).thenReturn(bookmark)
        whenever(savedSitesRepository.getBookmark(any())).thenReturn(null)

        testee.onBookmarkTabsConfirmed(tabIds)

        verify(mockCommandObserver).onChanged(commandCaptor.capture())
        assertEquals(Command.ShowUndoBookmarkMessage(2), commandCaptor.lastValue)
    }

    @Test
    fun whenBookmarkTabsConfirmedThenShowUndoBookmarkMessageCommandSentSkippingUnsavedTabs() = runTest {
        prepareSelectionMode()

        val tabIds = tabList.map { it.tabId }
        whenever(savedSitesRepository.insertBookmark(any(), any())).thenReturn(null)

        testee.onBookmarkTabsConfirmed(tabIds)

        verify(mockCommandObserver).onChanged(commandCaptor.capture())
        assertEquals(Command.ShowUndoBookmarkMessage(0), commandCaptor.lastValue)
    }

    @Test
    fun whenBookmarkTabsConfirmedThenShowUndoBookmarkMessageCommandSentSkippingExistingTabs() = runTest {
        prepareSelectionMode()

        val tabIds = tabList.map { it.tabId }
        val bookmark = Bookmark(
            id = tabIds.first(),
            url = tabList.first().url.orEmpty(),
            title = tabList.first().title.orEmpty(),
            lastModified = null,
        )

        whenever(savedSitesRepository.insertBookmark(any(), any())).thenReturn(bookmark)
        whenever(savedSitesRepository.getBookmark(bookmark.url)).thenReturn(bookmark)
        whenever(savedSitesRepository.getBookmark(tabList[1].url.orEmpty())).thenReturn(null)
        whenever(savedSitesRepository.getBookmark(tabList[2].url.orEmpty())).thenReturn(null)

        testee.onBookmarkTabsConfirmed(tabIds)

        verify(mockCommandObserver).onChanged(commandCaptor.capture())
        assertEquals(Command.ShowUndoBookmarkMessage(1), commandCaptor.lastValue)
    }

    @Test
    fun whenUndoBookmarkActionTappedThenBookmarkDeletedFromRepository() = runTest {
        prepareSelectionMode()

        val tab = tabList.first()
        val bookmark = Bookmark(
            id = tab.tabId,
            url = tab.url.orEmpty(),
            title = tab.title.orEmpty(),
            lastModified = null,
        )

        whenever(savedSitesRepository.insertBookmark(any(), any())).thenReturn(bookmark)

        testee.onBookmarkTabsConfirmed(listOf(tab.tabId))
        testee.undoBookmarkAction()

        verify(savedSitesRepository).delete(bookmark)
    }

    @Test
    fun whenUndoBookmarkActionAndUndoActionNotTappedThenNoBookmarkIsRemoved() = runTest {
        prepareSelectionMode()

        val tab = tabList.first()
        val bookmark = Bookmark(
            id = tab.tabId,
            url = tab.url.orEmpty(),
            title = tab.title.orEmpty(),
            lastModified = null,
        )

        whenever(savedSitesRepository.insertBookmark(any(), any())).thenReturn(bookmark)

        testee.onBookmarkTabsConfirmed(listOf(tab.tabId))
        testee.finishBookmarkAction()
        testee.undoBookmarkAction()

        verify(savedSitesRepository, never()).delete(bookmark)
    }

    @Test
    fun whenPopupMenuTappedThenCorrectPixelSentBasedOnSelectionMode() = runTest {
        prepareSelectionMode()

        testee.onMenuOpened()
        verify(mockPixel).fire(AppPixelName.TAB_MANAGER_MENU_PRESSED)

        testee.onSelectionModeRequested()

        testee.onMenuOpened()
        verify(mockPixel).fire(AppPixelName.TAB_MANAGER_SELECT_MODE_MENU_PRESSED)
    }

    @Test
    fun whenTabDeletedThenRepositoryNotifiedAndCloseCommandSent() = runTest {
        val tab = tabSwitcherItems.first()
        whenever(mockTabRepository.flowTabs).thenReturn(flowOf(listOf(tabList.first())))
        whenever(mockTabRepository.getTab(any())).thenReturn(tab.tabEntity)

        initializeViewModel()

        testee.onTabCloseInNormalModeRequested(tab)
        verify(mockTabRepository).markDeletable(tab.tabEntity)

        verify(mockCommandObserver).onChanged(commandCaptor.capture())
        assertEquals(Command.ShowUndoDeleteTabsMessage(listOf(tab.id)), commandCaptor.lastValue)
    }

    @Test
    fun whenTabClosedInNormalModeWithSwipeGestureThenCallMarkDeletableAndSendUndoCommandAndSendPixel() = runTest {
        val swipeGestureUsed = true
        val tab = tabSwitcherItems.first()

        testee.onTabCloseInNormalModeRequested(tab, swipeGestureUsed)

        verify(mockTabRepository).markDeletable(tab.tabEntity)
        verify(mockPixel).fire(AppPixelName.TAB_MANAGER_CLOSE_TAB_SWIPED, mapOf(Pixel.PixelParameter.BROWSER_MODE to "regular"))

        verify(mockCommandObserver).onChanged(commandCaptor.capture())
        assertEquals(Command.ShowUndoDeleteTabsMessage(listOf(tab.id)), commandCaptor.lastValue)
    }

    @Test
    fun whenTabClosedUsingCloseButtonInNormalModeThenCallMarkDeletableAndSendUndoCommandAndSendPixel() = runTest {
        val swipeGestureUsed = false
        val tab = tabSwitcherItems.first()

        testee.onTabCloseInNormalModeRequested(tab, swipeGestureUsed)

        verify(mockTabRepository).markDeletable(tab.tabEntity)
        verify(mockPixel).fire(AppPixelName.TAB_MANAGER_CLOSE_TAB_CLICKED, mapOf(Pixel.PixelParameter.BROWSER_MODE to "regular"))

        verify(mockCommandObserver).onChanged(commandCaptor.capture())
        assertEquals(Command.ShowUndoDeleteTabsMessage(listOf(tab.id)), commandCaptor.lastValue)
    }

    @Test
    fun whenDuckAiTabClosedInNormalModeThenCloseAiTabPixelsSent() = runTest {
        val tab = DuckAiTab(TabEntity("duckai1", url = "https://duck.ai/chat", position = 1), isActive = false)

        testee.onTabCloseInNormalModeRequested(tab)

        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_TAB_SWITCHER_CLOSE_AI_TAB_COUNT)
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_TAB_SWITCHER_CLOSE_AI_TAB_DAILY, type = Daily())
    }

    @Test
    fun whenRegularTabClosedInNormalModeThenCloseAiTabPixelsNotSent() = runTest {
        testee.onTabCloseInNormalModeRequested(tabSwitcherItems.first())

        verify(mockPixel, never()).fire(DuckChatPixelName.DUCK_CHAT_TAB_SWITCHER_CLOSE_AI_TAB_COUNT)
    }

    @Test
    fun whenUndoDeletableTabThenUndoDelete() = runTest {
        val entity = TabEntity("abc", "", "", position = 0)
        testee.onUndoDeleteTab(entity)

        verify(mockTabRepository).undoDeletable(entity)
    }

    @Test
    fun whenUndoDeletableTabsThenOnUndoDelete() = runTest {
        val tabs = tabList.map { it.tabId }
        testee.onUndoDeleteTabs(tabs)

        verify(mockTabRepository).undoDeletable(tabs)
    }

    @Test
    fun whenPurgeDeletableTabsThenCallRepositoryPurgeDeletableTabs() = runTest {
        testee.purgeDeletableTabs()

        verify(mockTabRepository).purgeDeletableTabs()
    }

    @Test
    fun whenOnCloseAllTabsRequestedThenEmitCommandCloseAllTabsRequest() = runTest {
        testee.onCloseAllTabsRequested()

        verify(mockCommandObserver).onChanged(commandCaptor.capture())
        verify(mockPixel).fire(AppPixelName.TAB_MANAGER_MENU_CLOSE_ALL_TABS_PRESSED)
        assertEquals(Command.CloseAllTabsRequest(tabList.size), commandCaptor.lastValue)
    }

    @Test
    fun whenOnCloseAllTabsConfirmedThenTabDeletedAndTabIdClearedAndSessionDeletedAndPixelFiredAndTabSwitcherClosed() = runTest {
        val tabIdCaptor = argumentCaptor<String>()
        whenever(mockTabRepository.getTab(tabIdCaptor.capture())).thenAnswer { _ -> tabList.first { it.tabId == tabIdCaptor.lastValue } }

        testee.onCloseAllTabsConfirmed()

        verify(mockTabRepository).markDeletable(tabList.map { it.tabId })
        verify(mockPixel).fire(AppPixelName.TAB_MANAGER_MENU_CLOSE_ALL_TABS_CONFIRMED)
        verify(mockPixel).fire(AppPixelName.TAB_MANAGER_MENU_CLOSE_ALL_TABS_CONFIRMED_DAILY, type = Daily())

        verify(mockCommandObserver).onChanged(commandCaptor.capture())
        assertEquals(Command.CloseAndShowUndoMessage(tabList.map { it.tabId }), commandCaptor.lastValue)
    }

    @Test
    fun whenCloseTabsConfirmedThenTabMarkedDeletableAndTabIdClearedAndSessionDeletedAndPixelFiredAndUndoSnackbarShown() = runTest {
        val tabIdCaptor = argumentCaptor<String>()
        whenever(mockTabRepository.getTab(tabIdCaptor.capture())).thenAnswer { _ -> tabList.first { it.tabId == tabIdCaptor.lastValue } }

        val tabId = tabList.first().tabId

        testee.tabSwitcherItemsLiveData.blockingObserve()
        testee.onCloseTabsConfirmed(listOf(tabId))

        verify(mockTabRepository).markDeletable(listOf(tabId))

        verify(mockPixel).fire(AppPixelName.TAB_MANAGER_CLOSE_TABS_CONFIRMED)
        verify(mockPixel).fire(AppPixelName.TAB_MANAGER_CLOSE_TABS_CONFIRMED_DAILY, type = Daily())

        verify(mockCommandObserver).onChanged(commandCaptor.capture())
        assertEquals(Command.ShowUndoDeleteTabsMessage(listOf(tabId)), commandCaptor.lastValue)
    }

    @Test
    fun whenOnFireButtonTappedThenPixelsSent() {
        testee.onFireButtonTapped()

        val params = mapOf(Pixel.PixelParameter.BROWSER_MODE to "regular")
        verify(mockPixel).fire(AppPixelName.FORGET_ALL_PRESSED_TABSWITCHING, params)
        verify(mockPixel).fire(AppPixelName.FORGET_ALL_PRESSED_TABSWITCHING_DAILY, params, type = Daily())
    }

    @Test
    fun whenOnUpButtonPressedCalledThePixelSent() {
        testee.onUpButtonPressed()

        verify(mockPixel).fire(AppPixelName.TAB_MANAGER_UP_BUTTON_PRESSED)
    }

    @Test
    fun whenOnBackButtonPressedCalledThePixelSent() {
        testee.onBackButtonPressed()

        verify(mockPixel).fire(AppPixelName.TAB_MANAGER_BACK_BUTTON_PRESSED)
    }

    @Test
    fun `when back pressed in regular mode then close`() {
        testee.onBackButtonPressed()

        verify(mockCommandObserver).onChanged(commandCaptor.capture())
        assertEquals(Command.Close, commandCaptor.lastValue)
    }

    @Test
    fun `when back pressed in fire mode with no fire tabs then switches to regular mode`() = runTest {
        whenever(mockTabRepositoryProvider.forMode(BrowserMode.FIRE)).thenReturn(mockFireTabRepository)
        whenever(mockFireTabRepository.flowTabs).thenReturn(flowOf(emptyList()))
        whenever(mockFireTabRepository.flowSelectedTab).thenReturn(flowOf<TabEntity?>(null))
        whenever(mockFireTabRepository.flowDeletableTabs).thenReturn(flowOf(emptyList()))
        whenever(mockFireTabRepository.tabSwitcherData).thenReturn(flowOf(tabSwitcherData))

        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            testee.viewState.collect()
        }
        currentModeFlow.value = BrowserMode.FIRE
        advanceUntilIdle()

        testee.onBackButtonPressed()
        advanceUntilIdle()

        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        assertEquals(Command.SwitchToRegularModeAndClose, commandCaptor.lastValue)
    }

    @Test
    fun `when up pressed in fire mode with no fire tabs then switches to regular mode`() = runTest {
        whenever(mockTabRepositoryProvider.forMode(BrowserMode.FIRE)).thenReturn(mockFireTabRepository)
        whenever(mockFireTabRepository.flowTabs).thenReturn(flowOf(emptyList()))
        whenever(mockFireTabRepository.flowSelectedTab).thenReturn(flowOf<TabEntity?>(null))
        whenever(mockFireTabRepository.flowDeletableTabs).thenReturn(flowOf(emptyList()))
        whenever(mockFireTabRepository.tabSwitcherData).thenReturn(flowOf(tabSwitcherData))

        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            testee.viewState.collect()
        }
        currentModeFlow.value = BrowserMode.FIRE
        advanceUntilIdle()

        testee.onUpButtonPressed()
        advanceUntilIdle()

        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        assertEquals(Command.SwitchToRegularModeAndClose, commandCaptor.lastValue)
    }

    @Test
    fun whenOnMenuOpenedCalledThePixelSent() {
        testee.onMenuOpened()

        verify(mockPixel).fire(AppPixelName.TAB_MANAGER_MENU_PRESSED)
    }

    @Test
    fun whenOnDownloadsMenuPressedCalledThePixelSent() {
        testee.onDownloadsMenuPressed()

        verify(mockPixel).fire(AppPixelName.TAB_MANAGER_MENU_DOWNLOADS_PRESSED)
    }

    @Test
    fun whenOnSettingsMenuPressedCalledThePixelSent() {
        testee.onSettingsMenuPressed()

        verify(mockPixel).fire(AppPixelName.TAB_MANAGER_MENU_SETTINGS_PRESSED)
    }

    @Test
    fun whenOnDraggingStartedThePixelSent() = runTest {
        whenever(mockTabRepository.tabSwitcherData).thenReturn(flowOf(TabSwitcherData(TabSwitcherData.UserState.EXISTING, GRID)))

        // we need to use the new stubbing here
        initializeViewModel()

        testee.onTabDraggingStarted()

        val params = mapOf("userState" to EXISTING.name)
        verify(mockPixel).fire(AppPixelName.TAB_MANAGER_REARRANGE_TABS_DAILY, params, emptyMap(), Daily())
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun whenOnDraggingStartedThePixelsSent() = runTest {
        initializeViewModel()

        testee.onTabDraggingStarted()

        advanceUntilIdle()

        val params = mapOf("userState" to NEW.name)
        verify(mockPixel).fire(AppPixelName.TAB_MANAGER_REARRANGE_TABS_DAILY, params, emptyMap(), Daily())
    }

    @Test
    fun whenTabLongPressMenuDisabledAndTabDraggedThenRearrangePixelSentOnlyWhenDraggingStarted() = runTest {
        givenTabLongPressMenuEnabled(false)

        testee.onTabDraggingStarted()
        testee.onTabDragged()

        val params = mapOf("userState" to NEW.name)
        verify(mockPixel, times(1)).fire(AppPixelName.TAB_MANAGER_REARRANGE_TABS_DAILY, params, emptyMap(), Daily())
    }

    @Test
    fun whenTabLongPressMenuEnabledAndTabHeldWithoutMovingThenRearrangePixelNotSent() = runTest {
        givenTabLongPressMenuEnabled(true)

        testee.onTabDraggingStarted()

        verify(mockPixel, never()).fire(eq(AppPixelName.TAB_MANAGER_REARRANGE_TABS_DAILY), any(), any(), any())
    }

    @Test
    fun whenTabLongPressMenuEnabledAndTabDraggedThenRearrangePixelSentOnce() = runTest {
        givenTabLongPressMenuEnabled(true)

        testee.onTabDraggingStarted()
        testee.onTabDragged()

        val params = mapOf("userState" to NEW.name)
        verify(mockPixel, times(1)).fire(AppPixelName.TAB_MANAGER_REARRANGE_TABS_DAILY, params, emptyMap(), Daily())
    }

    @Test
    fun whenTabLongPressMenuEnabledThenWebTabMenuOffersShareBookmarkAndCloseOthers() = runTest {
        givenTabLongPressMenuEnabled(true)

        val menu = testee.tabContextMenu("1")

        assertEquals(TabContextMenu(tabId = "1", host = "cnn.com", showShare = true, showBookmark = true, showCloseOthers = true), menu)
    }

    @Test
    fun whenTabLongPressMenuEnabledThenNewTabPageMenuHidesShareAndBookmark() = runTest {
        givenTabLongPressMenuEnabled(true)

        val menu = testee.tabContextMenu("3")

        assertEquals(TabContextMenu(tabId = "3", host = null, showShare = false, showBookmark = false, showCloseOthers = true), menu)
    }

    @Test
    fun whenTabLongPressMenuEnabledThenDuckAiTabMenuOffersShareAndBookmark() = runTest {
        tabList = listOf(
            TabEntity("web", url = "https://example.com", position = 0),
            TabEntity(DUCK_AI_TAB_ID, url = DUCK_AI_URL, position = 1),
        )
        whenever(duckChatMock.isDuckChatUrl(any())).thenAnswer { it.getArgument<Uri>(0).toString() == DUCK_AI_URL }
        initializeMockTabEntitesData()
        givenTabLongPressMenuEnabled(true)

        val menu = testee.tabContextMenu(DUCK_AI_TAB_ID)

        assertTrue(testee.tabs.single { it.id == DUCK_AI_TAB_ID } is DuckAiTab)
        assertEquals(TabContextMenu(tabId = DUCK_AI_TAB_ID, host = "duck.ai", showShare = true, showBookmark = true, showCloseOthers = true), menu)
    }

    @Test
    fun whenTabLongPressMenuEnabledThenMenuHostDropsSchemeWwwAndPath() = runTest {
        tabList = listOf(TabEntity("1", url = "https://www.bbc.com/news/world?a=b", position = 1))
        initializeMockTabEntitesData()
        givenTabLongPressMenuEnabled(true)

        val menu = testee.tabContextMenu("1")

        assertEquals("bbc.com", menu?.host)
    }

    @Test
    fun whenTabLongPressMenuEnabledAndOnlyOneTabThenMenuHidesCloseOthers() = runTest {
        tabList = listOf(TabEntity("1", url = "https://cnn.com", position = 1))
        initializeMockTabEntitesData()
        givenTabLongPressMenuEnabled(true)

        val menu = testee.tabContextMenu("1")

        assertEquals(TabContextMenu(tabId = "1", host = "cnn.com", showShare = true, showBookmark = true, showCloseOthers = false), menu)
    }

    @Test
    fun whenTabLongPressMenuEnabledInSelectionModeThenNoTabContextMenu() = runTest {
        givenTabLongPressMenuEnabled(true)

        testee.onSelectionModeRequested()

        assertNull(testee.tabContextMenu("1"))
    }

    @Test
    fun whenTabLongPressMenuEnabledThenTrackerAnimationInfoPanelHasNoTabContextMenu() = runTest {
        givenTabLongPressMenuEnabled(true)

        assertTrue(testee.tabSwitcherItems.first() is TrackersAnimationInfoPanel)
        assertNull(testee.tabContextMenu(TRACKER_ANIMATION_PANEL_ID))
    }

    @Test
    fun whenTabLongPressMenuDisabledThenNoTabContextMenu() = runTest {
        givenTabLongPressMenuEnabled(false)

        assertNull(testee.tabContextMenu("1"))
    }

    @Test
    fun whenShareTappedInTabContextMenuThenShareLinkCommandSentWithoutSelectModePixels() = runTest {
        givenTabLongPressMenuEnabled(true)
        val tab = tabList.first()

        testee.onTabContextMenuItemClicked(tab.tabId, TabContextMenuAction.SHARE)

        verify(mockCommandObserver).onChanged(commandCaptor.capture())
        assertEquals(Command.ShareLink(tab.url.orEmpty(), tab.title.orEmpty()), commandCaptor.lastValue)
        verify(mockPixel, never()).fire(AppPixelName.TAB_MANAGER_SELECT_MODE_MENU_SHARE_LINKS)
        verify(mockPixel, never()).fire(AppPixelName.TAB_MANAGER_SELECT_MODE_MENU_SHARE_LINKS_DAILY, type = Daily())
    }

    @Test
    fun whenBookmarkTappedInTabContextMenuThenBookmarkTabsRequestCommandSentWithoutSelectModePixels() = runTest {
        givenTabLongPressMenuEnabled(true)
        val tab = tabList.first()

        testee.onTabContextMenuItemClicked(tab.tabId, TabContextMenuAction.BOOKMARK)

        verify(mockCommandObserver).onChanged(commandCaptor.capture())
        assertEquals(Command.BookmarkTabsRequest(listOf(tab.tabId)), commandCaptor.lastValue)
        verify(mockPixel, never()).fire(AppPixelName.TAB_MANAGER_SELECT_MODE_MENU_BOOKMARK_TABS)
        verify(mockPixel, never()).fire(AppPixelName.TAB_MANAGER_SELECT_MODE_MENU_BOOKMARK_TABS_DAILY, type = Daily())
    }

    @Test
    fun whenSelectTappedInTabContextMenuThenSelectionModeEnteredWithThatTabSelectedWithoutSelectModePixels() = runTest {
        givenTabLongPressMenuEnabled(true)
        val tab = tabList.first()

        testee.onTabContextMenuItemClicked(tab.tabId, TabContextMenuAction.SELECT)

        assertEquals(Selection(selectedTabs = listOf(tab.tabId)), testee.viewState.value.mode)
        verify(mockPixel, never()).fire(AppPixelName.TAB_MANAGER_MENU_SELECT_TABS)
        verify(mockPixel, never()).fire(AppPixelName.TAB_MANAGER_MENU_SELECT_TABS_DAILY, type = Daily())
        verify(mockPixel, never()).fire(AppPixelName.TAB_MANAGER_TAB_SELECTED)
    }

    @Test
    fun whenCloseTappedInTabContextMenuThenTabMarkedDeletableAndUndoCommandSentWithoutClosePixel() = runTest {
        givenTabLongPressMenuEnabled(true)
        val tab = tabList.first()

        testee.onTabContextMenuItemClicked(tab.tabId, TabContextMenuAction.CLOSE)

        verify(mockTabRepository).markDeletable(tab)
        verify(mockCommandObserver).onChanged(commandCaptor.capture())
        assertEquals(Command.ShowUndoDeleteTabsMessage(listOf(tab.tabId)), commandCaptor.lastValue)
        verify(mockPixel, never()).fire(eq(AppPixelName.TAB_MANAGER_CLOSE_TAB_CLICKED), any(), any(), any())
    }

    @Test
    fun whenCloseOthersTappedInTabContextMenuThenCloseTabsRequestCommandSentWithoutSelectModePixels() = runTest {
        givenTabLongPressMenuEnabled(true)
        val tab = tabList.first()

        testee.onTabContextMenuItemClicked(tab.tabId, TabContextMenuAction.CLOSE_OTHERS)

        verify(mockCommandObserver).onChanged(commandCaptor.capture())
        assertEquals(Command.CloseTabsRequest(tabList.drop(1).map { it.tabId }, true), commandCaptor.lastValue)
        verify(mockPixel, never()).fire(AppPixelName.TAB_MANAGER_SELECT_MODE_MENU_CLOSE_OTHER_TABS)
        verify(mockPixel, never()).fire(AppPixelName.TAB_MANAGER_SELECT_MODE_MENU_CLOSE_OTHER_TABS_DAILY, type = Daily())
    }

    @Test
    fun whenTabContextMenuShownWhileTabHeldThenLongPressPixelsWaitForTheRelease() = runTest {
        testee.onTabDraggingStarted()
        testee.onTabContextMenuShown()

        verify(mockPixel, never()).fire(eq(AppPixelName.TAB_MANAGER_LONG_PRESS), any(), any(), any())

        testee.onTabDraggingFinished()

        val params = mapOf(Pixel.PixelParameter.BROWSER_MODE to "regular")
        verify(mockPixel).fire(AppPixelName.TAB_MANAGER_LONG_PRESS, params)
        verify(mockPixel).fire(AppPixelName.TAB_MANAGER_LONG_PRESS_DAILY, params, type = Daily())
    }

    @Test
    fun whenTabContextMenuShownAfterTabReleasedThenLongPressPixelsSent() = runTest {
        testee.onTabDraggingStarted()
        testee.onTabDraggingFinished()
        testee.onTabContextMenuShown()

        val params = mapOf(Pixel.PixelParameter.BROWSER_MODE to "regular")
        verify(mockPixel).fire(AppPixelName.TAB_MANAGER_LONG_PRESS, params)
        verify(mockPixel).fire(AppPixelName.TAB_MANAGER_LONG_PRESS_DAILY, params, type = Daily())
    }

    @Test
    fun whenTabDraggedAfterTabContextMenuShownThenLongPressPixelsNotSent() = runTest {
        givenTabLongPressMenuEnabled(true)

        testee.onTabDraggingStarted()
        testee.onTabContextMenuShown()
        testee.onTabDragged()
        testee.onTabDraggingFinished()

        verify(mockPixel, never()).fire(eq(AppPixelName.TAB_MANAGER_LONG_PRESS), any(), any(), any())
        verify(mockPixel, never()).fire(eq(AppPixelName.TAB_MANAGER_LONG_PRESS_DAILY), any(), any(), any())
    }

    @Test
    fun whenTabReleasedTwiceThenLongPressPixelsSentOnce() = runTest {
        testee.onTabDraggingStarted()
        testee.onTabContextMenuShown()
        testee.onTabDraggingFinished()
        testee.onTabDraggingFinished()

        verify(mockPixel, times(1)).fire(eq(AppPixelName.TAB_MANAGER_LONG_PRESS), any(), any(), any())
    }

    @Test
    fun whenTabContextMenuItemTappedThenItemClickedPixelSentWithAction() = runTest {
        prepareSelectionMode()
        val expectedPixelValues = mapOf(
            TabContextMenuAction.SHARE to "share",
            TabContextMenuAction.BOOKMARK to "bookmark",
            TabContextMenuAction.SELECT to "select",
            TabContextMenuAction.CLOSE to "close",
            TabContextMenuAction.CLOSE_OTHERS to "close_others",
        )
        assertEquals(TabContextMenuAction.entries.toSet(), expectedPixelValues.keys)

        expectedPixelValues.forEach { (action, pixelValue) ->
            testee.onTabContextMenuItemClicked(tabList.first().tabId, action)

            verify(mockPixel).fire(AppPixelName.TAB_MANAGER_LONG_PRESS_MENU_ITEM_CLICKED, mapOf("action" to pixelValue))
        }
    }

    @Test
    fun whenOnTabMovedRepositoryUpdatesTabPosition() = runTest {
        val fromIndex = 0
        val toIndex = 2

        testee.onTabMoved(fromIndex, toIndex)

        verify(mockTabRepository).updateTabPosition(fromIndex, toIndex)
    }

    @Test
    fun `when Duck Chat button clicked and chats menu enabled then chats menu shown`() = runTest {
        givenDuckAiChatsMenuEnabled(true)
        whenever(duckChatMock.wasOpenedBefore()).thenReturn(false)
        val testee = createViewModel()
        testee.command.observeForever(mockCommandObserver)

        testee.onDuckAIButtonClicked()

        verify(mockCommandObserver).onChanged(commandCaptor.capture())
        assertEquals(Command.ShowDuckAiChatsMenu, commandCaptor.lastValue)
        verify(mockTabRepository, never()).add(any(), any())
    }

    @Test
    fun `when Duck Chat button clicked and chats menu disabled then new chat tab opened and screen closed`() = runTest {
        givenDuckAiChatsMenuEnabled(false)
        whenever(duckChatMock.wasOpenedBefore()).thenReturn(false)
        val duckChatURL = "https://duck.ai"
        whenever(duckChatMock.getDuckChatUrl(any(), any(), any())).thenReturn(duckChatURL)
        val testee = createViewModel()
        testee.command.observeForever(mockCommandObserver)

        testee.onDuckAIButtonClicked()

        verify(mockTabRepository).add(duckChatURL, true)
        verify(mockCommandObserver).onChanged(commandCaptor.capture())
        assertEquals(Command.Close, commandCaptor.lastValue)
    }

    @Test
    fun `when Duck Chat menu chat selected then chat opened in new tab and screen closed`() = runTest {
        val chatUrl = "https://duck.ai/?chatID=chat-1"

        testee.onDuckAiChatSelected(chatUrl)

        verify(duckChatMock).reportDuckChatEntry(DuckChatEntryPoint.RECENT_CHAT_TAB_SWITCHER, opensNewTab = true, hasPrompt = false)
        verify(mockTabRepository).add(chatUrl, true)
        verify(mockCommandObserver).onChanged(commandCaptor.capture())
        assertEquals(Command.Close, commandCaptor.lastValue)
    }

    @Test
    fun `when Duck Chat button clicked and chats menu disabled and it wasn't used before then send a pixel`() = runTest {
        givenDuckAiChatsMenuEnabled(false)
        whenever(duckChatMock.wasOpenedBefore()).thenReturn(false)
        val testee = createViewModel()

        testee.onDuckAIButtonClicked()

        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_OPEN_TAB_SWITCHER_FAB, mapOf("was_used_before" to "0"))
    }

    @Test
    fun `when Duck Chat button clicked and chats menu enabled and it was used before then send a pixel`() = runTest {
        givenDuckAiChatsMenuEnabled(true)
        whenever(duckChatMock.wasOpenedBefore()).thenReturn(true)
        val testee = createViewModel()

        testee.onDuckAIButtonClicked()

        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_OPEN_TAB_SWITCHER_FAB, mapOf("was_used_before" to "1"))
    }

    @Test
    fun `when Duck Chat menu new chat selected then button pixel not sent`() = runTest {
        testee.onDuckAiNewChatSelected()

        verify(mockPixel, never()).fire(eq(DuckChatPixelName.DUCK_CHAT_OPEN_TAB_SWITCHER_FAB), any(), any(), any())
    }

    @Test
    fun whenNewChatRequestedAndEmptyChatExistsThenSelectItAndClose() = runTest {
        val url = "https://duck.ai/"
        whenever(mockTabRepository.getTabs()).thenReturn(listOf(TabEntity("empty", url = url)))
        whenever(duckChatMock.isDuckChatUrl(Uri.parse(url))).thenReturn(true)

        testee.onDuckAiNewChatSelected()

        verify(mockTabRepository).select("empty")
        verify(mockTabRepository, never()).add(any(), any())
        verify(duckChatMock, never()).reportDuckChatEntry(any(), any(), any(), any())
        verify(mockCommandObserver).onChanged(Command.Close)
    }

    @Test
    fun whenNewChatRequestedAndEmptyChatExistsAndTransitionsEnabledThenCloseToItWithoutMotion() = runTest {
        givenNewTabTransitionsEnabled()
        val url = "https://duck.ai/"
        whenever(mockTabRepository.getTabs()).thenReturn(listOf(TabEntity("empty", url = url)))
        whenever(duckChatMock.isDuckChatUrl(Uri.parse(url))).thenReturn(true)

        testee.onDuckAiNewChatSelected(newTabRequestId = 7L)

        verify(mockTabRepository).select("empty")
        verify(mockCommandObserver).onChanged(commandCaptor.capture())
        assertEquals(Command.CloseToNewTab(7L, "empty", motion = null), commandCaptor.lastValue)
    }

    @Test
    fun whenDirectDuckAiButtonClickedAndEmptyChatExistsThenSelectIt() = runTest {
        givenDuckAiChatsMenuEnabled(false)
        whenever(duckChatMock.wasOpenedBefore()).thenReturn(false)
        val testee = createViewModel()
        testee.command.observeForever(mockCommandObserver)
        val url = "https://duck.ai/?chatID="
        whenever(mockTabRepository.getTabs()).thenReturn(listOf(TabEntity("empty", url = url)))
        whenever(duckChatMock.isDuckChatUrl(Uri.parse(url))).thenReturn(true)

        testee.onDuckAIButtonClicked()

        verify(mockTabRepository).select("empty")
        verify(mockTabRepository, never()).add(any(), any())
    }

    @Test
    fun whenNewChatRequestedAndCurrentChatIsEmptyThenPreferCurrentChat() = runTest {
        val current = TabEntity("current", url = "https://duck.ai/")
        whenever(mockTabRepository.getTabs()).thenReturn(listOf(TabEntity("other", url = current.url), current))
        whenever(mockTabRepository.getSelectedTab()).thenReturn(current)
        whenever(duckChatMock.isDuckChatUrl(Uri.parse(current.url))).thenReturn(true)

        testee.onDuckAiNewChatSelected()

        verify(mockTabRepository).select("current")
        verify(mockTabRepository, never()).add(any(), any())
    }

    @Test
    fun whenNewChatRequestedAndOnlySharedConversationExistsThenCreateChat() = runTest {
        val url = "https://duck.ai/share/shared-id"
        whenever(mockTabRepository.getTabs()).thenReturn(listOf(TabEntity("shared", url = url)))
        whenever(duckChatMock.isDuckChatUrl(Uri.parse(url))).thenReturn(true)
        whenever(duckChatMock.getDuckChatUrl(any(), any(), any())).thenReturn("https://duck.ai/")

        testee.onDuckAiNewChatSelected()

        verify(mockTabRepository, never()).select("shared")
        verify(mockTabRepository).add("https://duck.ai/", true)
    }

    @Test
    fun whenNewChatRequestedAndOnlyConversationAndWebTabsExistThenCreateChat() = runTest {
        val url = "https://duck.ai/?chatID=conversation"
        whenever(mockTabRepository.getTabs()).thenReturn(
            listOf(TabEntity("web", url = "https://example.com"), TabEntity("chat", url = url)),
        )
        whenever(duckChatMock.isDuckChatUrl(Uri.parse(url))).thenReturn(true)
        whenever(duckChatMock.getDuckChatUrl(any(), any(), any())).thenReturn("https://duck.ai/")

        testee.onDuckAiNewChatSelected()

        verify(mockTabRepository).add("https://duck.ai/", true)
        verify(mockTabRepository, never()).select(any())
    }

    @Test
    fun `when Duck Chat menu new chat selected then new tab created and screen closed`() = runTest {
        val duckChatURL = "https://duckduckgo.com/?q=DuckDuckGo+AI+Chat&ia=chat&duckai=5"
        whenever(duckChatMock.getDuckChatUrl(any(), any(), any())).thenReturn(duckChatURL)

        testee.onDuckAiNewChatSelected()

        verify(mockTabRepository).add(duckChatURL, true)

        verify(mockCommandObserver).onChanged(commandCaptor.capture())
        assertEquals(Command.Close, commandCaptor.lastValue)
    }

    @Test
    fun whenNormalModeAndNoTabsThenVerifyDynamicInterface() {
        val viewState = ViewState(tabItems = TabItems.Loaded(emptyList()), mode = Normal, layoutType = null, isDuckAIButtonVisible = true)
        val expected = DynamicInterface(
            isFireButtonVisible = true,
            isNewTabButtonVisible = true,
            isDuckAIButtonVisible = true,
            isMenuButtonVisible = true,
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
            layoutMenuMode = LayoutMode.HIDDEN,
            isBottomBarVisible = false,
        )
        assertEquals(expected, viewState.dynamicInterface)
    }

    @Test
    fun whenNormalModeAndOneNewTabPageThenVerifyDynamicInterface() {
        val tabItems = listOf(NormalTab(TabEntity("1"), true))
        val viewState = ViewState(tabItems = TabItems.Loaded(tabItems), mode = Normal, layoutType = null, isDuckAIButtonVisible = true)
        val expected = DynamicInterface(
            isFireButtonVisible = true,
            isNewTabButtonVisible = true,
            isDuckAIButtonVisible = true,
            isMenuButtonVisible = true,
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
            layoutMenuMode = LayoutMode.HIDDEN,
            isBottomBarVisible = false,
        )
        assertEquals(expected, viewState.dynamicInterface)
    }

    @Test
    fun whenNormalModeAndMultipleTabsThenVerifyDynamicInterface() {
        val tabItems = listOf(NormalTab(TabEntity("1"), true), NormalTab(TabEntity("2"), false))
        val viewState = ViewState(
            tabItems = TabItems.Loaded(tabItems),
            mode = Normal,
            layoutType = null,
            isDuckAIButtonVisible = true,
        )
        val expected = DynamicInterface(
            isFireButtonVisible = true,
            isNewTabButtonVisible = true,
            isDuckAIButtonVisible = true,
            isMenuButtonVisible = true,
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
            layoutMenuMode = LayoutMode.HIDDEN,
            isBottomBarVisible = false,
        )
        assertEquals(expected, viewState.dynamicInterface)
    }

    @Test
    fun whenNormalModeAndNewVisualDesignEnabledAndDuckChatDisabledThenVerifyDynamicInterface() {
        val tabItems = listOf(NormalTab(TabEntity("1"), true), NormalTab(TabEntity("2"), false))
        val viewState = ViewState(
            tabItems = TabItems.Loaded(tabItems),
            mode = Normal,
            layoutType = null,
            isDuckAIButtonVisible = false,
        )
        val expected = DynamicInterface(
            isFireButtonVisible = true,
            isNewTabButtonVisible = true,
            isDuckAIButtonVisible = false,
            isMenuButtonVisible = true,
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
            layoutMenuMode = LayoutMode.HIDDEN,
            isBottomBarVisible = false,
        )
        assertEquals(expected, viewState.dynamicInterface)
    }

    @Test
    fun whenNormalModeAndNewVisualDesignDisabledAndDuckChatDisabledThenVerifyDynamicInterface() {
        val tabItems = listOf(NormalTab(TabEntity("1"), true), NormalTab(TabEntity("2"), false))
        val viewState = ViewState(
            tabItems = TabItems.Loaded(tabItems),
            mode = Normal,
            layoutType = null,
            isDuckAIButtonVisible = false,
        )
        val expected = DynamicInterface(
            isFireButtonVisible = true,
            isNewTabButtonVisible = true,
            isDuckAIButtonVisible = false,
            isMenuButtonVisible = true,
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
            layoutMenuMode = LayoutMode.HIDDEN,
            isBottomBarVisible = false,
        )
        assertEquals(expected, viewState.dynamicInterface)
    }

    @Test
    fun whenNormalModeAndMultipleTabsAndLayoutIsGridThenVerifyDynamicInterface() {
        val tabItems = listOf(NormalTab(TabEntity("1"), true), NormalTab(TabEntity("2"), false))
        val viewState = ViewState(tabItems = TabItems.Loaded(tabItems), mode = Normal, layoutType = GRID, isDuckAIButtonVisible = true)
        val expected = DynamicInterface(
            isFireButtonVisible = true,
            isNewTabButtonVisible = true,
            isDuckAIButtonVisible = true,
            isMenuButtonVisible = true,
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
            layoutMenuMode = LayoutMode.LIST,
            isBottomBarVisible = false,
        )
        assertEquals(expected, viewState.dynamicInterface)
    }

    @Test
    fun whenNormalModeAndMultipleTabsAndLayoutIsListThenVerifyDynamicInterface() {
        val tabItems = listOf(NormalTab(TabEntity("1", "http://cnn.com"), true), NormalTab(TabEntity("2"), false))
        val viewState = ViewState(
            tabItems = TabItems.Loaded(tabItems),
            mode = Normal,
            layoutType = LIST,
            isDuckAIButtonVisible = true,
        )
        val expected = DynamicInterface(
            isFireButtonVisible = true,
            isNewTabButtonVisible = true,
            isDuckAIButtonVisible = true,
            isMenuButtonVisible = true,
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
            layoutMenuMode = LayoutMode.GRID,
            isBottomBarVisible = false,
        )
        assertEquals(expected, viewState.dynamicInterface)
    }

    @Test
    fun whenSelectionModeAndNoTabsSelectedThenVerifyDynamicInterface() {
        val tabItems = listOf(
            SelectableTab(TabEntity("1", "http://cnn.com"), false),
            SelectableTab(TabEntity("2"), false),
        )
        val viewState = ViewState(tabItems = TabItems.Loaded(tabItems), mode = Selection(emptyList()), layoutType = null)
        val expected = DynamicInterface(
            isFireButtonVisible = false,
            isNewTabButtonVisible = false,
            isDuckAIButtonVisible = false,
            isMenuButtonVisible = true,
            isSelectAllVisible = true,
            isDeselectAllVisible = false,
            isSelectionActionsDividerVisible = false,
            isShareSelectedLinksVisible = false,
            isBookmarkSelectedTabsVisible = false,
            isSelectTabsDividerVisible = false,
            isSelectTabsVisible = false,
            isCloseSelectedTabsVisible = false,
            isCloseOtherTabsVisible = false,
            isCloseAllTabsDividerVisible = false,
            isCloseAllTabsVisible = false,
            backButtonType = BackButtonType.CLOSE,
            layoutMenuMode = LayoutMode.HIDDEN,
            isBottomBarVisible = false,
        )
        assertEquals(expected, viewState.dynamicInterface)
    }

    @Test
    fun whenSelectionModeAndOneTabSelectedThenVerifyDynamicInterface() {
        val tabItems = listOf(
            SelectableTab(TabEntity("1", "http://cnn.com"), true),
            SelectableTab(TabEntity("2"), false),
        )
        val viewState = ViewState(tabItems = TabItems.Loaded(tabItems), mode = Selection(listOf("1")), layoutType = null)
        val expected = DynamicInterface(
            isFireButtonVisible = false,
            isNewTabButtonVisible = false,
            isDuckAIButtonVisible = false,
            isMenuButtonVisible = true,
            isSelectAllVisible = true,
            isDeselectAllVisible = false,
            isSelectionActionsDividerVisible = true,
            isShareSelectedLinksVisible = true,
            isBookmarkSelectedTabsVisible = true,
            isSelectTabsDividerVisible = false,
            isSelectTabsVisible = false,
            isCloseSelectedTabsVisible = true,
            isCloseOtherTabsVisible = true,
            isCloseAllTabsDividerVisible = true,
            isCloseAllTabsVisible = false,
            backButtonType = BackButtonType.CLOSE,
            layoutMenuMode = LayoutMode.HIDDEN,
            isBottomBarVisible = false,
        )
        assertEquals(expected, viewState.dynamicInterface)
    }

    @Test
    fun whenSelectionModeAndOneNewTabPageSelectedThenVerifyDynamicInterface() {
        val tabItems = listOf(
            SelectableTab(TabEntity("1"), true),
            SelectableTab(TabEntity("2", url = "cnn.com"), false),
        )
        val viewState = ViewState(tabItems = TabItems.Loaded(tabItems), mode = Selection(listOf("1")), layoutType = null)
        val expected = DynamicInterface(
            isFireButtonVisible = false,
            isNewTabButtonVisible = false,
            isDuckAIButtonVisible = false,
            isMenuButtonVisible = true,
            isSelectAllVisible = true,
            isDeselectAllVisible = false,
            isSelectionActionsDividerVisible = false,
            isShareSelectedLinksVisible = false,
            isBookmarkSelectedTabsVisible = false,
            isSelectTabsDividerVisible = false,
            isSelectTabsVisible = false,
            isCloseSelectedTabsVisible = true,
            isCloseOtherTabsVisible = true,
            isCloseAllTabsDividerVisible = true,
            isCloseAllTabsVisible = false,
            backButtonType = BackButtonType.CLOSE,
            layoutMenuMode = LayoutMode.HIDDEN,
            isBottomBarVisible = false,
        )
        assertEquals(expected, viewState.dynamicInterface)
    }

    @Test
    fun whenSelectionModeAndMultipleTabsSelectedThenVerifyDynamicInterface() {
        val tabItems = listOf(
            SelectableTab(TabEntity("1", "http://cnn.com"), true),
            SelectableTab(TabEntity("2", "http://cnn.com"), true),
            SelectableTab(TabEntity("3"), false),
        )
        val viewState = ViewState(tabItems = TabItems.Loaded(tabItems), mode = Selection(listOf("1", "2")), layoutType = null)
        val expected = DynamicInterface(
            isFireButtonVisible = false,
            isNewTabButtonVisible = false,
            isDuckAIButtonVisible = false,
            isMenuButtonVisible = true,
            isSelectAllVisible = true,
            isDeselectAllVisible = false,
            isSelectionActionsDividerVisible = true,
            isShareSelectedLinksVisible = true,
            isBookmarkSelectedTabsVisible = true,
            isSelectTabsDividerVisible = false,
            isSelectTabsVisible = false,
            isCloseSelectedTabsVisible = true,
            isCloseOtherTabsVisible = true,
            isCloseAllTabsDividerVisible = true,
            isCloseAllTabsVisible = false,
            backButtonType = BackButtonType.CLOSE,
            layoutMenuMode = LayoutMode.HIDDEN,
            isBottomBarVisible = false,
        )
        assertEquals(expected, viewState.dynamicInterface)
    }

    @Test
    fun whenSelectionModeAndAllTabsSelectedThenVerifyDynamicInterface() {
        val tabItems = listOf(
            SelectableTab(TabEntity("1", "http://cnn.com"), true),
            SelectableTab(TabEntity("2"), true),
        )
        val viewState = ViewState(tabItems = TabItems.Loaded(tabItems), mode = Selection(listOf("1", "2")), layoutType = null)
        val expected = DynamicInterface(
            isFireButtonVisible = false,
            isNewTabButtonVisible = false,
            isDuckAIButtonVisible = false,
            isMenuButtonVisible = true,
            isSelectAllVisible = false,
            isDeselectAllVisible = true,
            isSelectionActionsDividerVisible = true,
            isShareSelectedLinksVisible = true,
            isBookmarkSelectedTabsVisible = true,
            isSelectTabsDividerVisible = false,
            isSelectTabsVisible = false,
            isCloseSelectedTabsVisible = true,
            isCloseOtherTabsVisible = false,
            isCloseAllTabsDividerVisible = true,
            isCloseAllTabsVisible = false,
            backButtonType = BackButtonType.CLOSE,
            layoutMenuMode = LayoutMode.HIDDEN,
            isBottomBarVisible = false,
        )
        assertEquals(expected, viewState.dynamicInterface)
    }

    // -----

    @Test
    fun whenNormalModeAndNoTabsAndNewToolbarEnabledThenVerifyDynamicInterface() {
        val viewState = ViewState(
            tabItems = TabItems.Loaded(emptyList()),
            mode = Normal,
            layoutType = null,
            isDuckAIButtonVisible = true,
        )
        val expected = DynamicInterface(
            isFireButtonVisible = true,
            isNewTabButtonVisible = true,
            isDuckAIButtonVisible = true,
            isMenuButtonVisible = true,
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
            layoutMenuMode = LayoutMode.HIDDEN,
            isBottomBarVisible = false,
        )
        assertEquals(expected, viewState.dynamicInterface)
    }

    @Test
    fun whenNormalModeAndOneNewTabPageAndNewToolbarEnabledThenVerifyDynamicInterface() {
        val tabItems = listOf(NormalTab(TabEntity("1"), true))
        val viewState = ViewState(
            tabItems = TabItems.Loaded(tabItems),
            mode = Normal,
            layoutType = null,
            isDuckAIButtonVisible = true,
        )
        val expected = DynamicInterface(
            isFireButtonVisible = true,
            isNewTabButtonVisible = true,
            isDuckAIButtonVisible = true,
            isMenuButtonVisible = true,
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
            layoutMenuMode = LayoutMode.HIDDEN,
            isBottomBarVisible = false,
        )
        assertEquals(expected, viewState.dynamicInterface)
    }

    @Test
    fun whenNormalModeAndMultipleTabsAndNewToolbarEnabledThenVerifyDynamicInterface() {
        val tabItems = listOf(NormalTab(TabEntity("1"), true), NormalTab(TabEntity("2"), false))
        val viewState = ViewState(
            tabItems = TabItems.Loaded(tabItems),
            mode = Normal,
            layoutType = null,
            isDuckAIButtonVisible = true,
        )
        val expected = DynamicInterface(
            isFireButtonVisible = true,
            isNewTabButtonVisible = true,
            isDuckAIButtonVisible = true,
            isMenuButtonVisible = true,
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
            layoutMenuMode = LayoutMode.HIDDEN,
            isBottomBarVisible = false,
        )
        assertEquals(expected, viewState.dynamicInterface)
    }

    @Test
    fun whenNormalModeAndNewVisualDesignEnabledAndDuckChatDisabledAndNewToolbarEnabledThenVerifyDynamicInterface() {
        val tabItems = listOf(NormalTab(TabEntity("1"), true), NormalTab(TabEntity("2"), false))
        val viewState = ViewState(
            tabItems = TabItems.Loaded(tabItems),
            mode = Normal,
            layoutType = null,
            isDuckAIButtonVisible = false,
        )
        val expected = DynamicInterface(
            isFireButtonVisible = true,
            isNewTabButtonVisible = true,
            isDuckAIButtonVisible = false,
            isMenuButtonVisible = true,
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
            layoutMenuMode = LayoutMode.HIDDEN,
            isBottomBarVisible = false,
        )
        assertEquals(expected, viewState.dynamicInterface)
    }

    @Test
    fun whenNormalModeAndNewVisualDesignDisabledAndDuckChatDisabledAndNewToolbarEnabledThenVerifyDynamicInterface() {
        val tabItems = listOf(NormalTab(TabEntity("1"), true), NormalTab(TabEntity("2"), false))
        val viewState = ViewState(
            tabItems = TabItems.Loaded(tabItems),
            mode = Normal,
            layoutType = null,
            isDuckAIButtonVisible = false,
        )
        val expected = DynamicInterface(
            isFireButtonVisible = true,
            isNewTabButtonVisible = true,
            isDuckAIButtonVisible = false,
            isMenuButtonVisible = true,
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
            layoutMenuMode = LayoutMode.HIDDEN,
            isBottomBarVisible = false,
        )
        assertEquals(expected, viewState.dynamicInterface)
    }

    @Test
    fun whenNormalModeAndMultipleTabsAndLayoutIsGridAndNewToolbarEnabledThenVerifyDynamicInterface() {
        val tabItems = listOf(NormalTab(TabEntity("1"), true), NormalTab(TabEntity("2"), false))
        val viewState = ViewState(
            tabItems = TabItems.Loaded(tabItems),
            mode = Normal,
            layoutType = GRID,
            isDuckAIButtonVisible = true,
        )
        val expected = DynamicInterface(
            isFireButtonVisible = true,
            isNewTabButtonVisible = true,
            isDuckAIButtonVisible = true,
            isMenuButtonVisible = true,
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
            layoutMenuMode = LayoutMode.LIST,
            isBottomBarVisible = false,
        )
        assertEquals(expected, viewState.dynamicInterface)
    }

    @Test
    fun whenNormalModeAndMultipleTabsAndLayoutIsListAndNewToolbarEnabledThenVerifyDynamicInterface() {
        val tabItems = listOf(NormalTab(TabEntity("1", "http://cnn.com"), true), NormalTab(TabEntity("2"), false))
        val viewState = ViewState(
            tabItems = TabItems.Loaded(tabItems),
            mode = Normal,
            layoutType = LIST,
            isDuckAIButtonVisible = true,
        )
        val expected = DynamicInterface(
            isFireButtonVisible = true,
            isNewTabButtonVisible = true,
            isDuckAIButtonVisible = true,
            isMenuButtonVisible = true,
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
            layoutMenuMode = LayoutMode.GRID,
            isBottomBarVisible = false,
        )
        assertEquals(expected, viewState.dynamicInterface)
    }

    @Test
    fun whenSelectionModeAndNoTabsSelectedAndNewToolbarEnabledThenVerifyDynamicInterface() {
        val tabItems = listOf(
            SelectableTab(TabEntity("1", "http://cnn.com"), false),
            SelectableTab(TabEntity("2"), false),
        )
        val viewState = ViewState(
            tabItems = TabItems.Loaded(tabItems),
            mode = Selection(emptyList()),
            layoutType = null,
        )
        val expected = DynamicInterface(
            isFireButtonVisible = false,
            isNewTabButtonVisible = false,
            isDuckAIButtonVisible = false,
            isSelectAllVisible = true,
            isMenuButtonVisible = true,
            isDeselectAllVisible = false,
            isSelectionActionsDividerVisible = false,
            isShareSelectedLinksVisible = false,
            isBookmarkSelectedTabsVisible = false,
            isSelectTabsDividerVisible = false,
            isSelectTabsVisible = false,
            isCloseSelectedTabsVisible = false,
            isCloseOtherTabsVisible = false,
            isCloseAllTabsDividerVisible = false,
            isCloseAllTabsVisible = false,
            backButtonType = BackButtonType.CLOSE,
            layoutMenuMode = LayoutMode.HIDDEN,
            isBottomBarVisible = false,
        )
        assertEquals(expected, viewState.dynamicInterface)
    }

    @Test
    fun whenSelectionModeAndOneTabSelectedAndNewToolbarEnabledThenVerifyDynamicInterface() {
        val tabItems = listOf(
            SelectableTab(TabEntity("1", "http://cnn.com"), true),
            SelectableTab(TabEntity("2"), false),
        )
        val viewState = ViewState(
            tabItems = TabItems.Loaded(tabItems),
            mode = Selection(listOf("1")),
            layoutType = null,
        )
        val expected = DynamicInterface(
            isFireButtonVisible = false,
            isNewTabButtonVisible = false,
            isDuckAIButtonVisible = false,
            isMenuButtonVisible = true,
            isSelectAllVisible = true,
            isDeselectAllVisible = false,
            isSelectionActionsDividerVisible = true,
            isShareSelectedLinksVisible = true,
            isBookmarkSelectedTabsVisible = true,
            isSelectTabsDividerVisible = false,
            isSelectTabsVisible = false,
            isCloseSelectedTabsVisible = true,
            isCloseOtherTabsVisible = true,
            isCloseAllTabsDividerVisible = true,
            isCloseAllTabsVisible = false,
            backButtonType = BackButtonType.CLOSE,
            layoutMenuMode = LayoutMode.HIDDEN,
            isBottomBarVisible = false,
        )
        assertEquals(expected, viewState.dynamicInterface)
    }

    @Test
    fun whenSelectionModeAndOneNewTabPageSelectedAndNewToolbarEnabledThenVerifyDynamicInterface() {
        val tabItems = listOf(
            SelectableTab(TabEntity("1"), true),
            SelectableTab(TabEntity("2", url = "cnn.com"), false),
        )
        val viewState = ViewState(
            tabItems = TabItems.Loaded(tabItems),
            mode = Selection(listOf("1")),
            layoutType = null,
        )
        val expected = DynamicInterface(
            isFireButtonVisible = false,
            isNewTabButtonVisible = false,
            isDuckAIButtonVisible = false,
            isMenuButtonVisible = true,
            isSelectAllVisible = true,
            isDeselectAllVisible = false,
            isSelectionActionsDividerVisible = false,
            isShareSelectedLinksVisible = false,
            isBookmarkSelectedTabsVisible = false,
            isSelectTabsDividerVisible = false,
            isSelectTabsVisible = false,
            isCloseSelectedTabsVisible = true,
            isCloseOtherTabsVisible = true,
            isCloseAllTabsDividerVisible = true,
            isCloseAllTabsVisible = false,
            backButtonType = BackButtonType.CLOSE,
            layoutMenuMode = LayoutMode.HIDDEN,
            isBottomBarVisible = false,
        )
        assertEquals(expected, viewState.dynamicInterface)
    }

    @Test
    fun whenSelectionModeAndMultipleTabsSelectedAndNewToolbarEnabledThenVerifyDynamicInterface() {
        val tabItems = listOf(
            SelectableTab(TabEntity("1", "http://cnn.com"), true),
            SelectableTab(TabEntity("2"), true),
        )
        val viewState = ViewState(
            tabItems = TabItems.Loaded(tabItems),
            mode = Selection(listOf("1", "2")),
            layoutType = null,
        )
        val expected = DynamicInterface(
            isFireButtonVisible = false,
            isNewTabButtonVisible = false,
            isDuckAIButtonVisible = false,
            isMenuButtonVisible = true,
            isSelectAllVisible = false,
            isDeselectAllVisible = true,
            isSelectionActionsDividerVisible = true,
            isShareSelectedLinksVisible = true,
            isBookmarkSelectedTabsVisible = true,
            isSelectTabsDividerVisible = false,
            isSelectTabsVisible = false,
            isCloseSelectedTabsVisible = true,
            isCloseOtherTabsVisible = false,
            isCloseAllTabsDividerVisible = true,
            isCloseAllTabsVisible = false,
            backButtonType = BackButtonType.CLOSE,
            layoutMenuMode = LayoutMode.HIDDEN,
            isBottomBarVisible = false,
        )
        assertEquals(expected, viewState.dynamicInterface)
    }

    @Test
    fun whenSelectionModeAndAllTabsSelectedAndNewToolbarEnabledThenVerifyDynamicInterface() {
        val tabItems = listOf(
            SelectableTab(TabEntity("1", "http://cnn.com"), true),
            SelectableTab(TabEntity("2"), true),
        )
        val viewState = ViewState(
            tabItems = TabItems.Loaded(tabItems),
            mode = Selection(listOf("1", "2")),
            layoutType = null,
        )
        val expected = DynamicInterface(
            isFireButtonVisible = false,
            isNewTabButtonVisible = false,
            isDuckAIButtonVisible = false,
            isMenuButtonVisible = true,
            isSelectAllVisible = false,
            isDeselectAllVisible = true,
            isSelectionActionsDividerVisible = true,
            isShareSelectedLinksVisible = true,
            isBookmarkSelectedTabsVisible = true,
            isSelectTabsDividerVisible = false,
            isSelectTabsVisible = false,
            isCloseSelectedTabsVisible = true,
            isCloseOtherTabsVisible = false,
            isCloseAllTabsDividerVisible = true,
            isCloseAllTabsVisible = false,
            backButtonType = BackButtonType.CLOSE,
            layoutMenuMode = LayoutMode.HIDDEN,
            isBottomBarVisible = false,
        )
        assertEquals(expected, viewState.dynamicInterface)
    }

    @Test
    fun `when animated info panel has not been hidden then tab switcher items include animation tile and tabs`() = runTest {
        val fakeTabSwitcherDataStore = FakeTabSwitcherDataStore().apply {
            setTrackersAnimationInfoTileHidden(false)
        }

        val tab1 = TabEntity("1", position = 1)
        val tab2 = TabEntity("2", position = 2)
        tabList = listOf(tab1, tab2)

        whenever(mockWebTrackersBlockedHistory.trackerCountForLast7Days()).thenReturn(15)

        initializeMockTabEntitesData()
        initializeViewModel(fakeTabSwitcherDataStore)

        val items = testee.tabSwitcherItemsLiveData.blockingObserve() ?: listOf()

        assertEquals(3, items.size)
        assert(items.first() is TabSwitcherItem.TrackersAnimationInfoPanel)
        assert(items[1] is TabSwitcherItem.Tab)
        assert(items[2] is TabSwitcherItem.Tab)
    }

    @Test
    fun `when animated info panel has been hidden then tab switcher items contain only tabs`() = runTest {
        val fakeTabSwitcherDataStore = FakeTabSwitcherDataStore().apply {
            setTrackersAnimationInfoTileHidden(true)
        }

        val tab1 = TabEntity("1", position = 1)
        val tab2 = TabEntity("2", position = 2)
        tabList = listOf(tab1, tab2)

        initializeMockTabEntitesData()
        initializeViewModel(fakeTabSwitcherDataStore)

        val items = testee.tabSwitcherItemsLiveData.blockingObserve() ?: listOf()

        assertEquals(2, items.size)
        items.forEach { item ->
            assert(item is TabSwitcherItem.Tab)
        }
    }

    @Test
    fun `when in fire mode then tab switcher items do not include animation tile`() = runTest {
        val fakeTabSwitcherDataStore = FakeTabSwitcherDataStore().apply {
            setTrackersAnimationInfoTileHidden(false)
        }

        val fireTab1 = TabEntity("1", position = 1)
        val fireTab2 = TabEntity("2", position = 2)
        whenever(mockTabRepositoryProvider.forMode(BrowserMode.FIRE)).thenReturn(mockFireTabRepository)
        whenever(mockFireTabRepository.flowTabs).thenReturn(flowOf(listOf(fireTab1, fireTab2)))
        whenever(mockFireTabRepository.flowSelectedTab).thenReturn(flowOf(fireTab1))
        whenever(mockFireTabRepository.flowDeletableTabs).thenReturn(flowOf(emptyList()))
        whenever(mockFireTabRepository.tabSwitcherData).thenReturn(flowOf(tabSwitcherData))
        whenever(mockWebTrackersBlockedHistory.trackerCountForLast7Days()).thenReturn(15)
        currentModeFlow.value = BrowserMode.FIRE

        val testee = createViewModel(fakeTabSwitcherDataStore)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            testee.viewState.collect()
        }
        advanceUntilIdle()

        val items = testee.viewState.value.tabSwitcherItems
        assertEquals(2, items.size)
        items.forEach { item ->
            assertTrue(item is TabSwitcherItem.Tab)
        }
    }

    @Test
    fun `when animated info panel positive button clicked then animated info panel is hidden`() = runTest {
        val tab1 = TabEntity("1", position = 1)
        val tab2 = TabEntity("2", position = 2)
        tabList = listOf(tab1, tab2)

        initializeMockTabEntitesData()
        initializeViewModel(FakeTabSwitcherDataStore())

        testee.onTrackerAnimationTilePositiveButtonClicked()

        val items = testee.tabSwitcherItemsLiveData.blockingObserve() ?: listOf()

        assertFalse(items.first() is TabSwitcherItem.TrackersAnimationInfoPanel)
    }

    @Test
    fun `when animated info panel negative button clicked then animated info panel is still visible`() = runTest {
        initializeViewModel(FakeTabSwitcherDataStore())

        val tab1 = TabEntity("1", position = 1)
        val tab2 = TabEntity("2", position = 2)
        tabList = listOf(tab1, tab2)

        testee.onTrackerAnimationTileNegativeButtonClicked()

        val items = testee.tabSwitcherItemsLiveData.blockingObserve() ?: listOf()

        assertTrue(items.first() is TabSwitcherItem.TrackersAnimationInfoPanel)
    }

    @Test
    fun `when animated info panel visible then impressions pixel fired`() = runTest {
        whenever(mockWebTrackersBlockedHistory.trackerCountForLast7Days()).thenReturn(15)
        initializeViewModel(FakeTabSwitcherDataStore())

        testee.onTrackerAnimationInfoPanelVisible()

        verify(mockTrackersAnimationInfoPanelPixels).fireInfoPanelImpression()
    }

    @Test
    fun `when animated info panel clicked then tapped pixel fired`() = runTest {
        whenever(mockWebTrackersBlockedHistory.trackerCountForLast7Days()).thenReturn(15)

        initializeViewModel()

        testee.onTrackerAnimationInfoPanelClicked()

        verify(mockTrackersAnimationInfoPanelPixels).fireInfoPanelTapped()
    }

    @Test
    fun `when animated info panel positive button clicked then dismiss pixel fired`() = runTest {
        whenever(mockWebTrackersBlockedHistory.trackerCountForLast7Days()).thenReturn(15)
        initializeViewModel()

        testee.onTrackerAnimationTilePositiveButtonClicked()

        verify(mockTrackersAnimationInfoPanelPixels).fireInfoPanelDismissed()
    }

    @Test
    fun whenNormalModeAndSplitOmnibarEnabledThenMenuButtonHiddenAndBottomBarVisible() {
        val tabItems = listOf(NormalTab(TabEntity("1"), true), NormalTab(TabEntity("2"), false))
        val viewState = ViewState(
            tabItems = TabItems.Loaded(tabItems),
            mode = Normal,
            layoutType = null,
            isDuckAIButtonVisible = true,
            isSplitOmnibarEnabled = true,
        )
        val expected = DynamicInterface(
            isFireButtonVisible = false,
            isNewTabButtonVisible = false,
            isDuckAIButtonVisible = true,
            isMenuButtonVisible = false,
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
            layoutMenuMode = LayoutMode.HIDDEN,
            isBottomBarVisible = true,
        )
        assertEquals(expected, viewState.dynamicInterface)
    }

    @Test
    fun whenNormalModeAndSplitOmnibarEnabledAndDuckAIDisabledThenMenuButtonHiddenAndBottomBarVisible() {
        val tabItems = listOf(NormalTab(TabEntity("1"), true), NormalTab(TabEntity("2"), false))
        val viewState = ViewState(
            tabItems = TabItems.Loaded(tabItems),
            mode = Normal,
            layoutType = null,
            isDuckAIButtonVisible = false,
            isSplitOmnibarEnabled = true,
        )
        val expected = DynamicInterface(
            isFireButtonVisible = false,
            isNewTabButtonVisible = false,
            isDuckAIButtonVisible = false,
            isMenuButtonVisible = false,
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
            layoutMenuMode = LayoutMode.HIDDEN,
            isBottomBarVisible = true,
        )
        assertEquals(expected, viewState.dynamicInterface)
    }

    @Test
    fun whenSelectionModeAndSplitOmnibarEnabledThenMenuButtonVisibleAndBottomBarHidden() {
        val tabItems = listOf(
            SelectableTab(TabEntity("1", "http://cnn.com"), true),
            SelectableTab(TabEntity("2"), false),
        )
        val viewState = ViewState(
            tabItems = TabItems.Loaded(tabItems),
            mode = Selection(listOf("1")),
            layoutType = null,
            isDuckAIButtonVisible = false,
            isSplitOmnibarEnabled = true,
        )
        val expected = DynamicInterface(
            isFireButtonVisible = false,
            isNewTabButtonVisible = false,
            isDuckAIButtonVisible = false,
            isMenuButtonVisible = true,
            isSelectAllVisible = true,
            isDeselectAllVisible = false,
            isSelectionActionsDividerVisible = true,
            isShareSelectedLinksVisible = true,
            isBookmarkSelectedTabsVisible = true,
            isSelectTabsDividerVisible = false,
            isSelectTabsVisible = false,
            isCloseSelectedTabsVisible = true,
            isCloseOtherTabsVisible = true,
            isCloseAllTabsDividerVisible = true,
            isCloseAllTabsVisible = false,
            backButtonType = BackButtonType.CLOSE,
            layoutMenuMode = LayoutMode.HIDDEN,
            isBottomBarVisible = false,
        )
        assertEquals(expected, viewState.dynamicInterface)
    }

    @Test
    fun whenSelectionModeAndSplitOmnibarEnabledAndNoTabsSelectedThenMenuButtonVisibleAndBottomBarHidden() {
        val tabItems = listOf(
            SelectableTab(TabEntity("1", "http://cnn.com"), false),
            SelectableTab(TabEntity("2"), false),
        )
        val viewState = ViewState(
            tabItems = TabItems.Loaded(tabItems),
            mode = Selection(emptyList()),
            layoutType = null,
            isDuckAIButtonVisible = false,
            isSplitOmnibarEnabled = true,
        )
        val expected = DynamicInterface(
            isFireButtonVisible = false,
            isNewTabButtonVisible = false,
            isDuckAIButtonVisible = false,
            isMenuButtonVisible = true,
            isSelectAllVisible = true,
            isDeselectAllVisible = false,
            isSelectionActionsDividerVisible = false,
            isShareSelectedLinksVisible = false,
            isBookmarkSelectedTabsVisible = false,
            isSelectTabsDividerVisible = false,
            isSelectTabsVisible = false,
            isCloseSelectedTabsVisible = false,
            isCloseOtherTabsVisible = false,
            isCloseAllTabsDividerVisible = false,
            isCloseAllTabsVisible = false,
            backButtonType = BackButtonType.CLOSE,
            layoutMenuMode = LayoutMode.HIDDEN,
            isBottomBarVisible = false,
        )
        assertEquals(expected, viewState.dynamicInterface)
    }

    @Test
    fun whenSelectionModeAndSplitOmnibarEnabledAndAllTabsSelectedThenMenuButtonVisibleAndBottomBarHidden() {
        val tabItems = listOf(
            SelectableTab(TabEntity("1", "http://cnn.com"), true),
            SelectableTab(TabEntity("2"), true),
        )
        val viewState = ViewState(
            tabItems = TabItems.Loaded(tabItems),
            mode = Selection(listOf("1", "2")),
            layoutType = null,
            isDuckAIButtonVisible = false,
            isSplitOmnibarEnabled = true,
        )
        val expected = DynamicInterface(
            isFireButtonVisible = false,
            isNewTabButtonVisible = false,
            isDuckAIButtonVisible = false,
            isMenuButtonVisible = true,
            isSelectAllVisible = false,
            isDeselectAllVisible = true,
            isSelectionActionsDividerVisible = true,
            isShareSelectedLinksVisible = true,
            isBookmarkSelectedTabsVisible = true,
            isSelectTabsDividerVisible = false,
            isSelectTabsVisible = false,
            isCloseSelectedTabsVisible = true,
            isCloseOtherTabsVisible = false,
            isCloseAllTabsDividerVisible = true,
            isCloseAllTabsVisible = false,
            backButtonType = BackButtonType.CLOSE,
            layoutMenuMode = LayoutMode.HIDDEN,
            isBottomBarVisible = false,
        )
        assertEquals(expected, viewState.dynamicInterface)
    }

    // Tests for ViewState.isSplitOmnibarEnabled based on OmnibarFeatureRepository

    @Test
    fun whenOmnibarFeatureRepositoryHasSplitOmnibarDisabledThenViewStateReflectsIt() = runTest {
        whenever(mockOmnibarFeatureRepository.omnibarType).thenReturn(OmnibarType.SINGLE_TOP)

        initializeViewModel()

        assertFalse(testee.viewState.value.isSplitOmnibarEnabled)
    }

    @Test
    fun whenOmnibarFeatureRepositoryHasSplitOmnibarEnabledThenViewStateReflectsIt() = runTest {
        whenever(mockOmnibarFeatureRepository.omnibarType).thenReturn(OmnibarType.SPLIT)

        initializeViewModel()

        assertTrue(testee.viewState.value.isSplitOmnibarEnabled)
    }

    @Test
    fun whenSplitOmnibarDisabledThenDynamicInterfaceShowsMenuButtonAndHidesBottomBar() = runTest {
        whenever(mockOmnibarFeatureRepository.omnibarType).thenReturn(OmnibarType.SINGLE_TOP)

        initializeViewModel()

        val viewState = testee.viewState.value
        assertTrue(viewState.dynamicInterface.isMenuButtonVisible)
        assertFalse(viewState.dynamicInterface.isBottomBarVisible)
        assertTrue(viewState.dynamicInterface.isFireButtonVisible)
        assertTrue(viewState.dynamicInterface.isNewTabButtonVisible)
    }

    @Test
    fun whenSplitOmnibarEnabledThenDynamicInterfaceHidesMenuButtonAndShowsBottomBar() = runTest {
        whenever(mockOmnibarFeatureRepository.omnibarType).thenReturn(OmnibarType.SPLIT)

        initializeViewModel()

        val viewState = testee.viewState.value
        assertFalse(viewState.dynamicInterface.isMenuButtonVisible)
        assertTrue(viewState.dynamicInterface.isBottomBarVisible)
        assertFalse(viewState.dynamicInterface.isFireButtonVisible)
        assertFalse(viewState.dynamicInterface.isNewTabButtonVisible)
    }

    @Test
    fun `when tab has duck ai url then item is DuckAiTab`() = runTest {
        val duckAiUrl = "https://duck.ai/chat"
        tabList = listOf(TabEntity("duckai1", url = duckAiUrl, position = 1))
        whenever(duckChatMock.isDuckChatUrl(any())).thenReturn(true)
        initializeMockTabEntitesData()
        initializeViewModel()

        val items = testee.tabSwitcherItemsLiveData.blockingObserve() ?: listOf()

        assertTrue("Expected DuckAiTab but got: $items", items.any { it is DuckAiTab })
    }

    @Test
    fun `when tab has regular url then item is NormalTab`() = runTest {
        val url = "https://example.com"
        tabList = listOf(TabEntity("tab1", url = url, position = 1))
        whenever(duckChatMock.isDuckChatUrl(any())).thenReturn(false)
        initializeMockTabEntitesData()
        initializeViewModel()

        val items = testee.tabSwitcherItemsLiveData.blockingObserve() ?: listOf()

        assertTrue(items.any { it is NormalTab })
        assertTrue(items.none { it is DuckAiTab })
    }

    @Test
    fun `when tab has null url then item is NormalTab`() = runTest {
        tabList = listOf(TabEntity("tab2", url = null, position = 1))
        initializeMockTabEntitesData()
        initializeViewModel()

        val items = testee.tabSwitcherItemsLiveData.blockingObserve() ?: listOf()

        assertTrue(items.any { it is NormalTab })
        assertTrue(items.none { it is DuckAiTab })
    }

    @Test
    fun `when fire mode available and current mode is fire then tab switcher items resolve from fire repo`() = runTest {
        val fireTabList = listOf(TabEntity("fire-1", url = "https://fire.example", position = 1))
        whenever(mockTabRepositoryProvider.forMode(BrowserMode.FIRE)).thenReturn(mockFireTabRepository)
        whenever(mockFireTabRepository.flowTabs).thenReturn(flowOf(fireTabList))
        whenever(mockFireTabRepository.flowSelectedTab).thenReturn(flowOf(fireTabList.first()))
        whenever(mockFireTabRepository.flowDeletableTabs).thenReturn(flowOf(emptyList()))
        whenever(mockFireTabRepository.tabSwitcherData).thenReturn(flowOf(tabSwitcherData))

        currentModeFlow.value = BrowserMode.FIRE
        advanceUntilIdle()

        val items = testee.tabSwitcherItemsLiveData.blockingObserve() ?: listOf()

        assertTrue(items.any { it is NormalTab && it.tabEntity.tabId == "fire-1" })
        verify(mockTabRepositoryProvider, atLeastOnce()).forMode(BrowserMode.FIRE)
    }

    @Test
    fun `when fire mode and no fire tabs then showFireTabsEmptyState is true`() = runTest {
        whenever(mockTabRepositoryProvider.forMode(BrowserMode.FIRE)).thenReturn(mockFireTabRepository)
        whenever(mockFireTabRepository.flowTabs).thenReturn(flowOf(emptyList()))
        whenever(mockFireTabRepository.flowSelectedTab).thenReturn(flowOf<TabEntity?>(null))
        whenever(mockFireTabRepository.flowDeletableTabs).thenReturn(flowOf(emptyList()))
        whenever(mockFireTabRepository.tabSwitcherData).thenReturn(flowOf(tabSwitcherData))

        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            testee.viewState.collect()
        }
        currentModeFlow.value = BrowserMode.FIRE
        advanceUntilIdle()

        assertTrue(testee.viewState.value.showFireTabsEmptyState)
    }

    @Test
    fun `when fire mode and fire tabs present then showFireTabsEmptyState is false`() = runTest {
        val fireTabList = listOf(TabEntity("fire-1", url = "https://fire.example", position = 1))
        whenever(mockTabRepositoryProvider.forMode(BrowserMode.FIRE)).thenReturn(mockFireTabRepository)
        whenever(mockFireTabRepository.flowTabs).thenReturn(flowOf(fireTabList))
        whenever(mockFireTabRepository.flowSelectedTab).thenReturn(flowOf(fireTabList.first()))
        whenever(mockFireTabRepository.flowDeletableTabs).thenReturn(flowOf(emptyList()))
        whenever(mockFireTabRepository.tabSwitcherData).thenReturn(flowOf(tabSwitcherData))

        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            testee.viewState.collect()
        }
        currentModeFlow.value = BrowserMode.FIRE
        advanceUntilIdle()

        assertFalse(testee.viewState.value.showFireTabsEmptyState)
    }

    @Test
    fun `when regular mode then showFireTabsEmptyState is false`() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            testee.viewState.collect()
        }
        advanceUntilIdle()

        assertFalse(testee.viewState.value.showFireTabsEmptyState)
    }

    @Test
    fun `when closing the last fire tab then shows undo`() = runTest {
        val fireTab = TabEntity("fire-1", url = "https://fire.example", position = 1)
        whenever(mockTabRepositoryProvider.forMode(BrowserMode.FIRE)).thenReturn(mockFireTabRepository)
        whenever(mockFireTabRepository.flowTabs).thenReturn(flowOf(listOf(fireTab)))
        whenever(mockFireTabRepository.flowSelectedTab).thenReturn(flowOf(fireTab))
        whenever(mockFireTabRepository.flowDeletableTabs).thenReturn(flowOf(emptyList()))
        whenever(mockFireTabRepository.tabSwitcherData).thenReturn(flowOf(tabSwitcherData))

        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            testee.viewState.collect()
        }
        currentModeFlow.value = BrowserMode.FIRE
        advanceUntilIdle()

        val tab = testee.tabs.first { it.id == "fire-1" }
        testee.onTabCloseInNormalModeRequested(tab)
        advanceUntilIdle()

        verify(mockFireTabRepository).markDeletable(fireTab)
        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        assertEquals(Command.ShowUndoDeleteTabsMessage(listOf("fire-1")), commandCaptor.lastValue)
    }

    @Test
    fun `when closing all fire tabs then shows undo`() = runTest {
        val fireTabs = listOf(
            TabEntity("fire-1", url = "https://fire.example/1", position = 1),
            TabEntity("fire-2", url = "https://fire.example/2", position = 2),
        )
        whenever(mockTabRepositoryProvider.forMode(BrowserMode.FIRE)).thenReturn(mockFireTabRepository)
        whenever(mockFireTabRepository.flowTabs).thenReturn(flowOf(fireTabs))
        whenever(mockFireTabRepository.flowSelectedTab).thenReturn(flowOf(fireTabs.first()))
        whenever(mockFireTabRepository.flowDeletableTabs).thenReturn(flowOf(emptyList()))
        whenever(mockFireTabRepository.tabSwitcherData).thenReturn(flowOf(tabSwitcherData))

        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            testee.viewState.collect()
        }
        currentModeFlow.value = BrowserMode.FIRE
        advanceUntilIdle()

        testee.onCloseAllTabsConfirmed()
        advanceUntilIdle()

        verify(mockFireTabRepository).markDeletable(fireTabs.map { it.tabId })
        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        assertEquals(Command.ShowUndoDeleteTabsMessage(fireTabs.map { it.tabId }), commandCaptor.lastValue)
    }

    @Test
    fun `when undo snackbar dismissed in regular mode then tabs are deleted`() = runTest {
        testee.onUndoDeleteSnackbarDismissed(listOf("1"))
        advanceUntilIdle()

        verify(mockTabRepository).deleteTabs(listOf("1"))
    }

    @Test
    fun `when deletable tabs purged in fire mode then delegates to fire repo`() = runTest {
        whenever(mockTabRepositoryProvider.forMode(BrowserMode.FIRE)).thenReturn(mockFireTabRepository)
        whenever(mockFireTabRepository.flowTabs).thenReturn(flowOf(emptyList()))
        whenever(mockFireTabRepository.flowSelectedTab).thenReturn(flowOf<TabEntity?>(null))
        whenever(mockFireTabRepository.flowDeletableTabs).thenReturn(flowOf(emptyList()))
        whenever(mockFireTabRepository.tabSwitcherData).thenReturn(flowOf(tabSwitcherData))

        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            testee.viewState.collect()
        }
        currentModeFlow.value = BrowserMode.FIRE
        advanceUntilIdle()

        testee.purgeDeletableTabs()
        advanceUntilIdle()

        verify(mockFireTabRepository).purgeDeletableTabs()
    }

    @Test
    fun `when deletable tabs purged in regular mode then delegates to regular repo`() = runTest {
        testee.purgeDeletableTabs()
        advanceUntilIdle()

        verify(mockTabRepository).purgeDeletableTabs()
    }

    @Test
    fun `when fire mode unavailable then disabled viewmodel ignores state holder and only resolves regular repo`() = runTest {
        // Use isolated mocks so the @Before viewmodel (which subscribed to currentModeFlow) does not interfere.
        val isolatedProvider = mock<BrowserModeDataProvider<TabRepository>>()
        val isolatedStateHolder = mock<BrowserModeStateHolder>()
        val isolatedAvailability = mock<FireModeAvailability>()
        val isolatedStateFlow = MutableStateFlow(BrowserMode.REGULAR)
        whenever(isolatedAvailability.isAvailable()).thenReturn(false)
        whenever(isolatedStateHolder.currentMode).thenReturn(isolatedStateFlow)
        whenever(isolatedProvider.forMode(BrowserMode.REGULAR)).thenReturn(mockTabRepository)

        val isolatedViewModel = TabSwitcherViewModel(
            isolatedProvider,
            isolatedStateHolder,
            isolatedAvailability,
            coroutinesTestRule.testDispatcherProvider,
            mockPixel,
            swipingTabsFeatureProvider,
            duckChatMock,
            duckAiFeatureState = duckAiFeatureStateMock,
            mockWebTrackersBlockedHistory,
            mockTabSwitcherPrefsDataStore,
            faviconManager,
            savedSitesRepository,
            mockTrackersAnimationInfoPanelPixels,
            mockOmnibarFeatureRepository,
            mockTabTitleResolver,
            mockDuckAiSessionCallback,
            coroutinesTestRule.testScope,
            fireTabsPromos,
            remoteMessageModel,
            tabManagerFeatureFlags,
            newTabTransitionConfigProvider,
            inactiveTabs,
            regularTabRepository,
        )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            isolatedViewModel.viewState.collect()
        }

        isolatedStateFlow.value = BrowserMode.FIRE
        advanceUntilIdle()

        verify(isolatedProvider, never()).forMode(BrowserMode.FIRE)
    }

    @Test
    fun `when fire mode available then isBrowserModeToggleVisible is true`() = runTest {
        // @Before sets isAvailable() = true
        assertTrue(testee.viewState.value.isBrowserModeToggleVisible)
    }

    @Test
    fun `when fire mode unavailable then isBrowserModeToggleVisible is false`() = runTest {
        val isolatedAvailability: FireModeAvailability = mock()
        whenever(isolatedAvailability.isAvailable()).thenReturn(false)
        val isolatedStateHolder: BrowserModeStateHolder = mock()
        whenever(isolatedStateHolder.currentMode).thenReturn(MutableStateFlow(BrowserMode.REGULAR))
        val isolatedProvider = mock<BrowserModeDataProvider<TabRepository>>()
        whenever(isolatedProvider.forMode(BrowserMode.REGULAR)).thenReturn(mockTabRepository)

        val isolatedViewModel = TabSwitcherViewModel(
            isolatedProvider,
            isolatedStateHolder,
            isolatedAvailability,
            coroutinesTestRule.testDispatcherProvider,
            mockPixel,
            swipingTabsFeatureProvider,
            duckChatMock,
            duckAiFeatureState = duckAiFeatureStateMock,
            mockWebTrackersBlockedHistory,
            mockTabSwitcherPrefsDataStore,
            faviconManager,
            savedSitesRepository,
            mockTrackersAnimationInfoPanelPixels,
            mockOmnibarFeatureRepository,
            mockTabTitleResolver,
            mockDuckAiSessionCallback,
            coroutinesTestRule.testScope,
            fireTabsPromos,
            remoteMessageModel,
            tabManagerFeatureFlags,
            newTabTransitionConfigProvider,
            inactiveTabs,
            regularTabRepository,
        )

        assertFalse(isolatedViewModel.viewState.value.isBrowserModeToggleVisible)
    }

    @Test
    fun `when onBrowserModeToggled to fire then switches mode on state holder`() = runTest {
        whenever(mockTabRepositoryProvider.forMode(BrowserMode.FIRE)).thenReturn(mockFireTabRepository)

        testee.onBrowserModeToggled(BrowserMode.FIRE, BrowserModeSwitchSource.TAB_SWITCHER_TOGGLE)

        verify(mockBrowserModeStateHolder).switchTo(BrowserMode.FIRE)
        verify(mockPixel).fire(
            AppPixelName.BROWSER_MODE_SWITCHED,
            mapOf(Pixel.PixelParameter.BROWSER_MODE to "fire", Pixel.PixelParameter.SOURCE to "tab_switcher_toggle"),
        )
    }

    @Test
    fun `when onBrowserModeToggled then purges deletable tabs on leaving repo`() = runTest {
        whenever(mockTabRepositoryProvider.forMode(BrowserMode.FIRE)).thenReturn(mockFireTabRepository)

        testee.onBrowserModeToggled(BrowserMode.FIRE, BrowserModeSwitchSource.TAB_SWITCHER_TOGGLE)
        advanceUntilIdle()

        verify(mockTabRepository).purgeDeletableTabs()
        verify(mockFireTabRepository, never()).purgeDeletableTabs()
    }

    @Test
    fun `when onBrowserModeToggled to current mode then does not call switchTo`() = runTest {
        // currentModeFlow starts at REGULAR
        testee.onBrowserModeToggled(BrowserMode.REGULAR, BrowserModeSwitchSource.TAB_SWITCHER_TOGGLE)

        verify(mockBrowserModeStateHolder, never()).switchTo(any())
        verify(mockPixel, never()).fire(eq(AppPixelName.BROWSER_MODE_SWITCHED), any(), any(), any())
    }

    @Test
    fun `when onBrowserModeToggled to current mode then does not purge`() = runTest {
        testee.onBrowserModeToggled(BrowserMode.REGULAR, BrowserModeSwitchSource.TAB_SWITCHER_TOGGLE)
        advanceUntilIdle()

        verify(mockTabRepository, never()).purgeDeletableTabs()
    }

    @Test
    fun `when fire mode unavailable then onBrowserModeToggled is no-op`() = runTest {
        val isolatedAvailability: FireModeAvailability = mock()
        whenever(isolatedAvailability.isAvailable()).thenReturn(false)
        val isolatedStateHolder: BrowserModeStateHolder = mock()
        whenever(isolatedStateHolder.currentMode).thenReturn(MutableStateFlow(BrowserMode.REGULAR))
        val isolatedProvider = mock<BrowserModeDataProvider<TabRepository>>()
        whenever(isolatedProvider.forMode(BrowserMode.REGULAR)).thenReturn(mockTabRepository)

        val isolatedViewModel = TabSwitcherViewModel(
            isolatedProvider,
            isolatedStateHolder,
            isolatedAvailability,
            coroutinesTestRule.testDispatcherProvider,
            mockPixel,
            swipingTabsFeatureProvider,
            duckChatMock,
            duckAiFeatureState = duckAiFeatureStateMock,
            mockWebTrackersBlockedHistory,
            mockTabSwitcherPrefsDataStore,
            faviconManager,
            savedSitesRepository,
            mockTrackersAnimationInfoPanelPixels,
            mockOmnibarFeatureRepository,
            mockTabTitleResolver,
            mockDuckAiSessionCallback,
            coroutinesTestRule.testScope,
            fireTabsPromos,
            remoteMessageModel,
            tabManagerFeatureFlags,
            newTabTransitionConfigProvider,
            inactiveTabs,
            regularTabRepository,
        )

        isolatedViewModel.onBrowserModeToggled(BrowserMode.FIRE, BrowserModeSwitchSource.TAB_SWITCHER_TOGGLE)

        verify(isolatedStateHolder, never()).switchTo(any())
    }

    @Test
    fun `regularTabCount reflects regular repo tab count`() = runTest {
        // @Before wires mockTabRepository.flowTabs to flowOf(tabList) and forMode(REGULAR) -> mockTabRepository
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            testee.viewState.collect()
        }
        advanceUntilIdle()

        assertEquals(tabList.size, testee.viewState.value.regularTabCount)
    }

    @Test
    fun whenFireTabsMessageActiveAndCanShowPromoThenVisibleAndShownPixelAndMarkedShown() = runTest {
        whenever(remoteMessageModel.getActiveMessage()).thenReturn(fireTabsRemoteMessage())
        whenever(fireTabsPromos.canShowTabSwitcherPromo()).thenReturn(true)

        val testee = createViewModel()

        testee.viewState.test {
            assertTrue(expectMostRecentItem().isFireTabsPromoVisible)
        }
        verify(fireTabsPromos).onTabSwitcherPromoShown()
        verify(mockPixel).fire(AppPixelName.FIRE_TABS_PROMO_TAB_SWITCHER_SHOWN)
    }

    @Test
    fun whenNoActiveMessageThenFireTabsPromoNotVisible() = runTest {
        whenever(remoteMessageModel.getActiveMessage()).thenReturn(null)
        whenever(fireTabsPromos.canShowTabSwitcherPromo()).thenReturn(true)

        val testee = createViewModel()

        testee.viewState.test {
            assertFalse(expectMostRecentItem().isFireTabsPromoVisible)
        }
        verify(fireTabsPromos, never()).onTabSwitcherPromoShown()
    }

    @Test
    fun whenActiveMessageHasNonFireTabsPlaceholderThenFireTabsPromoNotVisible() = runTest {
        val nonFireTabsMessage = RemoteMessage(
            id = "other-promo",
            content = Content.BigTwoActions(
                titleText = "",
                descriptionText = "",
                placeholder = Content.Placeholder.ANNOUNCE,
                primaryActionText = "",
                primaryAction = Action.Dismiss,
                secondaryActionText = "",
                secondaryAction = Action.Dismiss,
            ),
            matchingRules = emptyList(),
            exclusionRules = emptyList(),
            surfaces = emptyList(),
        )
        whenever(remoteMessageModel.getActiveMessage()).thenReturn(nonFireTabsMessage)
        whenever(fireTabsPromos.canShowTabSwitcherPromo()).thenReturn(true)

        val testee = createViewModel()

        testee.viewState.test {
            assertFalse(expectMostRecentItem().isFireTabsPromoVisible)
        }
        verify(fireTabsPromos, never()).onTabSwitcherPromoShown()
    }

    @Test
    fun whenFireTabsMessageActiveButPromoAlreadyDismissedThenNotVisible() = runTest {
        whenever(remoteMessageModel.getActiveMessage()).thenReturn(fireTabsRemoteMessage())
        whenever(fireTabsPromos.canShowTabSwitcherPromo()).thenReturn(false)

        val testee = createViewModel()

        testee.viewState.test {
            assertFalse(expectMostRecentItem().isFireTabsPromoVisible)
        }
        verify(fireTabsPromos, never()).onTabSwitcherPromoShown()
    }

    @Test
    fun whenFireTabsMessageActiveButInFireModeThenNotVisible() = runTest {
        whenever(mockTabRepositoryProvider.forMode(BrowserMode.FIRE)).thenReturn(mockFireTabRepository)
        whenever(mockFireTabRepository.flowTabs).thenReturn(flowOf(emptyList()))
        whenever(mockFireTabRepository.flowSelectedTab).thenReturn(flowOf<TabEntity?>(null))
        whenever(mockFireTabRepository.flowDeletableTabs).thenReturn(flowOf(emptyList()))
        whenever(mockFireTabRepository.tabSwitcherData).thenReturn(flowOf(tabSwitcherData))
        whenever(remoteMessageModel.getActiveMessage()).thenReturn(fireTabsRemoteMessage())
        whenever(fireTabsPromos.canShowTabSwitcherPromo()).thenReturn(true)
        currentModeFlow.value = BrowserMode.FIRE

        val testee = createViewModel()
        advanceUntilIdle()

        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            testee.viewState.collect()
        }
        advanceUntilIdle()

        assertFalse(testee.viewState.value.isFireTabsPromoVisible)
        verify(fireTabsPromos, never()).onTabSwitcherPromoShown()
    }

    @Test
    fun whenFireTabsPromoDismissedThenHiddenAndPixelFired() = runTest {
        whenever(remoteMessageModel.getActiveMessage()).thenReturn(fireTabsRemoteMessage())
        whenever(fireTabsPromos.canShowTabSwitcherPromo()).thenReturn(true)

        val testee = createViewModel()
        advanceUntilIdle() // ensure init coroutine sets isFireTabsPromoVisible = true
        testee.onFireTabsPromoDismissed()

        testee.viewState.test {
            assertFalse(expectMostRecentItem().isFireTabsPromoVisible)
        }
        verify(mockPixel).fire(AppPixelName.FIRE_TABS_PROMO_TAB_SWITCHER_DISMISSED)
    }

    @Test
    fun whenBrowserModeToggledThenFireTabsPromoBannerDismissed() = runTest {
        whenever(remoteMessageModel.getActiveMessage()).thenReturn(fireTabsRemoteMessage())
        whenever(fireTabsPromos.canShowTabSwitcherPromo()).thenReturn(true)

        val testee = createViewModel()
        advanceUntilIdle() // init sets isFireTabsPromoVisible = true

        testee.onBrowserModeToggled(BrowserMode.FIRE, BrowserModeSwitchSource.TAB_SWITCHER_TOGGLE)

        // The ViewModel survives the toggle-triggered recreate, so the banner must be dismissed here,
        // otherwise it reappears when the user returns to regular mode.
        testee.viewState.test {
            assertFalse(expectMostRecentItem().isFireTabsPromoVisible)
        }
    }

    @Test
    fun whenModeToggledBeforePromoEligibilityResolvesThenBannerNotShown() = runTest {
        whenever(remoteMessageModel.getActiveMessage()).thenReturn(fireTabsRemoteMessage())
        // Suspend the eligibility read so we can toggle modes while it is still in flight.
        val eligibility = CompletableDeferred<Boolean>()
        whenever(fireTabsPromos.canShowTabSwitcherPromo()).doSuspendableAnswer { eligibility.await() }

        val testee = createViewModel() // init starts the eligibility read and suspends on it
        testee.onBrowserModeToggled(BrowserMode.FIRE, BrowserModeSwitchSource.TAB_SWITCHER_TOGGLE) // user dismisses the banner before it resolves
        eligibility.complete(true) // resolves true, but the promo was already handled by the toggle
        advanceUntilIdle()

        testee.viewState.test {
            assertFalse(expectMostRecentItem().isFireTabsPromoVisible)
        }
        verify(fireTabsPromos, never()).onTabSwitcherPromoShown()
    }

    @Test
    fun whenRichDuckAiCardFlagDisabledThenDuckAiTabIsNotRichCard() = runTest {
        val items = loadItemsWithDuckAiTab()

        assertFalse(items.filterIsInstance<DuckAiTab>().single().isRichDuckAiCard)
    }

    @Test
    fun whenRichDuckAiCardFlagEnabledInGridThenDuckAiTabIsRichCard() = runTest {
        tabManagerFeatureFlags.richDuckAiGridTabItem().setRawStoredState(State(enable = true))

        val items = loadItemsWithDuckAiTab()

        assertTrue(items.filterIsInstance<DuckAiTab>().single().isRichDuckAiCard)
        assertFalse(items.filterIsInstance<NormalTab>().single().isRichDuckAiCard)
    }

    @Test
    fun whenRichDuckAiCardFlagEnabledInSelectionModeThenOnlySelectableDuckAiTabIsRichCard() = runTest {
        tabManagerFeatureFlags.richDuckAiGridTabItem().setRawStoredState(State(enable = true))

        val items = loadItemsWithDuckAiTab(selectionMode = true).filterIsInstance<SelectableTab>()

        val duckAiTab = items.single { it.id == DUCK_AI_TAB_ID }
        assertTrue(duckAiTab.isDuckAi)
        assertTrue(duckAiTab.isRichDuckAiCard)
        assertFalse(items.single { it.id == "web" }.isRichDuckAiCard)
    }

    @Test
    fun whenRichDuckAiCardFlagDisabledInSelectionModeThenSelectableDuckAiTabIsNotRichCard() = runTest {
        val items = loadItemsWithDuckAiTab(selectionMode = true).filterIsInstance<SelectableTab>()

        val duckAiTab = items.single { it.id == DUCK_AI_TAB_ID }
        assertTrue(duckAiTab.isDuckAi)
        assertFalse(duckAiTab.isRichDuckAiCard)
    }

    @Test
    fun whenRichDuckAiCardFlagEnabledInListLayoutThenDuckAiTabIsNotRichCard() = runTest {
        tabManagerFeatureFlags.richDuckAiGridTabItem().setRawStoredState(State(enable = true))
        whenever(mockTabRepository.tabSwitcherData).thenReturn(flowOf(TabSwitcherData(NEW, LIST)))

        val items = loadItemsWithDuckAiTab()

        assertFalse(items.filterIsInstance<DuckAiTab>().single().isRichDuckAiCard)
    }

    private suspend fun TestScope.loadItemsWithDuckAiTab(selectionMode: Boolean = false): List<TabSwitcherItem> {
        tabList = listOf(
            TabEntity("web", url = "https://example.com", position = 0),
            TabEntity(DUCK_AI_TAB_ID, url = DUCK_AI_URL, position = 1),
        )
        whenever(duckChatMock.isDuckChatUrl(any())).thenAnswer { it.getArgument<Uri>(0).toString() == DUCK_AI_URL }
        initializeMockTabEntitesData()
        val dataStore = FakeTabSwitcherDataStore().apply { setTrackersAnimationInfoTileHidden(true) }
        val testee = createViewModel(dataStore)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            testee.viewState.collect()
        }
        if (selectionMode) testee.onSelectionModeRequested()
        advanceUntilIdle()
        return testee.viewState.value.tabSwitcherItems
    }

    private class FakeTabSwitcherDataStore : TabSwitcherDataStore {

        private val animationTileDismissedFlow = MutableStateFlow(false)

        override val data: Flow<TabSwitcherData>
            get() = flowOf(TabSwitcherData(NEW, GRID))

        override suspend fun setUserState(userState: UserState) {}

        override suspend fun setTabLayoutType(layoutType: LayoutType) {}

        override fun isTrackersAnimationInfoTileHidden(): Flow<Boolean> = animationTileDismissedFlow

        override suspend fun setTrackersAnimationInfoTileHidden(isHidden: Boolean) {
            animationTileDismissedFlow.value = isHidden
        }

        override fun isLastAccessBackfillDone(): Flow<Boolean> = flowOf(false)

        override suspend fun setLastAccessBackfillDone(isDone: Boolean) {}
    }

    private fun TestScope.prepareSelectionMode() {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            testee.viewState.collect()
        }
    }

    private fun TestScope.givenTabLongPressMenuEnabled(enabled: Boolean) {
        tabManagerFeatureFlags.tabLongPressMenu().setRawStoredState(State(enable = enabled))
        initializeViewModel()
        prepareSelectionMode()
    }

    private class FakeUserBrowserProperties : UserBrowserProperties {

        private var daysSinceInstall: Long = 0

        fun setDaysSinceInstalled(days: Long) {
            daysSinceInstall = days
        }

        override fun appTheme(): DuckDuckGoTheme {
            TODO("Not yet implemented")
        }

        override suspend fun bookmarks(): Long {
            TODO("Not yet implemented")
        }

        override suspend fun favorites(): Long {
            TODO("Not yet implemented")
        }

        override fun daysSinceInstalled(): Long = daysSinceInstall

        override suspend fun daysUsedSince(since: Date): Long {
            TODO("Not yet implemented")
        }

        override fun defaultBrowser(): Boolean {
            TODO("Not yet implemented")
        }

        override suspend fun wasEverDefaultBrowser(): Boolean {
            TODO("Not yet implemented")
        }

        override fun emailEnabled(): Boolean {
            TODO("Not yet implemented")
        }

        override fun searchCount(): Long {
            TODO("Not yet implemented")
        }

        override fun widgetAdded(): Boolean {
            TODO("Not yet implemented")
        }
    }

    @Test
    fun whenSomeTabsAreInactiveThenGridAndRegularTabCountLeaveThemOut() = runTest {
        collectViewState()
        assertEquals(listOf("1", "2", "3"), testee.tabs.map { it.id })
        assertEquals(3, testee.viewState.value.regularTabCount)

        inactiveTabs.givenInactive("2")
        advanceUntilIdle()

        assertEquals(listOf("1", "3"), testee.tabs.map { it.id })
        assertEquals(2, testee.viewState.value.regularTabCount)
    }

    @Test
    fun whenAllTabsClosedThenInactiveTabsAreKept() = runTest {
        inactiveTabs.givenInactive("2")
        collectViewState()

        testee.onCloseAllTabsRequested()
        verify(mockCommandObserver).onChanged(Command.CloseAllTabsRequest(numTabs = 2))
        testee.onCloseAllTabsConfirmed()
        advanceUntilIdle()

        verify(mockTabRepository).markDeletable(listOf("1", "3"))
        verify(mockCommandObserver).onChanged(Command.CloseAndShowUndoMessage(listOf("1", "3")))
    }

    @Test
    fun whenAllTabsSelectedThenInactiveTabsAreNotSelected() = runTest {
        inactiveTabs.givenInactive("2")
        collectViewState()

        testee.onSelectionModeRequested()
        testee.onSelectAllTabs()
        advanceUntilIdle()

        assertEquals(Selection(listOf("1", "3")), testee.viewState.value.mode)
        assertEquals(listOf("1", "3"), testee.tabSwitcherItems.map { it.id })
    }

    @Test
    fun whenOtherTabsClosedThenInactiveTabsAreKept() = runTest {
        inactiveTabs.givenInactive("2")
        collectViewState()

        testee.onTabContextMenuItemClicked("1", TabSwitcherViewModel.TabContextMenuAction.CLOSE_OTHERS)

        verify(mockCommandObserver).onChanged(Command.CloseTabsRequest(listOf("3"), isClosingOtherTabs = true))
    }

    @Test
    fun whenTheLastTabInTheGridIsClosedThenTabSwitcherClosesEvenWithInactiveTabsLeft() = runTest {
        inactiveTabs.givenInactive("2", "3")
        collectViewState()

        testee.onTabCloseInNormalModeRequested(testee.tabs.single())
        advanceUntilIdle()

        verify(mockCommandObserver).onChanged(Command.CloseAndShowUndoMessage(listOf("1")))
    }

    @Test
    fun whenThereAreInactiveTabsThenBannerIsBetweenTrackersPanelAndTabs() = runTest {
        inactiveTabs.givenInactive("2")
        collectViewState()

        val items = testee.tabSwitcherItems
        assertTrue(items[0] is TrackersAnimationInfoPanel)
        assertEquals(InactiveTabsBanner(tabIds = setOf("2"), days = 21), items[1])
        assertEquals(listOf("1", "3"), items.drop(2).map { it.id })
    }

    @Test
    fun whenTrackersPanelIsHiddenThenInactiveTabsBannerStillShows() = runTest {
        whenever(mockTabSwitcherPrefsDataStore.isTrackersAnimationInfoTileHidden()).thenReturn(flowOf(true))
        inactiveTabs.givenInactive("2")
        initializeViewModel()
        collectViewState()

        assertEquals(InactiveTabsBanner(tabIds = setOf("2"), days = 21), testee.tabSwitcherItems.first())
    }

    @Test
    fun whenNoTabsAreInactiveThenBannerIsNotShown() = runTest {
        collectViewState()

        listOf(InactiveTabsState.Unavailable, InactiveTabsState.NeverMove, InactiveTabsState.MoveAfter(21, emptySet())).forEach { state ->
            inactiveTabs.state.value = state
            advanceUntilIdle()

            assertEquals(listOf("1", "2", "3"), testee.tabs.map { it.id })
            assertFalse("$state", testee.tabSwitcherItems.any { it is InactiveTabsBanner })
        }
    }

    @Test
    fun whenSelectingTabsThenInactiveTabsBannerIsHiddenAndActionsAreIgnored() = runTest {
        inactiveTabs.givenInactive("2")
        collectViewState()
        val banner = testee.tabSwitcherItems.filterIsInstance<InactiveTabsBanner>().single()

        testee.onSelectionModeRequested()
        testee.onCloseInactiveTabs(banner)
        testee.onRestoreInactiveTabs(banner)
        advanceUntilIdle()

        assertFalse(testee.tabSwitcherItems.any { it is InactiveTabsBanner })
        verify(regularTabRepository, never()).markInactiveTabsDeletable(any())
        verify(regularTabRepository, never()).moveToActiveTabs(any())
    }

    @Test
    fun whenInFireModeThenInactiveTabsBannerIsHiddenAndActionsAreIgnored() = runTest {
        whenever(mockTabRepositoryProvider.forMode(BrowserMode.FIRE)).thenReturn(mockFireTabRepository)
        whenever(mockFireTabRepository.flowTabs).thenReturn(flowOf(listOf(TabEntity("fire", position = 0))))
        whenever(mockFireTabRepository.flowSelectedTab).thenReturn(flowOf(null))
        whenever(mockFireTabRepository.tabSwitcherData).thenReturn(flowOf(tabSwitcherData))
        inactiveTabs.givenInactive("2")
        currentModeFlow.value = BrowserMode.FIRE
        initializeViewModel()
        collectViewState()

        val banner = InactiveTabsBanner(setOf("2"), days = 21)
        testee.onCloseInactiveTabs(banner)
        testee.onRestoreInactiveTabs(banner)
        advanceUntilIdle()

        assertEquals(listOf("fire"), testee.tabSwitcherItems.map { it.id })
        verify(regularTabRepository, never()).markInactiveTabsDeletable(any())
        verify(regularTabRepository, never()).moveToActiveTabs(any())
    }

    @Test
    fun whenNumberOfInactiveTabsChangesThenBannerFollows() = runTest {
        inactiveTabs.givenInactive("2")
        collectViewState()

        inactiveTabs.givenInactive("2", "3")
        advanceUntilIdle()

        assertEquals(2, testee.tabSwitcherItems.filterIsInstance<InactiveTabsBanner>().single().count)
    }

    @Test
    fun whenInactiveTabsChangeAfterOpeningMenuThenCloseUsesOriginalIdsAndOffersUndoOnlyForTabsClosed() = runTest {
        inactiveTabs.givenInactive("2", "3")
        collectViewState()
        val banner = testee.tabSwitcherItems.filterIsInstance<InactiveTabsBanner>().single()
        inactiveTabs.givenInactive("3", "4")
        whenever(regularTabRepository.markInactiveTabsDeletable(listOf("2", "3"))).thenReturn(listOf("3"))
        advanceUntilIdle()

        testee.onCloseInactiveTabs(banner)
        advanceUntilIdle()

        verify(mockCommandObserver).onChanged(Command.ResetInactiveTabsSwipe)
        assertEquals(listOf("3"), undoableTabIds())
        testee.onTabSwitcherRecreated()
        verify(mockCommandObserver, times(2)).onChanged(Command.ShowUndoDeleteTabsMessage(listOf("3")))
        testee.onUndoDeleteTabs(undoableTabIds())
        testee.onTabSwitcherRecreated()
        verify(mockTabRepository).undoDeletable(listOf("3"))
        verify(mockCommandObserver, times(2)).onChanged(Command.ShowUndoDeleteTabsMessage(listOf("3")))
    }

    @Test
    fun whenNoBannerTabsAreStillInactiveThenNoUndoIsOffered() = runTest {
        whenever(regularTabRepository.markInactiveTabsDeletable(listOf("2"))).thenReturn(emptyList())

        testee.onCloseInactiveTabs(InactiveTabsBanner(setOf("2"), days = 21))
        advanceUntilIdle()

        verify(mockCommandObserver, never()).onChanged(any<Command.ShowUndoDeleteTabsMessage>())
    }

    @Test
    fun whenClosingInactiveTabsFailsThenBannerSwipeResetsAndNoUndoIsOffered() = runTest {
        whenever(regularTabRepository.markInactiveTabsDeletable(listOf("2"))).thenAnswer { throw IOException() }

        testee.onCloseInactiveTabs(InactiveTabsBanner(setOf("2"), days = 21))
        advanceUntilIdle()

        verify(regularTabRepository).markInactiveTabsDeletable(listOf("2"))
        verify(mockCommandObserver).onChanged(Command.ResetInactiveTabsSwipe)
        verify(mockCommandObserver, never()).onChanged(any<Command.ShowUndoDeleteTabsMessage>())
    }

    @Test
    fun whenInactiveTabsChangeAfterOpeningMenuThenRestoreUsesOriginalIds() = runTest {
        inactiveTabs.givenInactive("2", "3")
        collectViewState()
        val banner = testee.tabSwitcherItems.filterIsInstance<InactiveTabsBanner>().single()
        inactiveTabs.givenInactive("3")
        advanceUntilIdle()

        testee.onRestoreInactiveTabs(banner)
        advanceUntilIdle()

        verify(regularTabRepository).moveToActiveTabs(listOf("2", "3"))
    }

    @Test
    fun whenTipIsShownThenItStaysVisibleForThisVisitAndIsRecordedOnce() = runTest {
        inactiveTabs.shouldShowFirstTimeTip.value = true
        collectViewState()
        testee.inactiveTabsTipCount.test {
            assertNull(awaitItem())
            assertEquals(0, inactiveTabs.tipShownCount)
            inactiveTabs.givenInactive("2", "3")
            assertEquals(2, awaitItem())
            assertEquals(0, inactiveTabs.tipShownCount)
            testee.onInactiveTabsTipShown()
            advanceUntilIdle()
            expectNoEvents()
        }

        testee.inactiveTabsTipCount.test {
            assertEquals(2, awaitItem())
            testee.onInactiveTabsTipShown()
            advanceUntilIdle()
            assertEquals(1, inactiveTabs.tipShownCount)
            testee.onInactiveTabsTipDismissed()
            assertNull(awaitItem())
        }

        initializeViewModel()
        collectViewState()
        testee.inactiveTabsTipCount.test { assertNull(awaitItem()) }
    }

    @Test
    fun whenInactiveTabsBannerClickedThenInactiveTabsOpen() = runTest {
        testee.onInactiveTabsBannerClicked()

        verify(mockCommandObserver).onChanged(Command.OpenInactiveTabs)
    }

    @Test
    fun whenInactiveTabsSettingsClickedThenInactiveTabsSettingsOpen() = runTest {
        testee.onInactiveTabsSettingsClicked()

        verify(mockCommandObserver).onChanged(Command.OpenInactiveTabsSettings)
    }

    @Test
    fun whenTabsWereClosedInInactiveTabsThenUndoIsOfferedForExactlyThose() = runTest {
        testee.onInactiveTabsClosed(listOf("2", "3"))

        verify(mockCommandObserver).onChanged(Command.ShowUndoDeleteTabsMessage(listOf("2", "3")))
    }

    @Test
    fun whenInactiveTabsUndoTimesOutThenOnlyThoseTabsAreDeletedAndUndoIsNotReplayed() = runTest {
        testee.onInactiveTabsClosed(listOf("2", "3"))

        testee.onUndoDeleteSnackbarDismissed(undoableTabIds())
        testee.onTabSwitcherRecreated()
        advanceUntilIdle()

        verify(mockTabRepository).deleteTabs(listOf("2", "3"))
        verify(mockTabRepository, never()).purgeDeletableTabs()
        verify(mockCommandObserver).onChanged(Command.ShowUndoDeleteTabsMessage(listOf("2", "3")))
    }

    @Test
    fun whenUndoTappedForTabsClosedInInactiveTabsThenExactlyThoseAreRestored() = runTest {
        testee.onInactiveTabsClosed(listOf("2", "3"))

        testee.onUndoDeleteTabs(undoableTabIds())

        verify(mockTabRepository).undoDeletable(listOf("2", "3"))
        verify(mockTabRepository, never()).deleteTabs(any())
        verify(mockTabRepository, never()).purgeDeletableTabs()
    }

    @Test
    fun whenAnotherTabIsClosedAfterInactiveTabsThenUndoIsOnlyOfferedForThatTab() = runTest {
        collectViewState()
        testee.onInactiveTabsClosed(listOf("2", "3"))
        testee.onTabCloseInNormalModeRequested(testee.tabs.first { it.id == "1" })
        advanceUntilIdle()

        assertEquals(listOf("1"), undoableTabIds())
        testee.onTabSwitcherRecreated()
        advanceUntilIdle()

        verify(mockCommandObserver).onChanged(Command.ShowUndoDeleteTabsMessage(listOf("2", "3")))
        testee.onUndoDeleteSnackbarDismissed(undoableTabIds())
        verify(mockTabRepository).deleteTabs(listOf("1"))
    }

    @Test
    fun whenTabWasOpenedInInactiveTabsThenTabSwitcherClosesAndSelectsIt() = runTest {
        testee.onInactiveTabOpened("2")

        verify(mockCommandObserver).onChanged(Command.CloseAndSelectTab("2"))
    }

    @Test
    fun whenTabDraggedForwardPastInactiveTabsThenItLandsAfterTheTabItWasDroppedOn() = runTest {
        val tabs = givenReorderableTabs("a", "x", "b", "y", "c")
        inactiveTabs.givenInactive("x", "y")
        collectViewState()

        testee.onTabDraggingStarted()
        testee.onTabMoved(0, 2)
        testee.onTabDraggingFinished()

        assertEquals(listOf("x", "b", "y", "c", "a"), tabs.saved)
    }

    @Test
    fun whenTabDraggedBackPastInactiveTabsThenItLandsBeforeTheTabItWasDroppedOn() = runTest {
        val tabs = givenReorderableTabs("a", "x", "b", "y", "c")
        inactiveTabs.givenInactive("x", "y")
        collectViewState()

        testee.onTabDraggingStarted()
        testee.onTabMoved(2, 1)
        testee.onTabMoved(1, 0)
        testee.onTabDraggingFinished()

        assertEquals(listOf("c", "a", "x", "b", "y"), tabs.saved)
    }

    @Test
    fun whenTabsAreDraggedThenSavedOrderAlwaysMatchesTheGrid() = runTest {
        val random = Random(seed = 21)
        repeat(200) { round ->
            val ids = List(random.nextInt(2, 12)) { "tab$it" }
            val inactive = ids.filter { random.nextInt(3) == 0 }
            val grid = (ids - inactive.toSet()).toMutableList()
            if (grid.size < 2) return@repeat
            val tabs = givenReorderableTabs(*ids.toTypedArray())
            inactiveTabs.givenInactive(*inactive.toTypedArray())
            val collection = collectViewState()

            repeat(3) {
                val savedDuringDrag = mutableListOf(tabs.saved)
                var position = random.nextInt(grid.size)
                testee.onTabDraggingStarted()
                repeat(random.nextInt(1, 8)) {
                    val target = random.nextInt(grid.size)
                    testee.onTabMoved(position, target)
                    grid.add(target, grid.removeAt(position))
                    position = target
                    savedDuringDrag += tabs.saved
                    if (random.nextBoolean()) {
                        tabs.show(savedDuringDrag.random(random))
                        advanceTimeBy(101)
                    }
                }
                testee.onTabDraggingFinished()
                assertEquals("round $round, tabs $ids, inactive $inactive", grid, tabs.saved - inactive.toSet())
                tabs.show(tabs.saved)
                advanceUntilIdle()
            }
            collection.cancel()
        }
    }

    private fun undoableTabIds(): List<String> {
        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        return (commandCaptor.lastValue as Command.ShowUndoDeleteTabsMessage).tabIds
    }

    private fun TestScope.collectViewState(): Job {
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { testee.viewState.collect() }
        advanceUntilIdle()
        return job
    }

    private fun givenReorderableTabs(vararg ids: String): ReorderableTabs {
        val tabs = ReorderableTabs(ids.toList(), mockTabRepository)
        whenever(mockTabRepositoryProvider.forMode(BrowserMode.REGULAR)).thenReturn(tabs)
        testee = createViewModel()
        return tabs
    }

    /** [saved] follows the moves at once, while [flowTabs] can be behind and only changes with [show]. */
    private class ReorderableTabs(
        ids: List<String>,
        repository: TabRepository,
    ) : TabRepository by repository {
        var saved = ids
            private set
        override val flowTabs = MutableStateFlow(ids.toEntities())

        fun show(ids: List<String>) {
            flowTabs.value = ids.toEntities()
        }

        override suspend fun updateTabPosition(
            from: Int,
            to: Int,
        ) {
            saved = saved.swap(from, to)
        }

        private fun List<String>.toEntities() = mapIndexed { index, id -> TabEntity(id, url = "https://$id.com", position = index) }
    }
}

private const val DUCK_AI_TAB_ID = "duckai"
private const val DUCK_AI_URL = "https://duck.ai/chat?chatID=abc"
