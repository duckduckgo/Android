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

@file:OptIn(ExperimentalMaterial3Api::class)

package com.duckduckgo.common.ui.compose.button

import androidx.annotation.DimenRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.RippleConfiguration
import androidx.compose.material3.Surface
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.duckduckgo.common.ui.compose.text.DaxText
import com.duckduckgo.common.ui.compose.theme.DuckDuckGoTextStyle
import com.duckduckgo.common.ui.compose.theme.DuckDuckGoTheme
import com.duckduckgo.common.ui.compose.theme.asTextStyle
import com.duckduckgo.common.ui.compose.tools.PreviewBox
import com.duckduckgo.mobile.android.R
import kotlin.math.roundToInt

/**
 * DuckDuckGo base button with custom content.
 *
 * This is *not* part of the design system and should *only* be used when creating a
 * *new* design system compliant button.
 *
 * See [DaxSecondaryButton] and [DaxGhostButton] for example usage.
 *
 * @param onClick Called when the button is clicked.
 * @param size The button size — [DaxButtonSize.Small] or [DaxButtonSize.Large].
 * @param colors The button color scheme, including content and container colors.
 * @param rippleConfiguration The ripple effect configuration for the button.
 * @param modifier Modifier for this button.
 * @param border Optional border stroke drawn around the button.
 * @param enabled Whether the button is enabled for interaction.
 * @param content The content displayed inside the button.
 */
@Composable
internal fun DaxButton(
    onClick: () -> Unit,
    size: DaxButtonSize,
    colors: DaxButtonColors,
    rippleConfiguration: RippleConfiguration,
    modifier: Modifier = Modifier,
    border: BorderStroke? = null,
    enabled: Boolean = true,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    dimensions: DaxButtonDimensions = DaxButtonDefaults.dimensions(size),
    horizontalArrangement: Arrangement.Horizontal = Arrangement.Center,
    content: @Composable RowScope.() -> Unit,
) {
    CompositionLocalProvider(
        LocalRippleConfiguration provides null,
        // The vertical insets already provide the touch target, so Material must not pad the surface up to 48dp.
        LocalMinimumInteractiveComponentSize provides Dp.Unspecified,
    ) {
        Surface(
            onClick = onClick,
            modifier = modifier
                .padding(vertical = dimensions.verticalInset)
                .heightIn(min = dimensions.surfaceHeight)
                .semantics { role = Role.Button },
            enabled = enabled,
            shape = DuckDuckGoTheme.shapes.medium,
            color = if (enabled) colors.containerColor else colors.disabledContainerColor,
            contentColor = if (enabled) colors.contentColor else colors.disabledContentColor,
            border = border,
            interactionSource = interactionSource,
        ) {
            Box(
                modifier = Modifier.defaultMinSize(minWidth = MinButtonWidth),
                contentAlignment = Alignment.Center,
                propagateMinConstraints = true,
            ) {
                DaxRippleLayer(interactionSource, rippleConfiguration, Modifier.matchParentSize())
                Row(
                    modifier = Modifier.padding(dimensions.contentPadding),
                    horizontalArrangement = horizontalArrangement,
                    verticalAlignment = FloorCenterVertically,
                    content = content,
                )
            }
        }
    }
}

/**
 * DuckDuckGo base button with text and optional leading icon.
 *
 * This is *not* part of the design system and should *only* be used when creating a
 * *new* design system compliant button.
 *
 * @param text The button label.
 * @param onClick Called when the button is clicked.
 * @param size The button size — [DaxButtonSize.Small] or [DaxButtonSize.Large].
 * @param colors The button color scheme, including content and container colors.
 * @param rippleConfiguration The ripple effect configuration for the button.
 * @param modifier Modifier for this button.
 * @param leadingIconPainter Optional icon [Painter] displayed before the button text.
 *   When non-null, renders the icon at the painter's intrinsic size, whatever the button size,
 *   tinted with the button's content color.
 *   Pass `null` (default) for a text-only button.
 * @param border Optional border stroke drawn around the button.
 * @param enabled Whether the button is enabled for interaction.
 */
