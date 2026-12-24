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

package com.duckduckgo.app.tabs.db

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.duckduckgo.app.global.db.AppDatabase
import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.app.tabs.store.TabSwitcherPrefsDataStore
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.test.InstantSchedulersRule
import com.duckduckgo.common.utils.CurrentTimeProvider
import kotlinx.coroutines.test.advanceUntilIdle
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import java.io.File
import java.time.LocalDateTime

@RunWith(AndroidJUnit4::class)
class TabLastAccessBackfillTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @get:Rule
    val schedulers = InstantSchedulersRule()

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val now = LocalDateTime.of(2026, 3, 20, 10, 0)
    private val fourteenDaysAgo = LocalDateTime.of(2026, 3, 6, 10, 0)
    private val timeProvider: CurrentTimeProvider = mock { on { localDateTimeNow() } doReturn now }

    private val preferences by lazy {
        PreferenceDataStoreFactory.create(
            scope = coroutineRule.testScope,
            produceFile = { File(temporaryFolder.root, "tab_switcher.preferences_pb") },
        )
    }

    private lateinit var database: AppDatabase
    private lateinit var tabsDao: TabsDao

    @Before
    fun before() {
        database = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        tabsDao = database.tabsDao()
    }

    @After
    fun after() {
        database.close()
    }

    @Test
    fun whenNeverViewedTabHasNoLastAccessThenItIsSetToNow() {
        tabsDao.insertTab(TabEntity(tabId = "neverViewed", viewed = false))

        startApp()

        assertEquals(now, lastAccessOf("neverViewed"))
    }

    @Test
    fun whenViewedTabHasNoLastAccessThenItIsSetToFourteenDaysAgo() {
        tabsDao.insertTab(TabEntity(tabId = "viewed", viewed = true))

        startApp()

        assertEquals(fourteenDaysAgo, lastAccessOf("viewed"))
    }

    @Test
    fun whenTabPendingUndoHasNoLastAccessThenItIsSet() {
        tabsDao.insertTab(TabEntity(tabId = "pendingUndo", viewed = true, deletable = true))

        startApp()

        assertEquals(fourteenDaysAgo, lastAccessOf("pendingUndo"))
    }

    @Test
    fun whenTabsAlreadyHaveLastAccessThenOnlyMissingOnesAreSet() {
        val existing = LocalDateTime.of(2025, 1, 2, 3, 4)
        tabsDao.insertTab(TabEntity(tabId = "viewed", viewed = true, lastAccessTime = existing))
        tabsDao.insertTab(TabEntity(tabId = "neverViewed", viewed = false, lastAccessTime = existing))
        tabsDao.insertTab(TabEntity(tabId = "missing", viewed = true))

        startApp()

        assertEquals(existing, lastAccessOf("viewed"))
        assertEquals(existing, lastAccessOf("neverViewed"))
        assertEquals(fourteenDaysAgo, lastAccessOf("missing"))
    }

    @Test
    fun whenAlreadyDoneOnPreviousStartThenLaterTabsAreNotChanged() {
        tabsDao.insertTab(TabEntity(tabId = "first", viewed = true))
        startApp()
        assertEquals(fourteenDaysAgo, lastAccessOf("first"))
        tabsDao.insertTab(TabEntity(tabId = "later", viewed = true))

        startApp()

        assertNull(lastAccessOf("later"))
    }

    @Test
    fun whenUpdateFailsThenItIsRetriedOnNextStart() {
        tabsDao.insertTab(TabEntity(tabId = "viewed", viewed = true))
        val sqlite = database.openHelper.writableDatabase
        sqlite.execSQL("CREATE TRIGGER fail_updates BEFORE UPDATE ON tabs BEGIN SELECT RAISE(ABORT, 'update failed'); END")
        startApp()
        assertNull(lastAccessOf("viewed"))
        sqlite.execSQL("DROP TRIGGER fail_updates")

        startApp()

        assertEquals(fourteenDaysAgo, lastAccessOf("viewed"))
    }

    private fun startApp() {
        TabLastAccessBackfill(
            tabsDao = tabsDao,
            tabSwitcherDataStore = TabSwitcherPrefsDataStore(preferences),
            timeProvider = timeProvider,
            appCoroutineScope = coroutineRule.testScope,
            dispatchers = coroutineRule.testDispatcherProvider,
        ).onCreate(mock())
        coroutineRule.testScope.advanceUntilIdle()
    }

    private fun lastAccessOf(tabId: String): LocalDateTime? = tabsDao.tab(tabId)?.lastAccessTime
}
