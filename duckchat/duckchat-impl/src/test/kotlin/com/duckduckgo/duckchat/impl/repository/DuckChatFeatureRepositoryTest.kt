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

package com.duckduckgo.duckchat.impl.repository

import android.annotation.SuppressLint
import android.content.Context
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.browsermode.api.BrowserModeDataProvider
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import com.duckduckgo.duckchat.impl.store.DuckChatDataStore
import com.duckduckgo.duckchat.store.impl.DuckAiBridgeStorage
import com.duckduckgo.duckchat.store.impl.DuckAiMigrationPrefs
import com.duckduckgo.duckchat.store.impl.store.DuckAiBridgeSettingEntity
import com.duckduckgo.duckchat.store.impl.store.DuckAiBridgeSettingsDao
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle.State
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.kotlin.argThat
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@SuppressLint("DenyListedApi")
class DuckChatFeatureRepositoryTest {
    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val mockDataStore: DuckChatDataStore = mock()

    private val mockContext: Context = mock()

    private val duckChatFeature = FakeFeatureToggleFactory.create(DuckChatFeature::class.java)
    private val migrationPrefs: DuckAiMigrationPrefs = mock()
    private val storageProvider: BrowserModeDataProvider<DuckAiBridgeStorage> = mock()
    private val regularStorage: DuckAiBridgeStorage = mock()
    private val regularSettings: DuckAiBridgeSettingsDao = mock()

    private val testee = RealDuckChatFeatureRepository(
        mockDataStore,
        mockContext,
        duckChatFeature,
        migrationPrefs,
        lazy { storageProvider },
        coroutineRule.testDispatcherProvider,
    )

    @Before
    fun setUp() {
        duckChatFeature.duckAiNativeStorage().setRawStoredState(State(enable = true))
        whenever(migrationPrefs.isMigrationDone(DuckAiMigrationPrefs.ENTRIES_KEY)).thenReturn(true)
        whenever(storageProvider.forMode(BrowserMode.REGULAR)).thenReturn(regularStorage)
        whenever(regularStorage.settings).thenReturn(regularSettings)
    }

    @Test
    fun whenSetDuckChatUserEnabledThenSetInDataStore() = runTest {
        testee.setDuckChatUserEnabled(true)

        verify(mockDataStore).setDuckChatUserEnabled(true)
    }

    @Test
    fun whenSetShowInBrowserMenuThenSetInDataStore() = runTest {
        testee.setShowInBrowserMenu(true)

        verify(mockDataStore).setShowInBrowserMenu(true)
    }

    @Test
    fun whenSetShowInAddressBarThenSetInDataStore() = runTest {
        testee.setShowInAddressBar(false)

        verify(mockDataStore).setShowInAddressBar(false)
    }

    @Test
    fun whenSetShowInVoiceSearchThenSetInDataStore() = runTest {
        testee.setShowInVoiceSearch(true)

        verify(mockDataStore).setShowInVoiceSearch(true)
    }

    @Test
    fun whenSetShowInVoiceChatThenSetInDataStore() = runTest {
        testee.setShowInVoiceChat(false)

        verify(mockDataStore).setShowInVoiceChat(false)
    }

    @Test
    fun `when setInputScreenUserSetting then set in data store`() = runTest {
        testee.setInputScreenUserSetting(false)

        verify(mockDataStore).setInputScreenUserSetting(false)
    }

    @Test
    fun `when setCosmeticInputScreenUserSetting then set in data store`() = runTest {
        testee.setCosmeticInputScreenUserSetting(true)

        verify(mockDataStore).setCosmeticInputScreenUserSetting(true)
    }

    @Test
    fun `when setCosmeticInputScreenUserSetting false then set in data store`() = runTest {
        testee.setCosmeticInputScreenUserSetting(false)

        verify(mockDataStore).setCosmeticInputScreenUserSetting(false)
    }

    @Test
    fun `when setAutomaticPageContextAttachment then set in data store`() = runTest {
        testee.setAutomaticPageContextAttachment(true)

        verify(mockDataStore).setAutomaticPageContextAttachment(true)
    }

    @Test
    fun whenObserveDuckChatUserEnabledThenObserveDataStore() = runTest {
        whenever(mockDataStore.observeDuckChatUserEnabled()).thenReturn(flowOf(true, false))

        val results = testee.observeDuckChatUserEnabled().take(2).toList()
        assertTrue(results[0])
        assertFalse(results[1])
    }

