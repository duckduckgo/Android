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

package com.duckduckgo.common.ui.compose.panel

import com.duckduckgo.common.ui.parity.ComposeXmlParityTest
import org.junit.Test
import org.robolectric.annotation.Config

/** At 420dpi and 440dpi the text size and line height are fractions of a pixel, which xxhdpi never shows. */
@Config(qualifiers = "+420dpi")
class DaxPanelFractionalDensityParityTest(isDark: Boolean) : ComposeXmlParityTest(isDark) {

    private val infoChecker = DaxPanelParityChecker(
        variantName = "dax_info_panel",
        assertMatchesXml = ::assertMatchesXml,
        xmlBackground = "@drawable/info_panel_tooltip_background",
        xmlIcon = "@drawable/ic_info_panel_info",
        composePanel = { body -> DaxInfoPanel(body = body) },
    )

    private val alertChecker = DaxPanelParityChecker(
        variantName = "dax_alert_panel",
        assertMatchesXml = ::assertMatchesXml,
        xmlBackground = "@drawable/info_panel_alert_background",
        xmlIcon = "@drawable/ic_exclamation_yellow_16",
        composePanel = { body -> DaxAlertPanel(body = body) },
    )

    @Test
    fun info() = infoChecker.check(
        case = "density420",
        text = SHORT_TEXT,
        maxDifferingPixelsRatio = ICON_EDGE_MAX_DIFFERING_PIXELS_RATIO,
    )

    @Test
    fun infoLongText() = infoChecker.check(case = "density420_edge_long_text", text = LONG_TEXT)

    @Test
    fun infoLink() = infoChecker.check(
        case = "density420_link",
        text = LINK_TEXT,
        link = LINK,
        maxDifferingPixelsRatio = ICON_EDGE_MAX_DIFFERING_PIXELS_RATIO,
    )

    @Test
    fun alertLongTextFontScale20() = alertChecker.check(
        case = "density420_edge_font20_long_text",
        text = LONG_TEXT,
        fontScale = 2.0f,
    )

    @Test
    @Config(qualifiers = "+440dpi")
    fun alertDensity440() = alertChecker.check(
        case = "density440",
        text = SHORT_TEXT,
        maxDifferingPixelsRatio = ICON_EDGE_MAX_DIFFERING_PIXELS_RATIO,
    )

    @Test
    @Config(qualifiers = "+440dpi")
    fun alertDensity440LongText() = alertChecker.check(
        case = "density440_edge_long_text",
        text = LONG_TEXT,
        maxDifferingPixelsRatio = ICON_EDGE_MAX_DIFFERING_PIXELS_RATIO,
    )

    @Test
    @Config(qualifiers = "+440dpi")
    fun infoDensity440LongTextFontScale13() = infoChecker.check(
        case = "density440_edge_font13_long_text",
        text = LONG_TEXT,
        fontScale = 1.3f,
    )
}
