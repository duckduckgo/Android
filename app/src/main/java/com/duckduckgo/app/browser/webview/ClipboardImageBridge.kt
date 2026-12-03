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

package com.duckduckgo.app.browser.webview

import android.webkit.JavascriptInterface

/**
 * Clipboard bridge used when legacy messaging is enabled. Exposed to every frame of every origin,
 * so the request is validated before it reaches [onImageCopied].
 * The returned boolean settles the page's `navigator.clipboard.write` promise.
 */
class ClipboardImageBridge(
    private val onImageCopied: (dataUrl: String, mimeType: String) -> Boolean,
) {

    @JavascriptInterface
    fun copyImageToClipboard(dataUrl: String?, mimeType: String?): Boolean {
        if (dataUrl.isNullOrEmpty()) return false
        if (mimeType == null || !IMAGE_MIME_TYPE.matches(mimeType)) return false
        return onImageCopied(dataUrl, mimeType)
    }

    companion object {
        const val JAVASCRIPT_INTERFACE_NAME = "DDGClipboard"
        private val IMAGE_MIME_TYPE = Regex("^image/[\\w.+-]+$")
    }
}
