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

import com.duckduckgo.common.test.CoroutineTestRule
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoMoreInteractions

class OnboardingExperimentRetentionAtbPluginTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val metrics: OnboardingExperimentMetrics = mock()

    private val testee = OnboardingExperimentRetentionAtbPlugin(
        onboardingExperimentMetrics = metrics,
        dispatcherProvider = coroutineRule.testDispatcherProvider,
        appCoroutineScope = coroutineRule.testScope,
    )

    @Test
    fun `when search retention refreshes then search metrics are fired`() = runTest {
        testee.onSearchRetentionAtbRefreshed("v1-1", "v1-2")

        verify(metrics).fireSearchMetrics()
        verifyNoMoreInteractions(metrics)
    }

    @Test
    fun `when a web search refreshes retention then web search metrics are fired`() = runTest {
        testee.onWebSearchRetentionAtbRefreshed("v1-1", "v1-2")

        verify(metrics).fireWebSearchMetrics()
        verifyNoMoreInteractions(metrics)
    }

    @Test
    fun `when duck ai retention refreshes then duck ai prompt metrics are fired`() = runTest {
        testee.onDuckAiRetentionAtbRefreshed("v1-1", "v1-2", emptyMap())

        verify(metrics).fireDuckAiPromptMetrics()
        verifyNoMoreInteractions(metrics)
    }

    @Test
    fun `when app retention refreshes then app use metrics are fired`() = runTest {
        testee.onAppRetentionAtbRefreshed("v1-1", "v1-2")

        verify(metrics).fireAppUseMetrics()
        verifyNoMoreInteractions(metrics)
    }
}
