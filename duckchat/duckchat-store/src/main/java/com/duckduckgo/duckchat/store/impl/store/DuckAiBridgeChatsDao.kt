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

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DuckAiBridgeChatsDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsert(entity: DuckAiBridgeChatEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertAll(entities: List<DuckAiBridgeChatEntity>)

    @Query("SELECT * FROM duck_ai_chats")
    fun getAll(): List<DuckAiBridgeChatEntity>

    @Query("SELECT * FROM duck_ai_chats")
    fun getAllAsFlow(): Flow<List<DuckAiBridgeChatEntity>>

    @Query("SELECT chatId, model FROM duck_ai_chats WHERE model IS NOT NULL")
    fun getChatModelsAsFlow(): Flow<List<DuckAiBridgeChatModel>>

    @Query("SELECT EXISTS(SELECT 1 FROM duck_ai_chats)")
    fun hasAny(): Boolean

    @Query("SELECT * FROM duck_ai_chats WHERE chatId = :chatId")
    fun getById(chatId: String): DuckAiBridgeChatEntity?

    @Query("SELECT * FROM duck_ai_chats WHERE chatId = :chatId")
    fun getByIdAsFlow(chatId: String): Flow<DuckAiBridgeChatEntity?>

    @Query("DELETE FROM duck_ai_chats WHERE chatId = :chatId")
    fun delete(chatId: String)

    @Query("DELETE FROM duck_ai_chats")
    fun deleteAll()
}
