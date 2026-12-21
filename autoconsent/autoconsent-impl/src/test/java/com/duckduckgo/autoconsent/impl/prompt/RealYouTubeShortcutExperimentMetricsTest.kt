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
    fun whenPromptCtaTappedThenSendsPromptCtaTappedMetricForExperimentToggle() = runTest {
        whenever(inventory.getAllTogglesForParent("youTubeShortcutPrompt")).thenReturn(listOf(otherToggle, experimentToggle))

        testee.onPromptCtaTapped()

        val sent = fakeMetricsPixelExtension.sentMetrics.single()
        assertEquals("prompt_cta_tapped", sent.metric)
        assertEquals("1", sent.value)
        assertEquals(MetricType.NORMAL, sent.type)
        assertEquals(
            listOf(
                ConversionWindow(lowerWindow = 1, upperWindow = 7),
                ConversionWindow(lowerWindow = 5, upperWindow = 7),
            ),
            sent.conversionWindow,
        )
        assertEquals(experimentToggle, sent.toggle)
    }

    @Test
    fun whenExperimentToggleNotInInventoryThenNoMetricSent() = runTest {
        whenever(inventory.getAllTogglesForParent("youTubeShortcutPrompt")).thenReturn(listOf(otherToggle))

        testee.onPromptCtaTapped()

        assertTrue(fakeMetricsPixelExtension.sentMetrics.isEmpty())
    }
}
