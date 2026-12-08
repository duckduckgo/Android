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
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.lifecycle.MainProcessLifecycleObserver
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.privacy.config.api.PrivacyConfigCallbackPlugin
import com.squareup.moshi.Json
import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import logcat.LogPriority.WARN
import logcat.asLog
import logcat.logcat
import javax.inject.Inject

data class WebScriptletsSettings(
    @field:Json(name = "version")
    val version: String,
    @field:Json(name = "scriptlets")
    val scriptlets: Map<String, WebScriptletEntry>,
    @field:Json(name = "rules")
    val rules: List<WebScriptletRule>? = null,
) {
    fun bundle(): WebScriptletsBundle = WebScriptletsBundle(version = version, scriptlets = scriptlets)
}

/**
 * The downloadable part of the settings, which changes only when a new bundle is published.
 */
data class WebScriptletsBundle(
    @field:Json(name = "version")
    val version: String,
    @field:Json(name = "scriptlets")
    val scriptlets: Map<String, WebScriptletEntry>,
)

data class WebScriptletEntry(
    @field:Json(name = "url")
    val url: String,
    @field:Json(name = "signature")
    val signature: String,
)

interface WebScriptletsConfigProvider {
    val settings: StateFlow<WebScriptletsSettings?>
}

@SingleIn(AppScope::class)
@ContributesBinding(scope = AppScope::class, binding = binding<WebScriptletsConfigProvider>())
@ContributesIntoSet(scope = AppScope::class, binding = binding<PrivacyConfigCallbackPlugin>())
@ContributesIntoSet(scope = AppScope::class, binding = binding<MainProcessLifecycleObserver>())
class RealWebScriptletsConfigProvider @Inject constructor(
    private val feature: WebScriptletsFeature,
    @AppCoroutineScope private val appScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
) : WebScriptletsConfigProvider, PrivacyConfigCallbackPlugin, MainProcessLifecycleObserver {

    private val settingsAdapter by lazy { buildJsonAdapter() }
    private val settingsFlow = MutableStateFlow<WebScriptletsSettings?>(null)
    private var refreshJob: Job? = null

    override val settings: StateFlow<WebScriptletsSettings?> = settingsFlow.asStateFlow()

    override fun onCreate(owner: LifecycleOwner) {
        refresh()
    }

    override fun onPrivacyConfigDownloaded() {
        refresh()
    }

    private fun refresh() {
        refreshJob?.cancel()
        refreshJob = appScope.launch(dispatchers.io()) {
            val parsed = parseSettings()
            ensureActive()
            settingsFlow.value = parsed
        }
    }

    private fun parseSettings(): WebScriptletsSettings? {
        val settingsJson = feature.self().getSettings() ?: return null
        return runCatching { settingsAdapter.fromJson(settingsJson) }
            .onFailure { logcat(WARN) { "WebScriptlets: failed to parse settings: ${it.asLog()}" } }
            .getOrNull()
            ?.takeIf { it.version.isNotEmpty() }
    }

    private fun buildJsonAdapter(): JsonAdapter<WebScriptletsSettings> {
        val moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
        return moshi.adapter(WebScriptletsSettings::class.java)
    }
}
