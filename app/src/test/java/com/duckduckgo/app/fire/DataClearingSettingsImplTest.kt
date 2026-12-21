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

package com.duckduckgo.app.fire

import app.cash.turbine.test
import com.duckduckgo.app.fire.store.FireDataStore
import com.duckduckgo.app.settings.clear.FireClearOption
import com.duckduckgo.browsermode.api.BrowserMode.REGULAR
import com.duckduckgo.dataclearing.api.plugin.ClearableData
import com.duckduckgo.duckchat.api.DuckAiFeatureState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

class DataClearingSettingsImplTest {

    private val automaticOptions = MutableStateFlow<Set<FireClearOption>>(emptySet())
    private val canClearDuckAiChats = MutableStateFlow(true)

    private val fireDataStore: FireDataStore = mock {
        on { getAutomaticClearOptionsFlow() } doReturn automaticOptions
    }
    private val duckAiFeatureState: DuckAiFeatureState = mock()

    private val testee by lazy {
        whenever(duckAiFeatureState.showClearDuckAIChatHistory).thenReturn(canClearDuckAiChats)
        DataClearingSettingsImpl(fireDataStore, duckAiFeatureState)
    }

    @Test
    fun `when automatic clearing is off then nothing is cleared`() = runTest {
        assertEquals(emptySet<ClearableData>(), testee.automaticallyCleared().first())
    }

    @Test
    fun `when every option is selected then each maps to its regular mode data`() = runTest {
        automaticOptions.value = setOf(FireClearOption.TABS, FireClearOption.DATA, FireClearOption.DUCKAI_CHATS)

        assertEquals(
            setOf(
                ClearableData.Tabs.AllForMode(REGULAR),
                ClearableData.BrowserData.AllForMode(REGULAR),
                ClearableData.DuckChats.AllForMode(REGULAR),
            ),
            testee.automaticallyCleared().first(),
        )
    }

    @Test
    fun `when chat clearing is not available then chats are not cleared`() = runTest {
        automaticOptions.value = setOf(FireClearOption.TABS, FireClearOption.DUCKAI_CHATS)
        canClearDuckAiChats.value = false

        assertEquals(setOf(ClearableData.Tabs.AllForMode(REGULAR)), testee.automaticallyCleared().first())
    }

    @Test
    fun `when the options change then the cleared data is emitted again`() = runTest {
        testee.automaticallyCleared().test {
            assertEquals(emptySet<ClearableData>(), awaitItem())

            automaticOptions.value = setOf(FireClearOption.DUCKAI_CHATS)
            assertEquals(setOf(ClearableData.DuckChats.AllForMode(REGULAR)), awaitItem())

            canClearDuckAiChats.value = false
            assertEquals(emptySet<ClearableData>(), awaitItem())
        }
    }
}
