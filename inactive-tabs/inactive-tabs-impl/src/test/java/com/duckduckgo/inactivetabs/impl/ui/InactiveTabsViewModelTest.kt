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

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.cash.turbine.test
import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.app.tabs.model.TabSwitcherData
import com.duckduckgo.app.tabs.model.TabSwitcherData.LayoutType
import com.duckduckgo.app.tabs.model.TabSwitcherData.UserState
import com.duckduckgo.browser.ui.tabs.RealTabTitleResolver
import com.duckduckgo.browser.ui.tabs.card.TabCardType
import com.duckduckgo.browser.ui.urldisplay.UrlDisplayRepository
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.duckchat.api.DuckChat
import com.duckduckgo.duckchat.api.DuckChatEntryPoint
import com.duckduckgo.feature.toggles.api.Toggle.State
import com.duckduckgo.inactivetabs.api.InactiveTabs
import com.duckduckgo.inactivetabs.api.InactiveTabsState
import com.duckduckgo.inactivetabs.api.InactiveTabsState.MoveAfter
import com.duckduckgo.inactivetabs.api.InactiveTabsState.NeverMove
import com.duckduckgo.inactivetabs.api.InactiveTabsState.Unavailable
import com.duckduckgo.inactivetabs.impl.FakeInactiveTabsSettingsStore
import com.duckduckgo.inactivetabs.impl.FakeTimeProvider
import com.duckduckgo.inactivetabs.impl.InactiveTabsThreshold
import com.duckduckgo.inactivetabs.impl.inactiveTabsFeature
import com.duckduckgo.inactivetabs.impl.ui.InactiveTabsViewModel.Command
import com.duckduckgo.inactivetabs.impl.ui.InactiveTabsViewModel.Result
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.io.IOException
import java.time.LocalDateTime

