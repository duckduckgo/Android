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
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

class PageContextAttachErrors @Inject constructor(
    private val context: Context,
    private val store: NativeInputErrorStore,
    private val duckChatPixels: DuckChatPixels,
    private val duckChatFeature: DuckChatFeature,
) {
    // Tabs whose requested page timed out, so a page attached later counts as a late recovery.
    private val timedOutTabs = mutableSetOf<String>()

    /**
     * Waits for a page the user asked for; cancel it when a readable page arrives. The error pixel fires at
     * [REQUEST_TIMEOUT] whatever the page is doing, but the footer only shows once the main page has stayed
     * loaded for [REQUEST_TIMEOUT], so a slow page isn't reported to the user as unreadable.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun awaitRequestedPage(tabId: String, mainPageLoading: Flow<Boolean>) = coroutineScope {
        if (tabId.isBlank()) return@coroutineScope
        timedOutTabs.remove(tabId)
        val timeout = launch {
            delay(REQUEST_TIMEOUT)
            reportTimedOut(tabId)
        }
        mainPageLoading.transformLatest { loading ->
            if (!loading) {
                delay(REQUEST_TIMEOUT)
                emit(Unit)
            }
        }.firstOrNull() ?: return@coroutineScope
        timeout.join()
        store.show(scope(tabId), unreadableError())
    }

    fun onPageAttached(tabId: String) {
        clear(tabId)
        if (timedOutTabs.remove(tabId)) duckChatPixels.reportContextualPageContextLateAttached()
    }

    fun onRequestAbandoned(tabId: String) {
        timedOutTabs.remove(tabId)
    }

    private fun reportTimedOut(tabId: String) {
        if (!duckChatFeature.nativeInputErrorFooter().isEnabled()) return
        timedOutTabs.add(tabId)
        duckChatPixels.reportContextualPageContextErrorShown(PageContextErrorShown.CANT_READ_PAGE_TIMEOUT)
    }

    fun showFor(tabId: String, availability: DuckAiPdfMetadata.Availability?) {
        if (availability == DuckAiPdfMetadata.Availability.TOO_LARGE) {
            show(
                tabId,
                footerError(context.getString(R.string.duckChatFileAttachmentTooLargeError, PDF_MAX_SIZE_MB)),
                PageContextErrorShown.PDF_TOO_LARGE,
            )
        } else {
            showUnreadable(tabId, PageContextErrorShown.CANT_READ_PAGE_ERROR)
        }
    }

    private fun clear(tabId: String) = store.clear(scope(tabId), KEY)

    private fun unreadableError() = footerError(context.getString(R.string.duckChatPageContextUnreadable))

    private fun footerError(message: String) = NativeInputError(KEY, message, NativeInputError.Lifetime.TEMPORARY)

    private fun showUnreadable(tabId: String, pixel: PageContextErrorShown) = show(tabId, unreadableError(), pixel)

    private fun show(tabId: String, error: NativeInputError, pixel: PageContextErrorShown) {
        if (tabId.isBlank()) return
        store.show(scope(tabId), error)
        // With the footer off the store still holds the error, but nobody sees it.
        if (duckChatFeature.nativeInputErrorFooter().isEnabled()) duckChatPixels.reportContextualPageContextErrorShown(pixel)
    }

    private fun scope(tabId: String) = NativeInputErrorScope(tabId, contextual = true)

    companion object {
        val REQUEST_TIMEOUT = 5.seconds

        private const val KEY = "pageContextAttach"
        private const val PDF_MAX_SIZE_MB = 30
    }
}
