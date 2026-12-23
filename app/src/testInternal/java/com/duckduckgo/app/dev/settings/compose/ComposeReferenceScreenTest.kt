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
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.app.dev.settings.compose.ComposeReferenceViewModel.UserMessage
import com.duckduckgo.app.dev.settings.compose.ComposeReferenceViewModel.ViewState
import com.duckduckgo.common.ui.compose.theme.DuckDuckGoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@Config(sdk = [28], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ComposeReferenceScreenTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val savedNames = mutableListOf<String>()
    private var backWithUnsavedNameCount = 0
    private var detailsClickedCount = 0
    private var discardConfirmedCount = 0
    private var discardDismissedCount = 0
    private var userMessageShownCount = 0

    private val loadedViewState = ViewState(
        isLoading = false,
        showSavedNames = true,
        savedNames = listOf("Dax", "Duck"),
    )

    @Test
    fun whenLoadingThenInputNotShown() {
        show(viewState = ViewState())

        compose.onNodeWithText("Save").assertDoesNotExist()
    }

    @Test
    fun whenSavedNamesToggleOffThenSavedNamesNotShown() {
        show(viewState = loadedViewState.copy(showSavedNames = false))

        compose.onNodeWithText("Show saved names").assertDoesNotExist()
    }

    @Test
    fun whenSavedNamesExpandedThenNamesShown() {
        show(viewState = loadedViewState)
        compose.onNodeWithText("Dax").assertDoesNotExist()

        compose.onNodeWithText("Show saved names").performClick()

        compose.onNodeWithText("Dax").assertIsDisplayed()
        compose.onNodeWithText("Duck").assertIsDisplayed()
    }

    @Test
    fun whenRecreatedThenSavedNamesStayExpanded() {
        val restorationTester = StateRestorationTester(compose)
        restorationTester.setContent { Screen(viewState = loadedViewState) }
        compose.onNodeWithText("Show saved names").performClick()

        restorationTester.emulateSavedInstanceStateRestore()

        compose.onNodeWithText("Dax").assertIsDisplayed()
    }

    @Test
    fun whenNameErrorThenErrorShown() {
        show(viewState = loadedViewState.copy(showNameError = true))

        compose.onNodeWithText("Enter a name").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun whenSaveClickedThenTypedNamePassedOn() {
        show(viewState = loadedViewState)

        compose.onNodeWithText("Name").performScrollTo().performTextReplacement("Kim")
        compose.onNodeWithText("Save").performScrollTo().performClick()

        assertEquals(listOf("Kim"), savedNames)
    }

    @Test
    fun whenRecreatedThenTypedNameKept() {
        val restorationTester = StateRestorationTester(compose)
        restorationTester.setContent { Screen(viewState = loadedViewState) }
        compose.onNodeWithText("Name").performScrollTo().performTextReplacement("Kim")

        restorationTester.emulateSavedInstanceStateRestore()

        compose.onNodeWithText("Kim").assertExists()
    }

    @Test
    fun whenOpenSheetClickedThenDetailsRequested() {
        show(viewState = loadedViewState)

        compose.onNodeWithText("Open details sheet").performClick()

        assertEquals(1, detailsClickedCount)
    }

    @Test
    fun whenBackPressedWithTypedNameThenUnsavedNameReported() {
        show(viewState = loadedViewState)
        compose.onNodeWithText("Name").performScrollTo().performTextReplacement("Kim")

        pressBack()

        assertEquals(1, backWithUnsavedNameCount)
    }

    @Test
    fun whenBackPressedWithEmptyNameThenUnsavedNameNotReported() {
        show(viewState = loadedViewState)

        pressBack()

        assertEquals(0, backWithUnsavedNameCount)
    }

    @Test
    fun whenDiscardDialogInViewStateThenLeaveConfirmsIt() {
        show(viewState = loadedViewState.copy(showDiscardDialog = true))

        compose.onNodeWithText("Leave this screen?").assertIsDisplayed()
        compose.onNodeWithText("Leave").performClick()

        assertEquals(1, discardConfirmedCount)
    }

    @Test
    fun whenDiscardDialogInViewStateThenStayDismissesIt() {
        show(viewState = loadedViewState.copy(showDiscardDialog = true))

        compose.onNodeWithText("Stay").performClick()

        assertEquals(0, discardConfirmedCount)
        assertTrue(discardDismissedCount > 0)
    }

    @Test
    fun whenUserMessageInViewStateThenSnackbarShownAndReportedShownOnceItTimesOut() {
        compose.mainClock.autoAdvance = false
        show(viewState = loadedViewState.copy(userMessage = UserMessage.NameSaved(name = "Kim")))
        compose.mainClock.advanceTimeBy(SNACKBAR_APPEAR_MS)

        compose.onNodeWithText("Saved Kim").assertIsDisplayed()
        assertEquals(0, userMessageShownCount)

        compose.mainClock.advanceTimeBy(SNACKBAR_TIMEOUT_MS)

        assertEquals(1, userMessageShownCount)
    }

    private fun pressBack() {
        compose.waitForIdle()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    private fun show(viewState: ViewState) {
        compose.setContent { Screen(viewState = viewState) }
    }

    @Composable
    private fun Screen(viewState: ViewState) {
        DuckDuckGoTheme(isDarkTheme = false) {
            ComposeReferenceScreen(
                viewState = viewState,
                onBackClicked = {},
                onBackWithUnsavedName = { backWithUnsavedNameCount++ },
                onSaveClicked = { name -> savedNames.add(name) },
                onDetailsClicked = { detailsClickedCount++ },
                onDiscardConfirmed = { discardConfirmedCount++ },
                onDiscardDismissed = { discardDismissedCount++ },
                onUserMessageShown = { userMessageShownCount++ },
            )
        }
    }

    private companion object {
        const val SNACKBAR_APPEAR_MS = 500L
        const val SNACKBAR_TIMEOUT_MS = 10_000L
    }
}
