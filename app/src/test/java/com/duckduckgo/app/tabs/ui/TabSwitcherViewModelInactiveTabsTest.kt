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

package com.duckduckgo.app.tabs.ui

import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.duckduckgo.app.browser.api.WebViewCapabilityChecker
import com.duckduckgo.app.browser.api.WebViewCapabilityChecker.WebViewCapability.DeleteBrowsingData
import com.duckduckgo.app.global.db.AppDatabase
import com.duckduckgo.app.pixels.BrowserModeSwitchSource
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Count
import com.duckduckgo.app.tabs.TabManagerFeatureFlags
import com.duckduckgo.app.tabs.db.TabsDao
import com.duckduckgo.app.tabs.inactive.FakeCurrentTimeProvider
import com.duckduckgo.app.tabs.inactive.FakeInactiveTabsPolicy
import com.duckduckgo.app.tabs.inactive.FakeInactiveTabsSettingsStore
import com.duckduckgo.app.tabs.inactive.InactiveTabs
import com.duckduckgo.app.tabs.inactive.InactiveTabsPolicy
import com.duckduckgo.app.tabs.inactive.InactiveTabsRule.MoveAfter
import com.duckduckgo.app.tabs.inactive.InactiveTabsRule.NeverMove
import com.duckduckgo.app.tabs.inactive.InactiveTabsRule.Unavailable
import com.duckduckgo.app.tabs.inactive.NOW
import com.duckduckgo.app.tabs.inactive.RealInactiveTabs
import com.duckduckgo.app.tabs.model.TabDataRepository
import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.app.tabs.model.TabSelectionEntity
import com.duckduckgo.app.tabs.model.TabSwitcherData
import com.duckduckgo.app.tabs.model.TabSwitcherData.LayoutType.LIST
import com.duckduckgo.app.tabs.model.TabSwitcherData.UserState.EXISTING
import com.duckduckgo.app.tabs.store.TabSwitcherDataStore
import com.duckduckgo.app.tabs.ui.TabSwitcherItem.InactiveTabsBanner
import com.duckduckgo.app.tabs.ui.TabSwitcherItem.TrackersAnimationInfoPanel
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.Command
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.ViewState
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.ViewState.Mode.Selection
import com.duckduckgo.app.trackerdetection.WebTrackersBlockedHistory
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.browsermode.api.BrowserModeDataProvider
import com.duckduckgo.browsermode.api.BrowserModeStateHolder
import com.duckduckgo.browsermode.api.FireModeAvailability
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.test.InstantSchedulersRule
import com.duckduckgo.duckchat.api.DuckAiFeatureState
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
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
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

