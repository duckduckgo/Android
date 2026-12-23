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

package com.duckduckgo.app.tabs.db

import androidx.lifecycle.LiveData
import androidx.room.*
import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.app.tabs.model.TabSelectionEntity
import com.duckduckgo.common.utils.swap
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.Flow
import logcat.logcat
import java.time.LocalDateTime
import java.util.UUID
import kotlin.math.max

/** Whether a tab is inactive, given the id of the selected tab. */
typealias IsTabInactive = (tab: TabEntity, selectedTabId: String?) -> Boolean

private val noTabIsInactive: IsTabInactive = { _, _ -> false }

/** A tab opened in the background has a last access time without ever having been used, so it comes last like a tab with no time. */
private val mostRecentlyUsedFirst =
    compareByDescending<TabEntity, LocalDateTime?>(nullsFirst()) { tab -> tab.lastAccessTime.takeIf { tab.viewed } }

private const val MAX_QUERY_VARIABLES = 900

@Dao
@SingleIn(AppScope::class)
abstract class TabsDao {

    @Query("select * from tabs where deletable is 0 order by position limit 1")
    abstract fun firstTab(): TabEntity?

    @Query("select * from tabs inner join tab_selection on tabs.tabId = tab_selection.tabId order by position limit 1")
    abstract fun selectedTab(): TabEntity?

    @Query("select * from tabs inner join tab_selection on tabs.tabId = tab_selection.tabId order by position limit 1")
    abstract fun liveSelectedTab(): LiveData<TabEntity>

    @Query("select * from tabs where deletable is 0 order by position")
    abstract fun tabs(): List<TabEntity>

    @Query("select * from tabs where deletable is 0 order by position")
    abstract fun liveTabs(): LiveData<List<TabEntity>>

    /** Reads the tabs and the selection together, so a tab switch is never seen half-applied. */
    @Query(
        "select *, exists(select 1 from tab_selection where tab_selection.tabId = tabs.tabId) as selected" +
            " from tabs where deletable is 0 order by position",
    )
    abstract fun flowTabsWithSelection(): Flow<List<TabWithSelection>>

    @Query("select * from tabs where deletable is 1 order by position")
    abstract fun flowDeletableTabs(): Flow<List<TabEntity>>

    @Query("select count(*) from tabs")
    abstract fun flowTabCount(): Flow<Int>

    @Query("select tabId from tabs")
    abstract fun flowAllTabIds(): Flow<List<String>>

    @Query("select * from tabs where tabId = :tabId")
    abstract fun tab(tabId: String): TabEntity?

