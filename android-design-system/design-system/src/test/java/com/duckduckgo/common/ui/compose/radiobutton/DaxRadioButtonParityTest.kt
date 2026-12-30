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

class DaxRadioButtonParityTest(isDark: Boolean) : ComposeXmlParityTest(isDark) {

    private val checker = DaxRadioButtonParityChecker(assertMatchesXml = ::assertMatchesXml)

    @Test
    fun unselected() = checker.check(case = "unselected", selected = false)

    @Test
    fun selected() = checker.check(case = "selected", selected = true)

    @Test
    fun unselectedDisabled() = checker.check(case = "unselected_disabled", selected = false, enabled = false)

    @Test
    fun selectedDisabled() = checker.check(case = "selected_disabled", selected = true, enabled = false)
}
