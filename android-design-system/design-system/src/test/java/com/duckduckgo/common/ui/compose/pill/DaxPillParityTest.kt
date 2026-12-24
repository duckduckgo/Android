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

package com.duckduckgo.common.ui.compose.pill

import com.duckduckgo.common.ui.parity.ComposeXmlParityTest
import org.junit.Test

class DaxPillParityTest(isDark: Boolean) : ComposeXmlParityTest(isDark) {

    private val checker = DaxPillParityChecker(::assertMatchesXml)

    @Test
    fun new() = checker.check(case = "new", text = NEW)

    @Test
    fun beta() = checker.check(case = "beta", text = BETA)

    @Test
    fun longText() = checker.check(case = "edge_long_text", text = LONG_TEXT)

    @Test
    fun fontScale13() = checker.check(
        case = "edge_font13",
        text = NEW,
        fontScale = 1.3f,
    )

    @Test
    fun fontScale20() = checker.check(
        case = "edge_font20",
        text = NEW,
        fontScale = 2.0f,
    )

    @Test
    fun fontScale20Beta() = checker.check(
        case = "edge_font20_beta",
        text = BETA,
        fontScale = 2.0f,
    )

    private companion object {
        const val NEW = "New"
        const val BETA = "Beta"
        const val LONG_TEXT = "Recommended for you"
    }
}