@Composable
internal fun DaxButton(
    text: String,
    onClick: () -> Unit,
    colors: DaxButtonColors,
    rippleConfiguration: RippleConfiguration,
    modifier: Modifier = Modifier,
    size: DaxButtonSize = DaxButtonSize.Small,
    leadingIconPainter: Painter? = null,
    border: BorderStroke? = null,
    enabled: Boolean = true,
    dimensions: DaxButtonDimensions = DaxButtonDefaults.dimensions(size),
    includeFontPadding: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val contentColor = when {
        !enabled -> colors.disabledContentColor
        isPressed -> colors.pressedContentColor
        else -> colors.contentColor
    }

    DaxButton(
        onClick = onClick,
        size = size,
        colors = colors,
        rippleConfiguration = rippleConfiguration,
        modifier = modifier,
        border = border,
        enabled = enabled,
        interactionSource = interactionSource,
        dimensions = dimensions,
        horizontalArrangement = if (leadingIconPainter != null) LeadingIconArrangement else Arrangement.Center,
    ) {
        if (leadingIconPainter != null) {
            DaxButtonIcon(
                painter = leadingIconPainter,
                tint = contentColor,
            )
            Spacer(modifier = Modifier.width(dimensionResource(R.dimen.keyline_2)))
        }
        DaxButtonText(
            text = text,
            color = contentColor,
            includeFontPadding = includeFontPadding,
        )
    }
}

/**
 * Centres like the View system, which drops the half pixel of an odd free space, where `Alignment.CenterVertically` rounds it up. The
 * label of the XML buttons therefore sits a pixel higher whenever its line does not leave an even number of pixels around it.
 */
private val FloorCenterVertically = object : Alignment.Vertical {
    override fun align(size: Int, space: Int): Int = (space - size) shr 1
}

/**
 * Mirrors the XML `iconGravity=start`: the icon stays at the start edge and the text is centred in what is left of the button. The children
 * are the icon, the spacer after it and the text. A button as wide as its content lays out the same as a centred row. An odd free space
 * is rounded up, since the View system draws the text at the half pixel and the pixel grid snaps it forward.
 */
private val LeadingIconArrangement = object : Arrangement.Horizontal {
    override fun Density.arrange(totalSize: Int, sizes: IntArray, layoutDirection: LayoutDirection, outPositions: IntArray) {
        val textStart = sizes[0] + sizes[1]
        outPositions[0] = 0
        outPositions[1] = sizes[0]
        outPositions[2] = textStart + ((totalSize - textStart - sizes[2] + 1) shr 1)
    }
}

@Composable
private fun DaxButtonText(
    text: String,
    color: Color,
    includeFontPadding: Boolean,
    modifier: Modifier = Modifier,
) {
    val style = DuckDuckGoTheme.typography.button.asXmlButtonTextStyle(includeFontPadding)
    // The XML textSize is read as a whole number of pixels, which Compose does not do for sp values.
    val fontSize = with(LocalDensity.current) { style.asTextStyle.fontSize.toPx().roundToInt().toSp() }
    DaxText(
        text = text,
        style = DuckDuckGoTextStyle(style.asTextStyle.copy(fontSize = fontSize)),
        color = color,
        textAlign = TextAlign.Center,
        modifier = modifier,
    )
}

/**
 * The XML buttons ignore the `lineHeight` and `lineSpacingExtra` of their text appearance and keep the font padding, so their lines use the
 * font's natural height. The shared button token keeps its 20sp line height for other consumers. The rebrand XML buttons turn the font padding
 * off, so the brand button does the same.
 */
@Suppress("DEPRECATION")
private fun DuckDuckGoTextStyle.asXmlButtonTextStyle(includeFontPadding: Boolean) = DuckDuckGoTextStyle(
    asTextStyle.copy(
        lineHeight = TextUnit.Unspecified,
        platformStyle = PlatformTextStyle(includeFontPadding = includeFontPadding),
    ),
)

@Composable
private fun DaxButtonIcon(
    painter: Painter,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Icon(
        painter = painter,
        contentDescription = null,
        modifier = modifier,
        tint = tint,
    )
}

@Immutable
internal data class DaxButtonColors(
    val containerColor: Color,
    val contentColor: Color,
    val disabledContainerColor: Color,
    val disabledContentColor: Color,
    val pressedContentColor: Color = contentColor,
)

enum class DaxButtonSize {
    Small,
    Large,
}

/**
 * The XML buttons are 88dp wide at minimum, a size the AppCompat `Button` imposes.
 */
private val MinButtonWidth = 88.dp

/**
 * Sizes of a button. [surfaceHeight] is the drawn height and [verticalInset] the transparent space above and below it, which mirrors the
 * `MaterialButton` `insetTop` and `insetBottom` of the XML buttons. The laid out height is `surfaceHeight + 2 * verticalInset`.
 */
@Immutable
internal data class DaxButtonDimensions(
    val surfaceHeight: Dp,
    val verticalInset: Dp,
    val contentPadding: PaddingValues,
)

