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

package com.duckduckgo.duckchat.impl.responseready

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.browsermode.api.BrowserMode.FIRE
import com.duckduckgo.browsermode.api.BrowserMode.REGULAR
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.duckchat.api.DuckChat
import com.duckduckgo.duckchat.impl.responseready.ResponseReadyTapDestination.CHAT_MISSING
import com.duckduckgo.duckchat.impl.responseready.ResponseReadyTapDestination.EXISTING_TAB
import com.duckduckgo.duckchat.impl.responseready.ResponseReadyTapDestination.NEW_TAB
import com.duckduckgo.duckchat.store.impl.DuckAiChat
import com.duckduckgo.duckchat.store.impl.DuckAiChatStore
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class ResponseReadyTapRouterImplTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val tabRepository: TabRepository = mock()
    private val chatStore: DuckAiChatStore = mock()
    private val fireTabRepository: TabRepository = mock()
    private val fireChatStore: DuckAiChatStore = mock()
    private val duckChat: DuckChat = mock {
        on { isDuckChatUrl(any()) } doAnswer { it.getArgument<Uri>(0).host == "duck.ai" }
    }

    private val testee = ResponseReadyTapRouterImpl(
        tabRepository,
        fireTabRepository,
        chatStore,
        fireChatStore,
        duckChat,
        coroutineRule.testDispatcherProvider,
    )

    @Test
    fun whenTabStillShowsTheChatThenOpensTheExistingTab() = runTest {
        givenTab(url = chatUrl(CHAT_ID))
        givenChatExists()

        assertEquals(EXISTING_TAB, testee.destination(TAB_ID, CHAT_ID, REGULAR))
    }

    @Test
    fun whenTabShowingTheChatIsBeingClosedThenOpensANewTab() = runTest {
        givenTab(url = chatUrl(CHAT_ID), deletable = true)
        givenChatExists()

        assertEquals(NEW_TAB, testee.destination(TAB_ID, CHAT_ID, REGULAR))
    }

    @Test
    fun whenTabShowsAnotherChatThenOpensANewTab() = runTest {
        givenTab(url = chatUrl("other-chat"))
        givenChatExists()

        assertEquals(NEW_TAB, testee.destination(TAB_ID, CHAT_ID, REGULAR))
    }

    @Test
    fun whenTabShowsANewChatWithNoIdThenOpensANewTab() = runTest {
        givenTab(url = "https://duck.ai/chat?duckai=5")
        givenChatExists()

        assertEquals(NEW_TAB, testee.destination(TAB_ID, CHAT_ID, REGULAR))
    }

    @Test
    fun whenTabNavigatedAwayFromDuckAiThenOpensANewTab() = runTest {
        givenTab(url = "https://example.com/?chatID=$CHAT_ID")
        givenChatExists()

        assertEquals(NEW_TAB, testee.destination(TAB_ID, CHAT_ID, REGULAR))
    }

    @Test
    fun whenTabIsGoneThenOpensANewTab() = runTest {
        givenChatExists()

        assertEquals(NEW_TAB, testee.destination(TAB_ID, CHAT_ID, REGULAR))
    }

    @Test
    fun whenChatIsGoneThenReportsChatMissing() = runTest {
        assertEquals(CHAT_MISSING, testee.destination(TAB_ID, CHAT_ID, REGULAR))
    }

    @Test
    fun whenChatIsGoneButTabStillShowsItThenOpensTheExistingTab() = runTest {
        givenTab(url = chatUrl(CHAT_ID))

        assertEquals(EXISTING_TAB, testee.destination(TAB_ID, CHAT_ID, REGULAR))
    }

    @Test
    fun whenFireTabStillShowsTheChatThenOpensTheExistingTab() = runTest {
        whenever(fireTabRepository.getTab(TAB_ID)).thenReturn(TabEntity(tabId = TAB_ID, url = chatUrl(CHAT_ID)))

        assertEquals(EXISTING_TAB, testee.destination(TAB_ID, CHAT_ID, FIRE))
    }

    @Test
    fun whenFireChatExistsOnlyInRegularModeThenReportsChatMissing() = runTest {
        givenChatExists()

        assertEquals(CHAT_MISSING, testee.destination(TAB_ID, CHAT_ID, FIRE))
    }

    private suspend fun givenTab(url: String?, deletable: Boolean = false) {
        whenever(tabRepository.getTab(TAB_ID)).thenReturn(TabEntity(tabId = TAB_ID, url = url, deletable = deletable))
    }

    private suspend fun givenChatExists() {
        whenever(chatStore.getChatById(CHAT_ID)).thenReturn(
            DuckAiChat(chatId = CHAT_ID, title = "", model = "", lastEdit = "", pinned = false),
        )
    }

    private fun chatUrl(chatId: String) = "https://duck.ai/chat?chatID=$chatId&duckai=5"

    private companion object {
        const val TAB_ID = "tab"
        const val CHAT_ID = "chat"
    }
}
