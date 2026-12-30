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
import android.graphics.Rect
import android.view.View
import android.view.Window
import android.webkit.WebView
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.mobile.android.R
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class FileBasedWebViewPreviewGeneratorTest {

    private val decor: View = mock()
    private val window: Window = mock { on { peekDecorView() } doReturn decor }
    private var copiedRegion: Rect? = null
    private var copySucceeds = true
    private val generator = FileBasedWebViewPreviewGenerator { _, region, bitmap, _ ->
        copiedRegion = Rect(region)
        bitmap.takeIf { copySucceeds }
    }

    @Test
    fun whenWebViewIsVisibleThenOnlyItsViewportIsCopiedAtCardSize() = runTest {
        val webView = webView()

        val preview = generator.generatePreview(window, webView)!!

        assertEquals(VIEWPORT, copiedRegion)
        assertEquals(CARD_HEIGHT, preview.height)
        assertEquals(CARD_HEIGHT / 2, preview.width)
        verify(webView, never()).draw(any())
    }

    @Test
    fun whenWebViewIsDetachedThenNoCopy() = runTest {
        val webView = webView()
        whenever(webView.isAttachedToWindow).thenReturn(false)

        assertNull(generator.generatePreview(window, webView))
        assertNull(copiedRegion)
    }

    @Test
    fun whenWebViewIsHiddenThenNoCopy() = runTest {
        val webView = webView()
        whenever(webView.isShown).thenReturn(false)

        assertNull(generator.generatePreview(window, webView))
        assertNull(copiedRegion)
    }

    @Test
    fun whenWebViewBelongsToAnotherWindowThenNoCopy() = runTest {
        val webView = webView()
        val otherDecor: View = mock()
        val otherWindow: Window = mock { on { peekDecorView() } doReturn otherDecor }

        assertNull(generator.generatePreview(otherWindow, webView))
        assertNull(copiedRegion)
    }

    @Test
    fun whenWebViewHasNoVisiblePixelsThenNoCopy() = runTest {
        val webView = webView()
        doReturn(false).whenever(webView).getGlobalVisibleRect(any())

        assertNull(generator.generatePreview(window, webView))
        assertNull(copiedRegion)
    }

    @Test
    fun whenAHorizontalSwipeClipsThePageThenNoCopy() = runTest {
        val webView = webView()
        whenever(webView.width).thenReturn(VIEWPORT.width() + 100)

        assertNull(generator.generatePreview(window, webView))
        assertNull(copiedRegion)
    }

    @Test
    fun whenCopyFailsThenNoFallbackDraw() = runTest {
        copySucceeds = false
        val webView = webView()

        assertNull(generator.generatePreview(window, webView))
        assertEquals(VIEWPORT, copiedRegion)
        verify(webView, never()).draw(any())
    }

    private fun webView(): WebView {
        val resources: Resources = mock { on { getDimension(R.dimen.gridItemPreviewHeight) } doReturn CARD_HEIGHT.toFloat() }
        return mock {
            on { isAttachedToWindow } doReturn true
            on { isShown } doReturn true
            on { rootView } doReturn decor
            on { width } doReturn VIEWPORT.width()
            on { getGlobalVisibleRect(any()) } doAnswer {
                it.getArgument<Rect>(0).set(VIEWPORT)
                true
            }
            on { this.resources } doReturn resources
        }
    }

    private companion object {
        const val CARD_HEIGHT = 162
        val VIEWPORT = Rect(0, 100, 400, 900)
    }
}
