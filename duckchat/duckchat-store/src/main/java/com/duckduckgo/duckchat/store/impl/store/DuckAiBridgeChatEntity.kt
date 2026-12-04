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

package com.duckduckgo.duckchat.store.impl.store

import androidx.room.Entity
import androidx.room.PrimaryKey
import org.json.JSONObject

/**
 * [model] mirrors the `model` field of [data] so the chat models can be observed without parsing every chat. It is
 * `null` for rows that are not readable as chats (malformed JSON or empty `chatId`). Build entities with [fromJson] so
 * the two never disagree.
 */
@Entity(tableName = "duck_ai_chats")
data class DuckAiBridgeChatEntity(
    @PrimaryKey val chatId: String,
    val data: String,
    val model: String?,
) {
    companion object {
        fun fromJson(chatId: String, data: String): DuckAiBridgeChatEntity =
            DuckAiBridgeChatEntity(chatId = chatId, data = data, model = chatModelOf(data))
    }
}

/** Same rule as the chat store's parse: rows it skips get no model, and a missing `model` field reads as "". */
internal fun chatModelOf(data: String): String? {
    val json = runCatching { JSONObject(data) }.getOrNull() ?: return null
    if (json.optString("chatId").isEmpty()) return null
    return json.optString("model")
}

data class DuckAiBridgeChatModel(
    val chatId: String,
    val model: String,
)
