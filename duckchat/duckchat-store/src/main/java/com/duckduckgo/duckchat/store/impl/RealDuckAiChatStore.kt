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

package com.duckduckgo.duckchat.store.impl

import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.duckchat.store.impl.store.DuckAiBridgeChatEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import logcat.logcat
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Base64

/**
 * Stable metadata extracted from FE-owned chat JSON.
 * The raw message tree is not exposed — consumers get precomputed classification flags instead.
 */
data class DuckAiChat(
    val chatId: String,
    val title: String,
    val model: String,
    /** ISO-8601 string as stored by the FE, e.g. "2026-04-01T21:31:54.260Z" */
    val lastEdit: String,
    val pinned: Boolean,
    /** UUIDs of files referenced by this chat, stored in the native file store */
    val fileRefs: List<String> = emptyList(),
    /** Reasoning mode chosen for this chat, or `null` if the FE didn't record one. */
    val reasoningMode: String? = null,
    /** True when any assistant message contains a `ui-component` part named `generate-image` (FE-owned rule). */
    val isImageGeneration: Boolean = false,
    /** True when [model] equals `voice-mode`. */
    val isVoice: Boolean = false,
)

/**
 * [chat] metadata plus the trimmed text of its last message ([lastMessageText] is null when that message has no text),
 * built from a single read and parse of the FE-owned chat JSON. [isAwaitingReply] is true when a question has been sent
 * but no reply text exists yet: the last message is the user's, or an assistant reply without text.
 */
data class DuckAiChatPreview(
    val chat: DuckAiChat,
    val lastMessageText: String?,
    val isAwaitingReply: Boolean = false,
)

/**
 * Decoded payload of a chat fileRef — base64-decoded [bytes] plus FE-supplied [fileName] /
 * [mimeType] (either may be null when the FE omitted them).
 */
data class FileRefContent(
    val fileName: String?,
    val mimeType: String?,
    val bytes: ByteArray,
)

interface DuckAiChatStore {
    /** True once the FE has completed migration of localStorage/IDB to native storage. */
    suspend fun hasMigrated(): Boolean

    /** Returns all chats currently in the native store. Skips entries with malformed JSON or missing chatId. */
    suspend fun getChats(): List<DuckAiChat>

    /** True when the native store holds at least one chat. Cheaper than [getChats] since no chat JSON is read. */
    suspend fun hasChats(): Boolean

    /** Returns the chat with [chatId], or `null` if it doesn't exist or its stored JSON is malformed. */
    suspend fun getChatById(chatId: String): DuckAiChat?

    /** Reactive equivalent of [getChats]. Re-emits on insert/update/delete via Room's Flow contract. */
    fun getChatsFlow(): Flow<List<DuckAiChat>>

    /**
     * [DuckAiChat.model] of every chat [getChatsFlow] would emit, keyed by chat ID, without parsing any chat. Prefer it
     * over [getChatsFlow] when only models are needed.
     */
    fun getChatModelsFlow(): Flow<Map<String, String>>

    /**
     * Reactive equivalent of [getChatById]: parses only [chatId]'s row, so prefer it over [getChatsFlow] when one chat is
     * watched. Emits `null` while the chat is missing or malformed.
     */
    fun getChatFlow(chatId: String): Flow<DuckAiChat?>

    /** Deletes the chat with [chatId] and its associated files. Returns true if the chat existed, false if not found. */
    suspend fun deleteChat(chatId: String): Boolean

    /** Deletes all chats and their associated files. */
    suspend fun deleteAllChats()

    /** Renames [chatId] in the FE-owned JSON blob. Returns true if the chat existed and was updated, false otherwise. */
    suspend fun renameChat(chatId: String, newTitle: String): Boolean

    /** Pins [chatId]. Silent no-op if the chat is not found or the stored JSON is malformed. */
    suspend fun pinChat(chatId: String)

