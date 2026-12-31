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

package com.duckduckgo.tabs.model

import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import androidx.lifecycle.MutableLiveData
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.duckduckgo.adblocking.api.duckplayer.DuckPlayer
import com.duckduckgo.adclick.api.AdClickManager
import com.duckduckgo.app.browser.DuckDuckGoUrlDetector
import com.duckduckgo.app.browser.certificates.BypassedSSLCertificatesRepository
import com.duckduckgo.app.browser.favicon.FaviconManager
import com.duckduckgo.app.browser.omnibar.StandardizedLeadingIconFeatureToggle
import com.duckduckgo.app.browser.session.WebViewSessionStorage
import com.duckduckgo.app.browser.tabpreview.WebViewPreviewPersister
import com.duckduckgo.app.di.TabRepositoryModule
import com.duckduckgo.app.fire.store.TabVisitedSitesRepository
import com.duckduckgo.app.global.db.AppDatabase
import com.duckduckgo.app.global.model.Site
import com.duckduckgo.app.global.model.SiteFactoryImpl
import com.duckduckgo.app.privacy.db.UserAllowListRepository
import com.duckduckgo.app.tabs.TabManagerFeatureFlags
import com.duckduckgo.app.tabs.db.TabsDao
import com.duckduckgo.app.tabs.model.DuckAiTabSessionRepository
import com.duckduckgo.app.tabs.model.PageTitleFetcher
import com.duckduckgo.app.tabs.model.TabDataRepository
import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.app.tabs.model.TabSelectionEntity
import com.duckduckgo.app.tabs.store.RestoredTabVisit
import com.duckduckgo.app.tabs.store.RestoredTabVisitStore
import com.duckduckgo.app.tabs.store.TabSwitcherDataStore
import com.duckduckgo.app.trackerdetection.EntityLookup
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.test.InstantSchedulersRule
import com.duckduckgo.common.test.blockingObserve
import com.duckduckgo.common.utils.CurrentTimeProvider
import com.duckduckgo.duckchat.api.DuckAiPageContextLifecycle
import com.duckduckgo.duckchat.api.nativeinput.NativeInputStatePublisher
import com.duckduckgo.duckchat.impl.store.DuckChatContextualDataStore
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle.State
import com.duckduckgo.inactivetabs.api.InactiveTabsPolicy
import com.duckduckgo.privacy.config.api.ContentBlocking
import io.reactivex.plugins.RxJavaPlugins
import io.reactivex.schedulers.TestScheduler
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.consumeAsFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.isNull
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import java.io.IOException
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset

@RunWith(AndroidJUnit4::class)
class TabDataRepositoryTest {

    @get:Rule
    @Suppress("unused")
    var instantTaskExecutorRule = InstantTaskExecutorRule()

    @get:Rule
    @Suppress("unused")
    val schedulers = InstantSchedulersRule()

    @get:Rule
    var coroutinesTestRule = CoroutineTestRule()

    private val mockDao: TabsDao = mock()
    private val pageContextJSHelper: DuckAiPageContextLifecycle = mock()

    private val mockDuckPlayer: DuckPlayer = mock()
    private val mockStandardizedLeadingIconToggle: StandardizedLeadingIconFeatureToggle = mock()

    private val daoDeletableTabs = Channel<List<TabEntity>>()

    private val tabManagerFeatureFlags = FakeFeatureToggleFactory.create(TabManagerFeatureFlags::class.java)

    private val mockWebViewSessionStorage: WebViewSessionStorage = mock()

    private val mockAdClickManager: AdClickManager = mock()

    private val mockWebViewPreviewPersister: WebViewPreviewPersister = mock()

    private val mockFaviconManager: FaviconManager = mock()

    private val mockDuckChatContextualDataStore: DuckChatContextualDataStore = mock()

    private val mockTabVisitedSitesRepository: TabVisitedSitesRepository = mock()

    private val mockNativeInputStatePublisher: NativeInputStatePublisher = mock()

    @After
    fun after() {
        daoDeletableTabs.close()
    }

    @Test
    fun whenAddNewTabAfterExistingTabThenTitleIsUrlWithoutSchemeAndWww() = runTest {
        val testee = tabDataRepository()
        testee.addNewTabAfterExistingTab("https://www.bbc.co.uk/news/articles/abc", "tabid")
        val captor = argumentCaptor<TabEntity>()
        verify(mockDao).insertTabAtPosition(captor.capture())
        assertEquals("bbc.co.uk/news/articles/abc", captor.firstValue.title)
    }

    @Test
    fun whenAddNewTabAfterExistingTabAndPageTitleFetchedThenUnviewedTabTitleUpdated() = runTest {
        val fetcher: PageTitleFetcher = mock()
        whenever(fetcher.fetchTitle(any())).thenReturn("Headline")
        whenever(mockDao.tab(any())).thenReturn(TabEntity(tabId = "new", viewed = false))
        val testee = tabDataRepository(pageTitleFetcher = fetcher)

        testee.addNewTabAfterExistingTab("https://example.com/article", "tabid")
        coroutinesTestRule.testScope.testScheduler.advanceUntilIdle()

        verify(mockDao).updateUrlAndTitle(any(), eq("https://example.com/article"), eq("Headline"), eq(false))
    }

    @Test
    fun whenAddNewTabAfterExistingTabAndPrefetchDisabledThenTitleAndFaviconNotFetched() = runTest {
        tabManagerFeatureFlags.backgroundTabPrefetch().setRawStoredState(State(enable = false))
        val fetcher: PageTitleFetcher = mock()
        val faviconManager: FaviconManager = mock()
        val testee = tabDataRepository(pageTitleFetcher = fetcher, faviconManager = faviconManager)

        testee.addNewTabAfterExistingTab("https://example.com/article", "tabid")
        coroutinesTestRule.testScope.testScheduler.advanceUntilIdle()

        verify(fetcher, never()).fetchTitle(any())
        verify(faviconManager, never()).tryFetchFaviconForUrl(any(), any())
    }

    @Test
    fun whenAddNewTabAfterExistingTabThenFaviconFetched() = runTest {
        val faviconManager: FaviconManager = mock()
        val testee = tabDataRepository(faviconManager = faviconManager)

        testee.addNewTabAfterExistingTab("https://example.com/article", "tabid")
        coroutinesTestRule.testScope.testScheduler.advanceUntilIdle()

        verify(faviconManager).tryFetchFaviconForUrl(any(), eq("https://example.com/article"))
    }

    @Test
    fun whenAddNewTabAfterExistingTabAndTabViewedBeforeTitleFetchedThenTitleNotUpdated() = runTest {
        val fetcher: PageTitleFetcher = mock()
        whenever(fetcher.fetchTitle(any())).thenReturn("Headline")
        whenever(mockDao.tab(any())).thenReturn(TabEntity(tabId = "new", viewed = true))
        val testee = tabDataRepository(pageTitleFetcher = fetcher)

        testee.addNewTabAfterExistingTab("https://example.com/article", "tabid")
        coroutinesTestRule.testScope.testScheduler.advanceUntilIdle()

        verify(mockDao, never()).updateUrlAndTitle(any(), anyOrNull(), anyOrNull(), any())
    }

    @Test
    fun whenAddNewTabAfterExistingTabThenLastAccessTimeIsWhenItWasOpened() = runTest {
        val db = createDatabase()
        val dao = db.tabsDao()
        dao.insertTab(TabEntity(tabId = "source", position = 0))
        val testee = tabDataRepository(dao, timeProvider = FakeTimeProvider().apply { currentTime = Instant.parse("2026-03-04T10:00:00Z") })

        testee.addNewTabAfterExistingTab("https://example.com/article", "source")

        val backgroundTab = dao.tabs().single { it.sourceTabId == "source" }
        assertFalse(backgroundTab.viewed)
        assertEquals(LocalDateTime.of(2026, 3, 4, 10, 0), backgroundTab.lastAccessTime)
        db.close()
    }

    @Test
    fun whenBackgroundTabAccessedLaterThenLastAccessTimeIsUpdated() = runTest {
        val db = createDatabase()
        val dao = db.tabsDao()
        dao.insertTab(TabEntity(tabId = "source", position = 0))
        val clock = FakeTimeProvider().apply { currentTime = Instant.parse("2026-03-04T10:00:00Z") }
        val testee = tabDataRepository(dao, timeProvider = clock)
        testee.addNewTabAfterExistingTab("https://example.com/article", "source")
        val backgroundTabId = dao.tabs().single { it.sourceTabId == "source" }.tabId

        clock.currentTime = Instant.parse("2026-03-06T18:30:00Z")
        testee.updateTabLastAccess(backgroundTabId)

        assertEquals(LocalDateTime.of(2026, 3, 6, 18, 30), dao.tab(backgroundTabId)?.lastAccessTime)
        db.close()
    }

    @Test
    fun whenAddNewTabAfterExistingTabWithUrlWithNoHostThenUsesUrlAsTitle() = runTest {
        val testee = tabDataRepository()
        val badUrl = "//bad/url"
        testee.addNewTabAfterExistingTab(badUrl, "tabid")
        val captor = argumentCaptor<TabEntity>()
        verify(mockDao).insertTabAtPosition(captor.capture())
        assertEquals(badUrl, captor.firstValue.url)
    }

    @Test
    fun whenTabAddDirectlyThenViewedIsTrue() = runTest {
        val testee = tabDataRepository()
        testee.add("http://www.example.com")

        val captor = argumentCaptor<TabEntity>()
        verify(mockDao).addAndSelectTab(captor.capture(), any())
        assertTrue(captor.firstValue.viewed)
    }

    @Test
    fun whenTabAddAndTabInsertionFixesOnThenAddAndSelectIsCalledWithUpdateIfBlankParent() = runTest {
        val testee = tabDataRepository()
        tabManagerFeatureFlags.tabInsertionFixes().setRawStoredState(State(enable = true))
        testee.add("http://www.example.com")

        verify(mockDao).addAndSelectTab(any(), eq(true))
    }

    @Test
    fun whenTabAddAndTabInsertionFixesOffThenAddAndSelectIsCalledWithUpdateIfBlankParentFalse() = runTest {
        val testee = tabDataRepository()
        tabManagerFeatureFlags.tabInsertionFixes().setRawStoredState(State(enable = false))
        testee.add("http://www.example.com")

        verify(mockDao).addAndSelectTab(any(), eq(false))
    }

    @Test
    fun whenTabUpdatedAfterOpenInBackgroundThenViewedIsTrue() = runTest {
        val testee = tabDataRepository()
        testee.addNewTabAfterExistingTab("http://www.example.com", "tabid")
        testee.update("tabid", null)

        val captor = argumentCaptor<Boolean>()
        verify(mockDao).updateUrlAndTitle(any(), anyOrNull(), anyOrNull(), captor.capture())
        assertTrue(captor.firstValue)
    }

    @Test
    fun whenUpdateCalledRepeatedlyWithUnchangedSiteThenDaoWrittenOnce() = runTest {
        val testee = tabDataRepository()
        val site = site("http://example.com", "Example")

        repeat(50) { testee.update("tabid", site) }

        verify(mockDao, times(1)).updateUrlAndTitle(eq("tabid"), eq("http://example.com"), eq("Example"), eq(true))
    }

