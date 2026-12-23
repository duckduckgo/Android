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

package com.duckduckgo.app.tabs.inactive

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.common.test.CoroutineTestRule
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class InactiveTabsPrefsDataStoreTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val testee = InactiveTabsPrefsDataStore(
        PreferenceDataStoreFactory.create(
            scope = coroutineRule.testScope,
            produceFile = { context.preferencesDataStoreFile("inactive_tabs_test") },
        ),
    )

    @Test
    fun whenNothingStoredThenTabsMoveAfter21DaysAndNeverClose() = runTest {
        assertEquals(MoveThreshold.DAYS_21, testee.moveThreshold.first())
        assertEquals(CloseThreshold.NEVER, testee.closeThreshold.first())
        assertFalse(testee.firstTimeTipShown.first())
        assertFalse(testee.autoCloseCardDismissed.first())
        assertFalse(testee.autoCloseReminderShown.first())
    }

    @Test
    fun whenMoveSetToNeverThenCloseIsResetAndStaysNeverWhenMoveIsTurnedBackOn() = runTest {
        testee.setCloseThreshold(CloseThreshold.DAYS_90)

        testee.setMoveThreshold(MoveThreshold.NEVER)
        assertEquals(MoveThreshold.NEVER, testee.moveThreshold.first())
        assertEquals(CloseThreshold.NEVER, testee.closeThreshold.first())

        testee.setMoveThreshold(MoveThreshold.DAYS_7)
        assertEquals(CloseThreshold.NEVER, testee.closeThreshold.first())
    }

    @Test
    fun whenMoveSetToAnotherPeriodThenCloseIsKept() = runTest {
        testee.setCloseThreshold(CloseThreshold.DAYS_50)

        testee.setMoveThreshold(MoveThreshold.DAYS_14)

        assertEquals(MoveThreshold.DAYS_14, testee.moveThreshold.first())
        assertEquals(CloseThreshold.DAYS_50, testee.closeThreshold.first())
    }

    @Test
    fun whenPromptsShownOrDismissedThenRemembered() = runTest {
        testee.setFirstTimeTipShown()
        testee.setAutoCloseCardDismissed()
        testee.setAutoCloseReminderShown()

        assertTrue(testee.firstTimeTipShown.first())
        assertTrue(testee.autoCloseCardDismissed.first())
        assertTrue(testee.autoCloseReminderShown.first())
    }
}
