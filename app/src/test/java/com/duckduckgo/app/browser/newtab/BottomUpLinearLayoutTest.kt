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

package com.duckduckgo.app.browser.newtab

import android.view.View
import android.widget.LinearLayout
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.app.browser.nativeinput.bottomScrollY
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BottomUpLinearLayoutTest {

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test
    fun whenSlotsStackUpwardThenNearestToTheBottomComesFirst() {
        assertEquals(listOf(900, 850, 850, 700), stackTopsUpward(bottom = 1000, slotHeightsBottomUp = listOf(100, 50, 0, 150)))
    }

    @Test
    fun whenItemFitsThenItIsCentredInTheFreeSpace() {
        assertEquals(400f, centredTop(top = 100f, bottom = 900f, height = 200))
    }

    @Test
    fun whenItemDoesNotFitThenItHoldsAtTheTop() {
        assertEquals(100f, centredTop(top = 100f, bottom = 200f, height = 300))
    }

    @Test
    fun whenContentOverflowsThenBottomScrollShowsItsEnd() {
        assertEquals(300, bottomScrollY(contentHeight = 1300, viewHeight = 1100, paddingTop = 50, paddingBottom = 50))
        assertEquals(0, bottomScrollY(contentHeight = 500, viewHeight = 1100, paddingTop = 0, paddingBottom = 0))
    }

    @Test
    fun whenStackedFromBottomThenFirstChildSitsLowestAndChildrenKeepTheirOrder() {
        val (layout, first, second) = givenLayout()

        layout.isStackedFromBottom = true
        layOut(layout)

        assertEquals(900, first.top)
        assertEquals(1000, first.bottom)
        assertEquals(700, second.top)
        assertSame(first, layout.getChildAt(0))
        assertSame(second, layout.getChildAt(1))
    }

    @Test
    fun whenNotStackedFromBottomThenChildrenStackTopDown() {
        val (layout, first, second) = givenLayout()
        layout.isStackedFromBottom = true
        layOut(layout)

        layout.isStackedFromBottom = false
        layOut(layout)

        assertEquals(0, first.top)
        assertEquals(100, second.top)
    }

    @Test
    fun whenAChildIsGoneThenTheNextTakesItsPlaceInTheStack() {
        val (layout, first, second) = givenLayout()
        first.visibility = View.GONE

        layout.isStackedFromBottom = true
        layOut(layout)

        assertEquals(800, second.top)
    }

    private fun givenLayout(): Triple<BottomUpLinearLayout, View, View> {
        val layout = BottomUpLinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val first = View(context)
        val second = View(context)
        layout.addView(first, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 100))
        layout.addView(second, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 200))
        return Triple(layout, first, second)
    }

    private fun layOut(layout: View) {
        layout.measure(
            View.MeasureSpec.makeMeasureSpec(500, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
        )
        layout.layout(0, 0, 500, 1000)
    }
}