    @Test
    fun whenUpdateCalledRepeatedlyWithNullSiteThenDaoWrittenOnce() = runTest {
        val testee = tabDataRepository()

        repeat(50) { testee.update("tabid", null) }

        verify(mockDao, times(1)).updateUrlAndTitle(eq("tabid"), anyOrNull(), anyOrNull(), eq(true))
    }

    @Test
    fun whenUpdateCalledWithChangedUrlThenDaoWrittenAgain() = runTest {
        val testee = tabDataRepository()

        testee.update("tabid", site("http://example.com", "Example"))
        testee.update("tabid", site("http://example.com/other", "Example"))

        verify(mockDao).updateUrlAndTitle(eq("tabid"), eq("http://example.com"), eq("Example"), eq(true))
        verify(mockDao).updateUrlAndTitle(eq("tabid"), eq("http://example.com/other"), eq("Example"), eq(true))
    }

    @Test
    fun whenUpdateCalledWithChangedTitleThenDaoWrittenAgain() = runTest {
        val testee = tabDataRepository()

        testee.update("tabid", site("http://example.com", null))
        testee.update("tabid", site("http://example.com", "Example"))

        verify(mockDao).updateUrlAndTitle(eq("tabid"), eq("http://example.com"), isNull(), eq(true))
        verify(mockDao).updateUrlAndTitle(eq("tabid"), eq("http://example.com"), eq("Example"), eq(true))
    }

    @Test
    fun whenUpdateCalledForDifferentTabsThenEachTabIsWritten() = runTest {
        val testee = tabDataRepository()
        val site = site("http://example.com", "Example")

        testee.update("tabid1", site)
        testee.update("tabid2", site)

        verify(mockDao).updateUrlAndTitle(eq("tabid1"), eq("http://example.com"), eq("Example"), eq(true))
        verify(mockDao).updateUrlAndTitle(eq("tabid2"), eq("http://example.com"), eq("Example"), eq(true))
    }

    @Test
    fun whenTabDeletedThenSubsequentUpdateWritesAgain() = runTest {
        val testee = tabDataRepository()
        val site = site("http://example.com", "Example")

        testee.update("tabid", site)
        testee.delete(TabEntity("tabid", position = 0))
        testee.update("tabid", site)

        verify(mockDao, times(2)).updateUrlAndTitle(eq("tabid"), eq("http://example.com"), eq("Example"), eq(true))
    }

    @Test
    fun whenTabsDeletedThenSubsequentUpdateWritesAgain() = runTest {
        val testee = tabDataRepository()
        val site = site("http://example.com", "Example")

        testee.update("tabid", site)
        testee.deleteTabs(listOf("tabid"))
        testee.update("tabid", site)

        verify(mockDao, times(2)).updateUrlAndTitle(eq("tabid"), eq("http://example.com"), eq("Example"), eq(true))
    }

    @Test
    fun whenTabReplacedWithNewTabThenSubsequentUpdateWritesAgain() = runTest {
        val testee = tabDataRepository()
        val site = site("http://example.com", "Example")

        testee.update("tabid", site)
        testee.replaceTabWithNewTab("tabid", "http://example.com")
        testee.update("tabid", site)

        verify(mockDao, times(2)).updateUrlAndTitle(eq("tabid"), eq("http://example.com"), eq("Example"), eq(true))
    }

    @Test
    fun whenAllTabsDeletedThenSubsequentUpdateWritesAgain() = runTest {
        val testee = tabDataRepository()
        val site = site("http://example.com", "Example")

        testee.update("tabid", site)
        testee.deleteAll()
        testee.update("tabid", site)

        verify(mockDao, times(2)).updateUrlAndTitle(eq("tabid"), eq("http://example.com"), eq("Example"), eq(true))
    }

    @Test
    fun whenTabMarkedDeletableThenUndoneSubsequentUnchangedUpdateStillSkipsDao() = runTest {
        val testee = tabDataRepository()
        val site = site("http://example.com", "Example")
        val tab = TabEntity("tabid", position = 0)

        testee.update("tabid", site)
        // markDeletable/undoDeletable only flip the deletable flag and never write url/title,
        // so they deliberately leave the update() dedup cache untouched.
        testee.markDeletable(tab)
        testee.undoDeletable(tab)
        testee.update("tabid", site)

        verify(mockDao, times(1)).updateUrlAndTitle(eq("tabid"), eq("http://example.com"), eq("Example"), eq(true))
    }

    /**
     * A background tab is inserted with title defaulted to its host, so the first update() can carry values
     * identical to the inserted row. That update still has to reach the DAO or the tab stays unread forever.
     */
    @Test
    fun whenBackgroundTabUpdatedWithValuesMatchingInsertedRowThenViewedIsStillWritten() = runTest {
        val testee = tabDataRepository()
        testee.addNewTabAfterExistingTab("http://www.example.com", "tabid")

        val inserted = argumentCaptor<TabEntity>()
        verify(mockDao).insertTabAtPosition(inserted.capture())
        val newTabId = inserted.firstValue.tabId

        testee.update(newTabId, site(inserted.firstValue.url!!, inserted.firstValue.title))

        verify(mockDao).updateUrlAndTitle(eq(newTabId), eq("http://www.example.com"), eq("example.com"), eq(true))
    }

    @Test
    fun whenUpdateCalledRepeatedlyWithUnchangedSiteThenEntryPointSourceClaimedOnce() = runTest {
        val duckAiTabSessionRepository: DuckAiTabSessionRepository = mock()
        val testee = tabDataRepository(duckAiTabSessionRepository = duckAiTabSessionRepository)
        val site = site("http://example.com", "Example")

        repeat(50) { testee.update("tabid", site) }

        verify(duckAiTabSessionRepository, times(1)).tryClaimEntryPointSource("tabid", "http://example.com")
    }

    private fun site(
        url: String,
        title: String?,
    ): Site = mock<Site>().apply {
        whenever(this.url).thenReturn(url)
        whenever(this.title).thenReturn(title)
    }

    @Test
    fun whenSiteUrlMutatesBetweenCacheGuardAndDaoWriteThenLaterUpdateWithOriginalUrlIsPersisted() = runTest {
        val db = createDatabase()
        val dao = db.tabsDao()
        dao.insertTab(TabEntity(tabId = "tabid", position = 0))
        val testee = tabDataRepository(dao)

        // Site.url/title are unsynchronized vars mutated on the main thread; this fake reproduces a
        // mutation landing between update()'s cache-guard read and its DAO-write read of the same call.
        val divergingSite = mock<Site>().apply {
            whenever(this.url).thenReturn("http://first.example.com", "http://second.example.com")
            whenever(this.title).thenReturn("Example")
        }
        val stableSite = site("http://first.example.com", "Example")

        testee.update("tabid", divergingSite)
        testee.update("tabid", stableSite)

        assertEquals("http://first.example.com", dao.tab("tabid")?.url)
    }

    @Test
    fun whenNewTabAddedAfterNonExistingTabThenTitleUrlPositionOfNewTabAreCorrectAndTabIsNotViewed() = runTest {
        val testee = tabDataRepository()
        testee.addNewTabAfterExistingTab("http://www.example.com", "tabid")

        val captor = argumentCaptor<TabEntity>()
        verify(mockDao).insertTabAtPosition(captor.capture())
        assertNotNull(captor.firstValue.tabId)
        assertEquals(0, captor.firstValue.position)
        assertFalse(captor.firstValue.viewed)
    }

    @Test
    fun whenNewTabAddedAfterExistingTabThenTitleUrlPositionOfNewTabAreCorrect() = runTest {
        val testee = tabDataRepository()
        val tab = TabEntity("tabid", position = 3)
        whenever(mockDao.tab(any())).thenReturn(tab)

        testee.addNewTabAfterExistingTab("http://www.example.com", "tabid")

        val captor = argumentCaptor<TabEntity>()
        verify(mockDao).insertTabAtPosition(captor.capture())
        assertNotNull(captor.firstValue.tabId)
        assertEquals("http://www.example.com", captor.firstValue.url)
        assertEquals("example.com", captor.firstValue.title)
        assertEquals(4, captor.firstValue.position)
    }

    @Test
    fun whenAddCalledThenTabAddedAndSelectedAndBlankSiteDataCreated() = runTest {
        val testee = tabDataRepository()
        val createdId = testee.add()
        verify(mockDao).addAndSelectTab(any(), any())
        assertNotNull(testee.retrieveSiteData(createdId))
    }

    @Test
    fun whenAddCalledWithUrlThenTabAddedAndSelectedAndUrlSiteDataCreated() = runTest {
        val testee = tabDataRepository()
        val url = "http://example.com"
        val createdId = testee.add(url)
        verify(mockDao).addAndSelectTab(any(), any())
        assertNotNull(testee.retrieveSiteData(createdId))
        assertEquals(url, testee.retrieveSiteData(createdId).value!!.url)
    }

    @Test
    fun whenDataDoesNotExistForTabThenRetrieveCreatesIt() {
        val testee = tabDataRepository()
        assertNotNull(testee.retrieveSiteData(TAB_ID))
    }

    @Test
    fun whenTabDeletedThenTabAndDataCleared() = runTest {
        val testee = tabDataRepository(
            webViewPreviewPersister = mockWebViewPreviewPersister,
            faviconManager = mockFaviconManager,
        )
        val addedTabId = testee.add()
        val siteData = testee.retrieveSiteData(addedTabId)

        val tab = TabEntity(addedTabId, position = 0)

        testee.delete(tab)

        verify(mockDao).deleteTabAndUpdateSelection(tab)
        assertNotSame(siteData, testee.retrieveSiteData(addedTabId))
        verifyDeletedTabCleanup(addedTabId)
    }

    @Test
    fun whenCallerIsCancelledDuringDeleteThenTabStateIsStillCleared() = runTest {
        val tab = TabEntity(tabId = "deleted", position = 0)
        val testee = tabDataRepository()
        val deletion = launch(start = CoroutineStart.LAZY) { testee.delete(tab) }
        whenever(mockDao.deleteTabAndUpdateSelection(tab)).thenAnswer {
            deletion.cancel()
            Unit
        }

        deletion.join()

        verify(mockDao).deleteTabAndUpdateSelection(tab)
        verify(mockDuckChatContextualDataStore).clearTabState(listOf(tab.tabId))
        verify(mockTabVisitedSitesRepository).clearTab(tab.tabId)
        verify(mockNativeInputStatePublisher).clearTab(tab.tabId)
        verify(pageContextJSHelper).clearTab(tab.tabId)
    }

    @Test
    fun whenCallerCancelsWhilePurgeIsQueuedThenPurgeAndCleanupStillRun() = runTest {
        val scheduler = TestScheduler()
        val previousScheduler = RxJavaPlugins.getSingleSchedulerHandler()
        RxJavaPlugins.setSingleSchedulerHandler { scheduler }
        try {
            val tabId = "deletable"
            val testee = tabDataRepository()
            whenever(mockDao.getDeletableTabIds()).thenReturn(listOf(tabId))

            val purge = launch(start = CoroutineStart.UNDISPATCHED) { testee.purgeDeletableTabs() }
            testScheduler.runCurrent()
            verify(mockDao, never()).purgeDeletableTabsAndUpdateSelection()
            purge.cancel()
            scheduler.triggerActions()
            purge.join()

            verify(mockDao).purgeDeletableTabsAndUpdateSelection()
            verify(mockDuckChatContextualDataStore).clearTabState(listOf(tabId))
        } finally {
            RxJavaPlugins.setSingleSchedulerHandler(previousScheduler)
        }
    }

