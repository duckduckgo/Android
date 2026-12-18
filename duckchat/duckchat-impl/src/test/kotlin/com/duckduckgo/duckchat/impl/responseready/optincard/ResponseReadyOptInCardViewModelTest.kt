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
package com.duckduckgo.duckchat.impl.responseready.optincard

import app.cash.turbine.test
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixels
import com.duckduckgo.duckchat.impl.responseready.ResponseReadyNotificationsUserSettings
import com.duckduckgo.duckchat.impl.responseready.ResponseReadyNotificationsUserSettings.State
import com.duckduckgo.duckchat.impl.responseready.optincard.ResponseReadyOptInCardDecider.RefusalReason
import com.duckduckgo.duckchat.impl.responseready.optincard.ResponseReadyOptInCardViewModel.ViewState
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions

class ResponseReadyOptInCardViewModelTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule(StandardTestDispatcher())

    private val scheduler get() = coroutineRule.testScope.testScheduler
    private val decider = FakeDecider()
    private val userSettings = FakeUserSettings()
    private val pixels: DuckChatPixels = mock()
    private val feature = FakeFeatureToggleFactory.create(DuckChatFeature::class.java)

    private val testee = ResponseReadyOptInCardViewModel(
        decider = decider,
        userSettings = userSettings,
        pixels = pixels,
        duckChatFeature = feature,
        dispatchers = coroutineRule.testDispatcherProvider,
        appCoroutineScope = coroutineRule.testScope,
    )

    @Test
    fun `when the tab has the card then it shows the offer, and other tabs show nothing`() {
        decider.cardTabIds.value = setOf(TAB)

        assertEquals(ViewState.Offer(buttonsEnabled = true), latest(TAB))
        assertEquals(ViewState.Hidden, latest("other"))
    }

    @Test
    fun `when the view is rebuilt or the user comes back to the tab then the offer shows again`() {
        decider.cardTabIds.value = setOf(TAB)
        latest(TAB)

        assertEquals(ViewState.Offer(buttonsEnabled = true), latest(TAB))
    }

    @Test
    fun `when the decider drops the tab, such as while the setting isn't off, then the card hides and comes back after`() = runTest {
        decider.cardTabIds.value = setOf(TAB)
        testee.viewState(TAB).test {
            assertEquals(ViewState.Offer(buttonsEnabled = true), awaitItem())
            decider.cardTabIds.value = emptySet()
            assertEquals(ViewState.Hidden, awaitItem())
            decider.cardTabIds.value = setOf(TAB)
            assertEquals(ViewState.Offer(buttonsEnabled = true), awaitItem())
        }
    }

    @Test
    fun `when Allow runs then the buttons are disabled and the card stays`() {
        decider.cardTabIds.value = setOf(TAB)

        testee.onAllowTapped(TAB)
        scheduler.runCurrent()

        assertEquals(ViewState.Offer(buttonsEnabled = false), latest(TAB))
        verifyNoInteractions(pixels)
    }

    @Test
    fun `when Allow succeeds then the confirmation shows for confirmationSeconds and the card never comes back`() {
        feature.responseReadyOptInCard().setRawStoredState(Toggle.State(enable = true, settings = """{"confirmationSeconds": 5}"""))
        decider.cardTabIds.value = setOf(TAB)
        testee.onAllowTapped(TAB)
        scheduler.runCurrent()

        userSettings.result.complete(true)
        scheduler.runCurrent()

        assertEquals(ViewState.Confirmation, latest(TAB))
        assertEquals(1, decider.allowed)
        verify(pixels).reportResponseReadyOptInCardAllowed()
        verify(pixels, never()).reportResponseReadyOptInCardDismissed(any())

        scheduler.advanceTimeBy(4_999)
        scheduler.runCurrent()
        assertEquals(ViewState.Confirmation, latest(TAB))
        scheduler.advanceTimeBy(1)
        scheduler.runCurrent()
        assertEquals(ViewState.Hidden, latest(TAB))
    }

    @Test
    fun `when Allow ends with the setting still off then it is recorded as a refusal`() {
        decider.cardTabIds.value = setOf(TAB)
        testee.onAllowTapped(TAB)
        scheduler.runCurrent()

        userSettings.result.complete(false)
        scheduler.runCurrent()

        assertEquals(listOf(RefusalReason.ALLOW_DENIED), decider.refusals)
        verify(pixels).reportResponseReadyOptInCardDismissed(RefusalReason.ALLOW_DENIED)
        verify(pixels, never()).reportResponseReadyOptInCardAllowed()
        assertEquals(ViewState.Hidden, latest(TAB))
    }

    @Test
    fun `when Don't Allow is tapped twice then one refusal and one pixel are recorded`() {
        decider.cardTabIds.value = setOf(TAB)

        testee.onDontAllowTapped(TAB)
        testee.onDontAllowTapped(TAB)
        scheduler.runCurrent()

        assertEquals(listOf(RefusalReason.DONT_ALLOW), decider.refusals)
        verify(pixels, times(1)).reportResponseReadyOptInCardDismissed(RefusalReason.DONT_ALLOW)
        assertEquals(ViewState.Hidden, latest(TAB))
    }

    @Test
    fun `when the card shows again after a refusal then its buttons work again`() {
        decider.cardTabIds.value = setOf(TAB)
        testee.onDontAllowTapped(TAB)
        scheduler.runCurrent()

        decider.cardTabIds.value = setOf(TAB)
        testee.onDontAllowTapped(TAB)
        scheduler.runCurrent()

        assertEquals(listOf(RefusalReason.DONT_ALLOW, RefusalReason.DONT_ALLOW), decider.refusals)
    }

    @Test
    fun `when Allow is tapped while Don't Allow is being handled then nothing more is recorded`() {
        decider.cardTabIds.value = setOf(TAB)
        decider.clearOnRefusal = false

        testee.onDontAllowTapped(TAB)
        scheduler.runCurrent()
        testee.onAllowTapped(TAB)
        scheduler.runCurrent()

        assertEquals(0, userSettings.calls)
        assertEquals(ViewState.Offer(buttonsEnabled = false), latest(TAB))
    }

    @Test
    fun `when the card stays after a refusal then the buttons are enabled again shortly after`() {
        decider.cardTabIds.value = setOf(TAB)
        decider.clearOnRefusal = false
        testee.onDontAllowTapped(TAB)
        scheduler.runCurrent()

        scheduler.advanceTimeBy(2_001)
        scheduler.runCurrent()

        assertEquals(ViewState.Offer(buttonsEnabled = true), latest(TAB))
    }

    private fun latest(tabId: String): ViewState {
        var state: ViewState? = null
        val job = coroutineRule.testScope.launch { testee.viewState(tabId).collect { state = it } }
        scheduler.runCurrent()
        job.cancel()
        return state!!
    }

    private class FakeDecider : ResponseReadyOptInCardDecider {
        override val cardTabIds = MutableStateFlow<Set<String>>(emptySet())
        val refusals = mutableListOf<RefusalReason>()
        var allowed = 0
        var clearOnRefusal = true

        override fun recordRefusal(reason: RefusalReason) {
            refusals += reason
            if (clearOnRefusal) cardTabIds.value = emptySet()
        }

        override fun recordAllowed() {
            allowed++
            cardTabIds.value = emptySet()
        }
    }

    private class FakeUserSettings : ResponseReadyNotificationsUserSettings {
        override val state = MutableStateFlow(State.OFF)
        val result = CompletableDeferred<Boolean>()
        var calls = 0

        override suspend fun tryEnable(): Boolean {
            calls++
            return result.await()
        }

        override suspend fun disable() = throw UnsupportedOperationException()
    }

    private companion object {
        const val TAB = "t1"
    }
}
