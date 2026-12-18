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
    /** The selected engine's state, or [LocalModelState.Unsupported] when the device has none. */
    val state: StateFlow<LocalModelState>

    /**
     * Runs [request] on the selected model. Runs are queued and execute one at a time.
     * Cancel a run by cancelling the coroutine that collects the flow.
     * The flow ends after a single [LocalModelRunEvent.Completed] or [LocalModelRunEvent.Failed]; with no usable model it
     * emits [LocalModelRunEvent.Failed] with [LocalModelError.MODEL_UNAVAILABLE].
     */
    fun run(request: LocalModelRequest): Flow<LocalModelRunEvent>

    /**
     * Checks which models the device can run and their install status. Returns at once; the outcome is reported through [state].
     * Nothing is checked until this is called, so [state] stays [LocalModelState.Unsupported] until then.
     */
    fun refresh()

    /** Starts installing the selected model. Returns at once; progress and the outcome are reported through [state]. */
    fun setUp()

    /** Removes the selected model from the device. Returns at once; the outcome is reported through [state]. */
    fun remove()
}

/** Where the device's on-device model stands. */
sealed interface LocalModelState {
    /** The device has no engine that can run a model. */
    data object Unsupported : LocalModelState

    /** A model can be installed but is not. */
    data class NotSetUp(
        /** Why the last setup attempt failed, or null when none failed. */
        val errorCode: LocalModelError? = null,
    ) : LocalModelState

    /** The model is being installed. */
    data object Downloading : LocalModelState

    /** The model is installed and can run requests. */
    data class Ready(
        /** The installed model. */
        val model: LocalModel,
        /** The tasks this model can run. */
        val tasks: Set<LocalModelTask>,
    ) : LocalModelState
}

/** A model installed on the device. */
data class LocalModel(
    /** Stable identifier of the model. */
    val id: String,
    /** Display name of the model. */
    val name: String,
)

/** The kinds of work a local model can do. */
enum class LocalModelTask { SUMMARIZE, TITLE }

/** One piece of work for the local model. */
data class LocalModelRequest(
    /** The kind of work to do. */
    val task: LocalModelTask,
    /** Which variant of [task] the caller started, such as a summary suggestion, or null for the plain task. */
    val action: String?,
    /** The instruction given to the model. */
    val instruction: String,
    /** The text the model works on. */
    val content: String,
)

/** What a run reports while it executes. */
sealed interface LocalModelRunEvent {
    /** A piece of the model's output. */
    data class Chunk(
        /** Position of this chunk in the output, starting at 0. */
        val seq: Int,
        /** The output text in this chunk. */
        val text: String,
    ) : LocalModelRunEvent

    /** The run finished. No more events follow. */
    data class Completed(
        /** Timing and size figures for the run. */
        val metrics: LocalModelRunMetrics,
        /** True when the output stopped at the model's length limit. */
        val cutOff: Boolean,
    ) : LocalModelRunEvent

    /** The run failed. No more events follow. */
    data class Failed(
        /** Why the run failed. */
        val error: LocalModelError,
    ) : LocalModelRunEvent
}

/** Timing and size figures for a finished run. */
data class LocalModelRunMetrics(
    /** Time from the start of the run to the first output, in milliseconds. */
    val timeToFirstWordMs: Long,
    /** Time the whole run took, in milliseconds. */
    val totalMs: Long,
    /** Time spent loading the model, in milliseconds. */
    val loadMs: Long,
    /** Number of tokens in the input given to the model. */
    val promptTokens: Int,
    /** Number of tokens the model produced. */
    val outputTokens: Int,
    /** True when the content was shortened to fit the model's input limit. */
    val inputTruncated: Boolean,
)

/** Why a run or a setup attempt failed. */
enum class LocalModelError(
    /** Stable string form of the error. */
    val code: String,
) {
    REFUSED("refused"),
    CONTEXT_EXCEEDED("context_exceeded"),
    UNSUPPORTED_LANGUAGE("unsupported_language"),
    MODEL_UNAVAILABLE("model_unavailable"),
    RATE_LIMITED("rate_limited"),
    OUT_OF_MEMORY("out_of_memory"),

    /** Setup only: the model download failed for lack of a network connection. */
    NETWORK("network"),

    /** Setup only: the device has no room for the model. */
    DISK_FULL("disk_full"),
    UNKNOWN("unknown"),
}
