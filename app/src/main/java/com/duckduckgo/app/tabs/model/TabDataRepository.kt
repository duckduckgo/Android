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

package com.duckduckgo.app.tabs.model

import android.net.Uri
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.asFlow
import androidx.lifecycle.asLiveData
import androidx.lifecycle.distinctUntilChanged
import com.duckduckgo.adclick.api.AdClickManager
import com.duckduckgo.app.browser.favicon.FaviconManager
import com.duckduckgo.app.browser.session.WebViewSessionStorage
import com.duckduckgo.app.browser.tabpreview.WebViewPreviewPersister
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.fire.store.TabVisitedSitesRepository
import com.duckduckgo.app.global.model.Site
import com.duckduckgo.app.global.model.SiteFactory
import com.duckduckgo.app.tabs.TabManagerFeatureFlags
import com.duckduckgo.app.tabs.db.IsTabInactive
import com.duckduckgo.app.tabs.db.TabsDao
import com.duckduckgo.app.tabs.inactive.InactiveTabsPolicy
import com.duckduckgo.app.tabs.inactive.activeTabs
import com.duckduckgo.app.tabs.inactive.isInactive
import com.duckduckgo.app.tabs.model.TabSwitcherData.LayoutType
import com.duckduckgo.app.tabs.model.TabSwitcherData.UserState
import com.duckduckgo.app.tabs.store.TabSwitcherDataStore
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.common.utils.CurrentTimeProvider
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.common.utils.toStringDropScheme
import com.duckduckgo.duckchat.api.DuckAiPageContextLifecycle
import com.duckduckgo.duckchat.api.nativeinput.NativeInputStatePublisher
import com.duckduckgo.duckchat.impl.store.DuckChatContextualDataStore
import io.reactivex.Scheduler
import io.reactivex.schedulers.Schedulers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import logcat.LogPriority.INFO
import logcat.LogPriority.WARN
import logcat.logcat
import java.time.LocalDateTime
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.suspendCoroutine

