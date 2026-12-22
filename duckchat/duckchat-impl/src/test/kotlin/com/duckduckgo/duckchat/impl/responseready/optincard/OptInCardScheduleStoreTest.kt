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

package com.duckduckgo.duckchat.impl.responseready.optincard

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.duckchat.impl.nativeinput.footer.FailingPreferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class OptInCardScheduleStoreTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val file = "opt_in_card_${UUID.randomUUID()}"

    private fun newStore() = OptInCardScheduleStore(
        PreferenceDataStoreFactory.create(scope = coroutineRule.testScope, produceFile = { context.preferencesDataStoreFile(file) }),
    )

    private val testee = newStore()

    @Test
    fun `when nothing is stored then the schedule is empty`() = runTest {
        assertEquals(OptInCardSchedule(), testee.schedule.first())
    }

    @Test
    fun `when a schedule is stored then every field reads back`() = runTest {
        val stored = OptInCardSchedule(shownCount = 5, cooldownStartedAt = 1_734_000_000_000L, longResponsesSinceCooldown = 2)

        testee.update { stored }

        assertEquals(stored, testee.schedule.first())
    }

    @Test
    fun `when updated twice then the second update sees the first`() = runTest {
        testee.update { it.afterShow(now = 10) }
        testee.update { it.afterNoShow() }

        assertEquals(OptInCardSchedule(shownCount = 1, cooldownStartedAt = 10, longResponsesSinceCooldown = 1), testee.schedule.first())
    }

    @Test
    fun `when the disk fails then reads give the empty schedule and writes do not throw`() = runTest {
        val failing = OptInCardScheduleStore(FailingPreferencesDataStore())

        failing.update { it.afterShow(now = 10) }

        assertEquals(OptInCardSchedule(), failing.schedule.first())
    }
}
