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

package com.duckduckgo.app.browser.newtab

import android.view.View
import com.duckduckgo.app.browser.nativeinput.CardSlide
import java.util.WeakHashMap

/**
 * While the input card slides between the top and the bottom, the New Tab Page's sections and logo are laid out at
 * their new places at once. Rather than be seen jumping there, or under the passing card, each fades out as the slide
 * starts, stays hidden while the card travels, and fades back in once the card is at rest: when its slide has actually
 * ended, however long a late re-target made it, not after a set time.
 */
internal object PlacementFade {
    private val fading = WeakHashMap<View, Unit>()

    /**
     * Fades [view] out and back in around the card's slide. [comesBack] is asked once, as the card comes to rest,
     * whether it should fade back in; [onLanded] hears the answer.
     */
    fun start(view: View, comesBack: () -> Boolean = { true }, onLanded: (shown: Boolean) -> Unit = {}) {
        fading[view] = Unit
        ViewFade.fadeTo(view, alpha = 0f, durationMs = FADE_OUT_MS) {
            ViewFade.fadeTo(
                view,
                alpha = 1f,
                durationMs = FADE_IN_MS,
                after = { !CardSlide.isAnyRunning() },
                onStart = {
                    val shown = comesBack()
                    onLanded(shown)
                    if (!shown) fading.remove(view)
                    shown
                },
                onEnd = { fading.remove(view) },
            )
        }
    }

    /** Stops a fade and shows [view] as it rests, for a change made without animation. */
    fun cancel(view: View) {
        fading.remove(view)
        ViewFade.snap(view, 1f)
    }

    fun isFading(view: View): Boolean = fading.containsKey(view)
}

// Quick out as the card sets off; back in once it is at rest, never while it still passes over.
internal const val FADE_OUT_MS = 90L
internal const val FADE_IN_MS = 140L