    @Test
    fun whenTabInsertIsQueuedThenContextualLookupWaitsForIt() = runTest {
        val db = createDatabase()
        val scheduler = TestScheduler()
        val previousScheduler = RxJavaPlugins.getSingleSchedulerHandler()
        RxJavaPlugins.setSingleSchedulerHandler { scheduler }
        try {
            val dao = db.tabsDao()
            val testee = tabDataRepository(dao)
            val lookup = TabRepositoryModule.provideContextualTabLookup(dao, lazy { error("Unexpected Fire-mode lookup") })
            val tabId = testee.add()
            assertNull(dao.tab(tabId))

            val exists = async(start = CoroutineStart.UNDISPATCHED) { lookup.contains(tabId, BrowserMode.REGULAR) }
            scheduler.triggerActions()

            assertTrue(exists.await())
        } finally {
            RxJavaPlugins.setSingleSchedulerHandler(previousScheduler)
            db.close()
        }
    }

    @Test
    fun whenSelectedBlankTabIsDeletedAndTargetSelectedThenCachedStateIsCleared() = runTest {
        whenever(mockDao.deleteSelectedBlankTabAndSelectTarget("current", "target")).thenReturn(true)
        val testee = tabDataRepository(
            webViewPreviewPersister = mockWebViewPreviewPersister,
            faviconManager = mockFaviconManager,
        )
        val siteData = testee.retrieveSiteData("current")
        val site = site("https://example.com", "Example")
        testee.update("current", site)

        assertTrue(testee.deleteSelectedBlankTabAndSelectTarget("current", "target"))

        verify(mockDao).deleteSelectedBlankTabAndSelectTarget("current", "target")
        verify(mockWebViewSessionStorage).deleteSession("current")
        verify(mockAdClickManager).clearTabId("current")
        verify(mockWebViewPreviewPersister).deletePreviewsForTab("current", null)
        verify(mockFaviconManager).deleteOldTempFavicon("current", null)
        verify(mockDuckChatContextualDataStore).clearTabState(listOf("current"))
        verify(mockTabVisitedSitesRepository).clearTab("current")
        verify(mockNativeInputStatePublisher).clearTab("current")
        verify(pageContextJSHelper).clearTab("current")
        assertNotSame(siteData, testee.retrieveSiteData("current"))
        testee.update("current", site)
        verify(mockDao, times(2)).updateUrlAndTitle("current", "https://example.com", "Example", true)
    }

    @Test
    fun whenPreviewUpdatedForMissingTabThenItsPreviewsAreDeleted() = runTest {
        whenever(mockDao.tab("gone")).thenReturn(null)
        val testee = tabDataRepository(webViewPreviewPersister = mockWebViewPreviewPersister)

        testee.updateTabPreviewImage("gone", "preview.png")

        verify(mockDao, never()).updateTab(any())
        verify(mockWebViewPreviewPersister).deletePreviewsForTab("gone", null)
    }

    @Test
    fun whenPreviewUpdatedForExistingTabThenOnlyOlderPreviewsAreDeleted() = runTest {
        val tab = TabEntity("current", position = 0)
        whenever(mockDao.tab("current")).thenReturn(tab)
        val testee = tabDataRepository(webViewPreviewPersister = mockWebViewPreviewPersister)

        testee.updateTabPreviewImage("current", "preview.png")

        verify(mockDao).updateTab(tab.copy(tabPreviewFile = "preview.png"))
        verify(mockWebViewPreviewPersister).deletePreviewsForTab("current", "preview.png")
    }

    @Test
    fun whenSelectedBlankTabDeletionIsRejectedThenStateIsNotCleared() = runTest {
        whenever(mockDao.deleteSelectedBlankTabAndSelectTarget("current", "target")).thenReturn(false)
        val testee = tabDataRepository(
            webViewPreviewPersister = mockWebViewPreviewPersister,
            faviconManager = mockFaviconManager,
        )
        val siteData = testee.retrieveSiteData("current")
        val site = site("https://example.com", "Example")
        testee.update("current", site)

        assertFalse(testee.deleteSelectedBlankTabAndSelectTarget("current", "target"))

        verifyNoDeletedTabCleanup("current")
        assertSame(siteData, testee.retrieveSiteData("current"))
        testee.update("current", site)
        verify(mockDao, times(1)).updateUrlAndTitle("current", "https://example.com", "Example", true)
    }

    @Test
    fun whenSelectedBlankTabDeletionThrowsThenStateIsNotCleared() = runTest {
        whenever(mockDao.deleteSelectedBlankTabAndSelectTarget("current", "target")).thenThrow(IllegalStateException())
        val testee = tabDataRepository(
            webViewPreviewPersister = mockWebViewPreviewPersister,
            faviconManager = mockFaviconManager,
        )

        assertFalse(testee.deleteSelectedBlankTabAndSelectTarget("current", "target"))

        verifyNoDeletedTabCleanup("current")
    }

    @Test
    fun whenAllDeletedThenTabAndDataCleared() = runTest {
        val testee = tabDataRepository(
            webViewPreviewPersister = mockWebViewPreviewPersister,
            faviconManager = mockFaviconManager,
        )
        val addedTabId = testee.add()
        val siteData = testee.retrieveSiteData(addedTabId)

        testee.deleteAll()

        verify(mockDao).deleteAllTabs()
        verify(mockWebViewPreviewPersister).deleteAll()
        verify(mockFaviconManager).deleteAllTemp()
        verify(mockAdClickManager).clearAll()
        verify(mockWebViewSessionStorage).deleteAllSessions()
        verify(mockDuckChatContextualDataStore).clearAll()
        verify(mockTabVisitedSitesRepository).clearAll()
        verify(mockNativeInputStatePublisher).clearAll()
        verify(pageContextJSHelper).clearAll()
        verify(mockDao, never()).tabs()
        org.mockito.kotlin.verifyNoMoreInteractions(pageContextJSHelper)
        assertNotSame(siteData, testee.retrieveSiteData(addedTabId))
    }

    @Test
    fun whenFireAllDeletedThenOnlyFireTabsDataClearedWithoutAppScopeWork() = runTest {
        whenever(mockDao.tabs()).thenReturn(listOf(TabEntity(tabId = "live", position = 0)))
        whenever(mockDao.getDeletableTabIds()).thenReturn(listOf("deletable"))
        val testee = tabDataRepository(
            webViewPreviewPersister = mockWebViewPreviewPersister,
            faviconManager = mockFaviconManager,
            browserMode = BrowserMode.FIRE,
            appCoroutineScope = CoroutineScope(Job().apply { cancel() }),
        )

        testee.deleteAll()

        val inOrder = inOrder(mockDao)
        inOrder.verify(mockDao).tabs()
        inOrder.verify(mockDao).getDeletableTabIds()
        inOrder.verify(mockDao).deleteAllTabs()
        listOf("live", "deletable").forEach { tabId ->
            verify(mockWebViewPreviewPersister).deletePreviewsForTab(tabId, null)
            verify(mockFaviconManager).deleteOldTempFavicon(tabId, null)
            verify(mockAdClickManager).clearTabId(tabId)
            verify(mockTabVisitedSitesRepository).clearTab(tabId)
            verify(mockNativeInputStatePublisher).clearTab(tabId)
            verify(pageContextJSHelper).clearTab(tabId)
        }
        verify(mockDuckChatContextualDataStore).clearTabState(listOf("live", "deletable"))
        verify(mockWebViewSessionStorage).deleteAllSessions()
        verifyNoGlobalSharedStoreClears()
    }

    @Test
    fun whenFireAllDeletedWithNoTabsThenNoPerTabOrGlobalClears() = runTest {
        whenever(mockDao.tabs()).thenReturn(emptyList())
        whenever(mockDao.getDeletableTabIds()).thenReturn(emptyList())
        val testee = tabDataRepository(
            webViewPreviewPersister = mockWebViewPreviewPersister,
            faviconManager = mockFaviconManager,
            browserMode = BrowserMode.FIRE,
        )

        testee.deleteAll()

        verify(mockDao).deleteAllTabs()
        verify(mockWebViewPreviewPersister, never()).deletePreviewsForTab(any(), anyOrNull())
        verify(mockFaviconManager, never()).deleteOldTempFavicon(any(), anyOrNull())
        verify(mockAdClickManager, never()).clearTabId(any())
        verify(mockTabVisitedSitesRepository, never()).clearTab(any())
        verify(mockNativeInputStatePublisher, never()).clearTab(any())
        verify(pageContextJSHelper, never()).clearTab(any())
        verifyNoGlobalSharedStoreClears()
    }

    @Test
    fun whenIdSelectedThenCurrentUpdated() = runTest {
        val testee = tabDataRepository()
        testee.select(TAB_ID)
        verify(mockDao).insertTabSelection(eq(TabSelectionEntity(tabId = TAB_ID)))
    }

    @Test
    fun whenAddingFirstTabPositionIsAlwaysZero() = runTest {
        val testee = tabDataRepository()
        whenever(mockDao.tabs()).thenReturn(emptyList())

        testee.add("http://www.example.com")

        val captor = argumentCaptor<TabEntity>()
        verify(mockDao).addAndSelectTab(captor.capture(), any())
        assertTrue(captor.firstValue.position == 0)
    }

    @Test
    fun whenAddingTabToExistingTabsPositionIsAlwaysIncreased() = runTest {
        val testee = tabDataRepository()
        val tab0 = TabEntity("tabid", position = 0)
        val existingTabs = listOf(tab0)

        whenever(mockDao.tabs()).thenReturn(existingTabs)
        whenever(mockDao.lastTab()).thenReturn(existingTabs.last())

        testee.add("http://www.example.com")

        val captor = argumentCaptor<TabEntity>()
        verify(mockDao).addAndSelectTab(captor.capture(), any())
        assertTrue(captor.firstValue.position == 1)
    }

    @Test
    fun whenAddDefaultTabToExistingListOfTabsThenTabIsNotCreated() = runTest {
        val db = createDatabase()
        val dao = db.tabsDao()
        val testee = tabDataRepository(dao)

        testee.add("example.com")

        testee.addDefaultTab()

        assertTrue(testee.liveTabs.blockingObserve()?.size == 1)
    }

    @Test
    fun whenAddDefaultTabToEmptyTabsThenTabIsCreated() = runTest {
        val db = createDatabase()
        val dao = db.tabsDao()
        val testee = tabDataRepository(dao)

        testee.addDefaultTab()

        assertTrue(testee.liveTabs.blockingObserve()?.size == 1)
    }

    @Test
    fun whenSelectByUrlOrNewTabIfUrlAlreadyExistedInATabThenSelectTheTab() = runTest {
        val db = createDatabase()
        val dao = db.tabsDao()
        dao.insertTab(TabEntity(tabId = "id", url = "http://www.example.com", skipHome = false, viewed = true, position = 0))
        val testee = tabDataRepository(dao)

        testee.selectByUrlOrNewTab("http://www.example.com")

        val value = testee.liveSelectedTab.blockingObserve()?.tabId
        assertEquals("id", value)
        db.close()
    }