    /** Unpins [chatId]. Silent no-op if the chat is not found or the stored JSON is malformed. */
    suspend fun unpinChat(chatId: String)

    /** Returns the raw FE-owned JSON blob stored for [chatId], or null if the chat does not exist. */
    suspend fun getChatContent(chatId: String): String?

    /**
     * Returns [chatId]'s metadata and last message text from one read and one parse, or `null` if the chat doesn't exist
     * or its stored JSON is malformed. Prefer it over [getChatById] + [getChatContent] when both are needed.
     */
    suspend fun getChatPreview(chatId: String): DuckAiChatPreview?

    /**
     * Reads the FE-written JSON envelope for [uuid] (a fileRef from [DuckAiChat.fileRefs]),
     * base64-decoding the `data` field. Returns null when the file is missing, the JSON is
     * malformed, the `data` field is absent, or [uuid] resolves outside the chat-files directory.
     */
    suspend fun readFileRef(uuid: String): FileRefContent?
}

/**
 * Reads/writes the native Duck.ai chat store for a single [BrowserMode], backed by the [DuckAiBridgeStorage]
 * it is given. One instance is provided per mode (`@RegularMode` / `@FireMode`); consumers normally inject the
 * unqualified [DuckAiChatStore] (the mode-delegating [ModeAwareDuckAiChatStore]) rather than this class directly.
 *
 * Migration state ([migrationPrefs]) is shared across modes — migration is a one-time, app-level event.
 */
