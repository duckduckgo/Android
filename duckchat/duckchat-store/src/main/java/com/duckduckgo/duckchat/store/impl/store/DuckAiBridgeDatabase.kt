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

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * The regular-mode native Duck.ai chat store. Shares [DuckAiBridgeChatEntity], [DuckAiBridgeSettingEntity] and
 * [DuckAiBridgeFileMetaEntity] with its Fire-mode counterpart [FireModeDuckAiDatabase].
 *
 * Any schema change to these entities must bump the version in BOTH databases: add a data-preserving migration
 * here (and increment the version), and bump the version of [FireModeDuckAiDatabase] too.
 */
@Database(
    entities = [DuckAiBridgeChatEntity::class, DuckAiBridgeSettingEntity::class, DuckAiBridgeFileMetaEntity::class],
    version = 4,
    exportSchema = false,
)
abstract class DuckAiBridgeDatabase : RoomDatabase() {
    abstract fun chatsDao(): DuckAiBridgeChatsDao
    abstract fun settingsDao(): DuckAiBridgeSettingsDao
    abstract fun fileMetaDao(): DuckAiBridgeFileMetaDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS `duck_ai_file_meta` " +
                        "(`uuid` TEXT NOT NULL, `chatId` TEXT NOT NULL, " +
                        "`fileName` TEXT NOT NULL, `mimeType` TEXT NOT NULL, " +
                        "PRIMARY KEY(`uuid`))",
                )
            }
        }
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_duck_ai_file_meta_chatId` ON `duck_ai_file_meta` (`chatId`)",
                )
            }
        }
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(database: SupportSQLiteDatabase) = database.addChatModelColumn()
        }
    }
}

/**
 * Adds [DuckAiBridgeChatEntity.model] and backfills it from each row's JSON. Rows are read one at a time so a large
 * history is never held in memory at once.
 */
internal fun SupportSQLiteDatabase.addChatModelColumn() {
    execSQL("ALTER TABLE `duck_ai_chats` ADD COLUMN `model` TEXT")
    val chatIds = query("SELECT `chatId` FROM `duck_ai_chats`").use { cursor ->
        List(cursor.count) {
            cursor.moveToNext()
            cursor.getString(0)
        }
    }
    chatIds.forEach { chatId ->
        // A row too large for a CursorWindow cannot be read here; leaving its model null must not block the upgrade.
        val data = runCatching {
            query("SELECT `data` FROM `duck_ai_chats` WHERE `chatId` = ?", arrayOf(chatId)).use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull() ?: return@forEach
        val model = chatModelOf(data) ?: return@forEach
        execSQL("UPDATE `duck_ai_chats` SET `model` = ? WHERE `chatId` = ?", arrayOf(model, chatId))
    }
}
