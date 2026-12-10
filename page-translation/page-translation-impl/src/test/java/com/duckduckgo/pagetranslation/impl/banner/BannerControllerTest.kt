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

package com.duckduckgo.pagetranslation.impl.banner

import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.pagetranslation.impl.language.LanguagePair
import com.duckduckgo.pagetranslation.impl.offer.BannerOffer
import com.duckduckgo.pagetranslation.impl.pixels.PageTranslationPixels
import com.duckduckgo.pagetranslation.impl.pixels.TranslationEntry
import com.duckduckgo.pagetranslation.impl.pixels.verifyCountAndDaily
import com.duckduckgo.pagetranslation.impl.pixels.verifyDailyOnly
import com.duckduckgo.pagetranslation.impl.session.TabTranslation
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify

@OptIn(ExperimentalCoroutinesApi::class)
class BannerControllerTest {

    private val pair = LanguagePair("es", "en")
    private val first = BannerOffer(pair, document = 1)
    private val second = BannerOffer(pair, document = 2)
    private val offers = MutableStateFlow<BannerOffer?>(null)
    private val phases = MutableStateFlow<BannerPhase>(BannerPhase.Idle)
    private val progresses = MutableStateFlow(0f)
    private val progressSource = object : BannerProgressSource {
        override val phase = phases
        override val progress = progresses
    }
    private val tabTranslation: TabTranslation = mock {
        on { bannerOffer } doReturn offers
        on { isCurrentBannerOffer(any()) } doReturn true
    }

    private val pixel: Pixel = mock()
    private val testee =
        BannerController(progressSource, tabTranslation, PageTranslationPixels(pixel), TIMEOUT, TRANSLATED, FILL, offerDelayMillis = 0)

    @Test
    fun onlyShowTheCurrentOfferOnceItsPageHasBeenLoadedForTheConfiguredDelay() = runTest {
        val controller = BannerController(
            progressSource,
            tabTranslation,
            PageTranslationPixels(pixel),
            timeoutMillis = 800,
            offerDelayMillis = 500,
        )
        backgroundScope.launch { controller.run() }
        controller.setOnScreen(true)

        offers.value = first.copy(loadedAt = testScheduler.timeSource.markNow())
        runCurrent()
        advanceTimeBy(300)
        assertTrue(controller.state.value is BannerState.Hidden)

        offers.value = null
        runCurrent()
        advanceTimeBy(300)
        assertTrue(controller.state.value is BannerState.Hidden)

        val loadedAt = testScheduler.timeSource.markNow()
        advanceTimeBy(200)
        val current = second.copy(loadedAt = loadedAt)
        offers.value = current
        runCurrent()
        advanceTimeBy(299)
        assertTrue(controller.state.value is BannerState.Hidden)
        advanceTimeBy(1)
        runCurrent()
        assertEquals(BannerState.Showing(BannerContent.Offer(current)), controller.state.value)

        advanceTimeBy(799)
        assertTrue(controller.state.value is BannerState.Showing)
        advanceTimeBy(1)
        runCurrent()
        assertTrue(controller.state.value is BannerState.Hidden)
    }

    @Test
    fun reportAnOfferOnceWhenItBecomesVisible() = runTest {
        start(onScreen = false)
        offers.value = first
        runCurrent()
        org.mockito.kotlin.verifyNoInteractions(pixel)

        testee.setOnScreen(true)
        testee.setOnScreen(false)
        testee.setOnScreen(true)

        pixel.verifyDailyOnly("offer_banner_shown", "")
    }

    private fun TestScope.showFirst() {
        start()
        offers.value = first
        runCurrent()
    }

    private fun TestScope.start(onScreen: Boolean = true) {
        backgroundScope.launch { testee.run() }
        testee.setOnScreen(onScreen)
        runCurrent()
    }

    private val showing get() = testee.state.value is BannerState.Showing

    @Test
    fun whenOfferArrivesThenShowing() = runTest {
        start()
        offers.value = first
        runCurrent()

        assertEquals(BannerState.Showing(BannerContent.Offer(first)), testee.state.value)
    }

    @Test
    fun whenNoOfferThenHidden() = runTest {
        start()

        assertEquals(BannerState.Hidden(HiddenReason.NoOffer()), testee.state.value)
    }