    @Test
    fun whenSelectByUrlOrNewTabIfUrlNotExistedInATabThenAddNewTab() = runTest {
        val db = createDatabase()
        val dao = db.tabsDao()
        val testee = tabDataRepository(dao)

        testee.selectByUrlOrNewTab("http://www.example.com")

        val value = testee.liveSelectedTab.blockingObserve()?.url
        assertEquals("http://www.example.com", value)
        db.close()
    }

    @Test
    fun whenAddFromSourceTabEnsureTabEntryContainsExpectedSourceId() = runTest {
        val db = createDatabase()
        val dao = db.tabsDao()
        val sourceTab = TabEntity(tabId = "sourceId", url = "http://www.example.com", position = 0)
        dao.addAndSelectTab(sourceTab)
        val testee = tabDataRepository(dao)

        val addedTabId = testee.addFromSourceTab("http://www.example.com", skipHome = false, sourceTabId = "sourceId")

        val addedTab = testee.liveSelectedTab.blockingObserve()
        assertEquals(addedTabId, addedTab?.tabId)
        assertEquals(addedTab?.sourceTabId, sourceTab.tabId)
    }

    @Test
    fun whenAddFromSourceTabWithSourceNotInRepositoryThenTabOpensWithoutSource() = runTest {
        val db = createDatabase()
        val dao = db.tabsDao()
        val testee = tabDataRepository(dao)

        val addedTabId = testee.addFromSourceTab("http://www.example.com", skipHome = false, sourceTabId = "tabFromOtherMode")

        val addedTab = testee.liveSelectedTab.blockingObserve()
        assertEquals(addedTabId, addedTab?.tabId)
        assertNull(addedTab?.sourceTabId)
        db.close()
    }

    @Test
    fun whenGetDeletableTabIdsCalledThenReturnsAListWithDeletableTabIds() = runTest {
        val db = createDatabase()
        val dao = db.tabsDao()
        dao.insertTab(TabEntity(tabId = "id_1", url = "http://www.example.com", skipHome = false, viewed = true, position = 0, deletable = true))
        dao.insertTab(TabEntity(tabId = "id_2", url = "http://www.example.com", skipHome = false, viewed = true, position = 1, deletable = false))
        dao.insertTab(TabEntity(tabId = "id_3", url = "http://www.example.com", skipHome = false, viewed = true, position = 2, deletable = true))
        val testee = tabDataRepository(dao)

        val deletableTabIds = testee.getDeletableTabIds()

        assertEquals(listOf("id_1", "id_3"), deletableTabIds)
    }

    @Test
    fun whenDeleteTabAndSelectSourceLiveSelectedTabReturnsToSourceTab() = runTest {
        val db = createDatabase()
        val dao = db.tabsDao()
        val sourceTab = TabEntity(tabId = "sourceId", url = "http://www.example.com", position = 0)
        val tabToDelete = TabEntity(tabId = "tabToDeleteId", url = "http://www.example.com", position = 1, sourceTabId = "sourceId")
        dao.addAndSelectTab(sourceTab)
        dao.addAndSelectTab(tabToDelete)
        val testee = tabDataRepository(dao)
        var currentSelectedTabId = testee.liveSelectedTab.blockingObserve()?.tabId
        assertEquals(currentSelectedTabId, tabToDelete.tabId)

        testee.deleteTabAndSelectSource("tabToDeleteId")

        currentSelectedTabId = testee.liveSelectedTab.blockingObserve()?.tabId
        assertEquals(currentSelectedTabId, sourceTab.tabId)
        verify(mockDuckChatContextualDataStore).clearTabState(listOf("tabToDeleteId"))
        verify(mockTabVisitedSitesRepository).clearTab("tabToDeleteId")
        verify(pageContextJSHelper).clearTab("tabToDeleteId")
    }

    @Test
    fun whenDeleteTabAndSelectSourceThenDeletedTabDataClearedAndSourceUntouched() = runTest {
        val db = createDatabase()
        val dao = db.tabsDao()
        dao.addAndSelectTab(TabEntity(tabId = "sourceId", url = "https://example.com", position = 0))
        dao.addAndSelectTab(TabEntity(tabId = "tabToDeleteId", url = "https://example.com", position = 1, sourceTabId = "sourceId"))
        val testee = tabDataRepository(
            dao = dao,
            webViewPreviewPersister = mockWebViewPreviewPersister,
            faviconManager = mockFaviconManager,
        )

        testee.deleteTabAndSelectSource("tabToDeleteId")

        assertEquals("sourceId", testee.liveSelectedTab.blockingObserve()?.tabId)
        verifyDeletedTabCleanup("tabToDeleteId")
        verifyNoDeletedTabCleanup("sourceId")
        db.close()
    }

    @Test
    fun whenDeleteTabAndSelectSourceWithUnknownTabThenNoTabDataCleared() = runTest {
        val db = createDatabase()
        val testee = tabDataRepository(
            dao = db.tabsDao(),
            webViewPreviewPersister = mockWebViewPreviewPersister,
            faviconManager = mockFaviconManager,
        )

        testee.deleteTabAndSelectSource("unknown")

        verify(mockWebViewSessionStorage, never()).deleteSession(any())
        verify(mockAdClickManager, never()).clearTabId(any())
        verify(mockWebViewPreviewPersister, never()).deletePreviewsForTab(any(), anyOrNull())
        verify(mockFaviconManager, never()).deleteOldTempFavicon(any(), anyOrNull())
        verify(mockDuckChatContextualDataStore, never()).clearTabState(any())
        db.close()
    }

    @Test
    fun whenTabDeletedAndSelectSourceThenSubsequentUpdateWritesAgain() = runTest {
        val db = createDatabase()
        val dao = db.tabsDao()
        val sourceTab = TabEntity(tabId = "sourceId", url = "http://www.example.com", position = 0)
        val tabToDelete = TabEntity(tabId = "tabToDeleteId", url = "http://www.example.com", position = 1, sourceTabId = "sourceId")
        dao.addAndSelectTab(sourceTab)
        dao.addAndSelectTab(tabToDelete)
        val testee = tabDataRepository(dao)
        val site = site("http://example.com", "Example")

        testee.update(tabToDelete.tabId, site)
        testee.deleteTabAndSelectSource(tabToDelete.tabId)
        dao.addAndSelectTab(TabEntity(tabId = tabToDelete.tabId, position = 2))

        testee.update(tabToDelete.tabId, site)

        val reinsertedTab = dao.tab(tabToDelete.tabId)
        assertEquals("http://example.com", reinsertedTab?.url)
        assertEquals("Example", reinsertedTab?.title)
        db.close()
    }

    @Test
    fun whenMarkDeletableTrueThenMarksTabAsDeletable() = runTest {
        val testee = tabDataRepository()
        val tab = TabEntity(
            tabId = "tabid",
            position = 0,
            deletable = false,
        )

        testee.markDeletable(tab)

        verify(mockDao).markTabAsDeletable(tab)
    }

    @Test
    fun whenSecondTabClosesThenOnlyThePreviouslyClosedTabLosesContextualState() = runTest {
        val db = createDatabase()
        try {
            val dao = db.tabsDao()
            val firstTab = TabEntity(tabId = "first", position = 0)
            val secondTab = TabEntity(tabId = "second", position = 1)
            dao.insertTab(firstTab)
            dao.insertTab(secondTab)
            val testee = tabDataRepository(dao)

            testee.markDeletable(firstTab)
            testee.markDeletable(secondTab)
            testee.markDeletable(secondTab)
            testee.undoDeletable(secondTab)

            assertNull(dao.tab(firstTab.tabId))
            assertEquals(false, dao.tab(secondTab.tabId)?.deletable)
            verify(mockDuckChatContextualDataStore).clearTabState(listOf(firstTab.tabId))
            verify(mockDuckChatContextualDataStore, never()).clearTabState(listOf(secondTab.tabId))
            verify(mockWebViewSessionStorage).deleteSession(firstTab.tabId)
            verify(mockTabVisitedSitesRepository).clearTab(firstTab.tabId)
            verify(mockNativeInputStatePublisher).clearTab(firstTab.tabId)
            verify(pageContextJSHelper).clearTab(firstTab.tabId)
        } finally {
            db.close()
        }
    }

    @Test
    fun whenMarkDeletableFalseThenMarksTabAsNonDeletable() = runTest {
        val testee = tabDataRepository()
        val tab = TabEntity(
            tabId = "tabid",
            position = 0,
            deletable = true,
        )

        testee.undoDeletable(tab)

        verify(mockDao).undoDeletableTab(tab)
    }

    @Test
    fun whenPurgeDeletableTabsThenPurgeDeletableTabsAndUpdateSelection() = runTest {
        val testee = tabDataRepository()
        testee.purgeDeletableTabs()

        verify(mockDao).purgeDeletableTabsAndUpdateSelection()
    }

    @Test
    fun whenDaoFLowDeletableTabsEmitsThenDropFirstEmission() = runTest {
        val testee = tabDataRepository()
        val tab = TabEntity("ID", position = 0)

        val job = launch {
            testee.flowDeletableTabs.collect {
                assert(false) { "First value should be skipped" }
            }
        }

        daoDeletableTabs.send(listOf(tab))
        job.cancel()
    }

    @Test
    fun whenDaoFLowDeletableTabsEmitsThenEmit() = runTest {
        val testee = tabDataRepository()
        val tab = TabEntity("ID1", position = 0)
        val expectedTab = TabEntity("ID2", position = 0)

        val job = launch {
            testee.flowDeletableTabs.collect {
                assertEquals(listOf(expectedTab), it)
            }
        }

        daoDeletableTabs.send(listOf(tab)) // dropped
        daoDeletableTabs.send(listOf(expectedTab))
        job.cancel()
    }

    @Test
    fun whenDaoFLowDeletableTabsDoubleEmitsThenDistinctUntilChanged() = runTest {
        val testee = tabDataRepository()
        val tab = TabEntity("ID1", position = 0)

        var count = 0
        val job = launch {
            testee.flowDeletableTabs.collect {
                ++count
                assertEquals(1, count)
            }
        }

        daoDeletableTabs.send(listOf(tab, tab, tab)) // dropped
        daoDeletableTabs.send(listOf(tab, tab, tab))
        daoDeletableTabs.send(listOf(tab, tab, tab))
        daoDeletableTabs.send(listOf(tab, tab, tab))
        daoDeletableTabs.send(listOf(tab, tab, tab))
        job.cancel()
    }

    @Test
    fun whenDeleteTabAndSelectSourceIfTabHadAParentThenEmitParentTabId() = runTest {
        val db = createDatabase()
        val dao = db.tabsDao()
        val sourceTab = TabEntity(tabId = "sourceId", url = "http://www.example.com", position = 0)
        val tabToDelete = TabEntity(tabId = "tabToDeleteId", url = "http://www.example.com", position = 1, sourceTabId = "sourceId")
        dao.addAndSelectTab(sourceTab)
        dao.addAndSelectTab(tabToDelete)
        val testee = tabDataRepository(dao)

        testee.deleteTabAndSelectSource("tabToDeleteId")

        val job = launch {
            testee.childClosedTabs.collect {
                assertEquals("sourceId", it)
            }
        }

        job.cancel()
    }

