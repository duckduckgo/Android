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

import com.duckduckgo.common.ui.parity.ComposeXmlParityTest
import org.junit.Test
import org.robolectric.annotation.Config

/** At 420dpi the 20dp ring is 52.5 px wide, so its centre can land between pixels, which xxhdpi never shows. */
@Config(qualifiers = "+420dpi")
class DaxRadioButtonFractionalDensityParityTest(isDark: Boolean) : ComposeXmlParityTest(isDark) {

    private val checker = DaxRadioButtonParityChecker(assertMatchesXml = ::assertMatchesXml)

    @Test
    fun unselected() = checker.check(case = "density420_unselected", selected = false)

    @Test
    fun selected() = checker.check(case = "density420_selected", selected = true)
}
