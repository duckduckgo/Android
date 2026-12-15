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
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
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
    fun whenRegularModeHoldsTheTabThenReturnsRegularModeAndUrl() = runTest {
        givenTab(regularTabs, URL)

        assertEquals(TabInMode(REGULAR, URL), testee.find(TAB_ID))
    }

    @Test
    fun whenFireModeHoldsTheTabThenReturnsFireModeAndUrl() = runTest {
        givenTab(fireTabs, URL)

        assertEquals(TabInMode(FIRE, URL), testee.find(TAB_ID))
    }

    @Test
    fun whenTheTabHasNoUrlThenReturnsItsModeWithoutUrl() = runTest {
        givenTab(fireTabs, url = null)

        assertEquals(TabInMode(FIRE, null), testee.find(TAB_ID))
    }

    @Test
    fun whenNoModeHoldsTheTabThenReturnsNull() = runTest {
        assertNull(testee.find(TAB_ID))
    }

    private suspend fun givenTab(repository: TabRepository, url: String?) {
        whenever(repository.getTab(TAB_ID)).thenReturn(TabEntity(tabId = TAB_ID, url = url))
    }

    private companion object {
        const val TAB_ID = "tab"
        const val URL = "https://duck.ai/chat?chatID=chat"
    }
}
