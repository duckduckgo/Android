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

package com.duckduckgo.duckchat.impl.store

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.duckchat.impl.contextual.ContextualEntryPrompt
import com.duckduckgo.duckchat.impl.contextual.RealContextualEntryPromptStore
import com.squareup.moshi.Moshi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class RealDuckChatContextualDataStoreTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val tabs = BrowserMode.entries.associateWith { mutableMapOf<String, TabEntity>() }
    private val entryPromptStore = RealContextualEntryPromptStore()

    private lateinit var testDataStore: GatedDataStore
    private lateinit var testee: RealDuckChatContextualDataStore

    @Before
    fun setup() {
        testDataStore = GatedDataStore(
            PreferenceDataStoreFactory.create(
                scope = coroutineRule.testScope,
                produceFile = { context.preferencesDataStoreFile("duck_chat_context_store_${UUID.randomUUID()}") },
            ),
        )

        val tabLookup = object : ContextualTabLookup {
            override suspend fun contains(tabId: String, mode: BrowserMode) = tabId in tabs.getValue(mode)

            override suspend fun missingTabs(tabIds: Set<String>) = tabIds.filterNot { tabId -> tabs.values.any { tabId in it } }.toSet()
        }

        testee =
            RealDuckChatContextualDataStore(
                testDataStore,
                coroutineRule.testScope,
                coroutineRule.testDispatcherProvider,
                Moshi.Builder().build(),
                entryPromptStore,
                tabLookup,
            )
    }

    @Test
    fun whenPersistTabChatUrlThenItCanBeRetrieved() = runTest {
        val tabId = "tab-id"
        val url = "https://example.com"
        addTab(tabId)

        testee.persistTabChatUrl(tabId, url, BrowserMode.REGULAR)

        assertEquals(url, testee.getTabChatUrl(tabId))
    }

    @Test
    fun whenPersistMultipleTabChatUrlsThenEachCanBeRetrieved() = runTest {
        val tabOne = "tab-1"
        val urlOne = "https://example.com/one"
        val tabTwo = "tab-2"
        val urlTwo = "https://example.com/two"
        addTab(tabOne)
        addTab(tabTwo)

        testee.persistTabChatUrl(tabOne, urlOne, BrowserMode.REGULAR)
        testee.persistTabChatUrl(tabTwo, urlTwo, BrowserMode.REGULAR)

        assertEquals(urlOne, testee.getTabChatUrl(tabOne))
        assertEquals(urlTwo, testee.getTabChatUrl(tabTwo))
    }

    @Test
    fun whenClearTabChatUrlThenOnlyThatEntryIsRemoved() = runTest {
        val tabToClear = "tab-to-clear"
        val remainingTab = "tab-to-keep"
        addTab(tabToClear)
        addTab(remainingTab)

        testee.persistTabChatUrl(tabToClear, "https://example.com/clear", BrowserMode.REGULAR)
        testee.persistTabChatUrl(remainingTab, "https://example.com/keep", BrowserMode.REGULAR)
        testee.persistTabClosedTimestamp(tabToClear, 111L, BrowserMode.REGULAR)

        testee.resetTabChat(tabToClear)
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

        assertNull(testee.getTabChatUrl(tabToClear))
        assertEquals("https://example.com/keep", testee.getTabChatUrl(remainingTab))
        assertEquals(111L, testee.getTabClosedTimestamp(tabToClear))
    }

    @Test
    fun whenCallerIsCancelledDuringResetTabChatThenChatUrlIsStillCleared() = runTest {
        val tabId = "tab-id"
        addTab(tabId)
        testee.persistTabChatUrl(tabId, "https://example.com/old", BrowserMode.REGULAR)

        val writeGate = CompletableDeferred<Unit>()
        testDataStore.gate = writeGate
        val caller = launch(start = CoroutineStart.UNDISPATCHED) { testee.resetTabChat(tabId) }
        caller.cancel()
        writeGate.complete(Unit)
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

        assertNull(testee.getTabChatUrl(tabId))
    }

    @Test
    fun whenPersistTabClosedTimestampThenItCanBeRetrieved() = runTest {
        val tabId = "tab-id"
        val timestamp = 123_456L
        addTab(tabId)

        testee.persistTabClosedTimestamp(tabId, timestamp, BrowserMode.REGULAR)

        assertEquals(timestamp, testee.getTabClosedTimestamp(tabId))
    }

    @Test
    fun whenClearTabStateThenOnlyThatTabsContextualDataIsRemoved() = runTest {
        val tabToClear = "tab-to-clear"
        val remainingTab = "tab-to-keep"
        addTab(tabToClear)
        addTab(remainingTab)

        testee.persistTabChatUrl(tabToClear, "https://example.com/clear", BrowserMode.REGULAR)
        testee.persistTabChatUrl(remainingTab, "https://example.com/keep", BrowserMode.REGULAR)
        testee.persistTabClosedTimestamp(tabToClear, 111L, BrowserMode.REGULAR)
        testee.persistTabClosedTimestamp(remainingTab, 222L, BrowserMode.REGULAR)
        val prompt = ContextualEntryPrompt(tabToClear, mock(), serializedPageContext = null)
        entryPromptStore.store(prompt)
        entryPromptStore.store(prompt.copy(tabId = remainingTab))

        testee.clearTabState(listOf(tabToClear))
        testee.clearTabState(listOf(tabToClear))

        assertNull(testee.getTabChatUrl(tabToClear))
        assertNull(testee.getTabClosedTimestamp(tabToClear))
        assertNull(entryPromptStore.consume(tabToClear))
        assertEquals("https://example.com/keep", testee.getTabChatUrl(remainingTab))
        assertEquals(222L, testee.getTabClosedTimestamp(remainingTab))
        assertEquals(prompt.copy(tabId = remainingTab), entryPromptStore.consume(remainingTab))
    }

    @Test
    fun whenCallbacksWriteAfterTabRemovalThenNoContextualStateIsCreated() = runTest {
        val tabId = "removed-tab"
        addTab(tabId)
        testee.persistTabChatUrl(tabId, "https://example.com/open", BrowserMode.REGULAR)
        testee.persistTabClosedTimestamp(tabId, 111L, BrowserMode.REGULAR)

        tabs.getValue(BrowserMode.REGULAR).remove(tabId)
        testee.clearTabState(listOf(tabId))
        testee.persistTabChatUrl(tabId, "https://example.com/late", BrowserMode.REGULAR)
        testee.persistTabClosedTimestamp(tabId, 222L, BrowserMode.REGULAR)

        assertNull(testee.getTabChatUrl(tabId))
        assertNull(testee.getTabClosedTimestamp(tabId))
    }

    @Test
    fun whenAppStartsThenRemoveOrphanedStateAndKeepTabsInBothModesIncludingUndoableTabs() = runTest {
        addTab("orphan")
        addTab("regular")
        addTab("fire", BrowserMode.FIRE)
        addTab("undoable", deletable = true)
        testee.persistTabChatUrl("orphan", "https://example.com/orphan", BrowserMode.REGULAR)
        testee.persistTabChatUrl("fire", "https://example.com/fire", BrowserMode.FIRE)
        testee.persistTabClosedTimestamp("orphan", 11L, BrowserMode.REGULAR)
        testee.persistTabClosedTimestamp("regular", 22L, BrowserMode.REGULAR)
        testee.persistTabClosedTimestamp("fire", 33L, BrowserMode.FIRE)
        testee.persistTabClosedTimestamp("undoable", 44L, BrowserMode.REGULAR)
        tabs.getValue(BrowserMode.REGULAR).remove("orphan")

        testee.onCreate(mock())
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

        assertNull(testee.getTabChatUrl("orphan"))
        assertNull(testee.getTabClosedTimestamp("orphan"))
        assertEquals("https://example.com/fire", testee.getTabChatUrl("fire"))
        assertEquals(22L, testee.getTabClosedTimestamp("regular"))
        assertEquals(33L, testee.getTabClosedTimestamp("fire"))
        assertEquals(44L, testee.getTabClosedTimestamp("undoable"))
    }

    @Test
    fun whenClearTabStateForSeveralTabsThenEntriesRemovedOnlyForThoseTabsBeforeReturning() = runTest {
        listOf("tab-a", "tab-b", "tab-c").forEach { addTab(it) }
        testee.persistTabChatUrl("tab-a", "https://example.com/a", BrowserMode.REGULAR)
        testee.persistTabChatUrl("tab-b", "https://example.com/b", BrowserMode.REGULAR)
        testee.persistTabChatUrl("tab-c", "https://example.com/c", BrowserMode.REGULAR)
        testee.persistTabClosedTimestamp("tab-a", 111L, BrowserMode.REGULAR)
        testee.persistTabClosedTimestamp("tab-c", 333L, BrowserMode.REGULAR)

        testee.clearTabState(listOf("tab-a", "tab-b"))

        assertNull(testee.getTabChatUrl("tab-a"))
        assertNull(testee.getTabChatUrl("tab-b"))
        assertNull(testee.getTabClosedTimestamp("tab-a"))
        assertEquals("https://example.com/c", testee.getTabChatUrl("tab-c"))
        assertEquals(333L, testee.getTabClosedTimestamp("tab-c"))
    }

    @Test
    fun whenClearAllThenAllEntriesAreRemoved() = runTest {
        addTab("tab-1")
        addTab("tab-2")
        testee.persistTabChatUrl("tab-1", "https://example.com/one", BrowserMode.REGULAR)
        testee.persistTabChatUrl("tab-2", "https://example.com/two", BrowserMode.REGULAR)
        testee.persistTabClosedTimestamp("tab-1", 111L, BrowserMode.REGULAR)
        testee.persistTabClosedTimestamp("tab-2", 222L, BrowserMode.REGULAR)

        testee.clearAll()

        assertNull(testee.getTabChatUrl("tab-1"))
        assertNull(testee.getTabChatUrl("tab-2"))
        assertNull(testee.getTabClosedTimestamp("tab-1"))
        assertNull(testee.getTabClosedTimestamp("tab-2"))
    }

    private fun addTab(tabId: String, mode: BrowserMode = BrowserMode.REGULAR, deletable: Boolean = false) {
        tabs.getValue(mode)[tabId] = TabEntity(tabId = tabId, deletable = deletable)
    }

    class GatedDataStore(private val delegate: DataStore<Preferences>) : DataStore<Preferences> {
        var gate: CompletableDeferred<Unit>? = null

        override val data: Flow<Preferences> = delegate.data

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            gate?.await()
            return delegate.updateData(transform)
        }
    }
}
