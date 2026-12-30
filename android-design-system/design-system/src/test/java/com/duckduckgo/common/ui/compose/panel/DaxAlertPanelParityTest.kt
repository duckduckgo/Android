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

class DaxAlertPanelParityTest(isDark: Boolean) : ComposeXmlParityTest(isDark) {

    private val checker = DaxPanelParityChecker(
        variantName = "dax_alert_panel",
        assertMatchesXml = ::assertMatchesXml,
        xmlBackground = "@drawable/info_panel_alert_background",
        xmlIcon = "@drawable/ic_exclamation_yellow_16",
        composePanel = { body -> DaxAlertPanel(body = body) },
    )

    @Test
    fun default() = checker.check(
        case = "default",
        text = SHORT_TEXT,
        maxDifferingPixelsRatio = ICON_EDGE_MAX_DIFFERING_PIXELS_RATIO,
    )

    @Test
    fun wrappedText() = checker.check(
        case = "edge_wrapped_text",
        text = WRAPPED_TEXT,
        maxDifferingPixelsRatio = ICON_EDGE_MAX_DIFFERING_PIXELS_RATIO,
    )

    @Test
    fun longText() = checker.check(case = "edge_long_text", text = LONG_TEXT)

    @Test
    fun link() = checker.check(
        case = "link",
        text = LINK_TEXT,
        link = LINK,
        maxDifferingPixelsRatio = ICON_EDGE_MAX_DIFFERING_PIXELS_RATIO,
    )

    @Test
    fun fontScale13() = checker.check(
        case = "edge_font13",
        text = WRAPPED_TEXT,
        fontScale = 1.3f,
        maxDifferingPixelsRatio = ICON_EDGE_MAX_DIFFERING_PIXELS_RATIO,
    )

    @Test
    fun fontScale20() = checker.check(
        case = "edge_font20",
        text = SHORT_TEXT,
        fontScale = 2.0f,
        maxDifferingPixelsRatio = ICON_EDGE_MAX_DIFFERING_PIXELS_RATIO,
    )

    @Test
    fun fontScale20LongText() = checker.check(
        case = "edge_font20_long_text",
        text = LONG_TEXT,
        fontScale = 2.0f,
    )
}
