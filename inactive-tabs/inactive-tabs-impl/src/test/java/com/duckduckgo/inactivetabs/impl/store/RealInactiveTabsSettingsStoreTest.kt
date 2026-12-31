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

package com.duckduckgo.inactivetabs.impl.store

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import app.cash.turbine.test
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.inactivetabs.impl.InactiveTabsCloseThreshold
import com.duckduckgo.inactivetabs.impl.InactiveTabsThreshold
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class RealInactiveTabsSettingsStoreTest {

    @get:Rule
    val folder = TemporaryFolder()

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val file by lazy { File(folder.root, "inactive_tabs.preferences_pb") }

    private val dataStore: DataStore<Preferences> by lazy {
        PreferenceDataStoreFactory.create(scope = coroutineRule.testScope, produceFile = { file })
    }

    private val testee by lazy { RealInactiveTabsSettingsStore(dataStore) }

    @Test
    fun whenNothingWasStoredThenThresholdIs21DaysAndTipWasNotShown() = runTest {
        assertEquals(InactiveTabsThreshold.TWENTY_ONE_DAYS, testee.threshold.first())
        assertFalse(testee.isFirstTimeTipShown.first())
    }

    @Test
    fun whenThresholdIsSetThenItIsReadBack() = runTest {
        InactiveTabsThreshold.entries.forEach { threshold ->
            testee.setThreshold(threshold)

            assertEquals(threshold, testee.threshold.first())
        }
    }

    @Test
    fun whenStoredThresholdIsUnknownThenItIs21Days() = runTest {
        dataStore.edit { it[stringPreferencesKey("THRESHOLD")] = "NINETY_DAYS" }

        assertEquals(InactiveTabsThreshold.TWENTY_ONE_DAYS, testee.threshold.first())
    }

    @Test
    fun whenNothingWasStoredThenInactiveTabsNeverClose() = runTest {
        assertEquals(InactiveTabsCloseThreshold.NEVER, testee.closeThreshold.first())
    }

    @Test
    fun whenCloseThresholdIsSetThenItIsReadBack() = runTest {
        InactiveTabsCloseThreshold.entries.forEach { closeThreshold ->
            testee.setCloseThreshold(closeThreshold)

            assertEquals(closeThreshold, testee.closeThreshold.first())
        }
    }

    @Test
    fun whenStoredCloseThresholdIsUnknownThenInactiveTabsNeverClose() = runTest {
        testee.setCloseThreshold(InactiveTabsCloseThreshold.NINETY_DAYS)
        dataStore.edit { it[stringPreferencesKey("CLOSE_THRESHOLD")] = "TWENTY_DAYS" }

        assertEquals(InactiveTabsCloseThreshold.NEVER, testee.closeThreshold.first())
    }

    @Test
    fun whenTabsNeverMoveThenCloseThresholdIsResetAndStaysResetWhenTabsMoveAgain() = runTest {
        testee.setCloseThreshold(InactiveTabsCloseThreshold.FIFTY_DAYS)

        testee.setThreshold(InactiveTabsThreshold.NEVER)
        assertEquals(InactiveTabsCloseThreshold.NEVER, testee.closeThreshold.first())

        testee.setThreshold(InactiveTabsThreshold.TWENTY_ONE_DAYS)
        assertEquals(InactiveTabsCloseThreshold.NEVER, testee.closeThreshold.first())
    }

    @Test
    fun whenCloseThresholdIsSetWhileTabsNeverMoveThenItIsNotStored() = runTest {
        testee.setThreshold(InactiveTabsThreshold.NEVER)

        testee.setCloseThreshold(InactiveTabsCloseThreshold.NINETY_DAYS)

        testee.setThreshold(InactiveTabsThreshold.TWENTY_ONE_DAYS)
        assertEquals(InactiveTabsCloseThreshold.NEVER, testee.closeThreshold.first())
    }

    @Test
    fun whenTabsMoveAfterAnotherNumberOfDaysThenCloseThresholdIsKept() = runTest {
        testee.setCloseThreshold(InactiveTabsCloseThreshold.NINETY_DAYS)

        listOf(InactiveTabsThreshold.SEVEN_DAYS, InactiveTabsThreshold.FOURTEEN_DAYS, InactiveTabsThreshold.TWENTY_ONE_DAYS).forEach {
            testee.setThreshold(it)

            assertEquals(InactiveTabsCloseThreshold.NINETY_DAYS, testee.closeThreshold.first())
        }
    }

    @Test
    fun whenTipWasShownThenItIsReadBack() = runTest {
        testee.setFirstTimeTipShown()

        assertTrue(testee.isFirstTimeTipShown.first())
    }

    @Test
    fun whenPreferencesCannotBeReadThenThresholdIs21Days() = runTest {
        val unreadable = object : DataStore<Preferences> {
            override val data: Flow<Preferences> = flow { throw IOException() }
            override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences) = throw IOException()
        }

        assertEquals(InactiveTabsThreshold.TWENTY_ONE_DAYS, RealInactiveTabsSettingsStore(unreadable).threshold.first())
    }

    @Test
    fun whenAChoiceIsStoredAfterAFailedReadThenItIsSeenRightAway() = runTest {
        file.mkdir()

        testee.threshold.test {
            assertEquals(InactiveTabsThreshold.TWENTY_ONE_DAYS, awaitItem())

            file.delete()
            testee.setThreshold(InactiveTabsThreshold.SEVEN_DAYS)

            assertEquals(InactiveTabsThreshold.SEVEN_DAYS, awaitItem())
            assertEquals(0, currentTime)
        }
    }

    @Test
    fun whenPreferencesCanBeReadAgainThenTheStoredThresholdIsSeen() = runTest {
        testee.setThreshold(InactiveTabsThreshold.SEVEN_DAYS)
        var failures = 3
        val flaky = object : DataStore<Preferences> by dataStore {
            override val data: Flow<Preferences> = flow {
                if (failures-- > 0) throw IOException()
                emitAll(dataStore.data)
            }
        }

        RealInactiveTabsSettingsStore(flaky).threshold.test {
            assertEquals(InactiveTabsThreshold.TWENTY_ONE_DAYS, awaitItem())
            assertEquals(InactiveTabsThreshold.SEVEN_DAYS, awaitItem())
        }
    }

    @Test
    fun whenAWriteIsWaitingThenItIsPendingUntilItIsStored() = runTest {
        val turn = CompletableDeferred<Unit>()
        val busy = object : DataStore<Preferences> by dataStore {
            override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
                turn.await()
                return dataStore.updateData(transform)
            }
        }
        val testee = RealInactiveTabsSettingsStore(busy)
        assertFalse(testee.hasPendingWrites.first())

        val write = launch(start = CoroutineStart.UNDISPATCHED) { testee.setThreshold(InactiveTabsThreshold.SEVEN_DAYS) }
        assertTrue(testee.hasPendingWrites.first())

        turn.complete(Unit)
        write.join()
        assertFalse(testee.hasPendingWrites.first())
        assertEquals(InactiveTabsThreshold.SEVEN_DAYS, testee.threshold.first())
    }

    @Test
    fun whenAWriteFailsThenItIsNoLongerPending() = runTest {
        file.mkdir()

        val result = runCatching { testee.setThreshold(InactiveTabsThreshold.SEVEN_DAYS) }

        assertTrue(result.exceptionOrNull() is IOException)
        assertFalse(testee.hasPendingWrites.first())
    }
}