    @Query("select tabId from tabs where url LIKE :query")
    abstract suspend fun selectTabByUrl(query: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract fun insertTab(tab: TabEntity)

    @Update
    abstract fun updateTab(tab: TabEntity)

    @Delete
    abstract fun deleteTab(tab: TabEntity)

    @Query("delete from tabs where tabId in (:tabIds)")
    abstract fun deleteTabs(tabIds: List<String>)

    @Query("delete from tabs where deletable is 1")
    abstract fun deleteTabsMarkedAsDeletable()

    @Query("select tabId from tabs where deletable is 1")
    abstract fun getDeletableTabIds(): List<String>

    @Transaction
    open fun replaceTab(tabId: String, tab: TabEntity) {
        tab(tabId)?.let { oldTab ->
            val newTab = tab.copy(position = oldTab.position)
            insertTabAtPosition(newTab)
            insertTabSelection(TabSelectionEntity(tabId = newTab.tabId))
            deleteTab(oldTab)
            deleteBlankTabsExceptSelected()
        }
    }

    @Transaction
    open fun markTabAsDeletable(tab: TabEntity): List<String> {
        val dbTab = tab(tab.tabId) ?: return emptyList()
        val removedTabIds = getDeletableTabIds().filterNot { it == dbTab.tabId }
        if (removedTabIds.isNotEmpty()) deleteTabs(removedTabIds)
        // dbTab was read before the purge, so writing the whole row back would restore a sourceTabId that SQLite just nulled.
        setDeletable(dbTab.tabId)
        return removedTabIds
    }

    @Query("update tabs set deletable = 1 where tabId = :tabId")
    abstract fun setDeletable(tabId: String)

    @Transaction
    open fun markTabsAsDeletable(tabIds: List<String>) {
        tabIds.forEach { tabId ->
            tab(tabId)?.let { tab ->
                updateTab(tab.copy(deletable = true))
            }
        }
    }

    @Transaction
    open fun undoDeletableTab(tab: TabEntity) {
        // ensure the tab is in the DB
        val dbTab = tab(tab.tabId)
        dbTab?.let {
            updateTab(dbTab.copy(deletable = false))
        }
    }

    @Transaction
    open fun undoDeletableTabs(tabIds: List<String>, moveActiveTabToEnd: Boolean) {
        // ensure the tab is in the DB
        var lastTabPosition = selectedTab()?.position ?: 0
        tabIds.forEach { tabId ->
            tab(tabId)?.let { tab ->
                updateTab(tab.copy(deletable = false))
                lastTabPosition = max(lastTabPosition, tab.position)
            }
        }

        if (moveActiveTabToEnd) {
            selectedTab()?.let { activeTab ->
                updateTab(activeTab.copy(position = lastTabPosition + 1))
            }
        }
    }

    @Transaction
    open fun purgeDeletableTabsAndUpdateSelection(isInactive: IsTabInactive = noTabIsInactive) {
        deleteTabsMarkedAsDeletable()
        ensureTabSelected(preferredTab = lastTab(), isInactive)
    }

    /**
     * @return the ids that were deleted. Ids that are no longer marked as deletable are left alone.
     */
    @Transaction
    open fun purgeDeletableTabsAndUpdateSelection(
        tabIds: List<String>,
        isInactive: IsTabInactive = noTabIsInactive,
    ): List<String> {
        val deletedTabIds = getDeletableTabIds().intersect(tabIds.toSet()).toList()
        deleteTabsInBatches(deletedTabIds)
        ensureTabSelected(preferredTab = lastTab(), isInactive)
        return deletedTabIds
    }

    /**
     * Never deletes the selected tab or a tab marked as deletable.
     *
     * @return the ids that were deleted
     */
    @Transaction
    open fun deleteTabsLastUsedBefore(cutoff: LocalDateTime): List<String> {
        val selectedTabId = selectedTab()?.tabId
        val deletedTabIds = tabs()
            .filter { it.tabId != selectedTabId && it.lastAccessTime?.isBefore(cutoff) == true }
            .map { it.tabId }
        deleteTabsInBatches(deletedTabIds)
        return deletedTabIds
    }

    @Transaction
    open fun deleteTabsAndUpdateSelection(
        tabIds: List<String>,
        isInactive: IsTabInactive = noTabIsInactive,
    ) {
        deleteTabsInBatches(tabIds)
        ensureTabSelected(preferredTab = firstTab(), isInactive)
    }

    private fun deleteTabsInBatches(tabIds: List<String>) {
        tabIds.chunked(MAX_QUERY_VARIABLES).forEach { deleteTabs(it) }
    }

    private fun ensureTabSelected(
        preferredTab: TabEntity?,
        isInactive: IsTabInactive,
    ) {
        if (selectedTab() != null) return

        val tabs = tabs()
        val tabToSelect = preferredTab?.takeUnless { isInactive(it, null) }
            ?: tabs.filterNot { isInactive(it, null) }.sortedWith(mostRecentlyUsedFirst).firstOrNull()

        if (tabToSelect != null) {
            insertTabSelection(TabSelectionEntity(tabId = tabToSelect.tabId))
        } else if (tabs.isNotEmpty()) {
            val newTabPage = TabEntity(tabId = UUID.randomUUID().toString(), position = tabs.last().position + 1)
            insertTab(newTabPage)
            insertTabSelection(TabSelectionEntity(tabId = newTabPage.tabId))
        }
    }

    @Query("delete from tabs")
    abstract fun deleteAllTabs()

    @Query("delete from tabs where url is null")
    abstract fun deleteBlankTabs()

    @Query("delete from tabs where url is null and tabId not in (select tabId from tab_selection)")
    abstract fun deleteBlankTabsExceptSelected()

    @Query("update tabs set position = position + 1 where position >= :position")
    abstract fun incrementPositionStartingAt(position: Int)

    @Transaction
    open fun addAndSelectTab(tab: TabEntity, updateIfBlankParent: Boolean = false) {
        try {
            val parent = tab.sourceTabId?.let { tab(it) }
            val newTab = if (updateIfBlankParent && parent != null && parent.url == null) {
                /*
                 * If the parent tab is blank, we need to update the parent tab with the previous
                 * one. Otherwise, foreign key constrains won't be met
                 */
                tab.copy(sourceTabId = parent.sourceTabId, position = parent.position)
            } else {
                tab
            }
            deleteBlankTabs()
            insertTab(newTab)
            insertTabSelection(TabSelectionEntity(tabId = newTab.tabId))
        } catch (e: Exception) {
            logcat { "Error adding and selecting tab: $e" }
        }
    }

    @Transaction
    open fun deleteTabAndUpdateSelection(
        tab: TabEntity,
        newSelectedTab: TabEntity? = null,
        isInactive: IsTabInactive = noTabIsInactive,
    ) {
        deleteTab(tab)

        if (newSelectedTab != null && !isInactive(newSelectedTab, selectedTab()?.tabId)) {
            insertTabSelection(TabSelectionEntity(tabId = newSelectedTab.tabId))
            return
        }

        ensureTabSelected(preferredTab = newSelectedTab ?: firstTab(), isInactive)
    }

    @Transaction
    open fun deleteSelectedBlankTabAndSelectTarget(
        currentTabId: String,
        targetTabId: String,
    ): Boolean {
        if (currentTabId == targetTabId) return false
        val currentTab = tab(currentTabId) ?: return false
        val targetTab = tab(targetTabId) ?: return false
        if (selectedTab()?.tabId != currentTabId) return false
        if (!currentTab.url.isNullOrBlank()) return false
        if (targetTab.deletable) return false
        deleteTab(currentTab)
        insertTabSelection(TabSelectionEntity(tabId = targetTab.tabId))
        return true
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract fun insertTabSelection(tabSelectionEntity: TabSelectionEntity)

    @Transaction
    open fun insertTabAtPosition(tab: TabEntity) {
        incrementPositionStartingAt(tab.position)
        insertTab(tab)
    }

    fun lastTab(): TabEntity? {
        return tabs().lastOrNull()
    }

    @Query(
        "select * from tabs where deletable is 0 and viewed is 1 and lastAccessTime is not null" +
            " and url is not null and title is not null order by lastAccessTime desc limit 1",
    )
    abstract fun lastAccessedTab(): TabEntity?

    @Query(
        "select * from tabs where deletable is 0 and viewed is 1 and lastAccessTime is not null" +
            " and url is not null and title is not null order by lastAccessTime desc limit 1",
    )
    abstract fun flowLastAccessedTab(): Flow<TabEntity?>

    @Query("update tabs set lastAccessTime=:lastAccessTime where tabId=:tabId")
    abstract fun updateTabLastAccess(
        tabId: String,
        lastAccessTime: LocalDateTime,
    )

    @Query("update tabs set lastAccessTime = case when viewed is 1 then :viewed else :neverViewed end where lastAccessTime is null")
    abstract fun fillInMissingLastAccess(
        viewed: LocalDateTime,
        neverViewed: LocalDateTime,
    )

    /**
     * Makes the tabs recently used. Times are stored in whole seconds, so the restored tabs go one second back
     * for the selected tab to stay the most recent.
     */
    @Transaction
    open fun restoreTabs(
        tabIds: List<String>,
        now: LocalDateTime,
    ) {
        tabIds.forEach { updateTabLastAccess(it, now.minusSeconds(1)) }
        selectedTab()?.let { updateTabLastAccess(it.tabId, now) }
    }

    @Query("update tabs set url=:url, title=:title, viewed=:viewed where tabId=:tabId")
    abstract fun updateUrlAndTitle(
        tabId: String,
        url: String?,
        title: String?,
        viewed: Boolean,
    )

    @Transaction
    open fun updateTabsOrder(from: Int, to: Int) {
        if (from != to) {
            val newTabs = tabs().swap(from, to)
            newTabs.forEachIndexed { index, tabEntity ->
                updateTab(tabEntity.copy(position = index))
            }
        }
    }
}