    @Test
    fun whenObserveShowInBrowserMenuThenObserveDataStore() = runTest {
        whenever(mockDataStore.observeShowInBrowserMenu()).thenReturn(flowOf(true, false))

        val results = testee.observeShowInBrowserMenu().take(2).toList()
        assertTrue(results[0])
        assertFalse(results[1])
    }

    @Test
    fun whenObserveShowInAddressBarThenObserveDataStore() = runTest {
        whenever(mockDataStore.observeShowInAddressBar()).thenReturn(flowOf(false, true))

        val results = testee.observeShowInAddressBar().take(2).toList()
        assertFalse(results[0])
        assertTrue(results[1])
    }

    @Test
    fun whenObserveShowInVoiceSearchThenObserveDataStore() = runTest {
        whenever(mockDataStore.observeShowInVoiceSearch()).thenReturn(flowOf(true, false))

        val results = testee.observeShowInVoiceSearch().take(2).toList()
        assertTrue(results[0])
        assertFalse(results[1])
    }

    @Test
    fun whenObserveShowInVoiceChatThenObserveDataStore() = runTest {
        whenever(mockDataStore.observeShowInVoiceChat()).thenReturn(flowOf(true, false))

        val results = testee.observeShowInVoiceChat().take(2).toList()
        assertTrue(results[0])
        assertFalse(results[1])
    }

    @Test
    fun `when observeInputScreenUserSettingEnabled then observe data store`() = runTest {
        whenever(mockDataStore.observeInputScreenUserSettingEnabled()).thenReturn(flowOf(false, true))

        val results = testee.observeInputScreenUserSettingEnabled().take(2).toList()
        assertFalse(results[0])
        assertTrue(results[1])
    }

    @Test
    fun `when observeCosmeticInputScreenUserSettingEnabled then observe data store`() = runTest {
        whenever(mockDataStore.observeCosmeticInputScreenUserSettingEnabled()).thenReturn(flowOf(null, true, false))

        val results = testee.observeCosmeticInputScreenUserSettingEnabled().take(3).toList()
        assertNull(results[0])
        assertTrue(results[1] == true)
        assertTrue(results[2] == false)
    }

    @Test
    fun `when observeAutomaticContextAttachmentUserSettingEnabled then observe data store`() = runTest {
        whenever(mockDataStore.observeAutomaticContextAttachmentUserSettingEnabled()).thenReturn(flowOf(false, true))

        val results = testee.observeAutomaticContextAttachmentUserSettingEnabled().take(2).toList()
        assertFalse(results[0])
        assertTrue(results[1])
    }

    @Test
    fun whenIsDuckChatUserEnabledThenGetFromDataStore() = runTest {
        whenever(mockDataStore.isDuckChatUserEnabled()).thenReturn(false)
        assertFalse(testee.isDuckChatUserEnabled())
    }

    @Test
    fun whenShouldShowInBrowserMenuThenGetFromDataStore() = runTest {
        whenever(mockDataStore.getShowInBrowserMenu()).thenReturn(true)

        assertTrue(testee.shouldShowInBrowserMenu())
    }

    @Test
    fun whenShouldShowInAddressBarThenGetFromDataStore() = runTest {
        whenever(mockDataStore.getShowInAddressBar()).thenReturn(true)
        assertTrue(testee.shouldShowInAddressBar())
    }

    @Test
    fun whenShouldShowInVoiceSearchThenGetFromDataStore() = runTest {
        whenever(mockDataStore.getShowInVoiceSearch()).thenReturn(true)
        assertTrue(testee.shouldShowInVoiceSearch())
    }

    @Test
    fun whenShouldShowInVoiceChatThenGetFromDataStore() = runTest {
        whenever(mockDataStore.getShowInVoiceChat()).thenReturn(true)
        assertTrue(testee.shouldShowInVoiceChat())
    }

    @Test
    fun `when isInputScreenUserSettingEnabled called, then get from data store`() = runTest {
        whenever(mockDataStore.isInputScreenUserSettingEnabled()).thenReturn(true)
        assertTrue(testee.isInputScreenUserSettingEnabled())
    }

    @Test
    fun whenRegisterDuckChatOpenedThenDataStoreCalled() = runTest {
        whenever(mockDataStore.wasOpenedBefore()).thenReturn(false)
        testee.registerOpened()

        verify(mockDataStore).registerOpened()
    }

