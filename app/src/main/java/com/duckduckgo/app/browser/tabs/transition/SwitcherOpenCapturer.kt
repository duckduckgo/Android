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

package com.duckduckgo.app.browser.tabs.transition

import android.graphics.Bitmap
import android.graphics.Rect
import android.view.Window
import android.webkit.WebView
import com.duckduckgo.mobile.android.R
import javax.inject.Inject
import kotlin.math.roundToInt

class SwitcherOpenCapturer internal constructor(
    private val pendingSwitcherOpen: PendingSwitcherOpen,
    private val captureWindow: suspend (Window) -> Bitmap?,
) {

    @Inject
    constructor(pendingSwitcherOpen: PendingSwitcherOpen) : this(pendingSwitcherOpen, { it.capturePicture(CAPTURE_TIMEOUT_MS) })

    suspend fun capture(
        window: Window,
        webView: WebView,
        tabId: String,
        inputCoversPage: Boolean,
    ): SwitcherOpenCapture? {
        if (!webView.isAttachedToWindow || !webView.isShown) return null
        val picture = captureWindow(window) ?: return null
        val location = IntArray(2).also { webView.getLocationInWindow(it) }
        val page = Rect(location[0], location[1], location[0] + webView.width, location[1] + webView.height)
        val cardHeight = webView.resources.getDimension(R.dimen.gridItemPreviewHeight).roundToInt()
        val cardPreview = if (inputCoversPage) null else cardPreviewFrom(picture, page, cardHeight)
        return SwitcherOpenCapture(tabId, picture, page, cardPreview).also { pendingSwitcherOpen.register(it) }
    }
}

private const val CAPTURE_TIMEOUT_MS = 250L
