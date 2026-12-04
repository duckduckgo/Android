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

package com.duckduckgo.common.ui.compose.button

import android.content.Context
import android.util.AttributeSet
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import androidx.appcompat.content.res.AppCompatResources
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.duckduckgo.common.ui.parity.ComposeXmlParityTest
import com.duckduckgo.common.ui.view.button.DaxButton
import com.duckduckgo.mobile.android.R
import org.robolectric.Robolectric

internal const val LONG_TEXT = "A considerably longer button label that has to wrap"
internal val BOUNDED_WIDTH = 200.dp

/**
 * Builds both sides of an edge case from the same text, size, leading icon and width, so a variant only supplies its two constructors.
 */
abstract class DaxButtonParityTest(isDark: Boolean) : ComposeXmlParityTest(isDark) {

    protected abstract val variantName: String

    protected abstract fun xmlButton(context: Context, attrs: AttributeSet?): DaxButton

    @Composable
    protected abstract fun ComposeButton(text: String, size: DaxButtonSize, modifier: Modifier, icon: Int?)

    protected fun check(
        case: String,
        text: String = "Button",
        size: DaxButtonSize = DaxButtonSize.Small,
        icon: Int? = null,
        width: Dp? = null,
        fillWidth: Boolean = false,
        fontScale: Float? = null,
    ) = assertMatchesXml(
        name = "dax_${variantName}_button_edge_$case",
        width = width,
        fontScale = fontScale,
        xml = { ctx ->
            val attrs = if (size == DaxButtonSize.Large) {
                Robolectric.buildAttributeSet().addAttribute(R.attr.daxButtonSize, "large").build()
            } else {
                null
            }
            xmlButton(ctx, attrs).apply {
                this.text = text
                if (icon != null) this.icon = AppCompatResources.getDrawable(ctx, icon)
                layoutParams = FrameLayout.LayoutParams(if (fillWidth) MATCH_PARENT else WRAP_CONTENT, WRAP_CONTENT)
            }
        },
        compose = { ComposeButton(text, size, if (fillWidth) Modifier.fillMaxWidth() else Modifier, icon) },
    )
}
