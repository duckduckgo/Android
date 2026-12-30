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

package com.duckduckgo.app.browser

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import androidx.lifecycle.MutableLiveData
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.duckduckgo.app.browser.BrowserViewModel.Command
import com.duckduckgo.app.browser.defaultbrowsing.DefaultBrowserDetector
import com.duckduckgo.app.browser.defaultbrowsing.prompts.AdditionalDefaultBrowserPrompts
import com.duckduckgo.app.browser.defaultbrowsing.prompts.AdditionalDefaultBrowserPrompts.SetAsDefaultActionTrigger
import com.duckduckgo.app.browser.omnibar.OmnibarEntryConverter
import com.duckduckgo.app.fire.DataClearer
import com.duckduckgo.app.global.rating.AppEnjoymentPromptEmitter
import com.duckduckgo.app.global.rating.AppEnjoymentPromptOptions
import com.duckduckgo.app.global.rating.AppEnjoymentUserEventRecorder
import com.duckduckgo.app.global.rating.PromptCount
import com.duckduckgo.app.pixels.AppPixelName
import com.duckduckgo.app.pixels.BrowserModeSwitchSource
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.statistics.pixels.Pixel.PixelParameter
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Daily
import com.duckduckgo.app.tabs.FakeInactiveTabs
import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.app.youtubeshortcut.YouTubeShortcutExperimentMetrics
import com.duckduckgo.browser.feature.toggles.AndroidBrowserConfigFeature
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.browsermode.api.BrowserModeStateHolder
import com.duckduckgo.browsermode.api.FireModeAvailability
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.ui.tabs.SwipingTabsFeature
import com.duckduckgo.common.ui.tabs.SwipingTabsFeatureProvider
import com.duckduckgo.duckchat.api.DuckAiSessionCallback
import com.duckduckgo.duckchat.api.DuckAiSessionExitTrigger
import com.duckduckgo.duckchat.api.DuckChat
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.feature.toggles.api.Toggle.State
import com.duckduckgo.newtabpage.api.NtpAfterIdleManager
import junit.framework.TestCase
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.any
import org.mockito.kotlin.clearInvocations
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.stub
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever

@SuppressLint("DenyListedApi")
@RunWith(AndroidJUnit4::class)
class BrowserViewModelTest {

    @get:Rule
    @Suppress("unused")
    var instantTaskExecutorRule = InstantTaskExecutorRule()

    @get:Rule var coroutinesTestRule = CoroutineTestRule()

    @Mock private lateinit var mockTabRepository: TabRepository

    @Mock private lateinit var mockOmnibarEntryConverter: OmnibarEntryConverter

    @Mock private lateinit var mockAutomaticDataClearer: DataClearer

    @Mock private lateinit var mockAppEnjoymentUserEventRecorder: AppEnjoymentUserEventRecorder

    @Mock private lateinit var mockAppEnjoymentPromptEmitter: AppEnjoymentPromptEmitter

    @Mock private lateinit var mockPixel: Pixel

    @Mock private lateinit var mockDefaultBrowserDetector: DefaultBrowserDetector

    private val additionalDefaultBrowserPromptsCommandsFlow = Channel<AdditionalDefaultBrowserPrompts.Command>(capacity = Channel.CONFLATED)

    @Mock private lateinit var mockAdditionalDefaultBrowserPrompts: AdditionalDefaultBrowserPrompts

    private val mockNtpAfterIdleManager: NtpAfterIdleManager = mock()

    private val browserModeFlow = MutableStateFlow(BrowserMode.REGULAR)
    private val mockBrowserModeStateHolder: BrowserModeStateHolder = mock {
        on { currentMode } doReturn browserModeFlow
    }
    private val mockFireModeAvailability: FireModeAvailability = mock()
    private val mockDuckAiSessionCallback: DuckAiSessionCallback = mock()
    private val mockDuckChat: DuckChat = mock()
    private val mockYouTubeShortcutExperimentMetrics: YouTubeShortcutExperimentMetrics = mock()

    // The activity's frozen BrowserMode value injected into BrowserViewModel; defaults to REGULAR.
    private var browserMode = BrowserMode.REGULAR

    private val selectedTabFlow = MutableSharedFlow<TabEntity?>(replay = 1)
    private val tabsFlow = MutableSharedFlow<List<TabEntity>>(replay = 1)

    private val inactiveTabs = FakeInactiveTabs()

    private lateinit var testee: BrowserViewModel

    private val skipUrlConversionOnNewTabFeature = FakeFeatureToggleFactory.create(SkipUrlConversionOnNewTabFeature::class.java)

    private val fakeAndroidBrowserConfigFeature = FakeFeatureToggleFactory.create(AndroidBrowserConfigFeature::class.java)

    private val swipingTabsFeature = FakeFeatureToggleFactory.create(SwipingTabsFeature::class.java)

    private val swipingTabsFeatureProvider = SwipingTabsFeatureProvider(swipingTabsFeature)

    @Before
    fun before() {
        MockitoAnnotations.openMocks(this)

        doReturn(MutableLiveData<AppEnjoymentPromptOptions>()).whenever(mockAppEnjoymentPromptEmitter).promptType
        whenever(mockTabRepository.flowSelectedTab).thenReturn(selectedTabFlow)
        whenever(mockTabRepository.flowTabs).thenReturn(tabsFlow)

        configureSkipUrlConversionInNewTabState(enabled = true)
        fakeAndroidBrowserConfigFeature.showNTPAfterIdleReturn().setRawStoredState(State(enable = true))
        swipingTabsFeature.self().setRawStoredState(State(enable = false))
        swipingTabsFeature.enabledForUsers().setRawStoredState(State(enable = true))

        whenever(mockAdditionalDefaultBrowserPrompts.commands).thenReturn(additionalDefaultBrowserPromptsCommandsFlow.receiveAsFlow())

        initTestee()

        runTest {
            whenever(mockTabRepository.add()).thenReturn(TAB_ID)
            whenever(mockOmnibarEntryConverter.convertQueryToUrl(any(), any(), any(), any())).then { it.arguments.first() }
        }
    }

