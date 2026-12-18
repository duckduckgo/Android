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
    @AppCoroutineScope appCoroutineScope: CoroutineScope,
) : LocalModels {

    private val orderedEngines = engines.getPlugins().toList()
    private val runMutex = Mutex()

    private val selection: StateFlow<Selection?> =
        if (orderedEngines.isEmpty()) {
            flowOf(null)
        } else {
            combine(orderedEngines.map { it.state }) { states -> select(states.toList()) }
        }.stateIn(appCoroutineScope, SharingStarted.Eagerly, select(orderedEngines.map { it.state.value }))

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

    private fun select(states: List<LocalModelState>): Selection? {
        val index = states.indexOfFirst { it != LocalModelState.Unsupported }
        return if (index < 0) null else Selection(orderedEngines[index], states[index])
    }

    private data class Selection(
        val engine: LocalModelEngine,
        val state: LocalModelState,
    )
}
