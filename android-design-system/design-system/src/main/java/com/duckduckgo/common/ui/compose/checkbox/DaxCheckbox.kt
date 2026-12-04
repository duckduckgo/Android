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

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.toPath
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.Dp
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
    val progress = updateTransition(targetState = checked, label = "DaxCheckbox")
        .animateFloat(transitionSpec = { tween(durationMillis = TO_CHECKED_MS, easing = LinearEasing) }, label = "checked") { if (it) 1f else 0f }
    CompositionLocalProvider(
        LocalRippleConfiguration provides DaxCheckboxDefaults.rippleConfiguration(checked),
    ) {
        Box(
            modifier = modifier
                .minimumInteractiveComponentSize()
                .then(toggle)
                .drawCheckbox(dimensions, checked, boxColor) { progress.value },
        )
    }
}

private fun Modifier.drawCheckbox(
    dimensions: DaxCheckboxDimensions,
    checked: Boolean,
    color: Color,
    checkedFraction: () -> Float,
): Modifier =
    this
        .size(dimensions.boxSize)
        .drawWithCache {
            val centre = dimensions.boxSize.toPx() / 2f
            val pxPerDp = density
            onDrawBehind {
                val fraction = checkedFraction()
                val frame = when {
                    fraction >= 1f -> RestChecked
                    fraction <= 0f -> RestUnchecked
                    checked -> transitionFrame(toChecked = true, timeMs = fraction * TO_CHECKED_MS)
                    else -> transitionFrame(toChecked = false, timeMs = (1f - fraction) * TO_UNCHECKED_MS)
                }
                withTransform({
                    translate(centre, centre)
                    scale(pxPerDp, pxPerDp, pivot = Offset.Zero)
                    scale(frame.scale, frame.scale, pivot = Offset.Zero)
                }) {
                    drawPath(frame.path, color)
                }
            }
        }

private class CheckboxFrame(val scale: Float, val path: Path)

/**
 * The frame of the AppCompat `btn_checkbox_unchecked_to_checked_mtrl_animation` (500ms) or `btn_checkbox_checked_to_unchecked_mtrl_animation`
 * (499ms) at [timeMs]. The whole box dips to 0.9 and back. Going to checked, the box hole shrinks to a point, then the check grows from a point.
 * Going to unchecked, the check collapses to a point, then the box hole grows to a square. The two layers swap at their `fillAlpha` step.
 */
private fun transitionFrame(toChecked: Boolean, timeMs: Float): CheckboxFrame =
    if (toChecked) {
        val scale = if (timeMs < 200f) lerp(1f, DIP_SCALE, eased(timeMs / 200f)) else lerp(DIP_SCALE, 1f, eased((timeMs - 200f) / 300f))
        val nodes = when {
            timeMs < 199f -> lerp(UncheckedNodes, BoxHoleShrunkNodes, eased(timeMs / 166f))
            else -> lerp(CheckPointNodes, CheckedNodes, eased((timeMs - 200f) / 300f))
        }
        CheckboxFrame(scale, nodes.toPath())
    } else {
        val scale = if (timeMs < 166f) lerp(1f, DIP_SCALE, eased(timeMs / 166f)) else lerp(DIP_SCALE, 1f, eased((timeMs - 166f) / 333f))
        val nodes = when {
            timeMs < 166f -> lerp(CheckedNodes, CheckCollapsedNodes, eased(timeMs / 166f))
            else -> lerp(BoxHoleCircleNodes, UncheckedNodes, eased((timeMs - 166f) / 333f))
        }
        CheckboxFrame(scale, nodes.toPath())
    }

private const val TO_CHECKED_MS = 500
private const val TO_UNCHECKED_MS = 499
private const val DIP_SCALE = 0.9f

// The AppCompat animation interpolator: path "M 0,0 c 0.333,0 0,1 1,1".
private val CheckboxEasing = CubicBezierEasing(0.33333333f, 0f, 0f, 1f)

private fun eased(fraction: Float): Float = CheckboxEasing.transform(fraction.coerceIn(0f, 1f))

private fun lerp(from: Float, to: Float, fraction: Float): Float = from + (to - from) * fraction

