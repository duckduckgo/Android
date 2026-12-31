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

import com.duckduckgo.codegen.annotations.PriorityKey
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.localmodels.api.LocalModelError
import com.duckduckgo.localmodels.api.LocalModelRequest
import com.duckduckgo.localmodels.api.LocalModelRunEvent
import com.duckduckgo.localmodels.api.LocalModelState
import com.duckduckgo.localmodels.impl.LocalModelEngine
import com.duckduckgo.localmodels.impl.LocalModelEngine.Companion.PRIORITY_LITERT
import dev.zacsweers.metro.ContributesIntoMap
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import javax.inject.Inject

@ContributesIntoMap(AppScope::class)
@PriorityKey(PRIORITY_LITERT)
class LiteRtEngine @Inject constructor() : LocalModelEngine {
    override val id: String = ID

    override val state: StateFlow<LocalModelState> = MutableStateFlow(LocalModelState.Unsupported)

    override fun refresh() = Unit

    override fun setUp() = Unit

    override fun remove() = Unit

    override fun run(request: LocalModelRequest): Flow<LocalModelRunEvent> =
        flowOf(LocalModelRunEvent.Failed(LocalModelError.MODEL_UNAVAILABLE))

    companion object {
        const val ID = "litert"
    }
}
