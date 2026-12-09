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

import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.duckduckgo.common.ui.parity.ComposeXmlParityTest
import com.duckduckgo.common.ui.view.button.IconButton
import com.duckduckgo.mobile.android.R
import org.junit.Test

class DaxIconButtonParityTest(isDark: Boolean) : ComposeXmlParityTest(isDark) {

    private val checker = DaxIconButtonParityChecker(
        variantName = "icon",
        assertMatchesXml = { name, width, fontScale, xml, compose, maxDifferingPixelsRatio ->
            if (maxDifferingPixelsRatio == null) {
                assertMatchesXml(name, width, fontScale, xml, compose)
            } else {
                assertMatchesXml(name, width, fontScale, xml, compose, maxDifferingPixelsRatio = maxDifferingPixelsRatio)
            }
        },
        xmlButton = { context -> IconButton(context) },
        composeButton = { icon, enabled, modifier ->
            DaxIconButton(
                onClick = {},
                iconPainter = painterResource(icon),
                contentDescription = null,
                enabled = enabled,
                modifier = modifier,
            )
        },
    )

    @Test
    fun enabled() = checker.check("enabled")

    // This drawable's fill is a colour selector with a disabled state. The three dots differ from XML by up to 6 levels on their anti-aliased
    // edges, 44 of 14400 pixels at most on macOS and 46 on Linux, because Compose and the View system rasterise the vector's circles
    // differently.
    @Test
    fun disabled() = checker.check("disabled", icon = R.drawable.ic_menu_vertical_24, enabled = false, maxDifferingPixelsRatio = 0.0033f)

    // Same edge residual as above, 47 of 14400 pixels at most on macOS and 49 on Linux.
    @Test
    fun enabledStateList() = checker.check("edge_state_list", icon = R.drawable.ic_menu_vertical_24, maxDifferingPixelsRatio = 0.0035f)

    @Test
    fun icon16() = checker.check("edge_icon_16", icon = R.drawable.ic_add_16)

    // The drawable the XML button falls back to. Light differs from XML by 1 to 2 levels on 844 pixels from alpha rounding, 23 of 12654 of
    // them past the comparison distance.
    @Test
    fun defaultIcon() = checker.check("edge_default_icon", icon = R.drawable.ic_union, maxDifferingPixelsRatio = 0.0019f)

    // The design-system showcase lays the button out at 48dp
    @Test
    fun fixedSize48() = checker.check("edge_fixed_48", size = 48.dp)

    @Test
    fun fontScale13() = checker.check("edge_font13", fontScale = 1.3f)

    @Test
    fun fontScale20() = checker.check("edge_font20", fontScale = 2.0f)
}
