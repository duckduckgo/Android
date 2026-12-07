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
import com.duckduckgo.feature.toggles.api.ConversionWindow
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.FakeMetricsPixelExtension
import com.duckduckgo.feature.toggles.api.MetricType
import com.duckduckgo.feature.toggles.api.MetricType.COUNT_WHEN_IN_WINDOW
import com.duckduckgo.feature.toggles.api.MetricType.NORMAL
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.onboarding.api.OnboardingExperimentTogglePlugin
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import java.io.File

class OnboardingExperimentMetricsImplTest {

    private val fakeMetricsPixelExtension = FakeMetricsPixelExtension()
    private val experimentToggles = FakeFeatureToggleFactory.create(TestExperimentToggles::class.java)
    private val onboardingStore: OnboardingStore = mock()
    private var registeredToggles = listOf(experimentToggles.experimentA())

    private val testee = OnboardingExperimentMetricsImpl(
        experiments = object : PluginPoint<OnboardingExperimentTogglePlugin> {
            override fun getPlugins() = registeredToggles.map { toggle ->
                object : OnboardingExperimentTogglePlugin {
                    override fun toggle() = toggle
                }
            }
        },
        onboardingStore = onboardingStore,
    )

    @Before
    fun setup() {
        fakeMetricsPixelExtension.register()
    }

    @Test
    fun `when onboarding completed with a download reason then sends the completed metrics`() = runTest {
        givenDownloadReason(DownloadReasonSelection.AI_CHAT)

        testee.fireOnboardingCompletedMetric()

        assertSent(
            "onboarding_completed" to Sent(NORMAL, mapOf("1" to listOf(window(0, 0), window(0, 7)))),
            "download_reason_onboarding_completed_ai-chat" to Sent(NORMAL, mapOf("1" to listOf(window(0, 0), window(0, 7)))),
        )
    }

    @Test
    fun `when a download reason is selected then sends the selected metric for it`() = runTest {
        testee.fireDownloadReasonSelectedMetric(DownloadReasonSelection.BLOCK_ADS)

        assertSent("download_reason_selected_ad-blocking" to Sent(NORMAL, mapOf("1" to listOf(window(0, 0)))))
    }

    @Test
    fun `when the default browser is set then sends the set default metric even without a download reason`() = runTest {
        givenDownloadReason(null)

        testee.fireDefaultBrowserSetMetric()

        assertSent("set_default" to Sent(NORMAL, mapOf("1" to listOf(window(0, 0)))))
    }

    @Test
    fun `when search retention refreshes then sends the per reason search retention metric`() = runTest {
        givenDownloadReason(DownloadReasonSelection.NO_AI)

        testee.fireSearchMetrics()

        assertSent("download_reason_search_retention_no-ai" to Sent(COUNT_WHEN_IN_WINDOW, PER_REASON_SEARCH_WINDOWS))
    }

    @Test
    fun `when a web search refreshes retention then sends search only and the per reason search only metric`() = runTest {
        givenDownloadReason(DownloadReasonSelection.NO_AI)

        testee.fireWebSearchMetrics()

        assertSent(
            "search_only" to Sent(COUNT_WHEN_IN_WINDOW, STANDARD_SEARCH_WINDOWS),
            "download_reason_search_only_no-ai" to Sent(COUNT_WHEN_IN_WINDOW, PER_REASON_SEARCH_WINDOWS),
        )
    }

    @Test
    fun `when a duck ai prompt refreshes retention then sends the prompt metric`() = runTest {
        givenDownloadReason(DownloadReasonSelection.SEARCH)

        testee.fireDuckAiPromptMetrics()

        assertSent(
            "download_reason_ai_prompt_search" to Sent(
                COUNT_WHEN_IN_WINDOW,
                mapOf("1" to listOf(window(0, 0), window(1, 1), window(5, 7), window(8, 14))),
            ),
        )
    }

    @Test
    fun `when app use refreshes retention then sends the app use metric`() = runTest {
        givenDownloadReason(DownloadReasonSelection.AI_CHAT)

        testee.fireAppUseMetrics()

        assertSent(
            "download_reason_app_use_ai-chat" to Sent(
                COUNT_WHEN_IN_WINDOW,
                mapOf("1" to listOf(window(1, 1), window(5, 7), window(8, 14))),
            ),
        )
    }

