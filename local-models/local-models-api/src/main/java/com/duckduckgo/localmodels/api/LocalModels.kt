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

package com.duckduckgo.localmodels.api

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Runs AI tasks on a model that lives on the device.
 *
 * The device's best available engine is picked for you; [state] reports that engine, or [LocalModelState.Unsupported]
 * when the device has none. This module has no feature flag: callers decide when to use it.
 */
interface LocalModels {
    val state: StateFlow<LocalModelState>

    /**
     * Runs [request] on the selected model. Runs are queued and execute one at a time.
     * Cancel a run by cancelling the coroutine that collects the flow.
     * The flow ends after a single [LocalModelRunEvent.Completed] or [LocalModelRunEvent.Failed]; with no usable model it
     * emits [LocalModelRunEvent.Failed] with [LocalModelError.MODEL_UNAVAILABLE].
     */
    fun run(request: LocalModelRequest): Flow<LocalModelRunEvent>

    /** Starts installing the selected model. Returns at once; progress and the outcome are reported through [state]. */
    fun setUp()

    /** Removes the selected model from the device. Returns at once; the outcome is reported through [state]. */
    fun remove()
}

sealed interface LocalModelState {
    data object Unsupported : LocalModelState

    data class NotSetUp(val errorCode: LocalModelError? = null) : LocalModelState

    data object Downloading : LocalModelState

    data class Ready(
        val model: LocalModel,
        val tasks: Set<LocalModelTask>,
    ) : LocalModelState
}

data class LocalModel(
    val id: String,
    val name: String,
)

enum class LocalModelTask { SUMMARIZE, TITLE }

data class LocalModelRequest(
    val task: LocalModelTask,
    val action: String?,
    val instruction: String,
    val content: String,
)

sealed interface LocalModelRunEvent {
    data class Chunk(
        val seq: Int,
        val text: String,
    ) : LocalModelRunEvent

    data class Completed(
        val metrics: LocalModelRunMetrics,
        val cutOff: Boolean,
    ) : LocalModelRunEvent

    data class Failed(val error: LocalModelError) : LocalModelRunEvent
}

data class LocalModelRunMetrics(
    val timeToFirstWordMs: Long,
    val totalMs: Long,
    val loadMs: Long,
    val promptTokens: Int,
    val outputTokens: Int,
    val inputTruncated: Boolean,
)

enum class LocalModelError(val code: String) {
    REFUSED("refused"),
    CONTEXT_EXCEEDED("context_exceeded"),
    UNSUPPORTED_LANGUAGE("unsupported_language"),
    MODEL_UNAVAILABLE("model_unavailable"),
    RATE_LIMITED("rate_limited"),
    OUT_OF_MEMORY("out_of_memory"),
    UNKNOWN("unknown"),
}
