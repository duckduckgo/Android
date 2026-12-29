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

package com.duckduckgo.app.dev.settings.tabs

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.duckduckgo.app.global.db.AppDatabase
import com.duckduckgo.app.tabs.model.TabDataRepository
import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.utils.CurrentTimeProvider
import com.duckduckgo.savedsites.api.SavedSitesRepository
import kotlinx.coroutines.flow.emptyFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import java.time.LocalDateTime

@RunWith(AndroidJUnit4::class)
class DevTabsViewModelTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val regularDatabase = inMemoryDatabase()
    private val fireDatabase = inMemoryDatabase()
    private val now = LocalDateTime.of(2026, 6, 30, 12, 0)

    @After
    fun tearDown() {
        regularDatabase.close()
        fireDatabase.close()
    }

    @Test
    fun whenAllTabsAgedThenRegularAndFireTabsWereLastUsedThatManyDaysEarlier() {
        regularDatabase.tabsDao().insertTab(TabEntity("used", lastAccessTime = now.minusDays(2), position = 0))
        regularDatabase.tabsDao().insertTab(TabEntity("unknown", lastAccessTime = null, position = 1))
        fireDatabase.tabsDao().insertTab(TabEntity("fire", lastAccessTime = now.minusDays(1), position = 0))

        createTestee().ageAllTabs(days = 30)

        assertEquals(now.minusDays(32), regularDatabase.tabsDao().tab("used")?.lastAccessTime)
        assertEquals(now.minusDays(30), regularDatabase.tabsDao().tab("unknown")?.lastAccessTime)
        assertEquals(now.minusDays(31), fireDatabase.tabsDao().tab("fire")?.lastAccessTime)
    }

    private fun createTestee(): DevTabsViewModel {
        val repository: TabDataRepository = mock { on { flowTabs } doReturn emptyFlow() }
        val savedSites: SavedSitesRepository = mock {
            on { getBookmarks() } doReturn emptyFlow()
            on { getFavorites() } doReturn emptyFlow()
        }
        return DevTabsViewModel(
            dispatcher = coroutineRule.testDispatcherProvider,
            tabDataRepository = repository,
            fireTabDataRepository = repository,
            savedSitesRepository = savedSites,
            tabsDao = regularDatabase.tabsDao(),
            fireTabsDao = fireDatabase.tabsDao(),
            timeProvider = mock<CurrentTimeProvider> { on { localDateTimeNow() } doReturn now },
        )
    }

    private fun inMemoryDatabase() = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext,
        AppDatabase::class.java,
    ).allowMainThreadQueries().build()
}