private fun lerp(from: List<PathNode>, to: List<PathNode>, fraction: Float): List<PathNode> =
    from.zip(to) { a, b ->
        when {
            a is PathNode.MoveTo && b is PathNode.MoveTo -> PathNode.MoveTo(lerp(a.x, b.x, fraction), lerp(a.y, b.y, fraction))
            a is PathNode.RelativeLineTo && b is PathNode.RelativeLineTo ->
                PathNode.RelativeLineTo(lerp(a.dx, b.dx, fraction), lerp(a.dy, b.dy, fraction))
            a is PathNode.RelativeCurveTo && b is PathNode.RelativeCurveTo -> PathNode.RelativeCurveTo(
                lerp(a.dx1, b.dx1, fraction),
                lerp(a.dy1, b.dy1, fraction),
                lerp(a.dx2, b.dx2, fraction),
                lerp(a.dy2, b.dy2, fraction),
                lerp(a.dx3, b.dx3, fraction),
                lerp(a.dy3, b.dy3, fraction),
            )
            else -> b
        }
    }

/**
 * The View checkbox's AppCompat vector paths (`btn_checkbox_checked_mtrl` and `btn_checkbox_unchecked_mtrl`), copied verbatim.
 * One path unit is 1dp, centred on the origin, so the box spans -9dp to 9dp. The check mark is a hole in the checked box.
 */
private val CheckedPath: Path = PathParser().parsePathString(
    "M 7.0,-9.0 c 0.0,0.0 -14.0,0.0 -14.0,0.0 c -1.1044921875,0.0 -2.0,0.8955078125 -2.0,2.0 c 0.0,0.0 0.0,14.0 0.0,14.0 " +
        "c 0.0,1.1044921875 0.8955078125,2.0 2.0,2.0 c 0.0,0.0 14.0,0.0 14.0,0.0 c 1.1044921875,0.0 2.0,-0.8955078125 2.0,-2.0 " +
        "c 0.0,0.0 0.0,-14.0 0.0,-14.0 c 0.0,-1.1044921875 -0.8955078125,-2.0 -2.0,-2.0 c 0.0,0.0 0.0,0.0 0.0,0.0 Z " +
        "M -2.0,5.00001525879 c 0.0,0.0 -5.0,-5.00001525879 -5.0,-5.00001525879 " +
        "c 0.0,0.0 1.41409301758,-1.41409301758 1.41409301758,-1.41409301758 " +
        "c 0.0,0.0 3.58590698242,3.58601379395 3.58590698242,3.58601379395 " +
        "c 0.0,0.0 7.58590698242,-7.58601379395 7.58590698242,-7.58601379395 " +
        "c 0.0,0.0 1.41409301758,1.41409301758 1.41409301758,1.41409301758 " +
        "c 0.0,0.0 -9.0,9.00001525879 -9.0,9.00001525879 Z",
).toPath()

private val UncheckedPath: Path = PathParser().parsePathString(
    "M -7.0,-7.0 l 14.0,0.0 c 0.0,0.0 0.0,0.0 0.0,0.0 l 0.0,14.0 c 0.0,0.0 0.0,0.0 0.0,0.0 l -14.0,0.0 " +
        "c 0.0,0.0 0.0,0.0 0.0,0.0 l 0.0,-14.0 c 0.0,0.0 0.0,0.0 0.0,0.0 Z " +
        "M 7.0,-9.0 c 0.0,0.0 -14.0,0.0 -14.0,0.0 c -1.1044921875,0.0 -2.0,0.8955078125 -2.0,2.0 c 0.0,0.0 0.0,14.0 0.0,14.0 " +
        "c 0.0,1.1044921875 0.8955078125,2.0 2.0,2.0 c 0.0,0.0 14.0,0.0 14.0,0.0 c 1.1044921875,0.0 2.0,-0.8955078125 2.0,-2.0 " +
        "c 0.0,0.0 0.0,-14.0 0.0,-14.0 c 0.0,-1.1044921875 -0.8955078125,-2.0 -2.0,-2.0 c 0.0,0.0 0.0,0.0 0.0,0.0 Z",
).toPath()

private val RestChecked = CheckboxFrame(1f, CheckedPath)
private val RestUnchecked = CheckboxFrame(1f, UncheckedPath)

private const val OUTER_BOX =
    "M 7.0,-9.0 c 0.0,0.0 -14.0,0.0 -14.0,0.0 c -1.1044921875,0.0 -2.0,0.8955078125 -2.0,2.0 c 0.0,0.0 0.0,14.0 0.0,14.0 " +
        "c 0.0,1.1044921875 0.8955078125,2.0 2.0,2.0 c 0.0,0.0 14.0,0.0 14.0,0.0 c 1.1044921875,0.0 2.0,-0.8955078125 2.0,-2.0 " +
        "c 0.0,0.0 0.0,-14.0 0.0,-14.0 c 0.0,-1.1044921875 -0.8955078125,-2.0 -2.0,-2.0 c 0.0,0.0 0.0,0.0 0.0,0.0 Z"