    @Test
    fun whenRegisterDuckChatOpenedFirstTimeThenWidgetsUpdated() = runTest {
        whenever(mockDataStore.wasOpenedBefore()).thenReturn(false)

        testee.registerOpened()

        verify(mockContext).sendBroadcast(
            argThat { intent -> true },
        )
        verify(mockDataStore).registerOpened()
    }

    @Test
    fun whenRegisterDuckChatOpenedNotFirstTimeThenWidgetsNotUpdated() = runTest {
        whenever(mockDataStore.wasOpenedBefore()).thenReturn(true)

        testee.registerOpened()

        verify(mockContext, never()).sendBroadcast(
            argThat { intent -> true },
        )
        verify(mockDataStore).registerOpened()
    }

    @Test
    fun whenWasOpenedBeforeCheckedThenReturnDataFromTheStore() = runTest {
        whenever(mockDataStore.wasOpenedBefore()).thenReturn(true)

        val result = testee.wasOpenedBefore()

        assertTrue(result)
    }

    @Test
    fun whenIsFirstPromptSubmissionCalledForTheFirstTimeThenReturnTrueAndMarkSubmitted() = runTest {
        whenever(mockDataStore.hasSubmittedPromptBefore()).thenReturn(false)

        val result = testee.checkAndMarkFirstPromptSubmission()

        assertTrue(result)
        verify(mockDataStore).setPromptSubmitted()
    }

    @Test
    fun whenIsFirstPromptSubmissionCalledAfterAPriorSubmissionThenReturnFalseAndDoNotMarkAgain() = runTest {
        whenever(mockDataStore.hasSubmittedPromptBefore()).thenReturn(true)

        val result = testee.checkAndMarkFirstPromptSubmission()

        assertFalse(result)
        verify(mockDataStore, never()).setPromptSubmitted()
    }

    @Test
    fun whenLastSessionTimestampCheckedThenReturnDataFromTheStore() = runTest {
        whenever(mockDataStore.lastSessionTimestamp()).thenReturn(12345L)

        val result = testee.lastSessionTimestamp()

        assertEquals(12345L, result)
    }

    @Test
    fun whenSessionDeltaInMinutesCheckedThenReturnDataFromTheStore() = runTest {
        whenever(mockDataStore.sessionDeltaTimestamp()).thenReturn(120000L) // 2 minutes

        val result = testee.sessionDeltaInMinutes()

        assertEquals(2L, result)
    }

    @Test
    fun whenSetAppBackgroundTimestampThenSetInDataStore() = runTest {
        testee.setAppBackgroundTimestamp(12345L)

        verify(mockDataStore).setAppBackgroundTimestamp(12345L)
    }

    @Test
    fun whenGetAppBackgroundTimestampCheckedThenReturnDataFromTheStore() = runTest {
        whenever(mockDataStore.getAppBackgroundTimestamp()).thenReturn(12345L)

        val result = testee.getAppBackgroundTimestamp()

        assertEquals(12345L, result)
    }

    @Test
    fun whenSetAIChatHistoryEnabledThenSetInDataStore() = runTest {
        testee.setAIChatHistoryEnabled(true)

        verify(mockDataStore).setAIChatHistoryEnabled(true)
    }

    @Test
    fun `when native storage toggle off then isAIChatHistoryEnabled returns legacy flag`() = runTest {
        duckChatFeature.duckAiNativeStorage().setRawStoredState(State(enable = false))
        givenNativeValue("\"0\"")
        whenever(mockDataStore.isAIChatHistoryEnabled()).thenReturn(true)

        assertTrue(testee.isAIChatHistoryEnabled())
    }

    @Test
    fun `when entries migration not done then isAIChatHistoryEnabled returns legacy flag`() = runTest {
        whenever(migrationPrefs.isMigrationDone(DuckAiMigrationPrefs.ENTRIES_KEY)).thenReturn(false)
        givenNativeValue("\"1\"")
        whenever(mockDataStore.isAIChatHistoryEnabled()).thenReturn(false)

        assertFalse(testee.isAIChatHistoryEnabled())
    }

    @Test
    fun `when native storage holds off then isAIChatHistoryEnabled returns false even if legacy flag is on`() = runTest {
        givenNativeValue("\"0\"")
        whenever(mockDataStore.isAIChatHistoryEnabled()).thenReturn(true)

        assertFalse(testee.isAIChatHistoryEnabled())
    }

    @Test
    fun `when native storage holds on then isAIChatHistoryEnabled returns true even if legacy flag is off`() = runTest {
        givenNativeValue("\"1\"")
        whenever(mockDataStore.isAIChatHistoryEnabled()).thenReturn(false)

        assertTrue(testee.isAIChatHistoryEnabled())
    }

