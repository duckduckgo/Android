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

import com.duckduckgo.pagetranslation.impl.banner.BannerEvent.Dismiss
import com.duckduckgo.pagetranslation.impl.banner.BannerEvent.OfferChanged
import com.duckduckgo.pagetranslation.impl.banner.BannerEvent.PhaseChanged
import com.duckduckgo.pagetranslation.impl.language.LanguagePair
import com.duckduckgo.pagetranslation.impl.offer.BannerOffer
import org.junit.Assert.assertEquals
import org.junit.Test

class BannerStateMachineTest {

    private val first = BannerOffer(LanguagePair("es", "en"), document = 1)
    private val second = BannerOffer(LanguagePair("es", "en"), document = 2)
    private val noOffer = BannerState.Hidden(HiddenReason.NoOffer())

    private fun showing(offer: BannerOffer) = BannerState.Showing(BannerContent.Offer(offer))

    private fun reduce(state: BannerState, vararg events: BannerEvent) = events.fold(state) { s, e -> BannerStateMachine.reduce(s, e) }

    @Test
    fun whenOfferArrivesThenShowing() {
        assertEquals(showing(first), reduce(noOffer, OfferChanged(first)))
    }

    @Test
    fun whenOfferGoesAwayWhileShowingThenHiddenForNoOffer() {
        assertEquals(BannerState.Hidden(HiddenReason.NoOffer(lastShown = 1)), reduce(noOffer, OfferChanged(first), OfferChanged(null)))
    }

    @Test
    fun whenDismissedThenHiddenWithDocumentAndReason() {
        Dismissal.entries.forEach { by ->
            assertEquals(
                BannerState.Hidden(HiddenReason.Dismissed(1, by)),
                reduce(noOffer, OfferChanged(first), Dismiss(by)),
            )
        }
    }

    @Test
    fun whenDismissedAndSameOfferIsEmittedAgainThenStaysHidden() {
        val dismissed = reduce(noOffer, OfferChanged(first), Dismiss(Dismissal.Swipe))

        assertEquals(dismissed, reduce(dismissed, OfferChanged(first)))
    }

    @Test
    fun whenDismissedAndOfferGoesAwayAndComesBackForSameDocumentThenStaysHidden() {
        val dismissed = reduce(noOffer, OfferChanged(first), Dismiss(Dismissal.Timeout))

        assertEquals(dismissed, reduce(dismissed, OfferChanged(null), OfferChanged(first)))
    }

    @Test
    fun whenShowingThenOfferGoesAwayAndSameDocumentComesBackThenStaysHidden() {
        val hidden = reduce(noOffer, OfferChanged(first), OfferChanged(null))

        assertEquals(hidden, reduce(hidden, OfferChanged(first)))
    }

    @Test
    fun whenShowingThenOfferGoesAwayAndNewDocumentArrivesThenShowingAgain() {
        val hidden = reduce(noOffer, OfferChanged(first), OfferChanged(null))

        assertEquals(showing(second), reduce(hidden, OfferChanged(second)))
    }

    @Test
    fun whenDismissedAndNewDocumentArrivesThenShowingAgain() {
        val dismissed = reduce(noOffer, OfferChanged(first), Dismiss(Dismissal.Swipe))

        assertEquals(showing(second), reduce(dismissed, OfferChanged(second)))
    }

    @Test
    fun whenSameOfferIsEmittedWhileShowingThenUnchanged() {
        val showing = showing(first)

        assertEquals(showing, reduce(showing, OfferChanged(first)))
    }

    @Test
    fun whenDismissWithoutBannerThenUnchanged() {
        assertEquals(noOffer, reduce(noOffer, Dismiss(Dismissal.Timeout)))
    }

    @Test
    fun whenDismissedTwiceThenFirstReasonKept() {
        assertEquals(
            BannerState.Hidden(HiddenReason.Dismissed(1, Dismissal.Swipe)),
            reduce(noOffer, OfferChanged(first), Dismiss(Dismissal.Swipe), Dismiss(Dismissal.Timeout)),
        )
    }

    private val pair = LanguagePair("es", "en")
    private val downloading = BannerPhase.Downloading(pair, sizeBytes = 100)
    private val translating = BannerPhase.Translating(pair)
    private val offerThenDownloading = BannerState.Showing(BannerContent.Downloading(pair, 100, offerDocument = 1, latestOffer = first))
    private val offerThenTranslating = BannerState.Showing(BannerContent.Translating(pair, offerDocument = 1, latestOffer = first))

    @Test
    fun whenOfferThenDownloadingThenTranslatingThenIdleThenHidden() {
        val offered = reduce(noOffer, OfferChanged(first))

        assertEquals(offerThenDownloading, reduce(offered, PhaseChanged(downloading)))
        assertEquals(offerThenTranslating, reduce(offered, PhaseChanged(downloading), PhaseChanged(translating)))
        assertEquals(
            BannerState.Hidden(HiddenReason.NoOffer(lastShown = 1)),
            reduce(offered, PhaseChanged(downloading), PhaseChanged(translating), PhaseChanged(BannerPhase.Idle)),
        )
    }

    @Test
    fun whenTranslatingStartsWithoutOfferThenProgressShows() {
        assertEquals(BannerState.Showing(BannerContent.Translating(pair)), reduce(noOffer, PhaseChanged(translating)))
    }

    @Test
    fun whenOfferWasDismissedThenMenuStartedProgressShowsAndOfferStaysHandledAfterwards() {
        val dismissed = reduce(noOffer, OfferChanged(first), Dismiss(Dismissal.Timeout))

        val result = reduce(dismissed, PhaseChanged(translating), PhaseChanged(BannerPhase.Idle), OfferChanged(first))

        assertEquals(BannerState.Hidden(HiddenReason.NoOffer(lastShown = 1)), result)
    }

