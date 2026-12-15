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

import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import com.duckduckgo.app.tabs.BrowserNav
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.browsermode.api.FireMode
import com.duckduckgo.browsermode.api.RegularMode
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.duckchat.api.toChatIdOrNull
import com.duckduckgo.duckchat.impl.DuckChatInternal
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixels
import com.duckduckgo.duckchat.store.impl.DuckAiChatStore
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Turns a tap on the response-ready notification into the intent that opens the chat, and reports the tap.
 * Opens the tab the response was left in if it still shows the chat, else the chat in a new tab, else the app when the chat is gone.
 */
class ResponseReadyTapHandler @Inject constructor(
    @RegularMode private val regularTabRepository: TabRepository,
    @FireMode private val fireTabRepository: TabRepository,
    @RegularMode private val regularChatStore: DuckAiChatStore,
    @FireMode private val fireChatStore: DuckAiChatStore,
    private val browserNav: BrowserNav,
    private val duckChat: DuckChatInternal,
    private val pixels: DuckChatPixels,
    private val dispatchers: DispatcherProvider,
) {

    /** [tap] is the intent [ResponseReadyTapActivity] was started with. Returns null when the app has no launcher intent. */
    suspend fun destinationIntent(context: Context, tap: Intent): Intent? {
        val tabId = tap.getStringExtra(ResponseReadyTapActivity.TAB_ID_EXTRA)
        val chatId = tap.getStringExtra(ResponseReadyTapActivity.CHAT_ID_EXTRA)
        val browserMode = BrowserMode.entries.firstOrNull { it.name == tap.getStringExtra(ResponseReadyTapActivity.BROWSER_MODE_EXTRA) }
        if (chatId == null || browserMode == null) return launcherIntent(context)

        pixels.reportResponseReadyNotificationTapped()
        val (tabRepository, chatStore) = when (browserMode) {
            BrowserMode.REGULAR -> regularTabRepository to regularChatStore
            BrowserMode.FIRE -> fireTabRepository to fireChatStore
        }
        // Other tabs that show the chat aren't searched: returning to the chat in any tab already removes the notification.
        return withContext(dispatchers.io()) {
            val tab = tabId?.let { tabRepository.getTab(it) }?.takeUnless { it.deletable }
            when {
                tab != null && tab.url?.toUri()?.toChatIdOrNull(duckChat) == chatId -> browserNav.openExistingTab(context, tab.tabId)
                chatStore.getChatById(chatId) != null -> browserNav.openInNewTab(
                    context,
                    // The variant without attribution, so a notification tap doesn't use up the address bar picker's pending attribution.
                    duckChat.buildChatUrlWithoutAttribution(chatId),
                    mode = browserMode,
                )
                else -> launcherIntent(context)
            }
        }
    }

    private fun launcherIntent(context: Context): Intent? =
        context.packageManager.getLaunchIntentForPackage(context.packageName)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