    @Test
    fun whenTimeoutElapsesThenDismissed() = runTest {
        start()
        offers.value = first
        runCurrent()

        advanceTimeBy(TIMEOUT - 1)
        assertEquals(true, showing)
        advanceTimeBy(2)

        assertEquals(BannerState.Hidden(HiddenReason.Dismissed(1, Dismissal.Timeout)), testee.state.value)
        pixel.verifyCountAndDaily("offer_banner_dismissed", mapOf("reason" to "timeout"))
        verify(tabTranslation).onBannerDeclined(first)
    }

    @Test
    fun aSwipedOfferIsDeclinedButATranslatedOneIsNot() = runTest {
        showFirst()
        testee.onDismiss(Dismissal.Swipe)
        verify(tabTranslation).onBannerDeclined(first)

        offers.value = second
        runCurrent()
        testee.onTranslate()
        verify(tabTranslation, never()).onBannerDeclined(second)
    }

    @Test
    fun reportDismissalBySwipeOrAccessibility() = runTest {
        showFirst()
        testee.onDismiss(Dismissal.Swipe)
        testee.onDismiss(Dismissal.Swipe)
        pixel.verifyCountAndDaily("offer_banner_dismissed", mapOf("reason" to "swipe"))

        offers.value = second
        runCurrent()
        testee.onDismiss(Dismissal.AccessibilityAction)
        pixel.verifyCountAndDaily("offer_banner_dismissed", mapOf("reason" to "accessibility"))
    }

    @Test
    fun whenNotOnScreenThenTimerDoesNotRun() = runTest {
        start(onScreen = false)
        offers.value = first
        runCurrent()

        advanceTimeBy(TIMEOUT * 3)

        assertEquals(true, showing)
    }

    @Test
    fun whenBackOnScreenThenTimerStartsAgainInFull() = runTest {
        start()
        offers.value = first
        runCurrent()
        advanceTimeBy(TIMEOUT - 1_000)
        testee.setOnScreen(false)
        runCurrent()
        advanceTimeBy(TIMEOUT * 2)

        testee.setOnScreen(true)
        runCurrent()
        advanceTimeBy(TIMEOUT - 1)
        assertEquals(true, showing)
        advanceTimeBy(2)

        assertEquals(false, showing)
    }

    @Test
    fun whenInteractingThenTimerDoesNotDismiss() = runTest {
        showFirst()

        testee.setInteracting(true)
        runCurrent()
        advanceTimeBy(TIMEOUT * 3)

        assertEquals(true, showing)
    }

    @Test
    fun whenInteractionEndsThenFullTimeoutRestarts() = runTest {
        showFirst()
        advanceTimeBy(TIMEOUT - 1_000)
        testee.setInteracting(true)
        runCurrent()
        advanceTimeBy(TIMEOUT * 2)

        testee.setInteracting(false)
        runCurrent()
        advanceTimeBy(TIMEOUT - 1)
        assertEquals(true, showing)
        advanceTimeBy(2)

        assertEquals(false, showing)
    }

    @Test
    fun whenTimeoutIsInfiniteThenNeverDismissed() = runTest {
        val noAutoDismiss =
            BannerController(
                progressSource,
                tabTranslation,
                PageTranslationPixels(pixel),
                Long.MAX_VALUE,
                offerDelayMillis = 0,
            )
        backgroundScope.launch { noAutoDismiss.run() }
        noAutoDismiss.setOnScreen(true)
        offers.value = first
        runCurrent()

        advanceTimeBy(TIMEOUT * 1_000)

        assertEquals(BannerState.Showing(BannerContent.Offer(first)), noAutoDismiss.state.value)
    }

    @Test
    fun whenNewDocumentArrivesThenTimerRestartsAndBannerShowsAgain() = runTest {
        start()
        offers.value = first
        runCurrent()
        testee.onDismiss(Dismissal.Swipe)

        offers.value = second
        runCurrent()
        advanceTimeBy(TIMEOUT - 1)

        assertEquals(BannerState.Showing(BannerContent.Offer(second)), testee.state.value)
    }

    @Test
    fun whenSwipedThenSameDocumentIsNotShownAgain() = runTest {
        start()
        offers.value = first
        runCurrent()

        testee.onDismiss(Dismissal.Swipe)
        offers.value = first.copy()
        runCurrent()

        assertEquals(false, showing)
    }

