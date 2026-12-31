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

import androidx.lifecycle.ViewModelStore
import app.cash.turbine.test
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.feature.toggles.api.Toggle.State
import com.duckduckgo.inactivetabs.impl.FakeInactiveTabsSettingsStore
import com.duckduckgo.inactivetabs.impl.InactiveTabsCloseThreshold
import com.duckduckgo.inactivetabs.impl.InactiveTabsThreshold
import com.duckduckgo.inactivetabs.impl.inactiveTabsFeature
import com.duckduckgo.inactivetabs.impl.ui.InactiveTabsSettingsViewModel.Command
import com.duckduckgo.inactivetabs.impl.ui.InactiveTabsSettingsViewModel.ViewState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.IOException
import kotlin.coroutines.CoroutineContext

class InactiveTabsSettingsViewModelTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val settingsStore = FakeInactiveTabsSettingsStore()
    private val feature = inactiveTabsFeature(coroutineRule.testDispatcher)
    private val testee by lazy { InactiveTabsSettingsViewModel(settingsStore, feature, coroutineRule.testScope) }

    @Before
    fun setUp() = setFeatureEnabled(true)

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
    fun whenCloseSettingIsClickedThenDialogOpensWithTheStoredValue() = runTest {
        settingsStore.setCloseThreshold(InactiveTabsCloseThreshold.FIFTY_DAYS)

        testee.onCloseSettingClicked()

        assertEquals(InactiveTabsCloseThreshold.FIFTY_DAYS, testee.viewState.value!!.closeDialogSelection)
    }

    @Test
    fun whenOptionIsSelectedInTheDialogThenTheOpenDialogKeepsItAndNothingIsStored() = runTest {
        testee.onCloseSettingClicked()

        testee.onCloseDialogOptionSelected(InactiveTabsCloseThreshold.NINETY_DAYS)

        assertEquals(InactiveTabsCloseThreshold.NINETY_DAYS, testee.viewState.value!!.closeDialogSelection)
        assertEquals(InactiveTabsCloseThreshold.NEVER, settingsStore.closeThreshold.value)
    }

    @Test
    fun whenDialogIsCancelledThenItClosesAndNothingIsStored() = runTest {
        testee.onCloseSettingClicked()
        testee.onCloseDialogOptionSelected(InactiveTabsCloseThreshold.NINETY_DAYS)

        testee.onCloseDialogCancelled()

        assertNull(testee.viewState.value!!.closeDialogSelection)
        assertEquals(InactiveTabsCloseThreshold.NEVER, settingsStore.closeThreshold.value)
    }

    @Test
    fun whenNeverIsStoredWhileTheDialogIsOpenThenTheDialogCloses() = runTest {
        val write = CompletableDeferred<Unit>()
        settingsStore.beforeWrite = { write.await() }
        testee.onThresholdSelected(InactiveTabsThreshold.NEVER)
        testee.onCloseSettingClicked()
        assertNotNull(testee.viewState.value!!.closeDialogSelection)

        write.complete(Unit)

        assertNull(testee.viewState.value!!.closeDialogSelection)
    }

    @Test
    fun whenCloseThresholdIsSavedThenItIsStoredAndShown() = runTest {
        InactiveTabsCloseThreshold.entries.reversed().forEach { closeThreshold ->
            testee.onCloseThresholdSaved(closeThreshold)

            assertEquals(closeThreshold, settingsStore.closeThreshold.value)
            assertEquals(closeThreshold, testee.viewState.value!!.closeThreshold)
            assertNull(testee.viewState.value!!.closeDialogSelection)
        }
    }

    @Test
    fun whenTheScreenIsLeftWhileAChoiceIsBeingStoredThenItIsStillStored() = runTest {
        val write = CompletableDeferred<Unit>()
        settingsStore.beforeWrite = { write.await() }
        val screen = ViewModelStore().apply { put("settings", testee) }
        testee.onThresholdSelected(InactiveTabsThreshold.SEVEN_DAYS)

        screen.clear()
        write.complete(Unit)

        assertEquals(InactiveTabsThreshold.SEVEN_DAYS, settingsStore.threshold.value)
    }

    @Test
    fun whenChoicesAreMadeQuicklyThenTheyReachTheStoreInOrder() {
        val waiting = ArrayDeque<Runnable>()
        val lastFirst = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) = waiting.addFirst(block)
        }
        val testee = InactiveTabsSettingsViewModel(settingsStore, feature, CoroutineScope(lastFirst))

        testee.onThresholdSelected(InactiveTabsThreshold.SEVEN_DAYS)
        testee.onThresholdSelected(InactiveTabsThreshold.FOURTEEN_DAYS)
        while (waiting.isNotEmpty()) waiting.removeFirst().run()

        assertEquals(InactiveTabsThreshold.FOURTEEN_DAYS, settingsStore.threshold.value)
    }

    @Test
    fun whenAChoiceCannotBeStoredThenTheUserIsTold() = runTest {
        settingsStore.beforeWrite = { throw IOException() }

        testee.commands.test {
            testee.onThresholdSelected(InactiveTabsThreshold.SEVEN_DAYS)
            assertEquals(Command.ShowSaveFailed, awaitItem())

            testee.onCloseThresholdSaved(InactiveTabsCloseThreshold.NINETY_DAYS)
            assertEquals(Command.ShowSaveFailed, awaitItem())
        }
        assertEquals(ViewState(InactiveTabsThreshold.TWENTY_ONE_DAYS, InactiveTabsCloseThreshold.NEVER), testee.viewState.value)
    }

    @Test
    fun whenTheFeatureIsTurnedOffThenTheScreenClosesAndNothingIsStored() = runTest {
        testee.commands.test {
            expectNoEvents()

            setFeatureEnabled(false)

            assertEquals(Command.Close, awaitItem())
        }
        testee.onThresholdSelected(InactiveTabsThreshold.SEVEN_DAYS)
        testee.onCloseThresholdSaved(InactiveTabsCloseThreshold.NINETY_DAYS)

        assertEquals(InactiveTabsThreshold.TWENTY_ONE_DAYS, settingsStore.threshold.value)
        assertEquals(InactiveTabsCloseThreshold.NEVER, settingsStore.closeThreshold.value)
    }

    private fun setFeatureEnabled(isEnabled: Boolean) = feature.self().setRawStoredState(State(enable = isEnabled))
}
