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

import com.duckduckgo.pagetranslation.impl.language.LanguagePair
import com.duckduckgo.pagetranslation.impl.offer.BannerOffer

sealed interface BannerState {
    data class Showing(val content: BannerContent) : BannerState

    data class Hidden(val reason: HiddenReason) : BannerState
}

/**
 * What a showing banner displays: an offer to translate, the progress of a run, or that a run finished. All concern a single
 * language [pair].
 */
sealed interface BannerContent {
    /**
     * The language pair the content is about.
     */
    val pair: LanguagePair

    data class Offer(val offer: BannerOffer) : BannerContent {
        override val pair get() = offer.pair
    }

    /**
     * A translation run. [offerDocument] is the document of the offer it came from, if any, so that offer is not shown again once the run
     * ends. [latestOffer] is the newest offer that arrived meanwhile, shown when the run ends unless it is for [offerDocument].
     */
    sealed interface Progress : BannerContent {
        val offerDocument: Long?
        val latestOffer: BannerOffer?

        /**
         * Returns a copy of the same progress with [latestOffer] replaced by [offer], which may be null.
         */
        fun withLatestOffer(offer: BannerOffer?): Progress = when (this) {
            is Downloading -> copy(latestOffer = offer)
            is Translating -> copy(latestOffer = offer)
        }
    }

    data class Downloading(
        override val pair: LanguagePair,
        val sizeBytes: Long?,
        override val offerDocument: Long? = null,
        override val latestOffer: BannerOffer? = null,
    ) : Progress

    data class Translating(
        override val pair: LanguagePair,
        override val offerDocument: Long? = null,
        override val latestOffer: BannerOffer? = null,
    ) : Progress

    /**
     * The run that came from [offerDocument] finished translating the page, shown briefly before the banner ends the run.
     */
    data class Translated(
        override val pair: LanguagePair,
        val offerDocument: Long?,
        val latestOffer: BannerOffer?,
    ) : BannerContent
}

sealed interface HiddenReason {
    /**
     * No offer, or the source suppressed it. [lastShown] is the document of the banner that was showing, so the same document is not offered again.
     */
    data class NoOffer(val lastShown: Long? = null) : HiddenReason

    /**
     * Dismissed on the page identified by [document]. It stays dismissed until a new page load brings a new document.
     */
    data class Dismissed(val document: Long, val by: Dismissal) : HiddenReason

    /**
     * Dismissed while a run was in progress. The work carries on, and the banner stays hidden until the run ends.
     */
    data class ProgressDismissed(val offerDocument: Long?, val latestOffer: BannerOffer?, val by: Dismissal) : HiddenReason
}

enum class Dismissal {
    Timeout,
    Swipe,
    AccessibilityAction,
    Translate,
}

/**
 * What the translation session is doing for the tab, as far as the banner cares. Exactly one phase applies at a time.
 */
sealed interface BannerPhase {
    /**
     * Neither downloading nor translating.
     */
    data object Idle : BannerPhase

    /**
     * The language pack for [pair] is downloading. [sizeBytes] is its total size, or null when the manifest does not know it.
     */
    data class Downloading(val pair: LanguagePair, val sizeBytes: Long?) : BannerPhase

    /**
     * The page is being translated for [pair].
     */
    data class Translating(val pair: LanguagePair) : BannerPhase

    /**
     * The page is shown translated into [pair].
     */
    data class Translated(val pair: LanguagePair) : BannerPhase
}

sealed interface BannerEvent {
    data class OfferChanged(val offer: BannerOffer?) : BannerEvent

    data class PhaseChanged(val phase: BannerPhase) : BannerEvent

    data class Dismiss(val by: Dismissal) : BannerEvent
}

object BannerStateMachine {

    fun reduce(
        state: BannerState,
        event: BannerEvent,
    ): BannerState = when (event) {
        is BannerEvent.OfferChanged -> onOfferChanged(state, event.offer)
        is BannerEvent.PhaseChanged -> onPhaseChanged(state, event.phase)
        is BannerEvent.Dismiss -> onDismiss(state, event.by)
    }

