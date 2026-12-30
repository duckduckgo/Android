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

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.common.ui.compose.listitem.DaxSettingsListItem
import com.duckduckgo.common.ui.compose.theme.DuckDuckGoTheme
import com.duckduckgo.common.ui.compose.theme.OnboardingTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The onboarding theme gives its text styles an em line height at any font scale but 1, which cannot be turned into pixels. */
@RunWith(AndroidJUnit4::class)
class DaxSettingsListItemOnboardingThemeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun whenFontScaleIsNotDefaultInsideOnboardingThemeThenTextIsDisplayed() {
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(density = 3f, fontScale = 1.3f)) {
                DuckDuckGoTheme {
                    OnboardingTheme {
                        DaxSettingsListItem(primaryText = "Text")
                    }
                }
            }
        }

        composeRule.onNodeWithText("Text").assertIsDisplayed()
    }
}
