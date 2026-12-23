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

import android.net.Uri
import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.cash.turbine.test
import com.duckduckgo.app.browser.api.WebViewCapabilityChecker
import com.duckduckgo.app.browser.api.WebViewCapabilityChecker.WebViewCapability.DeleteBrowsingData
import com.duckduckgo.app.global.db.AppDatabase
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Count
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Daily
import com.duckduckgo.app.tabs.TabManagerFeatureFlags
import com.duckduckgo.app.tabs.db.TabsDao
import com.duckduckgo.app.tabs.inactive.InactiveTabsRule.MoveAfter
import com.duckduckgo.app.tabs.inactive.InactiveTabsRule.NeverMove
import com.duckduckgo.app.tabs.inactive.InactiveTabsViewModel.Command
import com.duckduckgo.app.tabs.inactive.InactiveTabsViewModel.Prompt
import com.duckduckgo.app.tabs.inactive.InactiveTabsViewModel.ViewState
import com.duckduckgo.app.tabs.model.TabDataRepository
import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.app.tabs.model.TabSelectionEntity
import com.duckduckgo.app.tabs.model.TabSwitcherData
import com.duckduckgo.app.tabs.model.TabSwitcherData.LayoutType
import com.duckduckgo.app.tabs.store.TabSwitcherDataStore
import com.duckduckgo.app.tabs.ui.RealTabTitleResolver
import com.duckduckgo.app.tabs.ui.TabSwitcherItem.Tab.DuckAiTab
import com.duckduckgo.app.tabs.ui.TabSwitcherItem.Tab.NormalTab
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.browsermode.api.BrowserModeDataProvider
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.test.InstantSchedulersRule
import com.duckduckgo.dataclearing.api.fire.FireDialog
import com.duckduckgo.duckchat.api.DuckChat
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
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
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify

/** Runs the view model on the real repository, [RealInactiveTabs] and database. */
@RunWith(AndroidJUnit4::class)
class InactiveTabsViewModelTest {

    @get:Rule
    val instantTaskExecutorRule = InstantTaskExecutorRule()

    @get:Rule
    val schedulers = InstantSchedulersRule()

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val policy = FakeInactiveTabsPolicy(MoveAfter(21, NOW.minusDays(21)))
    private val settingsStore = FakeInactiveTabsSettingsStore()
    private val timeProvider = FakeCurrentTimeProvider()
    private val pixel: Pixel = mock()
    private val switcherData = MutableStateFlow(TabSwitcherData(TabSwitcherData.UserState.EXISTING, LayoutType.GRID))
    private val tabManagerFeatureFlags = FakeFeatureToggleFactory.create(TabManagerFeatureFlags::class.java)
    private var isFireSupported = true

    private lateinit var db: AppDatabase
    private lateinit var dao: TabsDao
    private lateinit var repository: TabDataRepository
    private lateinit var inactiveTabs: InactiveTabs

