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

package com.duckduckgo.app.youtubeshortcut

import com.duckduckgo.feature.toggles.api.ConversionWindow
import com.duckduckgo.feature.toggles.api.FakeMetricsPixelExtension
import com.duckduckgo.feature.toggles.api.MetricType
import com.duckduckgo.feature.toggles.api.Toggle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock

class RealYouTubeShortcutExperimentMetricsTest {

    private val fakeMetricsPixelExtension = FakeMetricsPixelExtension()
    private val experimentToggle: Toggle = mock()
    private val toggles: YouTubeShortcutToggles = mock {
        on { youTubeShortcutPromptExperiment() } doReturn experimentToggle
    }
    private lateinit var testee: RealYouTubeShortcutExperimentMetrics

    @Before
    fun setup() {
        fakeMetricsPixelExtension.register()
        testee = RealYouTubeShortcutExperimentMetrics(toggles = toggles)
    }

    @Test
    fun whenPromptShownThenCountsTowardsOneToFourInD1To7AndOneToThreeInD5To7() = runTest {
        testee.onPromptShown()

        assertSentCounts(
            "prompt_shown",
            mapOf("1" to BOTH_WINDOWS, "2" to BOTH_WINDOWS, "3" to BOTH_WINDOWS, "4" to listOf(D1_7)),
        )
    }

    @Test
    fun whenPromptCtaTappedThenCountsTowardsOneToFourInD1To7AndOneToThreeInD5To7() = runTest {
        testee.onPromptCtaTapped()

        assertSentCounts(
            "prompt_cta_tapped",
            mapOf("1" to BOTH_WINDOWS, "2" to BOTH_WINDOWS, "3" to BOTH_WINDOWS, "4" to listOf(D1_7)),
        )
    }

    @Test
    fun whenShortcutAddedThenCountsTowardsOneToFourInBothWindows() = runTest {
        testee.onShortcutAdded()

        assertSentCounts("shortcut_added", listOf("1", "2", "3", "4").associateWith { BOTH_WINDOWS })
    }

    @Test
    fun whenShortcutUsedThenCountsTowardsUpToTenInD1To7AndD8To14AndUpToFiveInD5To7() = runTest {
        testee.onShortcutUsed()

        val allWindows = BOTH_WINDOWS + D8_14
        assertSentCounts(
            "shortcut_used",
            mapOf(
                "1" to allWindows,
                "2" to allWindows,
                "3" to allWindows,
                "5" to allWindows,
                "7" to listOf(D1_7, D8_14),
                "10" to listOf(D1_7, D8_14),
            ),
        )
    }

    @Test
    fun whenNotificationsDisabledThenSendsNotificationsDisabledOnceInFirstThreeDays() = runTest {
        testee.onNotificationsDisabled()

        val sent = fakeMetricsPixelExtension.sentMetrics.single()
        assertEquals("notifications_disabled", sent.metric)
        assertEquals("1", sent.value)
        assertEquals(MetricType.NORMAL, sent.type)
        assertEquals(listOf(ConversionWindow(lowerWindow = 1, upperWindow = 3)), sent.conversionWindow)
        assertEquals(experimentToggle, sent.toggle)
    }

    private fun assertSentCounts(metric: String, windowsByValue: Map<String, List<ConversionWindow>>) {
        val sent = fakeMetricsPixelExtension.sentMetrics
        assertEquals(windowsByValue.size, sent.size)
        assertTrue(sent.all { it.metric == metric && it.type == MetricType.COUNT_WHEN_IN_WINDOW && it.toggle == experimentToggle })
        assertEquals(windowsByValue, sent.associate { it.value to it.conversionWindow })
    }

    private companion object {
        val D1_7 = ConversionWindow(lowerWindow = 1, upperWindow = 7)
        val BOTH_WINDOWS = listOf(D1_7, ConversionWindow(lowerWindow = 5, upperWindow = 7))
        val D8_14 = ConversionWindow(lowerWindow = 8, upperWindow = 14)
    }
}
