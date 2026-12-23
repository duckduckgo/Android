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

import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Daily
import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.common.test.CoroutineTestRule
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever

class InactiveTabsDailyPixelSenderTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val inactiveTabs = object : InactiveTabs {
        override val state = MutableStateFlow<InactiveTabsState>(InactiveTabsState.Unavailable)
        override suspend fun restore(tabIds: List<String>) = Unit
        override fun refresh() = Unit
    }
    private val settingsStore = FakeInactiveTabsSettingsStore()
    private val tabRepository: TabRepository = mock()
    private val pixel: Pixel = mock()
    private val testee = InactiveTabsDailyPixelSender(
        inactiveTabs,
        settingsStore,
        tabRepository,
        pixel,
        coroutineRule.testScope,
        coroutineRule.testDispatcherProvider,
    )

    @Test
    fun whenAppStartedThenSettingsAndBucketedCountsReported() = runTest {
        inactiveTabs.state.value = InactiveTabsState.On(thresholdDays = 21, tabIds = List(12) { "old$it" }.toSet())
        settingsStore.closeThreshold.value = CloseThreshold.DAYS_50
        whenever(tabRepository.getTabs()).thenReturn(
            listOf(
                TabEntity("neverUsed1", lastAccessTime = null),
                TabEntity("neverUsed2", lastAccessTime = null),
                TabEntity("used", lastAccessTime = NOW),
            ),
        )

        testee.onStart(mock())

        verifyDaily(
            InactiveTabsPixelName.STATE,
            mapOf("move_setting" to "21_days", "close_setting" to "50_days", "inactive_bucket" to "11_20"),
        )
        verifyDaily(InactiveTabsPixelName.NO_LAST_ACCESS, mapOf("no_last_access_bucket" to "1_5"))
    }

    @Test
    fun whenTabsNeverMoveThenReportedWithNoInactiveTabs() = runTest {
        inactiveTabs.state.value = InactiveTabsState.NeverMove
        settingsStore.setMoveThreshold(MoveThreshold.NEVER)
        whenever(tabRepository.getTabs()).thenReturn(emptyList())

        testee.onStart(mock())

        verifyDaily(
            InactiveTabsPixelName.STATE,
            mapOf("move_setting" to "never", "close_setting" to "never", "inactive_bucket" to "0"),
        )
        verifyDaily(InactiveTabsPixelName.NO_LAST_ACCESS, mapOf("no_last_access_bucket" to "0"))
    }

    @Test
    fun whenFlagOffThenNothingReported() {
        testee.onStart(mock())

        verifyNoInteractions(pixel)
    }

    private fun verifyDaily(
        name: InactiveTabsPixelName,
        parameters: Map<String, String>,
    ) {
        verify(pixel).fire(name, parameters, type = Daily())
    }
}
