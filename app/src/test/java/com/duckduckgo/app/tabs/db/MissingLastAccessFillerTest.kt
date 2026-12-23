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

import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.duckduckgo.app.global.db.AppDatabase
import com.duckduckgo.app.tabs.inactive.FakeCurrentTimeProvider
import com.duckduckgo.app.tabs.inactive.NOW
import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.app.tabs.store.TabSwitcherPrefsDataStore
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.test.InstantSchedulersRule
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.mockito.kotlin.mock

@RunWith(AndroidJUnit4::class)
class MissingLastAccessFillerTest {

    @get:Rule
    val instantTaskExecutorRule = InstantTaskExecutorRule()

    @get:Rule
    val schedulers = InstantSchedulersRule()

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var db: AppDatabase
    private lateinit var dao: TabsDao
    private lateinit var store: DataStore<Preferences>

    @Before
    fun setup() {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.tabsDao()
        store = PreferenceDataStoreFactory.create(scope = coroutineRule.testScope) {
            temporaryFolder.root.resolve("tabs.preferences_pb")
        }
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun whenTabsHaveNoLastAccessThenItIsFilledInAndExistingTimesAreKept() {
        dao.insertTab(TabEntity("neverViewed", viewed = false, position = 0))
        dao.insertTab(TabEntity("viewed", viewed = true, position = 1))
        dao.insertTab(TabEntity("old", viewed = true, position = 2, lastAccessTime = NOW.minusDays(60)))
        dao.insertTab(TabEntity("oldNeverViewed", viewed = false, position = 3, lastAccessTime = NOW.minusDays(30)))

        startApp()

        assertEquals(NOW, lastAccessOf("neverViewed"))
        assertEquals(NOW.minusDays(14), lastAccessOf("viewed"))
        assertEquals(NOW.minusDays(60), lastAccessOf("old"))
        assertEquals(NOW.minusDays(30), lastAccessOf("oldNeverViewed"))
    }

    @Test
    fun whenAlreadyFilledInOnceThenLaterTabsAreLeftAlone() {
        startApp()
        dao.insertTab(TabEntity("later", viewed = true))

        startApp()

        assertNull(lastAccessOf("later"))
    }

    private fun lastAccessOf(tabId: String) = dao.tab(tabId)!!.lastAccessTime

    private fun startApp() = MissingLastAccessFiller(
        dao,
        TabSwitcherPrefsDataStore(store),
        FakeCurrentTimeProvider(),
        coroutineRule.testScope,
        coroutineRule.testDispatcherProvider,
    ).onCreate(mock())
}
