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

import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.cash.turbine.test
import com.duckduckgo.app.global.db.AppDatabase
import com.duckduckgo.app.tabs.TabManagerFeatureFlags
import com.duckduckgo.app.tabs.db.TabsDao
import com.duckduckgo.app.tabs.inactive.InactiveTabsRule.MoveAfter
import com.duckduckgo.app.tabs.inactive.InactiveTabsRule.NeverMove
import com.duckduckgo.app.tabs.inactive.InactiveTabsRule.Unavailable
import com.duckduckgo.app.tabs.model.TabDataRepository
import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.app.tabs.model.TabSelectionEntity
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.test.InstantSchedulersRule
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.spy
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import java.time.LocalDateTime

/** Runs the repository and [RealInactiveTabs] on a real database. */
@RunWith(AndroidJUnit4::class)
class InactiveTabsRepositoryTest {

    @get:Rule
    val instantTaskExecutorRule = InstantTaskExecutorRule()

    @get:Rule
    val schedulers = InstantSchedulersRule()

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val policy = FakeInactiveTabsPolicy(MoveAfter(21, NOW.minusDays(21)))
    private val timeProvider = FakeCurrentTimeProvider()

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
        repository = repository(BrowserMode.REGULAR, policy)
        inactiveTabs = RealInactiveTabs(dao, policy, timeProvider, coroutineRule.testDispatcherProvider)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun whenActiveTabsHaveTwoReadersThenTheyShareOneSource() = runTest {
        givenTabs(active("a"), active("b"), inactive("c"), selected = "a")
        dao = spy(dao)
        repository = repository(BrowserMode.REGULAR, policy)

        repository.flowActiveTabs.test {
            assertEquals(listOf("a", "b"), awaitItem().map { it.tabId })
            assertEquals(listOf("a", "b"), repository.flowActiveTabs.first().map { it.tabId })
        }

        verify(dao, times(1)).flowTabsWithSelection()
    }

    @Test
    fun whenSelectedTabClosedAndNextByPositionIsActiveThenItIsSelected() = runTest {
        givenTabs(active("next", daysAgo = 5), active("newer", daysAgo = 1), active("closed"), selected = "closed")

        repository.delete(tab("closed"))

        assertEquals("next", selectedTabId())
    }

    @Test
    fun whenSelectedTabClosedAndNextByPositionIsInactiveThenMostRecentlyUsedActiveTabIsSelected() = runTest {
        givenTabs(
            inactive("next"),
            neverUsed("unknown"),
            active("older", daysAgo = 5),
            active("newer", daysAgo = 1),
            active("closed"),
            selected = "closed",
        )

        repository.delete(tab("closed"))

        assertEquals("newer", selectedTabId())
    }

    @Test
    fun whenSelectedTabClosedThenTabOpenedInTheBackgroundIsNotPreferredOverAUsedOne() = runTest {
        givenTabs(
            inactive("next"),
            active("background").copy(viewed = false),
            active("used", daysAgo = 5),
            active("closed"),
            selected = "closed",
        )

        repository.delete(tab("closed"))

        assertEquals("used", selectedTabId())
    }

    @Test
    fun whenOnlyNeverViewedActiveTabsLeftThenFirstByPositionIsSelected() = runTest {
        givenTabs(
            inactive("next"),
            active("first", daysAgo = 5).copy(viewed = false),
            neverUsed("second"),
            active("third").copy(viewed = false),
            active("closed"),
            selected = "closed",
        )

        repository.delete(tab("closed"))

        assertEquals("first", selectedTabId())
    }

    @Test
    fun whenOnlyActiveTabsLeftHaveNoLastAccessThenFirstByPositionIsSelected() = runTest {
        givenTabs(inactive("next"), neverUsed("first"), neverUsed("second"), active("closed"), selected = "closed")

        repository.delete(tab("closed"))

        assertEquals("first", selectedTabId())
    }