    @Test
    fun getOpenTabCountReturnsCorrectCount() = runTest {
        // Arrange: Add some tabs to the repository
        whenever(mockDao.tabs()).thenReturn(
            listOf(
                TabEntity(tabId = "tab1"),
                TabEntity(tabId = "tab2"),
                TabEntity(tabId = "tab3"),
            ),
        )
        val testee = tabDataRepository()

        val openTabCount = testee.getOpenTabCount()

        // Assert: Verify the count is correct
        assertEquals(3, openTabCount)
    }

    @Test
    fun getActiveTabCountReturnsZeroWhenNoTabs() = runTest {
        // Arrange: No tabs in the repository
        whenever(mockDao.tabs()).thenReturn(emptyList())
        val testee = tabDataRepository()

        val inactiveTabCount = testee.countTabsAccessedWithinRange(0, 7)

        // Assert: Verify the count is zero
        assertEquals(0, inactiveTabCount)
    }

    @Test
    fun getActiveTabCountReturnsZeroWhenNullTabs() = runTest {
        // Arrange: Only null tabs in the repository
        val tab1 = TabEntity(tabId = "tab1")
        whenever(mockDao.tabs()).thenReturn(listOf(tab1))
        val testee = tabDataRepository()

        val inactiveTabCount = testee.countTabsAccessedWithinRange(0, 7)

        // Assert: Verify the count is zero
        assertEquals(0, inactiveTabCount)
    }

    @Test
    fun getActiveTabCountReturnsCorrectCountWhenTabsYoungerThanSpecifiedDay() = runTest {
        // Arrange: No tabs in the repository
        val now = now()
        val tab1 = TabEntity(tabId = "tab1", lastAccessTime = now.minusDays(6))
        val tab2 = TabEntity(tabId = "tab2", lastAccessTime = now.minusDays(8))
        val tab3 = TabEntity(tabId = "tab3", lastAccessTime = now.minusDays(10))
        val tab4 = TabEntity(tabId = "tab4")
        whenever(mockDao.tabs()).thenReturn(listOf(tab1, tab2, tab3, tab4))
        val testee = tabDataRepository()

        val inactiveTabCount = testee.countTabsAccessedWithinRange(0, 9)

        // Assert: Verify the count is 2
        assertEquals(2, inactiveTabCount)
    }

    @Test
    fun getInactiveTabCountReturnsZeroWhenNoTabs() = runTest {
        // Arrange: No tabs in the repository
        whenever(mockDao.tabs()).thenReturn(emptyList())
        val testee = tabDataRepository()

        val inactiveTabCount = testee.countTabsAccessedWithinRange(7, 12)

        // Assert: Verify the count is zero
        assertEquals(0, inactiveTabCount)
    }

    @Test
    fun getInactiveTabCountReturnsCorrectCountWhenAllTabsOlderThanSpecifiedDay() = runTest {
        // Arrange: Add some tabs with different last access times
        val now = now()
        val tab1 = TabEntity(tabId = "tab1", lastAccessTime = now.minusDays(8))
        val tab2 = TabEntity(tabId = "tab2", lastAccessTime = now.minusDays(10))
        val tab3 = TabEntity(tabId = "tab3", lastAccessTime = now.minusDays(9).minusSeconds(1))
        val tab4 = TabEntity(tabId = "tab4")
        whenever(mockDao.tabs()).thenReturn(listOf(tab1, tab2, tab3, tab4))
        val testee = tabDataRepository()

        val inactiveTabCount = testee.countTabsAccessedWithinRange(9)

        // Assert: Verify the count is correct
        assertEquals(2, inactiveTabCount)
    }

    @Test
    fun getInactiveTabCountReturnsCorrectCountWhenAllTabsInactiveWithinRange() = runTest {
        // Arrange: Add some tabs with different last access times
        val now = now()
        val tab1 = TabEntity(tabId = "tab1", lastAccessTime = now.minusDays(8))
        val tab2 = TabEntity(tabId = "tab2", lastAccessTime = now.minusDays(10))
        val tab3 = TabEntity(tabId = "tab3", lastAccessTime = now.minusDays(9))
        val tab4 = TabEntity(tabId = "tab4")
        whenever(mockDao.tabs()).thenReturn(listOf(tab1, tab2, tab3, tab4))
        val testee = tabDataRepository()

        val inactiveTabCount = testee.countTabsAccessedWithinRange(7, 12)

        // Assert: Verify the count is correct
        assertEquals(3, inactiveTabCount)
    }

    @Test
    fun getInactiveTabCountReturnsZeroWhenNoTabsInactiveWithinRange() = runTest {
        // Arrange: Add some tabs with different last access times
        val now = now()
        val tab1 = TabEntity(tabId = "tab1", lastAccessTime = now.minusDays(5))
        val tab2 = TabEntity(tabId = "tab2", lastAccessTime = now.minusDays(6))
        val tab3 = TabEntity(tabId = "tab3", lastAccessTime = now.minusDays(13))
        val tab4 = TabEntity(tabId = "tab4")
        whenever(mockDao.tabs()).thenReturn(listOf(tab1, tab2, tab3, tab4))
        val testee = tabDataRepository()

        val inactiveTabCount = testee.countTabsAccessedWithinRange(7, 12)

        // Assert: Verify the count is zero
        assertEquals(0, inactiveTabCount)
    }

    @Test
    fun getInactiveTabCountReturnsCorrectCountWhenSomeTabsInactiveWithinRange() = runTest {
        // Arrange: Add some tabs with different last access times
        val now = now()
        val tab1 = TabEntity(tabId = "tab1", lastAccessTime = now.minusDays(5))
        val tab2 = TabEntity(tabId = "tab2", lastAccessTime = now.minusDays(10))
        val tab3 = TabEntity(tabId = "tab3", lastAccessTime = now.minusDays(15))
        val tab4 = TabEntity(tabId = "tab4")
        whenever(mockDao.tabs()).thenReturn(listOf(tab1, tab2, tab3, tab4))
        val testee = tabDataRepository()

        val inactiveTabCount = testee.countTabsAccessedWithinRange(7, 12)

        // Assert: Verify the count is correct
        assertEquals(1, inactiveTabCount)
    }

    @Test
    fun whenDeleteTabsThenTabsDeletedAndDataCleared() = runTest {
        val testee = tabDataRepository()
        val tabIds = listOf("tabid1", "tabid2")

        testee.deleteTabs(tabIds)

        verify(mockDao).deleteTabsAndUpdateSelection(tabIds)
        verify(mockDuckChatContextualDataStore).clearTabState(tabIds)
        tabIds.forEach { tabId ->
            assertNull(testee.retrieveSiteData(tabId).value)
            verify(mockWebViewSessionStorage).deleteSession(tabId)
            verify(mockAdClickManager).clearTabId(tabId)
            verify(mockTabVisitedSitesRepository).clearTab(tabId)
            verify(mockNativeInputStatePublisher).clearTab(tabId)
            verify(pageContextJSHelper).clearTab(tabId)
        }
    }

    @Test
    fun whenPurgeDeletableTabsThenPurgeDeletableTabsAndClearData() = runTest {
        val testee = tabDataRepository()
        val tabIds = listOf("tabid1", "tabid2")
        whenever(mockDao.getDeletableTabIds()).thenReturn(tabIds)

        testee.purgeDeletableTabs()

        verify(mockDao).purgeDeletableTabsAndUpdateSelection()
        verify(mockDuckChatContextualDataStore).clearTabState(tabIds)
        tabIds.forEach { tabId ->
            assertNull(testee.retrieveSiteData(tabId).value)
            verify(mockWebViewSessionStorage).deleteSession(tabId)
            verify(mockAdClickManager).clearTabId(tabId)
            verify(mockTabVisitedSitesRepository).clearTab(tabId)
            verify(mockNativeInputStatePublisher).clearTab(tabId)
            verify(pageContextJSHelper).clearTab(tabId)
        }
    }

    @Test
    fun whenFlowTabsCollectedThenEmitsTabs() = runTest {
        val db = createDatabase()
        val dao = db.tabsDao()
        val tab1 = TabEntity(tabId = "tab1", url = "http://example1.com", position = 0)
        val tab2 = TabEntity(tabId = "tab2", url = "http://example2.com", position = 1)
        dao.insertTab(tab1)
        dao.insertTab(tab2)
        val testee = tabDataRepository(dao)

        val tabs = testee.flowTabs.first()

        assertEquals(2, tabs.size)
        assertEquals(tab1.tabId, tabs[0].tabId)
        assertEquals(tab2.tabId, tabs[1].tabId)
        db.close()
    }

    @Test
    fun whenFlowSelectedTabCollectedThenEmitsSelectedTab() = runTest {
        val db = createDatabase()
        val dao = db.tabsDao()
        val tab1 = TabEntity(tabId = "tab1", url = "http://example1.com", position = 0)
        val tab2 = TabEntity(tabId = "tab2", url = "http://example2.com", position = 1)
        dao.addAndSelectTab(tab1)
        dao.addAndSelectTab(tab2)
        val testee = tabDataRepository(dao)

        val selectedTab = testee.flowSelectedTab.first()

        assertNotNull(selectedTab)
        assertEquals(tab2.tabId, selectedTab?.tabId)
        db.close()
    }

    @Test
    fun whenFlowSelectedTabCollectedWithNoSelectionThenEmitsNull() = runTest {
        val db = createDatabase()
        val dao = db.tabsDao()
        val testee = tabDataRepository(dao)

        val selectedTab = testee.flowSelectedTab.first()

        assertNull(selectedTab)
        db.close()
    }

    @Test
    fun whenTabsChangeFlowTabsEmitsUpdatedList() = runTest {
        val db = createDatabase()
        val dao = db.tabsDao()
        val testee = tabDataRepository(dao)

        // Initial state: empty
        val initialTabs = testee.flowTabs.first()
        assertEquals(0, initialTabs.size)

        // Add first tab
        val tab1 = TabEntity(tabId = "tab1", url = "http://example1.com", position = 0)
        dao.insertTab(tab1)
        val tabsAfterFirst = testee.flowTabs.first()
        assertEquals(1, tabsAfterFirst.size)
        assertEquals(tab1.tabId, tabsAfterFirst[0].tabId)

        // Add second tab
        val tab2 = TabEntity(tabId = "tab2", url = "http://example2.com", position = 1)
        dao.insertTab(tab2)
        val tabsAfterSecond = testee.flowTabs.first()
        assertEquals(2, tabsAfterSecond.size)
        assertEquals(tab1.tabId, tabsAfterSecond[0].tabId)
        assertEquals(tab2.tabId, tabsAfterSecond[1].tabId)

        db.close()
    }

    @Test
    fun whenReplaceTabWithNewTabThenDaoReplaceTabCalledAndSiteDataCleared() = runTest {
        val testee = tabDataRepository()

        testee.replaceTabWithNewTab(TAB_ID)

        argumentCaptor<TabEntity>().apply {
            verify(mockDao).replaceTab(eq(TAB_ID), capture())
            assertNotNull(firstValue.tabId)
            assertNotSame(TAB_ID, firstValue.tabId)
        }
        verify(mockWebViewSessionStorage).deleteSession(TAB_ID)
        verify(mockDuckChatContextualDataStore).clearTabState(listOf(TAB_ID))
        verify(mockTabVisitedSitesRepository).clearTab(TAB_ID)
        verify(mockNativeInputStatePublisher).clearTab(TAB_ID)
        verify(pageContextJSHelper).clearTab(TAB_ID)
    }

