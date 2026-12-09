/*
 * Copyright (c) 2019 DuckDuckGo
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

package com.duckduckgo.app.browser.tabpreview

import android.graphics.Bitmap
import android.graphics.Canvas
import android.webkit.WebView
import androidx.core.graphics.createBitmap
import com.duckduckgo.mobile.android.R
import kotlin.math.roundToInt

interface WebViewPreviewGenerator {
    fun generatePreview(webView: WebView): Bitmap?
}

class FileBasedWebViewPreviewGenerator : WebViewPreviewGenerator {

    override fun generatePreview(webView: WebView): Bitmap? {
        if (webView.width == 0 || webView.height == 0) return null
        val scale = webView.resources.getDimension(R.dimen.gridItemPreviewHeight) / webView.height
        val preview = createBitmap(
            (webView.width * scale).roundToInt().coerceAtLeast(1),
            (webView.height * scale).roundToInt().coerceAtLeast(1),
        )
        val canvas = Canvas(preview).apply {
            scale(scale, scale)
            translate(-webView.scrollX.toFloat(), -webView.scrollY.toFloat())
        }
        val verticalScrollBar = webView.isVerticalScrollBarEnabled
        val horizontalScrollBar = webView.isHorizontalScrollBarEnabled
        webView.isVerticalScrollBarEnabled = false
        webView.isHorizontalScrollBarEnabled = false
        try {
            webView.draw(canvas)
        } finally {
            webView.isVerticalScrollBarEnabled = verticalScrollBar
            webView.isHorizontalScrollBarEnabled = horizontalScrollBar
        }
        return preview
    }
}
