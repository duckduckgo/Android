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

package com.duckduckgo.common.ui.compose.listitem

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.duckduckgo.common.ui.compose.contextmenu.DaxContextMenuIconButton
import com.duckduckgo.common.ui.compose.contextmenu.DaxContextMenuScope
import com.duckduckgo.common.ui.compose.text.DaxText
import com.duckduckgo.common.ui.compose.text.wholePixelFontSize
import com.duckduckgo.common.ui.compose.theme.Black48
import com.duckduckgo.common.ui.compose.theme.DuckDuckGoTextStyle
import com.duckduckgo.common.ui.compose.theme.DuckDuckGoTheme
import com.duckduckgo.common.ui.compose.theme.White48
import com.duckduckgo.common.ui.compose.theme.asTextStyle
import com.duckduckgo.common.ui.compose.tools.PreviewSurface
import kotlin.math.roundToInt

/**
 * Section header row for the DuckDuckGo design system. A title header with an
 * optional overflow menu icon at the end.
 *
 * @param title Header title
 * @param modifier Modifier applied to the header
 * @param overflowMenuEnabled Whether the overflow icon is enabled
 * @param overflowMenuContentDescription Accessibility description for the overflow icon
 * @param overflowMenuContent Rows of the menu opened by tapping the overflow icon — use [DaxContextMenuScope]
 * members. If null, the overflow icon will not be displayed
 *
 * Asana task: https://app.asana.com/1/137249556945/project/1202857801505092/task/1218945139643877?focus=true
 * Figma reference: https://www.figma.com/design/BOHDESHODUXK7wSRNBOHdu/%F0%9F%A4%96-Android-Components?node-id=2800-3898
 */
@Composable
fun DaxSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    overflowMenuEnabled: Boolean = true,
    overflowMenuContentDescription: String? = null,
    overflowMenuContent: (@Composable DaxContextMenuScope.() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = DaxSectionHeaderDefaults.MinHeight),
        verticalAlignment = FloorCenterVertically,
    ) {
        DaxText(
            text = title,
            style = DaxSectionHeaderDefaults.titleStyle,
            color = DaxSectionHeaderDefaults.titleColor,
            modifier = Modifier
                .weight(1f)
                .padding(
                    start = DaxSectionHeaderDefaults.HorizontalPadding,
                    end = if (overflowMenuContent != null) {
                        DaxSectionHeaderDefaults.TitleToOverflowMenuGap
                    } else {
                        DaxSectionHeaderDefaults.HorizontalPadding
                    },
                ),
        )

        if (overflowMenuContent != null) {
            DaxContextMenuIconButton(
                contentDescription = overflowMenuContentDescription,
                enabled = overflowMenuEnabled,
                modifier = Modifier.padding(end = DaxSectionHeaderDefaults.OverflowMenuEndPadding),
                content = overflowMenuContent,
            )
        }
    }
}

internal object DaxSectionHeaderDefaults {
    val MinHeight: Dp = 44.dp
    val HorizontalPadding: Dp = 16.dp
    val TitleToOverflowMenuGap: Dp = 8.dp
    val OverflowMenuEndPadding: Dp = 2.dp

    val titleStyle: DuckDuckGoTextStyle
        @Composable
        get() = DuckDuckGoTheme.typography.h4.asXmlTextViewStyle()

    val titleColor: Color
        @Composable @ReadOnlyComposable
        get() = if (DuckDuckGoTheme.colors.isDark) White48 else Black48
}

/**
 * Centres like the View system, which drops the half pixel of an odd free space, where `Alignment.CenterVertically` rounds it up. The
 * title of the XML header therefore sits a pixel higher whenever its line does not leave an even number of pixels around it.
 */
private val FloorCenterVertically = object : Alignment.Vertical {
    override fun align(size: Int, space: Int): Int = (space - size) shr 1
}

/** Compose rounds a line height up to whole pixels, so half a pixel under the target keeps a float error from adding one. */
private const val HALF_PIXEL = 0.5f

/**
 * The XML header draws its title with a TextView, which has no letter spacing, keeps the font padding, adds the line height as space above
 * every line but the first, and scales the line height with the font scale on its own instead of with the font size. It rounds both the
 * font size and the line height to whole pixels. The shared h4 token keeps its own spacing for other consumers.
 *
 * A theme can provide the token with an em line height, as the onboarding theme does. That has no pixel size, so the style is kept as it is.
 */
@Suppress("DEPRECATION")
@Composable
private fun DuckDuckGoTextStyle.asXmlTextViewStyle(): DuckDuckGoTextStyle {
    if (!asTextStyle.lineHeight.isSp) return this
    val density = LocalDensity.current
    val lineHeightPx = with(density) { asTextStyle.lineHeight.toPx().roundToInt() }
    val fontSizePx = with(density) { asTextStyle.fontSize.toPx().roundToInt() }
    val lineHeightInFontSizes = (lineHeightPx - HALF_PIXEL) / fontSizePx
    return DuckDuckGoTextStyle(
        asTextStyle.copy(
            fontSize = with(density) { wholePixelFontSize(asTextStyle.fontSize) },
            letterSpacing = 0.sp,
            lineHeight = lineHeightInFontSizes.em,
            platformStyle = PlatformTextStyle(includeFontPadding = true),
            lineHeightStyle = LineHeightStyle(
                alignment = LineHeightStyle.Alignment.Bottom,
                trim = LineHeightStyle.Trim.Both,
            ),
        ),
    )
}

@PreviewLightDark
@Composable
private fun DaxSectionHeaderPreview() {
    PreviewSurface {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            DaxSectionHeader(title = "Title")
            DaxSectionHeader(
                title = "Title",
                overflowMenuContentDescription = "More options",
            ) {
                DaxDefaultItem(text = "Share", onClick = {})
            }
            DaxSectionHeader(
                title = "Title",
                overflowMenuEnabled = false,
                overflowMenuContentDescription = "More options",
            ) {
                DaxDefaultItem(text = "Share", onClick = {})
            }
        }
    }
}

@PreviewFontScale
@Composable
private fun DaxSectionHeaderFontScalePreview() {
    PreviewSurface {
        DaxSectionHeader(
            title = "Header text",
            overflowMenuContentDescription = "More options",
        ) {
            DaxDefaultItem(text = "Share", onClick = {})
        }
    }
}
