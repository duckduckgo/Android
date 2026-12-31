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
import com.duckduckgo.app.tabs.model.isAboutBlank
import com.duckduckgo.common.utils.swap
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.Flow
import logcat.logcat
import java.time.LocalDateTime
import java.util.UUID
import kotlin.math.max

private const val LAST_ACCESSED_TAB_FILTER =
    "deletable is 0 and viewed is 1 and lastAccessTime is not null and url is not null and title is not null"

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

    // Deleting the selected tab leaves a null in tab_selection, and "not in" matches nothing when the list has a null.
    @Query(
        "select tabId from tabs where deletable is 0 and lastAccessTime < :cutoff" +
            " and tabId not in (select tabId from tab_selection where tabId is not null)",
    )
    abstract fun getTabIdsLastUsedBefore(cutoff: LocalDateTime): List<String>

    @Transaction
    open fun markTabsAsDeletableIfLastUsedBefore(tabIds: List<String>, cutoff: LocalDateTime): List<String> {
        val unusedTabIds = getTabIdsLastUsedBefore(cutoff).toSet()
        return tabIds.filter { it in unusedTabIds }.onEach(::setDeletable)
    }

    @Transaction
    open fun moveToActiveTabs(tabIds: List<String>, cutoff: LocalDateTime, now: LocalDateTime) {
        val restoredTabIds = tabIds.intersect(getTabIdsLastUsedBefore(cutoff).toSet())
        if (restoredTabIds.isEmpty()) return

        selectedTab()?.takeUnless { it.deletable }?.let { updateTabLastAccess(it.tabId, now) }
        val previousTarget = lastAccessedTab()
        val previousAccess = previousTarget?.lastAccessTime

        // Access times have second precision, so a smaller gap could tie the Return to target.
        val restoredAt = now.withNano(0).minusSeconds(1)
        restoredTabIds.forEach { updateTabLastAccess(it, restoredAt) }

        if (
            previousTarget != null && previousAccess != null &&
            !previousAccess.isBefore(cutoff) && !previousAccess.isAfter(restoredAt) &&
            lastAccessedTabIdsAt(restoredAt).any { it in restoredTabIds }
        ) {
            updateTabLastAccess(previousTarget.tabId, now)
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
    open fun purgeDeletableTabsAndUpdateSelection(inactiveCutoff: LocalDateTime? = null) {
        deleteTabsMarkedAsDeletable()
        if (selectedTab() != null) {
            return
        }
        selectNextTab(lastTab(), inactiveCutoff)
    }

    @Transaction
    open fun deleteTabsAndUpdateSelection(tabIds: List<String>, inactiveCutoff: LocalDateTime? = null) {
        deleteTabs(tabIds)

        if (selectedTab() != null) {
            return
        }

        selectNextTab(firstTab(), inactiveCutoff)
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
        parentTab: TabEntity? = null,
        inactiveCutoff: LocalDateTime? = null,
    ) {
        deleteTab(tab)

        val hasActiveParent = parentTab != null && !parentTab.isInactive(inactiveCutoff)
        if (!hasActiveParent && selectedTab() != null) {
            return
        }

        selectNextTab(parentTab ?: firstTab(), inactiveCutoff)
    }

    private fun selectNextTab(usualNextTab: TabEntity?, inactiveCutoff: LocalDateTime?) {
        if (usualNextTab == null) return

        val nextTab = usualNextTab.takeUnless { it.isInactive(inactiveCutoff) } ?: lastUsedActiveTab(inactiveCutoff)
        if (nextTab != null) {
            insertTabSelection(TabSelectionEntity(tabId = nextTab.tabId))
        } else {
            val position = lastTab()?.let { it.position + 1 } ?: 0
            addAndSelectTab(TabEntity(tabId = UUID.randomUUID().toString(), position = position))
        }
    }

    // A tab opened in the background has a last access time too, so only viewed tabs count as used. The others tie, and the first one wins.
    private fun lastUsedActiveTab(inactiveCutoff: LocalDateTime?): TabEntity? = tabs()
        .filterNot { it.isInactive(inactiveCutoff) }
        .maxWithOrNull(compareBy { tab -> tab.lastAccessTime.takeIf { tab.viewed } })

    @Transaction
    open fun hasActiveTabs(inactiveCutoff: LocalDateTime?): Boolean {
        val selectedTabId = selectedTab()?.tabId
        return tabs().any { it.tabId == selectedTabId || !it.isInactive(inactiveCutoff) }
    }

    private fun TabEntity.isInactive(cutoff: LocalDateTime?): Boolean =
        cutoff != null && (!url.isNullOrBlank() || isAboutBlank) && lastAccessTime?.isBefore(cutoff) == true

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

    @Query("select * from tabs where $LAST_ACCESSED_TAB_FILTER order by lastAccessTime desc limit 1")
    abstract fun lastAccessedTab(): TabEntity?

    @Query("select * from tabs where $LAST_ACCESSED_TAB_FILTER order by lastAccessTime desc limit 1")
    abstract fun flowLastAccessedTab(): Flow<TabEntity?>

    @Query("select tabId from tabs where $LAST_ACCESSED_TAB_FILTER and lastAccessTime = :lastAccessTime")
    protected abstract fun lastAccessedTabIdsAt(lastAccessTime: LocalDateTime): List<String>

    @Query("update tabs set lastAccessTime=:lastAccessTime where tabId=:tabId")
    abstract fun updateTabLastAccess(
        tabId: String,
        lastAccessTime: LocalDateTime,
    )

    @Query(
        "update tabs set lastAccessTime = :lastAccessTime where lastAccessTime < :cutoff and tabId != :nextSelectedTabId" +
            " and tabId in (select tabId from tab_selection)",
    )
    abstract fun updateLastAccessOfTabBeingLeft(
        nextSelectedTabId: String,
        cutoff: LocalDateTime,
        lastAccessTime: LocalDateTime,
    )

    @Query(
        "update tabs set lastAccessTime = case when viewed is 1 then :viewedTime else :neverViewedTime end" +
            " where lastAccessTime is null",
    )
    abstract fun fillInMissingLastAccess(
        neverViewedTime: LocalDateTime,
        viewedTime: LocalDateTime,
    )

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