    @Test
    fun whenNewTabRequestedThenTabAddedToRepository() = runTest {
        whenever(mockTabRepository.liveSelectedTab).doReturn(MutableLiveData())
        testee.onNewTabRequested()
        verify(mockTabRepository).add()
    }

    @Test
    fun whenNewTabRequestedThenPendingNewTabOpenedExitRecordedForCurrentlySelectedTab() = runTest {
        whenever(mockTabRepository.getSelectedTab()).thenReturn(TabEntity(tabId = "current-tab", url = "https://duck.ai/"))

        testee.onNewTabRequested()

        verify(mockDuckAiSessionCallback).onExitIntent("current-tab", DuckAiSessionExitTrigger.NEW_TAB_OPENED)
    }

    @Test
    fun whenOpenInNewTabRequestedThenPendingNewTabOpenedExitRecordedForCurrentlySelectedTab() = runTest {
        whenever(mockTabRepository.getSelectedTab()).thenReturn(TabEntity(tabId = "current-tab", url = "https://duck.ai/"))

        testee.onOpenInNewTabRequested(query = "https://example.com")

        verify(mockDuckAiSessionCallback).onExitIntent("current-tab", DuckAiSessionExitTrigger.NEW_TAB_OPENED)
    }

    @Test
    fun whenOpenInNewTabRequestedWithNoSelectedTabThenNoPendingExitRecorded() = runTest {
        whenever(mockTabRepository.getSelectedTab()).thenReturn(null)

        testee.onOpenInNewTabRequested(query = "https://example.com")

        verify(mockDuckAiSessionCallback, never()).onExitIntent(any(), any())
    }

    @Test
    fun whenSelectedTabDebounceRemovedThenTabIdToMoveToEmittedImmediately() = runTest {
        swipingTabsFeature.removeSelectedTabDebounce().setRawStoredState(State(enable = true))
        initTestee()
        val emitted = mutableListOf<String>()
        backgroundScope.launch { testee.tabIdToMoveTo.toList(emitted) }

        tabsFlow.emit(listOf(TabEntity(tabId = "t1", position = 0), TabEntity(tabId = "t2", position = 1)))
        selectedTabFlow.emit(TabEntity(tabId = "t1", position = 0))
        runCurrent()
        selectedTabFlow.emit(TabEntity(tabId = "t2", position = 1))
        runCurrent()

        assertEquals(listOf("t1", "t2"), emitted)
    }

    @Test
    fun whenSelectedTabDebounceKeptThenSelectedTabIndexOnlyEmitsLastSelectedTab() = runTest {
        swipingTabsFeature.removeSelectedTabDebounce().setRawStoredState(State(enable = false))
        initTestee()
        val emitted = mutableListOf<Int>()
        backgroundScope.launch { testee.selectedTabIndex.toList(emitted) }

        tabsFlow.emit(listOf(TabEntity(tabId = "t1", position = 0), TabEntity(tabId = "t2", position = 1)))
        selectedTabFlow.emit(TabEntity(tabId = "t1", position = 0))
        runCurrent()
        selectedTabFlow.emit(TabEntity(tabId = "t2", position = 1))
        runCurrent()
        assertEquals(emptyList<Int>(), emitted)

        advanceTimeBy(101)
        assertEquals(listOf(1), emitted)
    }

    @Test
    fun whenSelectedTabDebounceRemovedThenSelectedTabFlowEmitsImmediately() = runTest {
        swipingTabsFeature.removeSelectedTabDebounce().setRawStoredState(State(enable = true))
        initTestee()
        val emitted = mutableListOf<String>()
        backgroundScope.launch { testee.selectedTabFlow.toList(emitted) }

        selectedTabFlow.emit(TabEntity(tabId = "t1", position = 0))
        runCurrent()
        selectedTabFlow.emit(TabEntity(tabId = "t2", position = 1))
        runCurrent()

        assertEquals(listOf("t1", "t2"), emitted)
    }

    @Test
    fun whenSelectedTabDebounceRemovedThenLastAccessedTabFlowIsStillDebounced() = runTest {
        swipingTabsFeature.removeSelectedTabDebounce().setRawStoredState(State(enable = true))
        initTestee()
        val emitted = mutableListOf<String>()
        backgroundScope.launch { testee.lastAccessedTabFlow.toList(emitted) }

        selectedTabFlow.emit(TabEntity(tabId = "t1", position = 0))
        runCurrent()
        selectedTabFlow.emit(TabEntity(tabId = "t2", position = 1))
        runCurrent()
        assertEquals(emptyList<String>(), emitted)

        advanceTimeBy(101)
        assertEquals(listOf("t2"), emitted)
    }

    @Test
    fun whenSelectedTabIsRemovedFromTabsThenTabIdToMoveToEmitsNothing() = runTest {
        swipingTabsFeature.removeSelectedTabDebounce().setRawStoredState(State(enable = true))
        initTestee()
        val emitted = mutableListOf<String>()
        backgroundScope.launch { testee.tabIdToMoveTo.toList(emitted) }

        tabsFlow.emit(listOf(TabEntity(tabId = "t1", position = 0), TabEntity(tabId = "t2", position = 1)))
        selectedTabFlow.emit(TabEntity(tabId = "t2", position = 1))
        runCurrent()
        assertEquals(listOf("t2"), emitted)

        tabsFlow.emit(listOf(TabEntity(tabId = "t1", position = 0)))
        runCurrent()
        assertEquals(listOf("t2"), emitted)
    }

