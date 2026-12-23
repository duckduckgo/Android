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

package com.duckduckgo.app.tabs.inactive

import app.cash.turbine.test
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Count
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Daily
import com.duckduckgo.app.tabs.inactive.InactiveTabsSettingsViewModel.Command.ShowCloseThresholdDialog
import com.duckduckgo.app.tabs.inactive.InactiveTabsSettingsViewModel.ViewState
import com.duckduckgo.common.test.CoroutineTestRule
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions

class InactiveTabsSettingsViewModelTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val settingsStore = FakeInactiveTabsSettingsStore()
    private val pixel: Pixel = mock()
    private val testee = InactiveTabsSettingsViewModel(settingsStore, pixel)

    @Test
    fun whenNothingChosenYetThenTabsMoveAfter21DaysAndNeverClose() = runTest {
        testee.viewState.test {
            assertEquals(ViewState(MoveThreshold.DAYS_21, CloseThreshold.NEVER), awaitItem())
        }
    }

    @Test
    fun whenMoveSetToNeverThenCloseSettingHiddenAndStillNeverWhenTabsMoveAgain() = runTest {
        settingsStore.setCloseThreshold(CloseThreshold.DAYS_90)

        testee.onMoveThresholdSelected(MoveThreshold.NEVER)
        testee.viewState.test {
            assertEquals(ViewState(MoveThreshold.NEVER, closeThreshold = null), awaitItem())
        }

        testee.onMoveThresholdSelected(MoveThreshold.DAYS_7)
        testee.viewState.test {
            assertEquals(ViewState(MoveThreshold.DAYS_7, CloseThreshold.NEVER), awaitItem())
        }
    }

    @Test
    fun whenMoveSettingChangedThenPixelsSentWithNewValue() = runTest {
        testee.onMoveThresholdSelected(MoveThreshold.DAYS_14)

        verifyPixels("inactive_tabs_move_setting_changed", mapOf("value" to "14_days"))
    }

    @Test
    fun whenCurrentMoveOptionSelectedAgainThenNoPixel() = runTest {
        testee.onMoveThresholdSelected(MoveThreshold.DAYS_21)

        verifyNoInteractions(pixel)
    }

    @Test
    fun whenCloseSettingClickedThenDialogShownWithCurrentValueAndNothingChangesUntilSaved() = runTest {
        settingsStore.setCloseThreshold(CloseThreshold.DAYS_50)

        testee.commands.test {
            testee.onCloseThresholdClicked()

            assertEquals(ShowCloseThresholdDialog(selected = CloseThreshold.DAYS_50), awaitItem())
        }

        assertEquals(CloseThreshold.DAYS_50, settingsStore.closeThreshold.value)
        verifyNoInteractions(pixel)
    }

    @Test
    fun whenCloseSettingSavedThenStoredAndPixelsSentWithNewValue() = runTest {
        testee.onCloseThresholdSaved(CloseThreshold.DAYS_90)

        testee.viewState.test {
            assertEquals(ViewState(MoveThreshold.DAYS_21, CloseThreshold.DAYS_90), awaitItem())
        }
        verifyPixels("inactive_tabs_close_setting_changed", mapOf("value" to "90_days"))
    }

    @Test
    fun whenCloseSettingSavedUnchangedThenNoPixel() = runTest {
        testee.onCloseThresholdSaved(CloseThreshold.NEVER)

        verifyNoInteractions(pixel)
    }

    @Test
    fun whenScreenOpenedThenPixelsSentWithSource() {
        testee.onScreenOpened(InactiveTabsSettingsSource.BANNER_MENU)

        verifyPixels("inactive_tabs_settings_opened", mapOf("source" to "banner_menu"))
    }

    private fun verifyPixels(
        name: String,
        parameters: Map<String, String>,
    ) {
        verify(pixel).fire("${name}_count", parameters, type = Count)
        verify(pixel).fire("${name}_daily", parameters, type = Daily())
    }
}