    @Test
    fun whenOnlyInactiveTabsLeftThenNewTabPageIsCreatedAndSelected() = runTest {
        givenTabs(inactive("a"), inactive("b"), active("closed"), selected = "closed")

        repository.delete(tab("closed"))

        assertNewTabPageSelectedAfter("a", "b")
    }

    @Test
    fun whenLastTabClosedThenNothingIsCreated() = runTest {
        givenTabs(active("closed"), selected = "closed")

        repository.delete(tab("closed"))

        assertTrue(dao.tabs().isEmpty())
    }

    @Test
    fun whenChildClosedAndParentIsActiveThenParentIsSelected() = runTest {
        givenTabs(active("newer"), active("parent", daysAgo = 5), active("child").copy(sourceTabId = "parent"), selected = "child")

        repository.deleteTabAndSelectSource("child")

        assertEquals("parent", selectedTabId())
    }

    @Test
    fun whenChildClosedAndParentIsInactiveThenActiveTabIsSelectedAndParentIdIsStillEmitted() = runTest {
        givenTabs(inactive("parent"), active("older", daysAgo = 5), active("newer"), active("child").copy(sourceTabId = "parent"), selected = "child")

        repository.childClosedTabs.test {
            repository.deleteTabAndSelectSource("child")

            assertEquals("parent", awaitItem())
        }
        assertEquals("newer", selectedTabId())
    }

    @Test
    fun whenUnselectedChildOfInactiveParentClosedThenSelectionIsKept() = runTest {
        givenTabs(
            inactive("parent"),
            active("newer"),
            active("current", daysAgo = 2),
            active("child").copy(sourceTabId = "parent"),
            selected = "current",
        )

        repository.deleteTabAndSelectSource("child")

        assertEquals("current", selectedTabId())
    }

    @Test
    fun whenSeveralTabsClosedThenInactiveTabIsNotSelected() = runTest {
        givenTabs(inactive("next"), active("closed1"), active("left", daysAgo = 3), active("closed2"), selected = "closed2")

        repository.deleteTabs(listOf("closed1", "closed2"))

        assertEquals("left", selectedTabId())
    }

    @Test
    fun whenPurgeRemovesSelectedTabThenInactiveTabIsNotSelected() = runTest {
        givenTabs(active("left"), active("closed"), inactive("last"), selected = "closed")
        repository.markDeletable(listOf("closed"))

        repository.purgeDeletableTabs()

        assertEquals("left", selectedTabId())
    }

    @Test
    fun whenPurgeLeavesOnlyInactiveTabsThenNewTabPageIsCreatedAndSelected() = runTest {
        givenTabs(inactive("a"), active("closed"), selected = "closed")
        repository.markDeletable(listOf("closed"))

        repository.purgeDeletableTabs()

        assertNewTabPageSelectedAfter("a")
    }

    @Test
    fun whenFlagIsOffThenSelectionIsByPositionEvenIfTheTabIsOld() = runTest {
        policy.currentRule.value = Unavailable
        givenTabs(inactive("next"), active("newer"), active("closed"), selected = "closed")

        repository.delete(tab("closed"))

        assertEquals("next", selectedTabId())
    }

    @Test
    fun whenFireModeThenOldTabsAreNeverInactive() = runTest {
        val fireRepository = repository(BrowserMode.FIRE, policy = null)
        givenTabs(inactive("next"), active("newer"), active("closed"), selected = "closed")

        assertEquals(listOf("next", "newer", "closed"), fireRepository.flowActiveTabs.first().map { it.tabId })
        fireRepository.delete(tab("closed"))

        assertEquals("next", selectedTabId())
    }

    @Test
    fun whenPurgingExactTabsThenOnlyThoseStillDeletableAreDeleted() = runTest {
        givenTabs(active("left"), active("undone"), active("closed"), active("otherClosed"), selected = "closed")
        repository.markDeletable(listOf("closed", "otherClosed"))

        val deleted = repository.purgeDeletableTabs(listOf("closed", "undone", "unknown"))

        assertEquals(listOf("closed"), deleted)
        assertEquals(listOf("left", "undone"), dao.tabs().map { it.tabId })
        assertEquals(listOf("otherClosed"), dao.getDeletableTabIds())
        assertEquals("undone", selectedTabId())
    }

