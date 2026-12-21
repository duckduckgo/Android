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

import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.statistics.api.AtbLifecyclePlugin
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject

@ContributesIntoSet(AppScope::class)
class OnboardingExperimentRetentionAtbPlugin @Inject constructor(
    private val onboardingExperimentMetrics: OnboardingExperimentMetrics,
    private val dispatcherProvider: DispatcherProvider,
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
) : AtbLifecyclePlugin {

    override fun onSearchRetentionAtbRefreshed(oldAtb: String, newAtb: String) {
        fire { fireSearchMetrics() }
    }

    override fun onWebSearchRetentionAtbRefreshed(oldAtb: String, newAtb: String) {
        fire { fireWebSearchMetrics() }
    }

    override fun onDuckAiRetentionAtbRefreshed(oldAtb: String, newAtb: String, metadata: Map<String, String?>) {
        fire { fireDuckAiPromptMetrics() }
    }

    override fun onAppRetentionAtbRefreshed(oldAtb: String, newAtb: String) {
        fire { fireAppUseMetrics() }
    }

    private fun fire(metrics: suspend OnboardingExperimentMetrics.() -> Unit) {
        appCoroutineScope.launch(dispatcherProvider.io()) { onboardingExperimentMetrics.metrics() }
    }
}
