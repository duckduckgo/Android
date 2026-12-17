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

package com.duckduckgo.duckchat.impl.contextual

import android.content.Context
import com.duckduckgo.duckchat.api.DuckAiPdfMetadata
import com.duckduckgo.duckchat.impl.R
import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import com.duckduckgo.duckchat.impl.nativeinput.footer.error.NativeInputError
import com.duckduckgo.duckchat.impl.nativeinput.footer.error.NativeInputErrorScope
import com.duckduckgo.duckchat.impl.nativeinput.footer.error.NativeInputErrorStore
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixels
import com.duckduckgo.duckchat.impl.pixel.PageContextErrorShown
import org.json.JSONObject
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

class PageContextAttachErrors @Inject constructor(
    private val context: Context,
    private val store: NativeInputErrorStore,
    private val duckChatPixels: DuckChatPixels,
    private val duckChatFeature: DuckChatFeature,
) {
    /** [unreadablePage] is the last page that arrived during the wait but couldn't be attached, if any. */
    fun showTimedOut(tabId: String, unreadablePage: String? = null) = showUnreadable(tabId, timedOutReason(unreadablePage))

    fun showFor(tabId: String, availability: DuckAiPdfMetadata.Availability?) {
        if (availability == DuckAiPdfMetadata.Availability.TOO_LARGE) {
            show(tabId, context.getString(R.string.duckChatFileAttachmentTooLargeError, PDF_MAX_SIZE_MB), PageContextErrorShown.FILE_TOO_LARGE)
        } else {
            // Only PDF paths get here; a web page that never arrives ends in showTimedOut instead.
            showUnreadable(tabId, PageContextErrorShown.CANT_READ_PAGE_DOCUMENT_UNAVAILABLE)
        }
    }

    fun clear(tabId: String) = store.clear(scope(tabId), KEY)

    private fun showUnreadable(tabId: String, pixel: PageContextErrorShown) =
        show(tabId, context.getString(R.string.duckChatPageContextUnreadable), pixel)

    private fun show(tabId: String, message: String, pixel: PageContextErrorShown) {
        if (tabId.isBlank()) return
        store.show(scope(tabId), NativeInputError(KEY, message, NativeInputError.Lifetime.TEMPORARY))
        // With the footer off the store still holds the error, but nobody sees it.
        if (duckChatFeature.nativeInputErrorFooter().isEnabled()) duckChatPixels.reportContextualPageContextErrorShown(pixel)
    }

    private fun timedOutReason(unreadablePage: String?): PageContextErrorShown {
        if (unreadablePage == null) return PageContextErrorShown.CANT_READ_PAGE_TIMEOUT
        val json = runCatching { JSONObject(unreadablePage) }.getOrNull() ?: return PageContextErrorShown.CANT_READ_PAGE_DESERIALIZE_FAILED
        val hasContent = json.optString("content").isNotBlank()
        return if (hasContent) PageContextErrorShown.CANT_READ_PAGE_TIMEOUT else PageContextErrorShown.CANT_READ_PAGE_EMPTY_CONTENT
    }

    private fun scope(tabId: String) = NativeInputErrorScope(tabId, contextual = true)

    companion object {
        val REQUEST_TIMEOUT = 5.seconds

        private const val KEY = "pageContextAttach"
        private const val PDF_MAX_SIZE_MB = 30
    }
}
