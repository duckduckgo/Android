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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.withTransform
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
        .drawWithCache {
            val path = if (checked) CheckedPath else UncheckedPath
            val centre = dimensions.boxSize.toPx() / 2f
            val pxPerDp = density
            onDrawBehind {
                withTransform({
                    translate(centre, centre)
                    scale(pxPerDp, pxPerDp, pivot = Offset.Zero)
                }) {
                    drawPath(path, color)
                }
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