    @Test
    fun whenPurgingExactTabsLeavesOnlyInactiveTabsThenNewTabPageIsCreatedAndSelected() = runTest {
        givenTabs(inactive("a"), active("closed"), selected = "closed")
        repository.markDeletable(listOf("closed"))

        repository.purgeDeletableTabs(listOf("closed"))

        assertNewTabPageSelectedAfter("a")
    }

    @Test
    fun whenDeletingTabsLastUsedBeforeThenSelectedDeletableAndUnknownTabsAreKept() = runTest {
        val cutoff = NOW.minusDays(50)
        givenTabs(
            TabEntity("old", lastAccessTime = cutoff.minusSeconds(1)),
            TabEntity("atCutoff", lastAccessTime = cutoff),
            TabEntity("deletable", lastAccessTime = cutoff.minusDays(1), deletable = true),
            neverUsed("unknown"),
            TabEntity("selected", lastAccessTime = cutoff.minusDays(1)),
            selected = "selected",
        )

        assertEquals(listOf("old"), repository.deleteTabsLastUsedBefore(cutoff))

        assertEquals(listOf("atCutoff", "unknown", "selected"), dao.tabs().map { it.tabId })
        assertEquals(listOf("deletable"), dao.getDeletableTabIds())
        assertEquals("selected", selectedTabId())
    }

    @Test
    fun whenDeletingMoreTabsThanOneQueryCanTakeThenAllAreDeleted() = runTest {
        val old = (1..2000).map { inactive("old$it") }
        givenTabs(*old.toTypedArray(), active("selected"), selected = "selected")

        assertEquals(2000, repository.deleteTabsLastUsedBefore(NOW.minusDays(50)).size)

        assertEquals(listOf("selected"), dao.tabs().map { it.tabId })
    }

    @Test
    fun whenDefaultTabRequestedThenOnlyAddedIfNoTabIsActive() = runTest {
        givenTabs(inactive("a"), active("b"), selected = "b")
        repository.addDefaultTab()
        assertEquals(listOf("a", "b"), dao.tabs().map { it.tabId })

        repository.markDeletable(listOf("b"))
        repository.addDefaultTab()

        assertNewTabPageSelectedAfter("a")
    }

    @Test
    fun whenAnOldTabIsLeftForAnotherOldOneThenNeitherIsEverInactive() = runTest {
        givenTabs(inactive("a"), inactive("b"), selected = "a")

        inactiveTabs.state.test {
            assertEquals(InactiveTabsState.On(21, setOf("b")), awaitItem())

            repository.select("b")

            assertEquals(InactiveTabsState.On(21, emptySet()), awaitItem())
            expectNoEvents()
        }
    }

    @Test
    fun whenInactiveTabSelectedThenItJoinsTheActiveTabs() = runTest {
        givenTabs(inactive("a"), active("b"), selected = "b")

        repository.flowActiveTabs.test {
            assertEquals(listOf("b"), awaitItem().map { it.tabId })

            repository.select("a")

            assertEquals(listOf("a", "b"), awaitItem().map { it.tabId })
        }
    }

    @Test
    fun whenRuleChangesThenActiveTabsAndStateFollow() = runTest {
        givenTabs(inactive("a"), active("b"), selected = "b")
        assertEquals(listOf("b"), repository.flowActiveTabs.first().map { it.tabId })

        policy.currentRule.value = NeverMove
        assertEquals(InactiveTabsState.NeverMove, inactiveTabs.state.first())
        assertEquals(listOf("a", "b"), repository.flowActiveTabs.first().map { it.tabId })

        policy.currentRule.value = Unavailable
        assertEquals(InactiveTabsState.Unavailable, inactiveTabs.state.first())
        assertEquals(listOf("a", "b"), repository.flowActiveTabs.first().map { it.tabId })
    }

