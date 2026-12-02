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
package com.duckduckgo.duckchat.impl.nativeinput.footer.defaultmodel

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.duckchat.impl.nativeinput.footer.FailingPreferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class DefaultModelNudgeStoreTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val testee = DefaultModelNudgeStore(
        PreferenceDataStoreFactory.create(
            scope = coroutineRule.testScope,
            produceFile = { context.preferencesDataStoreFile("default_model_nudge_${UUID.randomUUID()}") },
        ),
    )

    @Test
    fun whenNothingRecordedThenNudgeIsNotDue() = runTest {
        assertFalse(testee.state.first().isDueFor(SONNET))
    }

    @Test
    fun whenOneChatSentOnAModelThenFirstNudgeIsDueOnlyForThatModel() = runTest {
        testee.recordSentChat(SONNET)

        val state = testee.state.first()
        assertTrue(state.isDueFor(SONNET))
        assertFalse(state.isDueFor(OPUS))
        assertFalse(state.isDueFor(null))
    }

    @Test
    fun whenAChatIsSentOnAnotherModelThenTheStreakRestartsOnIt() = runTest {
        testee.recordSentChat(SONNET)
        testee.recordSentChat(SONNET)
        testee.recordSentChat(OPUS)

        assertEquals(DefaultModelNudgeState(streakModelId = OPUS, streakChats = 1), testee.state.first())
    }

    @Test
    fun whenAChatIsSentOnTheDefaultModelThenTheStreakEnds() = runTest {
        testee.recordSentChat(SONNET)
        testee.recordSentChat(null)

        assertEquals(DefaultModelNudgeState(), testee.state.first())
    }

    @Test
    fun whenNudgeShownThenTheNextOneNeedsTwoChats() = runTest {
        testee.recordSentChat(SONNET)
        testee.recordNudgeShown()
        testee.recordSentChat(SONNET)
        assertFalse(testee.state.first().isDueFor(SONNET))

        testee.recordSentChat(SONNET)

        assertTrue(testee.state.first().isDueFor(SONNET))
    }

    @Test
    fun whenDismissedOnceThenNotRetired() = runTest {
        testee.recordDismissal()

        assertFalse(testee.state.first().isRetired)
    }

    @Test
    fun whenDismissedTwiceThenRetiredAndNeverDue() = runTest {
        testee.recordDismissal()
        testee.recordDismissal()
        testee.recordSentChat(SONNET)

        val state = testee.state.first()
        assertTrue(state.isRetired)
        assertFalse(state.isDueFor(SONNET))
    }

    @Test
    fun whenSettingsOpenedThenRetired() = runTest {
        testee.recordSettingsOpened()

        assertTrue(testee.state.first().isRetired)
    }

    @Test
    fun whenDataStoreFailsThenWritesDoNotThrowAndNudgeIsNotDue() = runTest {
        val failing = DefaultModelNudgeStore(FailingPreferencesDataStore())

        failing.recordSentChat(SONNET)
        failing.recordNudgeShown()
        failing.recordDismissal()
        failing.recordSettingsOpened()

        assertFalse(failing.state.first().isDueFor(SONNET))
    }

    private companion object {
        const val SONNET = "claude-sonnet-4-6"
        const val OPUS = "claude-opus-4-8"
    }
}