class RealDuckAiChatStore(
    private val storage: DuckAiBridgeStorage,
    private val dispatchers: DispatcherProvider,
    private val migrationPrefs: DuckAiMigrationPrefs,
) : DuckAiChatStore {

    private val chatsDao = storage.chats
    private val fileMetaDao = storage.fileMeta
    private val filesDir: File get() = storage.filesDir

    override suspend fun hasMigrated(): Boolean =
        withContext(dispatchers.io()) {
            migrationPrefs.isMigrationDone(DuckAiMigrationPrefs.CHATS_KEY)
        }

    override suspend fun getChats(): List<DuckAiChat> =
        withContext(dispatchers.io()) { chatsDao.getAll().mapNotNull { it.toDuckAiChat() } }

    override suspend fun hasChats(): Boolean =
        withContext(dispatchers.io()) { chatsDao.hasAny() }

    override suspend fun getChatById(chatId: String): DuckAiChat? =
        withContext(dispatchers.io()) { chatsDao.getById(chatId)?.toDuckAiChat() }

    override fun getChatsFlow(): Flow<List<DuckAiChat>> =
        chatsDao.getAllAsFlow().map { entities -> entities.mapNotNull { it.toDuckAiChat() } }.flowOn(dispatchers.io())

    override fun getChatModelsFlow(): Flow<Map<String, String>> =
        chatsDao.getChatModelsAsFlow().map { rows -> rows.associate { it.chatId to it.model } }.flowOn(dispatchers.io())

    override fun getChatFlow(chatId: String): Flow<DuckAiChat?> =
        chatsDao.getByIdAsFlow(chatId).map { it?.toDuckAiChat() }.flowOn(dispatchers.io())

    override suspend fun deleteChat(chatId: String): Boolean =
        withContext(dispatchers.io()) {
            logcat { "DuckAI: RealDuckAiChatStore.deleteChat($chatId)" }
            val entity = chatsDao.getById(chatId) ?: return@withContext false
            val fileRefs = runCatching {
                val json = JSONObject(entity.data)
                json.optJSONArray("fileRefs")?.let { arr -> (0 until arr.length()).map { arr.getString(it) } }
                    ?: emptyList()
            }.getOrDefault(emptyList())

            chatsDao.delete(chatId)

            fileRefs.forEach { uuid ->
                val file = File(filesDir, uuid)
                if (file.canonicalPath.startsWith(filesDir.canonicalPath + File.separator)) {
                    logcat { "DuckAI: RealDuckAiChatStore.deleteChat($chatId) -- deleting fileRef file=${file.name}" }
                    file.delete()
                    fileMetaDao.delete(uuid)
                } else {
                    logcat { "DuckAI: RealDuckAiChatStore.deleteChat($chatId) -- invalid uuid=$uuid" }
                }
            }

            true
        }

    override suspend fun deleteAllChats() {
        withContext(dispatchers.io()) {
            logcat { "DuckAI: RealDuckAiChatStore.deleteAllChats()...deleting all chats" }
            chatsDao.deleteAll()
            fileMetaDao.getAll().forEach { meta ->
                val file = File(filesDir, meta.uuid)
                if (file.canonicalPath.startsWith(filesDir.canonicalPath + File.separator)) {
                    logcat { "DuckAI: deleting chat file $file" }
                    file.delete()
                }
            }
            fileMetaDao.deleteAll()
        }
    }

    override suspend fun renameChat(chatId: String, newTitle: String): Boolean =
        withContext(dispatchers.io()) {
            logcat { "DuckAI: RealDuckAiChatStore.renameChat($chatId)" }
            val entity = chatsDao.getById(chatId) ?: return@withContext false
            val updatedJson = runCatching {
                JSONObject(entity.data).put("title", newTitle).toString()
            }.getOrNull() ?: return@withContext false
            chatsDao.upsert(DuckAiBridgeChatEntity.fromJson(chatId = entity.chatId, data = updatedJson))
            true
        }

    override suspend fun pinChat(chatId: String) = setPinned(chatId, pinned = true)

    override suspend fun unpinChat(chatId: String) = setPinned(chatId, pinned = false)

    private suspend fun setPinned(chatId: String, pinned: Boolean) {
        withContext(dispatchers.io()) {
            logcat { "DuckAI: RealDuckAiChatStore.setPinned($chatId, $pinned)" }
            val entity = chatsDao.getById(chatId) ?: return@withContext
            val updatedJson = runCatching {
                JSONObject(entity.data).put("pinned", pinned).toString()
            }.getOrNull() ?: return@withContext
            chatsDao.upsert(DuckAiBridgeChatEntity.fromJson(chatId = entity.chatId, data = updatedJson))
        }
    }

    override suspend fun getChatContent(chatId: String): String? =
        withContext(dispatchers.io()) { chatsDao.getById(chatId)?.data }

    override suspend fun getChatPreview(chatId: String): DuckAiChatPreview? =
        withContext(dispatchers.io()) {
            val entity = chatsDao.getById(chatId) ?: return@withContext null
            runCatching {
                val json = JSONObject(entity.data)
                val chat = json.toDuckAiChat() ?: return@runCatching null
                val lastMessageText = json.lastMessageText()
                DuckAiChatPreview(chat = chat, lastMessageText = lastMessageText, isAwaitingReply = json.isAwaitingReply(lastMessageText))
            }.getOrNull()
        }

    override suspend fun readFileRef(uuid: String): FileRefContent? =
        withContext(dispatchers.io()) {
            val file = File(filesDir, uuid)
            // Same path-traversal guard as deleteChat — reject anything resolving outside the dir.
            if (!file.canonicalPath.startsWith(filesDir.canonicalPath + File.separator)) {
                logcat { "DuckAI: RealDuckAiChatStore.readFileRef -- invalid uuid=$uuid" }
                return@withContext null
            }
            if (!file.exists()) return@withContext null
            runCatching {
                val json = JSONObject(file.readText())
                val rawData = json.optString("data").takeIf { it.isNotEmpty() } ?: return@runCatching null
                // Accept both plain base64 and `data:<mime>;base64,<payload>` data URLs.
                val base64 = if (rawData.startsWith("data:")) {
                    rawData.substringAfter(',', missingDelimiterValue = "")
                } else {
                    rawData
                }
                if (base64.isEmpty()) return@runCatching null
                FileRefContent(
                    fileName = json.optString("fileName").ifEmpty { null },
                    mimeType = json.optString("mimeType").ifEmpty { null },
                    bytes = Base64.getDecoder().decode(base64),
                )
            }.getOrNull()
        }

    private fun DuckAiBridgeChatEntity.toDuckAiChat(): DuckAiChat? = runCatching { JSONObject(data).toDuckAiChat() }.getOrNull()

    private fun JSONObject.toDuckAiChat(): DuckAiChat? {
        val chatId = optString("chatId").takeIf { it.isNotEmpty() } ?: return null
        val model = optString("model")
        return DuckAiChat(
            chatId = chatId,
            title = optString("title").ifEmpty { "Untitled Chat" },
            model = model,
            lastEdit = optString("lastEdit"),
            pinned = optBoolean("pinned", false),
            fileRefs = optJSONArray("fileRefs")?.let { arr ->
                (0 until arr.length()).map { arr.getString(it) }
            } ?: emptyList(),
            reasoningMode = if (isNull("reasoningMode")) {
                null
            } else {
                optString("reasoningMode").takeIf { it.isNotEmpty() }
            },
            isImageGeneration = hasGenerateImageUiComponent(),
            isVoice = model == VOICE_MODEL,
        )
    }

    // Reasoning-model replies ship with an empty `content` and carry the response in `text` parts.
    private fun JSONObject.lastMessageText(): String? {
        val messages = optJSONArray("messages") ?: return null
        val lastMessage = messages.optJSONObject(messages.length() - 1) ?: return null
        val text = lastMessage.directContent() ?: lastMessage.textParts() ?: return null
        return text.trim().takeIf { it.isNotEmpty() }
    }

    private fun JSONObject.isAwaitingReply(lastMessageText: String?): Boolean {
        val messages = optJSONArray("messages") ?: return false
        val lastMessage = messages.optJSONObject(messages.length() - 1) ?: return false
        return when (lastMessage.optString("role")) {
            USER_ROLE -> true
            ASSISTANT_ROLE -> lastMessageText == null
            else -> false
        }
    }

    private fun JSONObject.directContent(): String? {
        val text = when (val content = opt("content")) {
            is String -> content
            is JSONObject -> content.optString("text")
            else -> null
        }
        return text?.takeIf { it.isNotEmpty() }
    }

    private fun JSONObject.textParts(): String? {
        val parts = optJSONArray("parts") ?: return null
        val texts = (0 until parts.length()).mapNotNull { index ->
            val part = parts.optJSONObject(index) ?: return@mapNotNull null
            if (part.optString("type") != TEXT_TYPE) return@mapNotNull null
            part.optString("text").takeIf { it.isNotEmpty() }
        }
        return texts.takeIf { it.isNotEmpty() }?.joinToString(separator = "\n\n")
    }

    private fun JSONObject.hasGenerateImageUiComponent(): Boolean {
        val messages = optJSONArray("messages") ?: return false
        for (i in 0 until messages.length()) {
            val message = messages.optJSONObject(i) ?: continue
            if (message.optString("role") != ASSISTANT_ROLE) continue
            if (message.optJSONArray("parts").hasGenerateImagePart() || message.optJSONArray("content").hasGenerateImagePart()) {
                return true
            }
        }
        return false
    }

    private fun JSONArray?.hasGenerateImagePart(): Boolean {
        if (this == null) return false
        for (i in 0 until length()) {
            val part = optJSONObject(i) ?: continue
            if (part.optString("type") == UI_COMPONENT_TYPE && part.optString("name") == GENERATE_IMAGE_NAME) {
                return true
            }
        }
        return false
    }

    private companion object {
        const val VOICE_MODEL = "voice-mode"
        const val ASSISTANT_ROLE = "assistant"
        const val USER_ROLE = "user"
        const val UI_COMPONENT_TYPE = "ui-component"
        const val TEXT_TYPE = "text"
        const val GENERATE_IMAGE_NAME = "generate-image"
    }
}
