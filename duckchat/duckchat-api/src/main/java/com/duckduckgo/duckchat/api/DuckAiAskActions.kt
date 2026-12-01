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

package com.duckduckgo.duckchat.api

/** Opens Duck.ai chats about content from the browser. */
interface DuckAiAskActions {
    /** Whether an image can be sent to Duck.ai. */
    fun canAskAboutImage(): Boolean

    /**
     * Sends the image at [imageUrl] to Duck.ai. It goes to the contextual chat of [tabId] if the contextual sheet is available and
     * the chat's model supports images. Otherwise it opens in a new chat in a new tab.
     *
     * @param isDesktop whether the image's tab is in desktop mode.
     * @param tabId the tab the image is in.
     */
    suspend fun askAboutImage(imageUrl: String, isDesktop: Boolean, tabId: String): AskAboutImageResult

    /** Whether a new chat about open tabs can be offered at all. Cheap and synchronous. */
    fun canAskAboutTabs(): Boolean

    /** The most tabs one chat takes. */
    fun maxTabsPerChat(): Int

    /**
     * Of [tabIds], in the same order, the tabs whose page can be attached right now.
     * Only tabs open in the host activity's browser mode qualify.
     */
    suspend fun askableTabs(tabIds: List<String>): List<String>

    /**
     * Opens a new chat with the askable ones of [tabIds] attached, up to [maxTabsPerChat], in the host activity's browser mode.
     * Returns how many tabs it attached; 0 means nothing was opened.
     */
    suspend fun askAboutTabs(tabIds: List<String>, entryPoint: DuckChatEntryPoint): Int
}

/** The result of [DuckAiAskActions.askAboutImage]. */
sealed interface AskAboutImageResult {
    /** A new chat opened in a new tab with the image attached. */
    data object OpenedNewChat : AskAboutImageResult

    /** The image is ready for the tab's contextual chat. Call [DuckChatContextual.launch] to open the sheet. */
    data object AttachedToContextualChat : AskAboutImageResult

    /** Nothing was attached. */
    data object NotAsked : AskAboutImageResult
}