@RunWith(AndroidJUnit4::class)
class InactiveTabsViewModelTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val repository = StatefulTabRepository()
    private val inactiveTabs = FakeInactiveTabs()
    private val settingsStore = FakeInactiveTabsSettingsStore()
    private val feature = inactiveTabsFeature(coroutineRule.testDispatcher).apply { self().setRawStoredState(State(enable = true)) }
    private val duckChat: DuckChat = mock {
        on { isDuckChatUrl(any()) } doAnswer { it.getArgument<Uri>(0).host == "duck.ai" }
    }
    private val urlDisplayRepository: UrlDisplayRepository = mock()

    @Test
    fun whenOpenedThenOnlyInactiveTabsAreShownMostRecentlyUsedFirst() = runTest {
        givenTabs(tab("oldest", 80), tab("active", 1), tab("newest", 22), tab("middle", 40), inactive = setOf("oldest", "newest", "middle"))

        assertEquals(listOf("newest", "middle", "oldest"), testee().shownTabIds())
    }

    @Test
    fun whenLayoutIsGridThenDuckAiTabsHaveTheirOwnGridCard() = runTest {
        givenTabs(tab("site", 30), tab("chat", 40, url = CHAT_URL))

        val cards = testee().viewState.value!!.cards

        assertEquals(listOf(TabCardType.GRID, TabCardType.DUCK_AI_GRID), cards.map { it.type })
    }

    @Test
    fun whenLayoutIsListThenDuckAiTabsHaveTheirOwnListCardWithTheChatTitle() = runTest {
        repository.layoutType(LayoutType.LIST)
        givenTabs(tab("site", 30), tab("chat", 40, url = CHAT_URL, title = "Tokamaks"), tab("untitledChat", 50, url = CHAT_URL))

        val cards = testee().viewState.value!!.cards

        assertEquals(listOf(TabCardType.LIST, TabCardType.DUCK_AI_LIST, TabCardType.DUCK_AI_LIST), cards.map { it.type })
        assertEquals(listOf("site.com", "Tokamaks", ""), cards.map { it.card.title })
    }

    @Test
    fun whenSettingChangesThenExplainerDaysFollow() = runTest {
        givenTabs(tab("a", 30))
        val testee = testee()
        assertEquals(21, testee.viewState.value!!.days)

        inactiveTabs.state.value = MoveAfter(days = 7, inactiveTabIds = setOf("a"))

        assertEquals(7, testee.viewState.value!!.days)
    }

    @Test
    fun whenInactiveTabsAreNotLoadedYetThenNothingIsShownAndItStaysOpen() = runTest {
        givenTabs(tab("a", 30))
        val notLoaded = object : InactiveTabs by inactiveTabs {
            override val state: Flow<InactiveTabsState> = MutableSharedFlow()
        }
        val testee = testee(notLoaded)

        testee.commands.test {
            assertNull(testee.viewState.value)
            expectNoEvents()
        }
    }

    @Test
    fun whenTheOnlyTabIsOpenedThenItIsSelectedAndHandedBackOnce() = runTest {
        givenTabs(tab("a", 30))
        val testee = testee()

        testee.commands.test {
            testee.onTabSelected("a")
            testee.onTabSelected("a")
            testee.onCloseTabsClicked()
            testee.onTabCloseClicked("a")

            assertEquals(Command.Close, awaitItem())
            assertEquals(Result.OpenedTab("a"), testee.onLeave())
            expectNoEvents()
        }
        assertEquals(listOf("a"), repository.selections.map { it.tabId })
        assertEquals(emptySet<String>(), repository.deletableTabIds)
    }

    @Test
    fun whenLeavingThenTheOpenedTabStaysOnScreen() = runTest {
        givenTabs(tab("a", 30), tab("b", 40))
        val testee = testee()

        testee.onTabSelected("a")
        inactiveTabs.state.value = MoveAfter(days = 21, inactiveTabIds = setOf("b"))

        assertEquals(listOf("a", "b"), testee.shownTabIds())
    }

    @Test
    fun whenTabIsOpenedThenItCountsAsUsedBeforeItIsSelected() = runTest {
        givenTabs(tab("a", 30), tab("b", 40))

        testee().onTabSelected("a")

        assertEquals(NOW, repository.selections.single().lastAccessTime)
    }

    @Test
    fun whenDuckAiTabIsOpenedThenEntryIsReported() = runTest {
        givenTabs(tab("site", 30), tab("chat", 40, url = CHAT_URL))

        testee().onTabSelected("chat")

        verify(duckChat).reportDuckChatEntry(DuckChatEntryPoint.TAB_SWITCHER_EXISTING_CHAT, opensNewTab = false, hasPrompt = false)
    }

    @Test
    fun whenOtherTabIsOpenedThenDuckAiEntryIsNotReported() = runTest {
        givenTabs(tab("site", 30), tab("chat", 40, url = CHAT_URL))

        testee().onTabSelected("site")

        verify(duckChat, never()).reportDuckChatEntry(any(), any(), any(), any())
    }

    @Test
    fun whenSelectedTabIsGoneThenNothingIsSelectedAndTheViewStillWorks() = runTest {
        givenTabs(tab("a", 30), tab("b", 40))
        val testee = testee()

        testee.commands.test {
            testee.onTabSelected("gone")
            expectNoEvents()
            assertEquals(emptyList<TabEntity>(), repository.selections)

            testee.onTabSelected("a")
            assertEquals(Command.Close, awaitItem())
            assertEquals(Result.OpenedTab("a"), testee.onLeave())
        }
    }

    @Test
    fun whenTabJustClosedIsTappedBeforeItDisappearsThenItIsNotOpened() = runTest {
        givenTabs(tab("a", 30), tab("b", 40))
        val testee = testee()
        repository.emitsChanges = false

        testee.commands.test {
            testee.onTabCloseClicked("a")
            assertEquals(Command.ShowUndoCloseTab("a"), awaitItem())
            testee.onTabSelected("a")

            expectNoEvents()
        }
        assertEquals(emptyList<TabEntity>(), repository.selections)
    }

    @Test
    fun whenCloseTabsClickedThenAllShownTabsAreClosedAndHandedBackOnce() = runTest {
        givenTabs(tab("a", 30), tab("b", 40), tab("active", 1), inactive = setOf("a", "b"))
        val testee = testee()

        testee.commands.test {
            testee.onCloseTabsClicked()
            testee.onCloseTabsClicked()

            assertEquals(Command.Close, awaitItem())
            assertEquals(Result.ClosedTabs(listOf("a", "b")), testee.onLeave())
            expectNoEvents()
        }
        assertEquals(setOf("a", "b"), repository.deletableTabIds)
    }

    @Test
    fun whenTabWasUsedAgainButTheShownTabsAreBehindThenCloseTabsLeavesItAlone() = runTest {
        givenTabs(tab("a", 30), tab("usedAgain", 40))
        val testee = testee()
        repository.emitsChanges = false
        repository.updateTabLastAccess("usedAgain")
        assertEquals(listOf("a", "usedAgain"), testee.shownTabIds())

        testee.commands.test {
            testee.onCloseTabsClicked()

            assertEquals(Command.Close, awaitItem())
            assertEquals(Result.ClosedTabs(listOf("a")), testee.onLeave())
        }
        assertEquals(setOf("a"), repository.deletableTabIds)
    }

    @Test
    fun whenTabWasSelectedButTheShownTabsAreBehindThenCloseTabsLeavesItAlone() = runTest {
        givenTabs(tab("a", 30), tab("selected", 40))
        val testee = testee()
        repository.select("selected")

        testee.commands.test {
            testee.onCloseTabsClicked()

            assertEquals(Command.Close, awaitItem())
            assertEquals(Result.ClosedTabs(listOf("a")), testee.onLeave())
        }
        assertEquals(setOf("a"), repository.deletableTabIds)
    }

    @Test
    fun whenNoShownTabIsInactiveAnymoreThenCloseTabsClosesNothingAndTheViewStillWorks() = runTest {
        givenTabs(tab("a", 30), tab("b", 40))
        val testee = testee()
        settingsStore.threshold.value = InactiveTabsThreshold.NEVER

        testee.commands.test {
            testee.onCloseTabsClicked()
            expectNoEvents()
            assertEquals(emptySet<String>(), repository.deletableTabIds)

            testee.onTabSelected("a")
            assertEquals(Command.Close, awaitItem())
            assertEquals(Result.OpenedTab("a"), testee.onLeave())
        }
    }

    @Test
    fun whenTheShownTabsStillFollowAShorterThresholdThenCloseTabsClosesOnlyTabsThatAreStillInactive() = runTest {
        givenTabs(tab("used10d", 10), tab("used30d", 30))
        inactiveTabs.state.value = MoveAfter(days = 7, inactiveTabIds = setOf("used10d", "used30d"))
        val testee = testee()

        testee.commands.test {
            testee.onCloseTabsClicked()

            assertEquals(Command.Close, awaitItem())
            assertEquals(Result.ClosedTabs(listOf("used30d")), testee.onLeave())
        }
        assertEquals(setOf("used30d"), repository.deletableTabIds)
    }

    @Test
    fun whenALongerThresholdIsBeingStoredThenCloseTabsWaitsForIt() = runTest {
        givenTabs(tab("used10d", 10))
        val testee = testee()
        settingsStore.threshold.value = InactiveTabsThreshold.SEVEN_DAYS
        val write = CompletableDeferred<Unit>()
        settingsStore.beforeWrite = { write.await() }
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) { settingsStore.setThreshold(InactiveTabsThreshold.TWENTY_ONE_DAYS) }

        testee.commands.test {
            testee.onCloseTabsClicked()
            assertEquals(emptySet<String>(), repository.deletableTabIds)

            write.complete(Unit)
            runCurrent()
            expectNoEvents()
        }
        assertEquals(emptySet<String>(), repository.deletableTabIds)
    }

    @Test
    fun whenTheNewSettingCannotBeStoredThenCloseTabsUsesThePreviousOne() = runTest {
        givenTabs(tab("used10d", 10))
        val testee = testee()
        settingsStore.threshold.value = InactiveTabsThreshold.SEVEN_DAYS
        val write = CompletableDeferred<Unit>()
        settingsStore.beforeWrite = { write.await() }
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) {
            runCatching { settingsStore.setThreshold(InactiveTabsThreshold.TWENTY_ONE_DAYS) }
        }

        testee.onCloseTabsClicked()
        write.completeExceptionally(IOException())
        runCurrent()

        assertEquals(setOf("used10d"), repository.deletableTabIds)
    }

    @Test
    fun whenFeatureIsTurnedOffThenCloseTabsClosesNothing() = runTest {
        givenTabs(tab("a", 30))
        val testee = testee()
        feature.self().setRawStoredState(State(enable = false))

        testee.onCloseTabsClicked()

        assertEquals(emptySet<String>(), repository.deletableTabIds)
    }

    @Test
    fun whenFeatureIsTurnedOffWhileCloseTabsWaitsForTheNewSettingThenNothingIsClosed() = runTest {
        givenTabs(tab("a", 30))
        val testee = testee()
        val write = CompletableDeferred<Unit>()
        settingsStore.beforeWrite = { write.await() }
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) { settingsStore.setThreshold(InactiveTabsThreshold.SEVEN_DAYS) }

        testee.onCloseTabsClicked()
        feature.self().setRawStoredState(State(enable = false))
        write.complete(Unit)
        runCurrent()

        assertEquals(emptySet<String>(), repository.deletableTabIds)
    }

    @Test
    fun whenALongerThresholdIsBeingStoredThenTheCloseButtonOfACardWaitsForIt() = runTest {
        givenTabs(tab("used10d", 10), tab("used30d", 30))
        val testee = testee()
        settingsStore.threshold.value = InactiveTabsThreshold.SEVEN_DAYS
        val write = CompletableDeferred<Unit>()
        settingsStore.beforeWrite = { write.await() }
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) { settingsStore.setThreshold(InactiveTabsThreshold.TWENTY_ONE_DAYS) }

        testee.onTabCloseClicked("used10d")
        write.complete(Unit)
        runCurrent()

        assertEquals(emptySet<String>(), repository.deletableTabIds)
        assertNull(testee.undoableTabId)
    }

    @Test
    fun whenOneOfSeveralTabsIsClosedThenItIsHiddenAndUndoIsOfferedOnce() = runTest {
        givenTabs(tab("a", 30), tab("b", 40))
        val testee = testee()

        testee.commands.test {
            testee.onTabCloseClicked("a")
            testee.onTabCloseClicked("a")

            assertEquals(Command.ShowUndoCloseTab("a"), awaitItem())
            expectNoEvents()
        }
        assertEquals(listOf("b"), testee.shownTabIds())
        assertEquals(setOf("a"), repository.deletableTabIds)
    }

    @Test
    fun whenTheLastTabIsClosedThenItIsHandedBackOnce() = runTest {
        givenTabs(tab("a", 30))
        val testee = testee()

        testee.commands.test {
            testee.onTabCloseClicked("a")
            testee.onTabCloseClicked("a")

            assertEquals(Command.Close, awaitItem())
            assertEquals(Result.ClosedTabs(listOf("a")), testee.onLeave())
            expectNoEvents()
        }
        assertEquals(setOf("a"), repository.deletableTabIds)
    }

    @Test
    fun whenTheLastTwoTabsAreClosedQuicklyThenTheSecondIsHandedBack() = runTest {
        givenTabs(tab("a", 30), tab("b", 40))
        val testee = testee()
        repository.emitsChanges = false

        testee.commands.test {
            testee.onTabCloseClicked("a")
            testee.onTabCloseClicked("b")

            assertEquals(Command.ShowUndoCloseTab("a"), awaitItem())
            assertEquals(Command.Close, awaitItem())
            assertEquals(Result.ClosedTabs(listOf("b")), testee.onLeave())
        }
    }

    @Test
    fun whenUndoIsUsedThenTabIsBackAndCanBeClosedAgain() = runTest {
        givenTabs(tab("a", 30), tab("b", 40))
        val testee = testee()

        testee.commands.test {
            testee.onTabCloseClicked("a")
            assertEquals(Command.ShowUndoCloseTab("a"), awaitItem())

            testee.onUndoCloseTab("a")
            assertEquals(listOf("a", "b"), testee.shownTabIds())
            assertEquals(emptySet<String>(), repository.deletableTabIds)

            testee.onTabCloseClicked("a")
            assertEquals(Command.ShowUndoCloseTab("a"), awaitItem())
        }
    }

    @Test
    fun whenAnotherTabIsClosedThenOnlyItsUndoIsOnOfferUntilItEnds() = runTest {
        givenTabs(tab("a", 30), tab("b", 40), tab("c", 50))
        val testee = testee()
        testee.onTabCloseClicked("a")
        assertEquals("a", testee.undoableTabId)

        testee.onTabCloseClicked("b")
        testee.onUndoCloseTabExpired("a")
        assertEquals("b", testee.undoableTabId)

        testee.onUndoCloseTab("b")
        assertNull(testee.undoableTabId)
    }

    @Test
    fun whenUndoIsUsedAndItsMessageStillTimesOutThenTheTabStays() = runTest {
        givenTabs(tab("a", 30), tab("b", 40))
        val testee = testee()
        testee.onTabCloseClicked("a")

        testee.onUndoCloseTab("a")
        testee.onUndoCloseTabExpired("a")

        assertEquals(listOf("a", "b"), testee.shownTabIds())
        assertEquals(listOf("a", "b"), repository.allTabIds)
    }

    @Test
    fun whenUndoExpiresThenOnlyThatTabIsDeleted() = runTest {
        givenTabs(tab("a", 30), tab("b", 40), tab("c", 50))
        val testee = testee()
        testee.onTabCloseClicked("a")
        testee.onTabCloseClicked("b")

        testee.onUndoCloseTabExpired("b")

        assertEquals(setOf("a"), repository.deletableTabIds)
        assertEquals(listOf("a", "c"), repository.allTabIds)
    }

    @Test
    fun whenLeavingWithoutClosingOrOpeningTabsThenNothingIsHandedBack() = runTest {
        givenTabs(tab("a", 30))

        assertNull(testee().onLeave())
    }

    @Test
    fun whenLeavingWhileUndoIsOnOfferThenTheTabIsHandedBackAndItsUndoIsLeftToTheCaller() = runTest {
        givenTabs(tab("a", 30), tab("b", 40))
        val testee = testee()
        testee.onTabCloseClicked("a")

        assertEquals(Result.ClosedTabs(listOf("a")), testee.onLeave())

        testee.onUndoCloseTabExpired("a")
        testee.onUndoCloseTab("a")
        assertEquals(setOf("a"), repository.deletableTabIds)
    }

    @Test
    fun whenLeavingAfterUndoWasUsedThenNothingIsHandedBack() = runTest {
        givenTabs(tab("a", 30), tab("b", 40))
        val testee = testee()
        testee.onTabCloseClicked("a")
        testee.onUndoCloseTab("a")

        assertNull(testee.onLeave())
    }

    @Test
    fun whenLeavingAfterUndoExpiredThenNothingIsHandedBack() = runTest {
        givenTabs(tab("a", 30), tab("b", 40))
        val testee = testee()
        testee.onTabCloseClicked("a")
        testee.onUndoCloseTabExpired("a")

        assertNull(testee.onLeave())
    }

    @Test
    fun whenAnOlderUndoEndsLateThenTheNewerOneIsStillHandedBack() = runTest {
        givenTabs(tab("a", 30), tab("b", 40), tab("c", 50))
        val testee = testee()
        testee.onTabCloseClicked("a")
        testee.onTabCloseClicked("b")
        testee.onUndoCloseTabExpired("a")

        assertEquals(Result.ClosedTabs(listOf("b")), testee.onLeave())
    }

    @Test
    fun whenCloseTabsClickedWhileUndoIsOnOfferThenTheNewerCloseReplacesIt() = runTest {
        givenTabs(tab("a", 30), tab("b", 40), tab("c", 50))
        val testee = testee()
        testee.onTabCloseClicked("a")
        testee.onCloseTabsClicked()

        assertEquals(Result.ClosedTabs(listOf("b", "c")), testee.onLeave())
    }

    @Test
    fun whenTheLastTabIsClosedWhileUndoIsOnOfferThenTheNewerCloseReplacesIt() = runTest {
        givenTabs(tab("a", 30), tab("b", 40))
        val testee = testee()
        testee.onTabCloseClicked("a")
        testee.onTabCloseClicked("b")

        assertEquals(Result.ClosedTabs(listOf("b")), testee.onLeave())
    }

    @Test
    fun whenTheUserLeavesBothScreensBeforeCloseTabsIsDoneThenTheTabsStay() = runTest {
        givenTabs(tab("a", 30), tab("b", 40))
        val testee = testee()
        repository.isBusy = true

        testee.onCloseTabsClicked()
        assertNull(testee.onLeave())
        launch { repository.purgeDeletableTabs() }
        runCurrent()
        repository.catchUp()

        assertEquals(listOf("a", "b"), repository.allTabIds)
        assertEquals(emptySet<String>(), repository.deletableTabIds)
    }

    @Test
    fun whenTheUserLeavesBeforeCloseTabsIsDoneThenATabClosedEarlierStaysClosed() = runTest {
        givenTabs(tab("a", 30), tab("b", 40))
        val testee = testee()
        repository.emitsChanges = false
        testee.onTabCloseClicked("a")
        repository.isBusy = true

        testee.onCloseTabsClicked()
        assertEquals(Result.ClosedTabs(listOf("a")), testee.onLeave())
        repository.catchUp()

        assertEquals(setOf("a"), repository.deletableTabIds)
    }

    @Test
    fun whenTheUserLeavesBeforeTheNewSettingIsStoredThenNothingIsClosed() = runTest {
        givenTabs(tab("a", 30), tab("b", 40))
        val testee = testee()
        val write = CompletableDeferred<Unit>()
        settingsStore.beforeWrite = { write.await() }
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) { settingsStore.setThreshold(InactiveTabsThreshold.SEVEN_DAYS) }

        testee.onCloseTabsClicked()
        assertNull(testee.onLeave())
        write.complete(Unit)
        runCurrent()

        assertEquals(emptySet<String>(), repository.deletableTabIds)
    }

    @Test
    fun whenTheUserLeavesBeforeTheTappedTabIsFoundThenItIsNotSelected() = runTest {
        givenTabs(tab("a", 30), tab("b", 40))
        val testee = testee()
        val read = CompletableDeferred<Unit>()
        repository.beforeGetTab = { read.await() }

        testee.onTabSelected("a")
        assertNull(testee.onLeave())
        read.complete(Unit)

        assertEquals(emptyList<TabEntity>(), repository.selections)
    }

    @Test
    fun whenTabWasUsedAgainButTheShownTabsAreBehindThenItsCloseButtonDoesNothing() = runTest {
        givenTabs(tab("a", 30), tab("usedAgain", 40))
        val testee = testee()
        repository.emitsChanges = false
        repository.updateTabLastAccess("usedAgain")

        testee.commands.test {
            testee.onTabCloseClicked("usedAgain")
            expectNoEvents()
        }
        assertEquals(emptySet<String>(), repository.deletableTabIds)
        assertNull(testee.onLeave())
    }

    @Test
    fun whenTheLastShownTabWasUsedAgainThenItsCloseButtonDoesNothingAndTheViewStillWorks() = runTest {
        givenTabs(tab("usedAgain", 40))
        val testee = testee()
        repository.emitsChanges = false
        repository.updateTabLastAccess("usedAgain")

        testee.commands.test {
            testee.onTabCloseClicked("usedAgain")
            expectNoEvents()
            assertEquals(emptySet<String>(), repository.deletableTabIds)

            testee.onTabSelected("usedAgain")
            assertEquals(Command.Close, awaitItem())
            assertEquals(Result.OpenedTab("usedAgain"), testee.onLeave())
        }
    }

    @Test
    fun whenTheUserLeavesBothScreensBeforeACardIsClosedThenTheTabStays() = runTest {
        givenTabs(tab("a", 30), tab("b", 40))
        val testee = testee()
        repository.isBusy = true

        testee.onTabCloseClicked("a")
        assertNull(testee.onLeave())
        launch { repository.purgeDeletableTabs() }
        runCurrent()
        repository.catchUp()

        assertEquals(listOf("a", "b"), repository.allTabIds)
        assertEquals(emptySet<String>(), repository.deletableTabIds)
    }

    @Test
    fun whenCardIsClosedAfterLeavingThenTheTabStays() = runTest {
        givenTabs(tab("a", 30), tab("b", 40))
        val testee = testee()

        testee.onLeave()
        testee.onTabCloseClicked("a")

        assertEquals(emptySet<String>(), repository.deletableTabIds)
    }

    @Test
    fun whenListBecomesEmptyThenItCloses() = runTest { assertClosesWhenStateBecomes(MoveAfter(days = 21, inactiveTabIds = emptySet())) }

    @Test
    fun whenFeatureBecomesUnavailableThenItCloses() = runTest { assertClosesWhenStateBecomes(Unavailable) }

    @Test
    fun whenSettingBecomesNeverThenItCloses() = runTest {
        settingsStore.threshold.value = InactiveTabsThreshold.NEVER
        assertClosesWhenStateBecomes(NeverMove)
    }

    @Test
    fun whenTheScreenIsBackBeforeTabsForTheNewSettingAreFoundThenItStaysOpen() = runTest {
        givenTabs(tab("a", 30))
        val testee = testee()
        settingBecomes(InactiveTabsThreshold.NEVER, NeverMove)
        settingsStore.threshold.value = InactiveTabsThreshold.TWENTY_ONE_DAYS

        testee.commands.test {
            expectNoEvents()

            inactiveTabs.state.value = MoveAfter(days = 21, inactiveTabIds = setOf("a"))
            expectNoEvents()
        }
    }

    @Test
    fun whenTheScreenIsBackBeforeTheNewSettingIsStoredThenItWaitsAndStaysOpen() = runTest {
        givenTabs(tab("a", 30))
        val testee = testee()
        settingBecomes(InactiveTabsThreshold.NEVER, NeverMove)
        val write = CompletableDeferred<Unit>()
        settingsStore.beforeWrite = { write.await() }
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) { settingsStore.setThreshold(InactiveTabsThreshold.TWENTY_ONE_DAYS) }

        testee.commands.test {
            expectNoEvents()

            write.complete(Unit)
            runCurrent()
            expectNoEvents()

            inactiveTabs.state.value = MoveAfter(days = 21, inactiveTabIds = setOf("a"))
            expectNoEvents()
        }
    }

    @Test
    fun whenTheNewSettingCannotBeStoredThenItCloses() = runTest {
        givenTabs(tab("a", 30))
        val testee = testee()
        settingBecomes(InactiveTabsThreshold.NEVER, NeverMove)
        val write = CompletableDeferred<Unit>()
        settingsStore.beforeWrite = { write.await() }
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) {
            runCatching { settingsStore.setThreshold(InactiveTabsThreshold.TWENTY_ONE_DAYS) }
        }

        testee.commands.test {
            expectNoEvents()

            write.completeExceptionally(IOException())
            runCurrent()
            assertEquals(Command.Close, awaitItem())
        }
    }

    @Test
    fun whenNoTabsAreFoundForTheNewSettingThenItCloses() = runTest {
        givenTabs(tab("a", 30))
        val testee = testee()
        settingBecomes(InactiveTabsThreshold.NEVER, NeverMove)
        settingsStore.threshold.value = InactiveTabsThreshold.TWENTY_ONE_DAYS

        testee.commands.test {
            expectNoEvents()

            inactiveTabs.state.value = MoveAfter(days = 21, inactiveTabIds = emptySet())
            assertEquals(Command.Close, awaitItem())
        }
    }

    @Test
    fun whenTabsComeBackWhileTheScreenIsCoveredThenItStaysOpenAndStillWorks() = runTest {
        givenTabs(tab("a", 30), tab("b", 40))
        val testee = testee()
        testee.commands.test { expectNoEvents() }

        settingBecomes(InactiveTabsThreshold.NEVER, NeverMove)
        settingBecomes(InactiveTabsThreshold.SEVEN_DAYS, MoveAfter(days = 7, inactiveTabIds = setOf("a", "b")))

        testee.commands.test {
            expectNoEvents()
            assertEquals(7, testee.viewState.value!!.days)

            testee.onTabSelected("a")
            assertEquals(Command.Close, awaitItem())
            assertEquals(Result.OpenedTab("a"), testee.onLeave())
            expectNoEvents()
        }
    }

    @Test
    fun whenStillEmptyWhenTheScreenIsVisibleAgainThenItClosesOnce() = runTest {
        givenTabs(tab("a", 30))
        val testee = testee()
        testee.commands.test { expectNoEvents() }

        settingBecomes(InactiveTabsThreshold.NEVER, NeverMove)

        testee.commands.test {
            assertEquals(Command.Close, awaitItem())
            assertNull(testee.onLeave())
        }
        testee.commands.test { expectNoEvents() }
    }

    @Test
    fun whenListBecomesEmptyWhileATapFindsNothingToOpenThenItCloses() = runTest {
        givenTabs(tab("a", 30))
        val testee = testee()
        val read = CompletableDeferred<Unit>()
        repository.beforeGetTab = { read.await() }

        testee.commands.test {
            testee.onTabSelected("gone")
            settingBecomes(InactiveTabsThreshold.NEVER, NeverMove)
            expectNoEvents()

            read.complete(Unit)
            assertEquals(Command.Close, awaitItem())
            expectNoEvents()
        }
    }

    private fun settingBecomes(
        threshold: InactiveTabsThreshold,
        state: InactiveTabsState,
    ) {
        settingsStore.threshold.value = threshold
        inactiveTabs.state.value = state
    }

    private suspend fun assertClosesWhenStateBecomes(state: InactiveTabsState) {
        givenTabs(tab("a", 30))
        val testee = testee()

        testee.commands.test {
            expectNoEvents()

            inactiveTabs.state.value = state

            assertEquals(Command.Close, awaitItem())
            expectNoEvents()
        }
    }

    private fun givenTabs(
        vararg tabs: TabEntity,
        inactive: Set<String> = tabs.map { it.tabId }.toSet(),
    ) {
        repository.setTabs(tabs.toList())
        inactiveTabs.state.value = MoveAfter(days = 21, inactiveTabIds = inactive)
    }

    private fun testee(inactiveTabs: InactiveTabs = this.inactiveTabs): InactiveTabsViewModel {
        whenever(urlDisplayRepository.isFullUrlEnabled).thenReturn(flowOf(true))
        return InactiveTabsViewModel(
            tabRepository = repository,
            inactiveTabs = inactiveTabs,
            feature = feature,
            settingsStore = settingsStore,
            timeProvider = FakeTimeProvider(NOW),
            tabTitleResolver = RealTabTitleResolver(InstrumentationRegistry.getInstrumentation().targetContext),
            duckChat = duckChat,
            urlDisplayRepository = urlDisplayRepository,
            dispatchers = coroutineRule.testDispatcherProvider,
        )
    }

    private fun InactiveTabsViewModel.shownTabIds() = viewState.value!!.cards.map { it.card.tabId }

    private fun tab(
        id: String,
        daysAgo: Long,
        url: String = "https://$id.com",
        title: String? = null,
    ) = TabEntity(tabId = id, url = url, title = title, lastAccessTime = NOW.minusDays(daysAgo))

    private class FakeInactiveTabs : InactiveTabs {
        override val state = MutableStateFlow<InactiveTabsState>(Unavailable)
        override val shouldShowFirstTimeTip: Flow<Boolean> = flowOf(false)
        override suspend fun onFirstTimeTipShown() = Unit
    }

    private class StatefulTabRepository : TabRepository by mock() {
        private var tabs = emptyList<TabEntity>()

        /** False keeps [flowTabs] behind what is stored. */
        var emitsChanges = true

        val selections = mutableListOf<TabEntity>()
        val deletableTabIds get() = tabs.filter { it.deletable }.map { it.tabId }.toSet()
        val allTabIds get() = tabs.map { it.tabId }

        override val flowTabs = MutableStateFlow(emptyList<TabEntity>())
        override val tabSwitcherData = MutableStateFlow(TabSwitcherData(UserState.EXISTING, LayoutType.GRID))

        fun layoutType(layoutType: LayoutType) {
            tabSwitcherData.value = tabSwitcherData.value.copy(layoutType = layoutType)
        }

        fun setTabs(tabs: List<TabEntity>) {
            this.tabs = tabs
            if (emitsChanges) flowTabs.value = tabs.filterNot { it.deletable }
        }

        /** True holds back writes until [catchUp], which runs them in the order they were asked for. */
        var isBusy = false
        private val pendingWrites = ArrayDeque<() -> Unit>()

        fun catchUp() {
            while (pendingWrites.isNotEmpty()) pendingWrites.removeFirst()()
        }

        private suspend fun <T> write(block: () -> T): T {
            if (!isBusy) return block()
            val result = CompletableDeferred<T>()
            pendingWrites.addLast { result.complete(block()) }
            return result.await()
        }

        override suspend fun markDeletableIfLastUsedBefore(
            tabIds: List<String>,
            cutoff: LocalDateTime,
        ): List<String> {
            val selectedTabId = selections.lastOrNull()?.tabId
            return write {
                val closed = tabs
                    .filter { it.tabId in tabIds && it.tabId != selectedTabId && !it.deletable && it.lastAccessTime?.isBefore(cutoff) == true }
                    .map { it.tabId }
                update(closed) { it.copy(deletable = true) }
                closed
            }
        }

        override suspend fun getSelectedTab() = selections.lastOrNull()

        var beforeGetTab: suspend () -> Unit = {}

        override suspend fun getTab(tabId: String): TabEntity? {
            beforeGetTab()
            return tabs.find { it.tabId == tabId }
        }

        override suspend fun updateTabLastAccess(tabId: String) = update(listOf(tabId)) { it.copy(lastAccessTime = NOW) }

        override suspend fun select(tabId: String) {
            selections += tabs.first { it.tabId == tabId }
        }

        override suspend fun markDeletable(tab: TabEntity) {
            setTabs(tabs.filterNot { it.deletable })
            markDeletable(listOf(tab.tabId))
        }

        override suspend fun markDeletable(tabIds: List<String>) = update(tabIds) { it.copy(deletable = true) }

        override suspend fun undoDeletable(
            tabIds: List<String>,
            moveActiveTabToEnd: Boolean,
        ) {
            write { update(tabIds) { it.copy(deletable = false) } }
        }

        override suspend fun deleteTabs(tabIds: List<String>) = setTabs(tabs.filterNot { it.tabId in tabIds })

        override suspend fun purgeDeletableTabs() {
            write { setTabs(tabs.filterNot { it.deletable }) }
        }

        private fun update(
            tabIds: List<String>,
            change: (TabEntity) -> TabEntity,
        ) = setTabs(tabs.map { if (it.tabId in tabIds) change(it) else it })
    }

    private companion object {
        val NOW: LocalDateTime = LocalDateTime.of(2026, 6, 30, 12, 0)
        const val CHAT_URL = "https://duck.ai/chat"
    }
}
