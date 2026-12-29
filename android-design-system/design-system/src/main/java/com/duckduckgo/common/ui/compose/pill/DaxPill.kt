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

package com.duckduckgo.common.ui.compose.pill

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.duckduckgo.common.ui.compose.theme.Black
import com.duckduckgo.common.ui.compose.theme.DuckDuckGoTheme
import com.duckduckgo.common.ui.compose.theme.asTextStyle
import com.duckduckgo.common.ui.compose.tools.PreviewBox
import kotlin.math.roundToInt

/**
 * A reusable pill for short status labels (e.g. "Beta", "New").
 *
 * The palette is intentionally identical in light and dark.
 * Callers supply their own (localised) label.
 *
 * @param text Pill label; rendered upper-cased.
 * @param modifier Modifier applied to the pill container.
 *
 * Asana task: https://app.asana.com/1/137249556945/project/1202857801505092/task/1217020584206032
 * Figma reference: https://www.figma.com/design/BOHDESHODUXK7wSRNBOHdu/%F0%9F%A4%96-Android-Components?node-id=6032-13783
 */
@Composable
fun DaxPill(
    text: String,
    modifier: Modifier = Modifier,
) {
    val cornerRadiusPx = with(LocalDensity.current) { DaxPillDefaults.CornerRadius.roundToPx() }
    Box(
        modifier = modifier
            .heightIn(min = DaxPillDefaults.MinHeight)
            .background(
                color = DaxPillDefaults.colors.background,
                shape = RoundedCornerShape(size = cornerRadiusPx.toFloat()),
            )
            .padding(horizontal = DaxPillDefaults.HorizontalPadding),
        contentAlignment = FloorCenter,
    ) {
        Text(
            text = text.uppercase(),
            color = DaxPillDefaults.colors.text,
            style = DaxPillDefaults.textStyle,
            modifier = Modifier.drawLikeSingleLineTextView(),
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Clip,
        )
    }
}

/** Centres like the View system, which drops the half pixel of an odd free space, where `Alignment.Center` rounds it up. */
private val FloorCenter = Alignment { size, space, _ ->
    IntOffset(
        x = (space.width - size.width) shr 1,
        y = (space.height - size.height) shr 1,
    )
}

/**
 * Draws the label where the XML pill's single-line TextView draws it. That TextView clips to its content box, and centres its line in a
 * very wide layout: when the line is an odd number of pixels wide, drawing and scrolling round the half pixel in opposite directions, so
 * the label lands one pixel right of where Compose centres it.
 */
private fun Modifier.drawLikeSingleLineTextView(): Modifier = clipToBounds().drawWithContent {
    val isOddWidth = size.width.roundToInt() % 2 == 1
    translate(left = if (isOddWidth) 1f else 0f) { this@drawWithContent.drawContent() }
}

internal object DaxPillDefaults {
    val MinHeight = 15.dp

    /** The XML shape drawable reads its corner radius in whole pixels, so the pill rounds it the same way. */
    val CornerRadius = 2.dp
    val HorizontalPadding = 4.dp
    val FontSize = 10.sp

    /**
     * The XML pill is a single-line TextView in its default text appearance: font padding kept, no letter spacing and no line height. It
     * grows with the font scale instead of clipping the label.
     */
    val textStyle: TextStyle
        @Composable
        @ReadOnlyComposable
        get() = DuckDuckGoTheme.typography.caption.asTextStyle.copy(
            fontSize = FontSize,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.sp,
            lineHeight = TextUnit.Unspecified,
            platformStyle = PlatformTextStyle(includeFontPadding = true),
        )

    val colors: DaxPillColors
        @Composable
        get() = DaxPillColors(
            background = DuckDuckGoTheme.colors.brand.accentYellow,
            text = Black,
        )
}

/**
 * Fixed pill palette. [text] has no semantic equivalent in [DuckDuckGoTheme] because the label is
 * black on yellow in both light and dark.
 */
@Immutable
internal data class DaxPillColors(
    val background: Color,
    val text: Color,
)

@PreviewLightDark
@Composable
private fun DaxPillPreview() {
    PreviewBox {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            DaxPill(text = "Beta")
            DaxPill(text = "New")
        }
    }
}
