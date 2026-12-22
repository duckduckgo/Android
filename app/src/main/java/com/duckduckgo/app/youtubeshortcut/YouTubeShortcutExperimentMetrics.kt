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

import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.feature.toggles.api.ConversionWindow
import com.duckduckgo.feature.toggles.api.MetricType
import com.duckduckgo.feature.toggles.api.MetricsPixel
import com.duckduckgo.feature.toggles.api.send
import dev.zacsweers.metro.ContributesBinding
import javax.inject.Inject

interface YouTubeShortcutExperimentMetrics {
    suspend fun onPromptShown()
    suspend fun onPromptCtaTapped()
    suspend fun onShortcutAdded()
    suspend fun onShortcutUsed()
    suspend fun onNotificationsDisabled()
}

@ContributesBinding(AppScope::class)
class RealYouTubeShortcutExperimentMetrics @Inject constructor(
    private val toggles: YouTubeShortcutToggles,
) : YouTubeShortcutExperimentMetrics {

    override suspend fun onPromptShown() = send(PROMPT_SHOWN, MetricType.COUNT_WHEN_IN_WINDOW, PROMPT_THRESHOLDS)

    override suspend fun onPromptCtaTapped() = send(PROMPT_CTA_TAPPED, MetricType.COUNT_WHEN_IN_WINDOW, PROMPT_THRESHOLDS)

    override suspend fun onShortcutAdded() = send(SHORTCUT_ADDED, MetricType.COUNT_WHEN_IN_WINDOW, SHORTCUT_ADDED_THRESHOLDS)

    override suspend fun onShortcutUsed() = send(SHORTCUT_USED, MetricType.COUNT_WHEN_IN_WINDOW, SHORTCUT_USED_THRESHOLDS)

    override suspend fun onNotificationsDisabled() = send(NOTIFICATIONS_DISABLED, MetricType.NORMAL, NOTIFICATIONS_DISABLED_WINDOWS)

    private suspend fun send(metric: String, type: MetricType, windowsByValue: Map<String, List<ConversionWindow>>) {
        val toggle = toggles.youTubeShortcutPromptExperiment()
        windowsByValue.forEach { (value, windows) ->
            MetricsPixel(metric = metric, type = type, value = value, toggle = toggle, conversionWindow = windows).send()
        }
    }

    companion object {
        const val PROMPT_SHOWN = "prompt_shown"
        const val PROMPT_CTA_TAPPED = "prompt_cta_tapped"
        const val SHORTCUT_ADDED = "shortcut_added"
        const val SHORTCUT_USED = "shortcut_used"
        const val NOTIFICATIONS_DISABLED = "notifications_disabled"

        private val D1_7 = ConversionWindow(lowerWindow = 1, upperWindow = 7)
        private val D5_7 = ConversionWindow(lowerWindow = 5, upperWindow = 7)
        private val D8_14 = ConversionWindow(lowerWindow = 8, upperWindow = 14)
        private val D1_3 = ConversionWindow(lowerWindow = 1, upperWindow = 3)

        // The coordinator shows at most one modal a day, so a 4th prompt within d5-7 could only be the YouTube one.
        private val PROMPT_THRESHOLDS = mapOf(
            "1" to listOf(D1_7, D5_7),
            "2" to listOf(D1_7, D5_7),
            "3" to listOf(D1_7, D5_7),
            "4" to listOf(D1_7),
        )
        private val SHORTCUT_ADDED_THRESHOLDS = listOf("1", "2", "3", "4").associateWith { listOf(D1_7, D5_7) }
        private val SHORTCUT_USED_THRESHOLDS = mapOf(
            "1" to listOf(D1_7, D5_7, D8_14),
            "2" to listOf(D1_7, D5_7, D8_14),
            "3" to listOf(D1_7, D5_7, D8_14),
            "5" to listOf(D1_7, D5_7, D8_14),
            "7" to listOf(D1_7, D8_14),
            "10" to listOf(D1_7, D8_14),
        )
        private val NOTIFICATIONS_DISABLED_WINDOWS = mapOf("1" to listOf(D1_3))
    }
}