internal object DaxButtonDefaults {

    @Composable
    fun dimensions(size: DaxButtonSize): DaxButtonDimensions = when (size) {
        DaxButtonSize.Small -> dimensions(
            surfaceHeight = 36.dp,
            verticalInset = 6.dp,
            topPaddingRes = R.dimen.buttonSmallTopPadding,
            sidePaddingRes = R.dimen.buttonSmallSidePadding,
        )
        DaxButtonSize.Large -> dimensions(
            surfaceHeight = 48.dp,
            verticalInset = 6.dp,
            topPaddingRes = R.dimen.buttonLargeTopPadding,
            sidePaddingRes = R.dimen.buttonLargeSidePadding,
        )
    }

    @Composable
    fun dimensions(
        surfaceHeight: Dp,
        verticalInset: Dp,
        @DimenRes topPaddingRes: Int,
        @DimenRes sidePaddingRes: Int,
    ): DaxButtonDimensions {
        val topPadding = dimensionResource(topPaddingRes)
        val sidePadding = dimensionResource(sidePaddingRes)
        // The XML padding is measured from the edge of the inset, so only what lies beyond the inset is left to the content.
        val verticalPadding = (topPadding - verticalInset).coerceAtLeast(0.dp)
        return remember(surfaceHeight, verticalInset, sidePadding, verticalPadding) {
            DaxButtonDimensions(
                surfaceHeight = surfaceHeight,
                verticalInset = verticalInset,
                contentPadding = PaddingValues(horizontal = sidePadding, vertical = verticalPadding),
            )
        }
    }
}

internal class DaxButtonStateParameterProvider : PreviewParameterProvider<Boolean> {
    override val values = sequenceOf(
        true,
        false,
    )
}

@Composable
@Preview
private fun DaxButtonSmallPreview() {
    PreviewBox {
        DaxButton(
            text = "Dax Button Small",
            size = DaxButtonSize.Small,
            onClick = {},
            colors = previewButtonColors(),
            rippleConfiguration = RippleConfiguration(),
        )
    }
}

@Composable
@Preview
private fun DaxButtonLargePreview() {
    PreviewBox {
        DaxButton(
            text = "Dax Button Large",
            size = DaxButtonSize.Large,
            onClick = {},
            colors = previewButtonColors(),
            rippleConfiguration = RippleConfiguration(),
        )
    }
}

@Preview
@Composable
private fun DaxButtonWithIconSmallPreview() {
    PreviewBox {
        DaxButton(
            text = "Dax Button Small",
            size = DaxButtonSize.Small,
            onClick = {},
            colors = previewButtonColors(),
            rippleConfiguration = RippleConfiguration(),
            leadingIconPainter = painterResource(R.drawable.ic_add_24_solid_color),
        )
    }
}

@Preview
@Composable
private fun DaxButtonWithIconLargePreview() {
    PreviewBox {
        DaxButton(
            text = "Dax Button Large",
            size = DaxButtonSize.Large,
            onClick = {},
            colors = previewButtonColors(),
            rippleConfiguration = RippleConfiguration(),
            leadingIconPainter = painterResource(R.drawable.ic_add_24_solid_color),
        )
    }
}

@Composable
private fun previewButtonColors(): DaxButtonColors = DaxButtonColors(
    containerColor = Color.Blue,
    contentColor = Color.White,
    disabledContainerColor = Color.LightGray,
    disabledContentColor = Color.DarkGray,
)

/**
 * Compose forces the ripple alpha to a fixed value and discards the color's own alpha, whereas the XML
 * `rippleColor` selectors honour it. Moving the alpha into [RippleAlpha] keeps both rendering the same.
 */
internal fun daxRippleConfiguration(color: Color): RippleConfiguration = RippleConfiguration(
    color = color.copy(alpha = 1f),
    rippleAlpha = RippleAlpha(
        draggedAlpha = color.alpha,
        focusedAlpha = color.alpha,
        hoveredAlpha = color.alpha,
        pressedAlpha = color.alpha,
    ),
)

/**
 * Material draws its ripple above the content, whereas the XML buttons draw it in the background. The Material ripple is
 * disabled by the caller and this layer is placed behind the content instead.
 */
@Composable
internal fun DaxRippleLayer(
    interactionSource: MutableInteractionSource,
    rippleConfiguration: RippleConfiguration,
    modifier: Modifier = Modifier,
) {
    CompositionLocalProvider(LocalRippleConfiguration provides rippleConfiguration) {
        Box(modifier.indication(interactionSource, ripple()))
    }
}
