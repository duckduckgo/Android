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

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.LayoutTransition
import android.animation.ValueAnimator
import android.graphics.PointF
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import com.duckduckgo.app.browser.R
import com.duckduckgo.di.scopes.FragmentScope
import com.google.android.material.card.MaterialCardView
import com.google.android.material.shape.RelativeCornerSize
import dev.zacsweers.metro.ContributesBinding
import javax.inject.Inject

data class Margins(val top: Int, val bottom: Int)

sealed interface KeyboardMotion {
    data object Awaited : KeyboardMotion
    data class Rising(val fraction: Float) : KeyboardMotion
    data object Absent : KeyboardMotion
}

interface NativeInputAnimator {
    fun init(widgetCard: View, omnibarCard: View, omnibarWidth: Int, omnibarHeight: Int, isBottom: Boolean): Margins?
    fun animateEnter(
        widgetCard: View,
        omnibarCard: View,
        widgetView: View,
        margins: Margins,
        onUpdate: (fraction: Float) -> Unit = {},
        /**
         * Invoked after the omnibar's on-screen position has been captured and before the morph
         * starts. Use to hide the omnibar when a nav bar is replacing it, so it doesn't cover the
         * bar for the duration of the enter.
         */
        onStart: () -> Unit = {},
        onCancel: () -> Unit = {},
        onComplete: () -> Unit = {},
    )
    fun animateEnterToRest(
        widgetCard: View,
        omnibarCard: View,
        margins: Margins,
        pendingLift: () -> Float,
        keyboard: () -> KeyboardMotion,
        onStart: () -> Unit,
        onCancel: () -> Unit,
        onComplete: () -> Unit,
    )

    fun animateExit(
        widgetCard: View,
        widgetView: View,
        omnibarCard: View,
        isBottom: Boolean,
        onUpdate: (fraction: Float) -> Unit = {},
        onCancel: () -> Unit = {},
        onComplete: () -> Unit,
    )

    fun animateExitFrom(
        widgetCard: View,
        widgetView: View,
        omnibarCard: View,
        from: PointF,
        onUpdate: (fraction: Float) -> Unit,
        onCancel: () -> Unit,
        onComplete: () -> Unit,
    )

    /**
     * @param moveWidgetWithBar top mode only: when true, [widgetView] tracks the bar's translation
     * (mid-session latch). Pass false while an enter/exit morph is running so the card can morph
     * from/to the omnibar while the bar (buttons) slides alone. Ignored in bottom mode — the widget
     * never rides the bar there.
     */
    fun animateNavBarVisibility(
        navBarView: View,
        widgetView: View,
        isBottom: Boolean,
        heightPx: Int,
        show: Boolean,
        animate: Boolean,
        moveWidgetWithBar: Boolean = !isBottom,
        onFrame: (onScreenHeightPx: Int) -> Unit = {},
        onComplete: () -> Unit = {},
    )

    /**
     * Slides [card] in from [fromTranslationY] to where it now rests, for an open input that moved between the top and
     * the bottom, then calls [onEnd]. Cancelled by [cancelAnimation], which leaves the card at rest without calling [onEnd].
     */
    fun animateCardSlide(card: View, fromTranslationY: Float, onEnd: () -> Unit = {})

    fun cancelAnimation()

    /** Cancels only the enter/exit morph; leaves an in-flight nav-bar slide running. */
    fun cancelMorphAnimation()
    fun applyLayoutTransitions(widgetView: View)
    fun applyLayoutTransitions(widgetView: View, isBottom: Boolean)
    fun clearLayoutTransitions(widgetView: View)
}

@ContributesBinding(FragmentScope::class)
class RealNativeInputAnimator @Inject constructor() : NativeInputAnimator {

    private var transitionAnimator: ValueAnimator? = null
    private var navBarAnimator: ValueAnimator? = null
    private var animationCleanup: (() -> Unit)? = null
    private var pendingPreDraw: Pair<View, ViewTreeObserver.OnPreDrawListener>? = null
    private var slidingCard: View? = null

    private var omnibarCornerRadius = 0f
    private var widgetCornerRadius = 0f
    private var widgetUsesRelativeCornerSize = false
    private var widgetCardElevation = 0f
    private var isBottomCard = false

    // The card is a weighted LinearLayout child (width=0dp), which ignores an
    // explicit width. We zero the weight for the duration of the morph so the width lerps take
    // effect, saving the original here to restore the resting layout afterwards.
    private var savedCardWeight = 0f

