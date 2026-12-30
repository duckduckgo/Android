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

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.em
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.common.ui.compose.theme.DuckDuckGoTextStyle
import com.duckduckgo.common.ui.compose.theme.DuckDuckGoTheme
import com.duckduckgo.common.ui.compose.theme.LocalDuckDuckGoTypography
import com.duckduckgo.common.ui.compose.theme.asTextStyle
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A theme can give the title an em line height, which cannot be turned into pixels. */
@RunWith(AndroidJUnit4::class)
class DaxSectionHeaderEmLineHeightTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun whenThemeGivesTitleAnEmLineHeightThenTitleIsDisplayed() {
        composeRule.setContent {
            DuckDuckGoTheme {
                val typography = DuckDuckGoTheme.typography
                val h4 = DuckDuckGoTextStyle(typography.h4.asTextStyle.copy(lineHeight = 1.2.em))
                CompositionLocalProvider(LocalDuckDuckGoTypography provides typography.copy(h4 = h4)) {
                    DaxSectionHeader(title = "Text")
                }
            }
        }

        composeRule.onNodeWithText("Text").assertIsDisplayed()
    }
}
