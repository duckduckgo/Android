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

package com.duckduckgo.common.ui.compose.switch

import android.content.Context
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import org.robolectric.Robolectric
import com.duckduckgo.common.ui.view.DaxSwitch as XmlDaxSwitch

/**
 * Builds the XML [XmlDaxSwitch] and the Compose [DaxSwitch] in the same state and passes both to the test's `assertMatchesXml`.
 *
 * Not covered because Compose has no equivalent: the XML switch is a `CompoundButton`, so it can show a text label, and Compose [DaxSwitch]
 * has no label parameter. Thumb icons are not covered either, the design system draws none.
 */
internal class DaxSwitchParityChecker(
    private val assertMatchesXml: (
        name: String,
        width: Dp?,
        fontScale: Float?,
        xml: (Context) -> View,
        compose: @Composable () -> Unit,
    ) -> Unit,
) {

    fun check(case: String, checked: Boolean, enabled: Boolean = true, fontScale: Float? = null) = assertMatchesXml(
        "dax_switch_$case",
        null,
        fontScale,
        { ctx ->
            // The state is set before the first layout so the thumb starts at rest instead of animating.
            XmlDaxSwitch(ctx, Robolectric.buildAttributeSet().build()).apply {
                isChecked = checked
                isEnabled = enabled
                layoutParams = FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)
            }
        },
        { DaxSwitch(checked = checked, onCheckedChange = {}, enabled = enabled) },
    )
}