    override fun init(
        widgetCard: View,
        omnibarCard: View,
        omnibarWidth: Int,
        omnibarHeight: Int,
        isBottom: Boolean,
    ): Margins? {
        if (omnibarWidth <= 0 || omnibarHeight <= 0) return null
        val params = widgetCard.layoutParams as? ViewGroup.MarginLayoutParams ?: return null

        captureCardProperties(widgetCard, omnibarCard)
        isBottomCard = isBottom

        val margins = Margins(params.topMargin, params.bottomMargin)

        detachWeightForMorph(params)
        animateCornerRadius(widgetCard, omnibarCornerRadius)
        shrinkCardToMatchOmnibar(widgetCard, params, omnibarWidth, omnibarHeight, isBottom)
        widgetCard.visibility = View.INVISIBLE

        return margins
    }

    override fun animateEnter(
        widgetCard: View,
        omnibarCard: View,
        widgetView: View,
        margins: Margins,
        onUpdate: (fraction: Float) -> Unit,
        onStart: () -> Unit,
        onCancel: () -> Unit,
        onComplete: () -> Unit,
    ) {
        // Morph only — a concurrent nav-bar slide (open/close) must keep running.
        cancelMorphAnimation()

        val startWidth = (widgetCard.layoutParams as ViewGroup.MarginLayoutParams).width
        val startHeight = (widgetCard.layoutParams as ViewGroup.MarginLayoutParams).height
        animationCleanup = { omnibarCard.alpha = 1f }

        waitForLayout(widgetCard) {
            val omnibarPosition = visibleSurfacePosition(omnibarCard)
            // Position is captured — safe to tear down the omnibar (e.g. reveal the nav bar) before
            // the morph runs.
            onStart()
            performEnterAnimation(
                widgetCard,
                omnibarCard,
                widgetView,
                margins,
                startWidth,
                startHeight,
                omnibarPosition,
                onUpdate,
                onCancel,
                onComplete,
            )
        }
    }

    override fun animateEnterToRest(
        widgetCard: View,
        omnibarCard: View,
        margins: Margins,
        pendingLift: () -> Float,
        keyboard: () -> KeyboardMotion,
        onStart: () -> Unit,
        onCancel: () -> Unit,
        onComplete: () -> Unit,
    ) {
        cancelMorphAnimation()
        val params = widgetCard.layoutParams as ViewGroup.MarginLayoutParams
        val startSize = Bounds(params.width, params.height)
        animationCleanup = { omnibarCard.alpha = 1f }

        waitForLayout(widgetCard) {
            val omnibarPosition = visibleSurfacePosition(omnibarCard)
            val travel = CardTravel(
                card = widgetCard,
                omnibarCard = omnibarCard,
                params = params,
                margins = margins,
                from = startSize,
                to = measureFullSize(widgetCard, params),
                startX = (omnibarPosition.x - visibleSurfacePosition(widgetCard).x).toFloat(),
                startTop = (omnibarPosition.y - widgetCard.paddingTop).toFloat(),
                pendingLift = pendingLift,
                keyboard = keyboard,
                onCancel = onCancel,
                onComplete = onComplete,
            )
            cardMotion = travel
            travel.start()
            onStart()
        }
    }

