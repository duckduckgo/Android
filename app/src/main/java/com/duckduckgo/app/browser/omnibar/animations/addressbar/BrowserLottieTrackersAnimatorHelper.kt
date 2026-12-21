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
import android.animation.ValueAnimator
import android.content.Context
import android.transition.Scene
import android.transition.Slide
import android.transition.Transition
import android.transition.TransitionManager
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import androidx.annotation.DrawableRes
import androidx.annotation.RawRes
import androidx.core.animation.addListener
import androidx.core.content.ContextCompat
import com.airbnb.lottie.LottieAnimationView
import com.duckduckgo.app.browser.R
import com.duckduckgo.app.trackerdetection.model.Entity
import com.duckduckgo.common.ui.store.AppBrandDesignUpdateToggles
import com.duckduckgo.common.ui.store.AppTheme
import com.duckduckgo.common.ui.view.gone
import com.duckduckgo.common.ui.view.show
import com.duckduckgo.common.ui.view.text.DaxTextView
import com.duckduckgo.common.ui.view.toPx
import com.duckduckgo.common.utils.ConflatedJob
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.FragmentScope
import dev.zacsweers.metro.ContributesBinding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject
import androidx.core.transition.doOnEnd as doOnTransitionEnd
import com.duckduckgo.mobile.android.R as DesignSystemR

