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

package com.duckduckgo.app.tabs.ui

import android.content.Context
import android.view.View
import android.view.View.MeasureSpec
import android.widget.TextView
import androidx.appcompat.view.ContextThemeWrapper
import androidx.core.view.isVisible
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.duckduckgo.app.browser.R
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.common.ui.view.toPx
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import com.duckduckgo.mobile.android.R as CommonR

@RunWith(AndroidJUnit4::class)
class BrowserModeToggleViewTest {

    private val context: Context =
        ContextThemeWrapper(InstrumentationRegistry.getInstrumentation().targetContext, CommonR.style.Theme_DuckDuckGo_Light)
    private val toggle = BrowserModeToggleView(context)
    private val label: TextView = toggle.findViewById(R.id.regularTabLabel)
    private val iconCount: TextView = toggle.findViewById(R.id.regularTabCount)
    private val indicator: View = toggle.findViewById(R.id.selectionIndicator)
    private val regularSegment: View = toggle.findViewById(R.id.regularSegment)

    @Test
    fun whenThereIsRoomThenLabelSaysTabs() {
        toggle.setRegularTabCount(9, asLabel = true)
        layOut(widthDp = 300)

        assertEquals("9 Tabs", label.text.toString())
        assertTrue(label.isVisible)
        assertFalse(iconCount.isVisible)
    }

    @Test
    fun whenThereIsOneTabThenLabelIsSingular() {
        toggle.setRegularTabCount(1, asLabel = true)
        layOut(widthDp = 300)

        assertEquals("1 Tab", label.text.toString())
    }

    @Test
    fun whenSpaceIsTightThenLabelIsJustTheNumber() {
        toggle.setRegularTabCount(9, asLabel = true)
        layOut(widthDp = 100)

        assertEquals("9", label.text.toString())
    }

    @Test
    fun whenRoomChangesThenLabelFollows() {
        toggle.setRegularTabCount(9, asLabel = true)
        layOut(widthDp = 100)
        layOut(widthDp = 300)

        assertEquals("9 Tabs", label.text.toString())
    }

    @Test
    fun whenThereAreMoreThan99TabsThenLabelShowsTheRealNumber() {
        toggle.setRegularTabCount(1234, asLabel = true)

        layOut(widthDp = 300)
        assertEquals("1234 Tabs", label.text.toString())

        layOut(widthDp = 100)
        assertEquals("1234", label.text.toString())
    }

    @Test
    fun whenRegularTabsAreSelectedThenIndicatorCoversTheWholeLabel() {
        toggle.setRegularTabCount(1234, asLabel = true)
        toggle.setMode(BrowserMode.REGULAR)
        layOut(widthDp = 300)

        assertEquals(regularSegment.width, indicator.width)
        assertTrue(regularSegment.width > label.width)
    }

    @Test
    fun whenNotLabelledThenCountIsInTheTabIcon() {
        toggle.setRegularTabCount(9)
        layOut(widthDp = 300)
        assertEquals("9", iconCount.text.toString())
        assertFalse(label.isVisible)

        toggle.setRegularTabCount(100)
        assertEquals(context.getString(R.string.browserModeToggleTabCountInfinite), iconCount.text.toString())
        assertEquals(context.resources.getDimensionPixelSize(R.dimen.browserModeToggleSegmentWidth), regularSegment.width)
    }

    private fun layOut(widthDp: Int) {
        toggle.measure(
            MeasureSpec.makeMeasureSpec(widthDp.toPx(), MeasureSpec.AT_MOST),
            MeasureSpec.makeMeasureSpec(100.toPx(), MeasureSpec.AT_MOST),
        )
        toggle.layout(0, 0, toggle.measuredWidth, toggle.measuredHeight)
    }
}