    private inner class CardTravel(
        private val card: View,
        private val omnibarCard: View,
        private val params: ViewGroup.MarginLayoutParams,
        private val margins: Margins,
        private val from: Bounds,
        private val to: Bounds,
        private val startX: Float,
        private var startTop: Float,
        private val pendingLift: () -> Float,
        private val keyboard: () -> KeyboardMotion,
        private val onCancel: () -> Unit,
        private val onComplete: () -> Unit,
    ) : CardMotion {
        private val content = card.findViewById<View?>(com.duckduckgo.duckchat.impl.R.id.inputModeWidget)
        private val observer: ViewTreeObserver = card.viewTreeObserver
        private val clock = TravelClock(keyboard)
        private var lastRestTop: Float? = null
        private var visualTop = startTop
        private var landed = false
        private val step = ViewTreeObserver.OnPreDrawListener {
            advance()
            true
        }
        private val timeout = Runnable {
            stop()
            land()
            card.translationY = 0f
            onComplete()
        }

        fun start() {
            card.translationX = startX
            content?.alpha = 0f
            card.visibility = View.VISIBLE
            observer.addOnPreDrawListener(step)
            card.postDelayed(timeout, TRAVEL_TIMEOUT_MS)
            advance()
        }

        override fun cancel() {
            stop()
            onCancel()
        }

        private fun advance() {
            clock.tick()
            val layoutTop = exactWindowTop(card) - card.translationY
            if (landed) {
                hold(layoutTop)
                return
            }
            val growth = clock.growth
            val travelled = clock.travelled
            val restTop = layoutTop + card.height + (params.bottomMargin - margins.bottom) - to.height - pendingLift()
            lastRestTop?.let { previous ->
                if (restTop != previous && travelled < 1f) startTop -= (restTop - previous) * travelled / (1f - travelled)
            }
            lastRestTop = restTop
            visualTop = lerpF(startTop, restTop, travelled)
            card.translationY = visualTop - layoutTop
            card.translationX = startX * (1 - growth)
            animateCornerRadius(card, lerpF(omnibarCornerRadius, widgetCornerRadius, growth))
            content?.alpha = growth
            omnibarCard.alpha = 1 - growth
            if (growth >= 1f && travelled >= 1f) {
                land()
                card.translationY = visualTop - layoutTop
            } else if (growth < 1f) {
                params.width = lerp(from.width, to.width, growth)
                params.height = lerp(from.height, to.height, growth)
                params.topMargin = lerp(0, margins.top, growth)
                params.bottomMargin = lerp(0, margins.bottom, growth)
                card.layoutParams = params
            } else if (params.height != to.height) {
                params.width = to.width
                params.height = to.height
                params.topMargin = margins.top
                params.bottomMargin = margins.bottom
                card.layoutParams = params
            }
            card.postInvalidateOnAnimation()
        }

        private fun land() {
            if (landed) return
            landed = true
            content?.alpha = 1f
            animateCornerRadius(card, widgetCornerRadius)
            restoreLayout(card, params, margins)
        }

        private fun hold(layoutTop: Float) {
            val offset = visualTop - layoutTop
            if (pendingLift() != 0f) {
                card.translationY = offset
                card.postInvalidateOnAnimation()
                return
            }
            stop()
            if (offset != 0f) animateCardSlide(card, offset, onComplete) else onComplete()
        }

        private fun stop() {
            card.removeCallbacks(timeout)
            if (observer.isAlive) observer.removeOnPreDrawListener(step)
            card.viewTreeObserver.removeOnPreDrawListener(step)
            if (cardMotion === this) {
                cardMotion = null
                animationCleanup = null
            }
        }
    }

    private class TravelClock(private val keyboard: () -> KeyboardMotion) {
        private val interpolator = FastOutSlowInInterpolator()
        private var elapsed = 0L
        private var lastFrame = -1L
        private var handoff: Pair<Float, Long>? = null
        var growth = 0f
            private set
        var travelled = 0f
            private set

        fun tick() {
            val now = SystemClock.uptimeMillis()
            if (lastFrame >= 0) elapsed += (now - lastFrame).coerceAtMost(MAX_FRAME_STEP_MS)
            lastFrame = now
            growth = eased(elapsed)
            travelled = maxOf(travelled, travelFraction())
        }

        private fun eased(time: Long): Float = interpolator.getInterpolation((time.toFloat() / TRAVEL_DURATION_MS).coerceIn(0f, 1f))

        private fun travelFraction(): Float {
            val ahead = AWAITED_KEYBOARD_SHARE * growth
            val motion = keyboard()
            if (motion == KeyboardMotion.Awaited) return ahead
            val (from, since) = handoff ?: (travelled to elapsed).also { handoff = it }
            val rest = when (motion) {
                is KeyboardMotion.Rising -> motion.fraction
                else -> eased(elapsed - since)
            }
            return maxOf(ahead, from + (1f - from) * rest.coerceIn(0f, 1f))
        }
    }

    private interface CardMotion {
        fun cancel()
    }

    private var cardMotion: CardMotion? = null

    override fun animateExitFrom(
        widgetCard: View,
        widgetView: View,
        omnibarCard: View,
        from: PointF,
        onUpdate: (fraction: Float) -> Unit,
        onCancel: () -> Unit,
        onComplete: () -> Unit,
    ) {
        cancelMorphAnimation()
        captureCardProperties(widgetCard, omnibarCard)
        clearLayoutTransitions(widgetView)
        (widgetView as? ViewGroup)?.clipChildren = false
        (widgetView.parent as? ViewGroup)?.clipChildren = false
        val startSize = stripCompatPadding(widgetCard, isBottom = false)
        val params = widgetCard.layoutParams as ViewGroup.MarginLayoutParams
        animationCleanup = { omnibarCard.alpha = 1f }

        waitForLayout(widgetCard) {
            val travel = CardReturn(widgetCard, omnibarCard, params, startSize, from, onUpdate, onCancel, onComplete)
            cardMotion = travel
            travel.start()
        }
    }

