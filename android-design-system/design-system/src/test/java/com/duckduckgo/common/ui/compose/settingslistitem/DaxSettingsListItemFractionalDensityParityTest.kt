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
import org.robolectric.annotation.Config

/** At 420dpi a dp is 2.625 px, so sizes, line heights and free space land on fractions of a pixel, which xxhdpi never shows. */
@Config(qualifiers = "+420dpi")
class DaxSettingsListItemFractionalDensityParityTest(isDark: Boolean) : ComposeXmlParityTest(isDark) {

    private val checker = DaxSettingsListItemParityChecker(::assertMatchesXml)

    @Test
    fun default() = checker.check(
        case = "density420_on",
        status = Status.On,
        leadingIcon = R.drawable.ic_globe_24,
    )

    @Test
    fun withPill() = checker.check(
        case = "density420_pill",
        status = Status.On,
        leadingIcon = R.drawable.ic_globe_24,
        pill = "Beta",
    )

    @Test
    fun fontScale13() = checker.check(
        case = "density420_off_edge_font13",
        status = Status.Off,
        leadingIcon = R.drawable.ic_globe_24,
        fontScale = 1.3f,
    )

    @Test
    fun withPillAndLongTextFontScale20() = checker.check(
        case = "density420_pill_edge_long_text_font20",
        status = Status.AlwaysOn,
        text = "A settings item with a label long enough to wrap onto more lines",
        leadingIcon = R.drawable.ic_globe_24,
        pill = "Beta",
        fontScale = 2.0f,
    )

    @Test
    @Config(qualifiers = "+440dpi")
    fun density440FontScale15() = checker.check(
        case = "density440_edge_font15",
        status = Status.On,
        text = "A settings item with a label long enough to wrap onto more lines",
        leadingIcon = R.drawable.ic_globe_24,
        fontScale = 1.5f,
    )
}
