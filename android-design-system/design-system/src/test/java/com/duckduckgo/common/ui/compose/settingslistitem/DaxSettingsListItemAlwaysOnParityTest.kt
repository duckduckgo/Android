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

package com.duckduckgo.common.ui.compose.settingslistitem

import com.duckduckgo.common.ui.compose.Status
import com.duckduckgo.common.ui.parity.ComposeXmlParityTest
import com.duckduckgo.mobile.android.R
import org.junit.Test

class DaxSettingsListItemAlwaysOnParityTest(isDark: Boolean) : ComposeXmlParityTest(isDark) {

    private val checker = DaxSettingsListItemParityChecker(::assertMatchesXml)

    @Test
    fun default() = checker.check(
        case = "always_on",
        status = Status.AlwaysOn,
        leadingIcon = R.drawable.ic_globe_24,
    )

    @Test
    fun withoutLeadingIcon() = checker.check(
        case = "always_on_no_icon",
        status = Status.AlwaysOn,
    )

    @Test
    fun longText() = checker.check(
        case = "always_on_edge_long_text",
        status = Status.AlwaysOn,
        text = "A settings item with a label long enough to wrap onto more lines",
        leadingIcon = R.drawable.ic_globe_24,
    )

    @Test
    fun longWord() = checker.check(
        case = "always_on_edge_long_word",
        status = Status.AlwaysOn,
        text = "Datenschutzeinstellungsübersichtsseite",
        leadingIcon = R.drawable.ic_globe_24,
    )

    @Test
    fun fontScale13() = checker.check(
        case = "always_on_edge_font13",
        status = Status.AlwaysOn,
        leadingIcon = R.drawable.ic_globe_24,
        fontScale = 1.3f,
    )

    @Test
    fun fontScale20() = checker.check(
        case = "always_on_edge_font20",
        status = Status.AlwaysOn,
        leadingIcon = R.drawable.ic_globe_24,
        fontScale = 2.0f,
    )

    @Test
    fun withPill() = checker.check(
        case = "always_on_pill",
        status = Status.AlwaysOn,
        leadingIcon = R.drawable.ic_globe_24,
        pill = "Beta",
    )

    @Test
    fun withPillAndLongText() = checker.check(
        case = "always_on_pill_edge_long_text",
        status = Status.AlwaysOn,
        text = "A settings item with a label long enough to wrap onto more lines",
        leadingIcon = R.drawable.ic_globe_24,
        pill = "Beta",
    )

    @Test
    fun withPillFontScale20() = checker.check(
        case = "always_on_pill_edge_font20",
        status = Status.AlwaysOn,
        leadingIcon = R.drawable.ic_globe_24,
        pill = "Beta",
        fontScale = 2.0f,
    )
}
