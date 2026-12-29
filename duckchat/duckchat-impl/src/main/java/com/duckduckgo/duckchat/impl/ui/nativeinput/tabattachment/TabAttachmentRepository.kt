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

package com.duckduckgo.duckchat.impl.ui.nativeinput.tabattachment

import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import com.duckduckgo.duckchat.impl.feature.maxTabAttachments
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

/** A browser tab attached to a prompt. [title] and [url] are only what the chip shows; the page is read when the prompt is sent. */
data class TabAttachment(
    val tabId: String,
    val title: String,
    val url: String,
)

/** The tabs attached to each native input, keyed by the id of the tab the input sits on. */
interface TabAttachmentRepository {
    fun attachments(inputTabId: String): StateFlow<List<TabAttachment>>

    /** @return false when the tab is already attached, the limit is reached or tab attachments are disabled. */
    fun add(inputTabId: String, attachment: TabAttachment): Boolean
    fun remove(inputTabId: String, tabId: String)
    fun consume(inputTabId: String): List<TabAttachment>

    /** Forgets the closed tab [inputTabId]: the attachments of its input, and the tab itself wherever it is attached. */
    fun clear(inputTabId: String)
    fun clearAll()

    /** How many tabs one message can carry. */
    fun limit(): Int
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class RealTabAttachmentRepository @Inject constructor(
    private val duckChatFeature: DuckChatFeature,
) : TabAttachmentRepository {

    private val attachments = ConcurrentHashMap<String, MutableStateFlow<List<TabAttachment>>>()

    override fun attachments(inputTabId: String): StateFlow<List<TabAttachment>> = getFlow(inputTabId)

    override fun add(inputTabId: String, attachment: TabAttachment): Boolean {
        if (!duckChatFeature.chatTabAttachments().isEnabled()) return false
        val limit = limit()
        var added = false
        getFlow(inputTabId).update { existing ->
            added = existing.size < limit && existing.none { it.tabId == attachment.tabId }
            if (added) existing + attachment else existing
        }
        return added
    }

    override fun remove(inputTabId: String, tabId: String) {
        getFlow(inputTabId).update { existing -> existing.filterNot { it.tabId == tabId } }
    }

    override fun consume(inputTabId: String): List<TabAttachment> = getFlow(inputTabId).getAndUpdate { emptyList() }

    override fun clear(inputTabId: String) {
        attachments.remove(inputTabId)?.value = emptyList()
        attachments.values.forEach { flow -> flow.update { existing -> existing.filterNot { it.tabId == inputTabId } } }
    }

    override fun clearAll() {
        attachments.keys.forEach { attachments.remove(it)?.value = emptyList() }
    }

    override fun limit(): Int = duckChatFeature.maxTabAttachments()

    private fun getFlow(inputTabId: String): MutableStateFlow<List<TabAttachment>> =
        attachments.computeIfAbsent(inputTabId) { MutableStateFlow(emptyList()) }
}
