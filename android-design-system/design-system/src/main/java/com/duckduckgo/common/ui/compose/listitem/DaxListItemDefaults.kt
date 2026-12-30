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

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.duckduckgo.common.ui.compose.text.wholePixelFontSize
import com.duckduckgo.common.ui.compose.theme.DuckDuckGoTextStyle
import com.duckduckgo.common.ui.compose.theme.DuckDuckGoTheme
import com.duckduckgo.common.ui.compose.theme.asTextStyle
import kotlin.math.roundToInt

internal object DaxListItemDefaults {
    val OneLineMinHeight: Dp = 48.dp
    val OneLineWithIconMinHeight: Dp = 56.dp
    val TwoLineMinHeight: Dp = 64.dp
    val SettingsMinHeight: Dp = 48.dp
    val SettingsVerticalPadding: Dp = 8.dp
    val SettingsTrailingGap: Dp = 0.dp
    val SettingsPillTrailingGap: Dp = 4.dp

    val HorizontalPadding: Dp = 16.dp
    val LeadingGap: Dp = 16.dp
    val TrailingGap: Dp = 16.dp
    val PillGap: Dp = 8.dp
    val TextSpacing: Dp = 2.dp

    val LeadingIconSmall: Dp = 24.dp
    val LeadingIconLarge: Dp = 32.dp
    val LeadingBackgroundSize: Dp = 40.dp
    val LeadingRoundedBackgroundRadius: Dp = 8.dp

    val TrailingIconMedium: Dp = 24.dp
    val TrailingIconSmall: Dp = 16.dp
    val TrailingIconFrame: Dp = 24.dp
    val TrailingIconTouchTarget: Dp = 48.dp

    const val DisabledAlpha: Float = 0.4f
    private const val HALF_PIXEL = 0.5f

    /**
     * The XML settings row label is a TextView with font padding and balanced line breaks, so a single line is as tall as the font plus its
     * padding. It rounds its text size to whole pixels and takes its line height, in whole pixels, from the platform's sp table, where
     * Compose keeps the line height in proportion to the font size when the font scale is non-linear. The line height is given in em of the
     * rounded font size, half a pixel short, because Compose rounds a line height up to whole pixels and float error would otherwise add one.
     *
     * A theme can provide body1 with an em line height, as the onboarding theme does. That has no pixel size, so the style is kept as it is.
     */
    val settingsPrimaryTextStyle: DuckDuckGoTextStyle
        @Composable
        get() {
            val body1 = DuckDuckGoTheme.typography.body1.asTextStyle
            if (!body1.lineHeight.isSp) return DuckDuckGoTheme.typography.body1
            val density = LocalDensity.current
            val fontSizePx = with(density) { body1.fontSize.toPx().roundToInt() }
            val lineHeightPx = with(density) { body1.lineHeight.toPx().roundToInt() }
            return DuckDuckGoTextStyle(
                body1.copy(
                    fontSize = with(density) { wholePixelFontSize(body1.fontSize) },
                    lineHeight = ((lineHeightPx - HALF_PIXEL) / fontSizePx).em,
                    lineBreak = LineBreak.Simple.copy(strategy = LineBreak.Strategy.Balanced),
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
            )
        }

    val colors: DaxListItemColors
        @Composable
        get() = DaxListItemColors(
            primaryText = DuckDuckGoTheme.textColors.primary,
            secondaryText = DuckDuckGoTheme.textColors.secondary,
            leadingIconBackground = DuckDuckGoTheme.colors.backgrounds.container,
        )
}

@Immutable
internal data class DaxListItemColors(
    val primaryText: Color,
    val secondaryText: Color,
    val leadingIconBackground: Color,
)

@Stable
enum class DaxListItemIconBackground { None, Circular, Rounded }

@Stable
enum class DaxListItemIconSize { Small, Large }

@Stable
enum class DaxListItemTrailingIconSize { Small, Medium }
