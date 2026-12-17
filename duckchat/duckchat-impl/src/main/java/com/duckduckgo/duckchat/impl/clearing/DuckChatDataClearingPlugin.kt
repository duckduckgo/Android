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

package com.duckduckgo.duckchat.impl.clearing

import androidx.core.net.toUri
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.browsermode.api.FireMode
import com.duckduckgo.browsermode.api.FireModeAvailability
import com.duckduckgo.common.utils.CurrentTimeProvider
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.dataclearing.api.plugin.ClearableData
import com.duckduckgo.dataclearing.api.plugin.DataClearingPlugin
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.duckchat.api.DuckChat
import com.duckduckgo.duckchat.api.toChatIdOrNull
import com.duckduckgo.duckchat.impl.repository.DuckChatFeatureRepository
import com.duckduckgo.duckchat.impl.sync.DuckChatSyncRepository
import com.duckduckgo.duckchat.store.impl.DuckAiChatStore
import com.duckduckgo.sync.api.engine.SyncEngine
import dev.zacsweers.metro.ContributesIntoSet
import kotlinx.coroutines.withContext
import logcat.logcat
import javax.inject.Inject

@ContributesIntoSet(AppScope::class)
class DuckChatDataClearingPlugin @Inject constructor(
    private val duckChatDeleter: DuckChatDeleter,
    @param:FireMode private val fireChatStore: DuckAiChatStore,
    private val fireModeAvailability: FireModeAvailability,
    private val duckChatSyncRepository: DuckChatSyncRepository,
    private val syncEngine: SyncEngine,
    private val duckChat: DuckChat,
    private val currentTimeProvider: CurrentTimeProvider,
    private val duckChatFeatureRepository: DuckChatFeatureRepository,
    private val dispatchers: DispatcherProvider,
) : DataClearingPlugin {

    override suspend fun onClearData(types: Set<ClearableData>) {
        types.forEach { type ->
            when (type) {
                is ClearableData.DuckChats.All -> BrowserMode.entries.forEach { deleteAllForMode(it) }
                is ClearableData.DuckChats.AllForMode -> deleteAllForMode(type.mode)
                is ClearableData.DuckChats.SelectedForMode -> deleteSelectedForMode(type.chatUrls, type.mode)
                else -> { /* not handled by this plugin */ }
            }
        }
    }

    private suspend fun deleteAllForMode(mode: BrowserMode) {
        when (mode) {
            BrowserMode.REGULAR -> deleteAllRegularChats()
            BrowserMode.FIRE -> if (fireModeAvailability.isAvailable()) {
                // Fire deletions bypass the DuckChatDeleter chain deliberately, see DuckChatDeleter's documentation
                fireChatStore.deleteAllChats()
            }
        }
    }

    private suspend fun deleteSelectedForMode(chatUrls: Set<String>, mode: BrowserMode) {
        when (mode) {
            BrowserMode.REGULAR -> deleteSelectedRegular(chatUrls)
            BrowserMode.FIRE -> if (fireModeAvailability.isAvailable()) {
                chatUrls.forEach { url ->
                    url.toUri().toChatIdOrNull(duckChat)?.let { fireChatStore.deleteChat(it) }
                }
            }
        }
    }

    private suspend fun deleteAllRegularChats() {
        logcat { "DuckChatDataClearingPlugin: deleting all chats" }
        val deleted = duckChatDeleter.deleteAllChats()
        if (deleted) {
            // FIXME: This duplicates the background-aware timestamp logic from DuckAiChatDeletionListenerImpl.
            //  When the fire button triggers an automatic clear (e.g. clear-on-exit via DataClearingWorker), the
            //  sync timestamp should reflect when the user backgrounded the app, not when the clearing actually
            //  executed (which could be significantly later). The background timestamp is persisted to disk by
            //  DuckAiChatDeletionListenerImpl.onStop() and survives process restarts.
            //  Ideally, the timestamp recording should live in a single place, but clearDuckAiChatsOnly() in
            //  ClearPersonalDataAction already records via the DuckAiChatDeletionListener, so this plugin must
            //  also be background-aware to avoid overwriting the correct timestamp with a stale one.
            val timestamp = duckChatFeatureRepository.getAppBackgroundTimestamp() ?: currentTimeProvider.currentTimeMillis()
            duckChatSyncRepository.recordDuckAiChatsDeleted(timestamp, BrowserMode.REGULAR)
            duckChatSyncRepository.clearPendingChatDeletions()
            duckChatSyncRepository.clearPendingChatUpdates()
            triggerSync()
        }
    }

    private suspend fun deleteSelectedRegular(chatUrls: Set<String>) {
        logcat { "DuckChatDataClearingPlugin: deleting ${chatUrls.size} selected chat(s)" }
        if (chatUrls.isEmpty()) return
        var anyDeleted = false
        chatUrls.forEach { chatUrl ->
            val chatId = chatUrl.toUri().toChatIdOrNull(duckChat) ?: return@forEach
            if (duckChatDeleter.deleteChat(chatId)) {
                duckChatSyncRepository.recordSingleChatDeletion(chatId, BrowserMode.REGULAR)
                anyDeleted = true
            }
        }
        // One sync trigger per user-visible delete action, not N.
        if (anyDeleted) triggerSync()
    }

    // triggerSync blocks on Room and the network, and callers can be on the main thread.
    private suspend fun triggerSync() = withContext(dispatchers.io()) {
        syncEngine.triggerSync(SyncEngine.SyncTrigger.DATA_CHANGE)
    }
}
