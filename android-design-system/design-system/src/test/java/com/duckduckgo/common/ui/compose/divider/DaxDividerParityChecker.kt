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
package com.duckduckgo.common.ui.compose.divider

import android.content.Context
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.duckduckgo.mobile.android.R
import org.robolectric.Robolectric
import kotlin.math.roundToInt
import com.duckduckgo.common.ui.view.divider.HorizontalDivider as XmlHorizontalDivider
import com.duckduckgo.common.ui.view.divider.VerticalDivider as XmlVerticalDivider

/**
 * Builds the XML [XmlHorizontalDivider] and [XmlVerticalDivider] with their `app:fullWidth` and `app:defaultPadding` attributes, and the
 * Compose [DaxHorizontalDivider] and [DaxVerticalDivider] with the spacing modifier their KDoc gives for the same attributes, and passes
 * both to the test's `assertMatchesXml`.
 *
 * Font scale is not covered: neither divider draws text and every size is in dp, so a font scale changes nothing on either side.
 */
internal class DaxDividerParityChecker(
    private val assertMatchesXml: (
        name: String,
        width: Dp?,
        fontScale: Float?,
        xml: (Context) -> View,
        compose: @Composable () -> Unit,
    ) -> Unit,
) {

    fun checkHorizontal(case: String, fullWidth: Boolean, defaultPadding: Boolean) = assertMatchesXml(
        "dax_horizontal_divider_$case",
        SCREEN_WIDTH,
        null,
        { ctx ->
            val attributes = Robolectric.buildAttributeSet()
                .addAttribute(R.attr.fullWidth, fullWidth.toString())
                .addAttribute(R.attr.defaultPadding, defaultPadding.toString())
                .build()
            XmlHorizontalDivider(ctx, attributes).apply {
                layoutParams = FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
            }
        },
        {
            val sidePadding = if (fullWidth) 0.dp else SIDE_PADDING
            val topPadding = if (defaultPadding) TOP_PADDING else 0.dp
            DaxHorizontalDivider(modifier = Modifier.padding(horizontal = sidePadding, vertical = topPadding))
        },
    )

    fun checkVertical(case: String, defaultPadding: Boolean) = assertMatchesXml(
        "dax_vertical_divider_$case",
        null,
        null,
        { ctx ->
            val attributes = Robolectric.buildAttributeSet()
                .addAttribute(R.attr.defaultPadding, defaultPadding.toString())
                .build()
            val heightPx = (VERTICAL_DIVIDER_HEIGHT.value * ctx.resources.displayMetrics.density).roundToInt()
            XmlVerticalDivider(ctx, attributes).apply {
                layoutParams = FrameLayout.LayoutParams(WRAP_CONTENT, heightPx)
            }
        },
        {
            val sidePadding = if (defaultPadding) SIDE_PADDING else 0.dp
            DaxVerticalDivider(
                modifier = Modifier
                    .height(VERTICAL_DIVIDER_HEIGHT)
                    .padding(horizontal = sidePadding),
            )
        },
    )

    private companion object {
        val SCREEN_WIDTH = 360.dp
        val SIDE_PADDING = 16.dp
        val TOP_PADDING = 8.dp

        // The vertical divider fills its parent's height, so both sides get the same fixed one, the height of a one-line list item.
        val VERTICAL_DIVIDER_HEIGHT = 48.dp
    }
}
