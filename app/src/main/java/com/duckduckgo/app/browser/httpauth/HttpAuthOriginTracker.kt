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

package com.duckduckgo.app.browser.httpauth

import androidx.annotation.UiThread
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Tells which origin a WebView sign-in prompt came from, when the app can be sure of it. onReceivedHttpAuthRequest gives only
 * the challenging host, so a prompt is tied to the main frame's in-flight request on that host, and only when no other
 * request the page made since it last committed went to that host on another scheme or port.
 */
@UiThread
class HttpAuthOriginTracker {
    private var mainFrameRequest: HttpUrl? = null
    private val pageRequestOrigins = mutableSetOf<HttpUrl>()

    /** A main-frame request or redirect hop is about to be sent. */
    fun onMainFrameRequest(url: String) {
        mainFrameRequest = url.toHttpUrlOrNull()?.origin()
    }

    fun onSubresourceRequest(url: String) {
        url.toHttpUrlOrNull()?.let { pageRequestOrigins += it.origin() }
    }

    /** The main-frame load stopped without committing: cancelled, failed, or handed to the downloader. */
    fun onMainFrameLoadEnded() {
        mainFrameRequest = null
    }

    fun onMainFrameCommitted() {
        mainFrameRequest = null
        pageRequestOrigins.clear()
    }

    /** The origin of the main-frame request that [host] challenged, or null when the challenge may have come from another origin. */
    fun challengedOrigin(host: String): HttpUrl? {
        val origin = mainFrameRequest?.takeIf { it.host.equals(host, ignoreCase = true) } ?: return null
        return origin.takeIf { pageRequestOrigins.none { it.host == origin.host && it != origin } }
    }

    private fun HttpUrl.origin(): HttpUrl = newBuilder().username("").password("").encodedPath("/").query(null).fragment(null).build()
}
