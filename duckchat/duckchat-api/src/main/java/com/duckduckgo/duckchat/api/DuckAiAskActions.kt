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
     * Fetches the image at [imageUrl] (network or `data:` URL) and opens a new chat with it attached, in the host activity's browser mode.
     * Returns false, opening nothing, when the image could not be fetched.
     */
    suspend fun askAboutImage(imageUrl: String): Boolean
}
