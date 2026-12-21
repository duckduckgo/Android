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
    fun whenPromptCtaTappedThenSendsPromptCtaTappedMetricInFunnelWindows() = runTest {
        testee.onPromptCtaTapped()

        assertSentMetric("prompt_cta_tapped", FUNNEL_WINDOWS)
    }

    @Test
    fun whenPromptShownThenSendsPromptShownMetricInFunnelWindows() = runTest {
        testee.onPromptShown()

        assertSentMetric("prompt_shown", FUNNEL_WINDOWS)
    }

    @Test
    fun whenShortcutAddedThenSendsShortcutAddedMetricInFunnelWindows() = runTest {
        testee.onShortcutAdded()

        assertSentMetric("shortcut_added", FUNNEL_WINDOWS)
    }

    @Test
    fun whenShortcutUsedThenSendsShortcutUsedMetricInFunnelWindows() = runTest {
        testee.onShortcutUsed()

        assertSentMetric("shortcut_used", FUNNEL_WINDOWS)
    }

    @Test
    fun whenNotificationsDisabledThenSendsNotificationsDisabledMetricInFirstThreeDays() = runTest {
        testee.onNotificationsDisabled()

        assertSentMetric("notifications_disabled", listOf(ConversionWindow(lowerWindow = 1, upperWindow = 3)))
    }

    private fun assertSentMetric(metric: String, windows: List<ConversionWindow>) {
        val sent = fakeMetricsPixelExtension.sentMetrics.single()
        assertEquals(metric, sent.metric)
        assertEquals("1", sent.value)
        assertEquals(MetricType.NORMAL, sent.type)
        assertEquals(windows, sent.conversionWindow)
        assertEquals(experimentToggle, sent.toggle)
    }

    private companion object {
        val FUNNEL_WINDOWS = listOf(
            ConversionWindow(lowerWindow = 1, upperWindow = 7),
            ConversionWindow(lowerWindow = 5, upperWindow = 7),
        )
    }
}
