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

import com.duckduckgo.pagetranslation.impl.pixels.PageTranslationPixels
import com.duckduckgo.pagetranslation.impl.pixels.TranslationEntry
import com.duckduckgo.pagetranslation.impl.session.TabTranslation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

/**
 * Drives one banner view. The timer of an offer or of a finished run only runs while the banner is on screen, so it waits while
 * the host hides the container. Progress stays until the work ends, and a finished phase holds a full ring for [fillMillis] so the
 * indicator's animation visibly completes before the next phase replaces it.
 */
class BannerController(
    private val progressSource: BannerProgressSource,
    private val tabTranslation: TabTranslation,
    private val pixels: PageTranslationPixels,
    private val timeoutMillis: Long,
    private val translatedMillis: Long = DEFAULT_TRANSLATED_MILLIS,
    private val fillMillis: Long = DEFAULT_FILL_MILLIS,
    private val offerDelayMillis: Long,
) {
    private val _state = MutableStateFlow<BannerState>(BannerState.Hidden(HiddenReason.NoOffer()))
    val state: StateFlow<BannerState> = _state

    private val _progress = MutableStateFlow(0f)
    val progress: StateFlow<Float> = _progress

    private val onScreen = MutableStateFlow(false)

    private val interacting = MutableStateFlow(false)

    private var lastShownDocument: Long? = null

    private var filling = false

    private var sourceProgress = 0f

    fun setOnScreen(value: Boolean) {
        onScreen.value = value
        recordOfferImpression()
    }

    private fun recordOfferImpression() {
        val offer = ((state.value as? BannerState.Showing)?.content as? BannerContent.Offer)?.offer ?: return
        if (!onScreen.value || offer.document == lastShownDocument) return
        lastShownDocument = offer.document
        pixels.offerBannerShown()
    }

    /**
     * While the user touches or drags the banner the timer is paused, and it restarts in full on release.
     */
    fun setInteracting(value: Boolean) {
        interacting.value = value
    }

    suspend fun run() = coroutineScope {
        launch {
            tabTranslation.bannerOffer.collectLatest { offer ->
                if (offer != null) {
                    reduce(BannerEvent.OfferChanged(null))
                    delay(offerDelayMillis.milliseconds - offer.loadedAt.elapsedNow())
                    if (!tabTranslation.isCurrentBannerOffer(offer)) return@collectLatest
                }
                reduce(BannerEvent.OfferChanged(offer))
            }
        }
        launch {
            progressSource.phase.collect { phase ->
                if (isHandover(phase)) {
                    filling = true
                    _progress.value = 1f
                    try {
                        delay(fillMillis.milliseconds)
                    } finally {
                        filling = false
                    }
                }
                reduce(BannerEvent.PhaseChanged(phase))
                _progress.value = sourceProgress
            }
        }
        launch {
            progressSource.progress.collect {
                sourceProgress = it

                // the next phase's progress arrives before the phase itself, so a shown ring waits for the phase change to drop
                val ringShown = (state.value as? BannerState.Showing)?.content is BannerContent.Progress
                if (!filling && (it >= _progress.value || !ringShown)) _progress.value = it
            }
        }
        launch {
            val timed = state.map { ((it as? BannerState.Showing)?.content)?.takeIf { content -> content !is BannerContent.Progress } }
            combine(timed, onScreen, interacting) { content, visible, touched ->
                content.takeIf { visible && !touched }
            }
                .distinctUntilChanged()
                .collectLatest { content ->
                    if (content != null) {
                        delay((if (content is BannerContent.Translated) translatedMillis else timeoutMillis).milliseconds)
                        reduce(BannerEvent.Dismiss(Dismissal.Timeout))
                    }
                }
        }
    }

    fun onTranslate() {
        val content = (state.value as? BannerState.Showing)?.content as? BannerContent.Offer ?: return
        reduce(BannerEvent.Dismiss(Dismissal.Translate))
        tabTranslation.translate(content.pair, TranslationEntry.Banner)
    }

    fun onDismiss(by: Dismissal) {
        reduce(BannerEvent.Dismiss(by))
    }

    private fun isHandover(phase: BannerPhase): Boolean = when ((state.value as? BannerState.Showing)?.content) {
        is BannerContent.Downloading -> phase is BannerPhase.Translating
        is BannerContent.Translating -> phase is BannerPhase.Translated
        else -> false
    }

    private fun reduce(event: BannerEvent) {
        val previous = state.value
        val next = BannerStateMachine.reduce(previous, event)
        _state.value = next
        recordOfferImpression()
        val dismissed = (next as? BannerState.Hidden)?.reason as? HiddenReason.Dismissed
        if (previous != next && dismissed != null) {
            pixels.offerBannerDismissed(dismissed.by)
            val declined = (previous as? BannerState.Showing)?.content as? BannerContent.Offer
            if (declined != null && dismissed.by != Dismissal.Translate) tabTranslation.onBannerDeclined(declined.offer)
        }
    }

    private companion object {
        const val DEFAULT_TRANSLATED_MILLIS = 2_000L
        const val DEFAULT_FILL_MILLIS = 600L
    }
}
