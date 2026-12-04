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
import com.duckduckgo.duckchat.impl.nativeinput.footer.error.NativeInputError
import com.duckduckgo.duckchat.impl.nativeinput.footer.error.NativeInputErrorScope
import com.duckduckgo.duckchat.impl.nativeinput.footer.error.NativeInputErrorStore
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

class PageContextAttachErrors @Inject constructor(
    private val context: Context,
    private val store: NativeInputErrorStore,
) {
    fun showUnreadable(tabId: String) = show(tabId, context.getString(R.string.duckChatPageContextUnreadable))

    fun showFor(tabId: String, availability: DuckAiPdfMetadata.Availability?) {
        if (availability == DuckAiPdfMetadata.Availability.TOO_LARGE) {
            show(tabId, context.getString(R.string.duckChatFileAttachmentTooLargeError, PDF_MAX_SIZE_MB))
        } else {
            showUnreadable(tabId)
        }
    }

    fun clear(tabId: String) = store.clear(scope(tabId), KEY)

    private fun show(tabId: String, message: String) {
        if (tabId.isBlank()) return
        store.show(scope(tabId), NativeInputError(KEY, message, NativeInputError.Lifetime.TEMPORARY))
    }

    private fun scope(tabId: String) = NativeInputErrorScope(tabId, contextual = true)

    companion object {
        val REQUEST_TIMEOUT = 5.seconds

        private const val KEY = "pageContextAttach"
        private const val PDF_MAX_SIZE_MB = 30
    }
}
