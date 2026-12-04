/*
 * Copyright (c) 2025 DuckDuckGo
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

package com.duckduckgo.duckchat.impl.sync

import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.appbuildconfig.api.isInternalBuild
import com.duckduckgo.browsermode.api.RegularMode
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.common.utils.checkMainThread
import com.duckduckgo.common.utils.formatters.time.SyncDateProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import com.duckduckgo.duckchat.impl.repository.DuckChatFeatureRepository
import com.duckduckgo.duckchat.store.impl.DuckAiChatStore
import com.duckduckgo.sync.api.engine.DeletableDataManager
import com.duckduckgo.sync.api.engine.DeletableType
import com.duckduckgo.sync.api.engine.ModifiedSince
import com.duckduckgo.sync.api.engine.SyncChangesRequest
import com.duckduckgo.sync.api.engine.SyncChangesResponse
import com.duckduckgo.sync.api.engine.SyncDeletionRequest
import com.duckduckgo.sync.api.engine.SyncDeletionResponse
import com.duckduckgo.sync.api.engine.SyncErrorResponse
import com.duckduckgo.sync.api.engine.SyncMergeResult
import com.duckduckgo.sync.api.engine.SyncableDataPersister
import com.duckduckgo.sync.api.engine.SyncableDataProvider
import com.duckduckgo.sync.api.engine.SyncableType
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import logcat.LogPriority
import logcat.LogPriority.INFO
import logcat.logcat
import javax.inject.Inject

@ContributesIntoSet(scope = AppScope::class, binding = binding<DeletableDataManager>())
@ContributesIntoSet(scope = AppScope::class, binding = binding<SyncableDataProvider>())
@ContributesIntoSet(scope = AppScope::class, binding = binding<SyncableDataPersister>())
class DuckChatSyncDataManager @Inject constructor(
    private val duckChatSyncRepository: DuckChatSyncRepository,
    private val duckChatFeatureRepository: DuckChatFeatureRepository,
    private val dispatchers: DispatcherProvider,
    private val appBuildConfig: AppBuildConfig,
    private val duckChatFeature: DuckChatFeature,
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
    // Reads the Regular store regardless of the live mode when sync runs: sync is background/WorkManager-driven and
    // can fire while the user is in Fire mode, where the unqualified (mode-aware) store would return Fire chats and
    // silently drop pending Regular updates. Complements the Fire guard in RealDuckChatSyncRepository (which keeps
    // Fire chatIds out of the pending queues) — both are needed; Fire chats must never sync.
    @RegularMode private val duckAiChatStore: DuckAiChatStore,
) : DeletableDataManager, SyncableDataProvider, SyncableDataPersister {

    override fun getDeletableType(): DeletableType = DeletableType.DUCK_AI_CHATS

    override fun getType(): SyncableType = SyncableType.DUCK_AI_CHATS

    override fun getChanges(): SyncChangesRequest {
        if (appBuildConfig.isInternalBuild()) checkMainThread()

        return runBlocking(dispatchers.io()) {
            if (!duckChatFeature.supportsSyncChatsDeletion().isEnabled()) {
                logcat { "DuckChat-Sync: Duck AI chat sync disabled, skipping patches" }
                return@runBlocking getEmptyRequest()
            }

            if (!duckChatFeatureRepository.isAIChatHistoryEnabled()) {
                logcat { "DuckChat-Sync: Chat history disabled, skipping patches" }
                return@runBlocking getEmptyRequest()
            }

            val pendingDeletions = duckChatSyncRepository.getPendingChatDeletions()
            // Deletion wins over update when a chatId is in both queues.
            val pendingUpdates = duckChatSyncRepository.getPendingChatUpdates() - pendingDeletions
            formatPatchRequest(pendingDeletions, pendingUpdates)
        }
    }

    override fun getDeletions(): SyncDeletionRequest? {
        if (appBuildConfig.isInternalBuild()) checkMainThread()

        return runBlocking(dispatchers.io()) {
            if (!duckChatFeature.supportsSyncChatsDeletion().isEnabled()) {
                logcat { "DuckChat-Sync: Duck AI chat sync disabled, skipping deletion check" }
                return@runBlocking null
            }

            if (!duckChatFeatureRepository.isAIChatHistoryEnabled()) {
                logcat { "DuckChat-Sync: Chat history disabled, skipping deletion check" }
                return@runBlocking null
            }

            val deletionTimestamp = duckChatSyncRepository.getLastDuckAiChatDeletionTimestamp()
            formatDeletionRequest(deletionTimestamp)
        }
    }

    override fun onDeleteSuccess(response: SyncDeletionResponse) {
        logcat { "DuckChat-Sync: Duck AI chats deletion sync successful" }
        response.untilTimestamp?.let { timestamp ->
            appCoroutineScope.launch(dispatchers.io()) {
                duckChatSyncRepository.clearDeletionTimestampIfMatches(timestamp)
                duckChatSyncRepository.clearPendingChatDeletions()
            }
        }
    }

    override fun onDeleteError(syncErrorResponse: SyncErrorResponse) {
        // no-op, keep timestamp around for next time
    }

    override fun onSyncEnabled() {
        // no-op, we'll just sync the chats
    }

    override fun onSuccess(
        changes: SyncChangesResponse,
        conflictResolution: SyncableDataPersister.SyncConflictResolution,
    ): SyncMergeResult {
        if (changes.jsonString.isNotEmpty() && changes.type == SyncableType.DUCK_AI_CHATS) {
            val entries = runCatching {
                parseAcknowledgedEntries(changes.jsonString)
            }.getOrElse {
                logcat(INFO) { "DuckChat-Sync: error parsing patch response ${it.message}" }
                return SyncMergeResult.Error(reason = "Error parsing patch response ${it.message}")
            }

            logcat { "DuckChat-Sync: patch successful for ${entries.size} entries" }
            val (deletions, updates) = entries.partition { it.deleted }
            appCoroutineScope.launch(dispatchers.io()) {
                if (deletions.isNotEmpty()) {
                    duckChatSyncRepository.removePendingChatDeletions(deletions.map { it.id }.toSet())
                }
                if (updates.isNotEmpty()) {
                    val pinnedById = duckAiChatStore.getChats().associate { it.chatId to it.pinned }
                    val settledUpdates = updates.filter { it.sentPinned == null || (pinnedById[it.id] ?: it.sentPinned) == it.sentPinned }
                    if (settledUpdates.isNotEmpty()) {
                        duckChatSyncRepository.removePendingChatUpdates(settledUpdates.map { it.id }.toSet())
                    }
                }
            }
        }
        return SyncMergeResult.Success()
    }

    override fun onError(error: SyncErrorResponse) {
        if (error.type == SyncableType.DUCK_AI_CHATS) {
            logcat(LogPriority.ERROR) { "DuckChat-Sync: patch failed with ${error.featureSyncError}" }
            // no-op, keep pending IDs for retry as queue is cleared by bulk delete or sync disable
        }
    }

    override fun onSyncDisabled() {
        appCoroutineScope.launch(dispatchers.io()) {
            duckChatSyncRepository.clearPendingChatDeletions()
            duckChatSyncRepository.clearPendingChatUpdates()
        }
    }

    private fun getEmptyRequest() = SyncChangesRequest(
        SyncableType.DUCK_AI_CHATS,
        "",
        ModifiedSince.Timestamp(SyncDateProvider.now()),
    )

    private fun formatDeletionRequest(deletionTimestamp: String?): SyncDeletionRequest? {
        if (deletionTimestamp == null) {
            logcat(LogPriority.DEBUG) { "DuckChat-Sync: no need to inform sync of duck ai chat deletion, no timestamp available" }
            return null
        }

        logcat { "DuckChat-Sync: need to inform sync of duck ai chat deletion with timestamp: $deletionTimestamp" }

        return SyncDeletionRequest(
            type = DeletableType.DUCK_AI_CHATS,
            untilTimestamp = deletionTimestamp,
        )
    }

    private suspend fun formatPatchRequest(
        pendingDeletions: Set<String>,
        pendingUpdates: Set<String>,
    ): SyncChangesRequest {
        if (pendingDeletions.isEmpty() && pendingUpdates.isEmpty()) {
            logcat(LogPriority.DEBUG) { "DuckChat-Sync: no pending chat changes to patch" }
            return getEmptyRequest()
        }

        logcat {
            "DuckChat-Sync: formatting patch request — ${pendingDeletions.size} deletion(s), ${pendingUpdates.size} update(s)"
        }

        val batchingEnabled = duckChatFeature.syncChatsPatchBatching().isEnabled()
        val batchLimit = if (batchingEnabled) MAX_PATCH_BATCH_SIZE else Int.MAX_VALUE

        val jsonArray = org.json.JSONArray()
        pendingDeletions.take(batchLimit).forEach { chatId ->
            jsonArray.put(
                org.json.JSONObject().apply {
                    put("id", chatId)
                    put("deleted", "true")
                },
            )
        }

        if (pendingUpdates.isNotEmpty() && jsonArray.length() < batchLimit) {
            val now = SyncDateProvider.now()
            val byId = duckAiChatStore.getChats().associateBy { it.chatId }
            if (batchingEnabled) {
                val staleUpdates = pendingUpdates.filterNot { it in byId }.toSet()
                if (staleUpdates.isNotEmpty()) duckChatSyncRepository.removePendingChatUpdates(staleUpdates)
            }
            pendingUpdates.mapNotNull { byId[it] }.take(batchLimit - jsonArray.length()).forEach { chat ->
                jsonArray.put(
                    org.json.JSONObject().apply {
                        put("id", chat.chatId)
                        put("client_last_modified", now)
                        put("edit_timestamp", now)
                        // Title is omitted until JWE encryption lands on native.
                        put("pinned", if (chat.pinned) "pinned" else org.json.JSONObject.NULL)
                    },
                )
            }
        }

        // Every update may have been skipped above if its chat was concurrently deleted.
        if (jsonArray.length() == 0) return getEmptyRequest()

        return SyncChangesRequest(
            type = SyncableType.DUCK_AI_CHATS,
            jsonString = jsonArray.toString(),
            modifiedSince = ModifiedSince.Timestamp(SyncDateProvider.now()),
        )
    }

    private companion object {
        const val MAX_PATCH_BATCH_SIZE = 100
    }

    private fun parseAcknowledgedEntries(json: String): List<AcknowledgedEntry> {
        val entries = org.json.JSONObject(json).getJSONObject(SyncableType.DUCK_AI_CHATS.field).getJSONArray("entries")
        return (0 until entries.length()).map { index ->
            val entry = entries.getJSONObject(index)
            AcknowledgedEntry(
                id = entry.getString("id"),
                deleted = !entry.isNull("deleted"),
                sentPinned = if (entry.has("pinned")) !entry.isNull("pinned") else null,
            )
        }
    }

    private data class AcknowledgedEntry(val id: String, val deleted: Boolean, val sentPinned: Boolean?)
}