    @Test
    fun whenAnotherTabIsSelectedThenTabBeingLeftIsMarkedAsUsedOnlyIfItWouldBecomeInactive() = runTest {
        assertEquals(NOW, lastAccessAfterLeaving(CUTOFF.minusSeconds(1)) { select("other") })
        assertEquals(CUTOFF, lastAccessAfterLeaving(CUTOFF) { select("other") })
    }

    @Test
    fun whenTabIsAddedThenTabBeingLeftIsMarkedAsUsedOnlyIfItWouldBecomeInactive() = runTest {
        assertEquals(NOW, lastAccessAfterLeaving(CUTOFF.minusSeconds(1)) { add("https://new.com") })
        assertEquals(CUTOFF, lastAccessAfterLeaving(CUTOFF) { add("https://new.com") })
    }

    @Test
    fun whenTabIsAddedFromSourceTabThenTabBeingLeftIsMarkedAsUsedOnlyIfItWouldBecomeInactive() = runTest {
        assertEquals(NOW, lastAccessAfterLeaving(CUTOFF.minusSeconds(1)) { addFromSourceTab("https://new.com", sourceTabId = "current") })
        assertEquals(CUTOFF, lastAccessAfterLeaving(CUTOFF) { addFromSourceTab("https://new.com", sourceTabId = "current") })
    }

    @Test
    fun whenAnotherTabIsSelectedThenOtherOldTabsAreNotMarkedAsUsed() = runTest {
        withCurrentAndOtherTab(currentLastAccess = OLD) { dao ->
            dao.insertTab(TabEntity(tabId = "third", url = "https://third.com", position = 2, lastAccessTime = OLD))

            inactiveTabsRepository(dao).select("other")

            assertEquals(OLD, dao.tab("other")?.lastAccessTime)
            assertEquals(OLD, dao.tab("third")?.lastAccessTime)
        }
    }

    @Test
    fun whenInactiveTabsAreRestoredThenTheSelectedTabRemainsTheLastAccessedTab() = runTest {
        val db = createDatabase()
        val dao = db.tabsDao()
        val current = tab("current", CUTOFF).copy(title = "Current")
        val inactive = tab("inactive", OLD).copy(title = "Inactive", position = 1)
        dao.insertTab(current)
        dao.insertTab(inactive)
        dao.insertTabSelection(TabSelectionEntity(tabId = current.tabId))
        val testee = inactiveTabsRepository(dao)

        testee.moveToActiveTabs(listOf(inactive.tabId))

        assertEquals(inactive.copy(lastAccessTime = NOW.minusSeconds(1)), dao.tab(inactive.tabId))
        assertEquals(current.copy(lastAccessTime = NOW), testee.getSelectedTab())
        assertEquals(current, testee.getLastAccessedTab())
        db.close()
    }

    @Test
    fun whenNoneOfTheRequestedTabsAreStillInactiveThenRestoreDoesNotRefreshTheSelectedTab() = runTest {
        withCurrentAndOtherTab(currentLastAccess = OLD) { dao ->
            dao.insertTab(tab("pending", OLD).copy(deletable = true, position = 2))
            dao.insertTab(tab("used", CUTOFF).copy(position = 3))

            inactiveTabsRepository(dao).moveToActiveTabs(listOf("current", "pending", "used", "gone"))

            assertEquals(OLD, dao.tab("current")?.lastAccessTime)
            assertEquals(OLD, dao.tab("pending")?.lastAccessTime)
            assertEquals(CUTOFF, dao.tab("used")?.lastAccessTime)
            assertEquals(OLD, dao.tab("other")?.lastAccessTime)
        }
    }

    @Test
    fun whenTabsAreRestoredFromNewTabPageThenNewerFirePageRemainsTheReturnTarget() = runTest {
        assertRestorePreservesFireTarget(previousRegularVisit = CUTOFF.plusDays(1), fireVisit = NOW.minusHours(1))
    }

    @Test
    fun whenFirePagePredatesTheRegularCutoffThenRestoreStillPreservesTheFireTarget() = runTest {
        assertRestorePreservesFireTarget(previousRegularVisit = CUTOFF.minusMinutes(1), fireVisit = CUTOFF.minusDays(1))
    }

    @Test
    fun whenRestoreMetadataCannotBeClearedThenANewerRealVisitStillWins() = runTest {
        assertRestorePreservesFireTarget(previousRegularVisit = CUTOFF.plusDays(1), fireVisit = NOW.minusHours(1), failCleanup = true)
    }

    @Test
    fun whenInactiveTabsAreOffAndVisitHistoryCannotBeReadThenTheRegularPageIsStillOffered() = runTest {
        val db = createDatabase()
        try {
            val dao = db.tabsDao()
            val regular = tab("regular", NOW).copy(title = "Regular page")
            dao.insertTab(regular)
            val savedVisits = InMemoryRestoredTabVisitStore().apply { failReads = true }
            val repository = inactiveTabsRepository(dao, FakeInactiveTabsPolicy(cutoff = null), restoredTabVisitStore = savedVisits)

            assertEquals(regular, repository.getLastAccessedTab())
            assertEquals(regular, repository.flowLastAccessedTab.first())
        } finally {
            db.close()
        }
    }

    @Test
    fun whenTabsAreRestoredFromNewTabPageThenPreviousRegularPageRemainsTheReturnTarget() = runTest {
        val db = createDatabase()
        val dao = db.tabsDao()
        val previous = tab("previous", CUTOFF.plusDays(1)).copy(title = "Previous")
        val inactive = tab("inactive", OLD).copy(title = "Inactive", position = 1)
        val newTab = TabEntity(tabId = "new-tab", position = 2, lastAccessTime = NOW)
        listOf(previous, inactive, newTab).forEach(dao::insertTab)
        dao.insertTabSelection(TabSelectionEntity(tabId = newTab.tabId))
        val repository = inactiveTabsRepository(dao)

        repository.moveToActiveTabs(listOf(inactive.tabId))

        assertEquals(previous, repository.getLastAccessedTab())
        assertEquals(previous, repository.flowLastAccessedTab.first())
        assertEquals(inactive.copy(lastAccessTime = NOW.minusSeconds(1)), dao.tab(inactive.tabId))
        db.close()
    }

    @Test
    fun whenAllPagesAreInactiveThenRestoreRetainsTheirOriginalVisitOrder() = runTest {
        val db = createDatabase()
        try {
            val dao = db.tabsDao()
            val older = tab("older", OLD).copy(title = "Older page")
            val newer = tab("newer", OLD.plusHours(1)).copy(title = "Newer page", position = 1)
            val newTab = TabEntity(tabId = "new-tab", position = 2, lastAccessTime = NOW)
            listOf(older, newer, newTab).forEach(dao::insertTab)
            dao.insertTabSelection(TabSelectionEntity(tabId = newTab.tabId))
            val repository = inactiveTabsRepository(dao)

            repository.moveToActiveTabs(listOf(older.tabId, newer.tabId))

            assertEquals(NOW.minusSeconds(1), dao.tab(older.tabId)?.lastAccessTime)
            assertEquals(NOW.minusSeconds(1), dao.tab(newer.tabId)?.lastAccessTime)
            assertEquals(newer, repository.getLastAccessedTab())
        } finally {
            db.close()
        }
    }

    @Test
    fun whenTabIsOpenedJustBeforeUnusedTabsAreMarkedThenItIsNotMarked() = runTest {
        withCurrentAndOtherTab(currentLastAccess = NOW) { dao ->
            dao.insertTab(TabEntity(tabId = "third", url = "https://third.com", position = 2, lastAccessTime = OLD))
            dao.insertTab(TabEntity(tabId = "fourth", url = "https://fourth.com", position = 3, lastAccessTime = OLD))
            val testee = inactiveTabsRepository(dao)

            testee.select("other")
            testee.updateTabLastAccess("third")
            val marked = testee.markInactiveTabsDeletable(listOf("other", "third", "fourth"))

            assertEquals(listOf("fourth"), marked)
            assertEquals(listOf("fourth"), dao.getDeletableTabIds())
        }
    }

    @Test
    fun whenThereIsNoCutoffByTheTimeTheQueuedCloseRunsThenTheTabIsKept() = runTest {
        val scheduler = TestScheduler()
        val previousScheduler = RxJavaPlugins.getSingleSchedulerHandler()
        val policy: InactiveTabsPolicy = mock()
        whenever(policy.inactiveCutoff()).thenReturn(CUTOFF)
        withCurrentAndOtherTab(currentLastAccess = NOW) { dao ->
            val testee = inactiveTabsRepository(dao, policy)
            RxJavaPlugins.setSingleSchedulerHandler { scheduler }
            try {
                val closed = async(start = CoroutineStart.UNDISPATCHED) { testee.markInactiveTabsDeletable(listOf("other")) }
                whenever(policy.inactiveCutoff()).thenReturn(null)
                scheduler.triggerActions()

                assertEquals(emptyList<String>(), closed.await())
                assertEquals(emptyList<String>(), dao.getDeletableTabIds())
            } finally {
                RxJavaPlugins.setSingleSchedulerHandler(previousScheduler)
            }
        }
    }

    @Test
    fun whenNoTabCanBeInactiveThenTabBeingLeftIsNotChanged() = runTest {
        assertEquals(OLD, lastAccessAfterLeaving(OLD, cutoff = null) { select("other") })
        assertEquals(OLD, lastAccessAfterLeaving(OLD, cutoff = null) { add("https://new.com") })
    }

    @Test
    fun whenInFireModeThenPolicyIsNotAskedAndTabBeingLeftIsNotChanged() = runTest {
        val policy: InactiveTabsPolicy = mock()
        withCurrentAndOtherTab(currentLastAccess = OLD) { dao ->
            val testee = inactiveTabsRepository(dao, policy, BrowserMode.FIRE)

            testee.select("other")
            testee.select("current")
            testee.add("https://new.com")

            assertEquals(OLD, dao.tab("current")?.lastAccessTime)
            assertEquals(OLD, dao.tab("other")?.lastAccessTime)
        }
        verifyNoInteractions(policy)
    }

    @Test
    fun whenSelectedTabIsSelectedAgainThenItIsNotChanged() = runTest {
        assertEquals(OLD, lastAccessAfterLeaving(OLD) { select("current") })
    }

    @Test
    fun whenLastAccessOfTabBeingLeftIsUnknownThenItStaysUnknown() = runTest {
        assertNull(lastAccessAfterLeaving(null) { select("other") })
    }

    @Test
    fun whenDefaultTabIsRequestedAndThereAreTabsThenNothingChanges() = runTest {
        withCurrentAndOtherTab(currentLastAccess = OLD) { dao ->
            val tabsBefore = dao.tabs()

            inactiveTabsRepository(dao).addDefaultTab()

            assertEquals(tabsBefore, dao.tabs())
            assertEquals("current", dao.selectedTab()?.tabId)
        }
    }

