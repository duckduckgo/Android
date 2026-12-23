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

package com.duckduckgo.app.dev.settings.compose

import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject

interface ComposeReferenceRepository {
    suspend fun savedNames(): List<String>

    suspend fun saveName(name: String)

    suspend fun items(): List<String>
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class RealComposeReferenceRepository @Inject constructor() : ComposeReferenceRepository {

    private val savedNames = MutableStateFlow<List<String>>(emptyList())

    override suspend fun savedNames(): List<String> {
        delay(LOAD_DELAY_MS)
        return savedNames.value
    }

    override suspend fun saveName(name: String) {
        savedNames.update { names -> names + name }
    }

    override suspend fun items(): List<String> {
        delay(LOAD_DELAY_MS)
        return List(ITEM_COUNT) { index -> "Item ${index + 1}" }
    }

    private companion object {
        const val LOAD_DELAY_MS = 300L
        const val ITEM_COUNT = 60
    }
}
