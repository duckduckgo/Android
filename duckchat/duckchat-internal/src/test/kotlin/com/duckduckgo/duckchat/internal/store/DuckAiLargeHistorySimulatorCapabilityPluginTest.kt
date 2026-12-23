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

package com.duckduckgo.duckchat.internal.store

import android.app.Activity
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.duckchat.store.impl.DuckAiMigrationPrefs
import com.duckduckgo.duckchat.store.impl.store.DuckAiBridgeChatEntity
import com.duckduckgo.duckchat.store.impl.store.DuckAiBridgeChatsDao
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlertDialog
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class DuckAiLargeHistorySimulatorCapabilityPluginTest {

    @get:Rule
    val coroutineTestRule = CoroutineTestRule()

    private val chatsDao: DuckAiBridgeChatsDao = mock()
    private val migrationPrefs: DuckAiMigrationPrefs = mock()
    private val activity = Robolectric.buildActivity(Activity::class.java).setup().get()

    private val testee = DuckAiLargeHistorySimulatorCapabilityPlugin(
        chatsDao = chatsDao,
        migrationPrefs = migrationPrefs,
        dispatchers = coroutineTestRule.testDispatcherProvider,
        appCoroutineScope = coroutineTestRule.testScope,
    )

    @Before
    fun setup() {
        whenever(migrationPrefs.isMigrationDone(DuckAiMigrationPrefs.CHATS_KEY)).thenReturn(true)
    }

    @Test
    fun whenAdd100SelectedThenSeedsReportSizedChatsInOneWrite() = runTest {
        selectOption(ADD_100)

        val captor = argumentCaptor<List<DuckAiBridgeChatEntity>>()
        verify(chatsDao, times(1)).upsertAll(captor.capture())
        val chats = captor.firstValue
        assertEquals(100, chats.size)
        assertTrue(chats.all { it.chatId.startsWith(SEEDED_PREFIX) && UUID.fromString(it.chatId).toString() == it.chatId })
        val averageChars = chats.sumOf { it.data.length } / chats.size
        assertTrue("average chars was $averageChars", averageChars in 20_000..28_000)
        val chat = JSONObject(chats.first().data)
        assertEquals(chats.first().chatId, chat.getString("chatId"))
        assertEquals(8, chat.getJSONArray("messages").length())
    }

    @Test
    fun whenPresetsSelectedTwiceThenEachAddsNewChats() = runTest {
        selectOption(ADD_500)
        selectOption(ADD_1000)

        val captor = argumentCaptor<List<DuckAiBridgeChatEntity>>()
        verify(chatsDao, times(2)).upsertAll(captor.capture())
        assertEquals(listOf(500, 1_000), captor.allValues.map { it.size })
        assertEquals(1_500, captor.allValues.flatten().map { it.chatId }.toSet().size)
    }

    @Test
    fun whenNativeStorageNotMigratedThenNothingSeeded() = runTest {
        whenever(migrationPrefs.isMigrationDone(DuckAiMigrationPrefs.CHATS_KEY)).thenReturn(false)

        testee.onCapabilityClicked(activity)

        assertNull(ShadowAlertDialog.getLatestAlertDialog())
        verify(chatsDao, never()).upsertAll(any())
    }

    private fun selectOption(index: Int) {
        testee.onCapabilityClicked(activity)
        shadowOf(ShadowAlertDialog.getLatestAlertDialog()).clickOnItem(index)
    }

    private companion object {
        const val SEEDED_PREFIX = "5eed5eed-"
        const val ADD_100 = 0
        const val ADD_500 = 1
        const val ADD_1000 = 2
    }
}
