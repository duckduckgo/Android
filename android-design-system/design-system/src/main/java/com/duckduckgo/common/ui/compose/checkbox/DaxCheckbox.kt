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

package com.duckduckgo.common.ui.compose.checkbox

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.RippleConfiguration
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.duckduckgo.common.ui.compose.theme.DuckDuckGoTheme
import com.duckduckgo.common.ui.compose.tools.PreviewBox

/**
 * DuckDuckGo design system composable checkbox component.
 *
 * Draws the same box and check mark as the View system checkbox, with DuckDuckGo theme colors.
 *
 * @param checked whether the checkbox is checked
 * @param onCheckedChange callback invoked when the checkbox is toggled, or null to make the checkbox non-interactive
 * @param modifier the [Modifier] to apply
 * @param enabled whether the checkbox is enabled
 * @param interactionSource the [MutableInteractionSource] representing the stream of interactions for this checkbox
 *
 * Asana Task: https://app.asana.com/1/137249556945/project/1202857801505092/task/1214927615452777?focus=true
 * Figma reference: https://www.figma.com/design/BOHDESHODUXK7wSRNBOHdu/%F0%9F%A4%96-Android-Components?node-id=951-1&m=dev
 */
@Composable
fun DaxCheckbox(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    interactionSource: MutableInteractionSource? = null,
) {
    val dimensions = DaxCheckboxDefaults.dimensions
    val colors = DaxCheckboxDefaults.colors
    val boxColor = when {
        checked -> colors.boxOn
        enabled -> colors.boxOff
        else -> colors.boxOffDisabled
    }
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val toggle = if (onCheckedChange != null) {
        Modifier.toggleable(
            value = checked,
            onValueChange = onCheckedChange,
            enabled = enabled,
            role = Role.Checkbox,
            interactionSource = source,
            indication = ripple(bounded = false, radius = dimensions.rippleRadius),
        )
    } else {
        Modifier.semantics {
            role = Role.Checkbox
            toggleableState = if (checked) ToggleableState.On else ToggleableState.Off
        }
    }
    CompositionLocalProvider(
        LocalRippleConfiguration provides DaxCheckboxDefaults.rippleConfiguration(checked),
    ) {
        Box(
            modifier = modifier
                .minimumInteractiveComponentSize()
                .then(toggle)
                .drawCheckbox(dimensions, checked, boxColor),
        )
    }
}

private fun Modifier.drawCheckbox(dimensions: DaxCheckboxDimensions, checked: Boolean, color: Color): Modifier =
    this
        .size(dimensions.boxSize)
        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
        .drawWithCache {
            val box = dimensions.boxSize.toPx()
            val radius = CornerRadius(dimensions.cornerRadius.toPx())
            val outline = Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, Size(box, box)), radius)) }
            val shape = if (checked) {
                outline
            } else {
                val border = dimensions.borderWidth.toPx()
                val inner = Path().apply { addRect(Rect(border, border, box - border, box - border)) }
                Path.combine(PathOperation.Difference, outline, inner)
            }
            val mark = Path().apply {
                moveTo(dimensions.markStart.x.toPx(), dimensions.markStart.y.toPx())
                lineTo(dimensions.markVertex.x.toPx(), dimensions.markVertex.y.toPx())
                lineTo(dimensions.markEnd.x.toPx(), dimensions.markEnd.y.toPx())
            }
            val markStroke = Stroke(width = dimensions.markStrokeWidth.toPx(), cap = StrokeCap.Butt, join = StrokeJoin.Miter)
            onDrawBehind {
                drawPath(shape, color)
                if (checked) drawPath(mark, Color.Black, style = markStroke, blendMode = BlendMode.Clear)
            }
        }

/**
 * The geometry of the View system checkbox, measured from its capture at 3x density, in dp. The check mark is a cut-out of the box.
 */
internal data class DaxCheckboxDimensions(
    val boxSize: Dp = 18.dp,
    val cornerRadius: Dp = 2.dp,
    val borderWidth: Dp = 2.dp,
    val markStart: DpOffset = DpOffset(2.7.dp, 8.28.dp),
    val markVertex: DpOffset = DpOffset(7.dp, 12.58.dp),
    val markEnd: DpOffset = DpOffset(15.3.dp, 4.28.dp),
    val markStrokeWidth: Dp = 1.93.dp,
    val rippleRadius: Dp = 20.dp,
)

private object DaxCheckboxDefaults {

    val dimensions = DaxCheckboxDimensions()

    val colors: DaxCheckboxColors
        @Composable
        get() = DaxCheckboxColors(
            boxOn = DuckDuckGoTheme.colors.system.checkboxOn,
            boxOff = DuckDuckGoTheme.colors.system.checkboxOff,
            boxOffDisabled = DuckDuckGoTheme.colors.backgrounds.containerDisabled,
        )

    @Composable
    fun rippleConfiguration(checked: Boolean): RippleConfiguration {
        val accentBlue = DuckDuckGoTheme.colors.brand.accentBlue
        return remember(checked, accentBlue) {
            if (checked) RippleConfiguration(color = accentBlue) else RippleConfiguration()
        }
    }
}

private data class DaxCheckboxColors(
    val boxOn: Color,
    val boxOff: Color,
    val boxOffDisabled: Color,
)

@PreviewLightDark
@Composable
private fun DaxCheckboxAllStatesPreview() {
    PreviewBox {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DaxCheckbox(checked = false, onCheckedChange = {})
            DaxCheckbox(checked = true, onCheckedChange = {})
            DaxCheckbox(checked = false, onCheckedChange = {}, enabled = false)
            DaxCheckbox(checked = true, onCheckedChange = {}, enabled = false)
        }
    }
}
