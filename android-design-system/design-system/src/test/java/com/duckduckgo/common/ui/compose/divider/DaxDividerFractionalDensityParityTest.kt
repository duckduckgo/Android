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

package com.duckduckgo.common.ui.compose.divider

import com.duckduckgo.common.ui.parity.ComposeXmlParityTest
import org.junit.Test
import org.robolectric.annotation.Config

/** At 420dpi the 1dp line is 2.625 px thick, which xxhdpi never shows. */
@Config(qualifiers = "+420dpi")
class DaxDividerFractionalDensityParityTest(isDark: Boolean) : ComposeXmlParityTest(isDark) {

    private val checker = DaxDividerParityChecker(::assertMatchesXml)

    @Test
    fun horizontal() = checker.checkHorizontal(case = "density420", fullWidth = true, defaultPadding = true)

    @Test
    fun horizontalPadded() = checker.checkHorizontal(case = "density420_padded", fullWidth = false, defaultPadding = true)

    @Test
    fun vertical() = checker.checkVertical(case = "density420", defaultPadding = false)

    @Test
    fun verticalPadded() = checker.checkVertical(case = "density420_padded", defaultPadding = true)
}
