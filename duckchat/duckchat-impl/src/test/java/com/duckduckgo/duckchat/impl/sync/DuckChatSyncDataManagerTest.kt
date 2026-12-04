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

import android.annotation.SuppressLint
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import com.duckduckgo.duckchat.impl.repository.DuckChatFeatureRepository
import com.duckduckgo.duckchat.store.impl.DuckAiChat
import com.duckduckgo.duckchat.store.impl.DuckAiChatStore
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.sync.api.engine.DeletableType
import com.duckduckgo.sync.api.engine.FeatureSyncError
import com.duckduckgo.sync.api.engine.SyncChangesRequest
import com.duckduckgo.sync.api.engine.SyncChangesResponse
import com.duckduckgo.sync.api.engine.SyncDeletionResponse
import com.duckduckgo.sync.api.engine.SyncErrorResponse
import com.duckduckgo.sync.api.engine.SyncableDataPersister.SyncConflictResolution
import com.duckduckgo.sync.api.engine.SyncableType
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.kotlin.any
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@SuppressLint("DenyListedApi")
class DuckChatSyncDataManagerTest {

    @get:Rule
    val coroutineTestRule: CoroutineTestRule = CoroutineTestRule()

    private val duckChatSyncRepository: DuckChatSyncRepository = mock()

    private val duckChatFeatureRepository: DuckChatFeatureRepository = mock()

    private val appBuildConfig: AppBuildConfig = mock()

    private val duckAiChatStore: DuckAiChatStore = mock()

    private lateinit var testee: DuckChatSyncDataManager

    private val duckChatFeature = FakeFeatureToggleFactory.create(DuckChatFeature::class.java)

    @Before
    fun setUp() = runTest {
        whenever(duckChatFeatureRepository.isAIChatHistoryEnabled()).thenReturn(true)
        whenever(duckChatSyncRepository.getPendingChatDeletions()).thenReturn(emptySet())
        whenever(duckChatSyncRepository.getPendingChatUpdates()).thenReturn(emptySet())
        whenever(duckAiChatStore.getChats()).thenReturn(emptyList())
        testee = DuckChatSyncDataManager(
            duckChatSyncRepository = duckChatSyncRepository,
            duckChatFeatureRepository = duckChatFeatureRepository,
            dispatchers = coroutineTestRule.testDispatcherProvider,
            appBuildConfig = appBuildConfig,
            duckChatFeature = duckChatFeature,
            appCoroutineScope = coroutineTestRule.testScope,
            duckAiChatStore = duckAiChatStore,
        )
    }

    @Test
    fun whenGetDeletableTypeThenReturnsDuckAiChats() {
        assertEquals(DeletableType.DUCK_AI_CHATS, testee.getDeletableType())
    }

    @Test
    fun whenGetTypeThenReturnsDuckAiChats() {
        assertEquals(SyncableType.DUCK_AI_CHATS, testee.getType())
    }

    @Test
    fun whenGetDeletionsAndFeatureDisabledThenReturnsNull() = runTest {
        duckChatFeature.supportsSyncChatsDeletion().setRawStoredState(Toggle.State(enable = false))
        val result = testee.getDeletions()
        assertNull(result)
    }

    @Test
    fun whenGetDeletionsAndChatHistoryDisabledThenReturnsNull() = runTest {
        duckChatFeature.supportsSyncChatsDeletion().setRawStoredState(Toggle.State(enable = true))
        whenever(duckChatFeatureRepository.isAIChatHistoryEnabled()).thenReturn(false)

        val result = testee.getDeletions()

        assertNull(result)
    }

    @Test
    fun whenGetDeletionsAndFeatureEnabledWithTimestampThenReturnsDeletionRequest() = runTest {
        duckChatFeature.supportsSyncChatsDeletion().setRawStoredState(Toggle.State(enable = true))
        whenever(duckChatFeatureRepository.isAIChatHistoryEnabled()).thenReturn(true)
        whenever(duckChatSyncRepository.getLastDuckAiChatDeletionTimestamp()).thenReturn("2025-01-01T12:00:00Z")

        val result = testee.getDeletions()

        assertEquals(DeletableType.DUCK_AI_CHATS, result?.type)
        assertEquals("2025-01-01T12:00:00Z", result?.untilTimestamp)
    }

