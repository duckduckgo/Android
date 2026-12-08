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

import android.animation.TimeInterpolator
import android.os.SystemClock
import android.view.View
import android.view.ViewTreeObserver
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.LinearInterpolator
import java.util.WeakHashMap

/**
 * The New Tab Page's one alpha fade: a view's alpha runs to a target over a duration, advanced on each frame's
 * pre-draw, so it follows the frames the page is actually drawn in. A fade can wait for a gate ([after]) before it
 * starts and drop itself when it does ([onStart] returning false); a new fade on a view replaces the running one, from
 * wherever its alpha is, and one started as another ends runs from that same frame. A view off the window gets its
 * target at once.
 */
internal object ViewFade {
    val LINEAR: TimeInterpolator = LinearInterpolator()
    val EASED: TimeInterpolator = AccelerateDecelerateInterpolator()

    private val running = WeakHashMap<View, Driver>()

    fun fadeTo(
        view: View,
        alpha: Float,
        durationMs: Long,
        interpolator: TimeInterpolator = LINEAR,
        after: (() -> Boolean)? = null,
        onStart: () -> Boolean = { true },
        onEnd: () -> Unit = {},
    ) {
        val tween = Tween(alpha, durationMs, interpolator, after, onStart, onEnd)
        // Timed from now, not from the next drawn frame: the first frame after a placement change can come late, and
        // starting from it would draw the new layout fully shown for that long.
        if (after == null) tween.startAt(SystemClock.uptimeMillis(), view.alpha)
        val driver = running[view]
        if (driver != null) {
            driver.replace(tween)
            return
        }
        if (!view.isAttachedToWindow) {
            if (!onStart()) return
            view.alpha = alpha
            onEnd()
            return
        }
        running[view] = Driver(view, tween).also { it.begin() }
    }

    /** Stops any fade on [view] and sets its [alpha], without the fade's end action. */
    fun snap(view: View, alpha: Float) {
        running.remove(view)?.stop()
        view.alpha = alpha
    }

    /** The alpha a running fade on [view] is heading to, or null when none is (or it still waits for its gate). */
    fun target(view: View): Float? = running[view]?.target()

    fun isFading(view: View): Boolean = running.containsKey(view)

    private class Tween(
        val to: Float,
        val durationMs: Long,
        val interpolator: TimeInterpolator,
        val after: (() -> Boolean)?,
        val onStart: () -> Boolean,
        val onEnd: () -> Unit,
    ) {
        var from = 0f
        var startTime = -1L
        var started = false

        // The driver's frame it was handed over in; its gate is first asked on a later frame.
        var handedOverInFrame = -1

        fun startAt(time: Long, alpha: Float) {
            startTime = time
            from = alpha
        }
    }

    private class Driver(private val view: View, private var tween: Tween) {
        // The observer the step was added to: a detached view hands out a temporary one, merged into the window's on attach.
        private val observer: ViewTreeObserver = view.viewTreeObserver
        private var replaced = false
        private var frame = 0
        val step = ViewTreeObserver.OnPreDrawListener {
            advance(SystemClock.uptimeMillis())
            true
        }

        fun target(): Float? = tween.takeIf { it.after == null || it.started }?.to

        fun begin() {
            observer.addOnPreDrawListener(step)
            view.postInvalidateOnAnimation()
        }

        fun replace(next: Tween) {
            next.handedOverInFrame = frame
            tween = next
            replaced = true
            view.postInvalidateOnAnimation()
        }

        private fun advance(now: Long) {
            frame++
            do {
                replaced = false
                step(now)
            } while (replaced)
        }

        // Advances the current fade by a frame; its end action may hand over to the next one.
        private fun step(now: Long) {
            val current = tween
            if (!current.started) {
                // A gate asked in the frame its fade was handed over in could miss what that frame is still setting
                // off, such as the card's slide starting later in the same pre-draw.
                if (current.after != null && (frame <= current.handedOverInFrame || current.after.invoke() == false)) {
                    view.postInvalidateOnAnimation()
                    return
                }
                current.started = true
                if (!current.onStart()) {
                    if (tween === current) finishDriver()
                    return
                }
                if (current.startTime < 0) current.startAt(now, view.alpha)
            }
            val fraction = if (current.durationMs <= 0) 1f else ((now - current.startTime).toFloat() / current.durationMs).coerceIn(0f, 1f)
            view.alpha = current.from + (current.to - current.from) * current.interpolator.getInterpolation(fraction)
            if (fraction < 1f) {
                view.postInvalidateOnAnimation()
                return
            }
            current.onEnd()
            if (tween === current) finishDriver()
        }

        private fun finishDriver() {
            stop()
            if (running[view] === this) running.remove(view)
        }

        fun stop() {
            if (observer.isAlive) observer.removeOnPreDrawListener(step)
            view.viewTreeObserver.removeOnPreDrawListener(step)
        }
    }
}