@ContributesBinding(FragmentScope::class)
class BrowserLottieTrackersAnimatorHelper @Inject constructor(
    dispatcherProvider: DispatcherProvider,
    private val theme: AppTheme,
    private val addressBarTrackersAnimator: AddressBarTrackersAnimator,
    private val commonAddressBarAnimationHelper: CommonAddressBarAnimationHelper,
    private val appBrandDesignUpdateToggles: AppBrandDesignUpdateToggles,
) : BrowserTrackersAnimatorHelper {

    private var listener: TrackersAnimatorListener? = null

    private val trackerSettleJob = ConflatedJob()
    private val coroutineScope = CoroutineScope(SupervisorJob() + dispatcherProvider.main())
    private var trackersFinished = false
    private var pendingCookieAnimation: (() -> Unit)? = null

    // The active badge owns the views it fades, including the shield, until it finishes or is canceled.
    private var cancelBadgeAnimation: (() -> Unit)? = null

    override fun startAddressBarTrackersAnimation(
        context: Context,
        sceneRoot: ViewGroup,
        animatedIconBackgroundView: View,
        addressBarTrackersBlockedAnimationShieldIcon: LottieAnimationView,
        omnibarViews: List<View>,
        shieldViews: List<View>,
        entities: List<Entity>?,
        customBackgroundColor: Int?,
        useSoftwareRenderingMode: Boolean,
    ) {
        if (cancelBadgeAnimation != null || addressBarTrackersAnimator.isAnimationRunning) return

        trackerSettleJob.cancel()
        trackersFinished = false
        addressBarTrackersAnimator.startAnimation(
            context = context,
            sceneRoot = sceneRoot,
            animatedIconBackgroundView = animatedIconBackgroundView,
            addressBarTrackersBlockedAnimationShieldIcon = addressBarTrackersBlockedAnimationShieldIcon,
            omnibarViews = omnibarViews,
            shieldViews = shieldViews,
            entities = entities,
            customBackgroundColor = customBackgroundColor,
            useSoftwareRenderingMode = useSoftwareRenderingMode,
            onAnimationComplete = {
                trackersFinished = true
                trackerSettleJob += coroutineScope.launch {
                    delay(DELAY_BETWEEN_ANIMATIONS_DURATION)
                    val animation = pendingCookieAnimation
                    pendingCookieAnimation = null
                    animation?.invoke()
                }
            },
        )
    }

    override fun createCookiesAnimation(
        context: Context,
        omnibarViews: List<View>,
        shieldViews: List<View>,
        cookieBackground: View,
        cookieAnimationView: LottieAnimationView,
        cookieScene: ViewGroup,
        cookieCosmeticHide: Boolean,
        enqueueCookieAnimation: Boolean,
        useLightAnimation: Boolean?,
    ) {
        if (cancelBadgeAnimation != null) return

        val showCookieAnimation = {
            val rebrandEnabled = appBrandDesignUpdateToggles.addressBar().isEnabled()
            cookieAnimationView.setAnimation(resolveCookieAnimation(useLightAnimation ?: theme.isLightModeEnabled(), rebrandEnabled))
            cookieAnimationView.progress = 0F
            startBadgeAnimation(
                sceneRoot = cookieScene,
                background = cookieBackground,
                icon = cookieAnimationView,
                omnibarViews = omnibarViews + shieldViews,
                firstLayout = if (cookieCosmeticHide) R.layout.cookie_cosmetic_scene_1 else R.layout.cookie_scene_1,
                secondLayout = if (cookieCosmeticHide) R.layout.cookie_cosmetic_scene_2 else R.layout.cookie_scene_2,
                rebrandEnabled = rebrandEnabled,
                onShow = { cookieAnimationView.playAnimation() },
                onStop = { cookieAnimationView.cancelAnimation() },
            )
        }

        if (addressBarTrackersAnimator.isAnimationRunning || trackerSettleJob.isActive || (enqueueCookieAnimation && !trackersFinished)) {
            pendingCookieAnimation = showCookieAnimation
        } else {
            pendingCookieAnimation = null
            showCookieAnimation()
        }
    }

    override fun createAdBlockingAnimation(
        context: Context,
        omnibarViews: List<View>,
        shieldViews: List<View>,
        badgeBackground: View,
        badgeAnimationView: LottieAnimationView,
        badgeScene: ViewGroup,
        icon: Int,
        text: Int,
    ) {
        cancelAnimations()
        val rebrandEnabled = appBrandDesignUpdateToggles.addressBar().isEnabled()
        badgeAnimationView.setImageResource(resolveAdBlockingIcon(icon, rebrandEnabled))
        // The static icon needs the inset already built into the Lottie artwork.
        badgeAnimationView.setPaddingRelative(AD_BLOCKING_ICON_START_PADDING_DP.toPx(), 0, 0, 0)
        startBadgeAnimation(
            sceneRoot = badgeScene,
            background = badgeBackground,
            icon = badgeAnimationView,
            omnibarViews = omnibarViews + shieldViews,
            firstLayout = R.layout.ad_blocking_scene_1,
            secondLayout = R.layout.ad_blocking_scene_2,
            rebrandEnabled = rebrandEnabled,
            onShow = { badgeScene.findViewById<DaxTextView>(R.id.adBlockingText)?.setText(text) },
        )
    }

    private fun startBadgeAnimation(
        sceneRoot: ViewGroup,
        background: View,
        icon: View,
        omnibarViews: List<View>,
        firstLayout: Int,
        secondLayout: Int,
        rebrandEnabled: Boolean,
        onShow: () -> Unit,
        onStop: () -> Unit = {},
    ) {
        val sceneContext = addressBarAnimationContext(sceneRoot.context, rebrandEnabled)
        val firstScene = Scene.getSceneForLayout(sceneRoot, firstLayout, sceneContext)
        val secondScene = Scene.getSceneForLayout(sceneRoot, secondLayout, sceneContext)

        // Keep only unfinished animators so cancellation can also stop the delayed hold and the fade back in.
        val runningAnimators = mutableSetOf<Animator>()
        val originalAlphas = omnibarViews.associateWith { it.alpha }
        var active = true

        fun Animator.startTracked(onEnd: () -> Unit = {}) {
            runningAnimators.add(this)
            addListener(
                onEnd = {
                    runningAnimators.remove(it)
                    if (active) onEnd()
                },
            )
            start()
        }

        cancelBadgeAnimation = {
            active = false
            cancelBadgeAnimation = null
            runningAnimators.forEach {
                it.removeAllListeners()
                it.cancel()
            }
            runningAnimators.clear()
            TransitionManager.endTransitions(sceneRoot)
            sceneRoot.gone()
            sceneRoot.removeAllViews()
            onStop()
            icon.gone()
            icon.alpha = 0f
            background.alpha = 0f
            originalAlphas.forEach { (view, alpha) -> view.alpha = alpha }
        }

        val slideIn = createSlideTransition()
        val slideOut = createSlideTransition()
        slideOut.doOnTransitionEnd {
            if (active) {
                sceneRoot.gone()
                commonAddressBarAnimationHelper.animateViewsIn(omnibarViews).startTracked()
            }
        }
        slideIn.doOnTransitionEnd {
            if (active) {
                ValueAnimator.ofFloat(0f, 1f).apply {
                    startDelay = COOKIES_ANIMATION_DELAY
                    duration = 0L
                    startTracked {
                        TransitionManager.go(firstScene, slideOut)
                        AnimatorSet().apply {
                            playTogether(
                                commonAddressBarAnimationHelper.animateFadeOut(icon, COOKIES_ANIMATION_FADE_OUT_DURATION),
                                commonAddressBarAnimationHelper.animateFadeOut(background, COOKIES_ANIMATION_FADE_OUT_DURATION),
                            )
                            startTracked {
                                cancelBadgeAnimation?.invoke()
                                listener?.onAnimationFinished()
                            }
                        }
                    }
                }
            }
        }

        background.background = ContextCompat.getDrawable(sceneContext, DesignSystemR.drawable.animated_icon_dummy_background)
        icon.alpha = 0f
        icon.show()
        AnimatorSet().apply {
            playTogether(
                commonAddressBarAnimationHelper.animateViewsOut(omnibarViews),
                commonAddressBarAnimationHelper.animateFadeIn(background),
                commonAddressBarAnimationHelper.animateFadeIn(icon),
            )
            startTracked {
                TransitionManager.go(firstScene, null)
                sceneRoot.show()
                sceneRoot.alpha = 1f
                TransitionManager.go(secondScene, slideIn)
                onShow()
            }
        }
    }

    override fun removeListener() {
        listener = null
    }

    override fun setListener(animatorListener: TrackersAnimatorListener) {
        listener = animatorListener
    }

    override fun cancelAnimations() {
        trackerSettleJob.cancel()
        trackersFinished = false
        pendingCookieAnimation = null
        addressBarTrackersAnimator.cancelAnimation()
        cancelBadgeAnimation?.invoke()
    }

    private fun createSlideTransition(): Transition = Slide(Gravity.START).apply {
        duration = COOKIES_ANIMATION_DURATION
    }

    @RawRes
    internal fun resolveCookieAnimation(
        isLightMode: Boolean,
        brandIconsEnabled: Boolean,
    ): Int = when {
        brandIconsEnabled && isLightMode -> R.raw.cookie_icon_animated_light_brand_update
        brandIconsEnabled -> R.raw.cookie_icon_animated_dark_brand_update
        isLightMode -> R.raw.cookie_icon_animated_light
        else -> R.raw.cookie_icon_animated_dark
    }

    @DrawableRes
    internal fun resolveAdBlockingIcon(
        @DrawableRes legacyRes: Int,
        rebrandIconsEnabled: Boolean,
    ): Int = if (rebrandIconsEnabled) {
        R.drawable.video_player_color_24_brand_update
    } else {
        legacyRes
    }

    companion object {
        private const val COOKIES_ANIMATION_DELAY = 1000L
        private const val COOKIES_ANIMATION_DURATION = 300L
        private const val COOKIES_ANIMATION_FADE_OUT_DURATION = 800L

        // Allows enough time for the tracker animation to finish and the address bar to settle
        // before starting the cookies animation
        private const val DELAY_BETWEEN_ANIMATIONS_DURATION = 1500L

        private const val AD_BLOCKING_ICON_START_PADDING_DP = 9
    }
}

internal fun addressBarAnimationContext(
    context: Context,
    addressBarRebrandEnabled: Boolean,
): Context = if (addressBarRebrandEnabled) {
    ContextThemeWrapper(context, DesignSystemR.style.ThemeOverlay_Rebrand_AddressBarAnimation)
} else {
    context
}
