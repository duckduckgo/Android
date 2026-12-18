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

import androidx.lifecycle.LifecycleOwner
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.lifecycle.MainProcessLifecycleObserver
import com.duckduckgo.codegen.annotations.PriorityKey
import com.duckduckgo.common.utils.ConflatedJob
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.localmodels.api.LocalModel
import com.duckduckgo.localmodels.api.LocalModelError
import com.duckduckgo.localmodels.api.LocalModelRequest
import com.duckduckgo.localmodels.api.LocalModelRunEvent
import com.duckduckgo.localmodels.api.LocalModelRunMetrics
import com.duckduckgo.localmodels.api.LocalModelState
import com.duckduckgo.localmodels.api.LocalModelTask
import com.duckduckgo.localmodels.impl.LocalModelEngine
import com.duckduckgo.localmodels.impl.LocalModelEngine.Companion.PRIORITY_AICORE
import com.duckduckgo.localmodels.impl.LocalModelPrompt
import com.duckduckgo.localmodels.impl.LocalModelPrompts
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.common.GenAiException.ErrorCode
import com.google.mlkit.genai.prompt.Candidate.FinishReason
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import logcat.logcat
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

@SingleIn(AppScope::class)
@PriorityKey(PRIORITY_AICORE)
@ContributesIntoMap(AppScope::class, binding = binding<LocalModelEngine>())
@ContributesIntoSet(AppScope::class, binding = binding<MainProcessLifecycleObserver>())
class AiCoreEngine @Inject constructor(
    private val client: AiCoreClient,
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
    private val dispatcherProvider: DispatcherProvider,
) : LocalModelEngine, MainProcessLifecycleObserver {

    override val id: String = ID

    private val _state = MutableStateFlow<LocalModelState>(LocalModelState.Unsupported)
    override val state: StateFlow<LocalModelState> = _state.asStateFlow()

    private val refreshJob = ConflatedJob()
    private val downloadJob = ConflatedJob()

    @Volatile
    private var lastSetupError: LocalModelError? = null

    @Volatile
    private var inForeground = false

    override fun onStart(owner: LifecycleOwner) {
        inForeground = true
    }

    override fun onStop(owner: LifecycleOwner) {
        inForeground = false
        refreshJob.cancel()
    }

    override fun setUp() {
        if (downloadJob.isActive) return
        val job = appCoroutineScope.launch(dispatcherProvider.io()) {
            if (statusOrNull() == FeatureStatus.DOWNLOADABLE) download()
        }
        downloadJob += job
        job.invokeOnCompletion { refresh() }
    }

    override fun remove() = Unit

    override fun run(request: LocalModelRequest): Flow<LocalModelRunEvent> = flow {
        val prompt = LocalModelPrompts.forRequest(request)
        if (_state.value !is LocalModelState.Ready) {
            emit(LocalModelRunEvent.Failed(LocalModelError.MODEL_UNAVAILABLE))
            return@flow
        }
        val fitted = fit(request, prompt)
        if (fitted == null) {
            emit(LocalModelRunEvent.Failed(LocalModelError.CONTEXT_EXCEEDED))
            return@flow
        }
        val (userMessage, inputTruncated) = fitted
        val start = TimeSource.Monotonic.markNow()
        var firstChunkMs: Long? = null
        var seq = 0
        var last: AiCoreOutput? = null
        client.generate(prompt, userMessage).collect { output ->
            if (output.text.isNotEmpty()) {
                if (firstChunkMs == null) firstChunkMs = start.elapsedNow().inWholeMilliseconds
                emit(LocalModelRunEvent.Chunk(seq++, output.text))
            }
            last = output
        }
        val totalMs = start.elapsedNow().inWholeMilliseconds
        emit(
            LocalModelRunEvent.Completed(
                metrics = LocalModelRunMetrics(
                    timeToFirstWordMs = firstChunkMs ?: totalMs,
                    totalMs = totalMs,
                    loadMs = 0,
                    promptTokens = last?.promptTokens ?: 0,
                    outputTokens = last?.outputTokens ?: 0,
                    inputTruncated = inputTruncated,
                ),
                cutOff = last?.finishReason == FinishReason.MAX_TOKENS,
            ),
        )
    }.catch { e ->
        if (e is CancellationException) throw e
        val error = runErrorFor(e)
        if (error == LocalModelError.MODEL_UNAVAILABLE) refresh()
        emit(LocalModelRunEvent.Failed(error))
    }

    private suspend fun fit(request: LocalModelRequest, prompt: LocalModelPrompt): Pair<String, Boolean>? {
        val budget = client.tokenLimit() - prompt.maxOutputTokens
        var maxChars = budget * CHARS_PER_TOKEN
        repeat(1 + MAX_SHRINKS) {
            val (content, truncated) = LocalModelPrompts.trim(request.content, maxChars)
            val userMessage = LocalModelPrompts.userMessage(prompt, request.instruction, content)
            val tokens = client.countTokens(prompt, userMessage)
            if (tokens <= budget) return userMessage to truncated
            maxChars = (content.length * (budget.toDouble() / tokens) * FIT_SLACK).toInt()
        }
        return null
    }

    private suspend fun download() {
        lastSetupError = null
        try {
            client.download().collect { status ->
                when (status) {
                    is DownloadStatus.DownloadStarted, is DownloadStatus.DownloadProgress -> setState(LocalModelState.Downloading)
                    is DownloadStatus.DownloadFailed -> onDownloadFailed(status.e)
                    else -> Unit
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onDownloadFailed(e)
        }
    }

    private fun onDownloadFailed(e: Exception) {
        logcat { "LocalModels: aicore download failed ${e.javaClass.simpleName}" }
        val error = setupErrorFor(e)
        lastSetupError = error
        setState(LocalModelState.NotSetUp(error))
    }

    override fun refresh() {
        refreshJob += appCoroutineScope.launch(dispatcherProvider.io()) {
            while (true) {
                val status = statusOrNull() ?: break
                setState(stateFor(status) ?: break)
                if (status != FeatureStatus.DOWNLOADING || downloadJob.isActive || !inForeground) break
                delay(DOWNLOADING_POLL_INTERVAL)
            }
        }
    }

    private suspend fun stateFor(status: Int): LocalModelState? = when (status) {
        FeatureStatus.DOWNLOADABLE -> LocalModelState.NotSetUp(lastSetupError)
        FeatureStatus.DOWNLOADING -> LocalModelState.Downloading
        FeatureStatus.AVAILABLE -> readyOrNull()
        else -> LocalModelState.Unsupported
    }

    // A failed check keeps the previous state: reporting Unsupported on a one-off error would make
    // RealLocalModels switch to another engine, and engines must only change when the device's support does.
    private suspend fun readyOrNull(): LocalModelState? = try {
        LocalModelState.Ready(LocalModel(id = client.modelName(), name = MODEL_NAME), TASKS)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logcat { "LocalModels: aicore model name check failed ${e.javaClass.simpleName}" }
        if (e.isModelUnavailable()) LocalModelState.Unsupported else null
    }

    private suspend fun statusOrNull(): Int? = try {
        client.status()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logcat { "LocalModels: aicore status check failed ${e.javaClass.simpleName}" }
        if (e.isModelUnavailable()) FeatureStatus.UNAVAILABLE else null
    }

    private fun Throwable.isModelUnavailable(): Boolean = this is GenAiException && errorCode in MODEL_UNAVAILABLE_CODES

    private fun setState(newState: LocalModelState) {
        if (_state.value == newState) return
        _state.value = newState
        logcat { "LocalModels: aicore state $newState" }
    }

    private fun setupErrorFor(e: Exception): LocalModelError = when {
        e !is GenAiException -> LocalModelError.UNKNOWN
        e.errorCode == ErrorCode.NOT_ENOUGH_DISK_SPACE -> LocalModelError.DISK_FULL
        e.errorCode == ErrorCode.UNKNOWN && e.looksLikeNetworkFailure() -> LocalModelError.NETWORK
        else -> LocalModelError.UNKNOWN
    }

    private fun GenAiException.looksLikeNetworkFailure(): Boolean =
        aiCoreErrorType == AICORE_DOWNLOAD_ERROR_TYPE || message?.contains("Unable to resolve host", ignoreCase = true) == true

    private fun runErrorFor(e: Throwable): LocalModelError = when ((e as? GenAiException)?.errorCode) {
        ErrorCode.REQUEST_PROCESSING_ERROR,
        ErrorCode.RESPONSE_PROCESSING_ERROR,
        ErrorCode.RESPONSE_GENERATION_ERROR,
        -> LocalModelError.REFUSED
        ErrorCode.BUSY,
        ErrorCode.PER_APP_BATTERY_USE_QUOTA_EXCEEDED,
        ErrorCode.BACKGROUND_USE_BLOCKED,
        -> LocalModelError.RATE_LIMITED
        ErrorCode.REQUEST_TOO_LARGE -> LocalModelError.CONTEXT_EXCEEDED
        else -> if (e.isModelUnavailable()) LocalModelError.MODEL_UNAVAILABLE else LocalModelError.UNKNOWN
    }

    companion object {
        const val ID = "aicore"
        private const val MODEL_NAME = "Gemini Nano"
        private val TASKS = setOf(LocalModelTask.SUMMARIZE, LocalModelTask.TITLE)
        private const val CHARS_PER_TOKEN = 3
        private const val MAX_SHRINKS = 3
        private const val FIT_SLACK = 0.95
        private const val AICORE_DOWNLOAD_ERROR_TYPE = 1
        private val DOWNLOADING_POLL_INTERVAL = 10.seconds
        private val MODEL_UNAVAILABLE_CODES = setOf(
            ErrorCode.NOT_AVAILABLE,
            ErrorCode.FEATURE_NOT_FOUND,
            ErrorCode.AICORE_INCOMPATIBLE,
            ErrorCode.NEEDS_SYSTEM_UPDATE,
            ErrorCode.NOT_SUPPORTED,
        )
    }
}
