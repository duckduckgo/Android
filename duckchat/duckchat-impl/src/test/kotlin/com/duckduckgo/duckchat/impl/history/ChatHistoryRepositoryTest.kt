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

package com.duckduckgo.duckchat.impl.history

import android.content.Context
import app.cash.turbine.test
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.duckchat.impl.R
import com.duckduckgo.duckchat.impl.models.ChatType
import com.duckduckgo.duckchat.impl.sync.DuckChatSyncRepository
import com.duckduckgo.duckchat.impl.wideevents.DuckAiEntryWideEvent
import com.duckduckgo.duckchat.store.impl.DuckAiChat
import com.duckduckgo.duckchat.store.impl.DuckAiChatStore
import com.duckduckgo.duckchat.store.impl.DuckAiNativeStorageDeletionListener
import com.duckduckgo.sync.api.engine.SyncEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.io.File

class ChatHistoryRepositoryTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val entryWideEvent: DuckAiEntryWideEvent = mock()
    private val chatStore: DuckAiChatStore = mock()
    private val context: Context = mock()
    private val duckChatSyncRepository: DuckChatSyncRepository = mock()
    private val syncEngine: SyncEngine = mock()
    private val chatExportWriter: ChatExportWriter = mock()
    private val deletionListener: DuckAiNativeStorageDeletionListener = mock()
    private val source = MutableStateFlow<List<DuckAiChat>>(emptyList())
    private lateinit var repository: RealChatHistoryRepository

    @Before
    fun setup() {
        whenever(context.getString(R.string.duck_ai_chat_history_untitled)).thenReturn(FALLBACK)
        whenever(chatStore.getChatsFlow()).thenReturn(source)
        repository = RealChatHistoryRepository(
            chatStore = chatStore,
            dispatchers = coroutineRule.testDispatcherProvider,
            context = context,
            duckChatSyncRepository = duckChatSyncRepository,
            syncEngine = syncEngine,
            chatExportWriter = chatExportWriter,
            browserMode = BrowserMode.REGULAR,
            entryWideEvent = lazy { entryWideEvent },
            deletionListener = deletionListener,
        )
    }

    @Test
    fun `observeChats emits empty list when source is empty`() = runTest {
        repository.observeChats().test {
            assertTrue(awaitItem().isEmpty())
        }
    }

    @Test
    fun `observeChats maps title and pinned through`() = runTest {
        source.value = listOf(chat(chatId = "abc", title = "Hello", pinned = true))

        repository.observeChats().test {
            val mapped = awaitItem().single()
            assertEquals("abc", mapped.chatId)
            assertEquals("Hello", mapped.displayTitle)
            assertEquals(true, mapped.pinned)
        }
    }

    @Test
    fun `observeChats falls back to localized untitled when title is blank`() = runTest {
        source.value = listOf(chat(chatId = "abc", title = "   "))

        repository.observeChats().test {
            assertEquals(FALLBACK, awaitItem().single().displayTitle)
        }
    }

    @Test
    fun `observeChats falls back to localized untitled when upstream sentinel title is provided`() = runTest {
        source.value = listOf(chat(chatId = "abc", title = "Untitled Chat"))

        repository.observeChats().test {
            assertEquals(FALLBACK, awaitItem().single().displayTitle)
        }
    }

    @Test
    fun `observeChats derives ImageGeneration when isImageGeneration flag is true`() = runTest {
        source.value = listOf(chat(chatId = "abc", title = "Image", isImageGeneration = true))

        repository.observeChats().test {
            assertEquals(ChatType.ImageGeneration, awaitItem().single().type)
        }
    }

    @Test
    fun `observeChats derives Voice when isVoice flag is true`() = runTest {
        source.value = listOf(chat(chatId = "abc", title = "Voice", isVoice = true))

        repository.observeChats().test {
            assertEquals(ChatType.Voice, awaitItem().single().type)
        }
    }

    @Test
    fun `observeChats prefers ImageGeneration over Voice when both flags are true`() = runTest {
        source.value = listOf(chat(chatId = "abc", title = "Mixed", isImageGeneration = true, isVoice = true))

        repository.observeChats().test {
            assertEquals(ChatType.ImageGeneration, awaitItem().single().type)
        }
    }

    @Test
    fun `observeChats derives Discussion fallback when no classification flag is set`() = runTest {
        source.value = listOf(chat(chatId = "abc", title = "Just text", model = "gpt-5-mini"))

        repository.observeChats().test {
            assertEquals(ChatType.Discussion, awaitItem().single().type)
        }
    }

    @Test
    fun `observeChats derives Discussion fallback when model is empty and no flags set`() = runTest {
        source.value = listOf(chat(chatId = "abc", title = "Just text", model = ""))

        repository.observeChats().test {
            assertEquals(ChatType.Discussion, awaitItem().single().type)
        }
    }

    @Test
    fun `observeChats parses lastEdit ISO-8601 to millis`() = runTest {
        source.value = listOf(chat(chatId = "abc", title = "x", lastEdit = "2026-04-01T21:31:54.260Z"))

        repository.observeChats().test {
            val expected = java.time.Instant.parse("2026-04-01T21:31:54.260Z").toEpochMilli()
            assertEquals(expected, awaitItem().single().lastEditMillis)
        }
    }

    @Test
    fun `observeChats yields zero millis when lastEdit is invalid`() = runTest {
        source.value = listOf(chat(chatId = "abc", title = "x", lastEdit = "not a date"))

        repository.observeChats().test {
            assertEquals(0L, awaitItem().single().lastEditMillis)
        }
    }

    @Test
    fun `observeChats re-emits on source change`() = runTest {
        source.value = listOf(chat(chatId = "a", title = "First"))

        repository.observeChats().test {
            assertEquals(1, awaitItem().size)
            source.value = emptyList()
            assertTrue(awaitItem().isEmpty())
        }
    }

    @Test
    fun `deleteChat reports successful deletion`() = runTest {
        whenever(chatStore.deleteChat("abc")).thenReturn(true)
        repository.deleteChat("abc")
        verify(chatStore).deleteChat("abc")
        verify(entryWideEvent).onChatsDeleted(setOf("abc"))
    }

    @Test
    fun `deleteAllChats reports deleted chat identifiers`() = runTest {
        whenever(chatStore.getChats()).thenReturn(listOf(chat(chatId = "abc", title = "Hello")))
        repository.deleteAllChats()
        verify(chatStore).deleteAllChats()
        verify(entryWideEvent).onChatsDeleted(setOf("abc"))
    }

    @Test
    fun `missing chat is not reported as deleted`() = runTest {
        whenever(chatStore.deleteChat("missing")).thenReturn(false)
        repository.deleteChat("missing")
        verify(entryWideEvent, never()).onChatsDeleted(any())
    }

    @Test
    fun `deleteChat tells the deletion listener with the repository's mode`() = runTest {
        whenever(chatStore.deleteChat("abc")).thenReturn(true)
        repository.deleteChat("abc")
        verify(deletionListener).onChatDeleted("abc", BrowserMode.REGULAR)
    }

    @Test
    fun `deleteChat of a missing chat does not tell the deletion listener`() = runTest {
        whenever(chatStore.deleteChat("missing")).thenReturn(false)
        repository.deleteChat("missing")
        verify(deletionListener, never()).onChatDeleted(any(), any())
    }

    @Test
    fun `deleteAllChats tells the deletion listener with the repository's mode`() = runTest {
        whenever(chatStore.getChats()).thenReturn(emptyList())
        repository.deleteAllChats()
        verify(deletionListener).onAllChatsDeleted(BrowserMode.REGULAR)
    }

    @Test
    fun `deleteAllChats that fails does not tell the deletion listener`() = runTest {
        whenever(chatStore.getChats()).thenReturn(emptyList())
        whenever(chatStore.deleteAllChats()).thenThrow(RuntimeException())
        runCatching { repository.deleteAllChats() }
        verify(deletionListener, never()).onAllChatsDeleted(any())
    }

    @Test
    fun `renameChat delegates to store and returns true on success`() = runTest {
        whenever(chatStore.renameChat("abc", "New")).thenReturn(true)

        val result = repository.renameChat("abc", "New")

        assertTrue(result)
        verify(chatStore).renameChat("abc", "New")
    }

    @Test
    fun `renameChat returns false when store reports the chat could not be updated`() = runTest {
        whenever(chatStore.renameChat("missing", "New")).thenReturn(false)

        val result = repository.renameChat("missing", "New")

        assertFalse(result)
    }

    @Test
    fun `setPinned true delegates to pinChat and records sync update`() = runTest {
        repository.setPinned("abc", pinned = true)

        verify(chatStore).pinChat("abc")
        verify(duckChatSyncRepository).recordSingleChatUpdate(eq("abc"), eq(BrowserMode.REGULAR))
        verify(syncEngine).triggerSync(SyncEngine.SyncTrigger.DATA_CHANGE)
    }

    @Test
    fun `setPinned false delegates to unpinChat and records sync update`() = runTest {
        repository.setPinned("abc", pinned = false)

        verify(chatStore).unpinChat("abc")
        verify(duckChatSyncRepository).recordSingleChatUpdate(eq("abc"), eq(BrowserMode.REGULAR))
        verify(syncEngine).triggerSync(SyncEngine.SyncTrigger.DATA_CHANGE)
    }

    @Test
    fun `exportChats writes a file per chat and returns them`() = runTest {
        whenever(chatStore.getChatById("a")).thenReturn(chat(chatId = "a"))
        whenever(chatStore.getChatById("b")).thenReturn(chat(chatId = "b"))
        whenever(chatStore.getChatContent("a")).thenReturn(EMPTY_CHAT_JSON)
        whenever(chatStore.getChatContent("b")).thenReturn(EMPTY_CHAT_JSON)
        whenever(chatExportWriter.write(any())).thenReturn(File("/tmp/export.txt"))

        val files = repository.exportChats(listOf(ChatExportRequest("a", null), ChatExportRequest("b", null)))

        assertEquals(2, files.size)
        verify(chatExportWriter, times(2)).write(any())
    }

    @Test
    fun `exportChats writes no files when any chat cannot be built`() = runTest {
        whenever(chatStore.getChatById("a")).thenReturn(chat(chatId = "a"))
        whenever(chatStore.getChatContent("a")).thenReturn(EMPTY_CHAT_JSON)
        whenever(chatStore.getChatById("missing")).thenReturn(null)

        val result = runCatching {
            repository.exportChats(listOf(ChatExportRequest("a", null), ChatExportRequest("missing", null)))
        }

        assertTrue(result.isFailure)
        verify(chatExportWriter, never()).write(any())
    }

    private fun chat(
        chatId: String,
        title: String = "Title",
        model: String = "gpt-5-mini",
        lastEdit: String = "2026-04-01T00:00:00.000Z",
        pinned: Boolean = false,
        fileRefs: List<String> = emptyList(),
        isImageGeneration: Boolean = false,
        isVoice: Boolean = false,
    ): DuckAiChat = DuckAiChat(
        chatId = chatId,
        title = title,
        model = model,
        lastEdit = lastEdit,
        pinned = pinned,
        fileRefs = fileRefs,
        isImageGeneration = isImageGeneration,
        isVoice = isVoice,
    )

    private companion object {
        const val FALLBACK = "Untitled chat"
        const val EMPTY_CHAT_JSON = """{"model":"gpt-5-mini","messages":[]}"""
    }
}
