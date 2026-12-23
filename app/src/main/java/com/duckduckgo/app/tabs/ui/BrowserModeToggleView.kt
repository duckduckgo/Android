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

package com.duckduckgo.app.tabs.ui

import android.content.Context
import android.util.AttributeSet
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View.MeasureSpec
import android.view.ViewConfiguration
import android.widget.FrameLayout
import androidx.appcompat.widget.TooltipCompat
import androidx.core.view.doOnAttach
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import androidx.lifecycle.findViewTreeLifecycleOwner
import com.duckduckgo.app.browser.R
import com.duckduckgo.app.browser.databinding.ViewBrowserModeToggleBinding
import com.duckduckgo.browser.ui.PulseAnimation
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.common.ui.view.toPx
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Segmented pill toggle that lets the user switch between [BrowserMode.FIRE] (left)
 * and [BrowserMode.REGULAR] (right). The white "raised" selection indicator slides
 * between segments — either on tap, or by direct horizontal drag (snaps to nearest
 * side on release).
 *
 * Programmatic state updates via [setMode] / [setRegularTabCount] never fire the
 * change listener — only user interactions do.
 */
class BrowserModeToggleView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr) {

    private val binding: ViewBrowserModeToggleBinding =
        ViewBrowserModeToggleBinding.inflate(LayoutInflater.from(context), this)

    private val nominalSegmentWidthPx: Int =
        resources.getDimensionPixelSize(R.dimen.browserModeToggleSegmentWidth)

    // The regular segment is wider than the Fire segment when it shows the full label.
    private var effectiveSegmentWidthPx: Int = nominalSegmentWidthPx
    private var regularSegmentWidthPx: Int = nominalSegmentWidthPx

    private var regularTabCount = 0
    private var showsLabel = false

    private val minSegmentWidthPx: Int = MIN_SEGMENT_WIDTH_DP.toPx()

    private val touchSlop: Int = ViewConfiguration.get(context).scaledTouchSlop

    private var listener: ((BrowserMode, fromDrag: Boolean) -> Unit)? = null
    private var currentMode: BrowserMode? = null

    private var dragging = false
    private var initialTouchX = 0f
    private var initialIndicatorX = 0f
    private var indicatorSliding = false

    private var pulseAnimation: PulseAnimation? = null

    init {
        setBackgroundResource(R.drawable.background_browser_mode_toggle)

        val pad = resources.getDimensionPixelSize(com.duckduckgo.mobile.android.R.dimen.keyline_0)
        setPadding(pad, pad, pad, pad)
        clipChildren = false
        clipToPadding = false
        elevation = OUTER_ELEVATION_DP.toPx(context).toFloat()

        binding.fireSegment.setOnClickListener { dispatchToggle() }
        binding.regularSegment.setOnClickListener { dispatchToggle() }

        // Long-pressing shows the label as a tooltip and consumes the press, so it no longer toggles the mode.
        TooltipCompat.setTooltipText(binding.fireSegment, binding.fireSegment.contentDescription)
        TooltipCompat.setTooltipText(binding.regularSegment, binding.regularSegment.contentDescription)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.UNSPECIFIED) {
            val available = MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight
            val labelledSegmentWidth = if (showsLabel) labelledSegmentWidth() else nominalSegmentWidthPx
            val fitsLabel = nominalSegmentWidthPx + labelledSegmentWidth <= available
            val effective = nominalSegmentWidthPx.coerceAtMost((available / 2).coerceAtLeast(minSegmentWidthPx))
            if (showsLabel) updateLabel(if (fitsLabel) fullLabel() else regularTabCount.toString())
            regularSegmentWidthPx = if (fitsLabel) labelledSegmentWidth else effective
            binding.regularSegment.layoutParams.width = regularSegmentWidthPx
            if (effective != effectiveSegmentWidthPx) {
                effectiveSegmentWidthPx = effective
                for (segment in listOf(binding.fireSegment, binding.selectionIndicator)) {
                    segment.layoutParams.width = effective
                }
                // An in-flight slide targets coordinates from the old width — clamp it onto
                // the new track and replay it, otherwise just snap to the resting position.
                val slideTarget = if (indicatorSliding) currentMode else null
                binding.selectionIndicator.animate().cancel()
                indicatorSliding = false
                if (slideTarget != null) {
                    binding.selectionIndicator.translationX =
                        binding.selectionIndicator.translationX.coerceIn(0f, effectiveSegmentWidthPx.toFloat())
                    animateIndicatorTo(slideTarget, animated = true)
                } else {
                    binding.selectionIndicator.translationX = indicatorTargetX(currentMode)
                }
            }
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        updateIndicatorWidth()
    }

    private fun updateIndicatorWidth() {
        val progress = (binding.selectionIndicator.translationX / effectiveSegmentWidthPx).coerceIn(0f, 1f)
        val width = effectiveSegmentWidthPx + ((regularSegmentWidthPx - effectiveSegmentWidthPx) * progress).roundToInt()
        binding.selectionIndicator.right = binding.selectionIndicator.left + width
    }

    private fun fullLabel(): String = resources.getQuantityString(R.plurals.tabSwitcherTitle, regularTabCount, regularTabCount)

    private fun labelledSegmentWidth(): Int {
        val textWidth = ceil(binding.regularTabLabel.paint.measureText(fullLabel())).toInt()
        return (textWidth + 2 * LABEL_HORIZONTAL_PADDING_DP.toPx(context)).coerceAtLeast(nominalSegmentWidthPx)
    }

    private fun updateLabel(label: String) {
        if (binding.regularTabLabel.text.toString() != label) binding.regularTabLabel.text = label
    }

