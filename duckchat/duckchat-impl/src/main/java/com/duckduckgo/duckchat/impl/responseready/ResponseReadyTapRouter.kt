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

import androidx.core.net.toUri
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.browsermode.api.FireMode
import com.duckduckgo.browsermode.api.RegularMode
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.duckchat.api.DuckChat
import com.duckduckgo.duckchat.api.toChatIdOrNull
import com.duckduckgo.duckchat.store.impl.DuckAiChatStore
import dev.zacsweers.metro.ContributesBinding
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** Where a tap on the response-ready notification takes the user. */
enum class ResponseReadyTapDestination(val pixelValue: String) {
    /** The tab the response was left in still shows the chat. */
    EXISTING_TAB("existing_tab"),

    /** The chat still exists, but no longer in that tab. */
    NEW_TAB("new_tab"),

    /** The chat is gone, for example deleted on another device. */
    CHAT_MISSING("chat_missing"),
}

interface ResponseReadyTapRouter {
    /** [tabId] is the tab the response for [chatId] was left in, in [browserMode]. */
    suspend fun destination(tabId: String, chatId: String, browserMode: BrowserMode): ResponseReadyTapDestination
}

@ContributesBinding(AppScope::class)
class ResponseReadyTapRouterImpl @Inject constructor(
    @RegularMode private val regularTabRepository: TabRepository,
    @FireMode private val fireTabRepository: TabRepository,
    @RegularMode private val regularChatStore: DuckAiChatStore,
    @FireMode private val fireChatStore: DuckAiChatStore,
    private val duckChat: DuckChat,
    private val dispatchers: DispatcherProvider,
) : ResponseReadyTapRouter {

    override suspend fun destination(
        tabId: String,
        chatId: String,
        browserMode: BrowserMode,
    ): ResponseReadyTapDestination = withContext(dispatchers.io()) {
        val (tabRepository, chatStore) = when (browserMode) {
            BrowserMode.REGULAR -> regularTabRepository to regularChatStore
            BrowserMode.FIRE -> fireTabRepository to fireChatStore
        }
        // Other tabs that show the chat aren't searched: returning to the chat in any tab already removes the notification.
        val tab = tabRepository.getTab(tabId)?.takeUnless { it.deletable }
        when {
            tab?.url?.toUri()?.toChatIdOrNull(duckChat) == chatId -> ResponseReadyTapDestination.EXISTING_TAB
            chatStore.getChatById(chatId) != null -> ResponseReadyTapDestination.NEW_TAB
            else -> ResponseReadyTapDestination.CHAT_MISSING
        }
    }
}
