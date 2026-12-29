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

package com.duckduckgo.common.ui.compose.statusindicator

import com.duckduckgo.common.ui.compose.Status
import com.duckduckgo.common.ui.parity.ComposeXmlParityTest
import org.junit.Test
import org.robolectric.annotation.Config

/** At 440dpi and a 1.15 font scale the label is 38 px, which Compose reads back from sp as 37.999996 px. */
@Config(qualifiers = "+440dpi")
class DaxStatusIndicatorFractionalDensityParityTest(isDark: Boolean) : ComposeXmlParityTest(isDark) {

    private val checker = DaxStatusIndicatorParityChecker(::assertMatchesXml)

    @Test
    fun alwaysOnFontScale115() = checker.check(
        case = "density440_always_on_font115",
        status = Status.AlwaysOn,
        fontScale = 1.15f,
    )
}