    fun setMode(mode: BrowserMode) {
        if (mode == currentMode) return
        val previous = currentMode
        currentMode = mode
        animateIndicatorTo(mode, animated = previous != null)
    }

    /** @param asLabel shows "9 Tabs" instead of a tab icon with the number in it, or just the number when there is no room. */
    fun setRegularTabCount(count: Int, asLabel: Boolean = false) {
        binding.regularTabLabel.isVisible = asLabel
        binding.regularTabIcon.isVisible = !asLabel
        binding.regularTabCount.isVisible = !asLabel
        if (count != regularTabCount || asLabel != showsLabel) {
            regularTabCount = count
            showsLabel = asLabel
            binding.regularTabLabel.requestLayout()
        }

        val isInfinite = count >= INFINITE_TAB_COUNT_THRESHOLD
        binding.regularTabCount.apply {
            text = if (isInfinite) {
                context.getString(R.string.browserModeToggleTabCountInfinite)
            } else {
                count.toString()
            }
            setTextSize(
                TypedValue.COMPLEX_UNIT_SP,
                if (isInfinite) INFINITE_TEXT_SIZE_SP else DIGIT_TEXT_SIZE_SP,
            )
            translationY = if (isInfinite) -INFINITE_VERTICAL_SHIFT_DP.toPx(context).toFloat() else 0f
        }
    }

    fun setOnModeChangedListener(listener: (BrowserMode, fromDrag: Boolean) -> Unit) {
        this.listener = listener
    }

    fun setFireSegmentHighlighted(highlighted: Boolean) {
        if (highlighted) {
            doOnAttach {
                val owner = findViewTreeLifecycleOwner() ?: return@doOnAttach
                val pulse = pulseAnimation ?: PulseAnimation(owner).also { pulseAnimation = it }
                if (!pulse.isActive) {
                    binding.fireSegmentIcon.doOnLayout {
                        pulse.playOn(it)
                        val segment = binding.fireSegment
                        segment.measure(
                            MeasureSpec.makeMeasureSpec(segment.width, MeasureSpec.EXACTLY),
                            MeasureSpec.makeMeasureSpec(segment.height, MeasureSpec.EXACTLY),
                        )
                        segment.layout(segment.left, segment.top, segment.right, segment.bottom)
                    }
                }
            }
        } else {
            pulseAnimation?.stop()
        }
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                initialTouchX = ev.x
                initialIndicatorX = binding.selectionIndicator.translationX
                dragging = false
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging && abs(ev.x - initialTouchX) > touchSlop) {
                    dragging = true
                    parent?.requestDisallowInterceptTouchEvent(true)
                    return true
                }
            }
        }
        return super.onInterceptTouchEvent(ev)
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (!dragging) return super.onTouchEvent(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                val candidate = initialIndicatorX + (ev.x - initialTouchX)
                binding.selectionIndicator.translationX =
                    candidate.coerceIn(0f, effectiveSegmentWidthPx.toFloat())
                updateIndicatorWidth()
                return true
            }
            MotionEvent.ACTION_UP -> {
                val finalX = binding.selectionIndicator.translationX
                val snappedMode =
                    if (finalX < effectiveSegmentWidthPx / 2f) BrowserMode.FIRE else BrowserMode.REGULAR
                dragging = false

                if (snappedMode != currentMode) {
                    // Let the ViewModel publish the change; setMode arrives via the flow
                    // and finishes the animation. Don't pre-animate here — keeps a single
                    // source of truth and avoids a snap-and-jump if the switch is vetoed.
                    listener?.invoke(snappedMode, true)
                } else {
                    // No mode change — snap the indicator back to the current segment.
                    animateIndicatorTo(snappedMode, animated = true)
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                // Gesture was interrupted (focus loss, multi-touch, parent intercept) —
                // not a user-completed selection. Revert to the current mode without
                // firing the listener.
                dragging = false
                currentMode?.let { animateIndicatorTo(it, animated = true) }
                return true
            }
        }
        return super.onTouchEvent(ev)
    }

    private fun indicatorTargetX(mode: BrowserMode?): Float = when (mode) {
        BrowserMode.REGULAR -> effectiveSegmentWidthPx.toFloat()
        BrowserMode.FIRE, null -> 0f
    }

    private fun animateIndicatorTo(mode: BrowserMode, animated: Boolean) {
        val targetX = indicatorTargetX(mode)
        if (animated) {
            indicatorSliding = true
            binding.selectionIndicator.animate()
                .translationX(targetX)
                .setDuration(SLIDE_DURATION_MS)
                .setInterpolator(FastOutSlowInInterpolator())
                .setUpdateListener { updateIndicatorWidth() }
                .withEndAction { indicatorSliding = false }
                .start()
        } else {
            indicatorSliding = false
            binding.selectionIndicator.translationX = targetX
            updateIndicatorWidth()
        }
    }

    private fun dispatchToggle() {
        val target = when (currentMode) {
            BrowserMode.FIRE -> BrowserMode.REGULAR
            BrowserMode.REGULAR, null -> BrowserMode.FIRE
        }
        listener?.invoke(target, false)
    }

    private companion object {
        const val OUTER_ELEVATION_DP = 4
        const val SLIDE_DURATION_MS = 220L
        const val INFINITE_TAB_COUNT_THRESHOLD = 100
        const val DIGIT_TEXT_SIZE_SP = 12f
        const val INFINITE_TEXT_SIZE_SP = 13f
        const val INFINITE_VERTICAL_SHIFT_DP = 1
        const val LABEL_HORIZONTAL_PADDING_DP = 16

        // 32dp floor keeps the icon + tab count usable on extreme-narrow windows (<300dp).
        const val MIN_SEGMENT_WIDTH_DP = 32
    }
}
