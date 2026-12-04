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

import android.content.Context
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import com.google.android.material.checkbox.MaterialCheckBox
import org.robolectric.Robolectric

/**
 * The single implementation of the checkbox parity cases.
 *
 * The XML side is a [MaterialCheckBox] with `Widget.DuckDuckGo.CheckBox` set explicitly, as the layout `<CheckBox>` inflates.
 * [maxDistance] is set per case because the View checkbox is a bitmap and Compose draws vectors: the two anti-alias the rounded corners and
 * the check mark edges differently. Every other pixel is identical.
 * Not covered because [DaxCheckbox] has no counterpart: a label, wrapping text and a bounded width.
 */
internal class DaxCheckboxParityChecker(
    private val assertMatchesXml: (
        name: String,
        width: Dp?,
        fontScale: Float?,
        xml: (Context) -> View,
        compose: @Composable () -> Unit,
        maxDistance: Float,
    ) -> Unit,
) {

    fun check(
        case: String,
        checked: Boolean = false,
        enabled: Boolean = true,
        fontScale: Float? = null,
        maxDistance: Float,
    ) = assertMatchesXml(
        "dax_checkbox_$case",
        null,
        fontScale,
        { ctx ->
            val attrs = Robolectric.buildAttributeSet().setStyleAttribute("@style/Widget.DuckDuckGo.CheckBox").build()
            MaterialCheckBox(ctx, attrs).apply {
                isChecked = checked
                isEnabled = enabled
                layoutParams = FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)
                jumpDrawablesToCurrentState()
            }
        },
        { DaxCheckbox(checked = checked, onCheckedChange = {}, enabled = enabled) },
        maxDistance,
    )
}
