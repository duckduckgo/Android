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

import app.cash.turbine.test
import com.duckduckgo.app.dev.settings.compose.ComposeReferenceViewModel.Command
import com.duckduckgo.app.dev.settings.compose.ComposeReferenceViewModel.UserMessage
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions

class ComposeReferenceViewModelTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val repository = FakeComposeReferenceRepository()
    private val feature = FakeFeatureToggleFactory.create(ComposeReferenceFeature::class.java).apply {
        self().setRawStoredState(Toggle.State(enable = true))
        savedNames().setRawStoredState(Toggle.State(enable = true))
    }
    private val pixel: Pixel = mock()

    private fun createViewModel() = ComposeReferenceViewModel(
        repository = repository,
        feature = feature,
        pixel = pixel,
        dispatcherProvider = coroutineRule.testDispatcherProvider,
    )

    @Test
    fun whenCreatedThenSavedNamesLoadedFromRepository() {
        repository.saveNameNow(name = "Dax")

        val viewState = createViewModel().viewState.value

        assertFalse(viewState.isLoading)
        assertEquals(listOf("Dax"), viewState.savedNames)
    }

    @Test
    fun whenSavedNamesToggleEnabledThenSavedNamesShown() {
        assertTrue(createViewModel().viewState.value.showSavedNames)
    }

    @Test
    fun whenSavedNamesToggleDisabledThenSavedNamesHidden() {
        feature.savedNames().setRawStoredState(Toggle.State(enable = false))

        assertFalse(createViewModel().viewState.value.showSavedNames)
    }

    @Test
    fun whenBlankNameSavedThenErrorShownAndNothingSavedOrSent() {
        val viewModel = createViewModel()

        viewModel.onSaveClicked(name = "   ")

        val viewState = viewModel.viewState.value
        assertTrue(viewState.showNameError)
        assertEquals(emptyList<String>(), viewState.savedNames)
        assertNull(viewState.userMessage)
        verifyNoInteractions(pixel)
    }

    @Test
    fun whenNameSavedThenTrimmedNameStoredAndMessageShown() {
        val viewModel = createViewModel()

        viewModel.onSaveClicked(name = " Dax ")

        val viewState = viewModel.viewState.value
        assertEquals(listOf("Dax"), viewState.savedNames)
        assertEquals(UserMessage.NameSaved(name = "Dax"), viewState.userMessage)
    }

    @Test
    fun whenNameSavedThenPixelSent() {
        val viewModel = createViewModel()

        viewModel.onSaveClicked(name = "Dax")

        verify(pixel).fire(pixel = ComposeReferencePixelName.NAME_SAVED)
    }

    @Test
    fun whenNameSavedAfterErrorThenErrorCleared() {
        val viewModel = createViewModel()
        viewModel.onSaveClicked(name = "")

        viewModel.onSaveClicked(name = "Dax")

        assertFalse(viewModel.viewState.value.showNameError)
    }

    @Test
    fun whenUserMessageShownThenMessageCleared() {
        val viewModel = createViewModel()
        viewModel.onSaveClicked(name = "Dax")

        viewModel.onUserMessageShown()

        assertNull(viewModel.viewState.value.userMessage)
    }

    @Test
    fun whenBackWithUnsavedNameThenDiscardDialogShown() {
        val viewModel = createViewModel()

        viewModel.onBackWithUnsavedName()

        assertTrue(viewModel.viewState.value.showDiscardDialog)
    }

    @Test
    fun whenDiscardDismissedThenDialogHiddenAndHostNotAskedToClose() = runTest {
        val viewModel = createViewModel()
        viewModel.onBackWithUnsavedName()

        viewModel.commands.test {
            viewModel.onDiscardDismissed()

            expectNoEvents()
        }
        assertFalse(viewModel.viewState.value.showDiscardDialog)
    }

    @Test
    fun whenDiscardConfirmedThenDialogHiddenAndHostAskedToClose() = runTest {
        val viewModel = createViewModel()
        viewModel.onBackWithUnsavedName()

        viewModel.commands.test {
            viewModel.onDiscardConfirmed()

            assertEquals(Command.Close, awaitItem())
        }
        assertFalse(viewModel.viewState.value.showDiscardDialog)
    }

    @Test
    fun whenDetailsClickedThenHostAskedToShowSheet() = runTest {
        val viewModel = createViewModel()

        viewModel.commands.test {
            viewModel.onDetailsClicked()

            assertEquals(Command.ShowDetailsSheet, awaitItem())
        }
    }

    @Test
    fun whenCommandSentBeforeHostCollectsThenHostReceivesItLater() = runTest {
        val viewModel = createViewModel()

        viewModel.onDetailsClicked()

        viewModel.commands.test {
            assertEquals(Command.ShowDetailsSheet, awaitItem())
        }
    }

    private class FakeComposeReferenceRepository : ComposeReferenceRepository {
        private val names = mutableListOf<String>()

        fun saveNameNow(name: String) {
            names.add(name)
        }

        override suspend fun savedNames(): List<String> = names.toList()

        override suspend fun saveName(name: String) {
            names.add(name)
        }

        override suspend fun items(): List<String> = emptyList()
    }
}
