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
        assertEquals(DefaultModelNudgeState(nonDefaultPicks = 0, shown = false), testee.state.first())
        assertFalse(testee.state.first().isDue)
    }

    @Test
    fun whenOneNonDefaultPickThenNudgeIsNotDue() = runTest {
        testee.recordNonDefaultPick()

        assertFalse(testee.state.first().isDue)
    }

    @Test
    fun whenSecondNonDefaultPickThenNudgeIsDue() = runTest {
        testee.recordNonDefaultPick()
        testee.recordNonDefaultPick()

        assertTrue(testee.state.first().isDue)
    }

    @Test
    fun whenMarkedShownThenNudgeIsNeverDueAgain() = runTest {
        testee.recordNonDefaultPick()
        testee.recordNonDefaultPick()
        testee.markShown()
        testee.recordNonDefaultPick()

        assertFalse(testee.state.first().isDue)
    }

    @Test
    fun whenDataStoreFailsThenWritesDoNotThrowAndNudgeIsNotDue() = runTest {
        val failing = DefaultModelNudgeStore(FailingPreferencesDataStore())

        failing.recordNonDefaultPick()
        failing.markShown()

        assertFalse(failing.state.first().isDue)
    }
}
