/*
 * Copyright (c) 2022 DuckDuckGo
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

package com.duckduckgo.app.tabs

import android.content.Context
import android.content.Intent
import com.duckduckgo.browsermode.api.BrowserMode

/**
 * Public interface to provide navigation Intents related to browser screen
 */
interface BrowserNav {
    /**
     * Returns an Intent that opens [url] in a new browser tab.
     *
     * @param context used to build the Intent.
     * @param url the URL to open in the new tab.
     * @param sourceTabId When provided, the new tab is anchored to `sourceTabId`, so closing the new tab returns to that tab instead of leaving an orphan tab.
     * If it isn't in the mode the new tab opens in, the new tab opens without it.
     * @param mode the mode to open the new tab in. The app switches to it first. Null keeps the current mode. If [mode] is unavailable, no tab opens.
     */
    fun openInNewTab(context: Context, url: String, sourceTabId: String? = null, mode: BrowserMode? = null): Intent
    fun openInCurrentTab(context: Context, url: String): Intent

    /**
     * Returns an Intent that opens Duck.ai as described by [launch]: a new full screen tab by default,
     * the contextual sheet on the current tab for [DuckChatLaunch.ContextualChat], or the chat history
     * screen for [DuckChatLaunch.ChatHistory].
     *
     * @param duckChatUrl the URL to open, or null to start a new chat.
     * @param launch how Duck.ai is launched and where the launch comes from.
     */
    fun openDuckChat(
        context: Context,
        hasSessionActive: Boolean = false,
        duckChatUrl: String? = null,
        launch: DuckChatLaunch = DuckChatLaunch.Open(),
    ): Intent
    fun closeDuckChat(context: Context): Intent

    /**
     * Returns an Intent that brings the browser to the foreground and opens [tabId] in the browser mode that holds it,
     * switching mode if needed.
     * Captures the tab's URL and mode when called. If the tab no longer exists when the browser handles the intent,
     * for example because a clear deleted it, the browser opens that URL in a new tab in that mode. A tab with no URL,
     * such as a New Tab Page, has nothing to reopen, so then the browser only switches to that mode.
     * If a clear restarts the app before the browser handles the intent, the browser opens a Regular tab's URL in a new tab
     * and opens nothing for a Fire tab.
     * If no tab with [tabId] exists when this is called, the intent only brings the browser to the foreground.
     */
    suspend fun openExistingTab(context: Context, tabId: String): Intent
}
