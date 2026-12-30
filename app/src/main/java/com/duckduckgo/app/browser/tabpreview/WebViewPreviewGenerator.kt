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
import android.graphics.Rect
import android.view.Window
import android.webkit.WebView
import androidx.annotation.MainThread
import androidx.core.graphics.createBitmap
import com.duckduckgo.app.browser.tabs.transition.copyPixels
import com.duckduckgo.mobile.android.R
import kotlin.math.roundToInt

private const val PREVIEW_COPY_TIMEOUT_MS = 250L

interface WebViewPreviewGenerator {
    @MainThread
    suspend fun generatePreview(window: Window, webView: WebView): Bitmap?
}

class FileBasedWebViewPreviewGenerator(
    private val capturePixels: suspend (Window, Rect, Bitmap, Long) -> Bitmap? = Window::copyPixels,
) : WebViewPreviewGenerator {

    override suspend fun generatePreview(window: Window, webView: WebView): Bitmap? {
        if (!webView.isAttachedToWindow || !webView.isShown || webView.rootView !== window.peekDecorView()) return null

        val source = Rect()
        // A horizontally clipped WebView can be a tab that is being swiped away.
        if (!webView.getGlobalVisibleRect(source) || source.isEmpty || source.width() != webView.width) return null

        val height = webView.resources.getDimension(R.dimen.gridItemPreviewHeight).roundToInt().coerceAtLeast(1)
        val width = (source.width() * height.toFloat() / source.height()).roundToInt().coerceAtLeast(1)
        val preview = createBitmap(width, height)

        // Start PixelCopy on main so its window surface lookup cannot race teardown on older Android versions.
        return capturePixels(window, source, preview, PREVIEW_COPY_TIMEOUT_MS)
    }
}