    @Test
    fun whenRestoredThenTabsAreActiveAndSelectedTabStaysTheMostRecent() = runTest {
        givenTabs(inactive("a"), inactive("b"), inactive("c"), inactive("selected"), selected = "selected")

        inactiveTabs.restore(listOf("a", "b"))

        assertEquals(InactiveTabsState.On(21, setOf("c")), inactiveTabs.state.first())
        assertEquals("selected", selectedTabId())
        assertEquals("selected", dao.tabs().maxByOrNull { it.lastAccessTime!! }?.tabId)
        assertTrue(tab("selected").lastAccessTime!! > tab("a").lastAccessTime!!)
        assertTrue(tab("selected").lastAccessTime!! > tab("b").lastAccessTime!!)
    }

    @Test
    fun whenMostRecentTabWasNeverViewedThenLastAccessedTabIsTheMostRecentViewedOne() = runTest {
        givenTabs(active("viewed", daysAgo = 1).withPage(), active("background").withPage().copy(viewed = false), selected = null)

        assertEquals("viewed", repository.getLastAccessedTab()?.tabId)
        assertEquals("viewed", repository.flowLastAccessedTab.first()?.tabId)
    }

    @Test
    fun whenLastAccessedTabIsInactiveThenItIsNotOffered() = runTest {
        givenTabs(inactive("a").withPage(), selected = null)

        assertNull(repository.getLastAccessedTab())
        assertNull(repository.flowLastAccessedTab.first())

        policy.currentRule.value = Unavailable
        assertEquals("a", repository.getLastAccessedTab()?.tabId)
        assertEquals("a", repository.flowLastAccessedTab.first()?.tabId)
    }

    @Test
    fun whenTabOpenedInBackgroundThenItCountsAsUsedNow() = runTest {
        givenTabs(active("current"), selected = "current")

        repository.addNewTabAfterExistingTab("https://example.com", "current")

        assertEquals(NOW, dao.tabs().single { it.tabId != "current" }.lastAccessTime)
    }

    @Test
    fun whenNewTabOpenedAfterALongBreakThenTheTabLeftBehindCountsAsUsedNow() = runTest {
        givenTabs(active("other", daysAgo = 1).withPage(), inactive("left").withPage(), selected = "left")

        repository.add()

        assertEquals(NOW, tab("left").lastAccessTime)
        assertEquals(InactiveTabsState.On(21, emptySet()), inactiveTabs.state.first())
        assertEquals("left", repository.getLastAccessedTab()?.tabId)
        assertEquals("left", repository.flowLastAccessedTab.first()?.tabId)
    }

    @Test
    fun whenPageOpenedAfterALongBreakThenTheTabLeftBehindCountsAsUsedNow() = runTest {
        val waysToOpenAPage = listOf<suspend () -> Unit>(
            { repository.add("https://external.com") },
            { repository.selectByUrlOrNewTab("https://other.com") },
            { repository.selectByUrlOrNewTab("https://new.com") },
            { repository.select("other") },
        )
        waysToOpenAPage.forEach { open ->
            dao.deleteAllTabs()
            givenTabs(active("other", daysAgo = 1), inactive("left"), selected = "left")

            open()

            assertNotEquals("left", selectedTabId())
            assertEquals(NOW, tab("left").lastAccessTime)
        }
    }

    @Test
    fun whenTheTabLeftBehindWouldStayActiveThenItsLastAccessIsKept() = runTest {
        givenTabs(active("left", daysAgo = 20), neverUsed("unknown"), active("other"), selected = "left")

        repository.select("unknown")
        repository.select("other")

        assertEquals(NOW.minusDays(20), tab("left").lastAccessTime)
        assertNull(tab("unknown").lastAccessTime)
    }