    @Test
    fun whenGetDeletionsAndFeatureEnabledWithoutTimestampThenReturnsNull() = runTest {
        duckChatFeature.supportsSyncChatsDeletion().setRawStoredState(Toggle.State(enable = true))
        whenever(duckChatFeatureRepository.isAIChatHistoryEnabled()).thenReturn(true)
        whenever(duckChatSyncRepository.getLastDuckAiChatDeletionTimestamp()).thenReturn(null)
        val result = testee.getDeletions()
        assertNull(result)
    }

    @Test
    fun whenOnSuccessWithTimestampThenRepositoryIsCalledToClearTimestamp() = runTest {
        val response = SyncDeletionResponse(
            type = DeletableType.DUCK_AI_CHATS,
            untilTimestamp = "2025-01-01T12:00:00Z",
        )

        testee.onDeleteSuccess(response)

        verify(duckChatSyncRepository).clearDeletionTimestampIfMatches("2025-01-01T12:00:00Z")
    }

    @Test
    fun whenOnSuccessWithoutTimestampThenRepositoryIsNotCalled() = runTest {
        val response = SyncDeletionResponse(
            type = DeletableType.DUCK_AI_CHATS,
            untilTimestamp = null,
        )

        testee.onDeleteSuccess(response)

        verify(duckChatSyncRepository, never()).clearDeletionTimestampIfMatches(any())
    }

    @Test
    fun whenOnErrorThenRepositoryIsNotCalled() = runTest {
        val error = SyncErrorResponse(
            type = DeletableType.DUCK_AI_CHATS,
            featureSyncError = FeatureSyncError.INVALID_REQUEST,
        )

        testee.onDeleteError(error)

        verify(duckChatSyncRepository, never()).clearDeletionTimestampIfMatches(any())
    }

    @Test
    fun whenGetChangesAndFeatureDisabledThenReturnsEmpty() = runTest {
        duckChatFeature.supportsSyncChatsDeletion().setRawStoredState(Toggle.State(enable = false))

        val result = testee.getChanges()

        assertTrue(result.isEmpty())
    }

    @Test
    fun whenGetChangesAndChatHistoryDisabledThenReturnsEmpty() = runTest {
        duckChatFeature.supportsSyncChatsDeletion().setRawStoredState(Toggle.State(enable = true))
        whenever(duckChatFeatureRepository.isAIChatHistoryEnabled()).thenReturn(false)

        val result = testee.getChanges()

        assertTrue(result.isEmpty())
    }

    @Test
    fun whenGetChangesAndNoPendingDeletionsThenReturnsEmpty() = runTest {
        duckChatFeature.supportsSyncChatsDeletion().setRawStoredState(Toggle.State(enable = true))
        whenever(duckChatFeatureRepository.isAIChatHistoryEnabled()).thenReturn(true)
        whenever(duckChatSyncRepository.getPendingChatDeletions()).thenReturn(emptySet())

        val result = testee.getChanges()

        assertTrue(result.isEmpty())
    }

    @Test
    fun whenGetChangesAndPendingDeletionsExistThenReturnsRequest() = runTest {
        duckChatFeature.supportsSyncChatsDeletion().setRawStoredState(Toggle.State(enable = true))
        whenever(duckChatFeatureRepository.isAIChatHistoryEnabled()).thenReturn(true)
        whenever(duckChatSyncRepository.getPendingChatDeletions()).thenReturn(setOf("chat1", "chat2"))

        val result = testee.getChanges()

        assertFalse(result.isEmpty())
        assertEquals(SyncableType.DUCK_AI_CHATS, result.type)
        assertTrue(result.jsonString.contains("chat1"))
        assertTrue(result.jsonString.contains("chat2"))
    }

    @Test
    fun whenOnPatchSuccessThenRemovesOnlySentIds() = runTest {
        val response = SyncChangesResponse(
            type = SyncableType.DUCK_AI_CHATS,
            jsonString = """{"ai_chats":{"entries":[{"id":"chat1","deleted":"2026-01-01T00:00:00Z"
                |,"last_modified":"2026-01-01T00:00:00Z"},
                |{"id":"chat2","deleted":"2026-01-01T00:00:00Z",
                |"last_modified":"2026-01-01T00:00:00Z"}],
                |"last_modified":"2026-01-01T00:00:00Z"}}
            """.trimMargin(),
        )

        testee.onSuccess(response, SyncConflictResolution.DEDUPLICATION)

        verify(duckChatSyncRepository).removePendingChatDeletions(setOf("chat1", "chat2"))
    }

