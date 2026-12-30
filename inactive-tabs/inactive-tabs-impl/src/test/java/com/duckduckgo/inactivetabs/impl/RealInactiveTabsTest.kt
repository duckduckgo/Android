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

package com.duckduckgo.inactivetabs.impl

import app.cash.turbine.test
import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.feature.toggles.api.Toggle.State
import com.duckduckgo.inactivetabs.api.InactiveTabsState
import com.duckduckgo.inactivetabs.api.InactiveTabsState.MoveAfter
import com.duckduckgo.inactivetabs.api.InactiveTabsState.NeverMove
import com.duckduckgo.inactivetabs.api.InactiveTabsState.Unavailable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.verifyNoInteractions
import java.time.LocalDateTime

class RealInactiveTabsTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val now = LocalDateTime.of(2026, 6, 30, 12, 0)
    private val timeProvider = FakeTimeProvider(now)
    private val clock = InactiveTabsClock(timeProvider)
    private val settingsStore = FakeInactiveTabsSettingsStore()
    private val feature = inactiveTabsFeature(coroutineRule.testDispatcher)

    @Before
    fun setUp() {
        setFeatureEnabled(true)
    }

    @Test
    fun whenTabWasLastUsedExactlyAtTheThresholdThenItIsActive() = runTest {
        assertEquals(moveAfter21Days(), stateOf(tab("a", now.minusDays(21))))
    }

    @Test
    fun whenTabWasLastUsedJustBeforeTheThresholdThenItIsInactive() = runTest {
        assertEquals(moveAfter21Days("a"), stateOf(tab("a", now.minusDays(21).minusNanos(1_000_000))))
    }

    @Test
    fun whenLastAccessTimeIsUnknownThenTabIsActive() = runTest {
        assertEquals(moveAfter21Days(), stateOf(tab("a", lastAccessTime = null)))
    }

    @Test
    fun whenBlankTabIsOldThenItIsActive() = runTest {
        val noUrl = tab("a", OLD).copy(url = null)
        val emptyUrl = tab("b", OLD).copy(url = "")

        assertEquals(moveAfter21Days("c"), stateOf(noUrl, emptyUrl, tab("c", OLD)))
    }

    @Test
    fun whenAboutBlankTabIsOldThenItIsInactive() = runTest {
        val aboutBlank = tab("a", OLD).copy(url = "", title = "about:blank")

        assertEquals(moveAfter21Days("a"), stateOf(aboutBlank, tab("b", now)))
    }

    @Test
    fun whenSelectedTabIsOldThenOnlyTheOtherOldTabsAreInactive() = runTest {
        val repository = FakeTabRepository(listOf(tab("a", OLD), tab("b", OLD), tab("c", now)), storedSelectedTabId = "a")

        assertEquals(moveAfter21Days("b"), testee(repository).state.first())
    }

    @Test
    fun whenFeatureIsDisabledThenStateIsUnavailableAndTabsAreNotRead() = runTest {
        setFeatureEnabled(false)
        val repository: TabRepository = mock()

        assertEquals(Unavailable, testee(repository).state.first())

        verifyNoInteractions(repository)
    }

    @Test
    fun whenFeatureIsDisabledAndIoIsBusyThenStateDoesNotWait() = runTest {
        setFeatureEnabled(false)

        testee(FakeTabRepository(), BusyIoDispatcherProvider()).state.test {
            assertEquals(Unavailable, awaitItem())
        }
    }

    @Test
    fun whenThresholdIsNeverThenStateIsNeverMoveAndTabsAreNotRead() = runTest {
        settingsStore.setThreshold(InactiveTabsThreshold.NEVER)
        val repository: TabRepository = mock()

        assertEquals(NeverMove, testee(repository).state.first())

        verifyNoInteractions(repository)
    }

    @Test
    fun whenThresholdChangesThenItAppliesImmediately() = runTest {
        testee(FakeTabRepository(listOf(tab("a", now.minusDays(10))))).state.test {
            assertEquals(moveAfter21Days(), awaitItem())

            settingsStore.setThreshold(InactiveTabsThreshold.SEVEN_DAYS)
            assertEquals(MoveAfter(days = 7, inactiveTabIds = setOf("a")), expectMostRecentItem())

            settingsStore.setThreshold(InactiveTabsThreshold.NEVER)
            assertEquals(NeverMove, expectMostRecentItem())
        }
    }

    @Test
    fun whenFeatureIsTurnedOffAndOnThenItAppliesImmediately() = runTest {
        testee(FakeTabRepository(listOf(tab("a", OLD)))).state.test {
            assertEquals(moveAfter21Days("a"), awaitItem())

            setFeatureEnabled(false)
            assertEquals(Unavailable, awaitItem())

            setFeatureEnabled(true)
            assertEquals(moveAfter21Days("a"), awaitItem())
        }
    }

    @Test
    fun whenAppComesToTheForegroundLaterThenTabBecomesInactive() = runTest {
        testee(FakeTabRepository(listOf(tab("a", now.minusDays(20))))).state.test {
            assertEquals(moveAfter21Days(), awaitItem())

            timeProvider.now = now.plusDays(2)
            expectNoEvents()
            clock.onStart(mock())

            assertEquals(moveAfter21Days("a"), awaitItem())
        }
    }

    @Test
    fun whenAnotherSubscriberArrivesLaterThenTheTimeIsReadAgain() = runTest {
        val testee = testee(FakeTabRepository(listOf(tab("a", now.minusDays(20)))))
        testee.state.test {
            assertEquals(moveAfter21Days(), awaitItem())
            timeProvider.now = now.plusDays(2)

            testee.state.test {
                assertEquals(moveAfter21Days("a"), expectMostRecentItem())
            }

            assertEquals(moveAfter21Days("a"), awaitItem())
        }
    }

    @Test
    fun whenAllSubscribersLeftThenTheNextOneDoesNotGetTheOldState() = runTest {
        val repository = FakeTabRepository(listOf(tab("a", OLD)))
        val testee = testee(repository)
        assertEquals(moveAfter21Days("a"), testee.state.first())

        repository.storedTabs = listOf(tab("a", now))
        repository.emitTabs()

        assertEquals(moveAfter21Days(), testee.state.first())
    }

    @Test
    fun whenSelectionIsEmittedBeforeTheRefreshedListThenTheTabJustLeftIsNeverInactive() = runTest {
        val repository = FakeTabRepository(listOf(tab("left", OLD), tab("next", now)), storedSelectedTabId = "left")
        testee(repository).state.test {
            assertEquals(moveAfter21Days(), awaitItem())

            repository.storedTabs = listOf(tab("left", now), tab("next", now))
            repository.storedSelectedTabId = "next"
            repository.emitSelectedTab()
            expectNoEvents()

            repository.emitTabs()
            expectNoEvents()
        }
    }

    @Test
    fun whenAnOldTabIsSelectedJustBeforeTheTabsAreReadThenItIsNotInactive() = runTest {
        val repository = FakeTabRepository(listOf(tab("left", OLD), tab("next", OLD)), storedSelectedTabId = "left")
        repository.beforeTabsAreRead = {
            repository.storedTabs = listOf(tab("left", now), tab("next", OLD))
            repository.storedSelectedTabId = "next"
        }

        assertEquals(moveAfter21Days(), testee(repository).state.first())
    }

    @Test
    fun whenAnOldTabIsSelectedJustAfterTheTabsAreReadThenNeitherTabIsInactive() = runTest {
        val repository = FakeTabRepository(listOf(tab("left", OLD), tab("next", OLD)), storedSelectedTabId = "left")
        repository.afterTabsAreRead = { repository.storedSelectedTabId = "next" }

        assertEquals(moveAfter21Days(), testee(repository).state.first())
    }

    @Test
    fun whenThereAreInactiveTabsAndTheTipWasNotShownThenItShouldShowUntilShown() = runTest {
        val testee = testee(FakeTabRepository(listOf(tab("a", OLD))))
        testee.shouldShowFirstTimeTip.test {
            assertTrue(awaitItem())

            testee.onFirstTimeTipShown()

            assertFalse(awaitItem())
        }
        assertFalse(testee.shouldShowFirstTimeTip.first())
    }

    @Test
    fun whenThereAreNoInactiveTabsThenTipShouldNotShow() = runTest {
        assertFalse(testee(FakeTabRepository(listOf(tab("a", now)))).shouldShowFirstTimeTip.first())
    }

    @Test
    fun whenFeatureIsDisabledThenTipShouldNotShow() = runTest {
        setFeatureEnabled(false)

        assertFalse(testee(FakeTabRepository(listOf(tab("a", OLD)))).shouldShowFirstTimeTip.first())
    }

    private suspend fun stateOf(vararg tabs: TabEntity): InactiveTabsState = testee(FakeTabRepository(tabs.toList())).state.first()

    private fun moveAfter21Days(vararg inactiveTabIds: String) = MoveAfter(days = 21, inactiveTabIds = inactiveTabIds.toSet())

    private fun tab(tabId: String, lastAccessTime: LocalDateTime?) =
        TabEntity(tabId = tabId, url = "https://$tabId.com", lastAccessTime = lastAccessTime)

    private fun setFeatureEnabled(isEnabled: Boolean) = feature.self().setRawStoredState(State(enable = isEnabled))

    private fun testee(repository: TabRepository, dispatchers: DispatcherProvider = coroutineRule.testDispatcherProvider) = RealInactiveTabs(
        tabRepository = repository,
        feature = feature,
        settingsStore = settingsStore,
        clock = clock,
        dispatchers = dispatchers,
        appCoroutineScope = coroutineRule.testScope,
    )

    private companion object {
        val OLD: LocalDateTime = LocalDateTime.of(2026, 1, 1, 12, 0)
    }
}
