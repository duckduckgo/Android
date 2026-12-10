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

package com.duckduckgo.webscriptlets.impl

import androidx.lifecycle.LifecycleOwner
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkManager
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.feature.toggles.api.Toggle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class WebScriptletsDownloadWorkerSchedulerTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val workManager: WorkManager = mock()

    private val enabledFlow = MutableStateFlow(true)
    private val settingsFlow = MutableStateFlow<WebScriptletsSettings?>(null)

    private val selfToggle: Toggle = mock {
        on { enabled() } doReturn enabledFlow
    }
    private val feature: WebScriptletsFeature = mock {
        on { self() } doReturn selfToggle
    }
    private val configProvider: WebScriptletsConfigProvider = mock {
        on { settings } doReturn settingsFlow
    }
    private val lifecycleOwner: LifecycleOwner = mock()

    private val settings = WebScriptletsSettings(
        version = "2026.12.8",
        scriptlets = mapOf(MAIN_SCRIPTLET_FILE to WebScriptletEntry(url = "https://cdn.example/main.js", signature = "sig")),
        rules = listOf(WebScriptletRule(scriptlet = "fix", domains = listOf("example.com"))),
    )

    private fun startScheduler() {
        WebScriptletsDownloadWorkerScheduler(
            workManager = workManager,
            configProvider = configProvider,
            feature = feature,
            appScope = coroutineRule.testScope,
            dispatchers = coroutineRule.testDispatcherProvider,
        ).onCreate(lifecycleOwner)
    }

    @Test
    fun whenEnabledAndSettingsArePresentThenWorkIsEnqueued() {
        settingsFlow.value = settings

        startScheduler()

        verifyEnqueued(times = 1)
    }

    @Test
    fun whenFeatureIsOffThenWorkIsNotEnqueued() {
        enabledFlow.value = false
        settingsFlow.value = settings

        startScheduler()

        verifyEnqueued(times = 0)
    }

    @Test
    fun whenSettingsAreNullThenWorkIsNotEnqueued() {
        startScheduler()

        verifyEnqueued(times = 0)
    }

    @Test
    fun whenFeatureTurnsOnThenWorkIsEnqueued() {
        enabledFlow.value = false
        settingsFlow.value = settings
        startScheduler()

        enabledFlow.value = true

        verifyEnqueued(times = 1)
    }

    @Test
    fun whenVersionChangesThenWorkIsEnqueuedAgain() {
        settingsFlow.value = settings
        startScheduler()

        settingsFlow.value = settings.copy(version = "2026.12.9")

        verifyEnqueued(times = 2)
    }

    @Test
    fun whenOnlyRulesChangeThenWorkIsNotEnqueuedAgain() {
        settingsFlow.value = settings
        startScheduler()

        settingsFlow.value = settings.copy(rules = listOf(WebScriptletRule(scriptlet = "other", domains = listOf("*"))))

        verifyEnqueued(times = 1)
    }

    private fun verifyEnqueued(times: Int) {
        if (times == 0) {
            verify(workManager, never()).enqueueUniqueWork(any(), any(), any<OneTimeWorkRequest>())
        } else {
            verify(workManager, times(times)).enqueueUniqueWork(
                eq(WebScriptletsDownloadWorkerScheduler.WORK_NAME),
                any(),
                any<OneTimeWorkRequest>(),
            )
        }
    }
}
