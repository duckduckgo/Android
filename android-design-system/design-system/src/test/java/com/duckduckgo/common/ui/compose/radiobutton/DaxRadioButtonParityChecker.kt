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

import android.content.Context
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.robolectric.Robolectric
import com.duckduckgo.common.ui.view.button.RadioButton as XmlRadioButton

/**
 * Builds the XML [XmlRadioButton] and the Compose [DaxRadioButton] in the same state and passes both to the test's `assertMatchesXml`.
 *
 * Not covered because Compose has no equivalent: the XML radio button is a `CompoundButton`, so it can show a text label, and
 * [DaxRadioButton] has no label parameter. Without a label neither side draws text, so font scale is not covered either.
 */
internal class DaxRadioButtonParityChecker(
    private val assertMatchesXml: (
        name: String,
        width: Dp?,
        fontScale: Float?,
        xml: (Context) -> View,
        compose: @Composable () -> Unit,
    ) -> Unit,
) {

    fun check(case: String, selected: Boolean, enabled: Boolean = true) = assertMatchesXml(
        "dax_radio_button_$case",
        null,
        null,
        { ctx ->
            XmlRadioButton(ctx, Robolectric.buildAttributeSet().build()).apply {
                isChecked = selected
                isEnabled = enabled
                layoutParams = FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)
                jumpDrawablesToCurrentState()
            }
        },
        {
            Box(Modifier.padding(end = missingXmlWidth())) {
                DaxRadioButton(
                    selected = selected,
                    onClick = {},
                    modifier = Modifier.offset(x = XML_CIRCLE_SHIFT),
                    enabled = enabled,
                )
            }
        },
    )

    // The XML CompoundButton draws its 32dp button drawable at the left edge, so the circle starts 6dp in, and adds 12dp of padding on each
    // side for a label it does not have: 56x48dp. The Compose radio button centres the circle in a 48dp touch target. That label space is
    // not part of the Compose contract, so the capture moves the circle to the XML position and adds the missing width to compare 1:1.
    private companion object {
        val XML_CIRCLE_SHIFT = (-8).dp
        val XML_DRAWABLE_WIDTH = 32.dp
        val XML_LABEL_PADDING = 12.dp
        val COMPOSE_TOUCH_TARGET = 48.dp

        // The View rounds its drawable and each padding to whole pixels before adding them up.
        @Composable
        fun missingXmlWidth(): Dp = with(LocalDensity.current) {
            (XML_DRAWABLE_WIDTH.roundToPx() + 2 * XML_LABEL_PADDING.roundToPx() - COMPOSE_TOUCH_TARGET.roundToPx()).toDp()
        }
    }
}