private fun nodes(path: String): List<PathNode> = PathParser().parsePathString(path).toNodes()

private val CheckedNodes = nodes(
    "$OUTER_BOX M -2.0,5.00001525879 c 0.0,0.0 -5.0,-5.00001525879 -5.0,-5.00001525879 " +
        "c 0.0,0.0 1.41409301758,-1.41409301758 1.41409301758,-1.41409301758 " +
        "c 0.0,0.0 3.58590698242,3.58601379395 3.58590698242,3.58601379395 " +
        "c 0.0,0.0 7.58590698242,-7.58601379395 7.58590698242,-7.58601379395 " +
        "c 0.0,0.0 1.41409301758,1.41409301758 1.41409301758,1.41409301758 " +
        "c 0.0,0.0 -9.0,9.00001525879 -9.0,9.00001525879 Z",
)

private val UncheckedNodes = nodes(
    "M -7.0,-7.0 l 14.0,0.0 c 0.0,0.0 0.0,0.0 0.0,0.0 l 0.0,14.0 c 0.0,0.0 0.0,0.0 0.0,0.0 l -14.0,0.0 " +
        "c 0.0,0.0 0.0,0.0 0.0,0.0 l 0.0,-14.0 c 0.0,0.0 0.0,0.0 0.0,0.0 Z $OUTER_BOX",
)

// The check mark shrunk to a point, where the check grows from when going to checked.
private val CheckPointNodes = nodes(
    "$OUTER_BOX M -2.0,5.00001525879 c 0.0,0.0 -1.4234161377,-1.40159606934 -1.4234161377,-1.40159606934 " +
        "c 0.0,0.0 1.41409301758,-1.41409301758 1.41409301758,-1.41409301758 " +
        "c 0.0,0.0 0.00932312011719,-0.0124053955078 0.00932312011719,-0.0124053955078 " +
        "c 0.0,0.0 0.0234069824219,-0.0235137939453 0.0234069824219,-0.0235137939453 " +
        "c 0.0,0.0 1.41409301758,1.41409301758 1.41409301758,1.41409301758 " +
        "c 0.0,0.0 -1.4375,1.43751525879 -1.4375,1.43751525879 Z",
)

// The check mark collapsed to a point, where it ends when going to unchecked.
private val CheckCollapsedNodes = nodes(
    "$OUTER_BOX M 0.0,1.42500305176 c 0.0,0.0 -1.4234161377,-1.40159606934 -1.4234161377,-1.40159606934 " +
        "c 0.0,0.0 1.41409301758,-1.41409301758 1.41409301758,-1.41409301758 " +
        "c 0.0,0.0 0.00932312011719,-0.0124053955078 0.00932312011719,-0.0124053955078 " +
        "c 0.0,0.0 0.0234069824219,-0.0235137939453 0.0234069824219,-0.0235137939453 " +
        "c 0.0,0.0 1.41409301758,1.41409301758 1.41409301758,1.41409301758 " +
        "c 0.0,0.0 -1.4375,1.43751525879 -1.4375,1.43751525879 Z",
)

// A circle of radius 1dp in place of the square hole, which the box hole shrinks to or grows from.
private const val CIRCLE_HOLE =
    "M 0.0,-1.0 l 0.0,0.0 c 0.5522847498,0.0 1.0,0.4477152502 1.0,1.0 l 0.0,0.0 c 0.0,0.5522847498 -0.4477152502,1.0 -1.0,1.0 " +
        "l 0.0,0.0 c -0.5522847498,0.0 -1.0,-0.4477152502 -1.0,-1.0 l 0.0,0.0 c 0.0,-0.5522847498 0.4477152502,-1.0 1.0,-1.0 Z"

private val BoxHoleCircleNodes = nodes("$CIRCLE_HOLE $OUTER_BOX")

private val BoxHoleShrunkNodes = nodes(
    "M 0.0,-0.05 l 0.0,0.0 c 0.02761423749,0.0 0.05,0.02238576251 0.05,0.05 l 0.0,0.0 c 0.0,0.02761423749 -0.02238576251,0.05 -0.05,0.05 " +
        "l 0.0,0.0 c -0.02761423749,0.0 -0.05,-0.02238576251 -0.05,-0.05 l 0.0,0.0 c 0.0,-0.02761423749 0.02238576251,-0.05 0.05,-0.05 Z " +
        OUTER_BOX,
)

/**
 * The size of the drawn box and the radius of the unbounded ripple, as in the View system checkbox.
 */
internal data class DaxCheckboxDimensions(
    val boxSize: Dp = 18.dp,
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
