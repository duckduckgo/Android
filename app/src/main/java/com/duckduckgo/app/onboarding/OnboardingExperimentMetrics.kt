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

package com.duckduckgo.app.onboarding

import com.duckduckgo.app.onboarding.store.OnboardingStore
import com.duckduckgo.app.onboarding.ui.page.welcome.DownloadReasonSelection
import com.duckduckgo.common.utils.plugins.PluginPoint
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.feature.toggles.api.ConversionWindow
import com.duckduckgo.feature.toggles.api.MetricType
import com.duckduckgo.feature.toggles.api.MetricsPixel
import com.duckduckgo.feature.toggles.api.send
import com.duckduckgo.onboarding.api.OnboardingExperimentTogglePlugin
import dev.zacsweers.metro.ContributesBinding
import javax.inject.Inject

/**
 * Base metrics for every onboarding experiment registered through [OnboardingExperimentTogglePlugin].
 *
 * Every metric sent here is defined in `onboarding_metrics.json5`, next to [OnboardingExperimentMetricsImpl].
 * Per download reason metrics are only sent once the user has picked a reason.
 */
interface OnboardingExperimentMetrics {

    suspend fun fireOnboardingCompletedMetric()

    suspend fun fireDownloadReasonSelectedMetric(reason: DownloadReasonSelection)

    suspend fun fireDefaultBrowserSetMetric()

    /** A web search or a Duck.ai prompt refreshed search retention. */
    suspend fun fireSearchMetrics()

    /** A web search refreshed search retention. */
    suspend fun fireWebSearchMetrics()

    suspend fun fireDuckAiPromptMetrics()

    suspend fun fireAppUseMetrics()
}

/**
 * Keep `onboarding_metrics.json5`, next to this file, in line with the metrics and values sent here.
 * `OnboardingExperimentMetricsImplTest` fails when they drift apart.
 */
@ContributesBinding(AppScope::class)
class OnboardingExperimentMetricsImpl @Inject constructor(
    private val experiments: PluginPoint<OnboardingExperimentTogglePlugin>,
    private val onboardingStore: OnboardingStore,
) : OnboardingExperimentMetrics {

    override suspend fun fireOnboardingCompletedMetric() {
        send("onboarding_completed", MetricType.NORMAL, ONBOARDING_COMPLETED)
        val reason = onboardingStore.getDownloadReason() ?: return
        send("download_reason_onboarding_completed_${reason.pixelToken}", MetricType.NORMAL, ONBOARDING_COMPLETED)
    }

    override suspend fun fireDownloadReasonSelectedMetric(reason: DownloadReasonSelection) {
        send("download_reason_selected_${reason.pixelToken}", MetricType.NORMAL, DOWNLOAD_REASON_SELECTED)
    }

    override suspend fun fireDefaultBrowserSetMetric() {
        send("set_default", MetricType.NORMAL, SET_DEFAULT)
    }

    override suspend fun fireSearchMetrics() {
        val reason = onboardingStore.getDownloadReason() ?: return
        send("download_reason_search_retention_${reason.pixelToken}", MetricType.COUNT_WHEN_IN_WINDOW, DOWNLOAD_REASON_SEARCH)
    }

    override suspend fun fireWebSearchMetrics() {
        send("search_only", MetricType.COUNT_WHEN_IN_WINDOW, SEARCH_ONLY)
        val reason = onboardingStore.getDownloadReason() ?: return
        send("download_reason_search_only_${reason.pixelToken}", MetricType.COUNT_WHEN_IN_WINDOW, DOWNLOAD_REASON_SEARCH)
    }

    override suspend fun fireDuckAiPromptMetrics() {
        val reason = onboardingStore.getDownloadReason() ?: return
        send("download_reason_ai_prompt_${reason.pixelToken}", MetricType.COUNT_WHEN_IN_WINDOW, DOWNLOAD_REASON_AI_PROMPT)
    }

    override suspend fun fireAppUseMetrics() {
        val reason = onboardingStore.getDownloadReason() ?: return
        send("download_reason_app_use_${reason.pixelToken}", MetricType.COUNT_WHEN_IN_WINDOW, DOWNLOAD_REASON_APP_USE)
    }

    private suspend fun send(metric: String, type: MetricType, windowsByValue: Map<String, List<ConversionWindow>>) {
        experiments.getPlugins().forEach { experiment ->
            val toggle = experiment.toggle()
            windowsByValue.forEach { (value, windows) ->
                MetricsPixel(metric = metric, value = value, conversionWindow = windows, toggle = toggle, type = type).send()
            }
        }
    }

    private companion object {
        val D0 = ConversionWindow(lowerWindow = 0, upperWindow = 0)
        val D1 = ConversionWindow(lowerWindow = 1, upperWindow = 1)
        val D0_7 = ConversionWindow(lowerWindow = 0, upperWindow = 7)
        val D1_4 = ConversionWindow(lowerWindow = 1, upperWindow = 4)
        val D5_7 = ConversionWindow(lowerWindow = 5, upperWindow = 7)
        val D8_14 = ConversionWindow(lowerWindow = 8, upperWindow = 14)

        val SEARCH_THRESHOLDS = listOf("4", "6", "11", "21", "30").associateWith { listOf(D5_7, D8_14) }

        val ONBOARDING_COMPLETED = mapOf("1" to listOf(D0, D0_7))
        val DOWNLOAD_REASON_SELECTED = mapOf("1" to listOf(D0))
        val SET_DEFAULT = mapOf("1" to listOf(D0))

        // Same values and windows as the standard `search` metric every experiment gets.
        val SEARCH_ONLY = mapOf("1" to (0..14).map { ConversionWindow(lowerWindow = it, upperWindow = it) } + listOf(D1_4, D5_7, D8_14)) +
            SEARCH_THRESHOLDS
        val DOWNLOAD_REASON_SEARCH = mapOf("1" to listOf(D0, D1, D5_7, D8_14)) + SEARCH_THRESHOLDS
        val DOWNLOAD_REASON_AI_PROMPT = mapOf("1" to listOf(D0, D1, D5_7, D8_14))
        val DOWNLOAD_REASON_APP_USE = mapOf("1" to listOf(D1, D5_7, D8_14))
    }
}
