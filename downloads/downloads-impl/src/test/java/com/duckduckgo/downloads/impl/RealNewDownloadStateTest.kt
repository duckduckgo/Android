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

package com.duckduckgo.downloads.impl

import androidx.core.content.edit
import app.cash.turbine.test
import com.duckduckgo.common.test.api.InMemorySharedPreferences
import com.duckduckgo.data.store.api.SharedPreferencesProvider
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock

class RealNewDownloadStateTest {

    private val preferences = InMemorySharedPreferences()
    private val preferencesProvider: SharedPreferencesProvider = mock {
        on { getSharedPreferences(any(), any(), any()) } doReturn preferences
    }

    private val newDownloadState = RealNewDownloadState(preferencesProvider)

    @Test
    fun whenNothingHasHappenedThenNewDownloadCountIsZero() {
        assertEquals(0, newDownloadState.newDownloadCount())
    }

    @Test
    fun whenDownloadsCompleteThenNewDownloadCountCountsEachOne() {
        repeat(3) { newDownloadState.onDownloadComplete() }

        assertEquals(3, newDownloadState.newDownloadCount())
    }

    @Test
    fun whenOnDownloadCompleteThenFlowEmitsIncrementedCount() = runTest {
        newDownloadState.newDownloadCountFlow.test {
            assertEquals(0, awaitItem())

            newDownloadState.onDownloadComplete()
            assertEquals(1, awaitItem())

            newDownloadState.onDownloadComplete()
            assertEquals(2, awaitItem())
        }
    }

    @Test
    fun whenOnNewDownloadAcknowledgedThenNewDownloadCountIsZero() {
        repeat(2) { newDownloadState.onDownloadComplete() }

        newDownloadState.onNewDownloadAcknowledged()

        assertEquals(0, newDownloadState.newDownloadCount())
    }

    @Test
    fun whenOnNewDownloadAcknowledgedThenFlowEmitsZero() = runTest {
        newDownloadState.onDownloadComplete()

        newDownloadState.newDownloadCountFlow.test {
            assertEquals(1, awaitItem())

            newDownloadState.onNewDownloadAcknowledged()

            assertEquals(0, awaitItem())
        }
    }

    @Test
    fun whenRecreatedThenNewDownloadCountIsRestored() {
        repeat(2) { newDownloadState.onDownloadComplete() }

        assertEquals(2, RealNewDownloadState(preferencesProvider).newDownloadCount())
    }

    @Test
    fun whenOnlyLegacyNewDownloadFlagIsStoredThenNewDownloadCountIsOne() {
        preferences.edit { putBoolean("KEY_HAS_NEW_DOWNLOAD", true) }

        assertEquals(1, RealNewDownloadState(preferencesProvider).newDownloadCount())
    }

    @Test
    fun whenLegacyFlagWasMigratedAndAcknowledgedThenItIsNotCountedAgain() {
        preferences.edit { putBoolean("KEY_HAS_NEW_DOWNLOAD", true) }
        RealNewDownloadState(preferencesProvider).onNewDownloadAcknowledged()

        assertEquals(0, RealNewDownloadState(preferencesProvider).newDownloadCount())
    }
}