    private inner class CardReturn(
        private val card: View,
        private val omnibarCard: View,
        private val params: ViewGroup.MarginLayoutParams,
        private val startSize: Bounds,
        private val from: PointF,
        private val onUpdate: (fraction: Float) -> Unit,
        private val onCancel: () -> Unit,
        private val onComplete: () -> Unit,
    ) : CardMotion {
        private val content = card.findViewById<View?>(com.duckduckgo.duckchat.impl.R.id.inputModeWidget)
        private val observer: ViewTreeObserver = card.viewTreeObserver
        private val clock = TravelClock { KeyboardMotion.Absent }
        private val layoutLeft = windowPosition(card).x - card.translationX
        private val step = ViewTreeObserver.OnPreDrawListener {
            advance()
            true
        }
        private val timeout = Runnable { finish() }

        fun start() {
            omnibarCard.alpha = 0f
            observer.addOnPreDrawListener(step)
            card.postDelayed(timeout, TRAVEL_TIMEOUT_MS)
            advance()
        }

        override fun cancel() {
            stop()
            onCancel()
        }

        private fun advance() {
            clock.tick()
            val fraction = clock.travelled
            place(fraction)
            if (fraction >= 1f) finish() else card.postInvalidateOnAnimation()
        }

        private fun place(fraction: Float) {
            val target = visibleSurfacePosition(omnibarCard)
            card.translationX = lerpF(from.x, target.x.toFloat(), fraction) - layoutLeft
            card.translationY = lerpF(from.y, target.y.toFloat(), fraction) - (exactWindowTop(card) - card.translationY)
            params.width = lerp(startSize.width, omnibarCard.width, fraction)
            params.height = lerp(startSize.height, omnibarCard.height, fraction)
            card.layoutParams = params
            animateCornerRadius(card, lerpF(widgetCornerRadius, omnibarCornerRadius, fraction))
            content?.alpha = 1 - fraction
            omnibarCard.alpha = fraction
            onUpdate(fraction)
        }

        private fun finish() {
            stop()
            place(1f)
            onComplete()
        }

        private fun stop() {
            card.removeCallbacks(timeout)
            if (observer.isAlive) observer.removeOnPreDrawListener(step)
            card.viewTreeObserver.removeOnPreDrawListener(step)
            if (cardMotion === this) {
                cardMotion = null
                animationCleanup = null
            }
        }
    }

    override fun animateExit(
        widgetCard: View,
        widgetView: View,
        omnibarCard: View,
        isBottom: Boolean,
        onUpdate: (fraction: Float) -> Unit,
        onCancel: () -> Unit,
        onComplete: () -> Unit,
    ) {
        // Morph only — hideNativeInput may already be sliding the nav bar out in parallel.
        cancelMorphAnimation()
        // Search-only sessions skip the enter morph, so init() never captured these — capture now so the exit doesn't morph from 0f.
        captureCardProperties(widgetCard, omnibarCard)
        clearLayoutTransitions(widgetView)
        (widgetView as? ViewGroup)?.clipChildren = false
        (widgetView.parent as? ViewGroup)?.clipChildren = false

        val snapshot = snapshotBeforeExit(widgetCard, omnibarCard, isBottom)

        waitForLayout(widgetCard) {
            performExitAnimation(widgetCard, omnibarCard, snapshot, isBottom, onUpdate, onCancel, onComplete)
        }
    }