    @Test
    fun whenTheSelectedTabIsSelectedAgainThenItsLastAccessIsKept() = runTest {
        givenTabs(inactive("selected"), selected = "selected")

        repository.select("selected")

        assertEquals(NOW.minusDays(60), tab("selected").lastAccessTime)
    }

    @Test
    fun whenNoTabCanBeInactiveThenTheTabLeftBehindKeepsItsLastAccess() = runTest {
        val repositories = listOf(
            repository(BrowserMode.REGULAR, FakeInactiveTabsPolicy(Unavailable)),
            repository(BrowserMode.REGULAR, FakeInactiveTabsPolicy(NeverMove)),
            repository(BrowserMode.FIRE, policy = null),
        )
        repositories.forEach { repository ->
            dao.deleteAllTabs()
            givenTabs(inactive("left"), inactive("other"), selected = "left")

            repository.select("other")
            repository.add("https://example.com")

            assertEquals(NOW.minusDays(60), tab("left").lastAccessTime)
            assertEquals(NOW.minusDays(60), tab("other").lastAccessTime)
        }
    }

    @Test
    fun whenTabIsLeftAfterALongBreakThenAutoCloseKeepsItBeforeAndAfter() = runTest {
        givenTabs(inactive("left"), inactive("old"), selected = "left")

        assertEquals(listOf("old"), repository.deleteTabsLastUsedBefore(NOW.minusDays(50)))
        repository.add()

        assertTrue(repository.deleteTabsLastUsedBefore(NOW.minusDays(50)).isEmpty())
        assertNotNull(dao.tab("left"))
    }

    @Test
    fun whenTheCallerIsCancelledRightAfterSelectingThenTheTabIsStillSelected() = runTest {
        givenTabs(active("a"), active("b"), selected = "a")
        val cutoffRequested = CompletableDeferred<Unit>()
        val cutoff = CompletableDeferred<LocalDateTime?>()
        val slowPolicy = object : InactiveTabsPolicy by policy {
            override suspend fun inactiveCutoff(): LocalDateTime? {
                cutoffRequested.complete(Unit)
                return cutoff.await()
            }
        }
        val repository = repository(BrowserMode.REGULAR, slowPolicy)

        val caller = launch { repository.select("b") }
        cutoffRequested.await()
        caller.cancel()
        cutoff.complete(null)
        caller.join()

        assertEquals("b", selectedTabId())
    }

    private fun givenTabs(vararg tabs: TabEntity, selected: String?) {
        // Parents go first, for the foreign key from a child to its source tab.
        tabs.mapIndexed { index, tab -> tab.copy(position = index) }.sortedBy { it.sourceTabId != null }.forEach { dao.insertTab(it) }
        dao.insertTabSelection(TabSelectionEntity(tabId = selected))
    }

    private fun assertNewTabPageSelectedAfter(vararg existingTabIds: String) {
        val tabs = dao.tabs()
        assertEquals(existingTabIds.toList(), tabs.dropLast(1).map { it.tabId })
        assertEquals(tabs.last().tabId, selectedTabId())
        assertNull(tabs.last().url)
        assertTrue(tabs.last().viewed)
    }

    private fun tab(tabId: String): TabEntity = dao.tab(tabId)!!

    private fun selectedTabId(): String? = dao.selectedTab()?.tabId

    private fun active(tabId: String, daysAgo: Long = 0) = TabEntity(tabId, url = "https://$tabId.com", lastAccessTime = NOW.minusDays(daysAgo))

    private fun inactive(tabId: String) = active(tabId, daysAgo = 60)

    private fun neverUsed(tabId: String) = TabEntity(tabId, url = "https://$tabId.com")

    private fun TabEntity.withPage() = copy(title = tabId)

    private fun repository(browserMode: BrowserMode, policy: InactiveTabsPolicy?) = TabDataRepository(
        tabsDao = dao,
        siteFactory = mock(),
        webViewPreviewPersister = mock(),
        faviconManager = mock(),
        tabSwitcherDataStore = mock(),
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
