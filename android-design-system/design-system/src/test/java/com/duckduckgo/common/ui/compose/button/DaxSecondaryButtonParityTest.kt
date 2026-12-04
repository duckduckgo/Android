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

import android.content.Context
import android.util.AttributeSet
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.duckduckgo.common.ui.view.button.DaxButton
import com.duckduckgo.common.ui.view.button.DaxButtonSecondary
import com.duckduckgo.mobile.android.R
import org.junit.Test
import org.robolectric.Robolectric

/**
 * Repeats the layout edge cases a border can change. The other layout cases are covered by the primary variant.
 */
class DaxSecondaryButtonParityTest(isDark: Boolean) : DaxButtonParityTest(isDark) {

    override val variantName = "secondary"

    override fun xmlButton(context: Context, attrs: AttributeSet?): DaxButton = DaxButtonSecondary(context, attrs)

    @Composable
    override fun ComposeButton(text: String, size: DaxButtonSize, modifier: Modifier, icon: Int?) = DaxSecondaryButton(
        text = text,
        onClick = {},
        modifier = modifier,
        size = size,
        leadingIconPainter = icon?.let { painterResource(it) },
    )

    @Test
    fun small() = assertMatchesXml(
        name = "dax_secondary_button_small",
        xml = { DaxButtonSecondary(it, null).apply { text = "Button" } },
        compose = { DaxSecondaryButton(text = "Button", onClick = {}) },
    )

    @Test
    fun large() = assertMatchesXml(
        name = "dax_secondary_button_large",
        xml = {
            val attrs = Robolectric.buildAttributeSet().addAttribute(R.attr.daxButtonSize, "large").build()
            DaxButtonSecondary(it, attrs).apply { text = "Button" }
        },
        compose = { DaxSecondaryButton(text = "Button", onClick = {}, size = DaxButtonSize.Large) },
    )

    @Test
    fun disabled() = assertMatchesXml(
        name = "dax_secondary_button_disabled",
        xml = {
            DaxButtonSecondary(it, null).apply {
                text = "Button"
                isEnabled = false
            }
        },
        compose = { DaxSecondaryButton(text = "Button", onClick = {}, enabled = false) },
    )

    @Test fun longTextSmall() = check("long_small", text = LONG_TEXT, width = BOUNDED_WIDTH)

    @Test fun shortTextSmall() = check("short_small", text = "OK")

    @Test fun iconSmall() = check("icon_small", icon = R.drawable.ic_add_16)

    @Test fun iconLarge() = check("icon_large", size = DaxButtonSize.Large, icon = R.drawable.ic_add_24)

    @Test fun iconLarge16() = check("icon_large_16", size = DaxButtonSize.Large, icon = R.drawable.ic_device_desktop_16)

    @Test fun fullWidthIconSmall() = check("fill_icon_small", icon = R.drawable.ic_add_16, width = 130.dp, fillWidth = true)

    @Test fun fullWidthIconLarge() = check(
        "fill_icon_large",
        size = DaxButtonSize.Large,
        icon = R.drawable.ic_add_24,
        width = 132.dp,
        fillWidth = true,
    )
}
