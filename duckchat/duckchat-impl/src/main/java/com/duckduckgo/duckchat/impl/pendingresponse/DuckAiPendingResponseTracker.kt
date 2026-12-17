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

package com.duckduckgo.duckchat.impl.pendingresponse

import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.duckchat.impl.models.Tool
import kotlinx.coroutines.flow.StateFlow

/**
 * Tracks which Duck.ai responses are still generating and whether the user is looking at them, awaits the ones the user left,
 * and keeps the app alive while any of them is generating or awaited. Tracking is in memory only, so it ends with the process.
 */
interface DuckAiPendingResponseTracker {
    /** The tracked response whose chat is on screen with the app open, generating or done, or null. Always null while nothing is tracked. */
    val onScreenResponse: StateFlow<OnScreenResponse?>

    fun onNativePromptSubmitted(tabId: String, browserMode: BrowserMode, selectedTool: Tool?)
    fun onResponseState(tabId: String, status: String, browserMode: BrowserMode)
    fun onStopTapped(tabId: String)
}

/**
 * A snapshot of the response on screen. [id] is unique per response for the life of the process, so the same response keeps it
 * when its chat gets an ID, and a new prompt in the same chat gets a new one.
 */
data class OnScreenResponse(
    val id: Long,
    val tabId: String,
    val chatId: String?,
    val browserMode: BrowserMode,
    val isImageGeneration: Boolean,
    val canNotify: Boolean,
    val done: Boolean,
)
