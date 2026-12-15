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
import com.duckduckgo.localmodels.api.LocalModelState
import com.duckduckgo.localmodels.api.LocalModelTask
import com.duckduckgo.localmodels.api.LocalModels
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject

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
            (engineState as? LocalModelState.Ready)?.let { put(MODEL, JSONObject().put(ID, it.model.id).put(NAME, it.model.name)) }
        }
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
        configuredPages -= Page(tabId, contextual)
    }

    private fun isOffered(browserMode: BrowserMode): Boolean =
        browserMode != BrowserMode.FIRE && duckChatFeature.localModels().isEnabled()

    private fun observeState() {
        if (!stateObserved.compareAndSet(false, true)) return
        appCoroutineScope.launch(dispatcherProvider.io()) {
            combine(localModels.state, dataStore.observeOnDeviceAiEnabled(), ::pageState)
                .distinctUntilChanged()
                .collect { state ->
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

    private companion object {
        const val FEATURE_NAME = "aiChat"
        const val SUBSCRIPTION_STATE = "submitAIChatLocalModelState"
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
