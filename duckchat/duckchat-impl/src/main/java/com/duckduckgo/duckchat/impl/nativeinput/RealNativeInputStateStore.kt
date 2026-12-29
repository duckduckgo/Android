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

package com.duckduckgo.duckchat.impl.nativeinput

import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.browsermode.api.BrowserModeDataProvider
import com.duckduckgo.browsermode.api.BrowserModeStateHolder
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.duckchat.api.nativeinput.NativeInputState
import com.duckduckgo.duckchat.api.nativeinput.NativeInputStateProvider
import com.duckduckgo.duckchat.api.nativeinput.NativeInputStatePublisher
import com.duckduckgo.duckchat.impl.ui.nativeinput.tabattachment.TabAttachmentRepository
import com.duckduckgo.duckchat.impl.ui.nativeinput.textselection.TextSelectionRepository
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class, binding = binding<NativeInputStateProvider>())
@ContributesBinding(AppScope::class, binding = binding<NativeInputStatePublisher>())
class RealNativeInputStateStore @Inject constructor(
    // Lazy avoids a dependency cycle: TabRepository's impl (TabDataRepository) injects
    // NativeInputStatePublisher to clearTab on tab eviction. Resolving the per-mode
    // repository provider lazily lets Metro construct both without circularity. The
    // lazy is only dereferenced when `state` is collected for the first time.
    private val tabRepositoryProvider: Lazy<BrowserModeDataProvider<TabRepository>>,
    private val browserModeStateHolder: BrowserModeStateHolder,
    private val textSelectionRepository: TextSelectionRepository,
    private val tabAttachmentRepository: TabAttachmentRepository,
    private val chatStateStore: ChatStateStore,
) :
    NativeInputStateProvider,
    NativeInputStatePublisher {

    private val flows = ConcurrentHashMap<String, MutableStateFlow<NativeInputState>>()

    // Mode-transition observer: the cross-activity tab registry must follow the live mode.
    @Suppress("DenyListedApi")
    override val state: Flow<NativeInputState> by lazy {
        browserModeStateHolder.currentMode
            .flatMapLatest { mode -> tabRepositoryProvider.value.forMode(mode).flowSelectedTab }
            .filterNotNull()
            .map { it.tabId }
            .distinctUntilChanged()
            .flatMapLatest { flowFor(it) }
    }

    override fun stateForTab(tabId: String): StateFlow<NativeInputState> = flowFor(tabId)

    override fun publish(tabId: String, state: NativeInputState) {
        flowFor(tabId).value = state
    }

    override fun update(tabId: String, transform: (NativeInputState) -> NativeInputState) {
        flowFor(tabId).update(transform)
    }

    override fun clearTab(tabId: String) {
        flows.remove(tabId)
        textSelectionRepository.clear(tabId)
        tabAttachmentRepository.clear(tabId)
        chatStateStore.clear(tabId)
    }

    override fun clearAll() {
        flows.clear()
        textSelectionRepository.clearAll()
        tabAttachmentRepository.clearAll()
        chatStateStore.clearAll()
    }

    // Seed unpublished tabs with [NativeInputState.zero] only because StateFlow requires an initial
    // value. The native input widget overwrites it on configure, so observers should never see this
    // placeholder in practice.
    private fun flowFor(tabId: String): MutableStateFlow<NativeInputState> =
        flows.computeIfAbsent(tabId) { MutableStateFlow(NativeInputState.zero()) }
}
