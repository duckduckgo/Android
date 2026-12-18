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

package com.duckduckgo.duckchat.impl.localmodels

import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import com.duckduckgo.duckchat.impl.store.DuckChatDataStore
import com.duckduckgo.js.messaging.api.SubscriptionEventData
import com.duckduckgo.localmodels.api.LocalModel
import com.duckduckgo.localmodels.api.LocalModelError
import com.duckduckgo.localmodels.api.LocalModelRequest
import com.duckduckgo.localmodels.api.LocalModelRunEvent
import com.duckduckgo.localmodels.api.LocalModelRunMetrics
import com.duckduckgo.localmodels.api.LocalModelState
import com.duckduckgo.localmodels.api.LocalModelTask
import com.duckduckgo.localmodels.api.LocalModels
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

@SingleIn(AppScope::class)
class LocalModelJsBridge @Inject constructor(
    private val localModels: LocalModels,
    private val duckChatFeature: DuckChatFeature,
    private val dataStore: DuckChatDataStore,
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
    private val dispatcherProvider: DispatcherProvider,
) {

    private data class Page(val tabId: String, val contextual: Boolean)

    private class PageEvent(val page: Page, val event: SubscriptionEventData)

    private data class PageState(val state: String, val errorCode: String? = null) {
        fun toJson(): JSONObject = JSONObject().put(STATE, state).apply { errorCode?.let { put(ERROR_CODE, it) } }
    }

    private inner class Run(
        val page: Page,
        val requestId: String,
    ) {
        lateinit var job: Job

        @Volatile var endsSilently = false

        private val lock = Mutex()
        private var seq = 0
        private val pending = StringBuilder()

        suspend fun execute(request: LocalModelRequest) {
            var end = JSONObject().put(STATUS, STATUS_ERROR).put(ERROR_CODE, LocalModelError.UNKNOWN.code)
            try {
                coroutineScope {
                    var batch: Job? = null
                    localModels.run(request).collect { event ->
                        when (event) {
                            is LocalModelRunEvent.Chunk -> lock.withLock {
                                pending.append(event.text)
                                if (seq == 0 && pending.isNotEmpty()) {
                                    send(end = null)
                                } else if (batch?.isActive != true) {
                                    batch = launch {
                                        delay(BATCH_WINDOW_MS)
                                        // Cancelling an emit a page hasn't taken yet loses that chunk and the done chunk after it.
                                        lock.withLock { if (pending.isNotEmpty()) withContext(NonCancellable) { send(end = null) } }
                                    }
                                }
                            }
                            is LocalModelRunEvent.Completed -> end = JSONObject()
                                .put(STATUS, if (event.cutOff) STATUS_CUT_OFF else STATUS_OK)
                                .put(METRICS, event.metrics.toJson())
                            is LocalModelRunEvent.Failed -> end = JSONObject().put(STATUS, STATUS_ERROR).put(ERROR_CODE, event.error.code)
                        }
                    }
                    batch?.cancel()
                }
                lock.withLock { send(end) }
            } catch (e: CancellationException) {
                if (!endsSilently) withContext(NonCancellable) { lock.withLock { send(JSONObject().put(STATUS, STATUS_CANCELLED)) } }
                throw e
            } finally {
                runs.remove(RunKey(page, requestId), this)
            }
        }

        private suspend fun send(end: JSONObject?) {
            val chunk = (end ?: JSONObject()).put(REQUEST_ID, requestId).put(SEQ, seq).put(TEXT, pending.toString())
            if (end != null) chunk.put(DONE, true)
            pending.clear()
            pageEvents.emit(PageEvent(page, SubscriptionEventData(FEATURE_NAME, SUBSCRIPTION_CHUNK, chunk)))
            seq++
        }
    }

    private data class RunKey(val page: Page, val requestId: String)

    class AccessPrompt(
        val tabId: String,
        val contextual: Boolean,
        private val reply: CompletableDeferred<Boolean?>,
    ) {
        val isOpen: Boolean get() = !reply.isCompleted

        fun answer(install: Boolean) {
            reply.complete(install)
        }

        fun withdraw() {
            reply.complete(null)
        }
    }

    private val runs = ConcurrentHashMap<RunKey, Run>()
    private val openAccessPrompt = MutableStateFlow<AccessPrompt?>(null)
    private val accessLock = Mutex()
    private var accessResult: Deferred<String>? = null
    private val configuredPages: MutableSet<Page> = ConcurrentHashMap.newKeySet()
    private val pageEvents = MutableSharedFlow<PageEvent>()
    private val stateObserved = AtomicBoolean(false)
    private val lastPushedState = AtomicReference<PageState?>(null)

    suspend fun configValue(
        tabId: String,
        contextual: Boolean,
        browserMode: BrowserMode,
    ): JSONObject? {
        if (tabId.isEmpty() || !isOffered(browserMode)) return null
        val engineState = localModels.state.value
        if (engineState is LocalModelState.Unsupported) return null
        val pageState = pageState(engineState, dataStore.isOnDeviceAiEnabled())
        lastPushedState.compareAndSet(null, pageState)
        observeState()
        configuredPages += Page(tabId, contextual)
        val tasks = (engineState as? LocalModelState.Ready)?.tasks ?: LocalModelTask.entries
        return pageState.toJson().apply {
            put(TASKS, JSONArray(tasks.map { it.wireName }))
            (engineState as? LocalModelState.Ready)?.let { put(MODEL, it.model.toJson()) }
        }
    }

    suspend fun startRun(
        params: JSONObject?,
        tabId: String,
        contextual: Boolean,
        browserMode: BrowserMode,
    ): JSONObject {
        if (tabId.isEmpty() || !isOffered(browserMode)) return errorReply(UNAVAILABLE)
        val requestId = params.string(REQUEST_ID)
        val instruction = params.string(INSTRUCTION)
        val content = params.string(CONTENT)
        val task = LocalModelTask.entries.firstOrNull { it.wireName == params.string(TASK) }
        if (requestId.isEmpty() || instruction.isEmpty() || content.isEmpty() || task == null) return errorReply(INVALID_ARGUMENTS)
        val state = localModels.state.value
        if (state !is LocalModelState.Ready || !dataStore.isOnDeviceAiEnabled()) return errorReply(UNAVAILABLE)
        observeState()
        val run = Run(Page(tabId, contextual), requestId)
        val request = LocalModelRequest(task, params.string(ACTION).ifEmpty { null }, instruction, content)
        run.job = appCoroutineScope.launch(dispatcherProvider.io(), start = CoroutineStart.LAZY) { run.execute(request) }
        if (runs.putIfAbsent(RunKey(run.page, requestId), run) != null) {
            run.job.cancel()
            return errorReply(INVALID_ARGUMENTS)
        }
        run.job.start()
        return JSONObject().put(MODEL, state.model.toJson())
    }

    fun cancelRun(
        params: JSONObject?,
        tabId: String,
        contextual: Boolean,
    ): JSONObject {
        runs[RunKey(Page(tabId, contextual), params.string(REQUEST_ID))]?.run { job.cancel() }
        return JSONObject()
    }

    suspend fun requestAccess(
        tabId: String,
        contextual: Boolean,
        browserMode: BrowserMode,
    ): JSONObject {
        if (tabId.isEmpty() || !isOffered(browserMode) || localModels.state.value is LocalModelState.Unsupported) {
            return errorReply(UNAVAILABLE)
        }
        val result = accessLock.withLock {
            accessResult?.takeIf { it.isActive }
                ?: appCoroutineScope.async(dispatcherProvider.io()) { decideAccess(tabId, contextual) }.also { accessResult = it }
        }
        return JSONObject().put(RESULT, result.await())
    }

    fun accessPrompt(
        tabId: String,
        contextual: Boolean,
    ): Flow<AccessPrompt?> =
        openAccessPrompt
            .map { prompt -> prompt?.takeIf { it.tabId == tabId && it.contextual == contextual } }
            .distinctUntilChanged()

    private suspend fun decideAccess(
        tabId: String,
        contextual: Boolean,
    ): String {
        when (localModels.state.value) {
            is LocalModelState.Ready -> if (dataStore.isOnDeviceAiEnabled()) return ALLOWED
            is LocalModelState.Downloading -> if (dataStore.isOnDeviceAiEnabled()) return INSTALLING
            else -> Unit
        }
        if (dataStore.onDeviceAiPromptDismissedCount() >= MAX_ACCESS_PROMPTS) return DECLINED
        val reply = CompletableDeferred<Boolean?>()
        val prompt = AccessPrompt(tabId, contextual, reply)
        openAccessPrompt.value = prompt
        val install = try {
            reply.await()
        } finally {
            openAccessPrompt.compareAndSet(prompt, null)
        }
        when (install) {
            null -> return DECLINED
            false -> {
                dataStore.incrementOnDeviceAiPromptDismissed()
                return DECLINED
            }
            true -> dataStore.setOnDeviceAiEnabled(true)
        }
        if (localModels.state.value is LocalModelState.Ready) return ALLOWED
        localModels.setUp()
        return INSTALLING
    }

    fun events(
        tabId: String,
        contextual: Boolean,
    ): Flow<SubscriptionEventData> {
        val page = Page(tabId, contextual)
        return pageEvents.filter { it.page == page }.map { it.event }
    }

    fun onPageGone(
        tabId: String,
        contextual: Boolean,
    ) {
        val page = Page(tabId, contextual)
        configuredPages -= page
        openAccessPrompt.value?.takeIf { it.tabId == tabId && it.contextual == contextual }?.withdraw()
        runs.values.filter { it.page == page }.forEach { run ->
            run.endsSilently = true
            run.job.cancel()
        }
    }

    private fun isOffered(browserMode: BrowserMode): Boolean =
        browserMode != BrowserMode.FIRE && duckChatFeature.localModels().isEnabled()

    private fun observeState() {
        if (!stateObserved.compareAndSet(false, true)) return
        appCoroutineScope.launch(dispatcherProvider.io()) {
            combine(localModels.state, dataStore.observeOnDeviceAiEnabled(), ::pageState)
                .distinctUntilChanged()
                .collect { state ->
                    if (state.state != READY) runs.values.forEach { it.job.cancel() }
                    if (lastPushedState.getAndSet(state) == state) return@collect
                    val event = SubscriptionEventData(FEATURE_NAME, SUBSCRIPTION_STATE, state.toJson())
                    configuredPages.forEach { page -> pageEvents.emit(PageEvent(page, event)) }
                }
        }
    }

    private fun pageState(
        engineState: LocalModelState,
        optedIn: Boolean,
    ): PageState = when {
        engineState is LocalModelState.Unsupported -> PageState(UNSUPPORTED)
        !optedIn -> PageState(NOT_SET_UP)
        engineState is LocalModelState.NotSetUp -> PageState(NOT_SET_UP, engineState.errorCode?.code)
        engineState is LocalModelState.Downloading -> PageState(DOWNLOADING)
        else -> PageState(READY)
    }

    private val LocalModelTask.wireName: String get() = name.lowercase()

    private fun LocalModel.toJson(): JSONObject = JSONObject().put(ID, id).put(NAME, name)

    private fun LocalModelRunMetrics.toJson(): JSONObject = JSONObject()
        .put("timeToFirstWordMs", timeToFirstWordMs)
        .put("totalMs", totalMs)
        .put("loadMs", loadMs)
        .put("promptTokens", promptTokens)
        .put("outputTokens", outputTokens)
        .put("inputTruncated", inputTruncated)

    private fun JSONObject?.string(key: String): String = (this?.opt(key) as? String).orEmpty()

    private fun errorReply(code: String): JSONObject = JSONObject().put(ERROR, JSONObject().put(MESSAGE, code))

    private companion object {
        const val FEATURE_NAME = "aiChat"
        const val SUBSCRIPTION_STATE = "submitAIChatLocalModelState"
        const val SUBSCRIPTION_CHUNK = "submitAIChatLocalRunChunk"
        const val BATCH_WINDOW_MS = 50L
        const val REQUEST_ID = "requestId"
        const val TASK = "task"
        const val INSTRUCTION = "instruction"
        const val CONTENT = "content"
        const val ACTION = "action"
        const val SEQ = "seq"
        const val TEXT = "text"
        const val DONE = "done"
        const val STATUS = "status"
        const val STATUS_OK = "ok"
        const val STATUS_CUT_OFF = "cut_off"
        const val STATUS_CANCELLED = "cancelled"
        const val STATUS_ERROR = "error"
        const val METRICS = "metrics"
        const val ERROR = "error"
        const val MESSAGE = "message"
        const val UNAVAILABLE = "unavailable"
        const val INVALID_ARGUMENTS = "invalid_arguments"
        const val RESULT = "result"
        const val ALLOWED = "allowed"
        const val INSTALLING = "installing"
        const val DECLINED = "declined"
        const val MAX_ACCESS_PROMPTS = 3
        const val STATE = "state"
        const val ERROR_CODE = "errorCode"
        const val TASKS = "tasks"
        const val MODEL = "model"
        const val ID = "id"
        const val NAME = "name"
        const val UNSUPPORTED = "unsupported"
        const val NOT_SET_UP = "not_set_up"
        const val DOWNLOADING = "downloading"
        const val READY = "ready"
    }
}
