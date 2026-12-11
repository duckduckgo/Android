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

package com.duckduckgo.common.ui.compose.theme

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Paint
import android.graphics.Typeface
import android.util.TypedValue
import android.view.ContextThemeWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.duckduckgo.common.ui.view.getColorFromAttr
import com.duckduckgo.mobile.android.R
import kotlin.math.roundToInt

@Immutable
internal data class OnboardingColors(
    val surfaceTertiary: Color,
    val accentAltPrimary: Color,
    val accentPrimary: Color,
    val textPrimary: Color,
    val iconsPrimary: Color,
    val bubbleShadow: Color,
)

@SuppressLint("ComposeCompositionLocalUsage")
internal val LocalOnboardingColors = compositionLocalOf<OnboardingColors> {
    error("No OnboardingTheme found — wrap the content in OnboardingTheme { }")
}

@SuppressLint("ComposeCompositionLocalUsage")
private val LocalOnboardingTypography = compositionLocalOf<DuckDuckGoTypography?> { null }

/**
 * Provides the colours and typography for onboarding dialogs inside [DuckDuckGoTheme].
 */
@Composable
fun OnboardingTheme(content: @Composable () -> Unit) {
    val baseTypography = DuckDuckGoTheme.typography
    val typography = if (baseTypography == LocalOnboardingTypography.current) {
        baseTypography
    } else {
        baseTypography.copy(
            h4 = nativeOnboardingTextStyle(baseTypography.h4),
            body1 = nativeOnboardingParagraphScale(baseTypography.body1),
            body2 = nativeOnboardingParagraphScale(baseTypography.body2),
            onboardingBodyInContext = nativeOnboardingParagraphScale(baseTypography.onboardingBodyInContext),
            onboardingTitle = nativeOnboardingTextStyle(baseTypography.onboardingTitle, lineSpacingExtra = (-1).sp),
            onboardingTitleInContext = nativeOnboardingTextStyle(baseTypography.onboardingTitleInContext, lineSpacingExtra = (-1).sp),
            onboardingBody = nativeOnboardingTextStyle(baseTypography.onboardingBody),
            onboardingButton = nativeOnboardingTextStyle(baseTypography.onboardingButton),
        )
    }

    CompositionLocalProvider(
        LocalOnboardingColors provides onboardingColors(),
        LocalOnboardingTypography provides typography,
        LocalDuckDuckGoTypography provides typography,
        content = content,
    )
}

@Composable
private fun nativeOnboardingParagraphScale(style: DuckDuckGoTextStyle): DuckDuckGoTextStyle {
    val density = LocalDensity.current
    if (density.fontScale == 1f) return style
    val textStyle = style.asTextStyle
    val fontSize = nativeOnboardingTextSize(textStyle.fontSize)
    val lineHeight = nativeOnboardingTextSize(textStyle.lineHeight)
    return DuckDuckGoTextStyle(
        textStyle.copy(
            fontSize = fontSize,
            lineHeight = with(density) { (lineHeight.toPx() / fontSize.toPx()).em },
        ),
    )
}

@Composable
internal fun nativeOnboardingTextSize(size: TextUnit): TextUnit {
    check(size.isSp) { "Only Sp can convert to Px" }
    val density = LocalDensity.current
    if (density.fontScale == 1f) return size
    val pixels = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, size.value, LocalContext.current.resources.displayMetrics)
    val roundedPixels = when {
        pixels < 0f -> -(-pixels).roundToInt().coerceAtLeast(1)
        pixels > 0f -> pixels.roundToInt().coerceAtLeast(1)
        else -> 0
    }
    return with(density) { roundedPixels.toSp() }
}

@Composable
private fun nativeOnboardingTextStyle(style: DuckDuckGoTextStyle, lineSpacingExtra: TextUnit = 0.sp): DuckDuckGoTextStyle {
    val density = LocalDensity.current
    val textStyle = style.asTextStyle
    val fontSize = nativeOnboardingTextSize(textStyle.fontSize)
    val lineSpacing = nativeOnboardingTextSize(lineSpacingExtra)
    val typeface = LocalFontFamilyResolver.current.resolve(
        fontFamily = textStyle.fontFamily,
        fontWeight = textStyle.fontWeight ?: FontWeight.Normal,
        fontStyle = textStyle.fontStyle ?: FontStyle.Normal,
        fontSynthesis = textStyle.fontSynthesis ?: FontSynthesis.All,
    ).value as Typeface
    return remember(style, fontSize, lineSpacing, density, typeface) {
        with(density) {
            val fontSizePx = fontSize.roundToPx()
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = fontSizePx.toFloat()
                this.typeface = typeface
            }
            val spacing = lineSpacing.toPx()
            val spacingPx = when {
                spacing < 0f -> -(-spacing).roundToInt().coerceAtLeast(1)
                spacing > 0f -> spacing.roundToInt().coerceAtLeast(1)
                else -> 0
            }
            DuckDuckGoTextStyle(
                textStyle.copy(
                    fontSize = fontSizePx.toSp(),
                    lineHeight = if (density.fontScale == 1f) {
                        (paint.getFontMetricsInt(null) + spacingPx).toSp()
                    } else {
                        ((paint.getFontMetricsInt(null) + spacingPx) / fontSizePx.toFloat()).em
                    },
                    letterSpacing = 0.sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Bottom, LineHeightStyle.Trim.Both),
                    textMotion = TextMotion.Static,
                ),
            )
        }
    }
}

@Composable
internal fun rememberOnboardingContext(): Context {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isDark = DuckDuckGoTheme.colors.isDark
    return remember(context, configuration, isDark) {
        val theme = if (isDark) R.style.Theme_DuckDuckGo_Dark_Onboarding else R.style.Theme_DuckDuckGo_Light_Onboarding
        val nightMode = if (isDark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        val themedConfiguration = Configuration(configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or nightMode
        }
        ContextThemeWrapper(context, theme).apply {
            applyOverrideConfiguration(themedConfiguration)
        }
    }
}

@Composable
private fun onboardingColors(): OnboardingColors {
    val themed = rememberOnboardingContext()
    return remember(themed) {
        OnboardingColors(
            surfaceTertiary = Color(themed.getColorFromAttr(R.attr.onboardingSurfaceTertiary)),
            accentAltPrimary = Color(themed.getColorFromAttr(R.attr.onboardingAccentAltPrimary)),
            accentPrimary = Color(themed.getColorFromAttr(R.attr.onboardingAccentPrimary)),
            textPrimary = Color(themed.getColorFromAttr(R.attr.onboardingTextPrimary)),
            iconsPrimary = Color(themed.getColorFromAttr(R.attr.onboardingIconsPrimary)),
            bubbleShadow = Color(ContextCompat.getColor(themed, R.color.onboardingBubbleShadowColor)),
        )
    }
}