    @Test
    fun whenOnPatchErrorThenPendingQueueIsKept() = runTest {
        val error = SyncErrorResponse(
            type = SyncableType.DUCK_AI_CHATS,
            featureSyncError = FeatureSyncError.INVALID_REQUEST,
        )

        testee.onError(error)

        verify(duckChatSyncRepository, never()).clearPendingChatDeletions()
        verify(duckChatSyncRepository, never()).removePendingChatDeletions(any())
    }

    @Test
    fun whenOnDeleteSuccessThenPendingQueueIsCleared() = runTest {
        val response = SyncDeletionResponse(
            type = DeletableType.DUCK_AI_CHATS,
            untilTimestamp = "2025-01-01T12:00:00Z",
        )

        testee.onDeleteSuccess(response)

        verify(duckChatSyncRepository).clearPendingChatDeletions()
    }

    @Test
    fun whenOnSyncDisabledThenPendingQueueIsCleared() = runTest {
        testee.onSyncDisabled()

        verify(duckChatSyncRepository).clearPendingChatDeletions()
        verify(duckChatSyncRepository).clearPendingChatUpdates()
    }

    @Test
    fun whenGetChangesAndPendingUpdatesExistThenReturnsRequestWithoutTitle() = runTest {
        duckChatFeature.supportsSyncChatsDeletion().setRawStoredState(Toggle.State(enable = true))
        whenever(duckChatFeatureRepository.isAIChatHistoryEnabled()).thenReturn(true)
        whenever(duckChatSyncRepository.getPendingChatDeletions()).thenReturn(emptySet())
        whenever(duckChatSyncRepository.getPendingChatUpdates()).thenReturn(setOf("chat1"))
        whenever(duckAiChatStore.getChats()).thenReturn(
            listOf(stubChat(chatId = "chat1", title = "Hello", pinned = true)),
        )

        val result = testee.getChanges()

        assertFalse(result.isEmpty())
        assertEquals(SyncableType.DUCK_AI_CHATS, result.type)
        assertTrue(result.jsonString.contains("chat1"))
        assertTrue(result.jsonString.contains("\"pinned\":\"pinned\""))
        // Title is omitted until JWE encryption lands on native.
        assertFalse(result.jsonString.contains("\"title\""))
    }

    @Test
    fun whenGetChangesAndUpdatedChatIsUnpinnedThenPinnedFieldIsNull() = runTest {
        duckChatFeature.supportsSyncChatsDeletion().setRawStoredState(Toggle.State(enable = true))
        whenever(duckChatFeatureRepository.isAIChatHistoryEnabled()).thenReturn(true)
        whenever(duckChatSyncRepository.getPendingChatUpdates()).thenReturn(setOf("chat1"))
        whenever(duckAiChatStore.getChats()).thenReturn(
            listOf(stubChat(chatId = "chat1", title = "Hello", pinned = false)),
        )

        val result = testee.getChanges()

        assertTrue(result.jsonString.contains("\"pinned\":null"))
    }

    @Test
    fun whenGetChangesProducesUpdateEntryThenIncludesEditTimestampMatchingClientLastModified() = runTest {
        duckChatFeature.supportsSyncChatsDeletion().setRawStoredState(Toggle.State(enable = true))
        whenever(duckChatFeatureRepository.isAIChatHistoryEnabled()).thenReturn(true)
        whenever(duckChatSyncRepository.getPendingChatUpdates()).thenReturn(setOf("chat1"))
        whenever(duckAiChatStore.getChats()).thenReturn(
            listOf(stubChat(chatId = "chat1", title = "Hello")),
        )

        val result = testee.getChanges()

        val entry = org.json.JSONArray(result.jsonString).getJSONObject(0)
        assertEquals(entry.getString("client_last_modified"), entry.getString("edit_timestamp"))
    }

    @Test
    fun whenGetChangesAndPendingUpdateMissingFromStoreThenEntryIsOmitted() = runTest {
        duckChatFeature.supportsSyncChatsDeletion().setRawStoredState(Toggle.State(enable = true))
        whenever(duckChatFeatureRepository.isAIChatHistoryEnabled()).thenReturn(true)
        whenever(duckChatSyncRepository.getPendingChatDeletions()).thenReturn(emptySet())
        whenever(duckChatSyncRepository.getPendingChatUpdates()).thenReturn(setOf("ghost"))
        whenever(duckAiChatStore.getChats()).thenReturn(emptyList())

        val result = testee.getChanges()

        assertTrue(result.isEmpty())
    }

