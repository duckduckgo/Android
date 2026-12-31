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

package com.duckduckgo.inactivetabs.impl.ui

import app.cash.turbine.test
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.inactivetabs.impl.FakeInactiveTabsSettingsStore
import com.duckduckgo.inactivetabs.impl.InactiveTabsCloseThreshold
import com.duckduckgo.inactivetabs.impl.InactiveTabsThreshold
import com.duckduckgo.inactivetabs.impl.ui.InactiveTabsSettingsViewModel.Command
import com.duckduckgo.inactivetabs.impl.ui.InactiveTabsSettingsViewModel.ViewState
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class InactiveTabsSettingsViewModelTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val settingsStore = FakeInactiveTabsSettingsStore()
    private val testee by lazy { InactiveTabsSettingsViewModel(settingsStore) }

    @Test
    fun whenNothingWasChosenThenTabsMoveAfter21DaysAndNeverClose() = runTest {
        assertEquals(ViewState(InactiveTabsThreshold.TWENTY_ONE_DAYS, InactiveTabsCloseThreshold.NEVER), testee.viewState.value)
    }

    @Test
    fun whenThresholdIsSelectedThenItIsStoredAndShown() = runTest {
        InactiveTabsThreshold.entries.forEach { threshold ->
            testee.onThresholdSelected(threshold)

            assertEquals(threshold, settingsStore.threshold.value)
            assertEquals(threshold, testee.viewState.value!!.threshold)
        }
    }

    @Test
    fun whenTabsNeverMoveThenCloseSettingIsHidden() = runTest {
        InactiveTabsThreshold.entries.forEach { threshold ->
            testee.onThresholdSelected(threshold)

            val isVisible = testee.viewState.value!!.isCloseSettingVisible
            if (threshold == InactiveTabsThreshold.NEVER) assertFalse(isVisible) else assertTrue("$threshold", isVisible)
        }
    }

    @Test
    fun whenCloseSettingIsClickedThenDialogOpensWithTheStoredValueAndNothingIsStored() = runTest {
        settingsStore.setCloseThreshold(InactiveTabsCloseThreshold.FIFTY_DAYS)

        testee.commands.test {
            testee.onCloseSettingClicked()

            assertEquals(Command.ShowCloseThresholdDialog(InactiveTabsCloseThreshold.FIFTY_DAYS), awaitItem())
        }
        assertEquals(InactiveTabsCloseThreshold.FIFTY_DAYS, settingsStore.closeThreshold.value)
    }

    @Test
    fun whenCloseThresholdIsSavedThenItIsStoredAndShown() = runTest {
        InactiveTabsCloseThreshold.entries.reversed().forEach { closeThreshold ->
            testee.onCloseThresholdSaved(closeThreshold)

            assertEquals(closeThreshold, settingsStore.closeThreshold.value)
            assertEquals(closeThreshold, testee.viewState.value!!.closeThreshold)
        }
    }
}
