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

package com.duckduckgo.common.ui.compose.listitem

import com.duckduckgo.common.ui.parity.ComposeXmlParityTest
import org.junit.Test
import org.robolectric.annotation.Config

/** At 420dpi and 440dpi the text size and line height are fractions of a pixel, which xxhdpi never shows. */
@Config(qualifiers = "+420dpi")
class DaxSectionHeaderFractionalDensityParityTest(isDark: Boolean) : ComposeXmlParityTest(isDark) {

    private val checker = DaxSectionHeaderParityChecker(::assertMatchesXml)

    @Test
    fun default() = checker.check(case = "density420", title = TITLE)

    @Test
    fun longText() = checker.check(case = "density420_edge_long_text", title = LONG_TITLE)

    @Test
    fun longTextFontScale20() = checker.check(
        case = "density420_edge_font20_long_text",
        title = LONG_TITLE,
        fontScale = 2.0f,
    )

    @Test
    @Config(qualifiers = "+440dpi")
    fun density440() = checker.check(case = "density440", title = TITLE)

    @Test
    @Config(qualifiers = "+440dpi")
    fun density440LongTextFontScale13() = checker.check(
        case = "density440_edge_font13_long_text",
        title = LONG_TITLE,
        fontScale = 1.3f,
    )

    private companion object {
        const val TITLE = "Section Header"
        const val LONG_TITLE = "A section header title long enough to wrap onto a second line on a narrow screen"
    }
}
