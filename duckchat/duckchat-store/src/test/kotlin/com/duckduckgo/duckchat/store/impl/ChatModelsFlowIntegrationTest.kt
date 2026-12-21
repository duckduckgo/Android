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

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.duckchat.store.impl.store.DuckAiBridgeChatEntity
import com.duckduckgo.duckchat.store.impl.store.DuckAiBridgeDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import java.io.File

@RunWith(AndroidJUnit4::class)
class ChatModelsFlowIntegrationTest {

    @get:Rule
    val coroutineTestRule = CoroutineTestRule()

    private lateinit var db: DuckAiBridgeDatabase
    private lateinit var store: RealDuckAiChatStore

    @Before
    fun setup() {
        db = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            DuckAiBridgeDatabase::class.java,
        ).allowMainThreadQueries().build()
        val storage = RealDuckAiBridgeStorage(settings = mock(), chats = db.chatsDao(), fileMeta = mock(), filesDirLazy = lazy { File("") })
        store = RealDuckAiChatStore(storage, coroutineTestRule.testDispatcherProvider, DuckAiMigrationPrefs(mock()))
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun whenChatsAreStoredThenChatModelsMatchTheParsedChats() = runTest {
        db.chatsDao().upsertAll(CHATS.map { (chatId, data) -> DuckAiBridgeChatEntity.fromJson(chatId, data) })

        val expected = store.getChats().associate { it.chatId to it.model }

        assertEquals(mapOf("valid" to "gpt-5-mini", "no-model" to "", "voice" to "voice-mode"), expected)
        assertEquals(expected, store.getChatModelsFlow().first())
    }

    @Test
    fun whenChatIsRenamedOrPinnedThenItsModelIsKept() = runTest {
        db.chatsDao().upsertAll(CHATS.map { (chatId, data) -> DuckAiBridgeChatEntity.fromJson(chatId, data) })

        store.renameChat("valid", "Renamed")
        store.pinChat("voice")

        assertEquals("gpt-5-mini", store.getChatModelsFlow().first()["valid"])
        assertEquals("voice-mode", store.getChatModelsFlow().first()["voice"])
    }

    private companion object {
        val CHATS = listOf(
            "valid" to """{"chatId":"valid","title":"A","model":"gpt-5-mini","lastEdit":"2026-04-01T00:00:00.000Z"}""",
            "no-model" to """{"chatId":"no-model","title":"B","lastEdit":"2026-04-01T00:00:00.000Z"}""",
            "voice" to """{"chatId":"voice","title":"C","model":"voice-mode","lastEdit":"2026-04-01T00:00:00.000Z"}""",
            "empty-id" to """{"chatId":"","title":"D","model":"gpt-5-mini"}""",
            "malformed" to "not json",
        )
    }
}
