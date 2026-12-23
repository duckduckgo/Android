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

package com.duckduckgo.app.browser.duckchat

import androidx.core.net.toUri
import com.duckduckgo.app.browser.DuckDuckGoUrlDetector
import com.duckduckgo.common.utils.AppUrl.Url.HOST
import com.duckduckgo.duckchat.api.DuckChat
import com.duckduckgo.duckchat.api.DuckChatEntryPoint

/** The entry point for a Duck.ai link opened from the page at [pageUrl]. */
fun DuckChat.entryPointForLinkOn(
    pageUrl: String?,
    duckDuckGoUrlDetector: DuckDuckGoUrlDetector,
): DuckChatEntryPoint {
    val isSerp = pageUrl?.let(duckDuckGoUrlDetector::isDuckDuckGoQueryUrl) == true
    val pageUri = pageUrl?.toUri()
    val isDdgRoot = pageUri?.run { host == HOST && (path.isNullOrEmpty() || path == "/") } == true
    val isDuckAiPage = isDdgRoot && pageUri?.let(::isDuckChatUrl) == true
    return when {
        isSerp -> DuckChatEntryPoint.SERP
        isDdgRoot && !isDuckAiPage -> DuckChatEntryPoint.DDG_HOMEPAGE
        else -> DuckChatEntryPoint.DIRECT_URL
    }
}
