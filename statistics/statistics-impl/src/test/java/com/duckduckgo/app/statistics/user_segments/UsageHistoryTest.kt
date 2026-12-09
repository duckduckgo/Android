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

package com.duckduckgo.app.statistics.user_segments

import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.test.api.InMemorySharedPreferences
import com.duckduckgo.data.store.api.FakeSharedPreferencesProvider
import com.duckduckgo.data.store.api.SharedPreferencesProvider
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class UsageHistoryTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val preferences = InMemorySharedPreferences()
    private val preferencesProvider = object : SharedPreferencesProvider by FakeSharedPreferencesProvider() {
        override fun getSharedPreferences(name: String, multiprocess: Boolean, migrate: Boolean) = preferences
    }
    private lateinit var usageHistory: UsageHistory

    @Before
    fun setup() {
        usageHistory = SegmentStoreModule().provideSegmentStore(
            preferencesProvider,
            coroutineRule.testDispatcherProvider,
        )
    }

    @Test
    fun whenAnEarlierDayIsAddedLateThenHistoryStaysInDayOrder() = runTest {
        usageHistory.addSearchUsage("v106-1")
        usageHistory.addSearchUsage("v105-7")
        usageHistory.addSearchUsage("v106-2")

        assertEquals(listOf("v105-7", "v106-1", "v106-2"), usageHistory.getSearchUsageHistory())
    }

    @Test
    fun whenPersistedHistoryIsOutOfOrderThenItIsReadInDayOrder() = runTest {
        preferences.edit().putString("KEY_SEARCH_DATES", "v106-1,v105-7").commit()

        assertEquals(listOf("v105-7", "v106-1"), usageHistory.getSearchUsageHistory())
    }

    @Test
    fun whenPersistedHistoryHasMalformedEntriesThenTheyAreSkippedOnRead() = runTest {
        preferences.edit().putString("KEY_SEARCH_DATES", "v106-1,,vX,v105-7").commit()

        assertEquals(listOf("v105-7", "v106-1"), usageHistory.getSearchUsageHistory())
    }

    @Test
    fun whenPersistedHistoryHasMalformedEntriesThenNewUsageIsStillAddedAndStorageIsCleaned() = runTest {
        preferences.edit().putString("KEY_SEARCH_DATES", "v120-1,v121-2,").commit()

        usageHistory.addSearchUsage("v121-3")

        assertEquals(listOf("v120-1", "v121-2", "v121-3"), usageHistory.getSearchUsageHistory())
        assertEquals("v120-1,v121-2,v121-3", preferences.getString("KEY_SEARCH_DATES", null))
    }

    @Test
    fun whenAddingDuckAiUsage_thenOnlyDuckAiHistoryUpdated() = runTest {
        usageHistory.addSearchUsage("v123-1")
        usageHistory.addAppUsage("v123-2")
        usageHistory.addDuckAiUsage("v123-3")
        usageHistory.addDuckAiUsage("v123-4")

        assertEquals(listOf("v123-1"), usageHistory.getSearchUsageHistory())
        assertEquals(listOf("v123-2"), usageHistory.getAppUsageHistory())
        assertEquals(listOf("v123-3", "v123-4"), usageHistory.getDuckAiHistory())
    }

    @Test
    fun whenAddingAppUsage_thenOnlyAppHistoryUpdated() = runTest {
        usageHistory.addSearchUsage("v123-1")
        usageHistory.addDuckAiUsage("v123-2")
        usageHistory.addAppUsage("v123-3")
        usageHistory.addAppUsage("v123-4")

        assertEquals(listOf("v123-1"), usageHistory.getSearchUsageHistory())
        assertEquals(listOf("v123-3", "v123-4"), usageHistory.getAppUsageHistory())
        assertEquals(listOf("v123-2"), usageHistory.getDuckAiHistory())
    }

    @Test
    fun whenAddingSearchUsage_thenOnlySearchHistoryUpdated() = runTest {
        usageHistory.addAppUsage("v123-1")
        usageHistory.addDuckAiUsage("v123-2")
        usageHistory.addSearchUsage("v123-3")
        usageHistory.addSearchUsage("v123-4")

        assertEquals(listOf("v123-3", "v123-4"), usageHistory.getSearchUsageHistory())
        assertEquals(listOf("v123-1"), usageHistory.getAppUsageHistory())
        assertEquals(listOf("v123-2"), usageHistory.getDuckAiHistory())
    }
}
