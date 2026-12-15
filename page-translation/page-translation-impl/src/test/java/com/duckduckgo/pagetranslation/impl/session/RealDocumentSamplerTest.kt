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

import android.webkit.ValueCallback
import android.webkit.WebView
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.pagetranslation.impl.PageTranslationDeviceSupport
import com.duckduckgo.pagetranslation.impl.translationFeature
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify

@RunWith(AndroidJUnit4::class)
class RealDocumentSamplerTest {
    private fun parse(result: String?): DocumentSample? = RealDocumentSampler.parse(result, 4_096)

    @Test
    fun useTheRemoteSampleLengthInThePageAndCapItsReply() {
        val feature = translationFeature("""{"sampleLength":4}""")
        val support: PageTranslationDeviceSupport = mock { on { isSupported() } doReturn true }
        val sampler = RealDocumentSampler(feature, support)
        val webView: WebView = mock()
        var sample: DocumentSample? = null

        sampler.sample(webView) { sample = it }
        val script = argumentCaptor<String>()
        val callback = argumentCaptor<ValueCallback<String>>()
        verify(webView).evaluateJavascript(script.capture(), callback.capture())
        assertTrue(script.firstValue.contains(".slice(0, 4)"))

        callback.firstValue.onReceiveValue("""{"timeOrigin":1,"text":"Hola mundo"}""")

        assertEquals(DocumentSample(1.0, "Hola"), sample)
    }

    @Test
    fun readTheTimeOriginAndTheText() {
        assertEquals(
            DocumentSample(1732634400123.456, "Hola, \"mundo\""),
            parse("""{"timeOrigin":1732634400123.456,"text":"Hola, \"mundo\""}"""),
        )
    }

    @Test
    fun readAPageWithoutTextAsEmpty() {
        assertEquals(DocumentSample(1.0, ""), parse("""{"timeOrigin":1}"""))
    }

    @Test
    fun capATextThePageReturnedLongerThanAsked() {
        assertEquals(4_096, parse("""{"timeOrigin":1,"text":"${"a".repeat(5_000)}"}""")?.text?.length)
    }

    @Test
    fun ignoreAPageThatReturnedNothing() {
        assertNull(parse("null"))
        assertNull(parse(null))
    }

    @Test
    fun ignoreAResultWithoutATimeOrigin() {
        assertNull(parse("""{"text":"Hola"}"""))
    }
}
