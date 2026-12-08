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

package com.duckduckgo.app.browser.nativeinput

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewTreeObserver
import android.view.animation.AccelerateDecelerateInterpolator
import java.util.WeakHashMap

/**
 * The view's top in its window's coordinates, translations and scrolling included, without the whole-pixel rounding of
 * getLocationInWindow: rounded positions of moving views make whatever follows them wobble by a pixel.
 */
internal fun exactWindowTop(view: View): Float {
    var top = 0f
    var current: View = view
    while (true) {
        top += current.top + current.translationY
        val parent = current.parent as? View ?: return top
        top -= parent.scrollY
        current = parent
    }
}

/**
 * Slides [view] by translation from [offset] above (negative) or below its resting place to rest, over the card's
 * slide, following its resting place on screen if the layout or an ancestor moves it meanwhile, then calls [onEnd].
 */
internal fun slideToRestOnScreen(view: View, offset: Float, onEnd: () -> Unit = {}) {
    CardSlide.cancel(view)
    CardSlide.start(view, offset, onEnd) { exactWindowTop(view) - view.translationY }
}

/**
 * The input card's slide: its translation runs from [offset] to zero, advanced on each frame's pre-draw. Each frame it
 * checks where the card rests now ([base]); when that moved (the bottom pinning settling, the keyboard), the remaining
 * offset absorbs the move, so the card keeps its place on screen and the rest of the slide carries it to the new spot.
 *
 * Its end action can carry the rest of a close, so it always runs: a card that is not drawn (detached, not laid out,
 * hidden) jumps to rest at once, and one that stops being drawn mid-slide is finished by a timeout.
 */
internal class CardSlide private constructor(
    private val child: View,
    private var offset: Float,
    private val onEnd: () -> Unit,
    private val base: () -> Float,
) {
    private var startTime = -1L
    private var progress = 0f
    private var lastBase = base()
    private val step = ViewTreeObserver.OnPreDrawListener {
        advance()
        true
    }

    // The observer the step was added to: a detached view hands out a temporary one, merged into the window's on attach.
    private val observer: ViewTreeObserver = child.viewTreeObserver

    private val timeout = Runnable {
        if (running[child] === this) {
            finish()
            onEnd()
        }
    }

    private fun advance() {
        val now = SystemClock.uptimeMillis()
        if (startTime < 0) startTime = now
        val currentBase = base()
        val moved = currentBase - lastBase
        lastBase = currentBase
        val remainingBefore = 1f - progress
        if (moved != 0f && remainingBefore > 0f) offset -= moved / remainingBefore
        val timeFraction = ((now - startTime).toFloat() / RealNativeInputAnimator.ANIMATION_DURATION_MS).coerceIn(0f, 1f)
        progress = INTERPOLATOR.getInterpolation(timeFraction)
        child.translationY = offset * (1f - progress)
        if (timeFraction >= 1f) {
            finish()
            onEnd()
        } else {
            child.postInvalidateOnAnimation()
        }
    }

    private fun finish() {
        mainHandler.removeCallbacks(timeout)
        if (observer.isAlive) observer.removeOnPreDrawListener(step)
        child.viewTreeObserver.removeOnPreDrawListener(step)
        child.translationY = 0f
        if (running[child] === this) running.remove(child)
    }

    companion object {
        private val INTERPOLATOR = AccelerateDecelerateInterpolator()

        // Well past the slide's own length, so it only ends a slide whose frames stopped coming.
        private const val TIMEOUT_DURATIONS = 3
        private val mainHandler = Handler(Looper.getMainLooper())
        private val running = WeakHashMap<View, CardSlide>()

        fun start(child: View, offset: Float, onEnd: () -> Unit = {}, base: () -> Float) {
            if (!canDraw(child)) {
                child.translationY = 0f
                mainHandler.post(onEnd)
                return
            }
            val slide = CardSlide(child, offset, onEnd, base)
            running[child] = slide
            child.translationY = offset
            slide.observer.addOnPreDrawListener(slide.step)
            mainHandler.postDelayed(slide.timeout, RealNativeInputAnimator.ANIMATION_DURATION_MS * TIMEOUT_DURATIONS)
            child.postInvalidateOnAnimation()
        }

        private fun canDraw(child: View): Boolean = child.isAttachedToWindow && child.isLaidOut && child.isShown

        /** Stops [child]'s slide, leaving it at rest, without calling its end action. */
        fun cancel(child: View) {
            running.remove(child)?.finish()
        }

        /** Whether [child] is on its way to rest. */
        fun isRunning(child: View): Boolean = running.containsKey(child)

        /** Whether any view is still on its way to rest: the input card moving. */
        fun isAnyRunning(): Boolean = running.isNotEmpty()
    }
}