    private fun onOfferChanged(
        state: BannerState,
        offer: BannerOffer?,
    ): BannerState = when {
        state is BannerState.Showing && state.content is BannerContent.Progress ->
            BannerState.Showing(state.content.withLatestOffer(offer))
        state is BannerState.Showing && state.content is BannerContent.Translated ->
            BannerState.Showing(state.content.copy(latestOffer = offer))
        state is BannerState.Hidden && state.reason is HiddenReason.ProgressDismissed ->
            BannerState.Hidden(state.reason.copy(latestOffer = offer))
        offer == null -> if (state is BannerState.Showing) BannerState.Hidden(HiddenReason.NoOffer(state.offerDocument())) else state
        state is BannerState.Hidden && state.reason.isAlreadyHandled(offer) -> state
        state is BannerState.Showing && state.content == BannerContent.Offer(offer) -> state
        else -> BannerState.Showing(BannerContent.Offer(offer))
    }

    private fun onPhaseChanged(
        state: BannerState,
        phase: BannerPhase,
    ): BannerState = when (phase) {
        // the page is no longer translated, such as after showing the original, so its check would be wrong
        BannerPhase.Idle -> if (state is BannerState.Showing && state.content is BannerContent.Translated) {
            endRun(state.content.offerDocument, state.content.latestOffer)
        } else {
            endRun(state)
        }
        is BannerPhase.Translated -> if (state is BannerState.Showing && state.content is BannerContent.Progress) {
            BannerState.Showing(BannerContent.Translated(phase.pair, state.content.offerDocument, state.content.latestOffer))
        } else {
            endRun(state)
        }
        is BannerPhase.Downloading -> progress(
            state,
            BannerContent.Downloading(phase.pair, phase.sizeBytes, state.offerDocument(), state.latestOffer()),
        )
        is BannerPhase.Translating -> progress(state, BannerContent.Translating(phase.pair, state.offerDocument(), state.latestOffer()))
    }

    private fun endRun(state: BannerState): BannerState = when {
        state is BannerState.Showing && state.content is BannerContent.Progress -> endRun(state.content.offerDocument, state.content.latestOffer)
        state is BannerState.Hidden && state.reason is HiddenReason.ProgressDismissed -> endRun(
            state.reason.offerDocument,
            state.reason.latestOffer,
        )
        else -> state
    }

    private fun endRun(
        offerDocument: Long?,
        latestOffer: BannerOffer?,
    ): BannerState =
        if (latestOffer != null && latestOffer.document != offerDocument) {
            BannerState.Showing(BannerContent.Offer(latestOffer))
        } else {
            BannerState.Hidden(HiddenReason.NoOffer(offerDocument))
        }

    private fun progress(
        state: BannerState,
        content: BannerContent.Progress,
    ): BannerState = if (state is BannerState.Hidden && state.reason is HiddenReason.ProgressDismissed) state else BannerState.Showing(content)

    private fun onDismiss(
        state: BannerState,
        by: Dismissal,
    ): BannerState = when {
        state !is BannerState.Showing -> state
        state.content is BannerContent.Translated -> endRun(state.content.offerDocument, state.content.latestOffer)
        state.content is BannerContent.Progress -> BannerState.Hidden(
            HiddenReason.ProgressDismissed(state.content.offerDocument, state.content.latestOffer, by),
        )
        else -> BannerState.Hidden(HiddenReason.Dismissed(state.offerDocument()!!, by))
    }

    private fun BannerState.latestOffer(): BannerOffer? = when (this) {
        is BannerState.Showing -> when (content) {
            is BannerContent.Offer -> content.offer
            is BannerContent.Progress -> content.latestOffer
            is BannerContent.Translated -> content.latestOffer
        }
        is BannerState.Hidden -> (reason as? HiddenReason.ProgressDismissed)?.latestOffer
    }

    private fun BannerState.offerDocument(): Long? = when (this) {
        is BannerState.Showing -> when (content) {
            is BannerContent.Offer -> content.offer.document
            is BannerContent.Progress -> content.offerDocument
            is BannerContent.Translated -> content.offerDocument
        }
        is BannerState.Hidden -> when (reason) {
            is HiddenReason.NoOffer -> reason.lastShown
            is HiddenReason.Dismissed -> reason.document
            is HiddenReason.ProgressDismissed -> reason.offerDocument
        }
    }

    private fun HiddenReason.isAlreadyHandled(offer: BannerOffer) = when (this) {
        is HiddenReason.Dismissed -> document == offer.document
        is HiddenReason.NoOffer -> lastShown == offer.document
        is HiddenReason.ProgressDismissed -> offerDocument == offer.document
    }
}
