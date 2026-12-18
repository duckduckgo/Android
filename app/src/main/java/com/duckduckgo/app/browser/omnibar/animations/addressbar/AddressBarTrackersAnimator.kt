/*
 * Copyright (c) 2025 DuckDuckGo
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

package com.duckduckgo.app.browser.omnibar.animations.addressbar

import android.animation.Animator
import android.animation.AnimatorSet
import android.content.Context
import android.graphics.Color
import android.transition.Scene
import android.transition.Slide
import android.transition.Transition
import android.transition.TransitionManager
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.core.animation.addListener
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.transition.addListener
import androidx.core.view.updateLayoutParams
import com.airbnb.lottie.LottieAnimationView
import com.airbnb.lottie.RenderMode
import com.duckduckgo.app.browser.R
import com.duckduckgo.app.browser.omnibar.resolveRebrandPrivacyShieldLayout
import com.duckduckgo.app.global.model.PrivacyShield.PROTECTED
import com.duckduckgo.app.trackerdetection.model.Entity
import com.duckduckgo.common.ui.DuckDuckGoActivity
import com.duckduckgo.common.ui.store.AppBrandDesignUpdateToggles
import com.duckduckgo.common.ui.view.gone
import com.duckduckgo.common.ui.view.show
import com.duckduckgo.common.ui.view.text.DaxTextView
import com.duckduckgo.common.ui.view.toPx
import javax.inject.Inject
import com.duckduckgo.mobile.android.R as CommonR

class AddressBarTrackersAnimator @Inject constructor(
    private val trackerCountAnimator: TrackerCountAnimator,
    private val commonAddressBarAnimationHelper: CommonAddressBarAnimationHelper,
    private val appBrandDesignUpdateToggles: AppBrandDesignUpdateToggles,
) {
    var isAnimationRunning = false
        private set

    private val runningAnimators = mutableListOf<Animator>()
    private var sceneRoot: ViewGroup? = null
    private var animatedIconBackgroundView: View? = null
    private var addressBarTrackersBlockedAnimationShieldIcon: LottieAnimationView? = null
    private var runViews: List<View> = emptyList()
    private var currentRun = 0
    private var restingScene: Scene? = null

    fun startAnimation(
        context: Context,
        sceneRoot: ViewGroup,
        animatedIconBackgroundView: View,
        addressBarTrackersBlockedAnimationShieldIcon: LottieAnimationView,
        omnibarViews: List<View>,
        shieldViews: List<View>,
        entities: List<Entity>?,
        customBackgroundColor: Int?,
        useSoftwareRenderingMode: Boolean,
        onAnimationComplete: () -> Unit,
    ) {
        if (isAnimationRunning) return

        if (entities.isNullOrEmpty()) {
            onAnimationComplete()
            return
        }

        isAnimationRunning = true
        val run = ++currentRun
        runningAnimators.clear()

        this.sceneRoot = sceneRoot
        this.animatedIconBackgroundView = animatedIconBackgroundView
        this.addressBarTrackersBlockedAnimationShieldIcon = addressBarTrackersBlockedAnimationShieldIcon
        this.runViews = omnibarViews + shieldViews

        val addressBarRebrandEnabled = appBrandDesignUpdateToggles.addressBar().isEnabled()
        val sceneContext = addressBarAnimationContext(sceneRoot.context, addressBarRebrandEnabled)
        animatedIconBackgroundView.background = ContextCompat.getDrawable(sceneContext, CommonR.drawable.animated_icon_dummy_background)

        addressBarTrackersBlockedAnimationShieldIcon.renderMode = if (useSoftwareRenderingMode) {
            RenderMode.SOFTWARE
        } else {
            RenderMode.AUTOMATIC
        }
        resolveRebrandPrivacyShieldLayout(PROTECTED, addressBarRebrandEnabled)?.let { shieldLayout ->
            val boxSize = shieldLayout.slotSizeDp.toPx(context)
            addressBarTrackersBlockedAnimationShieldIcon.setAnimation(R.raw.shield_color_24)
            addressBarTrackersBlockedAnimationShieldIcon.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                width = boxSize
                height = boxSize
                marginStart = 0
            }
            addressBarTrackersBlockedAnimationShieldIcon.setPadding(0, 0, 0, 0)
            addressBarTrackersBlockedAnimationShieldIcon.scaleType = ImageView.ScaleType.FIT_CENTER
        }
        addressBarTrackersBlockedAnimationShieldIcon.show()
        addressBarTrackersBlockedAnimationShieldIcon.progress = 0F

        val slideInTrackersTransition: Transition = createSlideTransition()
        val slideOutTrackersTransition: Transition = createSlideTransition()

        val inflater = LayoutInflater.from(sceneContext)
        val scene1Layout = inflater.inflate(R.layout.address_bar_trackers_animation_scene_1, sceneRoot, false)
        val scene2Layout = inflater.inflate(R.layout.address_bar_trackers_animation_scene_2, sceneRoot, false)

        val trackersBlockedText = context.resources.getQuantityString(
            R.plurals.trackersBlockedAnimationMessage,
            entities.size,
        )

        val trackersBlockedTextViewScene1 = scene1Layout.findViewById<DaxTextView>(R.id.trackersBlockedTextView)
        val trackersBlockedCountTextViewScene1 = scene1Layout.findViewById<DaxTextView>(R.id.trackersBlockedCountView)
        trackersBlockedTextViewScene1.text = trackersBlockedText

        val trackersBlockedTextViewScene2 = scene2Layout.findViewById<DaxTextView>(R.id.trackersBlockedTextView)
        val trackersBlockedCountTextViewScene2 = scene2Layout.findViewById<DaxTextView>(R.id.trackersBlockedCountView)
        trackersBlockedTextViewScene2.text = trackersBlockedText

        val trackerAnimationStartCountText = trackerCountAnimator.getTrackerAnimationStartCount(entities.size).toString()
        trackersBlockedCountTextViewScene1.text = trackerAnimationStartCountText
        trackersBlockedCountTextViewScene2.text = trackerAnimationStartCountText

        // Apply custom background color if provided
        customBackgroundColor?.let { bgColor ->
            applyCustomBackground(animatedIconBackgroundView, bgColor)
            applyCustomBackground(scene1Layout, bgColor)
            applyCustomBackground(scene2Layout, bgColor)

            // Set text color based on background color if useLightAnimation is specified
            val textColor = if (context.isColorLight(bgColor)) {
                Color.BLACK
            } else {
                Color.WHITE
            }
            trackersBlockedTextViewScene1.setTextColor(textColor)
            trackersBlockedCountTextViewScene1.setTextColor(textColor)
            trackersBlockedTextViewScene2.setTextColor(textColor)
            trackersBlockedCountTextViewScene2.setTextColor(textColor)
        }

        val scene1 = Scene(sceneRoot, scene1Layout)
        val scene2 = Scene(sceneRoot, scene2Layout)
        restingScene = scene1

        slideInTrackersTransition.addListener(
            onStart = onStart@{
                if (run != currentRun) return@onStart
                AnimatorSet().apply {
                    play((commonAddressBarAnimationHelper.animateFadeIn(trackersBlockedTextViewScene2, TRACKERS_ANIMATION_TEXT_FADE_IN_DURATION)))
                        .with(
                            commonAddressBarAnimationHelper.animateFadeIn(
                                trackersBlockedCountTextViewScene2,
                                TRACKERS_ANIMATION_TEXT_FADE_IN_DURATION,
                            ),
                        )
                        .with(
                            commonAddressBarAnimationHelper.animateFadeIn(
                                animatedIconBackgroundView,
                                TRACKERS_ANIMATION_ICON_BACKGROUND_FADE_IN_DURATION,
                            ),
                        )
                    runningAnimators.add(this)
                    start()
                }
            },
            onEnd = onEnd@{
                if (run != currentRun) return@onEnd
                trackerCountAnimator.animateTrackersBlockedCountView(
                    context = context,
                    totalTrackerCount = entities.size,
                    trackerTextView = trackersBlockedCountTextViewScene2,
                    onAnimationEnd = onCountEnd@{
                        if (run != currentRun) return@onCountEnd
                        AnimatorSet().apply {
                            startDelay = TRACKERS_ANIMATION_SLIDE_OUT_DELAY
                            addListener(
                                onEnd = {
                                    if (run == currentRun) TransitionManager.go(scene1, slideOutTrackersTransition)
                                },
                            )
                            runningAnimators.add(this)
                            start()
                        }
                    },
                )
            },
        )

        slideOutTrackersTransition.addListener(
            onStart = onStart@{
                if (run != currentRun) return@onStart
                AnimatorSet().apply {
                    play(commonAddressBarAnimationHelper.animateFadeOut(trackersBlockedTextViewScene2, TRACKERS_ANIMATION_TEXT_FADE_OUT_DURATION))
                        .with(
                            commonAddressBarAnimationHelper.animateFadeOut(
                                trackersBlockedCountTextViewScene2,
                                TRACKERS_ANIMATION_TEXT_FADE_OUT_DURATION,
                            ),
                        )
                    play(
                        commonAddressBarAnimationHelper.animateFadeOut(
                            animatedIconBackgroundView,
                            CommonAddressBarAnimationHelper.DEFAULT_ANIMATION_DURATION,
                        ),
                    ).after(TRACKERS_ANIMATION_ICON_BACKGROUND_FADE_OUT_DELAY)
                    runningAnimators.add(this)
                    start()
                }
            },
            onEnd = onEnd@{
                if (run != currentRun) return@onEnd
                AnimatorSet().apply {
                    play(commonAddressBarAnimationHelper.animateViewsIn(omnibarViews + shieldViews))
                    addListener(
                        onEnd = onFadeInEnd@{
                            if (run != currentRun) return@onFadeInEnd
                            addressBarTrackersBlockedAnimationShieldIcon.removeAllAnimatorListeners()
                            addressBarTrackersBlockedAnimationShieldIcon.addAnimatorListener(
                                object : Animator.AnimatorListener {
                                    override fun onAnimationStart(p0: Animator) {}

                                    override fun onAnimationEnd(p0: Animator) {
                                        if (run != currentRun) return
                                        addressBarTrackersBlockedAnimationShieldIcon.gone()
                                        addressBarTrackersBlockedAnimationShieldIcon.progress = 0F
                                        isAnimationRunning = false
                                        onAnimationComplete()
                                    }

                                    override fun onAnimationCancel(p0: Animator) {}

                                    override fun onAnimationRepeat(p0: Animator) {}
                                },
                            )
                            addressBarTrackersBlockedAnimationShieldIcon.playAnimation()
                        },
                    )
                    runningAnimators.add(this)
                    start()
                }
                sceneRoot.gone()
            },
        )

        AnimatorSet().apply {
            play(commonAddressBarAnimationHelper.animateViewsOut(omnibarViews))
            addListener(
                onEnd = onEnd@{
                    if (run != currentRun) return@onEnd
                    sceneRoot.show()
                    sceneRoot.alpha = 1F
                    TransitionManager.go(scene2, slideInTrackersTransition)
                },
            )
            runningAnimators.add(this)
            start()
        }
    }

    fun cancelAnimation() {
        if (!isAnimationRunning) return

        currentRun++
        trackerCountAnimator.cancelAnimation()
        runningAnimators.forEach { animator ->
            animator.cancel()
        }
        runningAnimators.clear()

        sceneRoot?.let {
            TransitionManager.endTransitions(it)
            restingScene?.let { scene -> TransitionManager.go(scene, null) }
            it.gone()
        }

        animatedIconBackgroundView?.let {
            it.alpha = 0f
        }

        addressBarTrackersBlockedAnimationShieldIcon?.let {
            it.cancelAnimation()
            it.removeAllAnimatorListeners()
            it.gone()
            it.progress = 0F
        }

        runViews.forEach { it.alpha = 1f }

        isAnimationRunning = false

        sceneRoot = null
        animatedIconBackgroundView = null
        addressBarTrackersBlockedAnimationShieldIcon = null
        runViews = emptyList()
    }

    private fun createSlideTransition(): Transition {
        val slideInTrackersTransition: Transition = Slide(Gravity.START)
        slideInTrackersTransition.duration = ANIMATION_DURATION
        return slideInTrackersTransition
    }

    private fun applyCustomBackground(layout: View, backgroundColor: Int) {
        // Mutate the existing background drawable to preserve animation compatibility
        val background = layout.background
        if (background is android.graphics.drawable.GradientDrawable) {
            val mutatedDrawable = background.mutate() as android.graphics.drawable.GradientDrawable
            mutatedDrawable.setColor(backgroundColor)
            mutatedDrawable.setStroke(1, backgroundColor)
        }
    }

    private fun Context.isColorLight(color: Int): Boolean {
        if (color == 0) {
            return !(this as DuckDuckGoActivity).isDarkThemeEnabled()
        }

        if (color == Color.WHITE || Color.alpha(color) < 128) {
            return true
        }

        // Use W3C relative luminance calculation
        val luminance = ColorUtils.calculateLuminance(color)
        // Use 0.5 threshold - lighter backgrounds have higher luminance
        return luminance > 0.5
    }

    companion object {
        private const val ANIMATION_DURATION = 300L
        private const val TRACKERS_ANIMATION_SLIDE_OUT_DELAY = 1000L
        private const val TRACKERS_ANIMATION_TEXT_FADE_IN_DURATION = 900L
        private const val TRACKERS_ANIMATION_TEXT_FADE_OUT_DURATION = 300L
        private const val TRACKERS_ANIMATION_ICON_BACKGROUND_FADE_IN_DURATION = 50L
        private const val TRACKERS_ANIMATION_ICON_BACKGROUND_FADE_OUT_DELAY = 300L
    }
}