    @Test
    fun whenOfferGoesAwayThenTimerIsCancelledAndHidden() = runTest {
        start()
        offers.value = first
        runCurrent()

        offers.value = null
        runCurrent()
        advanceTimeBy(TIMEOUT * 2)

        assertEquals(BannerState.Hidden(HiddenReason.NoOffer(lastShown = 1)), testee.state.value)
    }

    @Test
    fun whenTranslateTappedThenTranslatesThePair() = runTest {
        showFirst()

        testee.onTranslate()

        verify(tabTranslation).translate(pair, TranslationEntry.Banner)
    }

    @Test
    fun whenTranslateTappedThenOfferIsDismissed() = runTest {
        showFirst()

        testee.onTranslate()

        assertEquals(BannerState.Hidden(HiddenReason.Dismissed(1, Dismissal.Translate)), testee.state.value)
    }

    @Test
    fun whenTranslateTappedThenTheOfferGoesAwayAndProgressShowsUntilTheRunEnds() = runTest {
        showFirst()
        testee.onTranslate()
        offers.value = null
        runCurrent()

        phases.value = BannerPhase.Downloading(pair, sizeBytes = 23)
        runCurrent()
        assertEquals(BannerState.Showing(BannerContent.Downloading(pair, 23, offerDocument = 1)), testee.state.value)

        phases.value = translating
        advanceTimeBy(FILL + 1)
        assertEquals(BannerState.Showing(BannerContent.Translating(pair, offerDocument = 1)), testee.state.value)

        phases.value = BannerPhase.Idle
        runCurrent()
        assertEquals(BannerState.Hidden(HiddenReason.NoOffer(lastShown = 1)), testee.state.value)
    }

    @Test
    fun whenInstalledPackIsTranslatedThenGoesStraightToTranslatingThenHides() = runTest {
        showFirst()

        phases.value = translating
        runCurrent()
        assertEquals(BannerState.Showing(BannerContent.Translating(pair, offerDocument = 1, latestOffer = first)), testee.state.value)

        phases.value = BannerPhase.Idle
        runCurrent()
        assertEquals(BannerState.Hidden(HiddenReason.NoOffer(lastShown = 1)), testee.state.value)
    }

    @Test
    fun whenPackIsDownloadedThenBannerGoesThroughDownloadingAndTranslatingThenHides() = runTest {
        showFirst()

        phases.value = BannerPhase.Downloading(pair, sizeBytes = 23)
        runCurrent()
        assertEquals(BannerState.Showing(BannerContent.Downloading(pair, 23, offerDocument = 1, latestOffer = first)), testee.state.value)

        phases.value = translating
        advanceTimeBy(FILL + 1)
        assertEquals(BannerState.Showing(BannerContent.Translating(pair, offerDocument = 1, latestOffer = first)), testee.state.value)

        phases.value = BannerPhase.Idle
        runCurrent()
        assertEquals(false, showing)
    }

    @Test
    fun whenTranslationStartsFromMenuWithoutOfferThenProgressShows() = runTest {
        start()

        phases.value = translating
        runCurrent()

        assertEquals(BannerState.Showing(BannerContent.Translating(pair)), testee.state.value)
    }

    @Test
    fun whenProgressIsSwipedThenItStaysHiddenForTheRunAndShowsForANewRun() = runTest {
        start()
        phases.value = BannerPhase.Downloading(pair, sizeBytes = null)
        runCurrent()

        testee.onDismiss(Dismissal.Swipe)
        phases.value = translating
        runCurrent()
        assertEquals(false, showing)

        phases.value = BannerPhase.Idle
        runCurrent()
        phases.value = translating
        runCurrent()
        assertEquals(true, showing)
    }

    @Test
    fun whenRunFinishesThenTranslatedShowsBrieflyThenHides() = runTest {
        showFirst()
        phases.value = translating
        runCurrent()

        phases.value = BannerPhase.Translated(pair)
        advanceTimeBy(FILL + 1)
        assertEquals(BannerState.Showing(BannerContent.Translated(pair, offerDocument = 1, latestOffer = first)), testee.state.value)

        advanceTimeBy(TRANSLATED + 1)
        assertEquals(BannerState.Hidden(HiddenReason.NoOffer(lastShown = 1)), testee.state.value)
    }

