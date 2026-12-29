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

class DaxHorizontalDividerPaddedParityTest(isDark: Boolean) : ComposeXmlParityTest(isDark) {

    private val checker = DaxDividerParityChecker(::assertMatchesXml)

    @Test
    fun defaultPadding() = checker.checkHorizontal(case = "padded_default", fullWidth = false, defaultPadding = true)

    @Test
    fun noDefaultPadding() = checker.checkHorizontal(case = "padded_no_padding", fullWidth = false, defaultPadding = false)
}