    @Test
    fun `when no download reason is stored then only the unsegmented metrics are sent`() = runTest {
        givenDownloadReason(null)

        testee.fireOnboardingCompletedMetric()
        testee.fireSearchMetrics()
        testee.fireWebSearchMetrics()
        testee.fireDuckAiPromptMetrics()
        testee.fireAppUseMetrics()

        assertEquals(setOf("onboarding_completed", "search_only"), fakeMetricsPixelExtension.sentMetrics.map { it.metric }.toSet())
    }

    @Test
    fun `when two experiments are registered then every metric is sent for each of them`() = runTest {
        registeredToggles = listOf(experimentToggles.experimentA(), experimentToggles.experimentB())

        testee.fireDownloadReasonSelectedMetric(DownloadReasonSelection.SEARCH)

        assertEquals(
            listOf("experimentA", "experimentB"),
            fakeMetricsPixelExtension.sentMetrics.map { it.toggle.featureName().name },
        )
    }

    @Test
    fun `when no experiment is registered then nothing is sent`() = runTest {
        registeredToggles = emptyList()
        givenDownloadReason(DownloadReasonSelection.SEARCH)

        testee.fireOnboardingCompletedMetric()
        testee.fireDownloadReasonSelectedMetric(DownloadReasonSelection.SEARCH)
        testee.fireSearchMetrics()
        testee.fireWebSearchMetrics()
        testee.fireDuckAiPromptMetrics()
        testee.fireAppUseMetrics()

        assertTrue(fakeMetricsPixelExtension.sentMetrics.isEmpty())
    }

    @Test
    fun `the metrics template defines exactly the metrics and values that are sent`() = runTest {
        DownloadReasonSelection.entries.forEach { reason ->
            givenDownloadReason(reason)
            testee.fireOnboardingCompletedMetric()
            testee.fireDownloadReasonSelectedMetric(reason)
            testee.fireDefaultBrowserSetMetric()
            testee.fireSearchMetrics()
            testee.fireWebSearchMetrics()
            testee.fireDuckAiPromptMetrics()
            testee.fireAppUseMetrics()
        }
        val sent = fakeMetricsPixelExtension.sentMetrics.map { it.metric to it.value }.toSet()

        val defined = readTemplate().flatMap { (metric, definition) -> (definition["enum"] as List<*>).map { metric to it as String } }.toSet()

        assertEquals("sent but not defined in the template", emptySet<Pair<String, String>>(), sent - defined)
        assertEquals("defined in the template but never sent", emptySet<Pair<String, String>>(), defined - sent)
    }

    private fun givenDownloadReason(reason: DownloadReasonSelection?) {
        whenever(onboardingStore.getDownloadReason()).thenReturn(reason)
    }

    private fun assertSent(vararg expected: Pair<String, Sent>) {
        val actual = fakeMetricsPixelExtension.sentMetrics.groupBy { it.metric }.mapValues { (_, pixels) ->
            Sent(
                type = pixels.map { it.type }.distinct().single(),
                windowsByValue = pixels.associate { it.value to it.conversionWindow },
            )
        }
        assertEquals(expected.toMap(), actual)
    }

    private fun readTemplate(): Map<String, Map<String, Any>> {
        val type = Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
        val adapter = Moshi.Builder().build().adapter<Map<String, Map<String, Any>>>(type).lenient()
        return adapter.fromJson(File("src/main/java/com/duckduckgo/app/onboarding/onboarding_metrics.json5").readText())!!
    }

    private data class Sent(val type: MetricType, val windowsByValue: Map<String, List<ConversionWindow>>)

    interface TestExperimentToggles {
        @Toggle.DefaultValue(Toggle.DefaultFeatureValue.FALSE)
        fun self(): Toggle

        @Toggle.DefaultValue(Toggle.DefaultFeatureValue.FALSE)
        fun experimentA(): Toggle

        @Toggle.DefaultValue(Toggle.DefaultFeatureValue.FALSE)
        fun experimentB(): Toggle
    }

    private companion object {
        fun window(lower: Int, upper: Int) = ConversionWindow(lowerWindow = lower, upperWindow = upper)

        val SEARCH_THRESHOLD_WINDOWS = listOf("4", "6", "11", "21", "30").associateWith { listOf(window(5, 7), window(8, 14)) }

        val STANDARD_SEARCH_WINDOWS = mapOf(
            "1" to (0..14).map { window(it, it) } + listOf(window(1, 4), window(5, 7), window(8, 14)),
        ) + SEARCH_THRESHOLD_WINDOWS

        val PER_REASON_SEARCH_WINDOWS = mapOf(
            "1" to listOf(window(0, 0), window(1, 1), window(5, 7), window(8, 14)),
        ) + SEARCH_THRESHOLD_WINDOWS
    }
}
