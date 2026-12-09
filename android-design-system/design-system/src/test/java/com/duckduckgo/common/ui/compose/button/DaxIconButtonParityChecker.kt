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
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import com.duckduckgo.common.ui.view.button.IconButton
import com.duckduckgo.mobile.android.R
import kotlin.math.roundToInt

/**
 * The icon button parity cases, laid out like the button checker. A null `size` wraps the content on both sides, otherwise both sides are
 * exactly `size` square.
 */
internal class DaxIconButtonParityChecker(
    private val variantName: String,
    private val assertMatchesXml: (
        name: String,
        width: Dp?,
        fontScale: Float?,
        xml: (Context) -> View,
        compose: @Composable () -> Unit,
        maxDifferingPixelsRatio: Float?,
    ) -> Unit,
    private val xmlButton: (Context) -> IconButton,
    private val composeButton: @Composable (icon: Int, enabled: Boolean, modifier: Modifier) -> Unit,
) {

    fun check(
        case: String,
        icon: Int = R.drawable.ic_add_24,
        enabled: Boolean = true,
        size: Dp? = null,
        fontScale: Float? = null,
        maxDifferingPixelsRatio: Float? = null,
    ) = assertMatchesXml(
        "dax_${variantName}_button_$case",
        null,
        fontScale,
        { ctx ->
            xmlButton(ctx).apply {
                setImageResource(icon)
                isEnabled = enabled
                val sizePx = size?.let { (it.value * ctx.resources.displayMetrics.density).roundToInt() }
                layoutParams = FrameLayout.LayoutParams(sizePx ?: WRAP_CONTENT, sizePx ?: WRAP_CONTENT)
            }
        },
        { composeButton(icon, enabled, size?.let { Modifier.size(it) } ?: Modifier) },
        maxDifferingPixelsRatio,
    )
}