    @Test
    fun whenGetChangesWithBothDeletionsAndUpdatesThenPayloadContainsBoth() = runTest {
        duckChatFeature.supportsSyncChatsDeletion().setRawStoredState(Toggle.State(enable = true))
        whenever(duckChatFeatureRepository.isAIChatHistoryEnabled()).thenReturn(true)
        whenever(duckChatSyncRepository.getPendingChatDeletions()).thenReturn(setOf("delMe"))
        whenever(duckChatSyncRepository.getPendingChatUpdates()).thenReturn(setOf("renameMe"))
        whenever(duckAiChatStore.getChats()).thenReturn(
            listOf(stubChat(chatId = "renameMe", title = "New name")),
        )

        val result = testee.getChanges()

        assertFalse(result.isEmpty())
        assertTrue(result.jsonString.contains("delMe"))
        assertTrue(result.jsonString.contains("\"deleted\":\"true\""))
        assertTrue(result.jsonString.contains("renameMe"))
        // Title is omitted from update entries until JWE encryption lands on native.
        assertFalse(result.jsonString.contains("\"title\""))
    }

    @Test
    fun whenChatIdIsInBothQueuesThenDeletionWinsAndUpdateIsDropped() = runTest {
        duckChatFeature.supportsSyncChatsDeletion().setRawStoredState(Toggle.State(enable = true))
        whenever(duckChatFeatureRepository.isAIChatHistoryEnabled()).thenReturn(true)
        whenever(duckChatSyncRepository.getPendingChatDeletions()).thenReturn(setOf("dupe"))
        whenever(duckChatSyncRepository.getPendingChatUpdates()).thenReturn(setOf("dupe"))
        whenever(duckAiChatStore.getChats()).thenReturn(
            listOf(stubChat(chatId = "dupe", title = "Pre-delete rename")),
        )

        val result = testee.getChanges()

        assertTrue(result.jsonString.contains("\"deleted\":\"true\""))
        assertFalse(result.jsonString.contains("ENC:Pre-delete rename"))
    }

    @Test
    fun whenOnPatchSuccessWithUpdateEntriesThenOnlyUpdateQueueIsTrimmed() = runTest {
        val response = SyncChangesResponse(
            type = SyncableType.DUCK_AI_CHATS,
            jsonString = """{"ai_chats":{"entries":[{"id":"chat1"},{"id":"chat2"}],"last_modified":"2026-01-01T00:00:00Z"}}""",
        )

        testee.onSuccess(response, SyncConflictResolution.DEDUPLICATION)

        verify(duckChatSyncRepository, never()).removePendingChatDeletions(any())
        verify(duckChatSyncRepository).removePendingChatUpdates(setOf("chat1", "chat2"))
    }

    @Test
    fun whenDeletionQueuedWhileUpdateWasInFlightThenAcknowledgedUpdateKeepsTheDeletion() = runTest {
        whenever(duckAiChatStore.getChats()).thenReturn(listOf(stubChat(chatId = "a", pinned = true)))
        val response = SyncChangesResponse(
            type = SyncableType.DUCK_AI_CHATS,
            jsonString = """{"ai_chats":{"entries":[{"id":"a","pinned":"pinned"}]}}""",
        )

        testee.onSuccess(response, SyncConflictResolution.TIMESTAMP)

        verify(duckChatSyncRepository, never()).removePendingChatDeletions(any())
        verify(duckChatSyncRepository).removePendingChatUpdates(setOf("a"))
    }

    @Test
    fun whenUpdateQueuedWhileDeletionWasInFlightThenAcknowledgedDeletionKeepsTheUpdate() = runTest {
        val response = SyncChangesResponse(
            type = SyncableType.DUCK_AI_CHATS,
            jsonString = """{"ai_chats":{"entries":[{"id":"a","deleted":"true"}]}}""",
        )

        testee.onSuccess(response, SyncConflictResolution.TIMESTAMP)

        verify(duckChatSyncRepository).removePendingChatDeletions(setOf("a"))
        verify(duckChatSyncRepository, never()).removePendingChatUpdates(any())
    }

    @Test
    fun whenChatWasUnpinnedWhileItsPinWasInFlightThenUpdateStaysQueued() = runTest {
        whenever(duckAiChatStore.getChats()).thenReturn(listOf(stubChat(chatId = "a", pinned = false)))
        val response = SyncChangesResponse(
            type = SyncableType.DUCK_AI_CHATS,
            jsonString = """{"ai_chats":{"entries":[{"id":"a","pinned":"pinned"}]}}""",
        )

        testee.onSuccess(response, SyncConflictResolution.TIMESTAMP)

        verify(duckChatSyncRepository, never()).removePendingChatUpdates(any())
    }

