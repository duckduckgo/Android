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

package com.duckduckgo.app.tabs.inactive

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.duckduckgo.app.tabs.inactive.InactiveTabsRule.MoveAfter
import com.duckduckgo.app.tabs.inactive.InactiveTabsRule.NeverMove
import com.duckduckgo.app.tabs.inactive.InactiveTabsRule.Unavailable
import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle.State
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock

@RunWith(AndroidJUnit4::class)
class RealInactiveTabsPolicyTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val feature = FakeFeatureToggleFactory.create(InactiveTabsFeature::class.java, ioDispatcher = coroutineRule.testDispatcher)
    private val settingsStore = FakeInactiveTabsSettingsStore()
    private val timeProvider = FakeCurrentTimeProvider()
    private lateinit var testee: RealInactiveTabsPolicy

    @Before
    fun setup() {
        feature.self().setRawStoredState(State(enable = true))
        testee = RealInactiveTabsPolicy(feature, settingsStore, timeProvider, coroutineRule.testDispatcherProvider)
    }

    @Test
    fun whenTabLastUsedExactlyAtTheThresholdThenActiveAndOneSecondEarlierThenInactive() {
        val cutoff = NOW.minusDays(21)

        assertFalse(TabEntity("a", lastAccessTime = cutoff).isInactive(cutoff, selectedTabId = "other"))
        assertTrue(TabEntity("a", lastAccessTime = cutoff.minusSeconds(1)).isInactive(cutoff, selectedTabId = "other"))
    }

    @Test
    fun whenTabIsSelectedOrHasNoLastAccessOrThereIsNoCutoffThenActive() {
        val old = TabEntity("a", lastAccessTime = NOW.minusDays(100))

        assertTrue(old.isInactive(NOW, selectedTabId = null))
        assertFalse(old.isInactive(NOW, selectedTabId = "a"))
        assertFalse(old.isInactive(cutoff = null, selectedTabId = null))
        assertFalse(old.copy(lastAccessTime = null).isInactive(NOW, selectedTabId = null))
    }

    @Test
    fun whenMoveThresholdChangesThenCutoffFollowsIt() = runTest {
        assertEquals(NOW.minusDays(21), testee.inactiveCutoff())

        settingsStore.setMoveThreshold(MoveThreshold.DAYS_7)
        assertEquals(NOW.minusDays(7), testee.inactiveCutoff())

        settingsStore.setMoveThreshold(MoveThreshold.NEVER)
        assertNull(testee.inactiveCutoff())
    }

    @Test
    fun whenFlagIsOffThenNoCutoff() = runTest {
        feature.self().setRawStoredState(State(enable = false))

        assertNull(testee.inactiveCutoff())
    }

    @Test
    fun whenFlagAndSettingChangeThenRuleFollowsAtOnce() = runTest {
        testee.rule.test {
            assertEquals(MoveAfter(21, NOW.minusDays(21)), awaitItem())

            settingsStore.setMoveThreshold(MoveThreshold.NEVER)
            assertEquals(NeverMove, awaitItem())

            feature.self().setRawStoredState(State(enable = false))
            assertEquals(Unavailable, awaitItem())

            settingsStore.setMoveThreshold(MoveThreshold.DAYS_14)
            feature.self().setRawStoredState(State(enable = true))
            assertEquals(MoveAfter(14, NOW.minusDays(14)), awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenTimePassesThenRuleOnlyMovesOnWhenRefreshedOrForegrounded() = runTest {
        testee.rule.test {
            assertEquals(MoveAfter(21, NOW.minusDays(21)), awaitItem())

            timeProvider.now = NOW.plusDays(1)
            expectNoEvents()
            testee.refresh()
            assertEquals(MoveAfter(21, NOW.minusDays(20)), awaitItem())

            timeProvider.now = NOW.plusDays(2)
            testee.onStart(mock())
            assertEquals(MoveAfter(21, NOW.minusDays(19)), awaitItem())
        }
    }
}