    @Test
    fun whenTabsAreSelectedFromDifferentCoroutinesThenLastRequestWins() = runTest {
        val scheduler = TestScheduler()
        val previousScheduler = RxJavaPlugins.getSingleSchedulerHandler()
        val firstCutoff = CompletableDeferred<LocalDateTime?>()
        val slowOnFirstRead = object : InactiveTabsPolicy {
            private var reads = 0
            override suspend fun inactiveCutoff(): LocalDateTime? = if (reads++ == 0) firstCutoff.await() else CUTOFF
        }
        withCurrentAndOtherTab(currentLastAccess = OLD) { dao ->
            dao.insertTab(TabEntity(tabId = "third", url = "https://third.com", position = 2, lastAccessTime = OLD))
            val testee = inactiveTabsRepository(dao, slowOnFirstRead)
            RxJavaPlugins.setSingleSchedulerHandler { scheduler }
            try {
                launch(start = CoroutineStart.UNDISPATCHED) { testee.select("other") }
                launch(start = CoroutineStart.UNDISPATCHED) { testee.select("third") }
                firstCutoff.complete(CUTOFF)
                testScheduler.runCurrent()
                scheduler.triggerActions()
            } finally {
                RxJavaPlugins.setSingleSchedulerHandler(previousScheduler)
            }

            assertEquals("third", dao.selectedTab()?.tabId)
        }
    }

    @Test
    fun whenSelectedTabIsRemovedAndUsualNextTabIsInactiveThenMostRecentlyUsedActiveTabIsSelected() = runTest {
        assertSelectedAfterRemoval(tabsWithInactiveUsualNextTabs) { "latest" }
    }

    @Test
    fun whenSelectedTabIsRemovedAndNoActiveTabWasUsedThenFirstActiveTabIsSelected() = runTest {
        val neverViewed = tab("neverViewed", NOW, viewed = false)
        val unknown = tab("unknown", lastAccessTime = null)

        assertSelectedAfterRemoval(listOf(tab("first", OLD), neverViewed, unknown, tab("parent", OLD), tab("last", OLD))) { "neverViewed" }
        assertSelectedAfterRemoval(listOf(tab("first", OLD), unknown, neverViewed, tab("parent", OLD), tab("last", OLD))) { "unknown" }
    }

    @Test
    fun whenSelectedTabIsRemovedAndOnlyInactiveTabsAreLeftThenNewBlankTabIsSelected() = runTest {
        val inactiveTabs = listOf(tab("first", OLD), tab("parent", OLD), tab("last", OLD))

        TabRemoval.entries.forEach { removal ->
            withTabToRemove(inactiveTabs) { dao ->
                val tabsBefore = dao.tabs().filterNot { it.tabId == "removed" }

                removal.remove(inactiveTabsRepository(dao))

                val tabsAfter = dao.tabs()
                assertEquals("$removal", tabsBefore, tabsAfter.dropLast(1))
                val newTab = tabsAfter.last()
                assertEquals("$removal", newTab, dao.selectedTab())
                assertNull("$removal", newTab.url)
                assertTrue("$removal", newTab.position > tabsBefore.last().position)
            }
        }
    }

    @Test
    fun whenSelectedTabIsRemovedAndOnlyAnOldBlankTabIsActiveThenItIsSelected() = runTest {
        val blank = tab("blank", OLD).copy(url = null)

        assertSelectedAfterRemoval(listOf(tab("first", OLD), blank, tab("parent", OLD), tab("last", OLD))) { "blank" }
    }

    @Test
    fun whenSelectedTabIsRemovedAndUsualNextTabIsAnOldAboutBlankTabThenActiveTabIsSelected() = runTest {
        fun aboutBlank(tabId: String) = tab(tabId, OLD).copy(url = "", title = "about:blank")

        assertSelectedAfterRemoval(listOf(aboutBlank("first"), tab("active", NOW), aboutBlank("parent"), aboutBlank("last"))) { "active" }
    }

    @Test
    fun whenSelectedTabIsRemovedAndNoTabCanBeInactiveThenUsualNextTabIsSelected() = runTest {
        assertSelectedAfterRemoval(tabsWithInactiveUsualNextTabs, FakeInactiveTabsPolicy(cutoff = null)) { it.usualNextTabId }
    }

    @Test
    fun whenSelectedTabIsRemovedAndUsualNextTabIsActiveThenItIsSelectedEvenIfAnotherWasUsedLater() = runTest {
        val tabs = listOf(tab("first", CUTOFF), tab("latest", NOW), tab("parent", CUTOFF), tab("last", CUTOFF))

        assertSelectedAfterRemoval(tabs) { it.usualNextTabId }
    }

    @Test
    fun whenSelectedTabIsRemovedInFireModeThenUsualNextTabIsSelectedAndPolicyIsNotAsked() = runTest {
        val policy: InactiveTabsPolicy = mock()

        assertSelectedAfterRemoval(tabsWithInactiveUsualNextTabs, policy, BrowserMode.FIRE) { it.usualNextTabId }

        verifyNoInteractions(policy)
    }

    @Test
    fun whenRemovedTabHadAnInactiveParentThenParentIdIsStillEmitted() = runTest {
        withTabToRemove(tabsWithInactiveUsualNextTabs) { dao ->
            val testee = inactiveTabsRepository(dao)
            val closedChildParentIds = mutableListOf<String>()
            val job = launch(start = CoroutineStart.UNDISPATCHED) { testee.childClosedTabs.collect { closedChildParentIds.add(it) } }

            testee.deleteTabAndSelectSource("removed")
            testScheduler.advanceUntilIdle()
            job.cancel()

            assertEquals(listOf("parent"), closedChildParentIds)
            assertEquals("latest", dao.selectedTab()?.tabId)
        }
    }

    @Test
    fun whenRemovedTabWasNotSelectedThenParentIsSelectedOnlyIfActive() = runTest {
        assertEquals("current", selectedAfterRemovingUnselectedChild(parentLastAccess = OLD))
        assertEquals("parent", selectedAfterRemovingUnselectedChild(parentLastAccess = CUTOFF))
    }

    @Test
    fun whenLastVisibleTabIsClosedAndDefaultTabIsRequestedThenBlankTabOpensAndClosedTabCanBeRestored() = runTest {
        withTabToRemove(onlyInactiveTabs) { dao ->
            val testee = inactiveTabsRepository(dao)
            val inactiveTabs = dao.tabs().filterNot { it.tabId == "removed" }
            testee.markDeletable(listOf("removed"))

            testee.addDefaultTab()

            val newTab = dao.selectedTab()!!
            assertNull(newTab.url)
            assertEquals(inactiveTabs + newTab, dao.tabs())

            testee.undoDeletable(listOf("removed"), moveActiveTabToEnd = true)

            assertEquals(inactiveTabs.map { it.tabId } + "removed" + newTab.tabId, dao.tabs().map { it.tabId })
            assertEquals(newTab.tabId, dao.selectedTab()?.tabId)
        }
    }

    @Test
    fun whenClosedTabIsPurgedAfterDefaultTabOpenedThenDefaultTabStaysSelectedAndNoOtherIsAdded() = runTest {
        withTabToRemove(onlyInactiveTabs) { dao ->
            val testee = inactiveTabsRepository(dao)
            testee.markDeletable(listOf("removed"))
            val newTabId = testee.addDefaultTab()

            testee.purgeDeletableTabs()

            assertEquals(newTabId, dao.selectedTab()?.tabId)
            assertEquals(onlyInactiveTabs.map { it.tabId } + newTabId, dao.tabs().map { it.tabId })
            assertNull(dao.tab("removed"))
        }
    }

    @Test
    fun whenDefaultTabIsRequestedTwiceThenOnlyOneIsAdded() = runTest {
        withTabToRemove(onlyInactiveTabs) { dao ->
            val testee = inactiveTabsRepository(dao)
            testee.markDeletable(listOf("removed"))

            val newTabId = testee.addDefaultTab()
            testee.addDefaultTab()

            assertEquals(onlyInactiveTabs.map { it.tabId } + newTabId, dao.tabs().map { it.tabId })
            assertEquals(newTabId, dao.selectedTab()?.tabId)
        }
    }

    @Test
    fun whenNoTabCanBeInactiveAndOnlyOldTabsAreLeftThenDefaultTabIsNotAdded() = runTest {
        assertDefaultTabNotAddedWithOnlyOldTabs(FakeInactiveTabsPolicy(cutoff = null))
    }

    @Test
    fun whenInFireModeAndOnlyOldTabsAreLeftThenDefaultTabIsNotAddedAndPolicyIsNotAsked() = runTest {
        val policy: InactiveTabsPolicy = mock()

        assertDefaultTabNotAddedWithOnlyOldTabs(policy, BrowserMode.FIRE)

        verifyNoInteractions(policy)
    }

    private suspend fun assertDefaultTabNotAddedWithOnlyOldTabs(
        policy: InactiveTabsPolicy,
        browserMode: BrowserMode = BrowserMode.REGULAR,
    ) = withTabToRemove(onlyInactiveTabs) { dao ->
        val testee = inactiveTabsRepository(dao, policy, browserMode)
        testee.markDeletable(listOf("removed"))
        val tabsBefore = dao.tabs()

        testee.addDefaultTab()

        assertEquals(tabsBefore, dao.tabs())
        assertEquals("removed", dao.selectedTab()?.tabId)
    }

    private val onlyInactiveTabs = listOf(tab("first", OLD), tab("parent", OLD), tab("last", OLD))

    private val tabsWithInactiveUsualNextTabs = listOf(
        tab("first", OLD),
        tab("neverViewed", NOW, viewed = false),
        tab("unknown", lastAccessTime = null),
        tab("earlier", NOW.minusDays(2)),
        tab("latest", NOW.minusHours(1)),
        tab("parent", OLD),
        tab("later", NOW.minusDays(1)),
        tab("last", OLD),
    )

    private enum class TabRemoval(val usualNextTabId: String, val remove: suspend TabDataRepository.() -> Unit) {
        DELETE("first", { delete(getTab("removed")!!) }),
        DELETE_AND_SELECT_SOURCE("parent", { deleteTabAndSelectSource("removed") }),
        DELETE_TABS("first", { deleteTabs(listOf("removed")) }),
        PURGE(
            "last",
            {
                markDeletable(listOf("removed"))
                purgeDeletableTabs()
            },
        ),
    }

    private suspend fun assertSelectedAfterRemoval(
        tabs: List<TabEntity>,
        policy: InactiveTabsPolicy = FakeInactiveTabsPolicy(CUTOFF),
        browserMode: BrowserMode = BrowserMode.REGULAR,
        expectedTabId: (TabRemoval) -> String,
    ) {
        val selected = TabRemoval.entries.associateWith { removal ->
            withTabToRemove(tabs) { dao ->
                removal.remove(inactiveTabsRepository(dao, policy, browserMode))
                assertEquals("$removal", tabs.map { it.tabId }, dao.tabs().map { it.tabId })
                dao.selectedTab()?.tabId
            }
        }
        assertEquals(TabRemoval.entries.associateWith(expectedTabId), selected)
    }

    private suspend fun selectedAfterRemovingUnselectedChild(parentLastAccess: LocalDateTime): String? {
        val tabs = listOf(tab("latest", NOW), tab("current", OLD), tab("parent", parentLastAccess))
        return withTabToRemove(tabs, selectedTabId = "current") { dao ->
            inactiveTabsRepository(dao).deleteTabAndSelectSource("removed")
            dao.selectedTab()?.tabId
        }
    }