    @Test
    fun whenProgressIsShowingThenTimeoutDoesNotDismissIt() = runTest {
        start()
        phases.value = translating
        runCurrent()

        advanceTimeBy(TIMEOUT * 3)

        assertEquals(BannerState.Showing(BannerContent.Translating(pair)), testee.state.value)
    }

    @Test
    fun whenOfferShowsBeforeProgressThenTimeoutStillDismissesIt() = runTest {
        showFirst()

        advanceTimeBy(TIMEOUT + 1)

        assertEquals(BannerState.Hidden(HiddenReason.Dismissed(1, Dismissal.Timeout)), testee.state.value)
        pixel.verifyCountAndDaily("offer_banner_dismissed", mapOf("reason" to "timeout"))
    }

    @Test
    fun whenProgressIsSwipedThenALaterTranslatingStaysHiddenAndTheOfferDoesNotComeBack() = runTest {
        showFirst()
        phases.value = BannerPhase.Downloading(pair, sizeBytes = 23)
        runCurrent()

        testee.onDismiss(Dismissal.Swipe)
        advanceTimeBy(2_000)
        phases.value = translating
        runCurrent()
        advanceTimeBy(TIMEOUT * 3)
        assertEquals(false, showing)

        phases.value = BannerPhase.Idle
        runCurrent()
        assertEquals(BannerState.Hidden(HiddenReason.NoOffer(lastShown = 1)), testee.state.value)
    }

    @Test
    fun whenOfferForANewDocumentArrivesDuringProgressThenItShowsWhenTheRunEnds() = runTest {
        showFirst()
        phases.value = translating
        runCurrent()

        offers.value = second
        runCurrent()
        assertEquals(BannerState.Showing(BannerContent.Translating(pair, offerDocument = 1, latestOffer = second)), testee.state.value)
        phases.value = BannerPhase.Idle
        runCurrent()

        assertEquals(BannerState.Showing(BannerContent.Offer(second)), testee.state.value)
    }

    private val translating = BannerPhase.Translating(pair)

    private companion object {
        const val TIMEOUT = 5_000L
        const val TRANSLATED = 2_000L
        const val FILL = 600L
    }

    @Test
    fun whenTranslateTappedWithoutBannerThenNothingHappens() = runTest {
        start()

        testee.onTranslate()

        verify(tabTranslation, never()).translate(any(), any())
    }

    @Test
    fun whenProgressTicksThenStateDoesNotChange() = runTest {
        start()
        phases.value = BannerPhase.Translating(pair)
        runCurrent()
        val before = testee.state.value

        progresses.value = 0.5f
        runCurrent()

        assertEquals(before, testee.state.value)
        assertEquals(0.5f, testee.progress.value)
    }

    @Test
    fun whenSwipedDuringRunThenStaysHiddenWhileProgressTicks() = runTest {
        start()
        phases.value = BannerPhase.Translating(pair)
        runCurrent()
        testee.onDismiss(Dismissal.Swipe)
        val dismissed = testee.state.value

        progresses.value = 0.4f
        runCurrent()
        progresses.value = 0.9f
        runCurrent()

        assertEquals(dismissed, testee.state.value)
        assertEquals(0.9f, testee.progress.value)
    }

    @Test
    fun whenDownloadFinishesThenRingFillsBeforeTranslatingShows() = runTest {
        start()
        phases.value = BannerPhase.Downloading(pair, sizeBytes = 23)
        progresses.value = 0.86f
        runCurrent()

        phases.value = translating
        progresses.value = 0.1f
        runCurrent()
        advanceTimeBy(FILL - 1)
        assertEquals(1f, testee.progress.value)
        assertEquals(BannerState.Showing(BannerContent.Downloading(pair, 23)), testee.state.value)

        advanceTimeBy(2)
        assertEquals(BannerState.Showing(BannerContent.Translating(pair)), testee.state.value)
        assertEquals(0.1f, testee.progress.value)
    }

