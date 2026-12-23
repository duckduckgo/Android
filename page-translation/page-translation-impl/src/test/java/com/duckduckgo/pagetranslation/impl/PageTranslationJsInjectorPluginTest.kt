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

package com.duckduckgo.pagetranslation.impl

import android.webkit.WebView
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.app.browser.DuckDuckGoUrlDetector
import com.duckduckgo.duckchat.api.DuckChat
import com.duckduckgo.pagetranslation.impl.session.DocumentSample
import com.duckduckgo.pagetranslation.impl.session.DocumentSampler
import com.duckduckgo.pagetranslation.impl.session.TabTranslation
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class PageTranslationJsInjectorPluginTest {
    private val webView: WebView = mock { on { url } doReturn URL }
    private val tabTranslation: TabTranslation = mock()
    private val tabTranslations = RealWebViewTabTranslations().also { it.put(webView, tabTranslation) }
    private var onSample: ((DocumentSample) -> Unit)? = null
    private val sampler = object : DocumentSampler {
        override fun sample(webView: WebView, onSample: (DocumentSample) -> Unit) {
            this@PageTranslationJsInjectorPluginTest.onSample = onSample
        }
    }
    private val duckDuckGoUrlDetector: DuckDuckGoUrlDetector = mock()
    private val duckChat: DuckChat = mock()
    private val plugin = PageTranslationJsInjectorPlugin(tabTranslations, sampler, duckDuckGoUrlDetector, duckChat)

    @Test
    fun whenThePageRewritesItsUrlWhileItIsSampledThenTheDocumentIsStillReported() {
        plugin.onPageStarted(webView, URL, null, emptyList())
        plugin.onPageFinished(webView, URL, null)

        whenever(webView.url).thenReturn("$URL?ref=home")
        checkNotNull(onSample)(DocumentSample(TIME_ORIGIN, SAMPLE))

        verify(tabTranslation).onDocumentLoaded(TIME_ORIGIN, SAMPLE)
    }

    @Test
    fun whenAnotherNavigationStartsWhileThePageIsSampledThenTheSampleIsDropped() {
        plugin.onPageStarted(webView, URL, null, emptyList())
        plugin.onPageFinished(webView, URL, null)

        plugin.onPageStarted(webView, OTHER_URL, null, emptyList())
        checkNotNull(onSample)(DocumentSample(TIME_ORIGIN, SAMPLE))

        verify(tabTranslation, never()).onDocumentLoaded(any(), any())
    }

    @Test
    fun whenTheTabShowsDuckDuckGoSearchResultsThenThePageIsNotSampled() {
        whenever(duckDuckGoUrlDetector.isDuckDuckGoQueryUrl(URL)).thenReturn(true)

        plugin.onPageStarted(webView, URL, null, emptyList())
        plugin.onPageFinished(webView, URL, null)

        assertNull(onSample)
    }

    @Test
    fun whenTheTabShowsDuckAiThenThePageIsNotSampled() {
        whenever(duckChat.isDuckChatUrl(any())).thenReturn(true)

        plugin.onPageStarted(webView, URL, null, emptyList())
        plugin.onPageFinished(webView, URL, null)

        assertNull(onSample)
    }

    private companion object {
        const val URL = "https://example.es/"
        const val OTHER_URL = "https://example.es/other"
        const val TIME_ORIGIN = 1732634400123.456
        const val SAMPLE = "Hola, mundo"
    }
}
