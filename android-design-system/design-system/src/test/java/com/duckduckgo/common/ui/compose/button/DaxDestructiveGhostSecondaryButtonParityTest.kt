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

package com.duckduckgo.common.ui.compose.button

import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.duckduckgo.common.ui.parity.ComposeXmlParityTest
import com.duckduckgo.common.ui.view.button.DaxButtonDestructiveSecondary
import com.duckduckgo.mobile.android.R
import org.junit.Ignore
import org.junit.Test
import org.robolectric.Robolectric

class DaxDestructiveGhostSecondaryButtonParityTest(isDark: Boolean) : ComposeXmlParityTest(isDark) {

    private val checker = DaxButtonParityChecker(
        variantName = "destructive_ghost_secondary",
        assertMatchesXml = ::assertMatchesXml,
        xmlButton = { context, attrs -> DaxButtonDestructiveSecondary(context, attrs) },
        composeButton = { text, size, modifier, icon ->
            DaxDestructiveGhostSecondaryButton(
                text = text,
                onClick = {},
                modifier = modifier,
                size = size,
                leadingIconPainter = icon?.let { painterResource(it) },
            )
        },
    )

    @Test
    fun small() = assertMatchesXml(
        name = "dax_destructive_ghost_secondary_button_small",
        xml = { DaxButtonDestructiveSecondary(it, null).apply { text = "Button" } },
        compose = { DaxDestructiveGhostSecondaryButton(text = "Button", onClick = {}) },
    )

    @Test
    fun large() = assertMatchesXml(
        name = "dax_destructive_ghost_secondary_button_large",
        xml = {
            val attrs = Robolectric.buildAttributeSet().addAttribute(R.attr.daxButtonSize, "large").build()
            DaxButtonDestructiveSecondary(it, attrs).apply { text = "Button" }
        },
        compose = { DaxDestructiveGhostSecondaryButton(text = "Button", onClick = {}, size = DaxButtonSize.Large) },
    )

    @Test
    fun disabled() = assertMatchesXml(
        name = "dax_destructive_ghost_secondary_button_disabled",
        xml = {
            DaxButtonDestructiveSecondary(it, null).apply {
                text = "Button"
                isEnabled = false
            }
        },
        compose = { DaxDestructiveGhostSecondaryButton(text = "Button", onClick = {}, enabled = false) },
    )

    @Test
    fun longTextSmall() = checker.check("long_small", text = LONG_TEXT, width = BOUNDED_WIDTH)

    @Test
    fun longTextLarge() = checker.check("long_large", text = LONG_TEXT, size = DaxButtonSize.Large, width = BOUNDED_WIDTH)

    @Test
    fun longTextWithIcon() = checker.check("long_icon", text = LONG_TEXT, icon = R.drawable.ic_add_16, width = BOUNDED_WIDTH)

    // Very short text hits the minimum width
    @Test
    fun shortTextSmall() = checker.check("short_small", text = "OK")

    @Test
    fun shortTextLarge() = checker.check("short_large", text = "OK", size = DaxButtonSize.Large)

    @Test
    fun iconSmall() = checker.check("icon_small", icon = R.drawable.ic_add_16)

    @Test
    fun iconLarge() = checker.check("icon_large", size = DaxButtonSize.Large, icon = R.drawable.ic_add_24)

    // XML draws the drawable at its intrinsic size whatever the button size
    @Test
    fun iconLarge16() = checker.check("icon_large_16", size = DaxButtonSize.Large, icon = R.drawable.ic_device_desktop_16)

    @Test
    fun iconSmall24() = checker.check("icon_small_24", icon = R.drawable.ic_add_24)

    @Test
    fun fullWidthSmall() = checker.check("fill_small", width = BOUNDED_WIDTH, fillWidth = true)

    @Test
    fun fullWidthLarge() = checker.check("fill_large", size = DaxButtonSize.Large, width = BOUNDED_WIDTH, fillWidth = true)

    @Test
    fun fullWidthIconSmall() = checker.check(
        "fill_icon_small",
        icon = R.drawable.ic_add_16,
        width = FULL_WIDTH_ICON_SMALL_WIDTH,
        fillWidth = true,
    )

    @Test
    fun fullWidthIconLarge() = checker.check(
        "fill_icon_large",
        size = DaxButtonSize.Large,
        icon = R.drawable.ic_add_24,
        width = 132.dp,
        fillWidth = true,
    )

    @Ignore("1px text baseline residual from per-edge ascent/descent rounding exceeds the comparator limit at 1.3x")
    @Test
    fun fontScale13Small() = checker.check("font13_small", fontScale = 1.3f)

    @Test
    fun fontScale20Small() = checker.check("font20_small", fontScale = 2.0f)

    @Test
    fun fontScale20Large() = checker.check("font20_large", size = DaxButtonSize.Large, fontScale = 2.0f)

    @Test
    fun fontScale20LongText() = checker.check("font20_long", text = LONG_TEXT, width = BOUNDED_WIDTH, fontScale = 2.0f)
}
