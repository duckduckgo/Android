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

    /**
     * Whether "Ask Duck.ai" can be offered for [tabIds]: true when at least one of them can be attached right now, and no more of
     * them than one chat takes.
     * Only tabs open in the host activity's browser mode qualify. False when asking about tabs is turned off.
     */
    suspend fun canAskAboutTabs(tabIds: List<String>): Boolean

    /**
     * Opens a new chat, in the host activity's browser mode, with the ones of [tabIds] that can be attached.
     * Opens nothing when none can, when more can than one chat takes, or when that mode stopped being the active one while the
     * tabs were looked up.
     */
    suspend fun askAboutTabs(tabIds: List<String>, entryPoint: DuckChatEntryPoint): AskAboutTabsResult
}

/** What [DuckAiAskActions.askAboutTabs] did. */
sealed interface AskAboutTabsResult {
    /** A new chat opened with the tabs attached. */
    data object Opened : AskAboutTabsResult

    /** Nothing opened: more tabs can be attached than one chat takes. */
    data object TooMany : AskAboutTabsResult

    /** Nothing opened: none of the tabs can be attached, or the host activity's browser mode is no longer the active one. */
    data object NothingAttachable : AskAboutTabsResult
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