    @Before
    fun setup() {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.tabsDao()
        repository = repository()
        inactiveTabs = RealInactiveTabs(dao, policy, timeProvider, coroutineRule.testDispatcherProvider)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun whenOpenedThenOnlyInactiveTabsAreShownMostRecentlyUsedFirst() = runTest {
        givenTabs(tab("oldest", 80), tab("active", 1), tab("newest", 22), tab("middle", 40), tab("selected", 50), selected = "selected")

        val state = viewModel().awaitState()

        assertEquals(listOf("newest", "middle", "oldest"), state.tabIds)
        assertEquals(21, state.thresholdDays)
        assertEquals(LayoutType.GRID, state.layoutType)
        verifyPixel("inactive_tabs_view_opened", mapOf("count_bucket" to "2_5"))
    }

    @Test
    fun whenTabIsDuckAiThenItsCardIsTheBasicDuckAiOne() = runTest {
        givenTabs(tab("chat", 30).copy(url = "https://duck.ai/chat"), tab("site", 40), tab("selected"), selected = "selected")

        val (chat, site) = viewModel().awaitState().tabs

        assertTrue(chat is DuckAiTab && !chat.isRichDuckAiCard)
        assertTrue(site is NormalTab)
    }

    @Test
    fun whenLayoutTypeOfTabSwitcherIsListThenViewIsList() = runTest {
        switcherData.value = switcherData.value.copy(layoutType = LayoutType.LIST)
        givenOneInactiveTab()

        assertEquals(LayoutType.LIST, viewModel().awaitState().layoutType)
    }

    @Test
    fun whenBrowsingDataCannotBeDeletedPerSiteThenFireButtonIsHidden() = runTest {
        givenOneInactiveTab()
        assertTrue(viewModel().awaitState().isFireButtonVisible)

        isFireSupported = false
        assertFalse(viewModel().awaitState().isFireButtonVisible)
    }

    @Test
    fun whenOpenedWithNoInactiveTabsThenItClosesAndDoesNotCountAsOpened() = runTest {
        givenTabs(tab("selected"), selected = "selected")

        viewModel().commands.test {
            assertEquals(Command.Close(), awaitItem())
        }
        verify(pixel, never()).fire(any<String>(), any(), any(), any())
    }

    @Test
    fun whenSettingBecomesNeverThenItCloses() = runTest {
        givenOneInactiveTab()
        val viewModel = viewModel()
        viewModel.awaitState()

        viewModel.commands.test {
            policy.currentRule.value = NeverMove

            assertEquals(Command.Close(), awaitItem())
        }
    }

    @Test
    fun whenTabOpenedThenItIsSelectedUsedNowAndHandedBackOnce() = runTest {
        givenOneInactiveTab()
        val viewModel = viewModel()
        viewModel.awaitState()

        viewModel.commands.test {
            viewModel.onTabSelected("inactive")
            viewModel.onTabSelected("inactive")

            assertEquals(Command.CloseWithOpenedTab("inactive"), awaitItem())
            inactiveTabs.state.first { it == InactiveTabsState.On(21, emptySet()) }
            expectNoEvents()
        }
        assertEquals("inactive", dao.selectedTab()?.tabId)
        assertEquals(NOW, dao.tab("inactive")?.lastAccessTime)
        verifyPixel("inactive_tabs_tab_opened", mapOf("source" to "view"))
    }

    @Test
    fun whenOpenedTabNoLongerExistsThenSelectionIsKept() = runTest {
        givenTabs(tab("a", 30), tab("b", 30), tab("selected"), selected = "selected")
        val viewModel = viewModel()
        viewModel.awaitState()

        viewModel.onTabSelected("missing")

        assertEquals("selected", dao.selectedTab()?.tabId)
        viewModel.commands.test {
            viewModel.onTabSelected("a")
            assertEquals(Command.CloseWithOpenedTab("a"), awaitItem())
        }
    }

    @Test
    fun whenCloseTabsClickedThenOnlyTabsStillInactiveAreClosedAndHandedBack() = runTest {
        givenTabs(tab("a", 30), tab("b", 40), tab("restored", 50), tab("selected"), selected = "selected")
        val viewModel = viewModel()
        viewModel.awaitState()
        dao.updateTabLastAccess("restored", NOW)

        viewModel.commands.test {
            viewModel.onCloseTabsClicked()

            assertEquals(Command.CloseWithClosedTabs(listOf("a", "b")), awaitItem())
            inactiveTabs.state.first { it == InactiveTabsState.On(21, emptySet()) }
            expectNoEvents()
        }
        assertEquals(setOf("a", "b"), repository.getDeletableTabIds().toSet())
        verify(pixel, never()).fire(eq("inactive_tabs_closed_count"), any(), any(), any())
    }

    @Test
    fun whenTabClosedFromItsCardThenItIsHiddenAndCanBeUndone() = runTest {
        givenTabs(tab("a", 30), tab("b", 40), tab("selected"), selected = "selected")
        val viewModel = viewModel()
        viewModel.awaitState()

        viewModel.commands.test {
            viewModel.onTabCloseClicked("a")

            assertEquals(Command.ShowUndoCloseTab("a"), awaitItem())
            assertEquals(listOf("b"), viewModel.awaitState { it.tabs.size == 1 }.tabIds)

            viewModel.onUndoCloseTab("a")

            assertEquals(listOf("a", "b"), viewModel.awaitState { it.tabs.size == 2 }.tabIds)
            expectNoEvents()
        }
        assertTrue(repository.getDeletableTabIds().isEmpty())
    }

    @Test
    fun whenUndoExpiresThenOnlyThatTabIsDeleted() = runTest {
        givenTabs(tab("a", 30), tab("b", 40), tab("other", 1), tab("selected"), selected = "selected")
        val viewModel = viewModel()
        viewModel.awaitState()
        viewModel.onTabCloseClicked("a")
        dao.setDeletable("other")

        viewModel.onUndoCloseTabExpired("a")

        assertNull(dao.tab("a"))
        assertEquals(listOf("other"), repository.getDeletableTabIds())
        assertEquals(listOf("b"), viewModel.awaitState { it.tabs.size == 1 }.tabIds)
    }

    @Test
    fun whenAnotherTabIsClosedThenOnlyTheLatestCanBeUndone() = runTest {
        givenTabs(tab("a", 30), tab("b", 40), tab("c", 50), tab("selected"), selected = "selected")
        val viewModel = viewModel()
        viewModel.awaitState()

        viewModel.commands.test {
            viewModel.onTabCloseClicked("a")
            assertEquals(Command.ShowUndoCloseTab("a"), awaitItem())
            viewModel.onTabCloseClicked("b")
            assertEquals(Command.ShowUndoCloseTab("b"), awaitItem())
            viewModel.onUndoCloseTabExpired("a")

            viewModel.onViewRecreated()

            assertEquals(Command.ShowUndoCloseTab("b"), awaitItem())
        }
        assertNull(dao.tab("a"))
        assertEquals(listOf("b"), repository.getDeletableTabIds())
    }

    @Test
    fun whenCloseIsTappedTwiceThenUndoIsOfferedOnce() = runTest {
        givenTabs(tab("a", 30), tab("b", 40), tab("selected"), selected = "selected")
        val viewModel = viewModel()
        viewModel.awaitState()

        viewModel.commands.test {
            viewModel.onTabCloseClicked("a")
            viewModel.onTabCloseClicked("a")

            assertEquals(Command.ShowUndoCloseTab("a"), awaitItem())
            expectNoEvents()
        }
    }

    @Test
    fun whenRecreatedAfterUndoIsOverThenItIsNotOfferedAgain() = runTest {
        givenTabs(tab("a", 30), tab("b", 40), tab("selected"), selected = "selected")
        val viewModel = viewModel()
        viewModel.awaitState()

        viewModel.commands.test {
            listOf(viewModel::onUndoCloseTab, viewModel::onUndoCloseTabExpired).forEach { end ->
                viewModel.onTabCloseClicked("a")
                assertEquals(Command.ShowUndoCloseTab("a"), awaitItem())
                end("a")

                viewModel.onViewRecreated()

                expectNoEvents()
            }
        }
    }

    @Test
    fun whenLastTabClosedFromItsCardThenItClosesAndHandsBackTheUndo() = runTest {
        givenOneInactiveTab()
        val viewModel = viewModel()
        viewModel.awaitState()

        viewModel.commands.test {
            viewModel.onTabCloseClicked("inactive")

            assertEquals(Command.Close(undoableTabId = "inactive"), awaitItem())
            expectNoEvents()
        }
        assertEquals(listOf("inactive"), repository.getDeletableTabIds())
        verify(pixel, never()).fire(eq("inactive_tabs_closed_count"), any(), any(), any())
    }

    @Test
    fun whenFireButtonClickedThenDialogIsForTheShownTabs() = runTest {
        givenTabs(tab("a", 30), tab("b", 40), tab("selected"), selected = "selected")
        val viewModel = viewModel()
        viewModel.awaitState()

        viewModel.commands.test {
            viewModel.onFireButtonClicked()

            assertEquals(Command.ShowFireDialog(listOf("a", "b")), awaitItem())
        }
        verifyPixel("inactive_tabs_fire_shown", mapOf("source" to "view_fire_button"))
    }

    @Test
    fun whenAllTabsBurnedThenItClosesOnlyAfterTheDialogIsDone() = runTest {
        givenOneInactiveTab()
        val viewModel = viewModel()
        viewModel.awaitState()

        viewModel.commands.test {
            viewModel.onFireDialogShown()
            repository.deleteTabs(listOf("inactive"))
            viewModel.awaitState { it.tabs.isEmpty() }
            expectNoEvents()

            viewModel.onFireDialogFinished()

            assertEquals(Command.Close(), awaitItem())
        }
    }

    @Test
    fun whenTabsBurnedButSiteDataWasNotThenErrorIsHandedBack() = runTest {
        givenOneInactiveTab()
        val viewModel = viewModel()
        viewModel.awaitState()

        viewModel.commands.test {
            viewModel.onFireDialogShown()
            repository.deleteTabs(listOf("inactive"))
            viewModel.onFireDialogFinished(FireDialog.EVENT_ON_SINGLE_TAB_CLEAR_ERROR)

            assertEquals(Command.Close(FireDialog.EVENT_ON_SINGLE_TAB_CLEAR_ERROR), awaitItem())
        }
    }

    @Test
    fun whenBurnFailsWithTabsLeftThenErrorIsShownInTheView() = runTest {
        givenOneInactiveTab()
        val viewModel = viewModel()
        viewModel.awaitState()

        viewModel.commands.test {
            viewModel.onFireDialogShown()
            viewModel.onFireDialogFinished(FireDialog.EVENT_ON_SINGLE_TAB_CLEAR_ERROR)

            assertEquals(Command.ShowFireError(FireDialog.EVENT_ON_SINGLE_TAB_CLEAR_ERROR), awaitItem())
        }
    }

    @Test
    fun whenFireDialogCancelledThenTabsCanStillBeClosed() = runTest {
        givenOneInactiveTab()
        val viewModel = viewModel()
        viewModel.awaitState()

        viewModel.commands.test {
            viewModel.onFireDialogShown()
            viewModel.onFireDialogFinished()
            viewModel.onCloseTabsClicked()

            assertEquals(Command.CloseWithClosedTabs(listOf("inactive")), awaitItem())
        }
    }

    @Test
    fun whenAutoCloseIsOffThenCardIsShownOnEachOpenUntilDismissed() = runTest {
        givenOneInactiveTab()
        viewModel().awaitState()
        val viewModel = viewModel()
        assertEquals(Prompt.Card, viewModel.awaitState().prompt)
        verifyPixel("inactive_tabs_autoclose_prompt_shown", mapOf("prompt" to "card"), times = 2)

        viewModel.onPromptDismissed()

        assertNull(viewModel.awaitState().prompt)
        assertNull(viewModel().awaitState().prompt)
        assertEquals(CloseThreshold.NEVER, settingsStore.closeThreshold.value)
        verifyPixel("inactive_tabs_autoclose_prompt_dismissed", mapOf("prompt" to "card"))
    }

    @Test
    fun whenAutoCloseIsOnThenNoPromptIsShown() = runTest {
        settingsStore.closeThreshold.value = CloseThreshold.DAYS_50
        givenTabs(tab("old", 100), tab("selected"), selected = "selected")

        assertNull(viewModel().awaitState().prompt)
    }

    @Test
    fun whenAutoCloseTurnedOnInSettingsWhileOpenThenPromptGoesAway() = runTest {
        givenOneInactiveTab()
        val viewModel = viewModel()
        assertEquals(Prompt.Card, viewModel.awaitState().prompt)

        settingsStore.closeThreshold.value = CloseThreshold.DAYS_50

        assertNull(viewModel.awaitState { it.prompt == null }.prompt)
    }

    @Test
    fun whenPromptAcceptedThenTabsCloseAfter90DaysAndNoPromptIsShownAgain() = runTest {
        givenTabs(tab("old", 100), tab("selected"), selected = "selected")
        val viewModel = viewModel()
        viewModel.awaitState()

        viewModel.commands.test {
            viewModel.onPromptAccepted()

            assertEquals(Command.ShowAutoCloseTurnedOn, awaitItem())
        }
        assertEquals(CloseThreshold.DAYS_90, settingsStore.closeThreshold.value)
        verifyPixel("inactive_tabs_autoclose_prompt_turned_on", mapOf("prompt" to "card"))

        settingsStore.closeThreshold.value = CloseThreshold.NEVER
        assertNull(viewModel().awaitState().prompt)
    }

    @Test
    fun whenCardWasDismissedAndTabsAreOver90DaysOldThenReminderIsShownOnce() = runTest {
        settingsStore.autoCloseCardDismissed.value = true
        givenTabs(tab("a", 91), tab("b", 120), tab("exactly90", 90), tab("newer", 30), tab("selected"), selected = "selected")

        assertEquals(Prompt.Reminder(2), viewModel().awaitState().prompt)
        verifyPixel("inactive_tabs_autoclose_prompt_shown", mapOf("prompt" to "reminder"))

        assertNull(viewModel().awaitState().prompt)
    }

    @Test
    fun whenNoTabIsOver90DaysOldThenReminderIsKeptForLater() = runTest {
        settingsStore.autoCloseCardDismissed.value = true
        givenTabs(tab("exactly90", 90), tab("selected"), selected = "selected")

        assertNull(viewModel().awaitState().prompt)
        assertFalse(settingsStore.autoCloseReminderShown.value)
    }

    @Test
    fun whenCardDismissedThenReminderWaitsForTheNextOpen() = runTest {
        givenTabs(tab("old", 100), tab("selected"), selected = "selected")
        val viewModel = viewModel()
        assertEquals(Prompt.Card, viewModel.awaitState().prompt)

        viewModel.onPromptDismissed()

        assertNull(viewModel.awaitState().prompt)
        assertEquals(Prompt.Reminder(1), viewModel().awaitState().prompt)
    }

    private suspend fun InactiveTabsViewModel.awaitState(predicate: (ViewState) -> Boolean = { true }): ViewState =
        viewState.first { it != null && predicate(it) }!!

    private val ViewState.tabIds get() = tabs.map { it.id }

    private fun verifyPixel(name: String, parameters: Map<String, String> = emptyMap(), times: Int = 1) {
        verify(pixel, times(times)).fire(eq("${name}_count"), eq(parameters), any(), eq(Count))
        verify(pixel, times(times)).fire(eq("${name}_daily"), eq(parameters), any(), eq(Daily()))
    }

    private fun givenOneInactiveTab() = givenTabs(tab("inactive", 30), tab("selected"), selected = "selected")

    private fun givenTabs(vararg tabs: TabEntity, selected: String) {
        tabs.forEachIndexed { index, tab -> dao.insertTab(tab.copy(position = index)) }
        dao.insertTabSelection(TabSelectionEntity(tabId = selected))
    }

    private fun tab(tabId: String, daysAgo: Long = 0) =
        TabEntity(tabId, url = "https://$tabId.com", title = tabId, lastAccessTime = NOW.minusDays(daysAgo))

    private fun viewModel() = InactiveTabsViewModel(
        tabRepositoryProvider = object : BrowserModeDataProvider<TabRepository> {
            override fun forMode(mode: BrowserMode): TabRepository = repository.also { check(mode == BrowserMode.REGULAR) }
        },
        inactiveTabs = inactiveTabs,
        settingsStore = settingsStore,
        tabTitleResolver = RealTabTitleResolver(InstrumentationRegistry.getInstrumentation().targetContext),
        duckChat = mock<DuckChat> { on { isDuckChatUrl(any()) } doAnswer { it.getArgument<Uri>(0).host == "duck.ai" } },
        webViewCapabilityChecker = object : WebViewCapabilityChecker {
            override suspend fun isSupported(capability: WebViewCapabilityChecker.WebViewCapability) =
                capability == DeleteBrowsingData && isFireSupported
        },
        timeProvider = timeProvider,
        pixel = pixel,
        dispatchers = coroutineRule.testDispatcherProvider,
        appCoroutineScope = coroutineRule.testScope,
    )

    private fun repository() = TabDataRepository(
        tabsDao = dao,
        siteFactory = mock(),
        webViewPreviewPersister = mock(),
        faviconManager = mock(),
        tabSwitcherDataStore = mock<TabSwitcherDataStore> { on { data } doReturn switcherData },
        timeProvider = timeProvider,
        appCoroutineScope = coroutineRule.testScope,
        dispatchers = coroutineRule.testDispatcherProvider,
        adClickManager = mock(),
        webViewSessionStorage = mock(),
        tabManagerFeatureFlags = tabManagerFeatureFlags,
        duckChatContextualDataStore = mock(),
        tabVisitedSitesRepository = mock(),
        nativeInputStatePublisher = mock(),
        duckAiTabSessionRepository = mock(),
        pageTitleFetcher = mock(),
        pageContextJSHelper = mock(),
        browserMode = BrowserMode.REGULAR,
        inactiveTabsPolicy = policy,
    )
}
