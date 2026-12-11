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

package com.duckduckgo.app.browser.mode

import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.browsermode.api.BrowserMode.FIRE
import com.duckduckgo.browsermode.api.BrowserMode.REGULAR
import com.duckduckgo.browsermode.api.BrowserModeDataProvider
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class TabBrowserModeLocatorImplTest {

    private val regularTabs: TabRepository = mock()
    private val fireTabs: TabRepository = mock()
    private val tabRepositories: BrowserModeDataProvider<TabRepository> = mock {
        on { forMode(REGULAR) } doReturn regularTabs
        on { forMode(FIRE) } doReturn fireTabs
    }

    private val testee = TabBrowserModeLocatorImpl(tabRepositories)

    @Test
    fun whenCurrentModeHoldsTheTabThenReturnsCurrentModeWithoutReadingTheOther() = runTest {
        givenTab(fireTabs, TAB_ID)

        assertEquals(FIRE, testee.modeHolding(TAB_ID, currentMode = FIRE))
        verify(regularTabs, never()).getTab(any())
    }

    @Test
    fun whenOtherModeHoldsTheTabThenReturnsOtherMode() = runTest {
        givenTab(regularTabs, TAB_ID)

        assertEquals(REGULAR, testee.modeHolding(TAB_ID, currentMode = FIRE))
    }

    @Test
    fun whenNoModeHoldsTheTabThenReturnsNull() = runTest {
        assertNull(testee.modeHolding(TAB_ID, currentMode = REGULAR))
    }

    private suspend fun givenTab(repository: TabRepository, tabId: String) {
        whenever(repository.getTab(tabId)).thenReturn(TabEntity(tabId = tabId))
    }

    private companion object {
        const val TAB_ID = "tab"
    }
}
