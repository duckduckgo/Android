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

package com.duckduckgo.duckchat.impl.ui.nativeinput.tabattachment

import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.duckchat.impl.clienttools.CachedTabPages
import com.duckduckgo.duckchat.impl.clienttools.ClientToolOutput
import com.duckduckgo.duckchat.impl.helper.DuckChatJSHelper
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject

/** Reads attached tabs from the page cache. A tab qualifies only while [CachedTabPages] holds a usable page for it. */
class TabAttachmentResolver @Inject constructor(
    private val cachedTabPages: CachedTabPages,
    private val duckChatJSHelper: DuckChatJSHelper,
) {

    /** The tabs among [tabIds] that can be attached right now, in the order given. */
    suspend fun attachable(
        tabIds: List<String>,
        browserMode: BrowserMode,
    ): List<TabAttachment> =
        cachedTabPages.pageContexts(tabIds, browserMode).map { (tabId, page) ->
            val url = page.optString(URL)
            TabAttachment(tabId = tabId, title = page.optString(TITLE).ifBlank { url }, url = url)
        }

    /** Every tab open in [browserMode] that can be attached right now, most recently used first. */
    suspend fun attachableTabs(browserMode: BrowserMode): List<TabAttachment> =
        cachedTabPages.openTabIds(browserMode).chunked(BATCH_SIZE).flatMap { attachable(it, browserMode) }

    /**
     * The first [count] tabs among [tabIds] that can be attached right now, in the order given. Pages are read a few tabs at a
     * time and reading stops once [count] are found, so a long list is never read whole.
     */
    suspend fun firstAttachable(
        tabIds: List<String>,
        count: Int,
        browserMode: BrowserMode,
    ): List<TabAttachment> {
        val found = mutableListOf<TabAttachment>()
        for (batch in tabIds.chunked(BATCH_SIZE)) {
            if (found.size >= count) break
            found += attachable(batch, browserMode)
        }
        return found.take(count)
    }

    /**
     * The page each of [attachments] shows now, as the page context Duck.ai receives plus its `tabId`. Called when the prompt
     * is sent, so a tab that navigated after it was attached sends its current page. A tab with no usable page is left out.
     */
    suspend fun resolve(
        attachments: List<TabAttachment>,
        browserMode: BrowserMode,
    ): List<JSONObject> =
        cachedTabPages.pageContexts(attachments.map { it.tabId }, browserMode).map { (tabId, page) ->
            // The page's own icon links are left out, data: ones included, so the only favicon is the one the app saved on disk.
            page.remove(FAVICON)
            val enriched = JSONObject(duckChatJSHelper.enrichPageContextIfPossible(tabId, page.toString()))
            // Only the fields iOS sends, so Duck.ai gets the same page shape from both apps.
            JSONObject().apply {
                PAYLOAD_FIELDS.forEach { field ->
                    val value = enriched.opt(field) ?: if (field == FAVICON) JSONArray() else return@forEach
                    // As in the client tools' output: user info, query and fragment can carry credentials or one-time links.
                    put(field, if (field == URL) ClientToolOutput.url(value.toString()) else value)
                }
                put(MIME_TYPE, enriched.optString(MIME_TYPE).ifBlank { DEFAULT_MIME_TYPE })
                put(TAB_ID, tabId)
            }
        }

    private companion object {
        const val TITLE = "title"
        const val FAVICON = "favicon"
        const val URL = "url"
        const val TAB_ID = "tabId"
        const val MIME_TYPE = "mimeType"
        const val DEFAULT_MIME_TYPE = "text/html"

        // Keeps each read well under the 999 SQL variables a query may bind on Android 9 to 11: it binds one per tab.
        const val BATCH_SIZE = 10
        val PAYLOAD_FIELDS = listOf(TITLE, FAVICON, URL, "content", "truncated", "fullContentLength", "attachable", "pageTypeSignals")
    }
}