    @Test
    fun whenOfferForANewDocumentArrivesDuringProgressThenItShowsAfterIdle() {
        val offered = reduce(noOffer, OfferChanged(first), PhaseChanged(translating))

        val during = reduce(offered, OfferChanged(second))
        assertEquals(BannerState.Showing(BannerContent.Translating(pair, offerDocument = 1, latestOffer = second)), during)
        assertEquals(showing(second), reduce(during, PhaseChanged(BannerPhase.Idle)))
    }

    @Test
    fun whenOfferForANewDocumentArrivesDuringDismissedProgressThenItShowsAfterIdle() {
        val dismissed = reduce(noOffer, OfferChanged(first), PhaseChanged(downloading), Dismiss(Dismissal.Swipe))

        assertEquals(showing(second), reduce(dismissed, OfferChanged(second), PhaseChanged(translating), PhaseChanged(BannerPhase.Idle)))
    }

    @Test
    fun whenOfferOfTheRunDocumentIsEmittedDuringProgressThenItIsNotOfferedAfterIdle() {
        val result = reduce(noOffer, OfferChanged(first), PhaseChanged(translating), OfferChanged(first.copy()), PhaseChanged(BannerPhase.Idle))

        assertEquals(BannerState.Hidden(HiddenReason.NoOffer(lastShown = 1)), result)
    }

    @Test
    fun whenOfferGoesAwayDuringProgressThenNothingIsOfferedAfterIdle() {
        val result = reduce(noOffer, PhaseChanged(translating), OfferChanged(second), OfferChanged(null), PhaseChanged(BannerPhase.Idle))

        assertEquals(BannerState.Hidden(HiddenReason.NoOffer(lastShown = null)), result)
    }

    @Test
    fun whenProgressIsDismissedThenItStaysHiddenAcrossPhasesUntilIdle() {
        val dismissed = reduce(noOffer, OfferChanged(first), PhaseChanged(downloading), Dismiss(Dismissal.Swipe))

        assertEquals(BannerState.Hidden(HiddenReason.ProgressDismissed(1, first, Dismissal.Swipe)), dismissed)
        assertEquals(dismissed, reduce(dismissed, PhaseChanged(translating), OfferChanged(first), PhaseChanged(downloading)))
        assertEquals(
            BannerState.Hidden(HiddenReason.NoOffer(lastShown = 1)),
            reduce(dismissed, PhaseChanged(translating), PhaseChanged(BannerPhase.Idle)),
        )
    }

    @Test
    fun whenNewRunStartsAfterDismissedRunThenShowsAgain() {
        val ended = reduce(noOffer, PhaseChanged(translating), Dismiss(Dismissal.Swipe), PhaseChanged(BannerPhase.Idle))

        assertEquals(BannerState.Showing(BannerContent.Translating(pair)), reduce(ended, PhaseChanged(translating)))
    }

    @Test
    fun whenSamePhaseIsEmittedAgainThenUnchanged() {
        assertEquals(offerThenTranslating, reduce(offerThenTranslating, PhaseChanged(translating)))
    }

    @Test
    fun whenRunFinishesTranslatingThenTranslatedShowsUntilDismissedThenTheRunEnds() {
        val translated = reduce(noOffer, OfferChanged(first), PhaseChanged(translating), PhaseChanged(BannerPhase.Translated(pair)))

        assertEquals(BannerState.Showing(BannerContent.Translated(pair, offerDocument = 1, latestOffer = first)), translated)
        assertEquals(translated, reduce(translated, PhaseChanged(BannerPhase.Translated(pair))))
        assertEquals(BannerState.Hidden(HiddenReason.NoOffer(lastShown = 1)), reduce(translated, Dismiss(Dismissal.Timeout)))
    }

    @Test
    fun whenPageIsNoLongerTranslatedThenTranslatedEndsAtOnce() {
        val translated = reduce(noOffer, OfferChanged(first), PhaseChanged(translating), PhaseChanged(BannerPhase.Translated(pair)))

        assertEquals(BannerState.Hidden(HiddenReason.NoOffer(lastShown = 1)), reduce(translated, PhaseChanged(BannerPhase.Idle)))
        assertEquals(showing(second), reduce(translated, OfferChanged(second), PhaseChanged(BannerPhase.Idle)))
    }

    @Test
    fun whenOfferForANewDocumentArrivesWhileTranslatedThenItShowsOnceDismissed() {
        val translated = reduce(noOffer, OfferChanged(first), PhaseChanged(translating), PhaseChanged(BannerPhase.Translated(pair)))

        assertEquals(showing(second), reduce(translated, OfferChanged(second), Dismiss(Dismissal.Timeout)))
    }

    @Test
    fun whenTranslatedWithoutRunningProgressThenNothingShows() {
        val dismissed = reduce(noOffer, PhaseChanged(translating), Dismiss(Dismissal.Swipe))

        assertEquals(noOffer, reduce(noOffer, PhaseChanged(BannerPhase.Translated(pair))))
        assertEquals(noOffer, reduce(dismissed, PhaseChanged(BannerPhase.Translated(pair))))
    }

    @Test
    fun whenIdleWithoutProgressThenUnchanged() {
        val offered = reduce(noOffer, OfferChanged(first))

        assertEquals(offered, reduce(offered, PhaseChanged(BannerPhase.Idle)))
        assertEquals(noOffer, reduce(noOffer, PhaseChanged(BannerPhase.Idle)))
    }
}