    @Test
    fun whenSelectedTabIsNotInTabsYetThenTabIdToMoveToWaitsForTabs() = runTest {
        swipingTabsFeature.removeSelectedTabDebounce().setRawStoredState(State(enable = true))
        initTestee()
        val emitted = mutableListOf<String>()
        backgroundScope.launch { testee.tabIdToMoveTo.toList(emitted) }

        tabsFlow.emit(listOf(TabEntity(tabId = "t1", position = 0)))
        selectedTabFlow.emit(TabEntity(tabId = "t2", position = 1))
        runCurrent()
        assertEquals(emptyList<String>(), emitted)

        tabsFlow.emit(listOf(TabEntity(tabId = "t1", position = 0), TabEntity(tabId = "t2", position = 1)))
        runCurrent()
        assertEquals(listOf("t2"), emitted)
    }

    // --- selectedTab flow → NtpAfterIdleManager.onNtpShown ---

    @Test
    fun whenSelectedTabBecomesNtpThenNtpShownNotified() = runTest {
        selectedTabFlow.emit(TabEntity(tabId = "t1", url = "", position = 0))
        advanceUntilIdle()

        verify(mockNtpAfterIdleManager).onNtpShown()
    }

    @Test
    fun whenSelectedTabHasUrlThenNtpShownNotNotified() = runTest {
        selectedTabFlow.emit(TabEntity(tabId = "t1", url = "https://example.com", position = 0))
        advanceUntilIdle()

        verify(mockNtpAfterIdleManager, never()).onNtpShown()
    }

    @Test
    fun whenSelectedTabRemainsNtpAcrossEmissionsThenNtpShownNotifiedOnce() = runTest {
        selectedTabFlow.emit(TabEntity(tabId = "t1", url = "", position = 0))
        selectedTabFlow.emit(TabEntity(tabId = "t1", url = "", position = 0))
        advanceUntilIdle()

        verify(mockNtpAfterIdleManager, org.mockito.kotlin.times(1)).onNtpShown()
    }

    @Test
    fun whenSelectedTabTransitionsFromUrlToNtpThenNtpShownNotified() = runTest {
        selectedTabFlow.emit(TabEntity(tabId = "t1", url = "https://example.com", position = 0))
        selectedTabFlow.emit(TabEntity(tabId = "t1", url = "", position = 0))
        advanceUntilIdle()

        verify(mockNtpAfterIdleManager).onNtpShown()
    }

    @Test
    fun whenFeatureDisabledThenSelectedTabFlowDoesNotNotifyNtpShown() = runTest {
        val freshFlow = MutableSharedFlow<TabEntity?>(replay = 1)
        whenever(mockTabRepository.flowSelectedTab).thenReturn(freshFlow)
        fakeAndroidBrowserConfigFeature.showNTPAfterIdleReturn().setRawStoredState(Toggle.State(enable = false))
        initTestee()
        clearInvocations(mockNtpAfterIdleManager)

        freshFlow.emit(TabEntity(tabId = "t1", url = "", position = 0))
        advanceUntilIdle()

        verify(mockNtpAfterIdleManager, never()).onNtpShown()
    }

    @Test
    fun whenNewTabRequestedFromSourceTabThenTabAddedToRepositoryWithSourceTabId() = runTest {
        whenever(mockTabRepository.liveSelectedTab).doReturn(MutableLiveData())
        testee.onNewTabRequested("sourceTabId")
        verify(mockTabRepository).addFromSourceTab(sourceTabId = "sourceTabId")
    }

    @Test
    fun whenOpenInNewTabRequestedThenTabAddedToRepository() = runTest {
        val url = "http://example.com"
        whenever(mockOmnibarEntryConverter.convertQueryToUrl(url)).thenReturn(url)
        whenever(mockTabRepository.liveSelectedTab).doReturn(MutableLiveData())
        testee.onOpenInNewTabRequested(url, null, false)
        verify(mockTabRepository).add(url = url, skipHome = false)
    }

    @Test
    fun whenOpenInNewTabRequestedWithSourceTabIdThenTabAddedToRepositoryWithSourceTabId() = runTest {
        val url = "http://example.com"
        whenever(mockOmnibarEntryConverter.convertQueryToUrl(url)).thenReturn(url)
        whenever(mockTabRepository.liveSelectedTab).doReturn(MutableLiveData())
        testee.onOpenInNewTabRequested(url, sourceTabId = "tabId", skipHome = false)
        verify(mockTabRepository).addFromSourceTab(url = url, skipHome = false, sourceTabId = "tabId")
    }

    @Test
    fun whenTabsUpdatedAndNoTabsThenDefaultTabAddedToRepository() = runTest {
        testee.onTabsUpdated(listOf())
        verify(mockTabRepository).addDefaultTab()
    }

    @Test
    fun whenTabsUpdatedWithTabsThenNewTabNotLaunched() = runTest {
        testee.onTabsUpdated(listOf(TabEntity("123")))
        verify(mockTabRepository, never()).addDefaultTab()
    }

    @Test
    fun whenTabsUpdatedAndNoTabsInFireModeThenDefaultTabNotAdded() = runTest {
        // Fire mode never seeds a tab implicitly — fire tabs are only ever created by an explicit user action.
        browserMode = BrowserMode.FIRE
        initTestee()

        testee.onTabsUpdated(listOf())

        verify(mockTabRepository, never()).addDefaultTab()
    }