    @Test
    fun whenChatWasPinnedWhileItsUnpinWasInFlightThenUpdateStaysQueued() = runTest {
        whenever(duckAiChatStore.getChats()).thenReturn(listOf(stubChat(chatId = "a", pinned = true)))
        val response = SyncChangesResponse(
            type = SyncableType.DUCK_AI_CHATS,
            jsonString = """{"ai_chats":{"entries":[{"id":"a","pinned":null}]}}""",
        )

        testee.onSuccess(response, SyncConflictResolution.TIMESTAMP)

        verify(duckChatSyncRepository, never()).removePendingChatUpdates(any())
    }

    @Test
    fun whenReplyHasEmptyPinnedForUnpinnedChatThenUpdateIsRemovedFromQueue() = runTest {
        whenever(duckAiChatStore.getChats()).thenReturn(listOf(stubChat(chatId = "a", pinned = false)))
        val response = SyncChangesResponse(
            type = SyncableType.DUCK_AI_CHATS,
            jsonString = """{"ai_chats":{"entries":[{"id":"a","pinned":""}]}}""",
        )

        testee.onSuccess(response, SyncConflictResolution.TIMESTAMP)

        verify(duckChatSyncRepository).removePendingChatUpdates(setOf("a"))
    }

    @Test
    fun whenReplyOmitsPinnedForUnpinnedChatThenUpdateIsRemovedFromQueue() = runTest {
        whenever(duckAiChatStore.getChats()).thenReturn(listOf(stubChat(chatId = "a", pinned = false)))
        val response = SyncChangesResponse(
            type = SyncableType.DUCK_AI_CHATS,
            jsonString = """{"ai_chats":{"entries":[{"id":"a"}]}}""",
        )

        testee.onSuccess(response, SyncConflictResolution.TIMESTAMP)

        verify(duckChatSyncRepository).removePendingChatUpdates(setOf("a"))
    }

    @Test
    fun whenReplyOmitsPinnedAndChatWasPinnedWhileUnpinWasInFlightThenUpdateStaysQueued() = runTest {
        whenever(duckAiChatStore.getChats()).thenReturn(listOf(stubChat(chatId = "a", pinned = true)))
        val response = SyncChangesResponse(
            type = SyncableType.DUCK_AI_CHATS,
            jsonString = """{"ai_chats":{"entries":[{"id":"a"}]}}""",
        )

        testee.onSuccess(response, SyncConflictResolution.TIMESTAMP)

        verify(duckChatSyncRepository, never()).removePendingChatUpdates(any())
    }

    @Test
    fun whenReplyHasEmptyDeletedThenEntryIsAcknowledgedAsUpdate() = runTest {
        val response = SyncChangesResponse(
            type = SyncableType.DUCK_AI_CHATS,
            jsonString = """{"ai_chats":{"entries":[{"id":"a","deleted":""}]}}""",
        )

        testee.onSuccess(response, SyncConflictResolution.TIMESTAMP)

        verify(duckChatSyncRepository, never()).removePendingChatDeletions(any())
        verify(duckChatSyncRepository).removePendingChatUpdates(setOf("a"))
    }

    @Test
    fun whenOnSuccessWithEntriesInRequestShapeThenEachIdLeavesItsOwnQueue() = runTest {
        val response = SyncChangesResponse(
            type = SyncableType.DUCK_AI_CHATS,
            jsonString = """{"ai_chats":{"entries":[{"id":"del1","deleted":"true"},
                |{"id":"upd1","client_last_modified":"2026-01-01T00:00:00Z","edit_timestamp":"2026-01-01T00:00:00Z","pinned":null}]}}
            """.trimMargin(),
        )

        testee.onSuccess(response, SyncConflictResolution.TIMESTAMP)

        verify(duckChatSyncRepository).removePendingChatDeletions(setOf("del1"))
        verify(duckChatSyncRepository).removePendingChatUpdates(setOf("upd1"))
    }

    @Test
    fun whenPendingDeletionsExceedBatchLimitThenRequestCarriesOnly100Entries() = runTest {
        whenever(duckChatSyncRepository.getPendingChatDeletions()).thenReturn(ids("del", 150))

        val result = testee.getChanges()

        val entries = result.entries()
        assertEquals(100, entries.size)
        assertTrue(entries.all { it.optString("deleted") == "true" })
        assertEquals(100, entries.map { it.getString("id") }.toSet().size)
    }

