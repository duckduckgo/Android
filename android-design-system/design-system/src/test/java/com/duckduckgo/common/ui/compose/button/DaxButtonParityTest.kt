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

package com.duckduckgo.common.ui.compose.button

import android.content.Context
import android.util.AttributeSet
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import androidx.appcompat.content.res.AppCompatResources
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.duckduckgo.common.ui.parity.ComposeXmlParityTest
import com.duckduckgo.common.ui.view.button.DaxButton
import com.duckduckgo.mobile.android.R
import org.junit.Ignore
import org.junit.Test
import org.robolectric.Robolectric

internal const val LONG_TEXT = "A considerably longer button label that has to wrap"
internal val BOUNDED_WIDTH = 200.dp

/**
 * Runs the layout edge cases against every variant. A variant supplies its two constructors, and keeps only its own cases.
 *
 * Not covered because Compose has no equivalent: `maxLines`, `ellipsize` and `iconGravity`.
 */
abstract class DaxButtonParityTest(isDark: Boolean) : ComposeXmlParityTest(isDark) {

    protected abstract val variantName: String

    protected open val fullWidthIconSmallWidth: Dp = 120.dp

    protected abstract fun xmlButton(context: Context, attrs: AttributeSet?): DaxButton

    @Composable
    protected abstract fun ComposeButton(text: String, size: DaxButtonSize, modifier: Modifier, icon: Int?)

    protected fun check(
        case: String,
        text: String = "Button",
        size: DaxButtonSize = DaxButtonSize.Small,
        icon: Int? = null,
        width: Dp? = null,
        fillWidth: Boolean = false,
        fontScale: Float? = null,
    ) = assertMatchesXml(
        name = "dax_${variantName}_button_edge_$case",
        width = width,
        fontScale = fontScale,
        xml = { ctx ->
            val attrs = if (size == DaxButtonSize.Large) {
                Robolectric.buildAttributeSet().addAttribute(R.attr.daxButtonSize, "large").build()
            } else {
                null
            }
            xmlButton(ctx, attrs).apply {
                this.text = text
                if (icon != null) this.icon = AppCompatResources.getDrawable(ctx, icon)
                layoutParams = FrameLayout.LayoutParams(if (fillWidth) MATCH_PARENT else WRAP_CONTENT, WRAP_CONTENT)
            }
        },
        compose = { ComposeButton(text, size, if (fillWidth) Modifier.fillMaxWidth() else Modifier, icon) },
    )

    @Test
    fun longTextSmall() = check("long_small", text = LONG_TEXT, width = BOUNDED_WIDTH)

    @Test
    fun longTextLarge() = check("long_large", text = LONG_TEXT, size = DaxButtonSize.Large, width = BOUNDED_WIDTH)

    @Test
    fun longTextWithIcon() = check("long_icon", text = LONG_TEXT, icon = R.drawable.ic_add_16, width = BOUNDED_WIDTH)

    // Very short text hits the minimum width
    @Test
    fun shortTextSmall() = check("short_small", text = "OK")

    @Test
    fun shortTextLarge() = check("short_large", text = "OK", size = DaxButtonSize.Large)

    @Test
    fun iconSmall() = check("icon_small", icon = R.drawable.ic_add_16)

    @Test
    fun iconLarge() = check("icon_large", size = DaxButtonSize.Large, icon = R.drawable.ic_add_24)

    // XML draws the drawable at its intrinsic size whatever the button size
    @Test
    fun iconLarge16() = check("icon_large_16", size = DaxButtonSize.Large, icon = R.drawable.ic_device_desktop_16)

    @Test
    fun iconSmall24() = check("icon_small_24", icon = R.drawable.ic_add_24)

    @Test
    fun fullWidthSmall() = check("fill_small", width = BOUNDED_WIDTH, fillWidth = true)

    @Test
    fun fullWidthLarge() = check("fill_large", size = DaxButtonSize.Large, width = BOUNDED_WIDTH, fillWidth = true)

    @Test
    fun fullWidthIconSmall() = check("fill_icon_small", icon = R.drawable.ic_add_16, width = fullWidthIconSmallWidth, fillWidth = true)

    @Test
    fun fullWidthIconLarge() = check(
        "fill_icon_large",
        size = DaxButtonSize.Large,
        icon = R.drawable.ic_add_24,
        width = 132.dp,
        fillWidth = true,
    )

    @Ignore("1px text baseline residual from per-edge ascent/descent rounding exceeds the comparator limit at 1.3x")
    @Test
    fun fontScale13Small() = check("font13_small", fontScale = 1.3f)

    @Test
    fun fontScale20Small() = check("font20_small", fontScale = 2.0f)

    @Test
    fun fontScale20Large() = check("font20_large", size = DaxButtonSize.Large, fontScale = 2.0f)

    @Test
    fun fontScale20LongText() = check("font20_long", text = LONG_TEXT, width = BOUNDED_WIDTH, fontScale = 2.0f)
}
