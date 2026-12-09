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

package com.duckduckgo.app.browser.tabpreview

import android.content.res.Resources
import android.webkit.WebView
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.mobile.android.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class FileBasedWebViewPreviewGeneratorTest {

    private val generator = FileBasedWebViewPreviewGenerator()

    @Test
    fun whenWebViewIsNotLaidOutOrAttachedThenPreviewIsDrawnAtCardSize() {
        val webView = webView(width = 400, height = 800)
        whenever(webView.isLaidOut).thenReturn(false)
        whenever(webView.isAttachedToWindow).thenReturn(false)

        val preview = generator.generatePreview(webView)!!

        assertEquals(CARD_HEIGHT, preview.height)
        assertEquals(CARD_HEIGHT / 2, preview.width)
        verify(webView).draw(any())
    }

    @Test
    fun whenWebViewHasNoHeightThenNoPreview() {
        val webView = webView(width = 400, height = 0)

        assertNull(generator.generatePreview(webView))
        verify(webView, never()).draw(any())
    }

    @Test
    fun whenPreviewIsDrawnThenScrollbarsAreHiddenAndRestored() {
        val webView = webView(width = 400, height = 800)
        whenever(webView.isVerticalScrollBarEnabled).thenReturn(true)
        whenever(webView.isHorizontalScrollBarEnabled).thenReturn(false)

        generator.generatePreview(webView)

        inOrder(webView) {
            verify(webView).isVerticalScrollBarEnabled = false
            verify(webView).draw(any())
            verify(webView).isVerticalScrollBarEnabled = true
            verify(webView).isHorizontalScrollBarEnabled = false
        }
    }

    private fun webView(width: Int, height: Int): WebView {
        val resources: Resources = mock { on { getDimension(R.dimen.gridItemPreviewHeight) } doReturn CARD_HEIGHT.toFloat() }
        return mock {
            on { this.width } doReturn width
            on { this.height } doReturn height
            on { this.resources } doReturn resources
        }
    }

    private companion object {
        const val CARD_HEIGHT = 162
    }
}
