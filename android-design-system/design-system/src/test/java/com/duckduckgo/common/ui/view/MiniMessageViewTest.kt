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

package com.duckduckgo.common.ui.view

import android.view.ContextThemeWrapper
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.common.ui.view.button.DaxButton
import com.duckduckgo.mobile.android.R
import com.google.android.material.card.MaterialCardView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MiniMessageViewTest {

    @Test
    fun rendersConfiguredContentInBothThemes() {
        val attrs = Robolectric.buildAttributeSet()
            .addAttribute(R.attr.headerImage, "@drawable/sync_56")
            .addAttribute(R.attr.titleText, "DuckDuckGo on desktop")
            .addAttribute(R.attr.messageText, "Get the DuckDuckGo browser for Mac or Windows.")
            .addAttribute(R.attr.primaryButtonText, "Connect")
            .addAttribute(R.attr.primaryButtonIcon, "@drawable/ic_globe_16")
            .addAttribute(R.attr.secondaryButtonText, "Get App")
            .build()

        listOf(R.style.Theme_DuckDuckGo_Light, R.style.Theme_DuckDuckGo_Dark).forEach { theme ->
            val context = themedContext(theme)
            val view = MiniMessageView(context, attrs)
            val card = view.findViewById<MaterialCardView>(R.id.miniMessageCard)
            val primary = view.findViewById<DaxButton>(R.id.primaryButton)
            val secondary = view.findViewById<DaxButton>(R.id.secondaryButton)

            assertEquals(context.getDimensionFromAttr(R.attr.daxContainerRadius, R.dimen.largeShapeCornerRadius), card.radius, 0f)
            assertEquals(context.getColorFromAttr(R.attr.daxColorSurfaceSecondary), card.cardBackgroundColor.defaultColor)
            assertEquals("DuckDuckGo on desktop", view.findViewById<TextView>(R.id.title).text.toString())
            assertEquals("Get the DuckDuckGo browser for Mac or Windows.", view.findViewById<TextView>(R.id.message).text.toString())
            assertNotNull(view.findViewById<ImageView>(R.id.headerImage).drawable)
            assertEquals("Connect", primary.text.toString())
            assertNotNull(primary.icon)
            assertEquals("Get App", secondary.text.toString())
            assertTrue(secondary.isVisible)
            assertTrue(view.findViewById<View>(R.id.close).isVisible)
        }
    }

    @Test
    fun hidesSecondaryButtonAndOmitsIconWhenAbsent() {
        val attrs = Robolectric.buildAttributeSet()
            .addAttribute(R.attr.primaryButtonText, "Connect")
            .build()
        val view = MiniMessageView(themedContext(), attrs)

        assertEquals(View.GONE, view.findViewById<View>(R.id.secondaryButton).visibility)
        assertNull(view.findViewById<DaxButton>(R.id.primaryButton).icon)
    }

    @Test
    fun sendsEachClickToItsListener() {
        val attrs = Robolectric.buildAttributeSet()
            .addAttribute(R.attr.primaryButtonText, "Connect")
            .addAttribute(R.attr.secondaryButtonText, "Get App")
            .build()
        val view = MiniMessageView(themedContext(), attrs)
        val clicks = mutableListOf<String>()
        view.onPrimaryButtonClicked { clicks.add("primary") }
        view.onSecondaryButtonClicked { clicks.add("secondary") }
        view.onCloseButtonClicked { clicks.add("close") }

        view.findViewById<View>(R.id.primaryButton).performClick()
        view.findViewById<View>(R.id.secondaryButton).performClick()
        view.findViewById<View>(R.id.close).performClick()

        assertEquals(listOf("primary", "secondary", "close"), clicks)
    }

    @Test
    fun longLabelsStackWithPrimaryOnTopAt300Dp() {
        val attrs = Robolectric.buildAttributeSet()
            .addAttribute(R.attr.primaryButtonText, "Connect to another device")
            .addAttribute(R.attr.secondaryButtonText, "Get DuckDuckGo for desktop")
            .build()
        val view = MiniMessageView(themedContext(), attrs)

        measure(view, 300)

        val primary = view.findViewById<DaxButton>(R.id.primaryButton)
        val secondary = view.findViewById<DaxButton>(R.id.secondaryButton)
        assertTrue(primary.top < secondary.top)
        assertEquals(primary.bottom, secondary.top)
        assertEquals(primary.width, secondary.width)
    }

    @Test
    fun shortLabelsStaySideBySideAt300Dp() {
        val attrs = Robolectric.buildAttributeSet()
            .addAttribute(R.attr.primaryButtonText, "Connect")
            .addAttribute(R.attr.secondaryButtonText, "Get App")
            .build()
        val view = MiniMessageView(themedContext(), attrs)

        measure(view, 300)

        val primary = view.findViewById<DaxButton>(R.id.primaryButton)
        val secondary = view.findViewById<DaxButton>(R.id.secondaryButton)
        assertEquals(primary.top, secondary.top)
        assertTrue(secondary.right < primary.left)
    }

    private fun measure(view: View, widthDp: Int) {
        val width = (widthDp * view.resources.displayMetrics.density).toInt()
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED)
        view.layout(0, 0, width, view.measuredHeight)
    }

    private fun themedContext(theme: Int = R.style.Theme_DuckDuckGo_Light): ContextThemeWrapper {
        return ContextThemeWrapper(RuntimeEnvironment.getApplication(), theme)
    }
}
