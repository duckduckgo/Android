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

import android.graphics.Rect
import androidx.core.graphics.createBitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SwitcherOpenCaptureTest {

    private val window = createBitmap(1080, 2400)

    @Test
    fun whenPageIsInsideWindowThenPreviewIsCardHeightWithPageAspect() {
        val preview = cardPreviewFrom(window, Rect(0, 200, 1080, 2200), cardHeightPx = 162)!!

        assertEquals(162, preview.height)
        assertEquals(87, preview.width)
    }

    @Test
    fun whenPageIsPartlyOutsideWindowThenNoPreview() {
        assertNull(cardPreviewFrom(window, Rect(0, 200, 1080, 2500), cardHeightPx = 162))
    }

    @Test
    fun whenPageIsEmptyThenNoPreview() {
        assertNull(cardPreviewFrom(window, Rect(), cardHeightPx = 162))
    }

    @Test
    fun whenFittedToCardThenPreviewIsCardSize() {
        val preview = cardPreviewFitted(window, Rect(0, 200, 1080, 2200), width = 480, height = 445, cornerRadius = 0f)

        assertEquals(480, preview.width)
        assertEquals(445, preview.height)
    }

    @Test
    fun whenPageIsTallerThanTheCardThenSourceIsTheTopOfThePageAtFullWidth() {
        assertEquals(Rect(0, 200, 1080, 1201), cardSourceRect(Rect(0, 200, 1080, 2200), width = 480, height = 445))
    }

    @Test
    fun whenPageIsWiderThanTheCardThenSourceIsTheCentreOfThePageAtFullHeight() {
        assertEquals(Rect(441, 100, 1959, 950), cardSourceRect(Rect(0, 100, 2400, 950), width = 500, height = 280))
    }
}
