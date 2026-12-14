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

package com.duckduckgo.pir.internal.settings

import com.duckduckgo.common.test.api.InMemorySharedPreferences
import com.duckduckgo.data.store.api.SharedPreferencesProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock

class RealPirInternalSettingsDataStoreTest {

    private val preferences = InMemorySharedPreferences()
    private val preferencesProvider: SharedPreferencesProvider = mock {
        on { getSharedPreferences(any(), any(), any()) } doReturn preferences
    }

    @Test
    fun whenUnsetThenEnvironmentIsProduction() {
        assertEquals(PirEnvironment.PRODUCTION, store().environment)
    }

    @Test
    fun whenStagingSavedThenStagingIsReadBack() {
        store().environment = PirEnvironment.STAGING

        assertEquals(PirEnvironment.STAGING, store().environment)
    }

    @Test
    fun whenProductionSavedAfterStagingThenProductionIsReadBack() {
        store().environment = PirEnvironment.STAGING
        store().environment = PirEnvironment.PRODUCTION

        assertEquals(PirEnvironment.PRODUCTION, store().environment)
    }

    @Test
    fun whenStoredValueIsUnknownThenEnvironmentIsProduction() {
        store().environment = PirEnvironment.STAGING
        preferences.all.keys.forEach { key -> preferences.edit().putString(key, "QA").apply() }

        assertEquals(PirEnvironment.PRODUCTION, store().environment)
    }

    private fun store() = RealPirInternalSettingsDataStore(preferencesProvider)
}