class TabDataRepository(
    private val tabsDao: TabsDao,
    private val siteFactory: SiteFactory,
    private val webViewPreviewPersister: WebViewPreviewPersister,
    private val faviconManager: FaviconManager,
    private val tabSwitcherDataStore: TabSwitcherDataStore,
    private val timeProvider: CurrentTimeProvider,
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
    private val adClickManager: AdClickManager,
    private val webViewSessionStorage: WebViewSessionStorage,
    private val tabManagerFeatureFlags: TabManagerFeatureFlags,
    private val duckChatContextualDataStore: DuckChatContextualDataStore,
    private val tabVisitedSitesRepository: TabVisitedSitesRepository,
    private val nativeInputStatePublisher: NativeInputStatePublisher,
    private val duckAiTabSessionRepository: DuckAiTabSessionRepository,
    private val pageTitleFetcher: PageTitleFetcher,
    private val pageContextJSHelper: DuckAiPageContextLifecycle,
    private val browserMode: BrowserMode,
    private val inactiveTabsPolicy: InactiveTabsPolicy?,
) : TabRepository, TabAtomicOperations {

    override val liveTabs: LiveData<List<TabEntity>> = tabsDao.liveTabs().distinctUntilChanged()

    override val flowTabs: Flow<List<TabEntity>> = liveTabs.asFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    // Shared like flowTabs: with a query per reader, the browser can be told to show a tab before its pager has it.
    override val flowActiveTabs: Flow<List<TabEntity>> = inactiveTabsPolicy?.rule
        ?.map { it.cutoff }
        ?.distinctUntilChanged()
        ?.flatMapLatest { cutoff ->
            if (cutoff == null) flowTabs else tabsDao.flowTabsWithSelection().map { it.activeTabs(cutoff) }
        }
        ?.distinctUntilChanged()
        ?.asLiveData()
        ?.asFlow()
        ?: flowTabs

    private val childTabClosedSharedFlow = MutableSharedFlow<String>()

    override val childClosedTabs = childTabClosedSharedFlow.asSharedFlow()

    // We only want the new emissions when subscribing, however Room does not honour that contract so we
    // need to drop the first emission always (this is equivalent to the Observable semantics)
    override val flowDeletableTabs: Flow<List<TabEntity>> = tabsDao.flowDeletableTabs()
        .drop(1)
        .distinctUntilChanged()

    override val liveSelectedTab: LiveData<TabEntity> = tabsDao.liveSelectedTab()

    override val flowSelectedTab: Flow<TabEntity?> = liveSelectedTab.asFlow().distinctUntilChanged()

    override val tabSwitcherData: Flow<TabSwitcherData> = tabSwitcherDataStore.data

    private val siteData: LinkedHashMap<String, MutableLiveData<Site>> = LinkedHashMap()

    // Seeded only by update(), never by insertion, or a background tab's first update could match its
    // inserted title and never get viewed=true.
    private val lastUpdatedTabState = ConcurrentHashMap<String, TabUpdateState>()

    private val selectionMutex = Mutex()

    private var tabInsertionFixesFlag: Boolean? = null

    override suspend fun add(
        url: String?,
        skipHome: Boolean,
    ): String = withContext(dispatchers.io()) {
        val tabId = generateTabId()
        val flag = getAndCacheTabInsertionFixesFlag()
        val siteData = if (flag) {
            buildSiteData(url, tabId)
        } else {
            buildSiteDataSync(url, tabId)
        }
        add(tabId, siteData, skipHome = skipHome, isDefaultTab = false, updateIfBlankParent = flag)

        return@withContext tabId
    }

    override suspend fun addFromSourceTab(
        url: String?,
        skipHome: Boolean,
        sourceTabId: String,
    ): String = withContext(dispatchers.io()) {
        val tabId = generateTabId()
        val flag = getAndCacheTabInsertionFixesFlag()
        val siteData = if (flag) {
            buildSiteData(url, tabId)
        } else {
            buildSiteDataSync(url, tabId)
        }
        add(
            tabId = tabId,
            data = siteData,
            skipHome = skipHome,
            isDefaultTab = false,
            sourceTabId = sourceTabId,
            updateIfBlankParent = flag,
        )

        return@withContext tabId
    }

    override suspend fun addDefaultTab(): String = withContext(dispatchers.io()) {
        val tabId = generateTabId()
        val flag = getAndCacheTabInsertionFixesFlag()
        val siteData = if (flag) {
            buildSiteData(url = null, tabId = tabId)
        } else {
            buildSiteDataSync(url = null, tabId)
        }
        add(
            tabId = tabId,
            data = siteData,
            skipHome = false,
            isDefaultTab = true,
            updateIfBlankParent = flag,
        )

        return@withContext tabId
    }

    private suspend fun getAndCacheTabInsertionFixesFlag(): Boolean {
        return tabInsertionFixesFlag ?: withContext(dispatchers.io()) {
            tabManagerFeatureFlags.tabInsertionFixes().isEnabled()
        }.also { tabInsertionFixesFlag = it }
    }

    private fun generateTabId() = UUID.randomUUID().toString()

    private fun buildSiteDataSync(
        url: String?,
        tabId: String,
    ): MutableLiveData<Site> {
        val data = MutableLiveData<Site>()
        url?.let {
            val siteMonitor = siteFactory.buildSite(url = it, tabId = tabId)
            data.postValue(siteMonitor)
        }
        return data
    }

    private suspend fun buildSiteData(
        url: String?,
        tabId: String,
    ): MutableLiveData<Site> {
        val data = MutableLiveData<Site>()
        url ?: return data
        val siteMonitor = siteFactory.buildSite(url = url, tabId = tabId)
        withContext(dispatchers.main()) {
            data.value = siteMonitor
        }
        return data
    }

    private suspend fun add(
        tabId: String,
        data: MutableLiveData<Site>,
        skipHome: Boolean,
        isDefaultTab: Boolean,
        sourceTabId: String? = null,
        updateIfBlankParent: Boolean = false,
    ) {
        siteData[tabId] = data
        moveSelection { isInactive ->
            logcat(INFO) { "Trying to add tab, is default? $isDefaultTab, current tabs count: ${tabsDao.tabs().size}" }

            val selectedTabId = tabsDao.selectedTab()?.tabId
            if (isDefaultTab && tabsDao.tabs().any { !isInactive(it, selectedTabId) }) {
                logcat(INFO) { "Default tab being added but there are already tabs; will not add this tab" }
                return@moveSelection
            }

            val lastTab = tabsDao.lastTab()
            val position = if (lastTab == null) {
                0
            } else {
                lastTab.position + 1
            }
            logcat(INFO) { "About to add a new tab, isDefaultTab: $isDefaultTab. $tabId, position: $position" }

            // The source must be in this mode's table, or the foreign key rejects the insert and no tab opens.
            val knownSourceTabId = sourceTabId?.takeIf { tabsDao.tab(it) != null }
            if (sourceTabId != null && knownSourceTabId == null) {
                logcat(WARN) { "Source tab not found in this browser mode; opening the tab without it" }
            }

            keepOutgoingTabActive(isInactive)
            tabsDao.addAndSelectTab(
                TabEntity(
                    tabId = tabId,
                    url = data.value?.url,
                    title = data.value?.title,
                    skipHome = skipHome,
                    viewed = true,
                    position = position,
                    sourceTabId = knownSourceTabId,
                ),
                updateIfBlankParent = updateIfBlankParent,
            )
            duckAiTabSessionRepository.tryClaimEntryPointSource(tabId, data.value?.url)
        }
    }

    override suspend fun selectByUrlOrNewTab(url: String) {
        val tabId = tabsDao.selectTabByUrl(url)
        if (tabId != null) {
            select(tabId)
        } else {
            add(url, skipHome = true)
        }
    }

    override suspend fun getTabId(url: String): String? = tabsDao.selectTabByUrl(url)

    override suspend fun setIsUserNew(isUserNew: Boolean) {
        if (tabSwitcherDataStore.data.first().userState == UserState.UNKNOWN) {
            val userState = if (isUserNew) UserState.NEW else UserState.EXISTING
            tabSwitcherDataStore.setUserState(userState)
        }
    }

    override suspend fun setTabLayoutType(layoutType: LayoutType) {
        tabSwitcherDataStore.setTabLayoutType(layoutType)
    }

    override suspend fun getTabs() = withContext(dispatchers.io()) {
        tabsDao.tabs()
    }

    override fun getOpenTabCount(): Int {
        return tabsDao.tabs().size
    }

    override fun countTabsAccessedWithinRange(
        accessOlderThan: Long,
        accessNotMoreThan: Long?,
    ): Int {
        val now = timeProvider.localDateTimeNow()
        val start = now.minusDays(accessOlderThan)
        val end = accessNotMoreThan?.let { now.minusDays(it).minusSeconds(1) } // subtracted a second to make the end limit inclusive
        return tabsDao.tabs().filter {
            it.lastAccessTime?.isBefore(start) == true && (end == null || it.lastAccessTime?.isAfter(end) == true)
        }.size
    }

    override suspend fun addNewTabAfterExistingTab(
        url: String?,
        tabId: String,
    ) {
        val newTabId = generateTabId()
        databaseExecutor().scheduleDirect {
            val position = tabsDao.tab(tabId)?.position ?: -1
            val tab = TabEntity(
                tabId = newTabId,
                url = url,
                title = Uri.parse(url).toStringDropScheme().removePrefix("www."),
                skipHome = false,
                viewed = false,
                position = position + 1,
                sourceTabId = tabId,
                lastAccessTime = timeProvider.localDateTimeNow(),
            )
            tabsDao.insertTabAtPosition(tab)
        }

        if (url != null) {
            prefetchTitleAndIcon(newTabId, url)
        }
    }

    private fun prefetchTitleAndIcon(newTabId: String, url: String) {
        appCoroutineScope.launch {
            if (tabManagerFeatureFlags.backgroundTabPrefetch().isEnabled()) {
                launch { faviconManager.tryFetchFaviconForUrl(newTabId, url) }

                pageTitleFetcher.fetchTitle(url)?.let { title ->
                    databaseExecutor().scheduleDirect {
                        if (tabsDao.tab(newTabId)?.viewed == false) {
                            tabsDao.updateUrlAndTitle(newTabId, url, title, viewed = false)
                        }
                    }
                }
            }
        }
    }

    override suspend fun update(
        tabId: String,
        site: Site?,
    ) {
        val url = site?.url
        val title = site?.title
        databaseExecutor().scheduleDirect {
            val state = TabUpdateState(url, title)
            if (lastUpdatedTabState.put(tabId, state) == state) return@scheduleDirect

            tabsDao.updateUrlAndTitle(tabId, url, title, viewed = true)
            duckAiTabSessionRepository.tryClaimEntryPointSource(tabId, url)
        }
    }

    override suspend fun updateTabPosition(
        from: Int,
        to: Int,
    ) {
        databaseExecutor().scheduleDirect {
            tabsDao.updateTabsOrder(from, to)
        }
    }

    override suspend fun updateTabLastAccess(tabId: String) {
        databaseExecutor().scheduleDirect {
            tabsDao.updateTabLastAccess(tabId, timeProvider.localDateTimeNow())
        }
    }

    override fun retrieveSiteData(tabId: String): MutableLiveData<Site> {
        val storedData = siteData[tabId]
        if (storedData != null) {
            return storedData
        }

        val data = MutableLiveData<Site>()
        siteData[tabId] = data
        return data
    }

    override suspend fun delete(tab: TabEntity) {
        removeTabs { isInactive ->
            tabsDao.deleteTabAndUpdateSelection(tab, isInactive = isInactive)
            listOf(tab.tabId)
        }
    }

    override suspend fun deleteTabs(tabIds: List<String>) {
        removeTabs { isInactive ->
            tabsDao.deleteTabsAndUpdateSelection(tabIds, isInactive)
            tabIds
        }
    }

    override suspend fun replaceTabWithNewTab(tabId: String, url: String?) {
        removeTabs {
            val newTab = TabEntity(url = url, tabId = generateTabId())
            tabsDao.replaceTab(tabId, newTab)
            listOf(tabId)
        }
    }

    override suspend fun deleteSelectedBlankTabAndSelectTarget(
        currentTabId: String,
        targetTabId: String,
    ): Boolean = removeTabs {
        val didDelete = try {
            tabsDao.deleteSelectedBlankTabAndSelectTarget(currentTabId, targetTabId)
        } catch (_: Exception) {
            false
        }
        if (didDelete) listOf(currentTabId) else emptyList()
    }.isNotEmpty()

    // A tab removal can destroy the caller's ViewModel before its stored state has been cleared.
    private suspend fun removeTabs(
        delete: (isInactive: IsTabInactive) -> List<String>,
    ): List<String> = withContext(dispatchers.io() + NonCancellable) {
        val isInactive = isTabInactive()
        val tabIds = awaitTabDatabaseOperation {
            delete(isInactive).also { removedTabIds ->
                removedTabIds.forEach { tabId ->
                    webViewSessionStorage.deleteSession(tabId)
                    adClickManager.clearTabId(tabId)
                    deleteOldPreviewImages(tabId)
                    deleteOldFavicon(tabId)
                    siteData.remove(tabId)
                    lastUpdatedTabState.remove(tabId)
                }
            }
        }
        if (tabIds.isNotEmpty()) {
            tabIds.forEach { tabId ->
                tabVisitedSitesRepository.clearTab(tabId)
                nativeInputStatePublisher.clearTab(tabId)
                pageContextJSHelper.clearTab(tabId)
            }
            duckChatContextualDataStore.clearTabState(tabIds)
        }
        tabIds
    }

    private suspend fun isTabInactive(): IsTabInactive {
        val cutoff = inactiveTabsPolicy?.inactiveCutoff()
        return { tab, selectedTabId -> tab.isInactive(cutoff, selectedTabId) }
    }

    override suspend fun markDeletable(tab: TabEntity) {
        removeTabs { tabsDao.markTabAsDeletable(tab) }
    }

    override suspend fun markDeletable(tabIds: List<String>) {
        databaseExecutor().scheduleDirect {
            tabsDao.markTabsAsDeletable(tabIds)
        }
    }

    override suspend fun undoDeletable(tab: TabEntity) {
        awaitTabDatabaseOperation {
            tabsDao.undoDeletableTab(tab)
        }
    }

    override suspend fun undoDeletable(
        tabIds: List<String>,
        moveActiveTabToEnd: Boolean,
    ) {
        awaitTabDatabaseOperation {
            tabsDao.undoDeletableTabs(tabIds, moveActiveTabToEnd)
        }
    }

    override suspend fun purgeDeletableTabs() {
        removeTabs { isInactive ->
            val tabIds = tabsDao.getDeletableTabIds()
            tabsDao.purgeDeletableTabsAndUpdateSelection(isInactive)
            tabIds
        }
    }

    override suspend fun purgeDeletableTabs(tabIds: List<String>): List<String> = removeTabs { isInactive ->
        tabsDao.purgeDeletableTabsAndUpdateSelection(tabIds, isInactive)
    }

    override suspend fun deleteTabsLastUsedBefore(cutoff: LocalDateTime): List<String> = removeTabs {
        tabsDao.deleteTabsLastUsedBefore(cutoff)
    }

    override suspend fun getDeletableTabIds(): List<String> = withContext(dispatchers.io()) {
        return@withContext tabsDao.getDeletableTabIds()
    }

    override suspend fun deleteTabAndSelectSource(tabId: String) {
        removeTabs { isInactive ->
            val tabToDelete = tabsDao.tab(tabId) ?: return@removeTabs emptyList()
            val tabToSelect = tabToDelete.sourceTabId
                .takeUnless { it.isNullOrBlank() }
                ?.let {
                    tabsDao.tab(it)
                }
            tabsDao.deleteTabAndUpdateSelection(tabToDelete, tabToSelect, isInactive)
            tabToSelect?.let {
                appCoroutineScope.launch(dispatchers.io()) {
                    childTabClosedSharedFlow.emit(tabToSelect.tabId)
                }
            }
            listOf(tabId)
        }
    }

    override suspend fun deleteAll() = withContext(dispatchers.io()) {
        when (browserMode) {
            BrowserMode.REGULAR -> deleteAllTabsAndSharedData()
            BrowserMode.FIRE -> deleteAllFireTabsAndTheirData()
        }
    }

    /**
     * The shared stores also hold Regular tabs' entries, so Fire clears only its own tabs' entries.
     * File, DB and DataStore deletes are awaited because several callers kill the process right afterwards. The ad-click
     * exemption delete isn't (`AdClickManager` has no suspend API), but those entries expire on their own.
     */
    private suspend fun deleteAllFireTabsAndTheirData() {
        val tabIds = (tabsDao.tabs().map { it.tabId } + tabsDao.getDeletableTabIds()).distinct()
        logcat(INFO) { "Deleting ${tabIds.size} $browserMode tabs right now" }
        tabsDao.deleteAllTabs()
        webViewSessionStorage.deleteAllSessions()
        siteData.clear()
        lastUpdatedTabState.clear()
        tabIds.forEach { tabId ->
            webViewPreviewPersister.deletePreviewsForTab(tabId, null)
            faviconManager.deleteOldTempFavicon(tabId, null)
            tabVisitedSitesRepository.clearTab(tabId)
            adClickManager.clearTabId(tabId)
            nativeInputStatePublisher.clearTab(tabId)
            pageContextJSHelper.clearTab(tabId)
        }
        duckChatContextualDataStore.clearTabState(tabIds)
    }

    private suspend fun deleteAllTabsAndSharedData() {
        logcat(INFO) { "Deleting tabs right now" }
        pageContextJSHelper.clearAll()
        tabsDao.deleteAllTabs()
        webViewPreviewPersister.deleteAll()
        faviconManager.deleteAllTemp()
        adClickManager.clearAll()
        webViewSessionStorage.deleteAllSessions()
        siteData.clear()
        lastUpdatedTabState.clear()
        duckChatContextualDataStore.clearAll()
        tabVisitedSitesRepository.clearAll()
        nativeInputStatePublisher.clearAll()
    }

    override suspend fun getSelectedTab(): TabEntity? =
        withContext(dispatchers.io()) { tabsDao.selectedTab() }

    override suspend fun getLastAccessedTab(): TabEntity? = withContext(dispatchers.io()) {
        val isInactive = isTabInactive()
        tabsDao.lastAccessedTab()?.takeUnless { isInactive(it, tabsDao.selectedTab()?.tabId) }
    }

    override val flowLastAccessedTab: Flow<TabEntity?> =
        combine(tabsDao.flowLastAccessedTab(), flowActiveTabs) { lastAccessedTab, activeTabs ->
            lastAccessedTab?.takeIf { tab -> activeTabs.any { it.tabId == tab.tabId } }
        }.distinctUntilChanged()

    override suspend fun select(tabId: String) {
        moveSelection { isInactive ->
            keepOutgoingTabActive(isInactive, incomingTabId = tabId)
            val selection = TabSelectionEntity(tabId = tabId)
            tabsDao.insertTabSelection(selection)
        }
    }

    /**
     * Looking up what is inactive suspends, but selections still have to reach the database in the order they were made,
     * even when the caller goes away right after making one.
     */
    private suspend fun moveSelection(move: (isInactive: IsTabInactive) -> Unit) = withContext(NonCancellable) {
        selectionMutex.withLock {
            val isInactive = isTabInactive()
            databaseExecutor().scheduleDirect { move(isInactive) }
        }
    }

    /** Being selected is all that keeps a tab active after a long break, so without this it would become inactive on being left. */
    private fun keepOutgoingTabActive(
        isInactive: IsTabInactive,
        incomingTabId: String? = null,
    ) {
        val outgoingTab = tabsDao.selectedTab() ?: return
        if (outgoingTab.tabId != incomingTabId && isInactive(outgoingTab, null)) {
            tabsDao.updateTabLastAccess(outgoingTab.tabId, timeProvider.localDateTimeNow())
        }
    }

    override suspend fun getTab(tabId: String): TabEntity? {
        return withContext(dispatchers.io()) { tabsDao.tab(tabId) }
    }

    override fun updateTabFavicon(
        tabId: String,
        fileName: String?,
    ) {
        databaseExecutor().scheduleDirect {
            val tab = tabsDao.tab(tabId)
            if (tab == null) {
                logcat(WARN) { "Cannot find tab for tab ID" }
                return@scheduleDirect
            }
            logcat(INFO) { "Updated tab favicon. $tabId now uses $fileName" }
            deleteOldFavicon(tabId, fileName)
        }
    }

    override fun updateTabPreviewImage(
        tabId: String,
        fileName: String?,
    ) {
        databaseExecutor().scheduleDirect {
            val tab = tabsDao.tab(tabId)
            if (tab == null) {
                logcat(WARN) { "Cannot find tab for tab ID, deleting its previews" }
                deleteOldPreviewImages(tabId)
                return@scheduleDirect
            }
            tabsDao.updateTab(tab.copy(tabPreviewFile = fileName))

            logcat(INFO) { "Updated tab preview image. $tabId now uses $fileName" }
            deleteOldPreviewImages(tabId, fileName)
        }
    }

    private fun deleteOldFavicon(
        tabId: String,
        currentFavicon: String? = null,
    ) {
        logcat(INFO) { "Deleting old favicon for $tabId. Current favicon is $currentFavicon" }
        appCoroutineScope.launch(dispatchers.io()) { faviconManager.deleteOldTempFavicon(tabId, currentFavicon) }
    }

    private fun deleteOldPreviewImages(
        tabId: String,
        currentPreviewImage: String? = null,
    ) {
        logcat(INFO) { "Deleting old preview image for $tabId. Current image is $currentPreviewImage" }
        appCoroutineScope.launch(dispatchers.io()) { webViewPreviewPersister.deletePreviewsForTab(tabId, currentPreviewImage) }
    }

    /**
     * In this class we typically delegate DB work to a scheduler
     * Historically, this was the IO scheduler, which can use multiple threads to do the work
     * However, this presented the possibility of race conditions. One such case was when the blank tab was shown to the user and the URL
     * they actually wanted was opened in a background tab.
     *
     * While there are likely even better ways of doing this, moving to a single-threaded executor is likely good enough to fix this for now
     */
    private fun databaseExecutor(): Scheduler {
        return Schedulers.single()
    }
}

internal suspend fun <T> awaitTabDatabaseOperation(operation: () -> T): T =
    suspendCoroutine { continuation ->
        Schedulers.single().scheduleDirect {
            continuation.resumeWith(runCatching(operation))
        }
    }

private data class TabUpdateState(
    val url: String?,
    val title: String?,
)
