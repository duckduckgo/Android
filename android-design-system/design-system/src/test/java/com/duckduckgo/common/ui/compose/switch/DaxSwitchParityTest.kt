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

package com.duckduckgo.common.ui.compose.switch

import com.duckduckgo.common.ui.parity.ComposeXmlParityTest
import org.junit.Test

class DaxSwitchParityTest(isDark: Boolean) : ComposeXmlParityTest(isDark) {

    private val checker = DaxSwitchParityChecker(::assertMatchesXml)

    @Test
    fun unchecked() = checker.check("unchecked", checked = false)

    @Test
    fun checked() = checker.check("checked", checked = true)

    @Test
    fun uncheckedDisabled() = checker.check("unchecked_disabled", checked = false, enabled = false)

    @Test
    fun checkedDisabled() = checker.check("checked_disabled", checked = true, enabled = false)

    @Test
    fun fontScale13() = checker.check("edge_font13", checked = true, fontScale = 1.3f)

    @Test
    fun fontScale20() = checker.check("edge_font20", checked = true, fontScale = 2.0f)
}
