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
import com.duckduckgo.app.tabs.BrowserNav
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.duckchat.impl.DuckChatInternal
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixels
import javax.inject.Inject

/** Turns a tap on the response-ready notification into the intent that opens the chat, and reports where the tap goes. */
class ResponseReadyTapHandler @Inject constructor(
    private val router: ResponseReadyTapRouter,
    private val browserNav: BrowserNav,
    private val duckChat: DuckChatInternal,
    private val pixels: DuckChatPixels,
) {

    /** [tap] is the intent [ResponseReadyTapActivity] was started with. Returns null when the app has no launcher intent. */
    suspend fun destinationIntent(context: Context, tap: Intent): Intent? {
        val tabId = tap.getStringExtra(ResponseReadyTapActivity.TAB_ID_EXTRA)
        val chatId = tap.getStringExtra(ResponseReadyTapActivity.CHAT_ID_EXTRA)
        val browserMode = BrowserMode.entries.firstOrNull { it.name == tap.getStringExtra(ResponseReadyTapActivity.BROWSER_MODE_EXTRA) }
        if (tabId == null || chatId == null || browserMode == null) return launcherIntent(context)

        val destination = router.destination(tabId, chatId, browserMode)
        pixels.reportResponseReadyNotificationTapped(destination)
        return when (destination) {
            ResponseReadyTapDestination.EXISTING_TAB -> browserNav.openExistingTab(context, tabId)
            ResponseReadyTapDestination.NEW_TAB -> browserNav.openInNewTab(
                context,
                // The variant without attribution, so a notification tap doesn't use up the address bar picker's pending attribution.
                duckChat.buildChatUrlWithoutAttribution(chatId),
                mode = browserMode,
            )
            ResponseReadyTapDestination.CHAT_MISSING -> launcherIntent(context)
        }
    }

    private fun launcherIntent(context: Context): Intent? =
        context.packageManager.getLaunchIntentForPackage(context.packageName)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
