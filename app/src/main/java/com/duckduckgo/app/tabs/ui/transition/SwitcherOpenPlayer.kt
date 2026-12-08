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

package com.duckduckgo.app.tabs.ui.transition

import android.animation.TimeAnimator
import android.animation.ValueAnimator
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import android.provider.Settings
import android.view.View
import android.view.ViewOutlineProvider
import android.view.animation.PathInterpolator
import android.widget.ImageView
import com.duckduckgo.app.browser.tabs.transition.SwitcherOpenCapture
import com.duckduckgo.app.browser.tabs.transition.SwitcherOpenMotion
import kotlin.math.roundToInt

class SwitcherOpenPlayer(
    private val backdrop: ImageView,
    private val page: ImageView,
) {

    private var capture: SwitcherOpenCapture? = null
    private var animator: TimeAnimator? = null
    private var reveal: List<View> = emptyList()
    private var onEnd: (() -> Unit)? = null

    private val pageClip = Rect()
    private var pageCornerRadius = 0f
    private val interpolator = PathInterpolator(0.2f, 0f, 0f, 1f)

    init {
        backdrop.scaleType = ImageView.ScaleType.MATRIX
        page.scaleType = ImageView.ScaleType.MATRIX
        page.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(
                view: View,
                outline: Outline,
            ) = outline.setRoundRect(pageClip, pageCornerRadius)
        }
    }

    val isActive: Boolean
        get() = capture != null

    fun cover(capture: SwitcherOpenCapture) {
        finish()
        this.capture = capture
        backdrop.setImageBitmap(capture.window)
        backdrop.alpha = 1f
        backdrop.visibility = View.VISIBLE
        page.setImageBitmap(capture.window)
        page.alpha = 1f
        page.clipToOutline = true
        page.visibility = View.VISIBLE
        val pageRect = RectF(capture.page)
        showPage(pageRect, pageRect, cornerRadius = 0f, clip = null)
    }

    fun zoom(
        target: RectF,
        clip: Rect,
        cornerRadius: Float,
        reveal: List<View>,
        motion: SwitcherOpenMotion,
        onEnd: () -> Unit,
    ) {
        val capture = start(reveal, onEnd) ?: return
        val from = RectF(capture.page)
        run(motion) { fraction ->
            val frame = zoomFrame(interpolator.getInterpolation(fraction), from, target, RectF(clip), cornerRadius)
            showPage(from, frame.pageRect, frame.cornerRadius, frame.clip)
            backdrop.alpha = frame.backdropAlpha
            reveal.forEach { it.alpha = frame.revealAlpha }
        }
    }

    fun fade(
        reveal: List<View>,
        motion: SwitcherOpenMotion,
        onEnd: () -> Unit,
    ) {
        start(reveal, onEnd) ?: return
        run(motion) { fraction ->
            val progress = interpolator.getInterpolation(fraction)
            backdrop.alpha = 1f - progress
            page.alpha = 1f - progress
            reveal.forEach { it.alpha = progress }
        }
    }

    fun finish() {
        animator?.let {
            animator = null
            it.setTimeListener(null)
            it.cancel()
        }
        reveal.forEach { it.alpha = 1f }
        reveal = emptyList()
        capture = null
        listOf(backdrop, page).forEach {
            it.visibility = View.GONE
            it.setImageDrawable(null)
            it.alpha = 1f
        }
        page.clipToOutline = false
        val onEnd = onEnd
        this.onEnd = null
        onEnd?.invoke()
    }

    private fun start(
        reveal: List<View>,
        onEnd: () -> Unit,
    ): SwitcherOpenCapture? {
        this.reveal = reveal
        this.onEnd = onEnd
        val capture = capture
        if (capture == null || !ValueAnimator.areAnimatorsEnabled()) {
            finish()
            return null
        }
        return capture
    }

    private fun run(
        motion: SwitcherOpenMotion,
        applyFrame: (Float) -> Unit,
    ) {
        applyFrame(0f)
        val durationMs = motion.durationMs * animatorDurationScale()
        var elapsedMs = 0f
        val clock = TimeAnimator().also { animator = it }
        clock.setTimeListener { _, _, deltaMs ->
            elapsedMs += deltaMs.coerceAtMost(MAX_FRAME_STEP_MS).toFloat()
            val fraction = (elapsedMs / durationMs).coerceAtMost(1f)
            applyFrame(fraction)
            if (fraction == 1f) finish()
        }
        clock.start()
    }

    private fun showPage(
        source: RectF,
        destination: RectF,
        cornerRadius: Float,
        clip: RectF?,
    ) {
        val offset = IntArray(2).also { page.getLocationInWindow(it) }
        val dx = -offset[0].toFloat()
        val dy = -offset[1].toFloat()
        backdrop.imageMatrix = Matrix().apply { setTranslate(dx, dy) }
        page.imageMatrix = Matrix().apply {
            setRectToRect(source, destination, Matrix.ScaleToFit.FILL)
            postTranslate(dx, dy)
        }
        val visible = RectF(destination).apply { if (clip != null && !intersect(clip)) setEmpty() }
        pageClip.set(
            (visible.left + dx).roundToInt(),
            (visible.top + dy).roundToInt(),
            (visible.right + dx).roundToInt(),
            (visible.bottom + dy).roundToInt(),
        )
        pageCornerRadius = cornerRadius
        page.invalidateOutline()
        page.invalidate()
    }

    private fun animatorDurationScale(): Float =
        if (Build.VERSION.SDK_INT >= 33) {
            ValueAnimator.getDurationScale()
        } else {
            Settings.Global.getFloat(page.context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }

    private companion object {
        const val MAX_FRAME_STEP_MS = 20L
    }
}
