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

package com.duckduckgo.app.dev.settings.compose

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.app.dev.settings.compose.ComposeReferenceFragmentViewModel.ViewState
import com.duckduckgo.common.ui.compose.theme.DuckDuckGoTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@Config(sdk = [28], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ComposeReferenceFragmentContentTest {

    @get:Rule
    val compose = createComposeRule()

    private var incrementClickedCount = 0

    @Test
    fun whenShownThenCountFromViewStateShown() {
        compose.setContent { Content(viewState = ViewState(count = 7)) }

        compose.onNodeWithText("7").assertIsDisplayed()
    }

    @Test
    fun whenIncrementClickedThenIncrementRequested() {
        compose.setContent { Content(viewState = ViewState()) }

        compose.onNodeWithText("Increment").performClick()

        assertEquals(1, incrementClickedCount)
    }

    @Test
    fun whenRecreatedThenTypedNameKept() {
        val restorationTester = StateRestorationTester(compose)
        restorationTester.setContent { Content(viewState = ViewState()) }
        compose.onNodeWithText("Name").performTextReplacement("Kim")

        restorationTester.emulateSavedInstanceStateRestore()

        compose.onNodeWithText("Kim").assertExists()
    }

    @Composable
    private fun Content(viewState: ViewState) {
        DuckDuckGoTheme(isDarkTheme = false) {
            ComposeReferenceFragmentContent(
                viewState = viewState,
                onIncrementClicked = { incrementClickedCount++ },
            )
        }
    }
}
