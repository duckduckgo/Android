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

package com.duckduckgo.common.ui.compose.radiobutton

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.duckduckgo.common.ui.compose.theme.DuckDuckGoTheme
import com.duckduckgo.common.ui.compose.tools.PreviewBox
import kotlin.math.floor

/**
 * DuckDuckGo design system composable radio button component.
 *
 * Draws the same ring and dot as the View system radio button, with DuckDuckGo theme colors.
 *
 * @param selected whether the radio button is selected
 * @param onClick callback invoked when the radio button is clicked, or null to make the radio button non-interactive
 * @param modifier the [Modifier] to apply
 * @param enabled whether the radio button is enabled
 * @param interactionSource the [MutableInteractionSource] representing the stream of interactions for this radio button
 *
 * Asana Task: https://app.asana.com/1/137249556945/project/1202857801505092/task/1214777812685547?focus=true
 * Figma reference: https://www.figma.com/design/BOHDESHODUXK7wSRNBOHdu/%F0%9F%A4%96-Android-Components?node-id=892-1080&m=dev
 */
@Composable
fun DaxRadioButton(
    selected: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    interactionSource: MutableInteractionSource? = null,
) {
    val dimensions = DaxRadioButtonDefaults.Dimensions
    val color = DaxRadioButtonDefaults.colors.forState(selected = selected, enabled = enabled)
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val selection = if (onClick != null) {
        Modifier.selectable(
            selected = selected,
            onClick = onClick,
            enabled = enabled,
            role = Role.RadioButton,
            interactionSource = source,
            indication = ripple(bounded = false, radius = dimensions.rippleRadius),
        )
    } else {
        Modifier.semantics {
            role = Role.RadioButton
            this.selected = selected
        }
    }
    val toggle = rememberRadioToggle(selected)
    val touchTarget = if (onClick != null) Modifier.minimumInteractiveComponentSize() else Modifier
    Box(
        modifier = modifier
            .then(touchTarget)
            .then(selection)
            .padding(dimensions.padding)
            .drawRadioButton(
                dimensions = dimensions,
                color = color,
                frame = { toggle.value.frame() },
            ),
    )
}

private fun Modifier.drawRadioButton(
    dimensions: DaxRadioButtonDimensions,
    color: Color,
    frame: () -> RadioFrame,
): Modifier =
    this
        .size(dimensions.iconSize)
        .drawWithCache {
            // The View system centres the drawable on a whole pixel.
            val centre = floor(size.width / 2f)
            val pxPerDp = density
            onDrawBehind {
                withTransform({
                    translate(left = centre, top = centre)
                    scale(scaleX = pxPerDp, scaleY = pxPerDp, pivot = Offset.Zero)
                }) {
                    drawFrame(frame = frame(), color = color)
                }
            }
        }

private fun DrawScope.drawFrame(frame: RadioFrame, color: Color) {
    withTransform({ scale(scaleX = frame.ringScale, scaleY = frame.ringScale, pivot = Offset.Zero) }) {
        drawPath(
            path = RingPath,
            color = color,
            style = Stroke(width = frame.ringStrokeWidth),
        )
    }
    if (frame.dotScale <= 0f) return
    withTransform({ scale(scaleX = frame.dotScale, scaleY = frame.dotScale, pivot = Offset.Zero) }) {
        drawPath(path = DotPath, color = color)
    }
}

/** The animation into [selected], from 0 to 1 of its duration. */
private class RadioToggle(val selected: Boolean, initialProgress: Float) {
    private val transition = if (selected) TO_ON else TO_OFF
    private val progress = Animatable(initialProgress)

    suspend fun run() {
        if (progress.value < 1f) progress.animateTo(targetValue = 1f, animationSpec = tween(transition.durationMs, easing = LinearEasing))
    }

    fun frame(): RadioFrame = when {
        progress.value < 1f -> transition.frameAt(timeMs = progress.value * transition.durationMs)
        selected -> RestOn
        else -> RestOff
    }
}

/**
 * Starts a new [RadioToggle] on every change of [selected]. Like the View radio button, a change that interrupts a running animation plays
 * the opposite one from its start, where a Compose transition would carry on from the current value and end early.
 */