    @Test
    fun whenUserSelectedToRateAppThenPlayStoreCommandTriggered() = runTest {
        testee.onUserSelectedToRateApp(PromptCount.first())

        testee.commands.test {
            val command = awaitItem()
            assertTrue(command is Command.LaunchPlayStore)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenUserSelectedToGiveFeedbackThenFeedbackCommandTriggered() = runTest {
        testee.onUserSelectedToGiveFeedback(PromptCount.first())

        testee.commands.test {
            val command = awaitItem()
            assertTrue(command is Command.LaunchFeedbackView)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenViewStateCreatedThenWebViewContentShouldBeHidden() = runTest {
        initSuspendTestee()

        testee.viewState.test {
            val state = awaitItem()
            assertTrue(state.hideWebContent)
        }
    }

    @Test
    fun whenOpenShortcutForExistingTabThenSelectItAndReturnItsId() = runTest {
        val url = "example.com"
        whenever(mockOmnibarEntryConverter.convertQueryToUrl(url)).thenReturn(url)
        whenever(mockTabRepository.getTabId(url)).thenReturn("existing")
        assertEquals("existing", testee.onOpenShortcut(url))
        verify(mockTabRepository).select("existing")
    }

    @Test
    fun whenOpenShortcutForNewUrlThenAddTabAndReturnItsId() = runTest {
        val url = "example.com"
        whenever(mockOmnibarEntryConverter.convertQueryToUrl(url)).thenReturn(url)
        whenever(mockTabRepository.add(url = url, skipHome = true)).thenReturn("new")
        assertEquals("new", testee.onOpenShortcut(url))
    }

    @Test
    fun whenOpenShortcutThenFirePixel() = runTest {
        val url = "example.com"
        whenever(mockOmnibarEntryConverter.convertQueryToUrl(url)).thenReturn(url)
        testee.onOpenShortcut(url)
        verify(mockPixel).fire(AppPixelName.SHORTCUT_OPENED)
    }

    @Test
    fun whenOpenShortcutThenShortcutUsedMetricSent() = runTest {
        val url = "example.com"
        whenever(mockOmnibarEntryConverter.convertQueryToUrl(url)).thenReturn(url)
        testee.onOpenShortcut(url)
        verify(mockYouTubeShortcutExperimentMetrics).onShortcutUsed()
    }

    @Test
    fun whenUserSelectedAppIsEnjoyedThenPromptCtaTappedMetricSent() = runTest {
        testee.onUserSelectedAppIsEnjoyed(PromptCount.first())
        verify(mockYouTubeShortcutExperimentMetrics).onPromptCtaTapped()
    }

    @Test
    fun whenUserSelectedAppIsNotEnjoyedThenPromptCtaTappedMetricNotSent() = runTest {
        testee.onUserSelectedAppIsNotEnjoyed(PromptCount.first())
        verify(mockYouTubeShortcutExperimentMetrics, never()).onPromptCtaTapped()
    }

    @Test
    fun whenTabsSwipedThenFireSwipingUsedPixels() = runTest {
        testee.onTabsSwiped()
        verify(mockPixel).fire(AppPixelName.SWIPE_TABS_USED)
        verify(mockPixel).fire(AppPixelName.SWIPE_TABS_USED_DAILY, type = Daily())
    }

    @Test
    fun whenOpenFavoriteForExistingTabThenSelectItAndReturnItsId() = runTest {
        val url = "example.com"
        whenever(mockOmnibarEntryConverter.convertQueryToUrl(url)).thenReturn(url)
        whenever(mockTabRepository.getTabId(url)).thenReturn("existing")
        assertEquals("existing", testee.onOpenFavoriteFromWidget(url))
        verify(mockTabRepository).select("existing")
    }

    @Test
    fun whenOpenFavoriteForNewUrlThenAddTabAndReturnItsId() = runTest {
        val url = "example.com"
        whenever(mockOmnibarEntryConverter.convertQueryToUrl(url)).thenReturn(url)
        whenever(mockTabRepository.add(url = url, skipHome = true)).thenReturn("new")
        assertEquals("new", testee.onOpenFavoriteFromWidget(url))
    }

    @Test
    fun whenOpenFavoriteFromWidgetThenFirePixel() = runTest {
        val url = "example.com"
        whenever(mockOmnibarEntryConverter.convertQueryToUrl(url)).thenReturn(url)
        testee.onOpenFavoriteFromWidget(url)
        verify(mockPixel).fire(AppPixelName.APP_FAVORITES_ITEM_WIDGET_LAUNCH)
    }

    @Test
    fun whenOpenFromThirdPartyAndNotDefaultBrowserThenFirePixel() = runTest {
        whenever(mockDefaultBrowserDetector.isDefaultBrowser()).thenReturn(false)
        testee.launchFromThirdParty()
        verify(mockPixel).fire(
            AppPixelName.APP_THIRD_PARTY_LAUNCH,
            mapOf(PixelParameter.DEFAULT_BROWSER to "false"),
        )
    }

    @Test
    fun whenOpenFromThirdPartyAndDefaultBrowserThenFirePixel() = runTest {
        whenever(mockDefaultBrowserDetector.isDefaultBrowser()).thenReturn(true)
        testee.launchFromThirdParty()
        verify(mockPixel).fire(
            AppPixelName.APP_THIRD_PARTY_LAUNCH,
            mapOf(PixelParameter.DEFAULT_BROWSER to "true"),
        )
    }

    @Test
    fun whenOnLaunchedFromNotificationCalledWithPixelNameThePixelFired() {
        val pixelName = "pixel_name"
        testee.onLaunchedFromNotification(pixelName)

        verify(mockPixel).fire(pixelName)
    }

    @Test
    fun whenOnBookmarksActivityResultCalledAndSiteAlreadyOpenedThenSwitchToTabCommandTriggered() = runTest {
        swipingTabsFeature.self().setRawStoredState(State(enable = true))

        val bookmarkUrl = "https://www.example.com"
        val tab = TabEntity("123", url = bookmarkUrl)

        whenever(mockTabRepository.getTabs()).thenReturn(listOf(tab))

        testee.onBookmarksActivityResult(bookmarkUrl)

        testee.commands.test {
            val command = awaitItem()
            assertTrue(command is Command.SwitchToTab)
            command as Command.SwitchToTab
            TestCase.assertEquals(
                tab.tabId,
                command.tabId,
            )
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenOnBookmarksActivityResultCalledAndSiteNotOpenedThenOpenInNewTabCommandTriggered() = runTest {
        swipingTabsFeature.self().setRawStoredState(State(enable = true))

        val bookmarkUrl = "https://www.example.com"
        val tab = TabEntity("123", url = "https://cnn.com")

        whenever(mockTabRepository.getTabs()).thenReturn(listOf(tab))

        testee.onBookmarksActivityResult(bookmarkUrl)

        testee.commands.test {
            val command = awaitItem()
            assertTrue(command is Command.OpenSavedSite)
            command as Command.OpenSavedSite
            TestCase.assertEquals(
                bookmarkUrl,
                command.url,
            )
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenOpenInNewTabWithSkipUrlConversionEnabledThenQueryNotConverted() = runTest {
        configureSkipUrlConversionInNewTabState(enabled = true)
        testee.onOpenInNewTabRequested(query = "query", sourceTabId = null, skipHome = false)
        verify(mockOmnibarEntryConverter, never()).convertQueryToUrl("query")
    }

    @Test
    fun whenOpenInNewTabWithSkipUrlConversionDisabledThenQueryConverted() = runTest {
        configureSkipUrlConversionInNewTabState(enabled = false)
        testee.onOpenInNewTabRequested(query = "query", sourceTabId = null, skipHome = false)
        verify(mockOmnibarEntryConverter).convertQueryToUrl("query")
    }

    @Test
    fun whenOnTabSelectedCalledWithTabIdThenSelectTabWithTheSameId() = runTest {
        val tabId = "tabId"

        testee.onTabSelected(tabId)

        verify(mockTabRepository).select(tabId)
    }

    @Test
    fun `when default browser prompts OpenMessageDialog command, then propagate it to consumers`() = runTest {
        additionalDefaultBrowserPromptsCommandsFlow.send(AdditionalDefaultBrowserPrompts.Command.OpenMessageDialog)

        testee.commands.test {
            val command = awaitItem()
            assertTrue(command is Command.ShowSetAsDefaultBrowserDialog)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `when default browser prompts OpenSystemDefaultBrowserDialog command, then propagate it to consumers`() = runTest {
        val intent: Intent = mock()
        val trigger: SetAsDefaultActionTrigger = mock()
        additionalDefaultBrowserPromptsCommandsFlow.send(AdditionalDefaultBrowserPrompts.Command.OpenSystemDefaultBrowserDialog(intent, trigger))

        testee.commands.test {
            val command = awaitItem()
            assertTrue(command is Command.ShowSystemDefaultBrowserDialog)
            command as Command.ShowSystemDefaultBrowserDialog
            TestCase.assertEquals(
                intent,
                command.intent,
            )
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `when default browser prompts OpenSystemDefaultAppsActivity command, then propagate it to consumers`() = runTest {
        val intent: Intent = mock()
        val trigger: SetAsDefaultActionTrigger = mock()
        additionalDefaultBrowserPromptsCommandsFlow.send(AdditionalDefaultBrowserPrompts.Command.OpenSystemDefaultAppsActivity(intent, trigger))

        testee.commands.test {
            val command = awaitItem()
            assertTrue(command is Command.ShowSystemDefaultAppsActivity)
            command as Command.ShowSystemDefaultAppsActivity
            TestCase.assertEquals(
                intent,
                command.intent,
            )
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `when onSetDefaultBrowserDialogShown called, then pass that information`() {
        testee.onSetDefaultBrowserDialogShown()

        verify(mockAdditionalDefaultBrowserPrompts).onMessageDialogShown()
    }

    @Test
    fun `when onSetDefaultBrowserDialogCanceled called, then pass that information`() {
        testee.onSetDefaultBrowserDialogCanceled()

        verify(mockAdditionalDefaultBrowserPrompts).onMessageDialogCanceled()
    }

    @Test
    fun `when onSetDefaultBrowserConfirmationButtonClicked called, then pass that information and dismiss dialog`() = runTest {
        testee.onSetDefaultBrowserConfirmationButtonClicked()

        verify(mockAdditionalDefaultBrowserPrompts).onMessageDialogConfirmationButtonClicked()

        testee.commands.test {
            val command = awaitItem()
            assertTrue(command is Command.DismissSetAsDefaultBrowserDialog)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `when onSetDefaultBrowserDoNotAskAgainButtonClicked called, then pass that information and dismiss dialog`() = runTest {
        testee.onSetDefaultBrowserDoNotAskAgainButtonClicked()

        verify(mockAdditionalDefaultBrowserPrompts).onMessageDialogDoNotAskAgainButtonClicked()

        testee.commands.test {
            val command = awaitItem()
            assertTrue(command is Command.DoNotAskAgainSetAsDefaultBrowserDialog)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `when onSystemDefaultBrowserDialogShown called, then pass that information`() {
        testee.onSystemDefaultBrowserDialogShown()

        verify(mockAdditionalDefaultBrowserPrompts).onSystemDefaultBrowserDialogShown()
    }

    @Test
    fun `when onSystemDefaultBrowserDialogSuccess called, then pass that information`() = runTest {
        val intent: Intent = mock()
        val trigger: SetAsDefaultActionTrigger = mock()
        additionalDefaultBrowserPromptsCommandsFlow.send(AdditionalDefaultBrowserPrompts.Command.OpenSystemDefaultBrowserDialog(intent, trigger))

        testee.onSystemDefaultBrowserDialogSuccess()

        verify(mockAdditionalDefaultBrowserPrompts).onSystemDefaultBrowserDialogSuccess(trigger)
    }

    @Test
    fun `when onSystemDefaultBrowserDialogCanceled called, then pass that information`() = runTest {
        val intent: Intent = mock()
        val trigger: SetAsDefaultActionTrigger = mock()
        additionalDefaultBrowserPromptsCommandsFlow.send(AdditionalDefaultBrowserPrompts.Command.OpenSystemDefaultBrowserDialog(intent, trigger))

        testee.onSystemDefaultBrowserDialogCanceled()

        verify(mockAdditionalDefaultBrowserPrompts).onSystemDefaultBrowserDialogCanceled(trigger)
    }

    @Test
    fun `when onSystemDefaultAppsActivityClosed called, then pass that information`() = runTest {
        val intent: Intent = mock()
        val trigger: SetAsDefaultActionTrigger = mock()
        additionalDefaultBrowserPromptsCommandsFlow.send(AdditionalDefaultBrowserPrompts.Command.OpenSystemDefaultAppsActivity(intent, trigger))

        testee.onSystemDefaultAppsActivityClosed()

        verify(mockAdditionalDefaultBrowserPrompts).onSystemDefaultAppsActivityClosed(trigger)
    }

    @Test
    fun whenOnTabsDeletedInTabSwitcherCalledThenUndoSnackbarCommandTriggered() = runTest {
        val tabIds = listOf("tab1", "tab2")
        testee.onTabsDeletedInTabSwitcher(tabIds)

        testee.commands.test {
            val command = awaitItem()
            assertTrue(command is Command.ShowUndoDeleteTabsMessage)
            command as Command.ShowUndoDeleteTabsMessage
            TestCase.assertEquals(
                tabIds,
                command.tabIds,
            )
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenOmnibarIsInEditModeTabSwipingIsDisabled() = runTest {
        initSuspendTestee()

        swipingTabsFeature.self().setRawStoredState(State(enable = true))
        val isInEditMode = true
        testee.onOmnibarEditModeChanged(isInEditMode)

        testee.viewState.test {
            val state = awaitItem()
            assertFalse(state.isTabSwipingEnabled)
        }
    }

    @Test
    fun whenOmnibarIsInNotEditModeTabSwipingIsEnabled() = runTest {
        initSuspendTestee()

        swipingTabsFeature.self().setRawStoredState(State(enable = true))
        val isInEditMode = false
        testee.onOmnibarEditModeChanged(isInEditMode)

        testee.viewState.test {
            val state = awaitItem()
            assertTrue(state.isTabSwipingEnabled)
        }
    }

    @Test
    fun whenBrowserIsNotInFullscreenModeTabSwipingIsEnabled() = runTest {
        initSuspendTestee()

        swipingTabsFeature.self().setRawStoredState(State(enable = true))

        val isFullScreen = false
        testee.onFullScreenModeChanged(isFullScreen)

        testee.viewState.test {
            val state = awaitItem()
            assertTrue(state.isTabSwipingEnabled)
        }
    }

    @Test
    fun whenBrowserIsInFullscreenModeTabSwipingIsDisabled() = runTest {
        initSuspendTestee()

        swipingTabsFeature.self().setRawStoredState(State(enable = true))
        val isFullScreen = true
        testee.onFullScreenModeChanged(isFullScreen)

        testee.viewState.test {
            val state = awaitItem()
            assertFalse(state.isTabSwipingEnabled)
        }
    }

    @Test
    fun whenOmnibarIsNotInEditModeAndBrowserIsInFullscreenModeTabSwipingIsDisabled() = runTest {
        initSuspendTestee()

        swipingTabsFeature.self().setRawStoredState(State(enable = true))
        val isFullScreen = true
        testee.onFullScreenModeChanged(isFullScreen)

        val isInEditMode = false
        testee.onOmnibarEditModeChanged(isInEditMode)

        testee.viewState.test {
            val state = awaitItem()
            assertFalse(state.isTabSwipingEnabled)
        }
    }

    @Test
    fun whenOmnibarIsInEditModeAndBrowserIsNotInFullscreenModeTabSwipingIsDisabled() = runTest {
        initSuspendTestee()

        swipingTabsFeature.self().setRawStoredState(State(enable = true))
        val isFullScreen = false
        testee.onFullScreenModeChanged(isFullScreen)

        val isInEditMode = true
        testee.onOmnibarEditModeChanged(isInEditMode)

        testee.viewState.test {
            val state = awaitItem()
            assertFalse(state.isTabSwipingEnabled)
        }
    }

    @Test
    fun whenOnBookmarksActivityResultCalledThenOpenSavedSiteCommandTriggered() = runTest {
        swipingTabsFeature.self().setRawStoredState(State(enable = false))
        val bookmarkUrl = "https://www.example.com"

        testee.onBookmarksActivityResult(bookmarkUrl)

        testee.commands.test {
            val command = awaitItem()
            assertTrue(command is Command.OpenSavedSite)
            command as Command.OpenSavedSite
            TestCase.assertEquals(
                bookmarkUrl,
                command.url,
            )
            cancelAndIgnoreRemainingEvents()
        }
    }

    // --- Fire mode: switchToMode ---

    @Test
    fun whenSwitchToRegularThenHolderUpdatedAndReturnsTrue() = runTest {
        val result = testee.switchToMode(BrowserMode.REGULAR, BrowserModeSwitchSource.EXTERNAL_LAUNCH)

        assertTrue(result)
        verify(mockBrowserModeStateHolder).switchTo(BrowserMode.REGULAR)
        verify(mockPixel).fire(
            AppPixelName.BROWSER_MODE_SWITCHED,
            mapOf(PixelParameter.BROWSER_MODE to "regular", PixelParameter.SOURCE to "external_launch"),
        )
    }

    @Test
    fun whenSwitchToRegularThenAvailabilityNotConsulted() = runTest {
        clearInvocations(mockFireModeAvailability)

        testee.switchToMode(BrowserMode.REGULAR, BrowserModeSwitchSource.EXTERNAL_LAUNCH)

        verifyNoInteractions(mockFireModeAvailability)
    }

    @Test
    fun whenSwitchToFireAndAvailableThenHolderUpdatedAndReturnsTrue() = runTest {
        mockFireModeAvailability.stub { onBlocking { isAvailable() }.thenReturn(true) }

        val result = testee.switchToMode(BrowserMode.FIRE, BrowserModeSwitchSource.NEW_TAB)

        assertTrue(result)
        verify(mockBrowserModeStateHolder).switchTo(BrowserMode.FIRE)
        verify(mockPixel).fire(
            AppPixelName.BROWSER_MODE_SWITCHED,
            mapOf(PixelParameter.BROWSER_MODE to "fire", PixelParameter.SOURCE to "new_tab"),
        )
    }

    @Test
    fun whenSwitchToFireAndUnavailableThenHolderNotUpdatedAndReturnsFalse() = runTest {
        mockFireModeAvailability.stub { onBlocking { isAvailable() }.thenReturn(false) }

        val result = testee.switchToMode(BrowserMode.FIRE, BrowserModeSwitchSource.NEW_TAB)

        assertFalse(result)
        verify(mockBrowserModeStateHolder, never()).switchTo(any())
        verify(mockPixel, never()).fire(eq(AppPixelName.BROWSER_MODE_SWITCHED), any(), any(), any())
    }

    @Test
    fun whenNoDuckAiTabThenNoEmptyTabFound() = runTest {
        givenTabs(webTab)

        assertNull(testee.findEmptyDuckAiTabId())
    }

    @Test
    fun whenEmptyDuckAiTabExistsThenItsIdIsReturned() = runTest {
        givenTabs(webTab, emptyDuckAiTab)

        assertEquals("empty", testee.findEmptyDuckAiTabId())
    }

    @Test
    fun whenSelectedTabIsEmptyDuckAiTabThenItIsPreferred() = runTest {
        givenTabs(emptyDuckAiTab, otherEmptyDuckAiTab, selected = otherEmptyDuckAiTab)

        assertEquals("other-empty", testee.findEmptyDuckAiTabId())
    }

    @Test
    fun whenSelectedTabIsNotEmptyThenFirstEmptyDuckAiTabIsReturned() = runTest {
        givenTabs(webTab, emptyDuckAiTab, otherEmptyDuckAiTab, selected = webTab)

        assertEquals("empty", testee.findEmptyDuckAiTabId())
    }

    @Test
    fun whenDuckAiTabHasChatIdThenItIsIgnored() = runTest {
        givenTabs(TabEntity(tabId = "chat", url = "https://duck.ai/?chatID=abc"))

        assertNull(testee.findEmptyDuckAiTabId())
    }

    @Test
    fun whenDuckAiTabIsInVoiceModeThenItIsIgnored() = runTest {
        givenTabs(TabEntity(tabId = "voice", url = "https://duck.ai/?mode=voice-mode"))

        assertNull(testee.findEmptyDuckAiTabId())
    }

    @Test
    fun whenOnlyDuckAiWebSettingsIsOpenThenThereIsNoEmptyChatTab() = runTest {
        val settings = TabEntity(tabId = "settings", url = "https://duck.ai?settings=open")
        givenTabs(settings, selected = settings)

        assertNull(testee.findEmptyDuckAiTabId())
    }

    @Test
    fun whenSelectedTabHasPendingPromptThenTheEmptyChatTabIsReturned() = runTest {
        val prompt = TabEntity(tabId = "pending-prompt", url = "https://duck.ai/?q=hello&prompt=1")
        givenTabs(prompt, emptyDuckAiTab, selected = prompt)

        assertEquals("empty", testee.findEmptyDuckAiTabId())
    }

    @Test
    fun whenNoNewTabPageIsOpenThenNoEmptyNewTabPageIsFound() = runTest {
        givenTabs(webTab, emptyDuckAiTab)

        assertNull(testee.findEmptyNewTabPageTabId())
    }

    @Test
    fun whenNewTabPageIsOpenThenItsIdIsReturned() = runTest {
        givenTabs(webTab, TabEntity(tabId = "ntp", url = null), emptyDuckAiTab)

        assertEquals("ntp", testee.findEmptyNewTabPageTabId())
    }

    @Test
    fun whenNewTabPageWasOpenedFromAnotherTabThenItIsNotReused() = runTest {
        givenTabs(TabEntity(tabId = "child-ntp", url = "", sourceTabId = "web"), webTab)

        assertNull(testee.findEmptyNewTabPageTabId())
    }

    @Test
    fun whenAboutBlankPopupOutlivedItsOpenerThenItIsNotReusedAsNewTabPage() = runTest {
        givenTabs(TabEntity(tabId = "popup", url = "", title = "about:blank"), TabEntity(tabId = "ntp", url = null), webTab)

        assertEquals("ntp", testee.findEmptyNewTabPageTabId())
    }

    @Test
    fun whenOlderNewTabPageIsInactiveThenActiveOneIsReused() = runTest {
        givenTabs(TabEntity(tabId = "inactive-ntp", url = null), webTab, TabEntity(tabId = "ntp", url = null))
        inactiveTabs.givenInactive("inactive-ntp")

        assertEquals("ntp", testee.findEmptyNewTabPageTabId())
    }

    @Test
    fun whenOnlyNewTabPageIsInactiveThenItIsNotReused() = runTest {
        givenTabs(TabEntity(tabId = "inactive-ntp", url = null), webTab)
        inactiveTabs.givenInactive("inactive-ntp")

        assertNull(testee.findEmptyNewTabPageTabId())
    }

    private suspend fun givenTabs(vararg tabs: TabEntity, selected: TabEntity? = null) {
        whenever(mockDuckChat.isDuckChatUrl(any())).thenAnswer { (it.getArgument<Uri>(0)).host == "duck.ai" }
        whenever(mockTabRepository.getTabs()).thenReturn(tabs.toList())
        whenever(mockTabRepository.getSelectedTab()).thenReturn(selected)
    }

    private val webTab = TabEntity(tabId = "web", url = "https://example.com")
    private val emptyDuckAiTab = TabEntity(tabId = "empty", url = "https://duck.ai/?native-input=true")
    private val otherEmptyDuckAiTab = TabEntity(tabId = "other-empty", url = "https://duck.ai/")

    private fun initTestee() {
        testee = BrowserViewModel(
            tabRepository = mockTabRepository,
            queryUrlConverter = mockOmnibarEntryConverter,
            dataClearer = mockAutomaticDataClearer,
            appEnjoymentPromptEmitter = mockAppEnjoymentPromptEmitter,
            appEnjoymentUserEventRecorder = mockAppEnjoymentUserEventRecorder,
            defaultBrowserDetector = mockDefaultBrowserDetector,
            dispatchers = coroutinesTestRule.testDispatcherProvider,
            pixel = mockPixel,
            skipUrlConversionOnNewTabFeature = skipUrlConversionOnNewTabFeature,
            additionalDefaultBrowserPrompts = mockAdditionalDefaultBrowserPrompts,
            swipingTabsFeature = swipingTabsFeatureProvider,
            ntpAfterIdleManager = mockNtpAfterIdleManager,
            androidBrowserConfigFeature = fakeAndroidBrowserConfigFeature,
            browserModeStateHolder = mockBrowserModeStateHolder,
            fireModeAvailability = mockFireModeAvailability,
            browserMode = browserMode,
            duckAiSessionCallback = mockDuckAiSessionCallback,
            duckChat = mockDuckChat,
            youTubeShortcutExperimentMetrics = mockYouTubeShortcutExperimentMetrics,
            inactiveTabs = inactiveTabs,
        )
    }

    private suspend fun initSuspendTestee() {
        whenever(mockTabRepository.add()).thenReturn(TAB_ID)
        whenever(mockOmnibarEntryConverter.convertQueryToUrl(any(), any(), any(), any())).then { it.arguments.first() }

        testee = BrowserViewModel(
            tabRepository = mockTabRepository,
            queryUrlConverter = mockOmnibarEntryConverter,
            dataClearer = mockAutomaticDataClearer,
            appEnjoymentPromptEmitter = mockAppEnjoymentPromptEmitter,
            appEnjoymentUserEventRecorder = mockAppEnjoymentUserEventRecorder,
            defaultBrowserDetector = mockDefaultBrowserDetector,
            dispatchers = coroutinesTestRule.testDispatcherProvider,
            pixel = mockPixel,
            skipUrlConversionOnNewTabFeature = skipUrlConversionOnNewTabFeature,
            additionalDefaultBrowserPrompts = mockAdditionalDefaultBrowserPrompts,
            swipingTabsFeature = swipingTabsFeatureProvider,
            ntpAfterIdleManager = mockNtpAfterIdleManager,
            androidBrowserConfigFeature = fakeAndroidBrowserConfigFeature,
            browserModeStateHolder = mockBrowserModeStateHolder,
            fireModeAvailability = mockFireModeAvailability,
            browserMode = browserMode,
            duckAiSessionCallback = mockDuckAiSessionCallback,
            duckChat = mockDuckChat,
            youTubeShortcutExperimentMetrics = mockYouTubeShortcutExperimentMetrics,
            inactiveTabs = inactiveTabs,
        )
    }

    private fun configureSkipUrlConversionInNewTabState(enabled: Boolean) {
        skipUrlConversionOnNewTabFeature.self().setRawStoredState(State(enable = enabled))
    }

    @Test
    fun whenSendPixelEventForLandscapeOrientationThenPixelsAreFired() = runTest {
        testee.sendPixelEventForLandscapeOrientation()

        verify(mockPixel).fire(AppPixelName.PRODUCT_TELEMETRY_SURFACE_LANDSCAPE_ORIENTATION_USED)
        verify(mockPixel).fire(AppPixelName.PRODUCT_TELEMETRY_SURFACE_LANDSCAPE_ORIENTATION_USED_DAILY, type = Daily())
    }

    companion object {
        const val TAB_ID = "TAB_ID"
    }

    @Test
    fun whenSomeTabsAreInactiveThenPagerSkipsThem() = runTest {
        val emitted = mutableListOf<List<String>>()
        backgroundScope.launch { testee.tabsFlow.map { tabs -> tabs.map { it.tabId } }.toList(emitted) }
        tabsFlow.emit(listOf(TabEntity(tabId = "t1", position = 0), TabEntity(tabId = "t2", position = 1), TabEntity(tabId = "t3", position = 2)))
        runCurrent()

        inactiveTabs.givenInactive("t2")
        runCurrent()

        assertEquals(listOf(listOf("t1", "t2", "t3"), listOf("t1", "t3")), emitted)
    }

    @Test
    fun whenOnlyInactiveTabsAreLeftThenPagerIsEmpty() = runTest {
        inactiveTabs.givenInactive("t1", "t2")
        val emitted = mutableListOf<List<String>>()
        backgroundScope.launch { testee.tabsFlow.map { tabs -> tabs.map { it.tabId } }.toList(emitted) }

        tabsFlow.emit(listOf(TabEntity(tabId = "t1", position = 0), TabEntity(tabId = "t2", position = 1)))
        runCurrent()

        assertEquals(listOf(emptyList<String>()), emitted)
    }

    @Test
    fun whenOnlyInactiveTabsAreLeftWithoutSwipingThenDefaultTabIsAdded() = runTest {
        // Same wiring as BrowserActivity when swiping is off.
        testee.activeTabs.observeForever { launch { testee.onTabsUpdated(it) } }
        tabsFlow.emit(listOf(TabEntity(tabId = "t1", position = 0), TabEntity(tabId = "t2", position = 1)))
        runCurrent()
        inactiveTabs.givenInactive("t1")
        runCurrent()
        verify(mockTabRepository, never()).addDefaultTab()

        inactiveTabs.givenInactive("t1", "t2")
        runCurrent()

        verify(mockTabRepository).addDefaultTab()
    }
}
