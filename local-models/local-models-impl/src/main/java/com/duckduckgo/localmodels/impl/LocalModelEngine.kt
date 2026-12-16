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

import com.duckduckgo.codegen.annotations.ContributesPluginPoint
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.localmodels.api.LocalModelRequest
import com.duckduckgo.localmodels.api.LocalModelRunEvent
import com.duckduckgo.localmodels.api.LocalModelState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * One way to run a model on the device. Contribute with `@ContributesIntoMap(AppScope::class)` and a `@PriorityKey`;
 * the first engine in priority order whose [state] is not [LocalModelState.Unsupported] is the one used.
 */
interface LocalModelEngine {
    val id: String
    val state: StateFlow<LocalModelState>

    fun refresh()

    fun setUp()

    fun remove()

    fun run(request: LocalModelRequest): Flow<LocalModelRunEvent>

    companion object {
        const val PRIORITY_AICORE = 100
        const val PRIORITY_LITERT = 200
    }
}

@ContributesPluginPoint(scope = AppScope::class, boundType = LocalModelEngine::class)
private interface LocalModelEnginePluginPoint