@Composable
private fun rememberRadioToggle(selected: Boolean): State<RadioToggle> {
    val toggle = remember { mutableStateOf(RadioToggle(selected = selected, initialProgress = 1f)) }
    LaunchedEffect(selected) {
        if (toggle.value.selected != selected) toggle.value = RadioToggle(selected = selected, initialProgress = 0f)
        toggle.value.run()
    }
    return toggle
}

/**
 * The View radio button's AppCompat vector paths (`btn_radio_on_mtrl` and `btn_radio_off_mtrl`), copied verbatim.
 * One path unit is 1dp, centred on the origin: the ring is a radius 9dp circle stroked 2dp wide, the dot a radius 5dp disc.
 */
private val RingPath: Path = PathParser().parsePathString(
    "M 0.0,-9.0 c 4.9705627482,0.0 9.0,4.0294372518 9.0,9.0 c 0.0,4.9705627482 -4.0294372518,9.0 -9.0,9.0 " +
        "c -4.9705627482,0.0 -9.0,-4.0294372518 -9.0,-9.0 c 0.0,-4.9705627482 4.0294372518,-9.0 9.0,-9.0 Z",
).toPath()

private val DotPath: Path = PathParser().parsePathString(
    "M 0.0,-5.0 c -2.7619934082,0.0 -5.0,2.2380065918 -5.0,5.0 c 0.0,2.7619934082 2.2380065918,5.0 5.0,5.0 " +
        "c 2.7619934082,0.0 5.0,-2.2380065918 5.0,-5.0 c 0.0,-2.7619934082 -2.2380065918,-5.0 -5.0,-5.0 Z",
).toPath()

private class RadioFrame(
    val ringScale: Float,
    val ringStrokeWidth: Float,
    val dotScale: Float,
)

private val RestOn = RadioFrame(
    ringScale = 1f,
    ringStrokeWidth = RING_STROKE_WIDTH,
    dotScale = 1f,
)

private val RestOff = RadioFrame(
    ringScale = 1f,
    ringStrokeWidth = RING_STROKE_WIDTH,
    dotScale = 0f,
)

private const val RING_STROKE_WIDTH = 2f

private class Segment(
    val durationMs: Int,
    val from: Float,
    val to: Float,
    val easing: Easing,
)

private class Track(private val segments: List<Segment>) {

    val durationMs: Int = segments.sumOf { it.durationMs }

    fun valueAt(timeMs: Float): Float {
        var segmentStartMs = 0f
        for (segment in segments) {
            val segmentEndMs = segmentStartMs + segment.durationMs
            if (timeMs < segmentEndMs) {
                val fraction = segment.easing.transform((timeMs - segmentStartMs) / segment.durationMs)
                return segment.from + (segment.to - segment.from) * fraction
            }
            segmentStartMs = segmentEndMs
        }
        return segments.last().to
    }
}

private class RadioTransition(
    private val ringScale: Track,
    private val ringStrokeWidth: Track,
    private val dotScale: Track,
) {

    val durationMs: Int = maxOf(ringScale.durationMs, ringStrokeWidth.durationMs, dotScale.durationMs)

    fun frameAt(timeMs: Float) = RadioFrame(
        ringScale = ringScale.valueAt(timeMs),
        ringStrokeWidth = ringStrokeWidth.valueAt(timeMs),
        dotScale = dotScale.valueAt(timeMs),
    )
}

// The AppCompat `btn_radio_to_on_mtrl_animation_interpolator_0` and `btn_radio_to_off_mtrl_animation_interpolator_0`: "M 0,0 c 0.4,0 0.4,1 1,1".
private val RadioEasing = CubicBezierEasing(
    a = 0.4f,
    b = 0f,
    c = 0.4f,
    d = 1f,
)

/**
 * The AppCompat `btn_radio_off_to_on_mtrl_animation` (498ms): the ring shrinks to half while its stroke thickens into a filled disc, then the
 * dot pops out at 1.5x and settles as the ring springs back to its rest size.
 */
