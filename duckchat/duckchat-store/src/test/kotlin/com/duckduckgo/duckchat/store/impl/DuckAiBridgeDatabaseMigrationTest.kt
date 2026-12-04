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

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.RoomDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DuckAiBridgeDatabaseMigrationTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun whenRegularDatabaseUpgradesFromV3ThenChatsKeepTheirDataAndGainTheirModel() {
        assertUpgradeKeepsChats("duck_ai_bridge.db", previousVersion = 3) { DuckAiBridgeModule.provideDatabase(context) }
    }

    @Test
    fun whenFireDatabaseUpgradesFromV1ThenChatsSurviveAndGainTheirModel() {
        assertUpgradeKeepsChats("fire_mode_duck_ai.db", previousVersion = 1) { DuckAiBridgeModule.provideFireDatabase(context) }
    }

    private fun assertUpgradeKeepsChats(name: String, previousVersion: Int, open: () -> RoomDatabase) {
        open().also { it.openHelper.writableDatabase }.close()
        rewriteChatsTableAsPreviousVersion(name, previousVersion)

        val db = open()
        val rows = db.openHelper.writableDatabase.query("SELECT chatId, data, model FROM duck_ai_chats").use { cursor ->
            buildMap {
                while (cursor.moveToNext()) {
                    put(cursor.getString(0), cursor.getString(1) to if (cursor.isNull(2)) null else cursor.getString(2))
                }
            }
        }
        db.close()

        assertEquals(CHATS.keys, rows.keys)
        CHATS.forEach { (chatId, data) -> assertEquals(data, rows.getValue(chatId).first) }
        assertEquals(EXPECTED_MODELS, rows.mapValues { it.value.second })
    }

    private fun rewriteChatsTableAsPreviousVersion(name: String, version: Int) {
        SQLiteDatabase.openDatabase(context.getDatabasePath(name).path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
            db.execSQL("DROP TABLE `duck_ai_chats`")
            db.execSQL("CREATE TABLE IF NOT EXISTS `duck_ai_chats` (`chatId` TEXT NOT NULL, `data` TEXT NOT NULL, PRIMARY KEY(`chatId`))")
            CHATS.forEach { (chatId, data) ->
                db.execSQL("INSERT INTO `duck_ai_chats` (`chatId`, `data`) VALUES (?, ?)", arrayOf(chatId, data))
            }
            db.version = version
        }
    }

    private companion object {
        val CHATS = mapOf(
            "valid" to """{"chatId":"valid","title":"A","model":"gpt-5-mini","messages":[{"role":"user","content":"hi"}]}""",
            "no-model" to """{"chatId":"no-model","title":"B"}""",
            "voice" to """{"chatId":"voice","model":"voice-mode"}""",
            "empty-id" to """{"chatId":"","model":"gpt-5-mini"}""",
            "malformed" to "not json",
        )
        val EXPECTED_MODELS = mapOf(
            "valid" to "gpt-5-mini",
            "no-model" to "",
            "voice" to "voice-mode",
            "empty-id" to null,
            "malformed" to null,
        )
    }
}
