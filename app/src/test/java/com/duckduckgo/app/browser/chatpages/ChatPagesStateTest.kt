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

package com.duckduckgo.app.browser.chatpages

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatPagesStateTest {

    private val empty = ChatPagesState()

    private fun ChatPagesState.open(id: Long, url: String) = open(id).urlChanged(id, url)

    @Test
    fun whenPageOpenedThenItIsAddedAndShown() {
        val state = empty.open(1, A)

        assertEquals(listOf(ChatPage(1, A)), state.pages)
        assertEquals(ChatPage(1, A), state.showing)
    }

    @Test
    fun whenAlreadyOpenUrlOpenedThenExistingPageIsShownWithoutAddingOne() {
        val state = empty.open(1, A).open(2, B).toChat().open(3, A)

        assertEquals(listOf(1L, 2L), state.pages.map { it.id })
        assertEquals(1L, state.showingId)
    }

    @Test
    fun whenOpenPageNavigatesToUrlOfAnotherPageThenBothAreKept() {
        val state = empty.open(1, A).open(2, B).urlChanged(2, A)

        assertEquals(listOf(ChatPage(1, A), ChatPage(2, A)), state.pages)
        assertEquals(2L, state.showingId)
    }

    @Test
    fun whenToChatThenPagesAreKeptAndNoPageShows() {
        val state = empty.open(1, A).toChat()

        assertEquals(1, state.pages.size)
        assertFalse(state.isShowingPage)
    }

    @Test
    fun whenShowingPageClosedThenPageInItsPlaceShows() {
        val state = empty.open(1, A).open(2, B).open(3, C).show(2).close(2)

        assertEquals(listOf(1L, 3L), state.pages.map { it.id })
        assertEquals(3L, state.showingId)
    }

    @Test
    fun whenLastPositionShowingPageClosedThenPreviousPageShows() {
        val state = empty.open(1, A).open(2, B).close(2)

        assertEquals(1L, state.showingId)
    }

    @Test
    fun whenOnlyPageClosedThenChatShows() {
        val state = empty.open(1, A).close(1)

        assertTrue(state.pages.isEmpty())
        assertNull(state.showingId)
    }

    @Test
    fun whenOtherPageClosedThenShowingPageStays() {
        val state = empty.open(1, A).open(2, B).close(1)

        assertEquals(2L, state.showingId)
    }

    @Test
    fun whenPageClosedFromChatThenChatKeepsShowing() {
        val state = empty.open(1, A).open(2, B).toChat().close(1)

        assertNull(state.showingId)
    }

    @Test
    fun whenCloseAllThenNoPagesAndChatShows() {
        val state = empty.open(1, A).open(2, B).closeAll()

        assertEquals(ChatPagesState(), state)
    }

    @Test
    fun whenOpenInBrowserThenPageIsRemovedAndChatShows() {
        val state = empty.open(1, A).open(2, B).openInBrowser(2)

        assertEquals(listOf(ChatPage(1, A)), state.pages)
        assertNull(state.showingId)
    }

    @Test
    fun whenPageNavigatesThenOpeningItsNewUrlShowsIt() {
        val state = empty.open(1, A).urlChanged(1, B).toChat().open(2, B)

        assertEquals(listOf(ChatPage(1, B)), state.pages)
        assertEquals(1L, state.showingId)
    }

    @Test
    fun whenUnknownPageClosedOrShownThenStateIsUnchanged() {
        val state = empty.open(1, A)

        assertEquals(state, state.close(9))
        assertEquals(state, state.show(9))
        assertEquals(state, state.openInBrowser(9))
    }

    private companion object {
        const val A = "https://a.example/"
        const val B = "https://b.example/"
        const val C = "https://c.example/"
    }
}
