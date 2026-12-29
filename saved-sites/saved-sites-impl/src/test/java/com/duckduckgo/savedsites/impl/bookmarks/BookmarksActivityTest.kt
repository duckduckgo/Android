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

package com.duckduckgo.savedsites.impl.bookmarks

import android.app.Application
import android.os.Bundle
import android.os.Looper
import android.view.View
import androidx.activity.result.contract.ActivityResultContract
import androidx.appcompat.widget.Toolbar
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.autofill.api.ImportFromGoogleLauncher
import com.duckduckgo.autofill.api.ImportFromGoogleLauncher.BookmarksImportRequest
import com.duckduckgo.autofill.api.ImportFromGoogleLauncher.ImportFromGoogleResult
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.ui.DuckDuckGoTheme
import com.duckduckgo.common.ui.store.AppBrandDesignUpdateToggles
import com.duckduckgo.common.ui.store.ThemingDataStore
import com.duckduckgo.common.ui.view.SearchBarView
import com.duckduckgo.common.utils.edgetoedge.EdgeToEdgeHandler
import com.duckduckgo.common.utils.plugins.PluginPoint
import com.duckduckgo.di.android.AndroidInjector
import com.duckduckgo.di.android.HasInjector
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle.State
import com.duckduckgo.saved.sites.impl.R
import com.duckduckgo.savedsites.api.SavedSitesRepository
import com.duckduckgo.savedsites.api.models.SavedSite.Bookmark
import com.duckduckgo.savedsites.api.models.SavedSites
import com.duckduckgo.savedsites.api.models.SavedSitesNames.BOOKMARKS_ROOT
import com.duckduckgo.savedsites.api.promotion.BookmarksScreenPromotionPlugin
import com.duckduckgo.savedsites.impl.BookmarksSortingFeature
import com.duckduckgo.savedsites.impl.bookmarks.BookmarksAdapter.BookmarkItem
import com.duckduckgo.savedsites.impl.bookmarks.BookmarksAdapter.EmptyHint
import com.duckduckgo.savedsites.impl.store.BookmarksDataStore
import com.duckduckgo.savedsites.impl.store.SortingMode.MANUAL
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.advanceUntilIdle
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentMatchers.anyString
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = BookmarksActivityTest.TestApplication::class)
class BookmarksActivityTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val alpha = bookmark("Alpha", BOOKMARKS_ROOT)
    private val nestedAlpha = bookmark("Alpha nested", "folder")
    private val others = List(5) { bookmark("Other $it", BOOKMARKS_ROOT) }

    private var bookmarks = listOf(alpha, nestedAlpha) + others
    private val savedSites = MutableSharedFlow<SavedSites>(replay = 1)
    private val savedSitesRepository: SavedSitesRepository = mock {
        on { getSavedSites(anyString()) } doReturn savedSites
        on { getBookmarksTree() } doAnswer { bookmarks }
    }
    private val bookmarksDataStore: BookmarksDataStore = mock { on { getSortingMode() } doReturn MANUAL }
    private val sortingFeature = FakeFeatureToggleFactory.create(BookmarksSortingFeature::class.java)
    private lateinit var controller: ActivityController<BookmarksActivity>

    @Before
    fun before() {
        ApplicationProvider.getApplicationContext<TestApplication>().injectActivity = ::inject
        sortingFeature.self().setRawStoredState(State(enable = true))
        emitSavedSites()
    }

    @After
    fun after() {
        controller.close()
    }

    @Test
    fun whenRecreatedWithoutSearchThenEmptyStateIsKept() {
        bookmarks = emptyList()
        emitSavedSites()
        launch()

        controller.recreate()
        waitForIdle()

        assertEquals(listOf(EmptyHint), items())
    }

    @Test
    fun whenRecreatedDuringSearchThenSearchIsKeptUntilItIsClosed() {
        launch()
        search("alpha")

        controller.recreate()
        waitForIdle()

        assertSearchShows(alpha, nestedAlpha)

        closeSearch()

        assertEquals(rootItems(), items())
    }

    @Test
    fun whenProcessDiesDuringSearchThenSearchIsKeptUntilItIsClosed() {
        launch()
        search("alpha")

        restoreInNewProcess()

        assertSearchShows(alpha, nestedAlpha)

        closeSearch()

        assertEquals(rootItems(), items())
    }

    @Test
    fun whenSortingIsDisabledAndProcessDiesDuringSearchThenSearchIsKept() {
        sortingFeature.self().setRawStoredState(State(enable = false))
        launch()
        controller.get().findViewById<Toolbar>(R.id.toolbar).menu.performIdentifierAction(R.id.action_search, 0)
        searchBar().query = "alpha"
        waitForIdle()

        restoreInNewProcess()

        assertSearchShows(alpha, nestedAlpha)
    }

    @Test
    fun whenBookmarkIsDeletedDuringSearchThenOtherMatchesAreKept() {
        launch()
        search("alpha")

        delete(alpha)

        assertSearchShows(nestedAlpha)
    }

    @Test
    fun whenBookmarkIsDeletedDuringRestoredSearchThenItLeavesTheResults() {
        launch()
        search("alpha")
        restoreInNewProcess()

        delete(nestedAlpha)

        assertSearchShows(alpha)
    }

    private fun launch(savedState: Bundle? = null) {
        controller = Robolectric.buildActivity(BookmarksActivity::class.java)
        if (savedState == null) controller.setup() else controller.setup(savedState)
        waitForIdle()
    }

    private fun restoreInNewProcess() {
        val savedState = Bundle()
        controller.pause().stop().saveInstanceState(savedState).destroy()
        launch(savedState)
    }

    private fun search(query: String) {
        controller.get().findViewById<View>(R.id.searchMenu).performClick()
        searchBar().query = query
        waitForIdle()
    }

    private fun closeSearch() {
        controller.get().onBackPressed()
        waitForIdle()
    }

    private fun delete(bookmark: Bookmark) {
        bookmarks = bookmarks - bookmark
        emitSavedSites()
        waitForIdle()
    }

    private fun assertSearchShows(vararg expected: Bookmark) {
        assertEquals("alpha", searchBar().query)
        assertEquals(View.VISIBLE, searchBar().visibility)
        assertEquals(expected.map { BookmarkItem(it) }, items())
    }

    private fun searchBar(): SearchBarView =
        controller.get().findViewById(if (sortingFeature.self().isEnabled()) R.id.searchBarSorting else R.id.searchBar)

    private fun items() = (controller.get().findViewById<RecyclerView>(R.id.recycler).adapter as BookmarksAdapter).bookmarkItems.toList()

    private fun rootItems() = bookmarks.filter { it.parentId == BOOKMARKS_ROOT }.map { BookmarkItem(it) }

    private fun emitSavedSites() {
        savedSites.tryEmit(SavedSites(emptyList(), bookmarks.filter { it.parentId == BOOKMARKS_ROOT }))
    }

    private fun waitForIdle() {
        repeat(3) {
            shadowOf(Looper.getMainLooper()).idle()
            coroutineRule.testScope.advanceUntilIdle()
        }
    }

    private fun inject(activity: BookmarksActivity) = with(activity) {
        viewModelFactory = object : ViewModelProvider.NewInstanceFactory() {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = createViewModel() as T
        }
        themingDataStore = mock<ThemingDataStore> { on { theme } doReturn DuckDuckGoTheme.LIGHT }
        appBrandDesignUpdateToggles = FakeFeatureToggleFactory.create(AppBrandDesignUpdateToggles::class.java)
        injectorFactoryMap = emptyMap()
        faviconManager = mock()
        globalActivityStarter = mock()
        browserNav = mock()
        screenPromotionPlugins = object : PluginPoint<BookmarksScreenPromotionPlugin> {
            override fun getPlugins() = emptyList<BookmarksScreenPromotionPlugin>()
        }
        dispatchers = coroutineRule.testDispatcherProvider
        bookmarksSortingFeature = sortingFeature
        importFromGoogleLauncher = mock<ImportFromGoogleLauncher> {
            on { bookmarksImportContract() } doReturn mock<ActivityResultContract<BookmarksImportRequest, ImportFromGoogleResult>>()
        }
        edgeToEdgeHandler = EdgeToEdgeHandler()
        incognitoKeyboard = mock()
        browserMode = BrowserMode.REGULAR
    }

    private fun createViewModel() = BookmarksViewModel(
        savedSitesRepository,
        mock(),
        mock(),
        mock(),
        mock(),
        mock(),
        bookmarksDataStore,
        coroutineRule.testDispatcherProvider,
        mock(),
        coroutineRule.testScope,
    )

    private fun bookmark(title: String, parentId: String) = Bookmark(
        id = title,
        title = title,
        url = "https://example.com/${title.hashCode()}",
        parentId = parentId,
        lastModified = "timestamp",
    )

    class TestApplication : Application(), HasInjector {
        lateinit var injectActivity: (BookmarksActivity) -> Unit

        override fun injectorFactoryFor(key: Class<*>) = object : AndroidInjector.Factory<BookmarksActivity, ActivityInjector> {
            override fun create(instance: BookmarksActivity) = ActivityInjector(injectActivity)
        }
    }

    class ActivityInjector(private val injectActivity: (BookmarksActivity) -> Unit) : AndroidInjector<BookmarksActivity> {
        override fun inject(instance: BookmarksActivity) = injectActivity(instance)
    }
}
