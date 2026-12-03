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

import org.json.JSONTokener
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BlobDownloadJavascriptInterfaceTest {

    private val received = mutableListOf<String>()
    private val testee = BlobDownloadJavascriptInterface { received += it }

    @Test
    fun whenDataUrlIsWellFormedThenForwarded() {
        testee.postBlobDataUrl("data:application/pdf;base64,AAAA")
        testee.postBlobDataUrl("data:text/plain;charset=utf-8;base64,AAAA")

        assertEquals(listOf("data:application/pdf;base64,AAAA", "data:text/plain;charset=utf-8;base64,AAAA"), received)
    }

    @Test
    fun whenNotABase64DataUrlThenDropped() {
        testee.postBlobDataUrl(null)
        testee.postBlobDataUrl("")
        testee.postBlobDataUrl("https://example.com/file")
        testee.postBlobDataUrl("javascript:alert(1)")
        testee.postBlobDataUrl("data:text/plain,hello")
        testee.postBlobDataUrl("data:;base64,AAAA")
        testee.postBlobDataUrl("data:text/plain;base64")

        assertTrue(received.isEmpty())
    }

    @Test
    fun whenBlobUrlHasHostileCharactersThenTheRequestStillCarriesExactlyThatUrl() {
        val hostileUrls = listOf(
            "blob:https://example.com/a\"b'c",
            "blob:https://example.com/back\\slash",
            "blob:https://example.com/</script><script>alert(1)</script>",
            "blob:https://example.com/line\nbreak\u2028sep",
            "blob:https://example.com/\"); alert(1); (\"",
        )

        hostileUrls.forEach { blobUrl ->
            val script = BlobDownloadJavascriptInterface.requestScript(blobUrl)

            assertEquals(blobUrl, requestedBlobUrl(script))
            assertFalse(script.contains("</script", ignoreCase = true))
            assertFalse(script.contains("\n"))
        }
    }

    @Test
    fun whenBlobUrlIsPlainThenTheRequestCarriesThatUrl() {
        val blobUrl = "blob:https://example.com/283nasdho23jkasdAjd"

        assertEquals(blobUrl, requestedBlobUrl(BlobDownloadJavascriptInterface.requestScript(blobUrl)))
    }

    @Test
    fun whenMimeTypeIsMalformedThenDropped() {
        testee.postBlobDataUrl("data:application/x pdf;base64,AAAA")
        testee.postBlobDataUrl("data:application;base64,AAAA")
        testee.postBlobDataUrl("  data:application/pdf;base64,AAAA")

        assertTrue(received.isEmpty())
    }

    @Test
    fun whenMimeTypeHasVendorSuffixThenForwarded() {
        testee.postBlobDataUrl("data:application/vnd.ms-excel;base64,AAAA")

        assertEquals(listOf("data:application/vnd.ms-excel;base64,AAAA"), received)
    }

    private fun requestedBlobUrl(script: String): String {
        val literal = Regex("^window\\.postMessage\\((.*), '\\*'\\);$", RegexOption.DOT_MATCHES_ALL).matchEntire(script)!!.groupValues[1]
        val message = JSONTokener(literal).nextValue() as String
        assertTrue(message.startsWith(BlobDownloadJavascriptInterface.BLOB_REQUEST_PREFIX))
        return message.removePrefix(BlobDownloadJavascriptInterface.BLOB_REQUEST_PREFIX)
    }
}
