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

package com.duckduckgo.app.browser.tabs.transition

import android.content.res.Resources
import android.graphics.Bitmap
import android.view.Window
import android.webkit.WebView
import androidx.core.graphics.createBitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.mobile.android.R
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify

@RunWith(AndroidJUnit4::class)
class SwitcherOpenCapturerTest {

    private val pending: PendingSwitcherOpen = mock()
    private val window: Window = mock()
    private var picture: Bitmap? = createBitmap(WIDTH, HEIGHT)
    private var windowCaptured = false

    private val testee = SwitcherOpenCapturer(pending) {
        windowCaptured = true
        picture
    }

    @Test
    fun whenWebViewNotShownThenNoCaptureAndNothingRegistered() = runTest {
        assertNull(testee.capture(window, webView(shown = false), "a", inputCoversPage = false))

        assertEquals(false, windowCaptured)
        verify(pending, never()).register(any())
    }

    @Test
    fun whenWindowCaptureFailsThenNoCapture() = runTest {
        picture = null

        assertNull(testee.capture(window, webView(), "a", inputCoversPage = false))
        verify(pending, never()).register(any())
    }

    @Test
    fun whenInputCoversPageThenCaptureHasNoCardPreview() = runTest {
        val capture = testee.capture(window, webView(), "a", inputCoversPage = true)!!

        assertNull(capture.cardPreview)
    }

    @Test
    fun whenCapturedThenItIsRegisteredForTheSwitcher() = runTest {
        val capture = testee.capture(window, webView(), "a", inputCoversPage = false)!!

        assertEquals("a", capture.tabId)
        assertEquals(PAGE_TOP, capture.page.top)
        assertEquals(PAGE_TOP + PAGE_HEIGHT, capture.page.bottom)
        assertEquals(CARD_HEIGHT, capture.cardPreview?.height)
        verify(pending).register(capture)
        assertSame(picture, capture.window)
    }

    private fun webView(shown: Boolean = true): WebView {
        val resources: Resources = mock { on { getDimension(R.dimen.gridItemPreviewHeight) } doReturn CARD_HEIGHT.toFloat() }
        return mock {
            on { isAttachedToWindow } doReturn true
            on { isShown } doReturn shown
            on { width } doReturn WIDTH
            on { height } doReturn PAGE_HEIGHT
            on { this.resources } doReturn resources
            on { getLocationInWindow(any()) } doAnswer { (it.arguments[0] as IntArray)[1] = PAGE_TOP }
        }
    }

    private companion object {
        const val WIDTH = 1080
        const val HEIGHT = 2400
        const val PAGE_TOP = 200
        const val PAGE_HEIGHT = 2000
        const val CARD_HEIGHT = 162
    }
}
