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

import com.duckduckgo.anrs.api.CrashLogger
import com.duckduckgo.app.statistics.model.Atb
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.statistics.pixels.StatisticsPixelName
import com.duckduckgo.app.statistics.store.StatisticsDataStore
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.data.store.api.FakeSharedPreferencesProvider
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class UserSegmentsLateResponseTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val pixel: Pixel = mock()
    private val atbStore: StatisticsDataStore = mock<StatisticsDataStore>().also { whenever(it.atb).thenReturn(Atb("v105-1")) }
    private val appBuildConfig: AppBuildConfig = mock<AppBuildConfig>().also { runBlocking { whenever(it.isAppReinstall()).thenReturn(false) } }

    private val sender = UserSegmentsPixelSender(
        SegmentStoreModule().provideSegmentStore(FakeSharedPreferencesProvider(), coroutineRule.testDispatcherProvider),
        RealSegmentCalculation(coroutineRule.testDispatcherProvider, atbStore, appBuildConfig),
        pixel,
        coroutineRule.testScope,
        coroutineRule.testDispatcherProvider,
        mock<CrashLogger>(),
    )

    @Test
    fun whenAnEarlierDayIsRecordedLateThenTheNextDayInTheSameWeekIsNotCountedAsANewWeek() = runTest {
        sender.onSearchRetentionAtbRefreshed("v105-1", "v106-1")
        advanceUntilIdle()
        sender.onSearchRetentionAtbRefreshed("v105-1", "v105-7")
        advanceUntilIdle()
        sender.onSearchRetentionAtbRefreshed("v106-1", "v106-2")
        advanceUntilIdle()

        val params = argumentCaptor<Map<String, String>>()
        verify(pixel, times(2)).fire(
            pixelName = eq(StatisticsPixelName.RETENTION_SEGMENTS.pixelName),
            parameters = params.capture(),
            encodedParameters = any(),
            type = any(),
        )
        assertEquals(listOf("v106-1", "v106-2"), params.allValues.map { it["new_set_atb"] })
        assertEquals(listOf("true", null), params.allValues.map { it["count_as_wau"] })
    }

    @Test
    fun whenAnEarlierDayIsReportedAfterTheNextDayIsRecordedThenEachDayIsSentOnce() = runTest {
        sender.onSearchRetentionAtbRefreshed("v106-1", "v106-1")
        advanceUntilIdle()
        sender.onSearchRetentionAtbRefreshed("v105-6", "v105-7")
        advanceUntilIdle()
        sender.onSearchRetentionAtbRefreshed("v105-7", "v106-1")
        advanceUntilIdle()

        val params = argumentCaptor<Map<String, String>>()
        verify(pixel, times(2)).fire(
            pixelName = eq(StatisticsPixelName.RETENTION_SEGMENTS.pixelName),
            parameters = params.capture(),
            encodedParameters = any(),
            type = any(),
        )
        assertEquals(listOf("v105-7", "v106-1"), params.allValues.map { it["new_set_atb"] })
    }
}
