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

package com.duckduckgo.inactivetabs.impl

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.feature.toggles.api.Toggle.State
import com.duckduckgo.inactivetabs.impl.store.InactiveTabsSettingsStore
import com.duckduckgo.inactivetabs.impl.store.RealInactiveTabsSettingsStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDateTime

class RealInactiveTabsPolicyTest {

    @get:Rule
    val folder = TemporaryFolder()

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val timeProvider = FakeTimeProvider(LocalDateTime.of(2026, 6, 30, 12, 0))
    private val settingsStore = FakeInactiveTabsSettingsStore()
    private val feature = inactiveTabsFeature(coroutineRule.testDispatcher)

    private val testee = RealInactiveTabsPolicy(feature, settingsStore, timeProvider, coroutineRule.testDispatcherProvider, coroutineRule.testScope)

    @Before
    fun setUp() {
        feature.self().setRawStoredState(State(enable = true))
    }

    @Test
    fun whenThresholdWasNeverChangedThenCutoffIs21DaysAgo() = runTest {
        assertEquals(LocalDateTime.of(2026, 6, 9, 12, 0), testee.inactiveCutoff())
    }

    @Test
    fun whenThresholdIsSevenDaysThenCutoffIsSevenDaysAgo() = runTest {
        settingsStore.setThreshold(InactiveTabsThreshold.SEVEN_DAYS)

        assertEquals(LocalDateTime.of(2026, 6, 23, 12, 0), testee.inactiveCutoff())
    }

    @Test
    fun whenTimePassesThenCutoffMovesWithIt() = runTest {
        testee.inactiveCutoff()
        timeProvider.now = LocalDateTime.of(2026, 7, 1, 12, 0)

        assertEquals(LocalDateTime.of(2026, 6, 10, 12, 0), testee.inactiveCutoff())
    }

    @Test
    fun whenThresholdIsNeverThenThereIsNoCutoff() = runTest {
        settingsStore.setThreshold(InactiveTabsThreshold.NEVER)

        assertNull(testee.inactiveCutoff())
    }

    @Test
    fun whenFeatureIsDisabledThenThereIsNoCutoff() = runTest {
        feature.self().setRawStoredState(State(enable = false))

        assertNull(testee.inactiveCutoff())
    }

    @Test
    fun whenFeatureIsDisabledAndIoIsBusyThenCutoffDoesNotWait() = runTest {
        feature.self().setRawStoredState(State(enable = false))
        val dispatchers = BusyIoDispatcherProvider()
        val testee = testee(dispatchers)

        val cutoff = async(start = CoroutineStart.UNDISPATCHED) { testee.inactiveCutoff() }

        assertTrue(cutoff.isCompleted.also { dispatchers.runIo() })
    }

    @Test
    fun whenThresholdWasReadBeforeAndIoIsBusyThenCutoffDoesNotWait() = runTest {
        val dispatchers = BusyIoDispatcherProvider()
        val testee = testee(dispatchers)
        val firstCutoff = async(start = CoroutineStart.UNDISPATCHED) { testee.inactiveCutoff() }
        dispatchers.runIo()
        firstCutoff.await()

        val cutoff = async(start = CoroutineStart.UNDISPATCHED) { testee.inactiveCutoff() }

        assertTrue(cutoff.isCompleted.also { dispatchers.runIo() })
    }

    @Test
    fun whenNewThresholdHasNotReachedTheCachedPolicyThenCutoffUsesTheNewThreshold() = runTest {
        val dispatchers = BusyIoDispatcherProvider()
        val testee = testee(dispatchers)
        val initialCutoff = async(start = CoroutineStart.UNDISPATCHED) { testee.inactiveCutoff() }
        dispatchers.runIo()
        assertEquals(LocalDateTime.of(2026, 6, 9, 12, 0), initialCutoff.await())

        settingsStore.setThreshold(InactiveTabsThreshold.NEVER)
        val cutoff = async(start = CoroutineStart.UNDISPATCHED) { testee.inactiveCutoff() }
        dispatchers.runIo()

        assertNull(cutoff.await())
    }

    @Test
    fun whenSettingsWriteStateIsUnavailableThenThereIsNoCutoff() = runTest {
        val unavailableWriteState = object : InactiveTabsSettingsStore by settingsStore {
            override val hasPendingWrites = emptyFlow<Boolean>()
        }
        val testee = RealInactiveTabsPolicy(
            feature,
            unavailableWriteState,
            timeProvider,
            coroutineRule.testDispatcherProvider,
            coroutineRule.testScope,
        )

        assertNull(testee.inactiveCutoff())
    }

    @Test
    fun whenFeatureTurnsOffWhileCutoffWaitsForSettingsThenThereIsNoCutoff() = runTest {
        testee.inactiveCutoff()
        val allowWrite = CompletableDeferred<Unit>()
        settingsStore.beforeWrite = { allowWrite.await() }
        val write = async(start = CoroutineStart.UNDISPATCHED) { settingsStore.setThreshold(InactiveTabsThreshold.SEVEN_DAYS) }
        val cutoff = async(start = CoroutineStart.UNDISPATCHED) { testee.inactiveCutoff() }

        feature.self().setRawStoredState(State(enable = false))
        allowWrite.complete(Unit)
        write.await()

        assertNull(cutoff.await())
    }

    @Test
    fun whenAThresholdIsStoredAfterAFailedReadThenCutoffFollowsIt() = runTest {
        val file = File(folder.root, "inactive_tabs.preferences_pb").apply { mkdir() }
        val settingsStore = RealInactiveTabsSettingsStore(
            PreferenceDataStoreFactory.create(scope = coroutineRule.testScope, produceFile = { file }),
        )
        val testee = RealInactiveTabsPolicy(feature, settingsStore, timeProvider, coroutineRule.testDispatcherProvider, coroutineRule.testScope)
        assertEquals(LocalDateTime.of(2026, 6, 9, 12, 0), testee.inactiveCutoff())

        file.delete()
        settingsStore.setThreshold(InactiveTabsThreshold.SEVEN_DAYS)

        assertEquals(LocalDateTime.of(2026, 6, 23, 12, 0), testee.inactiveCutoff())
    }

    private fun testee(dispatchers: DispatcherProvider) = RealInactiveTabsPolicy(
        feature,
        settingsStore,
        timeProvider,
        dispatchers,
        coroutineRule.testScope,
    )
}
