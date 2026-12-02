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

package com.duckduckgo.pagetranslation.impl.session

import android.webkit.WebView
import androidx.annotation.MainThread
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.pagetranslation.impl.PageTranslationDeviceSupport
import com.duckduckgo.pagetranslation.impl.PageTranslationFeature
import dev.zacsweers.metro.ContributesBinding
import org.json.JSONException
import org.json.JSONObject
import javax.inject.Inject

/** The start of a document's visible text, to detect its language, and the `performance.timeOrigin` that identifies the document. */
data class DocumentSample(val timeOrigin: Double, val text: String)

interface DocumentSampler {
    /**
     * Reads a sample of the document [webView] shows and passes it to [onSample] on the main thread. Does nothing while page
     * translation is off or on a device it doesn't support, or when the page returns no sample.
     */
    @MainThread
    fun sample(webView: WebView, onSample: (DocumentSample) -> Unit)
}

@ContributesBinding(AppScope::class)
class RealDocumentSampler @Inject constructor(
    private val feature: PageTranslationFeature,
    private val deviceSupport: PageTranslationDeviceSupport,
) : DocumentSampler {
    override fun sample(webView: WebView, onSample: (DocumentSample) -> Unit) {
        if (!feature.self().isEnabled() || !feature.translation().isEnabled() || !deviceSupport.isSupported()) return

        webView.evaluateJavascript(SCRIPT) { result -> parse(result)?.let(onSample) }
    }

    companion object {
        private const val MAX_TEXT_LENGTH = 4_096

        internal const val SCRIPT =
            "(() => ({ timeOrigin: performance.timeOrigin, text: document.body ? document.body.innerText.slice(0, $MAX_TEXT_LENGTH) : '' }))()"

        /**
         * Parses the script's result, which evaluateJavascript returns as JSON, or "null" when the page returned nothing. The script
         * runs in the page's context, where the page can replace what it calls, so the text is capped again here.
         */
        internal fun parse(result: String?): DocumentSample? = try {
            val sample = JSONObject(result ?: return null)
            DocumentSample(sample.getDouble("timeOrigin"), sample.optString("text").take(MAX_TEXT_LENGTH))
        } catch (_: JSONException) {
            null
        }
    }
}
