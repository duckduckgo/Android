/*
 * Copyright (c) 2024 DuckDuckGo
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

package com.duckduckgo.tabs.db

import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import androidx.lifecycle.LiveData
import androidx.lifecycle.Observer
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.duckduckgo.app.global.db.AppDatabase
import com.duckduckgo.app.tabs.db.TabsDao
import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.app.tabs.model.TabSelectionEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDateTime

@RunWith(AndroidJUnit4::class)
class TabsDaoTest {

    @get:Rule
    @Suppress("unused")
    var instantTaskExecutorRule = InstantTaskExecutorRule()

    private lateinit var database: AppDatabase
    private lateinit var testee: TabsDao

    @Before
    fun before() {
        database = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        testee = database.tabsDao()
    }

    @After
    fun after() {
        database.close()
    }

    @Test
    fun whenNoTabsThenTabsIsEmpty() {
        assertTrue(testee.tabs().isEmpty())
    }

    @Test
    fun whenOnlyDeletableTabsExistTabsReturnsEmpty() {
        val deletableTab = TabEntity(
            tabId = "ID",
            position = 0,
            deletable = true,
        )
        testee.insertTab(deletableTab)

        assertTrue(testee.tabs().isEmpty())
    }

    @Test
    fun whenOnlyDeletableTabsExistTabReturnsMatch() {
        val deletableTab = TabEntity(
            tabId = "ID",
            position = 0,
            deletable = true,
        )
        testee.insertTab(deletableTab)

        assertEquals(deletableTab, testee.tab("ID"))
    }

    @Test
    fun whenNoTabsThenFirstReturnsNull() {
        assertNull(testee.firstTab())
    }

    @Test
    fun whenMultipleTabsThenFirstReturnsFirst() {
        val first = TabEntity("TAB_ID1", position = 0)
        val second = TabEntity("TAB_ID2", position = 1)
        testee.insertTab(first)
        testee.insertTab(second)
        assertEquals(first, testee.firstTab())
    }

    @Test
    fun whenTabThatExistsRetrievedThenTabReturned() {
        val tab = TabEntity("TAB_ID", position = 0)
        testee.insertTab(tab)
        assertEquals(tab, testee.tab("TAB_ID"))
    }

    @Test
    fun whenUnknownTabRetrievedThenNullReturned() {
        assertNull(testee.tab("UNKNOWN_ID"))
    }

    @Test
    fun whenTabInsertedThenItExistsInTabsList() {
        val entity = TabEntity("TAB_ID", position = 0)
        testee.insertTab(entity)
        assertTrue(testee.tabs().contains(entity))
    }

    @Test
    fun whenTabInsertedTwiceThenSecondRecordOverwritesFirst() {
        val initial = TabEntity("TAB_ID", "http//example.com", position = 0)
        val updated = TabEntity("TAB_ID", "http//updatedexample.com", position = 1)
        testee.insertTab(initial)
        testee.insertTab(updated)
        assertEquals("http//updatedexample.com", testee.tab("TAB_ID")?.url)
    }

    @Test
    fun whenNoTabsThenSelectionIsNull() {
        assertNull(testee.selectedTab())
    }

    @Test
    fun whenTabSelectionInsertedWithForeignKeyThatExistsThenRecordIsUpdated() {
        val tab = TabEntity("TAB_ID", position = 0)
        val tabSelection = TabSelectionEntity(1, "TAB_ID")
        testee.insertTab(tab)
        testee.insertTabSelection(tabSelection)
        assertEquals(tab, testee.selectedTab())
    }

    @Test
    fun whenSelectedBlankTabIsReplacedWithNonDeletableTargetThenCurrentIsDeletedAndTargetSelected() {
        val current = TabEntity("current", url = null, position = 0)
        val target = TabEntity("target", url = "https://example.com", position = 1, deletable = false)
        testee.insertTab(current)
        testee.insertTab(target)
        testee.insertTabSelection(TabSelectionEntity(tabId = current.tabId))

        assertTrue(testee.deleteSelectedBlankTabAndSelectTarget(current.tabId, target.tabId))

        assertNull(testee.tab(current.tabId))
        assertEquals(target, testee.selectedTab())
    }

    @Test
    fun whenCurrentTabIsNotSelectedThenOperationDoesNothing() {
        val current = TabEntity("current", url = null, position = 0)
        val selected = TabEntity("selected", url = "https://example.com", position = 1)
        testee.insertTab(current)
        testee.insertTab(selected)
        testee.insertTabSelection(TabSelectionEntity(tabId = selected.tabId))

        assertFalse(testee.deleteSelectedBlankTabAndSelectTarget(current.tabId, selected.tabId))

        assertUnchanged(current, selected)
        assertEquals(selected, testee.tab(selected.tabId))
    }

    @Test
    fun whenCurrentTabHasUrlThenOperationDoesNothing() {
        val current = TabEntity("current", url = "https://example.com", position = 0)
        val target = TabEntity("target", url = "https://target.example.com", position = 1)
        testee.insertTab(current)
        testee.insertTab(target)
        testee.insertTabSelection(TabSelectionEntity(tabId = current.tabId))

        assertFalse(testee.deleteSelectedBlankTabAndSelectTarget(current.tabId, target.tabId))

        assertUnchanged(current, current)
        assertEquals(target, testee.tab(target.tabId))
    }

    @Test
    fun whenCurrentTabIsMissingThenOperationDoesNothing() {
        val target = TabEntity("target", url = "https://example.com", position = 0)
        testee.insertTab(target)
        testee.insertTabSelection(TabSelectionEntity(tabId = target.tabId))

        assertFalse(testee.deleteSelectedBlankTabAndSelectTarget("current", target.tabId))

        assertUnchanged(target, target)
        assertEquals(target, testee.tab(target.tabId))
    }

    @Test
    fun whenTargetTabIsMissingThenOperationDoesNothing() {
        val current = TabEntity("current", url = null, position = 0)
        testee.insertTab(current)
        testee.insertTabSelection(TabSelectionEntity(tabId = current.tabId))

        assertFalse(testee.deleteSelectedBlankTabAndSelectTarget(current.tabId, "target"))

        assertUnchanged(current, current)
    }

    @Test
    fun whenTargetIsDeletableThenOperationDoesNothing() {
        val current = TabEntity("current", url = null, position = 0)
        val target = TabEntity("target", url = "https://example.com", position = 1, deletable = true)
        testee.insertTab(current)
        testee.insertTab(target)
        testee.insertTabSelection(TabSelectionEntity(tabId = current.tabId))

        assertFalse(testee.deleteSelectedBlankTabAndSelectTarget(current.tabId, target.tabId))

        assertUnchanged(current, current)
        assertEquals(target, testee.tab(target.tabId))
    }

    @Test
    fun whenCurrentAndTargetAreEqualThenOperationDoesNothing() {
        val current = TabEntity("current", url = null, position = 0)
        testee.insertTab(current)
        testee.insertTabSelection(TabSelectionEntity(tabId = current.tabId))

        assertFalse(testee.deleteSelectedBlankTabAndSelectTarget(current.tabId, current.tabId))

        assertUnchanged(current, current)
    }

    private fun assertUnchanged(current: TabEntity, selected: TabEntity) {
        assertEquals(current, testee.tab(current.tabId))
        assertEquals(selected, testee.selectedTab())
    }

    @Test
    fun whenTabIsUpdatedThenExistingRecordIsUpdated() {
        val initial = TabEntity("TAB_ID", "http//example.com", position = 0)
        val updated = TabEntity("TAB_ID", "http//updatedexample.com", position = 1)
        testee.insertTab(initial)
        testee.updateTab(updated)
        assertEquals("http//updatedexample.com", testee.tab("TAB_ID")?.url)
    }

    @Test
    fun whenUnknownTabIsUpdatedThenNothingHappens() {
        val tab = TabEntity("TAB_ID", "http//updatedexample.com", position = 0)
        testee.updateTab(tab)
        assertNull(testee.tab("TAB_ID"))
    }

    @Test
    fun whenTabThatWasSelectedDeletedThenSelectedTabIsNull() {
        val tab = TabEntity("TAB_ID", position = 0)
        val tabSelection = TabSelectionEntity(1, "TAB_ID")

        testee.insertTab(tab)
        testee.insertTabSelection(tabSelection)
        testee.deleteTab(tab)

        assertNull(testee.selectedTab())
    }

    @Test
    fun whenTabThatExistsIsDeletedThenItIsRemovedFromListAndOtherElementsRemain() {
        val first = TabEntity("TAB_ID1", position = 0)
        val second = TabEntity("TAB_ID2", position = 1)

        testee.insertTab(first)
        testee.insertTab(second)
        testee.deleteTab(first)

        assertFalse(testee.tabs().contains(first))
        assertTrue(testee.tabs().contains(second))
    }

    @Test
    fun whenTabThatDoesNotExistIsDeletedThenListIsUnchanged() {
        val first = TabEntity("TAB_ID1", position = 0)
        val second = TabEntity("TAB_ID2", position = 1)
        testee.insertTab(first)
        testee.deleteTab(second)
        assertTrue(testee.tabs().contains(first))
    }

    @Test
    fun whenDeleteAllCalledThenAllElementsRemoves() {
        val first = TabEntity("TAB_ID1", position = 0)
        val second = TabEntity("TAB_ID2", position = 1)

        testee.insertTab(first)
        testee.insertTab(second)
        testee.deleteAllTabs()

        assertFalse(testee.tabs().contains(first))
        assertFalse(testee.tabs().contains(second))
    }

    @Test
    fun whenDeleteBlankCalledThenBlankElementsRemoved() {
        val first = TabEntity("TAB_ID1", position = 0)
        val second = TabEntity("TAB_ID2", "http://example.com", position = 1)
        val third = TabEntity("TAB_ID3", position = 2)

        testee.insertTab(first)
        testee.insertTab(second)
        testee.insertTab(third)

        testee.deleteBlankTabs()

        assertFalse(testee.tabs().contains(first))
        assertTrue(testee.tabs().contains(second))
        assertFalse(testee.tabs().contains(third))
    }

    @Test
    fun whenTabAddedAndSelectedThenRecordUpdatedAndAnyOldBlankTabsRemoved() {
        val first = TabEntity("TAB_ID1", position = 1)
        val second = TabEntity("TAB_ID2", position = 2)

        testee.addAndSelectTab(first)
        testee.addAndSelectTab(second)

        assertFalse(testee.tabs().contains(first))
        assertTrue(testee.tabs().contains(second))
        assertEquals(second, testee.selectedTab())
    }

    @Test
    fun whenTabInsertedAtPositionThenOtherTabsReordered() {
        testee.insertTab(TabEntity("TAB_ID1", position = 0))
        testee.insertTab(TabEntity("TAB_ID2", position = 1))
        testee.insertTab(TabEntity("TAB_ID3", position = 2))

        testee.insertTabAtPosition(TabEntity("TAB_ID4", position = 0))

        val tabs = testee.tabs()

        assertEquals(0, tabs[0].position)
        assertEquals("TAB_ID4", tabs[0].tabId)

        assertEquals(1, tabs[1].position)
        assertEquals("TAB_ID1", tabs[1].tabId)

        assertEquals(2, tabs[2].position)
        assertEquals("TAB_ID2", tabs[2].tabId)

        assertEquals(3, tabs[3].position)
        assertEquals("TAB_ID3", tabs[3].tabId)
    }

    @Test
    fun whenSourceTabDeletedThenRelatedTabsUpdated() {
        val firstTab = TabEntity("TAB_ID", "http//updatedexample.com", position = 0)
        val secondTab = TabEntity("TAB_ID_1", "http//updatedexample.com", position = 1, sourceTabId = "TAB_ID")
        testee.insertTab(firstTab)
        testee.insertTab(secondTab)

        testee.deleteTab(firstTab)

        assertNotNull(testee.tab("TAB_ID_1"))
        assertNull(testee.tab("TAB_ID_1")?.sourceTabId)
    }

    @Test
    fun whenGetDeletableTabIdsCalledThenReturnListWithDeletableTabIds() {
        val firstTabNonDeletable = TabEntity("TAB_ID_1", "http//www.example.com", position = 0, deletable = false)
        val secondTabDeletable = TabEntity("TAB_ID_2", "http//www.example.com", position = 1, deletable = true)
        testee.insertTab(firstTabNonDeletable)
        testee.insertTab(secondTabDeletable)

        val deletableTabIds = testee.getDeletableTabIds()

        assertEquals(listOf("TAB_ID_2"), deletableTabIds)
    }

    @Test
    fun deleteTabsMarkedAsDeletableDeletesOnlyDeletableTabs() {
        testee.insertTab(TabEntity("TAB_ID1", position = 0, deletable = true))
        val tab = TabEntity("TAB_ID2", position = 1)
        testee.insertTab(tab)

        testee.deleteTabsMarkedAsDeletable()

        assertNull(testee.tab("TAB_ID1"))
        assertEquals(tab, testee.tab("TAB_ID2"))
    }

    @Test
    fun whenSelectedTabMarkedAsDeletableAndPurgedThenUpdateSelection() {
        val tab = TabEntity(
            tabId = "TAB_ID",
            url = "www.duckduckgo.com",
            position = 0,
        )
        val deletableTab = TabEntity(
            tabId = "TAB_ID_1",
            url = "www.duckduckgo.com",
            position = 1,
            deletable = true,
        )

        testee.insertTab(tab)
        testee.addAndSelectTab(deletableTab)
        testee.purgeDeletableTabsAndUpdateSelection()

        assertEquals(tab, testee.selectedTab())
    }

    @Test
    fun whenMarkTabAsDeletableThenModifyOnlyDeletableColumn() {
        val tab = TabEntity(
            tabId = "TAB_ID",
            url = "www.duckduckgo.com",
            position = 0,
        )

        testee.insertTab(tab)
        testee.markTabAsDeletable(tab.copy(url = "www.other.com"))

        assertEquals(tab.copy(deletable = true), testee.tab(tab.tabId))
    }

    @Test
    fun whenChildTabMarkedDeletableWhileSourcePendingUndoThenSourceIsPurgedAndChildIsUndoable() {
        val source = TabEntity(tabId = "SOURCE", url = "https://example.com", position = 0)
        val child = TabEntity(tabId = "CHILD", url = "https://example.com/child", position = 1, sourceTabId = "SOURCE")
        testee.insertTab(source)
        testee.insertTab(child)
        testee.markTabAsDeletable(source)

        val purgedTabIds = testee.markTabAsDeletable(child)

        assertEquals(listOf("SOURCE"), purgedTabIds)
        assertNull(testee.tab("SOURCE"))
        assertEquals(child.copy(deletable = true, sourceTabId = null), testee.tab("CHILD"))
    }

    @Test
    fun whenUndoDeletableTabThenModifyOnlyDeletableColumn() {
        val tab = TabEntity(
            tabId = "TAB_ID",
            url = "www.duckduckgo.com",
            position = 0,
            deletable = true,
        )

        testee.insertTab(tab)
        testee.undoDeletableTab(tab.copy(url = "www.other.com"))

        assertEquals(tab.copy(deletable = false), testee.tab(tab.tabId))
    }

    @Test
    fun whenSelectTabByUrlAndTabExistsThenTabIdReturned() = runTest {
        val tab = TabEntity(
            tabId = "TAB_ID",
            url = "https://www.duckduckgo.com/",
            position = 0,
            deletable = true,
        )

        testee.insertTab(tab)
        val tabId = testee.selectTabByUrl("https://www.duckduckgo.com/")

        assertEquals(tabId, tab.tabId)
    }

    @Test
    fun whenSelectTabByUrlAndTabDoesNotExistThenNullReturned() = runTest {
        val tab = TabEntity(
            tabId = "TAB_ID",
            url = "https://www.duckduckgo.com/",
            position = 0,
        )

        testee.insertTab(tab)
        val tabId = testee.selectTabByUrl("https://www.quackquackno.com/")

        assertNull(tabId)
    }

    @Test
    fun whenNoTabsThenFlowSelectedTabIsNull() {
        val selectedTab = testee.liveSelectedTab().getCurrentValueOrNull()
        assertNull(selectedTab)
    }

    @Test
    fun whenTabSelectionInsertedWithForeignKeyThatExistsThenFlowSelectedTabIsUpdated() {
        val tab = TabEntity("TAB_ID", position = 0)
        val tabSelection = TabSelectionEntity(1, "TAB_ID")

        testee.insertTab(tab)
        testee.insertTabSelection(tabSelection)

        val selectedTab = testee.liveSelectedTab().getCurrentValueOrNull()
        assertEquals(tab, selectedTab)
    }

    @Test
    fun whenTabThatWasSelectedDeletedThenFlowSelectedTabIsNull() {
        val tab = TabEntity("TAB_ID", position = 0)
        val tabSelection = TabSelectionEntity(1, "TAB_ID")

        testee.insertTab(tab)
        testee.insertTabSelection(tabSelection)
        testee.deleteTab(tab)

        val selectedTab = testee.liveSelectedTab().getCurrentValueOrNull()
        assertNull(selectedTab)
    }

    @Test
    fun whenMarkTabsAsDeletableThenModifyOnlyDeletableColumn() {
        val tab1 = TabEntity(tabId = "TAB_ID1", url = "www.duckduckgo.com", position = 0)
        val tab2 = TabEntity(tabId = "TAB_ID2", url = "www.duckduckgo.com", position = 1)

        testee.insertTab(tab1)
        testee.insertTab(tab2)
        testee.markTabsAsDeletable(listOf(tab1.tabId, tab2.tabId))

        assertEquals(tab1.copy(deletable = true), testee.tab(tab1.tabId))
        assertEquals(tab2.copy(deletable = true), testee.tab(tab2.tabId))
    }

    @Test
    fun whenMarkingTabsLastUsedBeforeCutoffThenOnlyThoseAreMarkedAndReturned() {
        val cutoff = LocalDateTime.of(2026, 6, 9, 12, 0)
        val old = cutoff.minusSeconds(1)
        listOf("OLD" to old, "SELECTED" to old, "USED" to cutoff, "UNKNOWN" to null, "WAITING" to old, "NOT_ASKED" to old)
            .forEachIndexed { index, (tabId, lastAccess) -> testee.insertTab(TabEntity(tabId, position = index, lastAccessTime = lastAccess)) }
        testee.insertTabSelection(TabSelectionEntity(tabId = "SELECTED"))
        testee.markTabsAsDeletable(listOf("WAITING"))

        val marked = testee.markTabsAsDeletableIfLastUsedBefore(listOf("OLD", "SELECTED", "USED", "UNKNOWN", "WAITING", "GONE"), cutoff)

        assertEquals(listOf("OLD"), marked)
        assertEquals(setOf("OLD", "WAITING"), testee.getDeletableTabIds().toSet())
    }

    @Test
    fun whenSelectedTabWasDeletedThenTabsLastUsedBeforeCutoffAreStillMarked() {
        val cutoff = LocalDateTime.of(2026, 6, 9, 12, 0)
        val selected = TabEntity("SELECTED", position = 0)
        val other = TabEntity("OTHER", position = 1)
        listOf(selected, other, TabEntity("OLD", position = 2, lastAccessTime = cutoff.minusSeconds(1))).forEach(testee::insertTab)
        testee.insertTabSelection(TabSelectionEntity(tabId = "SELECTED"))
        testee.markTabAsDeletable(selected)
        testee.markTabAsDeletable(other)
        assertNull(testee.selectedTab())

        assertEquals(listOf("OLD"), testee.markTabsAsDeletableIfLastUsedBefore(listOf("OLD"), cutoff))
    }

    @Test
    fun whenUndoDeletableTabsThenModifyOnlyDeletableColumn() {
        val tab1 = TabEntity(tabId = "TAB_ID1", url = "www.duckduckgo.com", position = 0, deletable = true)
        val tab2 = TabEntity(tabId = "TAB_ID2", url = "www.duckduckgo.com", position = 1, deletable = true)

        testee.insertTab(tab1)
        testee.insertTab(tab2)
        testee.undoDeletableTabs(listOf(tab1.tabId, tab2.tabId), false)

        assertEquals(tab1.copy(deletable = false), testee.tab(tab1.tabId))
        assertEquals(tab2.copy(deletable = false), testee.tab(tab2.tabId))
    }

    @Test
    fun whenUndoDeletableTabsAndMoveActiveToEndThenModifyDeletableColumnAndMoveActiveToEnd() {
        val tab1 = TabEntity(tabId = "TAB_ID1", url = "www.duckduckgo.com", position = 0, deletable = false)
        val tab2 = TabEntity(tabId = "TAB_ID2", url = "www.duckduckgo.com", position = 0, deletable = true)
        val tab3 = TabEntity(tabId = "TAB_ID3", url = "www.duckduckgo.com", position = 1, deletable = true)

        testee.insertTab(tab1)
        testee.insertTab(tab2)
        testee.insertTab(tab3)
        testee.insertTabSelection(TabSelectionEntity(tabId = tab1.tabId))
        testee.undoDeletableTabs(listOf(tab2.tabId, tab3.tabId), true)

        val tabs = testee.tabs()
        assertEquals(tab2.copy(deletable = false), testee.tab(tab2.tabId))
        assertEquals(tab3.copy(deletable = false), testee.tab(tab3.tabId))
        assertEquals(tab1.copy(position = 2), testee.tab(tab1.tabId))
        assertEquals(tab1.tabId, tabs.last().tabId)
    }

    @Test
    fun whenDeleteTabsAndUpdateSelectionThenTabsDeletedAndSelectionUpdated() {
        val tab1 = TabEntity(tabId = "TAB_ID1", url = "www.duckduckgo.com", position = 0)
        val tab2 = TabEntity(tabId = "TAB_ID2", url = "www.duckduckgo.com", position = 1)
        val tab3 = TabEntity(tabId = "TAB_ID3", url = "www.duckduckgo.com", position = 2)

        testee.insertTab(tab1)
        testee.insertTab(tab2)
        testee.insertTab(tab3)
        testee.insertTabSelection(TabSelectionEntity(tabId = tab1.tabId))

        testee.deleteTabsAndUpdateSelection(listOf(tab1.tabId, tab2.tabId))

        assertNull(testee.tab(tab1.tabId))
        assertNull(testee.tab(tab2.tabId))
        assertNotNull(testee.tab(tab3.tabId))
        assertEquals(tab3, testee.selectedTab())
    }

    @Test
    fun whenDeleteTabsAndUpdateSelectionThenOtherTabsWaitingOnUndoAreKept() {
        listOf("SELECTED", "EXPIRED", "WAITING").forEachIndexed { index, tabId -> testee.insertTab(TabEntity(tabId, position = index)) }
        testee.insertTabSelection(TabSelectionEntity(tabId = "SELECTED"))
        testee.markTabsAsDeletable(listOf("EXPIRED"))
        testee.markTabsAsDeletable(listOf("WAITING"))

        testee.deleteTabsAndUpdateSelection(listOf("EXPIRED"))

        assertNull(testee.tab("EXPIRED"))
        assertEquals(listOf("WAITING"), testee.getDeletableTabIds())
        testee.undoDeletableTabs(listOf("WAITING"), moveActiveTabToEnd = false)
        assertEquals(listOf("SELECTED", "WAITING"), testee.tabs().map { it.tabId })
    }

    @Test
    fun whenAddAndSelectWithBlankParentAndUpdateIfBlankParentTrueThenUpdateTabBeforeInserting() {
        val zero = TabEntity(
            "TAB_ID0",
            position = 0,
            sourceTabId = null,
            url = "http://example.com",
        )
        val first = TabEntity(
            "TAB_ID1",
            position = 1,
            sourceTabId = "TAB_ID0",
            url = null,
        )
        val second = TabEntity(
            "TAB_ID2",
            position = 2,
            sourceTabId = "TAB_ID1",
            url = "http://example.com",
        )

        testee.insertTab(zero)
        testee.insertTab(first)
        testee.addAndSelectTab(second, updateIfBlankParent = true)

        assertFalse(testee.tabs().contains(first))
        val storedTab = testee.tab("TAB_ID2")
        assertEquals("TAB_ID0", storedTab?.sourceTabId)
        assertEquals(1, storedTab?.position)
        assertEquals(storedTab, testee.selectedTab())
    }

    @Test
    fun whenNeverViewedTabHasNewestLastAccessThenLastAccessedTabIsNewestViewedTab() = runTest {
        val older = accessedTab("older", hour = 9)
        val newest = accessedTab("newest", hour = 10)
        val neverViewed = accessedTab("neverViewed", hour = 11, viewed = false)
        listOf(older, newest, neverViewed).forEach { testee.insertTab(it) }

        assertEquals(newest, testee.lastAccessedTab())
        assertEquals(newest, testee.flowLastAccessedTab().first())
    }

    @Test
    fun whenOnlyNeverViewedTabsThenLastAccessedTabIsNull() = runTest {
        testee.insertTab(accessedTab("neverViewed", hour = 11, viewed = false))

        assertNull(testee.lastAccessedTab())
        assertNull(testee.flowLastAccessedTab().first())
    }

    @Test
    fun whenNeverViewedTabBecomesViewedThenItIsLastAccessedTab() = runTest {
        testee.insertTab(accessedTab("viewed", hour = 10))
        testee.insertTab(accessedTab("background", hour = 11, viewed = false))

        testee.updateUrlAndTitle("background", "https://example.com", "Example", viewed = true)

        assertEquals("background", testee.lastAccessedTab()?.tabId)
        assertEquals("background", testee.flowLastAccessedTab().first()?.tabId)
    }

    @Test
    fun whenInactiveTabIsRestoredFromNewTabPageThenPreviousPageRemainsLastAccessed() = runTest {
        val previous = accessedTab("previous", hour = 10)
        val inactive = accessedTab("inactive", hour = 8)
        val newTabPage = TabEntity(tabId = "new-tab-page", lastAccessTime = LocalDateTime.of(2026, 3, 4, 11, 0))
        listOf(previous, inactive, newTabPage).forEach(testee::insertTab)
        testee.insertTabSelection(TabSelectionEntity(tabId = newTabPage.tabId))
        val cutoff = LocalDateTime.of(2026, 3, 4, 9, 0)
        val now = LocalDateTime.of(2026, 3, 4, 12, 0)
        assertEquals(previous.tabId, testee.lastAccessedTab()?.tabId)

        testee.moveToActiveTabs(listOf(inactive.tabId), cutoff, now)

        assertEquals(newTabPage.tabId, testee.selectedTab()?.tabId)
        assertTrue(inactive.tabId !in testee.getTabIdsLastUsedBefore(cutoff))
        assertEquals(previous.tabId, testee.lastAccessedTab()?.tabId)
        assertEquals(previous.tabId, testee.flowLastAccessedTab().first()?.tabId)
    }

    @Test
    fun whenRestoredTabWouldTiePreviousPageThenPreviousPageRemainsLastAccessed() {
        val previous = accessedTab("previous", hour = 10)
        val inactive = accessedTab("inactive", hour = 8)
        listOf(inactive, previous).forEach(testee::insertTab)
        val cutoff = LocalDateTime.of(2026, 3, 4, 9, 0)
        val now = LocalDateTime.of(2026, 3, 4, 10, 0, 1, 500_000_000)

        testee.moveToActiveTabs(listOf(inactive.tabId), cutoff, now)

        val target = testee.lastAccessedTab()
        val restoredAccess = requireNotNull(testee.tab(inactive.tabId)?.lastAccessTime)
        assertEquals(previous.tabId, target?.tabId)
        assertTrue(target?.lastAccessTime?.isAfter(restoredAccess) == true)
    }

    @Test
    fun whenNeverViewedTabIsRestoredThenPreviousPageRetainsItsAccessTime() {
        val previous = accessedTab("previous", hour = 10)
        val inactive = accessedTab("inactive", hour = 8, viewed = false)
        listOf(previous, inactive).forEach(testee::insertTab)
        val cutoff = LocalDateTime.of(2026, 3, 4, 9, 0)
        val now = LocalDateTime.of(2026, 3, 4, 12, 0)

        testee.moveToActiveTabs(listOf(inactive.tabId), cutoff, now)

        assertEquals(previous, testee.lastAccessedTab())
    }

    private fun accessedTab(tabId: String, hour: Int, viewed: Boolean = true) = TabEntity(
        tabId = tabId,
        url = "https://example.com/$tabId",
        title = tabId,
        viewed = viewed,
        lastAccessTime = LocalDateTime.of(2026, 3, 4, hour, 0),
    )

    /**
     * LiveData requires observers to produce values so this simple helper registers an observer to fetch the current value.
     * Returns null if no value is emitted.
     */
    private fun <T> LiveData<T>.getCurrentValueOrNull(): T? {
        var value: T? = null
        val observer = Observer<T> { value = it }
        this.observeForever(observer)
        this.removeObserver(observer)
        return value
    }

    @Test
    fun allTabIdsIncludeUndoableTabsAndReflectImplicitDeletions() = runBlocking {
        val first = TabEntity("first", deletable = true)
        val second = TabEntity("second")
        testee.insertTab(first)
        testee.insertTab(second)
        assertEquals(setOf("first", "second"), testee.flowAllTabIds().first().toSet())
        testee.markTabAsDeletable(second)
        assertEquals(listOf("second"), testee.flowAllTabIds().first())
        testee.deleteAllTabs()
        assertTrue(testee.flowAllTabIds().first().isEmpty())
    }
}
