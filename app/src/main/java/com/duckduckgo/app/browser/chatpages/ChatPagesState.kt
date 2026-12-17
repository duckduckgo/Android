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

/** [url] stays null until the page's first load starts, since links arrive as new windows without one. */
data class ChatPage(
    val id: Long,
    val url: String? = null,
)

/**
 * Pages opened from one Duck.ai chat tab. [showingId] null means the chat itself is showing.
 */
data class ChatPagesState(
    val pages: List<ChatPage> = emptyList(),
    val showingId: Long? = null,
) {
    val showing: ChatPage? get() = pages.firstOrNull { it.id == showingId }

    val isShowingPage: Boolean get() = showing != null

    fun open(newId: Long): ChatPagesState = copy(pages = pages + ChatPage(newId), showingId = newId)

    /** A new page whose first url is already open is dropped in favour of the existing one. */
    fun urlChanged(id: Long, url: String): ChatPagesState {
        val page = pages.firstOrNull { it.id == id } ?: return this
        if (page.url == null) {
            val existing = pages.firstOrNull { it.id != id && it.url == url }
            if (existing != null) {
                return ChatPagesState(pages - page, if (showingId == id) existing.id else showingId)
            }
        }
        return copy(pages = pages.map { if (it.id == id) it.copy(url = url) else it })
    }

    fun show(id: Long): ChatPagesState = if (pages.any { it.id == id }) copy(showingId = id) else this

    fun toChat(): ChatPagesState = copy(showingId = null)

    /** Closing the showing page shows the one that takes its place, or the chat when it was the last. */
    fun close(id: Long): ChatPagesState {
        val index = pages.indexOfFirst { it.id == id }
        if (index < 0) return this
        val remaining = pages - pages[index]
        val nextShowing = when {
            showingId != id -> showingId
            remaining.isEmpty() -> null
            else -> remaining[index.coerceAtMost(remaining.lastIndex)].id
        }
        return ChatPagesState(remaining, nextShowing)
    }

    fun closeAll(): ChatPagesState = ChatPagesState()

    /** Removes the page, since it moves to a real browser tab, and returns to the chat. */
    fun openInBrowser(id: Long): ChatPagesState {
        if (pages.none { it.id == id }) return this
        return ChatPagesState(pages.filterNot { it.id == id }, showingId = null)
    }
}
