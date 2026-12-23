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

import androidx.work.ListenableWorker.Result
import androidx.work.testing.TestListenableWorkerBuilder
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Count
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Daily
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle.State
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever

class InactiveTabsAutoCloseWorkerTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val feature = FakeFeatureToggleFactory.create(InactiveTabsFeature::class.java, ioDispatcher = coroutineRule.testDispatcher)
    private val settingsStore = FakeInactiveTabsSettingsStore()
    private val timeProvider = FakeCurrentTimeProvider()
    private val tabRepository: TabRepository = mock()
    private val pixel: Pixel = mock()

    private val testee = TestListenableWorkerBuilder<InactiveTabsAutoCloseWorker>(context = mock()).build().also {
        it.policy = RealInactiveTabsPolicy(feature, settingsStore, timeProvider, coroutineRule.testDispatcherProvider)
        it.settingsStore = settingsStore
        it.tabRepository = tabRepository
        it.timeProvider = timeProvider
        it.pixel = pixel
    }

    @Before
    fun setup() = runTest {
        feature.self().setRawStoredState(State(enable = true))
        settingsStore.closeThreshold.value = CloseThreshold.DAYS_90
        whenever(tabRepository.deleteTabsLastUsedBefore(any())).thenReturn(emptyList())
    }

    @Test
    fun whenAutoCloseOnThenTabsUnusedForLongerThanTheSettingDeletedAndCountReportedInABucket() = runTest {
        settingsStore.closeThreshold.value = CloseThreshold.DAYS_50
        whenever(tabRepository.deleteTabsLastUsedBefore(NOW.minusDays(50))).thenReturn(List(7) { "tab$it" })

        assertEquals(Result.success(), testee.doWork())

        val parameters = mapOf("count_bucket" to "6_10")
        verify(pixel).fire("inactive_tabs_autoclosed_count", parameters, type = Count)
        verify(pixel).fire("inactive_tabs_autoclosed_daily", parameters, type = Daily())
    }

    @Test
    fun whenNoTabIsOldEnoughThenNoPixel() = runTest {
        assertEquals(Result.success(), testee.doWork())

        verify(tabRepository).deleteTabsLastUsedBefore(NOW.minusDays(90))
        verifyNoInteractions(pixel)
    }

    @Test
    fun whenFlagOffThenNothingDeleted() = runTest {
        feature.self().setRawStoredState(State(enable = false))

        assertNothingDeleted()
    }

    @Test
    fun whenCloseIsNeverThenNothingDeleted() = runTest {
        settingsStore.closeThreshold.value = CloseThreshold.NEVER

        assertNothingDeleted()
    }

    @Test
    fun whenMoveIsNeverThenNothingDeletedEvenIfACloseSettingIsStored() = runTest {
        settingsStore.moveThreshold.value = MoveThreshold.NEVER

        assertNothingDeleted()
    }

    private suspend fun assertNothingDeleted() {
        assertEquals(Result.success(), testee.doWork())
        verifyNoInteractions(tabRepository, pixel)
    }
}
