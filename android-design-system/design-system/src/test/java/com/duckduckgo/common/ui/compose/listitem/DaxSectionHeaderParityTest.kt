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

class DaxSectionHeaderParityTest(isDark: Boolean) : ComposeXmlParityTest(isDark) {

    private val checker = DaxSectionHeaderParityChecker(::assertMatchesXml)

    @Test
    fun default() = checker.check(case = "default", title = TITLE)

    @Test
    fun overflowMenu() = checker.check(
        case = "overflow_menu",
        title = TITLE,
        showOverflowMenu = true,
    )

    @Test
    fun longText() = checker.check(case = "edge_long_text", title = LONG_TITLE)

    @Test
    fun longTextWithOverflowMenu() = checker.check(
        case = "edge_long_text_overflow_menu",
        title = LONG_TITLE,
        showOverflowMenu = true,
    )

    @Test
    fun fontScale13() = checker.check(
        case = "edge_font13",
        title = TITLE,
        fontScale = 1.3f,
    )

    @Test
    fun fontScale20() = checker.check(
        case = "edge_font20",
        title = TITLE,
        fontScale = 2.0f,
    )

    @Test
    fun fontScale20LongText() = checker.check(
        case = "edge_font20_long_text",
        title = LONG_TITLE,
        fontScale = 2.0f,
    )

    private companion object {
        const val TITLE = "Section Header"
        const val LONG_TITLE = "A section header title long enough to wrap onto a second line on a narrow screen"
    }
}
