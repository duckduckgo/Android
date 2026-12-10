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
     * Attaches the image at [imageUrl] to a Duck.ai chat: the contextual chat of [tabId] when the contextual sheet is available
     * and that chat can read images, otherwise a new chat in a new tab.
     *
     * @param isDesktop whether the image's tab is in desktop mode.
     * @param tabId the tab the image is in.
     */
    suspend fun askAboutImage(imageUrl: String, isDesktop: Boolean, tabId: String): AskAboutImageResult
}

/** The result of [DuckAiAskActions.askAboutImage]. */
sealed interface AskAboutImageResult {
    /** A new chat opened in a new tab with the image attached. */
    data object OpenedNewChat : AskAboutImageResult

    /** The image waits for the tab's contextual chat; the caller shows it with [DuckChatContextual.launch]. */
    data object AttachedToContextualChat : AskAboutImageResult

    /** Nothing was attached. */
    data object NotAsked : AskAboutImageResult
}
