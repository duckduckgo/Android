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

package com.duckduckgo.localmodels.impl

import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.localmodels.api.LocalModelsConfig
import com.squareup.moshi.Moshi
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@SingleIn(AppScope::class)
class LocalModelsSettingsStore @Inject constructor(
    config: LocalModelsConfig,
    @AppCoroutineScope appCoroutineScope: CoroutineScope,
) {
    val settings: StateFlow<LocalModelsSettings> =
        config.settings
            .map(::parse)
            .stateIn(appCoroutineScope, SharingStarted.Eagerly, DISABLED)

    companion object {
        const val DEFAULT_MIN_RAM_GB = 8

        private val DEFAULTS = LocalModelsSettings(enabled = true, runtimes = null, minRamGb = DEFAULT_MIN_RAM_GB, models = emptyMap())

        // No engine may run while the feature is off or before the first read, so a remote kill switch holds from launch.
        private val DISABLED = DEFAULTS.copy(enabled = false, runtimes = emptySet())
        private val SHA256 = Regex("^[0-9a-fA-F]{64}$")
        private val jsonAdapter = Moshi.Builder().build().adapter(Any::class.java)

        fun parse(json: String?): LocalModelsSettings {
            if (json == null) return DISABLED
            val root = runCatching { jsonAdapter.fromJson(json) }.getOrNull() as? Map<*, *>
                ?: return DEFAULTS
            return LocalModelsSettings(
                enabled = true,
                runtimes = (root["runtimes"] as? List<*>)?.takeIf { list -> list.all { it is String } }?.map { it as String }?.toSet(),
                minRamGb = (root["minRamGb"] as? Number)?.toInt()?.takeIf { it > 0 } ?: DEFAULT_MIN_RAM_GB,
                models = (root["models"] as? Map<*, *>).orEmpty().mapNotNull { (engineId, spec) ->
                    val modelSpec = (spec as? Map<*, *>)?.let(::parseModelSpec) ?: return@mapNotNull null
                    (engineId as String) to modelSpec
                }.toMap(),
            )
        }

        private fun parseModelSpec(spec: Map<*, *>): LocalModelSpec? {
            val url = spec["url"] as? String ?: return null
            val bytes = (spec["bytes"] as? Number)?.toLong() ?: return null
            val sha256 = spec["sha256"] as? String ?: return null
            if (!url.startsWith("https://") || bytes <= 0 || !SHA256.matches(sha256)) return null
            return LocalModelSpec(
                id = spec["id"] as? String ?: return null,
                name = spec["name"] as? String ?: return null,
                bytes = bytes,
                url = url,
                sha256 = sha256,
            )
        }
    }
}
