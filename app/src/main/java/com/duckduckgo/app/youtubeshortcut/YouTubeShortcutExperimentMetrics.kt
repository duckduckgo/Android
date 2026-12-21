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

    override suspend fun onPromptShown() = send(PROMPT_SHOWN, FUNNEL_WINDOWS)

    override suspend fun onPromptCtaTapped() = send(PROMPT_CTA_TAPPED, FUNNEL_WINDOWS)

    override suspend fun onShortcutAdded() = send(SHORTCUT_ADDED, FUNNEL_WINDOWS)

    override suspend fun onShortcutUsed() = send(SHORTCUT_USED, FUNNEL_WINDOWS)

    override suspend fun onNotificationsDisabled() = send(NOTIFICATIONS_DISABLED, GUARDRAIL_WINDOWS)

    private suspend fun send(metric: String, windows: List<ConversionWindow>) {
        MetricsPixel(
            metric = metric,
            type = MetricType.NORMAL,
            value = "1",
            toggle = toggles.youTubeShortcutPromptExperiment(),
            conversionWindow = windows,
        ).send()
    }

    companion object {
        const val PROMPT_SHOWN = "prompt_shown"
        const val PROMPT_CTA_TAPPED = "prompt_cta_tapped"
        const val SHORTCUT_ADDED = "shortcut_added"
        const val SHORTCUT_USED = "shortcut_used"
        const val NOTIFICATIONS_DISABLED = "notifications_disabled"

        private val FUNNEL_WINDOWS = listOf(
            ConversionWindow(lowerWindow = 1, upperWindow = 7),
            ConversionWindow(lowerWindow = 5, upperWindow = 7),
        )
        private val GUARDRAIL_WINDOWS = listOf(ConversionWindow(lowerWindow = 1, upperWindow = 3))
    }
}
