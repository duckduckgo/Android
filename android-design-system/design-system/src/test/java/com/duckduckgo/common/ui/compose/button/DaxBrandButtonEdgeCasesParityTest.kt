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

import androidx.compose.ui.unit.dp
import com.duckduckgo.common.ui.parity.ComposeXmlParityTest
import com.duckduckgo.common.ui.view.button.DaxButtonBrand
import com.duckduckgo.mobile.android.R
import org.junit.Test
import org.robolectric.Robolectric

private const val LONG_TEXT = "A considerably longer button label that has to wrap"

/**
 * The brand button has its own insets, top padding and font padding, so its wrapped text layout is checked apart from the other variants.
 */
class DaxBrandButtonEdgeCasesParityTest(isDark: Boolean) : ComposeXmlParityTest(isDark) {

    @Test
    fun longTextSmall() = assertMatchesXml(
        name = "dax_brand_button_edge_long_small",
        width = 200.dp,
        xml = { DaxButtonBrand(it, null).apply { text = LONG_TEXT } },
        compose = { DaxBrandButton(text = LONG_TEXT, onClick = {}) },
    )

    @Test
    fun longTextLarge() = assertMatchesXml(
        name = "dax_brand_button_edge_long_large",
        width = 200.dp,
        xml = {
            val attrs = Robolectric.buildAttributeSet().addAttribute(R.attr.daxButtonSize, "large").build()
            DaxButtonBrand(it, attrs).apply { text = LONG_TEXT }
        },
        compose = { DaxBrandButton(text = LONG_TEXT, onClick = {}, size = DaxButtonSize.Large) },
    )
}
