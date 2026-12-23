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

package com.duckduckgo.autoconsent.impl.prompt

import com.duckduckgo.feature.toggles.api.ConversionWindow
import com.duckduckgo.feature.toggles.api.FakeMetricsPixelExtension
import com.duckduckgo.feature.toggles.api.FeatureTogglesInventory
import com.duckduckgo.feature.toggles.api.MetricType
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.feature.toggles.api.Toggle.FeatureName
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

class RealYouTubeShortcutExperimentMetricsTest {

    private val fakeMetricsPixelExtension = FakeMetricsPixelExtension()
    private val inventory: FeatureTogglesInventory = mock()
    private val experimentToggle: Toggle = mock {
        on { featureName() } doReturn FeatureName(parentName = "youTubeShortcutPrompt", name = "youTubeShortcutPromptExperiment")
    }
    private val otherToggle: Toggle = mock {
        on { featureName() } doReturn FeatureName(parentName = "youTubeShortcutPrompt", name = "self")
    }
    private lateinit var testee: RealYouTubeShortcutExperimentMetrics

    @Before
    fun setup() {
        fakeMetricsPixelExtension.register()
        testee = RealYouTubeShortcutExperimentMetrics(inventory = inventory)
    }

    @Test
    fun whenPromptCtaTappedThenCountsTowardsThresholdsForExperimentToggle() = runTest {
        whenever(inventory.getAllTogglesForParent("youTubeShortcutPrompt")).thenReturn(listOf(otherToggle, experimentToggle))

        testee.onPromptCtaTapped()

        val d1To7 = ConversionWindow(lowerWindow = 1, upperWindow = 7)
        val bothWindows = listOf(d1To7, ConversionWindow(lowerWindow = 5, upperWindow = 7))
        val expected = mapOf("1" to bothWindows, "2" to bothWindows, "3" to bothWindows, "4" to listOf(d1To7))
        val sent = fakeMetricsPixelExtension.sentMetrics
        assertEquals(expected.size, sent.size)
        assertTrue(sent.all { it.metric == "prompt_cta_tapped" && it.type == MetricType.COUNT_WHEN_IN_WINDOW && it.toggle == experimentToggle })
        assertEquals(expected, sent.associate { it.value to it.conversionWindow })
    }

    @Test
    fun whenExperimentToggleNotInInventoryThenNoMetricSent() = runTest {
        whenever(inventory.getAllTogglesForParent("youTubeShortcutPrompt")).thenReturn(listOf(otherToggle))

        testee.onPromptCtaTapped()

        assertTrue(fakeMetricsPixelExtension.sentMetrics.isEmpty())
    }
}
