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

package com.duckduckgo.localmodels.internal

import androidx.core.content.edit
import com.duckduckgo.data.store.api.SharedPreferencesProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.localmodels.impl.LocalModelEngineOverride
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@SingleIn(AppScope::class)
@ContributesIntoSet(AppScope::class, binding = binding<LocalModelEngineOverride>())
class LocalModelsDevSettings @Inject constructor(
    private val sharedPreferencesProvider: SharedPreferencesProvider,
) : LocalModelEngineOverride {

    private val preferences by lazy { sharedPreferencesProvider.getSharedPreferences(FILENAME) }
    private val forcedEngineId by lazy { MutableStateFlow(preferences.getString(KEY_FORCED_ENGINE_ID, null)) }
    private val minRamGbOverride by lazy {
        MutableStateFlow(preferences.getInt(KEY_MIN_RAM_GB_OVERRIDE, 0).takeIf { it > 0 })
    }
    private val forceLiteRtEligible by lazy { MutableStateFlow(preferences.getBoolean(KEY_FORCE_LITERT_ELIGIBLE, false)) }

    override fun forcedEngineId(): StateFlow<String?> = forcedEngineId

    fun setForcedEngineId(engineId: String?) {
        preferences.edit { putString(KEY_FORCED_ENGINE_ID, engineId) }
        forcedEngineId.value = engineId
    }

    /** RAM floor in GB that replaces the remote `minRamGb`, or null to use the remote value. */
    fun minRamGbOverride(): StateFlow<Int?> = minRamGbOverride

    fun setMinRamGbOverride(minRamGb: Int?) {
        preferences.edit {
            if (minRamGb == null) remove(KEY_MIN_RAM_GB_OVERRIDE) else putInt(KEY_MIN_RAM_GB_OVERRIDE, minRamGb)
        }
        minRamGbOverride.value = minRamGb
    }

    /** True to skip LiteRT's device checks (ABI, low-RAM device, RAM floor). */
    fun forceLiteRtEligible(): StateFlow<Boolean> = forceLiteRtEligible

    fun setForceLiteRtEligible(force: Boolean) {
        preferences.edit { putBoolean(KEY_FORCE_LITERT_ELIGIBLE, force) }
        forceLiteRtEligible.value = force
    }

    private companion object {
        const val FILENAME = "com.duckduckgo.localmodels.internal.dev.settings"
        const val KEY_FORCED_ENGINE_ID = "forced_engine_id"
        const val KEY_MIN_RAM_GB_OVERRIDE = "min_ram_gb_override"
        const val KEY_FORCE_LITERT_ELIGIBLE = "force_litert_eligible"
    }
}
