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

package com.duckduckgo.app.tabs.ui.transition

import android.graphics.Bitmap
import android.graphics.Rect
import android.graphics.RectF
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.app.browser.tabs.transition.SwitcherOpenCapture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SwitcherOpenPlanTest {

    private val preview = Bitmap.createBitmap(87, 162, Bitmap.Config.ARGB_8888)
    private val capture = SwitcherOpenCapture(
        tabId = "a",
        window = Bitmap.createBitmap(1080, 2400, Bitmap.Config.ARGB_8888),
        page = Rect(0, 200, 1080, 2200),
        cardPreview = preview,
    )
    private val card = Rect(40, 500, 520, 662)
    private val recycler = Rect(0, 300, 1080, 2200)

    @Test
    fun whenActiveTabDiffersThenNone() {
        assertEquals(SwitcherOpenPlan.None, plan(activeTabId = "b"))
    }

    @Test
    fun whenTimedOutThenFade() {
        assertEquals(SwitcherOpenPlan.Fade, plan(timedOut = true))
    }

    @Test
    fun whenListLayoutThenFade() {
        assertEquals(SwitcherOpenPlan.Fade, plan(isGrid = false))
    }

    @Test
    fun whenNoCardPreviewThenFade() {
        assertEquals(SwitcherOpenPlan.Fade, plan(capture = capture.copy(cardPreview = null)))
    }

    @Test
    fun whenNoCardRectThenFade() {
        assertEquals(SwitcherOpenPlan.Fade, plan(activeCard = null))
    }

    @Test
    fun whenCardPartlyOutsideRecyclerThenFade() {
        assertEquals(SwitcherOpenPlan.Fade, plan(activeCard = Rect(40, 2100, 520, 2262)))
    }

    @Test
    fun whenCardFullyVisibleThenPageZoomsToTheCardWidthAndIsClippedToTheCard() {
        assertEquals(SwitcherOpenPlan.Zoom(landingRect(RectF(card), pageWidth = 1080, pageHeight = 2000), card), plan())
    }

    @Test
    fun whenCaptureSizeDiffersFromWindowThenNoCover() {
        assertTrue(coverPlan(capture, windowWidth = 1080, windowHeight = 2400))
        assertFalse(coverPlan(capture, windowWidth = 2400, windowHeight = 1080))
    }

    private fun plan(
        capture: SwitcherOpenCapture = this.capture,
        activeTabId: String? = "a",
        isGrid: Boolean = true,
        activeCard: Rect? = card,
        timedOut: Boolean = false,
    ) = planFor(capture, activeTabId, isGrid, activeCard, recycler, timedOut)
}