    @Test
    fun `when native storage key absent then isAIChatHistoryEnabled returns true`() = runTest {
        whenever(regularSettings.get(IS_RECENT_CHATS_ON_KEY)).thenReturn(null)
        whenever(mockDataStore.isAIChatHistoryEnabled()).thenReturn(false)

        assertTrue(testee.isAIChatHistoryEnabled())
    }

    @Test
    fun `when native storage holds unexpected value then isAIChatHistoryEnabled returns true`() = runTest {
        whenever(mockDataStore.isAIChatHistoryEnabled()).thenReturn(false)

        listOf("0", "", "\"\"", "false", "\"\\u0030\"").forEach { value ->
            givenNativeValue(value)
            assertTrue(value, testee.isAIChatHistoryEnabled())
        }
    }

    @Test
    fun `when native storage holds off with surrounding whitespace then isAIChatHistoryEnabled returns false`() = runTest {
        givenNativeValue(" \"0\"\n")
        whenever(mockDataStore.isAIChatHistoryEnabled()).thenReturn(true)

        assertFalse(testee.isAIChatHistoryEnabled())
    }

    @Test
    fun `when native read throws then isAIChatHistoryEnabled returns legacy flag`() = runTest {
        whenever(regularSettings.get(IS_RECENT_CHATS_ON_KEY)).thenThrow(IllegalStateException())
        whenever(mockDataStore.isAIChatHistoryEnabled()).thenReturn(false)

        assertFalse(testee.isAIChatHistoryEnabled())
    }

    private fun givenNativeValue(value: String) {
        whenever(regularSettings.get(IS_RECENT_CHATS_ON_KEY)).thenReturn(DuckAiBridgeSettingEntity(IS_RECENT_CHATS_ON_KEY, value))
    }

    @Test
    fun `when setChatSuggestionsUserSetting then set in data store`() = runTest {
        testee.setChatSuggestionsUserSetting(true)

        verify(mockDataStore).setChatSuggestionsUserSetting(true)
    }

    @Test
    fun `when setChatSuggestionsUserSetting false then set in data store`() = runTest {
        testee.setChatSuggestionsUserSetting(false)

        verify(mockDataStore).setChatSuggestionsUserSetting(false)
    }

    @Test
    fun `when observeChatSuggestionsUserSettingEnabled then observe data store`() = runTest {
        whenever(mockDataStore.observeChatSuggestionsUserSettingEnabled()).thenReturn(flowOf(true, false))

        val results = testee.observeChatSuggestionsUserSettingEnabled().take(2).toList()
        assertTrue(results[0])
        assertFalse(results[1])
    }

    @Test
    fun `when setDefaultTogglePosition then set in data store`() = runTest {
        testee.setDefaultTogglePosition("DUCK_AI")

        verify(mockDataStore).setDefaultTogglePosition("DUCK_AI")
    }

    @Test
    fun `when getDefaultTogglePosition then get from data store`() = runTest {
        whenever(mockDataStore.getDefaultTogglePosition()).thenReturn("DUCK_AI")
        assertEquals("DUCK_AI", testee.getDefaultTogglePosition())
    }

    @Test
    fun `when getLastUsedTogglePosition then get from data store`() = runTest {
        whenever(mockDataStore.getLastUsedTogglePosition()).thenReturn("DUCK_AI")
        assertEquals("DUCK_AI", testee.getLastUsedTogglePosition())
    }

    @Test
    fun `when observeDefaultTogglePosition then observe data store`() = runTest {
        whenever(mockDataStore.observeDefaultTogglePosition()).thenReturn(MutableStateFlow("DUCK_AI"))

        assertEquals("DUCK_AI", testee.observeDefaultTogglePosition().value)
    }

    @Test
    fun `when setLastUsedTogglePosition then set in data store`() = runTest {
        testee.setLastUsedTogglePosition("SEARCH")

        verify(mockDataStore).setLastUsedTogglePosition("SEARCH")
    }

    @Test
    fun `when observeLastUsedTogglePosition then observe data store`() = runTest {
        whenever(mockDataStore.observeLastUsedTogglePosition()).thenReturn(MutableStateFlow("DUCK_AI"))

        assertEquals("DUCK_AI", testee.observeLastUsedTogglePosition().value)
    }

    private companion object {
        const val IS_RECENT_CHATS_ON_KEY = "isRecentChatsOn"
    }
}