    @Test
    fun whenDeletionsAndUpdatesExceedBatchLimitThenDeletionsGoFirstAndUpdatesFillTheRest() = runTest {
        val deletions = ids("del", 60)
        val updates = ids("upd", 60)
        whenever(duckChatSyncRepository.getPendingChatDeletions()).thenReturn(deletions)
        whenever(duckChatSyncRepository.getPendingChatUpdates()).thenReturn(updates)
        whenever(duckAiChatStore.getChats()).thenReturn(updates.map { stubChat(chatId = it) })

        val result = testee.getChanges()

        val sentIds = result.entries().map { it.getString("id") }
        assertEquals(100, sentIds.size)
        assertTrue(sentIds.containsAll(deletions))
        assertEquals(40, sentIds.count { it in updates })
    }

    @Test
    fun whenPendingDeletionsFillTheBatchThenNoUpdatesAreSent() = runTest {
        val updates = ids("upd", 5)
        whenever(duckChatSyncRepository.getPendingChatDeletions()).thenReturn(ids("del", 100))
        whenever(duckChatSyncRepository.getPendingChatUpdates()).thenReturn(updates)
        whenever(duckAiChatStore.getChats()).thenReturn(updates.map { stubChat(chatId = it) })

        val result = testee.getChanges()

        val entries = result.entries()
        assertEquals(100, entries.size)
        assertTrue(entries.all { it.optString("deleted") == "true" })
    }

    @Test
    fun whenPendingChangesFitInOneBatchThenAllAreSent() = runTest {
        val updates = ids("upd", 40)
        whenever(duckChatSyncRepository.getPendingChatDeletions()).thenReturn(ids("del", 60))
        whenever(duckChatSyncRepository.getPendingChatUpdates()).thenReturn(updates)
        whenever(duckAiChatStore.getChats()).thenReturn(updates.map { stubChat(chatId = it) })

        val result = testee.getChanges()

        assertEquals(100, result.entries().size)
    }

    @Test
    fun whenPendingUpdateMissingFromStoreThenItIsRemovedFromQueue() = runTest {
        whenever(duckChatSyncRepository.getPendingChatUpdates()).thenReturn(setOf("ghost", "live"))
        whenever(duckAiChatStore.getChats()).thenReturn(listOf(stubChat(chatId = "live")))

        val result = testee.getChanges()

        assertEquals(listOf("live"), result.entries().map { it.getString("id") })
        verify(duckChatSyncRepository).removePendingChatUpdates(setOf("ghost"))
    }

    @Test
    fun whenPatchBatchingDisabledThenAllPendingChangesAreSentInOneRequest() = runTest {
        duckChatFeature.syncChatsPatchBatching().setRawStoredState(Toggle.State(enable = false))
        val updates = ids("upd", 60)
        whenever(duckChatSyncRepository.getPendingChatDeletions()).thenReturn(ids("del", 150))
        whenever(duckChatSyncRepository.getPendingChatUpdates()).thenReturn(updates)
        whenever(duckAiChatStore.getChats()).thenReturn(updates.map { stubChat(chatId = it) })

        val result = testee.getChanges()

        assertEquals(210, result.entries().size)
    }

    @Test
    fun whenPatchBatchingDisabledThenPendingUpdateMissingFromStoreIsRemovedFromQueue() = runTest {
        duckChatFeature.syncChatsPatchBatching().setRawStoredState(Toggle.State(enable = false))
        whenever(duckChatSyncRepository.getPendingChatUpdates()).thenReturn(setOf("ghost", "live"))
        whenever(duckAiChatStore.getChats()).thenReturn(listOf(stubChat(chatId = "live")))

        val result = testee.getChanges()

        assertEquals(listOf("live"), result.entries().map { it.getString("id") })
        verify(duckChatSyncRepository).removePendingChatUpdates(setOf("ghost"))
    }

    private fun ids(prefix: String, count: Int): Set<String> = (1..count).map { "$prefix$it" }.toSet()

    private fun SyncChangesRequest.entries(): List<org.json.JSONObject> {
        val array = org.json.JSONArray(jsonString)
        return (0 until array.length()).map { array.getJSONObject(it) }
    }

    private fun stubChat(
        chatId: String,
        title: String = chatId,
        model: String = "gpt-5-mini",
        lastEdit: String = "2026-04-01T00:00:00.000Z",
        pinned: Boolean = false,
    ) = DuckAiChat(
        chatId = chatId,
        title = title,
        model = model,
        lastEdit = lastEdit,
        pinned = pinned,
    )
}
