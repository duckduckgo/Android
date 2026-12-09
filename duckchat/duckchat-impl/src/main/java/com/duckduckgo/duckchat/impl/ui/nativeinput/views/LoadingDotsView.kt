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

package com.duckduckgo.duckchat.impl.ui.nativeinput.views

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.core.graphics.ColorUtils
import com.duckduckgo.common.ui.view.getColorFromAttr
import com.duckduckgo.common.ui.view.toPx
import com.duckduckgo.mobile.android.R as CommonR

/** Three dots whose opacity runs from left to right, looping while the view is visible. */
class LoadingDotsView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    private val radius = DOT_RADIUS_DP.toPx().toFloat()
    private val spacing = DOT_SPACING_DP.toPx().toFloat()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ColorUtils.setAlphaComponent(context.getColorFromAttr(CommonR.attr.daxColorPrimaryIcon), 0xFF)
    }
    private var phase = 0f

    private val animator = ValueAnimator.ofFloat(0f, ALPHAS.size.toFloat()).apply {
        duration = CYCLE_MILLIS
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            phase = it.animatedValue as Float
            invalidate()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = (spacing * (ALPHAS.size - 1) + radius * 2).toInt() + paddingLeft + paddingRight
        val height = (radius * 2).toInt() + paddingTop + paddingBottom
        setMeasuredDimension(resolveSize(width, widthMeasureSpec), resolveSize(height, heightMeasureSpec))
    }

    internal val isAnimating: Boolean get() = animator.isStarted

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        when {
            !isVisible -> animator.cancel()
            !animator.isStarted -> animator.start()
        }
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val centerX = width / 2f
        val centerY = height / 2f
        for (dot in ALPHAS.indices) {
            paint.alpha = (dotAlpha(phase, dot) * 0xFF).toInt()
            canvas.drawCircle(centerX + (dot - ALPHAS.size / 2) * spacing, centerY, radius, paint)
        }
    }

    internal companion object {
        // Opacities of the leading dot and the two behind it, from the design.
        private val ALPHAS = floatArrayOf(0.24f, 0.16f, 0.09f)
        private const val DOT_RADIUS_DP = 3
        private const val DOT_SPACING_DP = 12
        private const val CYCLE_MILLIS = 900L

        /** The opacity of [dot] at [phase], which runs from 0 to the number of dots: the dot at [phase] leads. */
        fun dotAlpha(phase: Float, dot: Int): Float {
            val step = ((phase - dot) % ALPHAS.size + ALPHAS.size) % ALPHAS.size
            val from = step.toInt()
            val to = (from + 1) % ALPHAS.size
            return ALPHAS[from] + (ALPHAS[to] - ALPHAS[from]) * (step - from)
        }
    }
}