    private suspend fun <T> withTabToRemove(
        otherTabs: List<TabEntity>,
        selectedTabId: String = "removed",
        block: suspend (TabsDao) -> T,
    ): T {
        val db = createDatabase()
        val dao = db.tabsDao()
        otherTabs.forEachIndexed { index, tab -> dao.insertTab(tab.copy(position = index)) }
        dao.insertTab(tab("removed", NOW).copy(position = otherTabs.size, sourceTabId = "parent"))
        dao.insertTabSelection(TabSelectionEntity(tabId = selectedTabId))
        return block(dao).also { db.close() }
    }

    private fun tab(tabId: String, lastAccessTime: LocalDateTime?, viewed: Boolean = true) =
        TabEntity(tabId = tabId, url = "https://$tabId.com", viewed = viewed, lastAccessTime = lastAccessTime)

    private suspend fun lastAccessAfterLeaving(
        lastAccessTime: LocalDateTime?,
        cutoff: LocalDateTime? = CUTOFF,
        leave: suspend TabDataRepository.() -> Unit,
    ): LocalDateTime? = withCurrentAndOtherTab(lastAccessTime) { dao ->
        inactiveTabsRepository(dao, FakeInactiveTabsPolicy(cutoff)).leave()
        dao.tab("current")?.lastAccessTime
    }

    private suspend fun <T> withCurrentAndOtherTab(
        currentLastAccess: LocalDateTime?,
        block: suspend (TabsDao) -> T,
    ): T {
        val db = createDatabase()
        val dao = db.tabsDao()
        dao.insertTab(TabEntity(tabId = "current", url = "https://current.com", position = 0, lastAccessTime = currentLastAccess))
        dao.insertTab(TabEntity(tabId = "other", url = "https://other.com", position = 1, lastAccessTime = OLD))
        dao.insertTabSelection(TabSelectionEntity(tabId = "current"))
        return block(dao).also { db.close() }
    }

    private suspend fun assertRestorePreservesFireTarget(
        previousRegularVisit: LocalDateTime,
        fireVisit: LocalDateTime,
        failCleanup: Boolean = false,
    ) {
        val regularDatabase = createDatabase()
        val fireDatabase = createDatabase()
        try {
            val regularDao = regularDatabase.tabsDao()
            val previous = tab("previous", previousRegularVisit).copy(title = "Previous")
            val inactive = tab("inactive", OLD).copy(title = "Inactive", position = 1)
            val newTab = TabEntity(tabId = "new-tab", position = 2, lastAccessTime = NOW)
            listOf(previous, inactive, newTab).forEach(regularDao::insertTab)
            regularDao.insertTabSelection(TabSelectionEntity(tabId = newTab.tabId))

            val fireDao = fireDatabase.tabsDao()
            val firePage = tab("fire", fireVisit).copy(title = "Fire page")
            fireDao.insertTab(firePage)
            val savedVisits = InMemoryRestoredTabVisitStore()
            val regular = inactiveTabsRepository(regularDao, restoredTabVisitStore = savedVisits)
            val fire = inactiveTabsRepository(fireDao, browserMode = BrowserMode.FIRE)

            suspend fun mostRecentlyVisitedPage(repository: TabDataRepository): TabEntity? {
                val eligibleRegular = repository.getLastAccessedTab()?.takeUnless { it.lastAccessTime?.isBefore(CUTOFF) == true }
                return listOfNotNull(eligibleRegular, fire.getLastAccessedTab())
                    .maxByOrNull { requireNotNull(it.lastAccessTime) }
            }

            assertEquals(firePage, mostRecentlyVisitedPage(regular))

            regular.moveToActiveTabs(listOf(inactive.tabId))

            assertTrue(inactive.tabId !in regularDao.getTabIdsLastUsedBefore(CUTOFF))
            assertEquals(newTab.tabId, regular.getSelectedTab()?.tabId)
            val recreated = inactiveTabsRepository(regularDao, restoredTabVisitStore = savedVisits)
            assertEquals(firePage, mostRecentlyVisitedPage(recreated))

            savedVisits.failUpdates = failCleanup
            recreated.updateTabLastAccess(inactive.tabId)

            assertEquals(inactive.tabId, mostRecentlyVisitedPage(recreated)?.tabId)
        } finally {
            regularDatabase.close()
            fireDatabase.close()
        }
    }

    private class InMemoryRestoredTabVisitStore : RestoredTabVisitStore {
        private var visits = emptyMap<String, RestoredTabVisit>()
        var failReads = false
        var failUpdates = false

        override suspend fun visits(): Map<String, RestoredTabVisit> {
            if (failReads) throw IOException("Visit store is unavailable")
            return visits
        }

        override suspend fun update(transform: (Map<String, RestoredTabVisit>) -> Map<String, RestoredTabVisit>) {
            if (failUpdates) throw IOException("Visit store is unavailable")
            visits = transform(visits)
        }
    }

    private fun inactiveTabsRepository(
        dao: TabsDao,
        inactiveTabsPolicy: InactiveTabsPolicy = FakeInactiveTabsPolicy(CUTOFF),
        browserMode: BrowserMode = BrowserMode.REGULAR,
        restoredTabVisitStore: RestoredTabVisitStore = InMemoryRestoredTabVisitStore(),
    ) = tabDataRepository(
        dao = dao,
        timeProvider = FakeTimeProvider().apply { currentTime = NOW.toInstant(ZoneOffset.UTC) },
        browserMode = browserMode,
        inactiveTabsPolicy = inactiveTabsPolicy,
        restoredTabVisitStore = restoredTabVisitStore,
    )

    private fun tabDataRepository(
        dao: TabsDao = mockDatabase(),
        entityLookup: EntityLookup = mock(),
        allowListRepository: UserAllowListRepository = mock(),
        bypassedSSLCertificatesRepository: BypassedSSLCertificatesRepository = mock(),
        contentBlocking: ContentBlocking = mock(),
        webViewPreviewPersister: WebViewPreviewPersister = mock(),
        faviconManager: FaviconManager = mock(),
        tabSwitcherDataStore: TabSwitcherDataStore = mock(),
        duckDuckGoUrlDetector: DuckDuckGoUrlDetector = mock(),
        timeProvider: CurrentTimeProvider = FakeTimeProvider(),
        contextualDataStore: DuckChatContextualDataStore = mockDuckChatContextualDataStore,
        tabVisitedSitesRepository: TabVisitedSitesRepository = mockTabVisitedSitesRepository,
        nativeInputStatePublisher: NativeInputStatePublisher = mockNativeInputStatePublisher,
        duckAiTabSessionRepository: DuckAiTabSessionRepository = mock(),
        pageTitleFetcher: PageTitleFetcher = mock(),
        browserMode: BrowserMode = BrowserMode.REGULAR,
        appCoroutineScope: CoroutineScope = coroutinesTestRule.testScope,
        inactiveTabsPolicy: InactiveTabsPolicy = FakeInactiveTabsPolicy(cutoff = null),
        restoredTabVisitStore: RestoredTabVisitStore = InMemoryRestoredTabVisitStore(),
    ): TabDataRepository {
        return TabDataRepository(
            dao,
            SiteFactoryImpl(
                entityLookup,
                contentBlocking,
                allowListRepository,
                bypassedSSLCertificatesRepository,
                coroutinesTestRule.testScope,
                coroutinesTestRule.testDispatcherProvider,
                duckDuckGoUrlDetector,
                mockDuckPlayer,
                mockStandardizedLeadingIconToggle,
            ),
            webViewPreviewPersister,
            faviconManager,
            tabSwitcherDataStore,
            timeProvider,
            appCoroutineScope,
            coroutinesTestRule.testDispatcherProvider,
            mockAdClickManager,
            mockWebViewSessionStorage,
            tabManagerFeatureFlags,
            contextualDataStore,
            tabVisitedSitesRepository,
            nativeInputStatePublisher,
            duckAiTabSessionRepository,
            pageTitleFetcher,
            pageContextJSHelper,
            browserMode,
            inactiveTabsPolicy,
            restoredTabVisitStore,
        )
    }

    private fun createDatabase(): AppDatabase {
        return Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    private fun mockDatabase(): TabsDao {
        whenever(mockDao.flowDeletableTabs())
            .thenReturn(daoDeletableTabs.consumeAsFlow())
        whenever(mockDao.liveTabs())
            .thenReturn(MutableLiveData())
        whenever(mockDao.liveSelectedTab())
            .thenReturn(MutableLiveData())

        return mockDao
    }

    private suspend fun verifyDeletedTabCleanup(tabId: String) {
        verify(mockWebViewSessionStorage).deleteSession(tabId)
        verify(mockAdClickManager).clearTabId(tabId)
        verify(mockWebViewPreviewPersister).deletePreviewsForTab(tabId, null)
        verify(mockFaviconManager).deleteOldTempFavicon(tabId, null)
        verify(mockDuckChatContextualDataStore).clearTabState(listOf(tabId))
        verify(mockTabVisitedSitesRepository).clearTab(tabId)
        verify(mockNativeInputStatePublisher).clearTab(tabId)
        verify(pageContextJSHelper).clearTab(tabId)
    }

    private suspend fun verifyNoDeletedTabCleanup(tabId: String) {
        verify(mockWebViewSessionStorage, never()).deleteSession(tabId)
        verify(mockAdClickManager, never()).clearTabId(tabId)
        verify(mockWebViewPreviewPersister, never()).deletePreviewsForTab(tabId, null)
        verify(mockFaviconManager, never()).deleteOldTempFavicon(tabId, null)
        verify(mockDuckChatContextualDataStore, never()).clearTabState(listOf(tabId))
        verify(mockTabVisitedSitesRepository, never()).clearTab(tabId)
        verify(mockNativeInputStatePublisher, never()).clearTab(tabId)
        verify(pageContextJSHelper, never()).clearTab(tabId)
    }

    private suspend fun verifyNoGlobalSharedStoreClears() {
        verify(mockWebViewPreviewPersister, never()).deleteAll()
        verify(mockFaviconManager, never()).deleteAllTemp()
        verify(mockAdClickManager, never()).clearAll()
        verify(mockDuckChatContextualDataStore, never()).clearAll()
        verify(mockTabVisitedSitesRepository, never()).clearAll()
        verify(mockNativeInputStatePublisher, never()).clearAll()
        verify(pageContextJSHelper, never()).clearAll()
    }

    private fun now(): LocalDateTime {
        return FakeTimeProvider().localDateTimeNow()
    }

    companion object {
        const val TAB_ID = "abcd"
        val NOW: LocalDateTime = LocalDateTime.of(2026, 6, 30, 12, 0)
        val CUTOFF: LocalDateTime = LocalDateTime.of(2026, 6, 9, 12, 0)
        val OLD: LocalDateTime = LocalDateTime.of(2026, 1, 1, 12, 0)
    }

    private class FakeInactiveTabsPolicy(private val cutoff: LocalDateTime?) : InactiveTabsPolicy {
        override suspend fun inactiveCutoff(): LocalDateTime? = cutoff
    }

    private class FakeTimeProvider : CurrentTimeProvider {
        var currentTime: Instant = Instant.parse("2024-10-16T00:00:00.00Z")

        override fun currentTimeMillis(): Long = currentTime.toEpochMilli()
        override fun elapsedRealtime(): Long = throw UnsupportedOperationException()
        override fun localDateTimeNow(): LocalDateTime = currentTime.atZone(ZoneOffset.UTC).toLocalDateTime()
    }
}
