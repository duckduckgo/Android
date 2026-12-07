/*
 * Copyright (c) 2023 DuckDuckGo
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

package com.duckduckgo.sync.impl.engine

import androidx.annotation.VisibleForTesting
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.sync.api.engine.*
import com.duckduckgo.sync.api.engine.SyncableType.BOOKMARKS
import com.duckduckgo.sync.api.engine.SyncableType.CREDENTIALS
import com.duckduckgo.sync.api.engine.SyncableType.DUCK_AI_CHATS
import com.duckduckgo.sync.api.engine.SyncableType.SETTINGS
import com.duckduckgo.sync.impl.API_CODE
import com.duckduckgo.sync.impl.Result
import com.duckduckgo.sync.impl.SyncApi
import com.duckduckgo.sync.impl.error.SyncApiErrorRecorder
import com.duckduckgo.sync.store.SyncStore
import dev.zacsweers.metro.ContributesBinding
import logcat.LogPriority
import logcat.logcat
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject

interface SyncApiClient {

    fun patch(changes: SyncChangesRequest): Result<SyncChangesResponse>
    fun get(
        type: SyncableType,
        since: String,
    ): Result<SyncChangesResponse>
    fun delete(request: SyncDeletionRequest): Result<SyncDeletionResponse>
}

@ContributesBinding(AppScope::class)
class AppSyncApiClient @Inject constructor(
    private val syncStore: SyncStore,
    private val syncApi: SyncApi,
    private val syncApiErrorRecorder: SyncApiErrorRecorder,
) : SyncApiClient {

    override fun patch(changes: SyncChangesRequest): Result<SyncChangesResponse> {
        val token =
            syncStore.token.takeUnless { it.isNullOrEmpty() }
                ?: return Result.Error(reason = "Token Empty")

        if (changes.isEmpty()) {
            return Result.Error(reason = "Changes Empty")
        }

        logcat { "Sync-Engine: patch data generated for ${changes.type}" }
        val result = when (changes.type) {
            DUCK_AI_CHATS -> {
                val body = changes.jsonString.toRequestBody("application/json".toMediaType())
                val since = (changes.modifiedSince as? ModifiedSince.Timestamp)?.value
                syncApi.patchChats(token, body, since)
            }
            else -> {
                val updates = JSONObject(changes.jsonString)
                syncApi.patchData(token, updates)
            }
        }
        return when (result) {
            is Result.Error -> {
                if (changes.type == DUCK_AI_CHATS && result.code == API_CODE.NOT_MODIFIED.code) {
                    return Result.Success(acknowledgeAllChats(changes))
                }
                syncApiErrorRecorder.record(changes.type, result)
                result
            }

            is Result.Success -> {
                val remoteChanges = mapResponse(changes.type, result.data)
                Result.Success(remoteChanges)
            }
        }
    }

    private fun acknowledgeAllChats(changes: SyncChangesRequest): SyncChangesResponse {
        val entries = JSONObject().put("entries", JSONArray(changes.jsonString))
        return SyncChangesResponse(DUCK_AI_CHATS, JSONObject().put(DUCK_AI_CHATS.field, entries).toString())
    }

    override fun get(
        type: SyncableType,
        since: String,
    ): Result<SyncChangesResponse> {
        val token =
            syncStore.token.takeUnless { it.isNullOrEmpty() }
                ?: return Result.Error(reason = "Token Empty")

        return get(type, token, since)
    }

    private fun get(
        type: SyncableType,
        token: String,
        since: String,
    ): Result<SyncChangesResponse> {
        val result = when (type) {
            BOOKMARKS -> syncApi.getBookmarks(token, since)
            CREDENTIALS -> syncApi.getCredentials(token, since)
            SETTINGS -> syncApi.getSettings(token, since)
            DUCK_AI_CHATS -> Result.Error(reason = "DUCK_AI_CHATS does not support GET")
        }

        return when (result) {
            is Result.Error -> {
                when (result.code) {
                    API_CODE.NOT_MODIFIED.code -> Result.Success(SyncChangesResponse.empty(type))
                    else -> {
                        syncApiErrorRecorder.record(type, result)
                        Result.Error(result.code, result.reason)
                    }
                }
            }

            is Result.Success -> {
                val remoteChanges = mapResponse(type, result.data)
                Result.Success(remoteChanges)
            }
        }
    }

    @VisibleForTesting
    fun mapRequest(changes: List<SyncChangesRequest>): JSONObject {
        val bookmarkChanges = changes.first()
        return JSONObject(bookmarkChanges.jsonString)
    }

    @VisibleForTesting
    fun mapResponse(
        type: SyncableType,
        response: JSONObject,
    ): SyncChangesResponse {
        val jsonString = response.toString()
        logcat { "Sync-Engine: $type response mapped to $jsonString" }
        return SyncChangesResponse(type, jsonString)
    }

    override fun delete(request: SyncDeletionRequest): Result<SyncDeletionResponse> {
        val token = syncStore.token.takeUnless { it.isNullOrEmpty() } ?: return Result.Error(reason = "Token Empty")

        return when (request.type) {
            DeletableType.DUCK_AI_CHATS -> handleDuckAiChatsDeletion(token, request.untilTimestamp ?: "")
        }
    }

    private fun handleDuckAiChatsDeletion(
        token: String,
        until: String,
    ): Result<SyncDeletionResponse> {
        logcat { "Sync-Engine: deleting duck ai chats until $until" }

        return when (val result = syncApi.deleteAiChats(token, until)) {
            is Result.Error -> {
                logcat(LogPriority.ERROR) { "DuckChat-Sync: failed to inform sync of of deleted duck ai chats $result" }
                syncApiErrorRecorder.record(DeletableType.DUCK_AI_CHATS, result)
                result
            }
            is Result.Success -> {
                logcat(LogPriority.INFO) { "DuckChat-Sync: successfully informed sync of deleted duck ai chats" }
                Result.Success(SyncDeletionResponse(DeletableType.DUCK_AI_CHATS, until))
            }
        }
    }
}