    @Test
    fun whenTranslationFinishesThenRingFillsBeforeTranslatedShowsThenHides() = runTest {
        start()
        phases.value = translating
        progresses.value = 0.97f
        runCurrent()

        phases.value = BannerPhase.Translated(pair)
        runCurrent()
        advanceTimeBy(FILL - 1)
        assertEquals(1f, testee.progress.value)
        assertEquals(BannerState.Showing(BannerContent.Translating(pair)), testee.state.value)

        advanceTimeBy(2)
        assertEquals(BannerState.Showing(BannerContent.Translated(pair, offerDocument = null, latestOffer = null)), testee.state.value)
        advanceTimeBy(TRANSLATED + 1)
        assertEquals(false, showing)
    }

    @Test
    fun whenOriginalIsShownDuringTheHoldThenTranslatedDoesNotStay() = runTest {
        start()
        phases.value = translating
        progresses.value = 0.97f
        runCurrent()

        phases.value = BannerPhase.Translated(pair)
        runCurrent()
        advanceTimeBy(FILL / 2)
        phases.value = BannerPhase.Idle
        advanceTimeBy(FILL)

        assertEquals(false, showing)
    }

    @Test
    fun whenDetachedDuringTheHoldThenTheNextRunsProgressStillShows() = runTest {
        val run = backgroundScope.launch { testee.run() }
        testee.setOnScreen(true)
        phases.value = BannerPhase.Downloading(pair, sizeBytes = 23)
        runCurrent()
        phases.value = translating
        runCurrent()
        run.cancel()

        phases.value = BannerPhase.Translated(pair)
        start()
        advanceTimeBy(TRANSLATED + 1)
        phases.value = BannerPhase.Idle
        runCurrent()
        phases.value = translating
        runCurrent()
        progresses.value = 0.3f
        runCurrent()

        assertEquals(0.3f, testee.progress.value)
    }

    @Test
    fun whenTranslationFailsThenBannerHidesAtOnceWithoutFillingTheRing() = runTest {
        start()
        phases.value = translating
        progresses.value = 0.4f
        runCurrent()

        phases.value = BannerPhase.Idle
        progresses.value = 0f
        runCurrent()

        assertEquals(false, showing)
        assertEquals(0f, testee.progress.value)
    }

    @Test
    fun whenNextPhaseProgressArrivesBeforeThePhaseThenRingDoesNotDropWhileDownloadingShows() = runTest {
        start()
        phases.value = BannerPhase.Downloading(pair, sizeBytes = 23)
        progresses.value = 0.9f
        runCurrent()
        val seen = mutableListOf<Float>()
        backgroundScope.launch { testee.progress.collect { seen += it } }
        runCurrent()

        progresses.value = 0f
        runCurrent()
        phases.value = translating
        runCurrent()
        advanceTimeBy(FILL - 1)

        assertEquals(BannerState.Showing(BannerContent.Downloading(pair, 23)), testee.state.value)
        assertEquals(listOf(0.9f, 1f), seen)

        advanceTimeBy(2)
        assertEquals(BannerState.Showing(BannerContent.Translating(pair)), testee.state.value)
        assertEquals(0f, testee.progress.value)
    }

    @Test
    fun whenTranslationFailsWithProgressBeforePhaseThenRingEndsEmpty() = runTest {
        start()
        phases.value = translating
        progresses.value = 0.4f
        runCurrent()

        progresses.value = 0f
        runCurrent()
        phases.value = BannerPhase.Idle
        runCurrent()

        assertEquals(false, showing)
        assertEquals(0f, testee.progress.value)
    }

    @Test
    fun whenNewRunStartsAfterAFinishedOneThenRingShowsTheNewRunsProgress() = runTest {
        start()
        phases.value = translating
        progresses.value = 0.97f
        runCurrent()
        progresses.value = 0f
        runCurrent()
        phases.value = BannerPhase.Translated(pair)
        runCurrent()
        advanceTimeBy(FILL + TRANSLATED + 2)
        phases.value = BannerPhase.Idle
        runCurrent()

        progresses.value = 0.2f
        runCurrent()
        phases.value = BannerPhase.Downloading(pair, sizeBytes = 23)
        runCurrent()

        assertEquals(BannerState.Showing(BannerContent.Downloading(pair, 23)), testee.state.value)
        assertEquals(0.2f, testee.progress.value)
    }
}
