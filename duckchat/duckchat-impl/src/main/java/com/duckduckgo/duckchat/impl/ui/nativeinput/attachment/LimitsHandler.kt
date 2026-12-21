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

package com.duckduckgo.duckchat.impl.ui.nativeinput.attachment

import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.duckchat.impl.models.AIChatAttachmentUsage
import com.duckduckgo.duckchat.impl.nativeinput.ChatStateStore
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

/**
 * Attachments the Duck.ai frontend reports as already used in a conversation, keyed like [ChatStateStore]
 * (the tab id, or [ChatStateStore.contextualKey] for the contextual sheet) so one chat's usage never counts
 * against another's limits.
 */
interface LimitsHandler {
    fun usageFor(key: String): StateFlow<AIChatAttachmentUsage>
    fun setUsage(key: String, usage: AIChatAttachmentUsage)

    /** A new chat starts on [key]. */
    fun reset(key: String)

    /** The tab is gone: drops its own and its contextual sheet's usage. */
    fun clearTab(tabId: String)
    fun clearAll()
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class, binding = binding<LimitsHandler>())
class RealLimitsHandler @Inject constructor() : LimitsHandler {

    private val flows = ConcurrentHashMap<String, MutableStateFlow<AIChatAttachmentUsage>>()

    override fun usageFor(key: String): StateFlow<AIChatAttachmentUsage> = flowFor(key)

    override fun setUsage(key: String, usage: AIChatAttachmentUsage) {
        flowFor(key).value = usage
    }

    override fun reset(key: String) {
        flows[key]?.value = AIChatAttachmentUsage()
    }

    // Collectors keep the removed flow, so zero it first or a bound input would keep counting the closed chat.
    override fun clearTab(tabId: String) {
        listOf(tabId, ChatStateStore.contextualKey(tabId)).forEach { key -> flows.remove(key)?.value = AIChatAttachmentUsage() }
    }

    override fun clearAll() {
        flows.values.forEach { it.value = AIChatAttachmentUsage() }
        flows.clear()
    }

    private fun flowFor(key: String): MutableStateFlow<AIChatAttachmentUsage> =
        flows.computeIfAbsent(key) { MutableStateFlow(AIChatAttachmentUsage()) }
}