/** Runs the view model with the real tab repository and inactive tabs on a real database. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class TabSwitcherViewModelInactiveTabsTest {

    @get:Rule
    val instantTaskExecutorRule = InstantTaskExecutorRule()

    @get:Rule
    val schedulers = InstantSchedulersRule()

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val policy = FakeInactiveTabsPolicy(MoveAfter(21, NOW.minusDays(21)))
    private val settings = FakeInactiveTabsSettingsStore()
    private val timeProvider = FakeCurrentTimeProvider()
    private val pixel: Pixel = mock()
    private val webViewCapabilityChecker: WebViewCapabilityChecker = mock()
    private val isTrackersPanelHidden = MutableStateFlow(true)
    private val mode = MutableStateFlow(BrowserMode.REGULAR)
    private val commands = mutableListOf<Command>()

    private lateinit var regularDb: AppDatabase
    private lateinit var fireDb: AppDatabase
    private lateinit var dao: TabsDao
    private lateinit var testee: TabSwitcherViewModel

    @Before
    fun setup() {
        regularDb = database()
        fireDb = database()
        dao = regularDb.tabsDao()
    }

    @After
    fun tearDown() {
        if (::testee.isInitialized) testee.viewModelScope.cancel()
        regularDb.close()
        fireDb.close()
    }

    @Test
    fun whenTabsAreInactiveThenGridShowsActiveTabsUnderTheTrackersPanelAndTheBanner() = test {
        givenTabs(inactive("old1"), active("a"), inactive("old2"), active("b"), selected = "b")
        isTrackersPanelHidden.value = false
        openSwitcher()

        val items = state().tabSwitcherItems
        assertTrue(items[0] is TrackersAnimationInfoPanel)
        assertEquals(InactiveTabsBanner(listOf("old1", "old2"), thresholdDays = 21, canDeleteSiteData = true), items[1])
        assertEquals(listOf("a", "b"), items.drop(2).map { it.id })
    }

    @Test
    fun whenNoTabIsInactiveThenNoBanner() = test {
        givenTabs(active("a"), active("b"), selected = "b")
        openSwitcher()

        assertNull(state().inactiveTabsBanner)
        assertEquals(listOf("a", "b"), gridTabIds())
    }

    @Test
    fun whenFeatureIsOffThenEveryTabIsInTheGridAndTheTabCountHasNoLabel() = test {
        policy.currentRule.value = Unavailable
        givenTabs(inactive("old"), active("a"), selected = "a")
        openSwitcher()

        assertNull(state().inactiveTabsBanner)
        assertEquals(listOf("old", "a"), gridTabIds())
        assertEquals(2, state().regularTabCount)
        assertFalse(state().isRegularTabCountLabelled)
    }

    @Test
    fun whenTabsNeverMoveThenEveryTabIsInTheGridAndTheTabCountHasALabel() = test {
        policy.currentRule.value = NeverMove
        givenTabs(inactive("old"), active("a"), selected = "a")
        openSwitcher()

        assertEquals(listOf("old", "a"), gridTabIds())
        assertTrue(state().isRegularTabCountLabelled)
    }

    @Test
    fun whenInFireModeThenNoBannerAndNoTip() = test {
        givenTabs(inactive("old"), active("a"), selected = "a")
        fireDb.tabsDao().insertTab(inactive("fire"))
        mode.value = BrowserMode.FIRE
        openSwitcher()

        assertNull(state().inactiveTabsBanner)
        assertEquals(listOf("fire"), gridTabIds())
        assertFalse(settings.firstTimeTipShown.value)
    }

    @Test
    fun whenOnlyInactiveTabsAreLeftThenTheBannerIsTheOnlyItem() = test {
        givenTabs(inactive("old"), active("a"), selected = "a")
        openSwitcher()

        testee.onCloseAllTabsConfirmed()

        assertEquals(listOf<TabSwitcherItem>(InactiveTabsBanner(listOf("old"), 21, true)), state().tabSwitcherItems)
    }

    @Test
    fun whenATabIsDraggedPastOthersThenActiveTabsEndUpInTheOrderShown() = test {
        givenTabs(inactive("old1"), active("a"), inactive("old2"), active("b"), active("c"), selected = "a")
        openSwitcher()

        testee.onTabMoved(0, 1)
        testee.onTabMoved(1, 2)
        assertEquals(listOf("b", "c", "a"), dao.tabs().map { it.tabId }.filterNot { it.startsWith("old") })
        testee.onTabMoved(2, 0)
        testee.onTabMoved(0, 1)

        assertEquals(listOf("b", "a", "c"), gridTabIds())
        assertEquals(listOf("old1", "old2"), banner().tabIds)
    }

    @Test
    fun whenAllTabsAreSelectedThenOnlyActiveTabsAre() = test {
        givenTabs(inactive("old"), active("a"), active("b"), selected = "a")
        openSwitcher()

        testee.onSelectAllTabs()

        assertEquals(listOf("a", "b"), (state().mode as Selection).selectedTabs)
        assertNull(state().inactiveTabsBanner)
        assertTrue(state().dynamicInterface.isDeselectAllVisible)
    }

    @Test
    fun whenASelectedTabBecomesInactiveThenItLeavesTheSelection() = test {
        givenTabs(active("aging", daysAgo = 10), active("a"), active("b"), selected = "a")
        openSwitcher()
        testee.onSelectAllTabs()
        state()

        policy.currentRule.value = MoveAfter(7, NOW.minusDays(7))

        assertEquals(listOf("a", "b"), (state().mode as Selection).selectedTabs)
        testee.onCloseSelectedTabsRequested()
        assertEquals(Command.CloseAllTabsRequest(2), commands.last())
    }

    @Test
    fun whenAllTabsAreClosedThenOnlyActiveTabsAreClosed() = test {
        givenTabs(inactive("old"), active("a"), active("b"), selected = "a")
        openSwitcher()

        testee.onCloseAllTabsRequested()
        testee.onCloseAllTabsConfirmed()

        assertEquals(Command.CloseAllTabsRequest(2), commands[0])
        assertEquals(Command.CloseAndShowUndoMessage(listOf("a", "b")), commands[1])
        assertEquals(listOf("a", "b"), deletableTabIds())
    }

    @Test
    fun whenBannerIsSwipedThenInactiveTabsAreHiddenAndUndoIsOffered() = test {
        givenTabs(inactive("old1"), inactive("old2"), active("a"), selected = "a")
        openSwitcher()

        testee.onInactiveTabsBannerSwiped(banner())

        assertNull(state().inactiveTabsBanner)
        assertEquals(listOf("a"), gridTabIds())
        assertEquals(listOf("old1", "old2"), deletableTabIds())
        assertEquals(listOf<Command>(Command.ShowUndoCloseInactiveTabsMessage(listOf("old1", "old2"))), commands)
        verifyPixel("inactive_tabs_closed", mapOf("source" to "banner_swipe", "count_bucket" to "2_5"))
    }

    @Test
    fun whenClosedFromTheMenuThenOnlyTabsStillInactiveAreClosed() = test {
        givenTabs(inactive("old1"), inactive("old2"), active("a"), selected = "a")
        openSwitcher()
        val menuBanner = banner()
        dao.updateTabLastAccess("old1", NOW)

        testee.onInactiveTabsBannerActionSelected(menuBanner, InactiveTabsBannerAction.CLOSE)

        assertEquals(listOf("old1", "a"), gridTabIds())
        assertEquals(listOf("old2"), deletableTabIds())
        verifyPixel("inactive_tabs_closed", mapOf("source" to "banner_menu", "count_bucket" to "1"))
    }

    @Test
    fun whenNoneIsStillInactiveThenNothingIsClosed() = test {
        givenTabs(inactive("old"), active("a"), selected = "a")
        openSwitcher()
        val staleBanner = banner()
        dao.updateTabLastAccess("old", NOW)

        testee.onInactiveTabsBannerSwiped(staleBanner)

        assertEquals(listOf("old", "a"), gridTabIds())
        assertTrue(commands.isEmpty())
    }

    @Test
    fun whenUndoneThenTheBannerIsBackAndTabsClosedSeparatelyStayClosed() = test {
        givenTabs(inactive("old1"), inactive("old2"), active("a"), active("b"), active("c"), selected = "a")
        openSwitcher()
        testee.onCloseTabsConfirmed(listOf("b"))
        testee.onInactiveTabsBannerSwiped(banner())
        state()

        testee.onUndoCloseInactiveTabs(listOf("old1", "old2"))

        assertEquals(listOf("old1", "old2"), banner().tabIds)
        assertEquals(listOf("a", "c"), gridTabIds())
        assertEquals(listOf("b"), deletableTabIds())
        verifyPixel("inactive_tabs_close_undone", mapOf("source" to "banner_swipe"))
    }

    @Test
    fun whenUndoExpiresThenOnlyTheseTabsAreDeleted() = test {
        givenTabs(inactive("old1"), inactive("old2"), active("a"), active("b"), active("c"), selected = "a")
        openSwitcher()
        testee.onCloseTabsConfirmed(listOf("b"))
        testee.onInactiveTabsBannerSwiped(banner())
        state()

        testee.onUndoCloseInactiveTabsExpired(listOf("old1", "old2"))
        state()

        assertEquals(listOf("b"), deletableTabIds())
        assertNull(dao.tab("old1"))
        assertNull(dao.tab("old2"))
    }

    @Test
    fun whenUndoIsReplacedThenTabsStayHiddenUntilTheSwitcherCloses() = test {
        givenTabs(inactive("old"), active("a"), active("b"), active("c"), selected = "a")
        openSwitcher()
        testee.onInactiveTabsBannerSwiped(banner())
        testee.onCloseTabsConfirmed(listOf("b"))
        testee.onUndoCloseInactiveTabsReplaced(listOf("old"))

        assertNull(state().inactiveTabsBanner)
        assertEquals(listOf("old", "b"), deletableTabIds())

        testee.purgeDeletableTabs()

        assertEquals(listOf("a", "c"), dao.tabs().map { it.tabId })
        assertTrue(deletableTabIds().isEmpty())
    }

    @Test
    fun whenTabsAreClosedInTheViewThenUndoIsOffered() = test {
        givenTabs(inactive("old"), active("a"), selected = "a")
        openSwitcher()
        dao.markTabsAsDeletable(listOf("old"))

        testee.onInactiveTabsClosedInView(listOf("old"))

        assertEquals(listOf<Command>(Command.ShowUndoCloseInactiveTabsMessage(listOf("old"))), commands)
        verifyPixel("inactive_tabs_closed", mapOf("source" to "view_button", "count_bucket" to "1"))
        testee.onUndoCloseInactiveTabs(listOf("old"))
        assertEquals(listOf("old"), banner().tabIds)
        verifyPixel("inactive_tabs_close_undone", mapOf("source" to "view_button"))
    }

    @Test
    fun whenOneTabIsClosedInTheViewThenUndoIsOfferedWithoutClosedAllPixels() = test {
        givenTabs(inactive("old"), active("a"), selected = "a")
        openSwitcher()
        dao.markTabsAsDeletable(listOf("old"))

        testee.onInactiveTabClosedInView("old")

        assertEquals(listOf<Command>(Command.ShowUndoCloseInactiveTabsMessage(listOf("old"))), commands)
        testee.onUndoCloseInactiveTabs(listOf("old"))
        assertEquals(listOf("old"), banner().tabIds)
        verify(pixel, never()).fire(eq("inactive_tabs_closed_count"), any(), any(), any())
        verify(pixel, never()).fire(eq("inactive_tabs_close_undone_count"), any(), any(), any())
    }

    @Test
    fun whenATabIsOpenedInTheViewThenTheSwitcherClosesWithoutSelectingItAgain() = test {
        givenTabs(inactive("old"), active("a"), selected = "a")
        openSwitcher()

        testee.onInactiveTabOpenedInView("old")

        assertEquals(listOf<Command>(Command.CloseAndSelectTab("old")), commands)
        assertEquals("a", dao.selectedTab()!!.tabId)
    }

    @Test
    fun whenTheViewClosedNothingThenNothingIsOffered() = test {
        givenTabs(active("a"), selected = "a")
        openSwitcher()

        testee.onInactiveTabsClosedInView(emptyList())

        assertTrue(commands.isEmpty())
    }

    @Test
    fun whenRecreatedWhileUndoIsOfferedThenItIsOfferedAgain() = test {
        givenTabs(inactive("old"), active("a"), selected = "a")
        openSwitcher()
        testee.onInactiveTabsBannerSwiped(banner())
        state()
        commands.clear()

        testee.onSwitcherRecreated()

        assertEquals(listOf<Command>(Command.ShowUndoCloseInactiveTabsMessage(listOf("old"))), commands)
    }

    @Test
    fun whenRecreatedAfterUndoIsOverThenItIsNotOfferedAgain() = test {
        val endings = listOf<(List<String>) -> Unit>(
            { testee.onUndoCloseInactiveTabs(it) },
            { testee.onUndoCloseInactiveTabsReplaced(it) },
            { testee.onUndoCloseInactiveTabsExpired(it) },
            { testee.onBrowserModeToggled(BrowserMode.FIRE, BrowserModeSwitchSource.TAB_SWITCHER_TOGGLE) },
        )
        givenTabs(active("a"), selected = "a")
        openSwitcher()

        endings.forEach { end ->
            testee.onInactiveTabsClosedInView(listOf("old"))
            end(listOf("old"))
            state()
            commands.clear()

            testee.onSwitcherRecreated()

            assertTrue(commands.isEmpty())
        }
    }

    @Test
    fun whenRestoredThenTabsAreActiveAndTheSelectedTabStaysTheMostRecent() = test {
        givenTabs(inactive("old1"), inactive("old2"), active("a", daysAgo = 1), selected = "a")
        openSwitcher()

        testee.onInactiveTabsBannerActionSelected(banner(), InactiveTabsBannerAction.RESTORE)

        assertNull(state().inactiveTabsBanner)
        assertEquals(listOf("old1", "old2", "a"), gridTabIds())
        assertEquals("a", dao.tabs().maxByOrNull { it.lastAccessTime!! }!!.tabId)
        verifyPixel("inactive_tabs_restored_all", mapOf("count_bucket" to "2_5"))
    }

    @Test
    fun whenDeleteIsChosenThenTheFireDialogIsShownForTheTabsStillInactive() = test {
        givenTabs(inactive("old1"), inactive("old2"), active("a"), selected = "a")
        openSwitcher()
        val menuBanner = banner()
        dao.updateTabLastAccess("old1", NOW)

        testee.onInactiveTabsBannerActionSelected(menuBanner, InactiveTabsBannerAction.DELETE)
        state()

        assertEquals(listOf<Command>(Command.ShowInactiveTabsFireDialog(listOf("old2"))), commands)
        verifyPixel("inactive_tabs_fire_shown", mapOf("source" to "banner_menu"))
    }

    @Test
    fun whenSiteDataCannotBeDeletedThenDeleteIsNotAvailable() = test {
        givenTabs(inactive("old"), active("a"), selected = "a")
        openSwitcher(canDeleteSiteData = false)

        assertEquals(
            listOf(InactiveTabsBannerAction.RESTORE, InactiveTabsBannerAction.CLOSE, InactiveTabsBannerAction.SETTINGS),
            banner().availableActions,
        )
    }

    @Test
    fun whenBannerIsTappedOrSettingsChosenThenTheScreenOpens() = test {
        givenTabs(inactive("old"), active("a"), selected = "a")
        openSwitcher()

        testee.onInactiveTabsBannerClicked()
        testee.onInactiveTabsBannerActionSelected(banner(), InactiveTabsBannerAction.SETTINGS)

        assertEquals(listOf(Command.OpenInactiveTabs, Command.OpenInactiveTabsSettings), commands)
    }

    @Test
    fun whenBannerIsSeenSeveralTimesThenItIsReportedOnce() = test {
        givenTabs(inactive("old"), active("a"), selected = "a")
        openSwitcher()

        testee.onInactiveTabsBannerVisible()
        testee.onInactiveTabsBannerVisible()

        verifyPixel("inactive_tabs_banner_shown", mapOf("count_bucket" to "1"))
    }

    @Test
    fun whenMenuIsShownThenItIsReportedAndTheTipIsGone() = test {
        givenTabs(inactive("old"), active("a"), selected = "a")
        openSwitcher()
        assertEquals(1, state().inactiveTabsTipCount)

        testee.onInactiveTabsBannerMenuShown()

        assertNull(state().inactiveTabsTipCount)
        verifyPixel("inactive_tabs_banner_menu_shown")
    }

    @Test
    fun whenTabsAreInactiveForTheFirstTimeThenTheTipIsShownOnce() = test {
        givenTabs(inactive("old1"), inactive("old2"), active("a"), selected = "a")
        openSwitcher()

        assertEquals(2, state().inactiveTabsTipCount)
        assertTrue(settings.firstTimeTipShown.value)
        verifyPixel("inactive_tabs_tip_shown", mapOf("count_bucket" to "2_5"))

        testee.viewModelScope.cancel()
        openSwitcher()
        assertNull(state().inactiveTabsTipCount)
    }

    @Test
    fun whenNoTabIsInactiveThenTheTipIsKeptForLater() = test {
        givenTabs(active("aging", daysAgo = 10), active("a"), selected = "a")
        openSwitcher()
        assertNull(state().inactiveTabsTipCount)
        assertFalse(settings.firstTimeTipShown.value)

        policy.currentRule.value = MoveAfter(7, NOW.minusDays(7))

        assertEquals(1, state().inactiveTabsTipCount)
    }

    @Test
    fun whenSelectingTabsThenTheTipIsHidden() = test {
        givenTabs(inactive("old"), active("a"), selected = "a")
        openSwitcher()
        state()

        testee.onSelectionModeRequested()
        assertNull(state().inactiveTabsTipCount)

        testee.onEmptyAreaClicked()
        assertEquals(1, state().inactiveTabsTipCount)
    }

    @Test
    fun whenShowMeIsTappedThenTheSwitcherScrollsToTheBannerAndTheTipIsGone() = test {
        givenTabs(inactive("old"), active("a"), selected = "a")
        openSwitcher()
        state()

        testee.onInactiveTabsTipShowMeClicked()

        assertEquals(listOf<Command>(Command.ScrollToInactiveTabsBanner), commands)
        assertNull(state().inactiveTabsTipCount)
        verifyPixel("inactive_tabs_tip_show_me")
    }

    @Test
    fun whenSwitcherOpensThenTheTimeIsReadAgain() = test {
        val inactiveTabs = FakeInactiveTabs()

        openSwitcher(inactiveTabs = inactiveTabs)

        assertEquals(1, inactiveTabs.refreshCount)
    }

    private fun test(body: suspend TestScope.() -> Unit) = coroutineRule.testScope.runTest { body() }

    private fun TestScope.state(): ViewState {
        advanceUntilIdle()
        return testee.viewState.value
    }

    private fun TestScope.banner(): InactiveTabsBanner = state().inactiveTabsBanner!!

    private fun TestScope.gridTabIds(): List<String> = state().tabs.map { it.id }

    private fun TestScope.deletableTabIds(): List<String> {
        advanceUntilIdle()
        return dao.getDeletableTabIds()
    }

    private fun verifyPixel(
        name: String,
        parameters: Map<String, String> = emptyMap(),
    ) {
        verify(pixel).fire(eq("${name}_count"), eq(parameters), any(), eq(Count))
    }

    private suspend fun TestScope.openSwitcher(
        canDeleteSiteData: Boolean = true,
        inactiveTabs: InactiveTabs =
            RealInactiveTabs(dao, policy, timeProvider, coroutineRule.testDispatcherProvider),
    ) {
        whenever(webViewCapabilityChecker.isSupported(DeleteBrowsingData)).thenReturn(canDeleteSiteData)
        val regularRepository = repository(regularDb.tabsDao(), BrowserMode.REGULAR, policy)
        val fireRepository = repository(fireDb.tabsDao(), BrowserMode.FIRE, null)
        val repositories: BrowserModeDataProvider<TabRepository> = mock()
        whenever(repositories.forMode(BrowserMode.REGULAR)).thenReturn(regularRepository)
        whenever(repositories.forMode(BrowserMode.FIRE)).thenReturn(fireRepository)
        val modeStateHolder: BrowserModeStateHolder = mock()
        whenever(modeStateHolder.currentMode).thenReturn(mode)
        val fireModeAvailability: FireModeAvailability = mock()
        whenever(fireModeAvailability.isAvailable()).thenReturn(true)
        val duckAiFeatureState: DuckAiFeatureState = mock()
        whenever(duckAiFeatureState.showOmnibarShortcutOnNtpAndOnFocus).thenReturn(MutableStateFlow(false))
        val switcherDataStore: TabSwitcherDataStore = mock()
        whenever(switcherDataStore.isTrackersAnimationInfoTileHidden()).thenReturn(isTrackersPanelHidden)
        val trackersBlockedHistory: WebTrackersBlockedHistory = mock()
        whenever(trackersBlockedHistory.trackerCountForLast7Days()).thenReturn(0)
        val tabTitleResolver: TabTitleResolver = mock()
        whenever(tabTitleResolver.resolveTitle(any(), any())).thenReturn("")

        testee = TabSwitcherViewModel(
            tabRepositoryProvider = repositories,
            browserModeStateHolder = modeStateHolder,
            fireModeAvailability = fireModeAvailability,
            dispatcherProvider = coroutineRule.testDispatcherProvider,
            pixel = pixel,
            swipingTabsFeature = mock(),
            duckChat = mock(),
            duckAiFeatureState = duckAiFeatureState,
            webTrackersBlockedHistory = trackersBlockedHistory,
            tabSwitcherDataStore = switcherDataStore,
            faviconManager = mock(),
            savedSitesRepository = mock(),
            trackersAnimationInfoPanelPixels = mock(),
            omnibarRepository = mock(),
            tabTitleResolver = tabTitleResolver,
            duckAiSessionCallback = mock(),
            appCoroutineScope = coroutineRule.testScope,
            fireTabsPromos = mock(),
            remoteMessageModel = mock(),
            tabManagerFeatureFlags = FakeFeatureToggleFactory.create(TabManagerFeatureFlags::class.java),
            newTabTransitionConfigProvider = mock(),
            inactiveTabs = inactiveTabs,
            inactiveTabsSettings = settings,
            webViewCapabilityChecker = webViewCapabilityChecker,
        )
        commands.clear()
        testee.command.observeForever { commands += it }
        backgroundScope.launch(coroutineRule.testDispatcher) { testee.viewState.collect {} }
        advanceUntilIdle()
    }

    private fun givenTabs(
        vararg tabs: TabEntity,
        selected: String,
    ) {
        tabs.forEachIndexed { index, tab -> dao.insertTab(tab.copy(position = index)) }
        dao.insertTabSelection(TabSelectionEntity(tabId = selected))
    }

    private fun active(
        tabId: String,
        daysAgo: Long = 0,
    ) = TabEntity(tabId, url = "https://$tabId.com", lastAccessTime = NOW.minusDays(daysAgo))

    private fun inactive(tabId: String) = active(tabId, daysAgo = 60)

    private fun database(): AppDatabase =
        Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .build()

    private fun repository(
        tabsDao: TabsDao,
        browserMode: BrowserMode,
        policy: InactiveTabsPolicy?,
    ): TabRepository {
        val switcherDataStore: TabSwitcherDataStore = mock()
        whenever(switcherDataStore.data).thenReturn(flowOf(TabSwitcherData(EXISTING, LIST)))
        return TabDataRepository(
            tabsDao = tabsDao,
            siteFactory = mock(),
            webViewPreviewPersister = mock(),
            faviconManager = mock(),
            tabSwitcherDataStore = switcherDataStore,
            timeProvider = timeProvider,
            appCoroutineScope = coroutineRule.testScope,
            dispatchers = coroutineRule.testDispatcherProvider,
            adClickManager = mock(),
            webViewSessionStorage = mock(),
            tabManagerFeatureFlags = FakeFeatureToggleFactory.create(TabManagerFeatureFlags::class.java),
            duckChatContextualDataStore = mock(),
            tabVisitedSitesRepository = mock(),
            nativeInputStatePublisher = mock(),
            duckAiTabSessionRepository = mock(),
            pageTitleFetcher = mock(),
            pageContextJSHelper = mock(),
            browserMode = browserMode,
            inactiveTabsPolicy = policy,
        )
    }
}
