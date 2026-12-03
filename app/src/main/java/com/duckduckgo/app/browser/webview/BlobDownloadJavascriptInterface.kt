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
import org.json.JSONObject

/**
 * Receives blob contents, as a base64 `data:` URL, from the frame that owns the blob.
 *
 * The interface is visible to every frame of every origin, so only well-formed, size-capped
 * `data:` URLs are forwarded. The user still confirms the resulting download.
 */
class BlobDownloadJavascriptInterface(
    private val onBlobDataUrl: (dataUrl: String) -> Unit,
) {

    @JavascriptInterface
    fun postBlobDataUrl(dataUrl: String?) {
        if (dataUrl != null && isAcceptable(dataUrl)) {
            onBlobDataUrl(dataUrl)
        }
    }

    companion object {
        const val JAVASCRIPT_INTERFACE_NAME = "DDGBlobDownload"
        private const val MAX_HEADER_LENGTH = 256
        private val HEADER = Regex("^data:[\\w.+-]+/[\\w.+-]+(;[\\w.+=-]+)*;base64,")

        fun isAcceptable(dataUrl: String): Boolean =
            HEADER.containsMatchIn(dataUrl.take(MAX_HEADER_LENGTH))

        /**
         * Asks every frame of the page, through the page's own doc-start script, to send back the blob behind [blobUrl].
         * Only the frame that created the blob answers, so this works for cross-origin iframes too.
         */
        fun requestScript(blobUrl: String): String =
            "window.postMessage(${JSONObject.quote(BLOB_REQUEST_PREFIX + blobUrl)}, '*');"

        const val BLOB_REQUEST_PREFIX = "ddgBlobDownloadRequest:"

        /**
         * Runs the page's own blob download script with its WebMessageListener channel swapped for the bridge, then relays
         * [requestScript] requests to the frame that created the blob. Only the page itself or its parent may ask.
         */
        fun frameScript(blobDownloadScript: String): String =
            """
            (function () {
                const ddgBlobDownloadObj = { postMessage: function (data) { $JAVASCRIPT_INTERFACE_NAME.postBlobDataUrl(data); } };
                $blobDownloadScript

                window.addEventListener('message', function (event) {
                    if (typeof event.data !== 'string' || !event.data.startsWith('$BLOB_REQUEST_PREFIX')) return;
                    event.stopImmediatePropagation();
                    if (event.source !== window && event.source !== window.parent) return;

                    const url = event.data.substring(${BLOB_REQUEST_PREFIX.length});
                    if (window.__url_to_blob_collection[url]) {
                        ddgBlobDownloadObj.onmessage({ data: url });
                        return;
                    }
                    for (let i = 0; i < window.length; i++) {
                        try { window[i].postMessage(event.data, '*'); } catch (e) {}
                    }
                }, true);
            })();
            """.trimIndent()
    }
}
