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
import com.duckduckgo.common.utils.plugins.PluginPoint
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.localmodels.api.LocalModelError
import com.duckduckgo.localmodels.api.LocalModelRequest
import com.duckduckgo.localmodels.api.LocalModelRunEvent
import com.duckduckgo.localmodels.api.LocalModelState
import com.duckduckgo.localmodels.api.LocalModels
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class RealLocalModels @Inject constructor(
    engines: PluginPoint<LocalModelEngine>,
    engineOverrides: PluginPoint<LocalModelEngineOverride>,
    settingsStore: LocalModelsSettingsStore,
    @AppCoroutineScope appCoroutineScope: CoroutineScope,
) : LocalModels {

    private val orderedEngines = engines.getPlugins().toList()
    private val runMutex = Mutex()

    private val engineStates: Flow<List<LocalModelState>> =
        if (orderedEngines.isEmpty()) {
            flowOf(emptyList())
        } else {
            combine(orderedEngines.map { it.state }) { states -> states.toList() }
        }

    private val forcedEngineId: Flow<String?> = engineOverrides.getPlugins().firstOrNull()?.forcedEngineId() ?: flowOf(null)

    private val selection: StateFlow<Selection?> =
        combine(engineStates, forcedEngineId, settingsStore.settings) { states, forcedId, settings ->
            select(states, forcedId, settings.runtimes)
        }.stateIn(
            appCoroutineScope,
            SharingStarted.Eagerly,
            select(orderedEngines.map { it.state.value }, forcedId = null, runtimes = settingsStore.settings.value.runtimes),
        )

    override val state: StateFlow<LocalModelState> =
        selection
            .map { it?.state ?: LocalModelState.Unsupported }
            .stateIn(appCoroutineScope, SharingStarted.Eagerly, selection.value?.state ?: LocalModelState.Unsupported)

    override fun run(request: LocalModelRequest): Flow<LocalModelRunEvent> = flow {
        runMutex.withLock {
            val engine = selection.value?.engine
            if (engine == null) {
                emit(LocalModelRunEvent.Failed(LocalModelError.MODEL_UNAVAILABLE))
            } else {
                emitAll(engine.run(request))
            }
        }
    }

    override fun refresh() {
        orderedEngines.forEach { it.refresh() }
    }

    override fun setUp() {
        selection.value?.engine?.setUp()
    }

    override fun remove() {
        selection.value?.engine?.remove()
    }

    private fun select(states: List<LocalModelState>, forcedId: String?, runtimes: Set<String>?): Selection? {
        fun isUsable(index: Int) = states[index] != LocalModelState.Unsupported && (runtimes == null || orderedEngines[index].id in runtimes)
        val index = if (forcedId == null) {
            states.indices.firstOrNull(::isUsable) ?: -1
        } else {
            orderedEngines.indexOfFirst { it.id == forcedId }.takeIf { it >= 0 && isUsable(it) } ?: -1
        }
        return if (index < 0) null else Selection(orderedEngines[index], states[index])
    }

    private data class Selection(
        val engine: LocalModelEngine,
        val state: LocalModelState,
    )
}
