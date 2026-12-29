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

import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.savedsites.api.SavedSitesRepository
import com.duckduckgo.savedsites.api.models.SavedSite.Bookmark
import com.duckduckgo.savedsites.api.models.SavedSites
import com.duckduckgo.savedsites.api.models.SavedSitesNames.BOOKMARKS_ROOT
import com.duckduckgo.savedsites.impl.bookmarks.BookmarksAdapter.BookmarkItem
import com.duckduckgo.savedsites.impl.bookmarks.BookmarksAdapter.BookmarksItemTypes
import com.duckduckgo.savedsites.impl.bookmarks.BookmarksAdapter.EmptyHint
import com.duckduckgo.savedsites.impl.bookmarks.BookmarksAdapter.EmptySearchHint
import com.duckduckgo.savedsites.impl.store.BookmarksDataStore
import com.duckduckgo.savedsites.impl.store.SortingMode.MANUAL
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentMatchers.anyString
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class BookmarksQueryListenerTest {

    @get:Rule
    val instantTaskExecutorRule = InstantTaskExecutorRule()

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val lifecycleOwner = object : LifecycleOwner {
        override val lifecycle = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
    }
    private val alpha = bookmark("Alpha")
    private val bravo = bookmark("Bravo")

    private val savedSitesRepository: SavedSitesRepository = mock()
    private val bookmarksDataStore: BookmarksDataStore = mock()

    private lateinit var viewModel: BookmarksViewModel
    private lateinit var adapter: BookmarksAdapter
    private lateinit var testee: BookmarksQueryListener

    @Before
    fun before() {
        whenever(bookmarksDataStore.getSortingMode()).thenReturn(MANUAL)
        viewModel = BookmarksViewModel(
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
        adapter = BookmarksAdapter(
            viewModel,
            lifecycleOwner,
            coroutineRule.testDispatcherProvider,
            mock(),
            onBookmarkClick = {},
            onBookmarkOverflowClick = { _, _ -> },
            onLongClick = {},
            onBookmarkFolderClick = { _, _ -> },
            onBookmarkFolderOverflowClick = { _, _ -> },
        )
        testee = BookmarksQueryListener(viewModel, adapter, coroutineRule.testDispatcherProvider, ::showItems)
    }

    @Test
    fun whenBlankQueryAndNotInSearchModeThenEmptyStateIsKept() = runTest {
        showScreenWith()

        testee.onQueryTextChange("")
        advanceUntilIdle()

        assertEquals(listOf(EmptyHint), adapter.bookmarkItems)
    }

    @Test
    fun whenSearchIsClosedThenFullListIsShownAndQueryIsCleared() = runTest {
        showScreenWith(alpha, bravo)
        adapter.isInSearchMode = true
        testee.onQueryTextChange("alpha")
        advanceUntilIdle()

        testee.onQueryTextChange("")
        adapter.isInSearchMode = false
        advanceUntilIdle()

        assertEquals(listOf(BookmarkItem(alpha), BookmarkItem(bravo)), adapter.bookmarkItems)
        assertEquals("", viewModel.viewState.value?.searchQuery)
    }

    @Test
    fun whenInSearchModeAndQueryMatchesThenMatchesAreShown() = runTest {
        showScreenWith(alpha, bravo)
        adapter.isInSearchMode = true

        testee.onQueryTextChange("alpha")
        advanceUntilIdle()

        assertEquals(listOf(BookmarkItem(alpha)), adapter.bookmarkItems)
    }

    @Test
    fun whenInSearchModeAndNothingMatchesThenNoResultsHintIsShown() = runTest {
        showScreenWith(alpha, bravo)
        adapter.isInSearchMode = true

        testee.onQueryTextChange("zulu")
        advanceUntilIdle()

        assertEquals(listOf(EmptySearchHint), adapter.bookmarkItems)
    }

    @Test
    fun whenBookmarksAreNotLoadedThenNoResultsHintIsNotShown() = runTest {
        adapter.isInSearchMode = true

        testee.onQueryTextChange("alpha")
        advanceUntilIdle()

        assertEquals(emptyList<BookmarksItemTypes>(), adapter.bookmarkItems)
    }

    private fun TestScope.showScreenWith(vararg bookmarks: Bookmark) {
        whenever(savedSitesRepository.getSavedSites(anyString())).thenReturn(MutableStateFlow(SavedSites(emptyList(), bookmarks.toList())))
        viewModel.fetchBookmarksAndFolders(BOOKMARKS_ROOT)
        showItems(bookmarks.map { BookmarkItem(it) })
        advanceUntilIdle()
    }

    private fun showItems(items: List<BookmarksItemTypes>) {
        adapter.setItems(items, showEmptyHint = true, showEmptySearchHint = false, detectMoves = true)
    }

    private fun bookmark(title: String) = Bookmark(
        id = title,
        title = title,
        url = "https://${title.lowercase()}.example.com",
        parentId = BOOKMARKS_ROOT,
        lastModified = "timestamp",
        isFavorite = false,
    )
}