private val TO_ON = RadioTransition(
    ringScale = Track(
        listOf(
            Segment(durationMs = 166, from = 1f, to = 0.5f, easing = FastOutSlowInEasing),
            Segment(durationMs = 16, from = 0.5f, to = 0.9f, easing = FastOutSlowInEasing),
            Segment(durationMs = 316, from = 0.9f, to = 1f, easing = FastOutSlowInEasing),
        ),
    ),
    ringStrokeWidth = Track(
        listOf(
            Segment(durationMs = 166, from = 2f, to = 18f, easing = RadioEasing),
            Segment(durationMs = 16, from = 18f, to = 2f, easing = FastOutSlowInEasing),
            Segment(durationMs = 316, from = 2f, to = 2f, easing = FastOutSlowInEasing),
        ),
    ),
    dotScale = Track(
        listOf(
            Segment(durationMs = 166, from = 0f, to = 0f, easing = FastOutSlowInEasing),
            Segment(durationMs = 16, from = 0f, to = 1.5f, easing = FastOutSlowInEasing),
            Segment(durationMs = 316, from = 1.5f, to = 1f, easing = FastOutSlowInEasing),
        ),
    ),
)

/**
 * The AppCompat `btn_radio_on_to_off_mtrl_animation` (499ms): the dot swells to 1.4x and vanishes as the ring collapses into a filled disc at
 * half size, which then thins back into the ring at its rest size.
 */
private val TO_OFF = RadioTransition(
    ringScale = Track(
        listOf(
            Segment(durationMs = 183, from = 1f, to = 0.9f, easing = FastOutSlowInEasing),
            Segment(durationMs = 16, from = 0.9f, to = 0.5f, easing = RadioEasing),
            Segment(durationMs = 300, from = 0.5f, to = 1f, easing = RadioEasing),
        ),
    ),
    ringStrokeWidth = Track(
        listOf(
            Segment(durationMs = 183, from = 2f, to = 2f, easing = FastOutSlowInEasing),
            Segment(durationMs = 16, from = 2f, to = 18f, easing = FastOutSlowInEasing),
            Segment(durationMs = 300, from = 18f, to = 2f, easing = FastOutSlowInEasing),
        ),
    ),
    dotScale = Track(
        listOf(
            Segment(durationMs = 183, from = 1f, to = 1.4f, easing = FastOutSlowInEasing),
            Segment(durationMs = 16, from = 1.4f, to = 0f, easing = FastOutSlowInEasing),
            Segment(durationMs = 300, from = 0f, to = 0f, easing = FastOutSlowInEasing),
        ),
    ),
)

/**
 * The size of the drawn ring, the padding around it and the radius of the unbounded ripple, as in the Material3 radio button this replaces.
 * A non-interactive radio button (null `onClick`) is 24dp, as callers such as `DaxRadioOptions` lay their rows out around it.
 */
internal data class DaxRadioButtonDimensions(
    val iconSize: Dp = 20.dp,
    val padding: Dp = 2.dp,
    val rippleRadius: Dp = 20.dp,
)

private object DaxRadioButtonDefaults {

    val Dimensions = DaxRadioButtonDimensions()

    val colors: DaxRadioButtonColors
        @Composable
        get() = DaxRadioButtonColors(
            accent = DuckDuckGoTheme.colors.brand.accentBlue,
            disabledUnselected = DuckDuckGoTheme.colors.backgrounds.containerDisabled,
        )
}

/**
 * Mirrors the XML `radio_button_tint` selector, which checks `state_checked` before `state_enabled`: a disabled selected radio button keeps
 * the accent colour and only a disabled unselected one uses [disabledUnselected].
 */
private data class DaxRadioButtonColors(
    val accent: Color,
    val disabledUnselected: Color,
) {
    fun forState(selected: Boolean, enabled: Boolean): Color {
        val keepsAccent = selected || enabled
        return if (keepsAccent) accent else disabledUnselected
    }
}

@PreviewLightDark
@Composable
private fun DaxRadioButtonAllStatesPreview() {
    PreviewBox {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DaxRadioButton(selected = false, onClick = {})
            DaxRadioButton(selected = true, onClick = {})
            DaxRadioButton(selected = false, onClick = {}, enabled = false)
            DaxRadioButton(selected = true, onClick = {}, enabled = false)
        }
    }
}
