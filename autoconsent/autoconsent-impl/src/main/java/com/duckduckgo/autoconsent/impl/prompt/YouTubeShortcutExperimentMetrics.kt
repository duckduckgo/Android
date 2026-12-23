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

import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.feature.toggles.api.ConversionWindow
import com.duckduckgo.feature.toggles.api.FeatureTogglesInventory
import com.duckduckgo.feature.toggles.api.MetricType
import com.duckduckgo.feature.toggles.api.MetricsPixel
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.feature.toggles.api.send
import dev.zacsweers.metro.ContributesBinding
import javax.inject.Inject

interface YouTubeShortcutExperimentMetrics {
    suspend fun onPromptCtaTapped()
}

@ContributesBinding(AppScope::class)
class RealYouTubeShortcutExperimentMetrics @Inject constructor(
    private val inventory: FeatureTogglesInventory,
) : YouTubeShortcutExperimentMetrics {

    // Every count comes from THRESHOLDS, whose keys are integer literals.
    @Suppress("MetricsPixelNumericValue")
    override suspend fun onPromptCtaTapped() {
        val toggle = experimentToggle() ?: return
        THRESHOLDS.forEach { (count, windows) ->
            MetricsPixel(
                metric = "prompt_cta_tapped",
                type = MetricType.COUNT_WHEN_IN_WINDOW,
                value = count,
                toggle = toggle,
                conversionWindow = windows,
            ).send()
        }
    }

    // The experiment toggle is declared in :app, which this module cannot depend on, so it is resolved by name.
    private suspend fun experimentToggle(): Toggle? =
        inventory.getAllTogglesForParent(PARENT_FEATURE_NAME).firstOrNull { it.featureName().name == EXPERIMENT_FEATURE_NAME }

    private companion object {
        const val PARENT_FEATURE_NAME = "youTubeShortcutPrompt"
        const val EXPERIMENT_FEATURE_NAME = "youTubeShortcutPromptExperiment"

        private val D1_7 = ConversionWindow(lowerWindow = 1, upperWindow = 7)
        private val D5_7 = ConversionWindow(lowerWindow = 5, upperWindow = 7)

        // The coordinator shows at most one modal a day, so a 4th prompt within d5-7 could only be the YouTube one.
        val THRESHOLDS = mapOf(
            "1" to listOf(D1_7, D5_7),
            "2" to listOf(D1_7, D5_7),
            "3" to listOf(D1_7, D5_7),
            "4" to listOf(D1_7),
        )
    }
}