    override fun animateNavBarVisibility(
        navBarView: View,
        widgetView: View,
        isBottom: Boolean,
        heightPx: Int,
        show: Boolean,
        animate: Boolean,
        moveWidgetWithBar: Boolean,
        onFrame: (onScreenHeightPx: Int) -> Unit,
        onComplete: () -> Unit,
    ) {
        navBarAnimator?.cancel()
        navBarAnimator = null

        val hiddenY = -heightPx.toFloat()
        // Bottom mode never couples the widget to the bar; top mode only when the caller asks.
        val ridesWidget = !isBottom && moveWidgetWithBar
        val endBar = if (show) 0f else hiddenY

        // How much of the bar is currently on screen given its slide translation, used to keep the
        // content offset in lock-step with the bar every frame.
        fun onScreenHeight(barTranslationY: Float): Int = (heightPx + barTranslationY).toInt().coerceIn(0, heightPx)

        if (!animate) {
            navBarView.translationY = endBar
            navBarView.visibility = if (show) View.VISIBLE else View.GONE
            if (ridesWidget) widgetView.translationY = endBar
            onComplete()
            return
        }

        navBarView.visibility = View.VISIBLE
        val endWidget = if (ridesWidget) endBar else 0f
        // Fresh show often lands with translationY already at the end (0) — e.g. a re-show after a
        // cancelled slide. Start from off-screen whenever there's no travel so the slide-in is visible.
        var startBar = navBarView.translationY
        if (show && startBar == endBar) {
            startBar = hiddenY
            navBarView.translationY = hiddenY
        }
        if (ridesWidget && show && widgetView.translationY == endWidget && startBar == hiddenY) {
            // Keep the widget locked to the bar when the bar is forced (or pre-positioned) off-screen.
            widgetView.translationY = hiddenY
        }
        val startWidget = if (ridesWidget) widgetView.translationY else 0f

        navBarAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = ANIMATION_DURATION_MS
            interpolator = FastOutSlowInInterpolator()
            addUpdateListener { anim ->
                val f = anim.animatedFraction
                val bar = lerpF(startBar, endBar, f)
                navBarView.translationY = bar
                if (ridesWidget) widgetView.translationY = lerpF(startWidget, endWidget, f)
                onFrame(onScreenHeight(bar))
            }
            addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(animation: Animator) {
                    cancelled = true
                }
                override fun onAnimationEnd(animation: Animator) {
                    navBarAnimator = null
                    if (cancelled) return
                    navBarView.translationY = endBar
                    if (ridesWidget) widgetView.translationY = endWidget
                    if (!show) navBarView.visibility = View.GONE
                    onFrame(onScreenHeight(endBar))
                    onComplete()
                }
            })
            start()
        }
    }

    private fun snapshotBeforeExit(widgetCard: View, omnibarCard: View, isBottom: Boolean): ExitSnapshot {
        val preSurface = visibleSurfacePosition(widgetCard)
        val omnibarPosition = visibleSurfacePosition(omnibarCard)
        val visibleBounds = stripCompatPadding(widgetCard, isBottom)

        val params = widgetCard.layoutParams as ViewGroup.MarginLayoutParams

        return ExitSnapshot(
            preSurface = preSurface,
            omnibarPosition = omnibarPosition,
            visibleBounds = visibleBounds,
            targetWidth = omnibarCard.width,
            targetHeight = omnibarCard.height,
            params = params,
        )
    }

    private fun performExitAnimation(
        widgetCard: View,
        omnibarCard: View,
        snapshot: ExitSnapshot,
        isBottom: Boolean,
        onUpdate: (fraction: Float) -> Unit,
        onCancel: () -> Unit,
        onComplete: () -> Unit,
    ) {
        val postPosition = windowPosition(widgetCard)
        val holdTranslation = Offset(
            x = (snapshot.preSurface.x - postPosition.x).toFloat(),
            y = (snapshot.preSurface.y - postPosition.y).toFloat(),
        )
        widgetCard.translationX = holdTranslation.x
        widgetCard.translationY = holdTranslation.y

        // For bottom mode the snapshot's omnibarPosition is stale: the omnibar view is GONE
        // during IME-up state and returns its last-known coords. stripCompatPadding preserves
        // the card's bottomMargin in bottom mode, so widgetView's bottom-anchored wrap_content
        // shrinks down to exactly the omnibar's eventual position — translationY=0 lands there.
        val endTranslation = if (isBottom) {
            Offset(x = (snapshot.omnibarPosition.x - postPosition.x).toFloat(), y = 0f)
        } else {
            Offset(
                x = (snapshot.omnibarPosition.x - postPosition.x).toFloat(),
                y = (snapshot.omnibarPosition.y - postPosition.y).toFloat(),
            )
        }

        val widgetContent = widgetCard.findViewById<View?>(com.duckduckgo.duckchat.impl.R.id.inputModeWidget)
        omnibarCard.alpha = 0f

        runAnimator(
            cleanup = { omnibarCard.alpha = 1f },
            onUpdate = { fraction ->
                snapshot.params.width = lerp(snapshot.visibleBounds.width, snapshot.targetWidth, fraction)
                snapshot.params.height = lerp(snapshot.visibleBounds.height, snapshot.targetHeight, fraction)
                widgetCard.layoutParams = snapshot.params

                widgetCard.translationX = lerpF(holdTranslation.x, endTranslation.x, fraction)
                widgetCard.translationY = lerpF(holdTranslation.y, endTranslation.y, fraction)
                animateCornerRadius(widgetCard, lerpF(widgetCornerRadius, omnibarCornerRadius, fraction))
                widgetContent?.alpha = 1 - fraction
                omnibarCard.alpha = fraction
                onUpdate(fraction)
            },
            onCancel = onCancel,
            onEnd = {
                omnibarCard.alpha = 1f
                onComplete()
            },
        )
    }

    override fun animateCardSlide(card: View, fromTranslationY: Float, onEnd: () -> Unit) {
        cancelCardSlide()
        slidingCard = card
        // Follows the card's resting place on screen, so a later pass that still moves the input (the bottom pinning
        // settling, the keyboard) is absorbed into this one slide instead of a jump at its end.
        slideToRestOnScreen(card, fromTranslationY) {
            if (slidingCard === card) slidingCard = null
            onEnd()
        }
    }

    private fun cancelCardSlide() {
        slidingCard?.let { card ->
            CardSlide.cancel(card)
            card.translationY = 0f
        }
        slidingCard = null
    }

    override fun cancelAnimation() {
        cancelCardSlide()
        cancelMorphAnimation()
        navBarAnimator?.cancel()
        navBarAnimator = null
    }

    override fun cancelMorphAnimation() {
        cardMotion?.cancel()
        pendingPreDraw?.let { (view, listener) -> view.viewTreeObserver.removeOnPreDrawListener(listener) }
        pendingPreDraw = null
        animationCleanup?.invoke()
        animationCleanup = null
        transitionAnimator?.cancel()
        transitionAnimator = null
    }

    override fun applyLayoutTransitions(widgetView: View) {
        applyLayoutTransitions(widgetView, isBottomCard)
    }

    override fun applyLayoutTransitions(widgetView: View, isBottom: Boolean) {
        val changingTransition = {
            LayoutTransition().apply {
                enableTransitionType(LayoutTransition.CHANGING)
                setDuration(ANIMATION_DURATION_MS)
                setAnimateParentHierarchy(false)
            }
        }
        widgetView.findViewById<ViewGroup?>(R.id.inputModeWidgetCard)?.layoutTransition = changingTransition()
        widgetView.findViewById<ViewGroup?>(com.duckduckgo.duckchat.impl.R.id.inputModeWidget)?.layoutTransition = changingTransition()
        if (isBottom) {
            (widgetView as? ViewGroup)?.layoutTransition = changingTransition()
        }
    }

    private fun captureCardProperties(widgetCard: View, omnibarCard: View) {
        val materialCard = widgetCard as? MaterialCardView
        widgetUsesRelativeCornerSize = materialCard?.shapeAppearanceModel?.topLeftCornerSize is RelativeCornerSize
        widgetCornerRadius = materialCard?.radius ?: 0f
        omnibarCornerRadius = (omnibarCard as? MaterialCardView)?.radius ?: 0f
        widgetCardElevation = materialCard?.cardElevation ?: 0f
    }

    private fun shrinkCardToMatchOmnibar(
        card: View,
        params: ViewGroup.MarginLayoutParams,
        omnibarWidth: Int,
        omnibarHeight: Int,
        isBottom: Boolean,
    ) {
        params.width = omnibarWidth + card.paddingLeft + card.paddingRight
        params.height = omnibarHeight + card.paddingTop + card.paddingBottom
        params.topMargin = 0
        params.bottomMargin = 0
        // Gravity only applies to FrameLayout children. For the LinearLayout case the
        // card's horizontal placement is driven by translationX toward the omnibar, so no gravity is needed.
        if (params is FrameLayout.LayoutParams) {
            params.gravity = Gravity.CENTER_HORIZONTAL or if (isBottom) Gravity.BOTTOM else Gravity.TOP
        }
    }

    private fun waitForLayout(card: View, block: () -> Unit) {
        val listener = object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                card.viewTreeObserver.removeOnPreDrawListener(this)
                pendingPreDraw = null
                block()
                return true
            }
        }
        pendingPreDraw = Pair(card, listener)
        card.viewTreeObserver.addOnPreDrawListener(listener)
    }

    private fun performEnterAnimation(
        card: View,
        omnibarCard: View,
        widgetView: View,
        margins: Margins,
        startWidth: Int,
        startHeight: Int,
        omnibarPosition: Position,
        onUpdate: (fraction: Float) -> Unit,
        onCancel: () -> Unit,
        onComplete: () -> Unit,
    ) {
        val offsetToOmnibar = positionCardOverOmnibar(card, omnibarPosition)
        val widgetContent = card.findViewById<View?>(com.duckduckgo.duckchat.impl.R.id.inputModeWidget)
        widgetContent?.alpha = 0f

        val params = card.layoutParams as ViewGroup.MarginLayoutParams
        val (fullWidth, fullHeight) = measureFullSize(card, params)

        runAnimator(
            cleanup = { omnibarCard.alpha = 1f },
            onUpdate = { fraction ->
                params.width = lerp(startWidth, fullWidth, fraction)
                params.height = lerp(startHeight, fullHeight, fraction)
                params.topMargin = lerp(0, margins.top, fraction)
                params.bottomMargin = lerp(0, margins.bottom, fraction)
                card.layoutParams = params

                card.translationX = offsetToOmnibar.x * (1 - fraction)
                card.translationY = offsetToOmnibar.y * (1 - fraction)
                animateCornerRadius(card, lerpF(omnibarCornerRadius, widgetCornerRadius, fraction))
                widgetContent?.alpha = fraction
                omnibarCard.alpha = 1 - fraction
                onUpdate(fraction)
            },
            onCancel = onCancel,
            onEnd = {
                widgetContent?.alpha = 1f
                // Leave omnibarCard at 0 — [onComplete] hides the omnibar. Restoring alpha here
                // flashes the card for a frame before hide().
                animateCornerRadius(card, widgetCornerRadius)
                restoreLayout(card, params, margins)
                card.post { applyLayoutTransitions(widgetView) }
                onComplete()
            },
        )
    }

    private fun measureFullSize(card: View, params: ViewGroup.MarginLayoutParams): Bounds {
        // Subtract the parent's horizontal padding as well as the card's margins: in bottom mode
        // #8730 moved the keyline_2 inset from the card's margins onto the LinearLayout's padding,
        // so omitting it would land the card 2×keyline_2 too wide. Top-mode parent has no padding.
        val parent = card.parent as View
        val fullWidth = parent.width - parent.paddingLeft - parent.paddingRight - params.leftMargin - params.rightMargin
        // MaterialCardView compat padding scales with corner radius, but setRadius doesn't
        // trigger updatePadding — only setMaxCardElevation does. Measure with the final radius
        // (re-set maxCardElevation to force the padding update); otherwise fullHeight is short
        // by the padding delta and lands as a bottom step after restoreLayout's wrap_content.
        val materialCard = card as? MaterialCardView
        val savedRadius = materialCard?.radius ?: 0f
        val savedMaxElevation = materialCard?.maxCardElevation ?: 0f
        if (!widgetUsesRelativeCornerSize) {
            materialCard?.apply {
                radius = widgetCornerRadius
                maxCardElevation = savedMaxElevation
            }
        }
        val fullHeight = measureUnconstrainedHeight(card, fullWidth)
        if (!widgetUsesRelativeCornerSize) {
            materialCard?.apply {
                radius = savedRadius
                maxCardElevation = savedMaxElevation
            }
        }
        return Bounds(fullWidth, fullHeight)
    }

    private fun positionCardOverOmnibar(card: View, omnibarPosition: Position): Offset {
        val cardPosition = visibleSurfacePosition(card)
        val offset = Offset(
            x = (omnibarPosition.x - cardPosition.x).toFloat(),
            y = (omnibarPosition.y - cardPosition.y).toFloat(),
        )
        card.translationX = offset.x
        card.translationY = offset.y
        card.visibility = View.VISIBLE
        return offset
    }

    private fun stripCompatPadding(card: View, isBottom: Boolean): Bounds {
        val visibleWidth = card.width - card.paddingLeft - card.paddingRight
        val visibleHeight = card.height - card.paddingTop - card.paddingBottom

        val materialCard = card as? MaterialCardView
        materialCard?.useCompatPadding = false
        materialCard?.cardElevation = widgetCardElevation

        val params = card.layoutParams as ViewGroup.MarginLayoutParams
        detachWeightForMorph(params)
        params.width = visibleWidth
        params.height = visibleHeight
        params.topMargin = 0
        // For bottom mode keep the card's bottomMargin (keyline_2) so that widgetView
        // (wrap_content, bottom-anchored) ends at activityContentBottom - bottomMargin —
        // the same place the omnibar sits when it reappears post-IME-hide.
        if (!isBottom) {
            params.bottomMargin = 0
        }
        params.marginEnd = 0
        card.layoutParams = params

        card.translationX = 0f
        card.translationY = 0f

        return Bounds(visibleWidth, visibleHeight)
    }

    private fun animateCornerRadius(card: View, topRadius: Float) {
        if (widgetUsesRelativeCornerSize) return
        val materialCard = card as? MaterialCardView ?: return
        materialCard.radius = topRadius
    }

    private fun restoreLayout(card: View, params: ViewGroup.MarginLayoutParams, margins: Margins) {
        params.height = ViewGroup.LayoutParams.WRAP_CONTENT
        params.topMargin = margins.top
        params.bottomMargin = margins.bottom
        when (params) {
            // Both positions: restore the card's XML resting state (width=0dp + weight) and hand width
            // distribution back to the LinearLayout, undoing detachWeightForMorph.
            is LinearLayout.LayoutParams -> {
                params.width = 0
                params.weight = savedCardWeight
            }
            is FrameLayout.LayoutParams -> {
                params.width = ViewGroup.LayoutParams.MATCH_PARENT
                params.gravity = FrameLayout.LayoutParams.UNSPECIFIED_GRAVITY
            }
            else -> params.width = ViewGroup.LayoutParams.MATCH_PARENT
        }
        card.layoutParams = params
        card.translationX = 0f
        card.translationY = 0f
    }

    // A weighted (width=0dp) LinearLayout child, which ignores explicit
    // widths, so zero the weight for the morph and remember it. restoreLayout puts it back (enter); exit
    // ends in widget removal.
    private fun detachWeightForMorph(params: ViewGroup.MarginLayoutParams) {
        if (params is LinearLayout.LayoutParams) {
            savedCardWeight = params.weight
            params.weight = 0f
        }
    }

    override fun clearLayoutTransitions(widgetView: View) {
        (widgetView as? ViewGroup)?.layoutTransition = null
        widgetView.findViewById<ViewGroup?>(R.id.inputModeWidgetCard)?.layoutTransition = null
        widgetView.findViewById<ViewGroup?>(com.duckduckgo.duckchat.impl.R.id.inputModeWidget)?.layoutTransition = null
    }

    private fun visibleSurfacePosition(view: View): Position {
        val loc = IntArray(2).also { view.getLocationInWindow(it) }
        return Position(loc[0] + view.paddingLeft, loc[1] + view.paddingTop)
    }

    private fun windowPosition(view: View): Position {
        val loc = IntArray(2).also { view.getLocationInWindow(it) }
        return Position(loc[0], loc[1])
    }

    private fun measureUnconstrainedHeight(view: View, width: Int): Int {
        view.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        return view.measuredHeight
    }

    private fun lerp(from: Int, to: Int, fraction: Float): Int =
        from + ((to - from) * fraction).toInt()

    private fun lerpF(from: Float, to: Float, fraction: Float): Float =
        from + (to - from) * fraction

    private fun runAnimator(
        cleanup: (() -> Unit)?,
        onUpdate: (fraction: Float) -> Unit,
        onCancel: () -> Unit = {},
        onEnd: () -> Unit,
    ) {
        cancelMorphAnimation()
        animationCleanup = cleanup
        transitionAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = ANIMATION_DURATION_MS
            interpolator = FastOutSlowInInterpolator()
            addUpdateListener { onUpdate(it.animatedFraction) }
            addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(animation: Animator) {
                    cancelled = true
                    onCancel()
                }
                override fun onAnimationEnd(animation: Animator) {
                    transitionAnimator = null
                    animationCleanup = null
                    if (!cancelled) onEnd()
                }
            })
            start()
        }
    }

    private data class Position(val x: Int, val y: Int)
    private data class Offset(val x: Float, val y: Float)
    private data class Bounds(val width: Int, val height: Int)

    private data class ExitSnapshot(
        val preSurface: Position,
        val omnibarPosition: Position,
        val visibleBounds: Bounds,
        val targetWidth: Int,
        val targetHeight: Int,
        val params: ViewGroup.MarginLayoutParams,
    )

    companion object {
        const val ANIMATION_DURATION_MS = 200L
        private const val TRAVEL_DURATION_MS = 320L
        private const val MAX_FRAME_STEP_MS = 34L
        private const val TRAVEL_TIMEOUT_MS = 3_000L
        private const val AWAITED_KEYBOARD_SHARE = 0.6f
    }
}
