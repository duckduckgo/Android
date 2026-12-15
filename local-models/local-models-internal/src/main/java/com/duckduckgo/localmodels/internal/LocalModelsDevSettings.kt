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

    override fun forcedEngineId(): StateFlow<String?> = forcedEngineId

    fun setForcedEngineId(engineId: String?) {
        preferences.edit { putString(KEY_FORCED_ENGINE_ID, engineId) }
        forcedEngineId.value = engineId
    }

    private companion object {
        const val FILENAME = "com.duckduckgo.localmodels.internal.dev.settings"
        const val KEY_FORCED_ENGINE_ID = "forced_engine_id"
    }
}
