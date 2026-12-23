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

import android.animation.ValueAnimator
import android.view.View
import android.view.ViewTreeObserver
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.OvershootInterpolator
import androidx.core.view.isNotEmpty
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.LinearSmoothScroller
import androidx.recyclerview.widget.RecyclerView
import com.duckduckgo.app.browser.R
import com.duckduckgo.app.browser.databinding.ViewInactiveTabsTipBinding
import com.duckduckgo.common.ui.view.toPx

/**
 * The one-time tip that floats over the tabs and leads to the Inactive Tabs banner at the top of [tabsRecycler].
 * It stays just below the banner, or below the toolbar once the banner is scrolled away.
 */
class InactiveTabsTipView(
    private val binding: ViewInactiveTabsTipBinding,
    private val tabsRecycler: RecyclerView,
    private val bannerView: () -> View?,
) {
    private val tip: View = binding.root
    private var isLanding = false
    private var dropIn: ValueAnimator? = null

    private val keepInPlace = ViewTreeObserver.OnPreDrawListener {
        if (tabsRecycler.isNotEmpty()) {
            if (dropIn == null) startDropIn()
            place()
        }
        true
    }

    fun render(tabCount: Int?) {
        if (isLanding) return
        if (tabCount == null) {
            hide()
            return
        }
        val resources = tip.resources
        binding.inactiveTabsTipTitle.text = resources.getQuantityString(R.plurals.inactiveTabsTipTitle, tabCount, tabCount)
        binding.inactiveTabsTipBody.text = resources.getQuantityString(R.plurals.inactiveTabsTipBody, tabCount)
        if (!tip.isVisible) show()
    }

    private fun show() {
        tip.alpha = 0f
        tip.isVisible = true
        tabsRecycler.viewTreeObserver.addOnPreDrawListener(keepInPlace)
    }

    private fun hide() {
        tabsRecycler.viewTreeObserver.removeOnPreDrawListener(keepInPlace)
        dropIn?.cancel()
        dropIn = null
        tip.animate().cancel()
        tip.isVisible = false
    }

    private fun startDropIn() {
        dropIn = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = DROP_IN_MS
            addUpdateListener {
                tip.alpha = it.animatedFraction
                place()
            }
            start()
        }
    }

    private fun place() {
        // The banner's position is relative to the recycler, which starts below the status bar when the toolbar is at the bottom.
        val belowBanner = bannerView()?.let { tabsRecycler.top + it.bottom + BANNER_GAP_DP.toPx(tip.context) - tip.top } ?: 0
        val hiddenFraction = 1f - (dropIn?.animatedFraction ?: 1f)
        // Dropping in from the toolbar would cross the banner, so below the banner the tip only fades in.
        tip.translationY = if (belowBanner > 0) belowBanner.toFloat() else -tip.height * hiddenFraction
    }

    fun leadToBanner() {
        if (isLanding || !tip.isVisible) return
        isLanding = true
        binding.inactiveTabsTipShowMe.isClickable = false
        scrollToTop {
            val banner = bannerView()
            fadeOut { banner?.let(::bounce) }
        }
    }

    private fun fadeOut(onEnd: () -> Unit) {
        tip.animate()
            .alpha(0f)
            .setStartDelay(LANDED_PAUSE_MS)
            .setDuration(FADE_OUT_MS)
            .withEndAction {
                tip.animate().startDelay = 0
                hide()
                binding.inactiveTabsTipShowMe.isClickable = true
                isLanding = false
                onEnd()
            }
            .start()
    }

    private fun bounce(banner: View) {
        banner.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null)
        banner.animate()
            .scaleX(BANNER_SCALE)
            .scaleY(BANNER_SCALE)
            .setDuration(BANNER_GROW_MS)
            .withEndAction {
                banner.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(BANNER_SETTLE_MS)
                    .setInterpolator(OvershootInterpolator(BANNER_SETTLE_TENSION))
                    .withEndAction { banner.animate().interpolator = null }
                    .start()
            }
            .start()
    }

    private fun scrollToTop(onArrived: () -> Unit) {
        val layoutManager = tabsRecycler.layoutManager as? LinearLayoutManager ?: return onArrived()
        // Scrolling smoothly past hundreds of tabs would take seconds, so only the last stretch is animated.
        if (layoutManager.findFirstVisibleItemPosition() > MAX_SMOOTH_SCROLL_ITEMS) tabsRecycler.scrollToPosition(MAX_SMOOTH_SCROLL_ITEMS)

        val scroller = object : LinearSmoothScroller(tabsRecycler.context) {
            override fun getVerticalSnapPreference(): Int = SNAP_TO_START

            override fun onStop() {
                super.onStop()
                tabsRecycler.post { whenScrollSettles(onArrived) }
            }
        }
        scroller.targetPosition = 0
        tabsRecycler.post { layoutManager.startSmoothScroll(scroller) }
    }

    private fun whenScrollSettles(action: () -> Unit) {
        if (tabsRecycler.scrollState == RecyclerView.SCROLL_STATE_IDLE) return action()
        tabsRecycler.addOnScrollListener(
            object : RecyclerView.OnScrollListener() {
                override fun onScrollStateChanged(
                    recyclerView: RecyclerView,
                    newState: Int,
                ) {
                    if (newState != RecyclerView.SCROLL_STATE_IDLE) return
                    recyclerView.removeOnScrollListener(this)
                    recyclerView.post(action)
                }
            },
        )
    }

    private companion object {
        const val DROP_IN_MS = 250L
        const val LANDED_PAUSE_MS = 150L
        const val FADE_OUT_MS = 150L
        const val BANNER_GAP_DP = 8
        const val BANNER_SCALE = 1.04f
        const val BANNER_GROW_MS = 150L
        const val BANNER_SETTLE_MS = 350L
        const val BANNER_SETTLE_TENSION = 4f
        const val MAX_SMOOTH_SCROLL_ITEMS = 12
    }
}
