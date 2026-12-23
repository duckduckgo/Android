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
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import androidx.appcompat.content.res.AppCompatResources
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.duckduckgo.common.ui.parity.MAX_DIFFERING_PIXELS_RATIO
import com.duckduckgo.common.ui.parity.MAX_DISTANCE
import com.duckduckgo.common.ui.view.button.DaxButton
import com.duckduckgo.mobile.android.R
import org.robolectric.Robolectric

internal const val LONG_TEXT = "A considerably longer button label that has to wrap"
internal val BOUNDED_WIDTH = 200.dp
internal val FULL_WIDTH_ICON_SMALL_WIDTH = 120.dp

// Compose paints dither and View drawables don't, so a translucent disabled container differs by up to 0.0136 (3.5/255) on Linux CI.
internal const val DISABLED_MAX_DISTANCE = 0.02f

// The View and Compose rasterisers flatten the 16dp icon arcs differently: up to 0.16 on 0.052% of pixels on macOS, 0.068% on Linux CI.
internal const val ICON_ARCS_MAX_DIFFERING_PIXELS_RATIO = 0.001f

/**
 * The single implementation of the button layout edge cases, shared by every variant's parity test.
 * A test class builds one with its variant's two constructors and passes its own `assertMatchesXml`.
 *
 * Not covered because Compose has no equivalent: `maxLines`, `ellipsize` and `iconGravity`.
 */
internal class DaxButtonParityChecker(
    private val variantName: String,
    private val assertMatchesXml: (
        name: String,
        width: Dp?,
        fontScale: Float?,
        xml: (Context) -> View,
        compose: @Composable () -> Unit,
        maxDistance: Float,
        maxDifferingPixelsRatio: Float,
    ) -> Unit,
    private val xmlButton: (Context, AttributeSet?) -> DaxButton,
    private val composeButton: @Composable (text: String, size: DaxButtonSize, modifier: Modifier, icon: Int?, enabled: Boolean) -> Unit,
) {

    fun check(
        case: String,
        text: String = "Button",
        size: DaxButtonSize = DaxButtonSize.Small,
        icon: Int? = null,
        width: Dp? = null,
        fillWidth: Boolean = false,
        fontScale: Float? = null,
        enabled: Boolean = true,
        maxDistance: Float = MAX_DISTANCE,
        maxDifferingPixelsRatio: Float = MAX_DIFFERING_PIXELS_RATIO,
    ) = assertMatchesXml(
        "dax_${variantName}_button_$case",
        width,
        fontScale,
        { ctx ->
            val attrs = if (size == DaxButtonSize.Large) {
                Robolectric.buildAttributeSet().addAttribute(R.attr.daxButtonSize, "large").build()
            } else {
                null
            }
            xmlButton(ctx, attrs).apply {
                this.text = text
                isEnabled = enabled
                if (icon != null) this.icon = AppCompatResources.getDrawable(ctx, icon)
                layoutParams = FrameLayout.LayoutParams(if (fillWidth) MATCH_PARENT else WRAP_CONTENT, WRAP_CONTENT)
            }
        },
        {
            Box(Modifier.padding(vertical = missingXmlInset(size))) {
                composeButton(text, size, if (fillWidth) Modifier.fillMaxWidth() else Modifier, icon, enabled)
            }
        },
        maxDistance,
        maxDifferingPixelsRatio,
    )

    // The XML MaterialButton keeps a transparent touch-target margin around its pill that is not part of the Compose contract, so the
    // capture adds whatever the Compose button does not already have to compare the two images 1:1.
    private fun missingXmlInset(size: DaxButtonSize): Dp {
        val isBrand = variantName == "brand"
        val xmlInset = if (isBrand && size == DaxButtonSize.Small) 4.dp else 6.dp
        val composeInset = if (isBrand && size == DaxButtonSize.Small) 4.dp else 0.dp
        return xmlInset - composeInset
    }
}
