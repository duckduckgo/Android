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

package com.duckduckgo.app.browser.newaddressbaroption

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.common.test.CoroutineTestRule
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NewAddressBarPickerDataStoreTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val testDataStore: DataStore<Preferences> =
        PreferenceDataStoreFactory.create(
            scope = coroutineRule.testScope,
            produceFile = { context.preferencesDataStoreFile("new_address_bar_picker_store") },
        )

    private val testee: NewAddressBarPickerDataStore =
        SharedPreferencesNewAddressBarPickerDataStore(
            testDataStore,
            coroutineRule.testDispatcherProvider,
        )

    @Test
    fun `when wasShown called initially then returns false`() = runTest {
        assertFalse(testee.wasShown())
    }

    @Test
    fun `when setAsShown called then wasShown returns true`() = runTest {
        testee.setAsShown()
        assertTrue(testee.wasShown())
    }

    @Test
    fun `when previous version stored picker history then both fields can be read`() = runTest {
        testDataStore.edit { preferences ->
            preferences[booleanPreferencesKey("NEW_ADDRESS_BAR_PICKER_WAS_SHOWN")] = true
            preferences[intPreferencesKey("NEW_ADDRESS_BAR_PICKER_DISPLAY_COUNT")] = 2
        }

        assertTrue(testee.wasShown())
        assertEquals(2, testee.displayCount())
    }

    @Test
    fun `when never displayed then displayCount is 0`() = runTest {
        assertEquals(0, testee.displayCount())
    }

    @Test
    fun `when marking as shown then the previous display count is preserved`() = runTest {
        testDataStore.edit { preferences ->
            preferences[intPreferencesKey("NEW_ADDRESS_BAR_PICKER_DISPLAY_COUNT")] = 1
        }

        testee.setAsShown()

        assertTrue(testee.wasShown())
        assertEquals(1, testee.displayCount())
    }
}
