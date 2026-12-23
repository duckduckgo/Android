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
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.app.dev.settings.compose.ComposeReferenceLazyListViewModel.ViewState
import com.duckduckgo.common.ui.compose.theme.DuckDuckGoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@Config(sdk = [28], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ComposeReferenceLazyListScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val loadedViewState = ViewState(
        isLoading = false,
        items = List(ITEM_COUNT) { index -> "Item ${index + 1}" },
    )

    @Test
    fun whenLoadingThenNoItemsShown() {
        compose.setContent { Screen(viewState = ViewState()) }

        compose.onNodeWithText("Item 1").assertDoesNotExist()
    }

    @Test
    fun whenLoadedThenFirstItemShown() {
        compose.setContent { Screen(viewState = loadedViewState) }

        compose.onNodeWithText("Item 1").assertIsDisplayed()
    }

    @Test
    fun whenRecreatedThenScrollPositionKept() {
        val restorationTester = StateRestorationTester(compose)
        restorationTester.setContent { Screen(viewState = loadedViewState) }
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(SCROLLED_INDEX)

        restorationTester.emulateSavedInstanceStateRestore()

        compose.onNodeWithText("Item ${SCROLLED_INDEX + 1}").assertIsDisplayed()
        compose.onNodeWithText("Item 1").assertDoesNotExist()
    }

    @Composable
    private fun Screen(viewState: ViewState) {
        DuckDuckGoTheme(isDarkTheme = false) {
            ComposeReferenceLazyListScreen(
                viewState = viewState,
                onBackClicked = {},
            )
        }
    }

    private companion object {
        const val ITEM_COUNT = 60
        const val SCROLLED_INDEX = 40
    }
}
