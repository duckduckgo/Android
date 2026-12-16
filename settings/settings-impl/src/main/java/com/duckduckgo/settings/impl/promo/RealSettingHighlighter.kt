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

package com.duckduckgo.settings.impl.promo

import android.animation.AnimatorSet
import android.animation.ValueAnimator
import android.graphics.Color
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import androidx.core.animation.doOnEnd
import androidx.core.graphics.ColorUtils
import androidx.core.widget.NestedScrollView
import com.duckduckgo.common.ui.view.getColorFromAttr
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.mobile.android.R
import com.duckduckgo.settings.api.promo.SettingHighlighter
import dev.zacsweers.metro.ContributesBinding
import javax.inject.Inject

@ContributesBinding(AppScope::class)
class RealSettingHighlighter @Inject constructor() : SettingHighlighter {

    override fun scrollToAndHighlight(scrollView: ScrollView, setting: View) =
        scrollToAndHighlight(scrollView, setting) { y -> scrollView.smoothScrollTo(0, y) }

    override fun scrollToAndHighlight(scrollView: NestedScrollView, setting: View) =
        scrollToAndHighlight(scrollView, setting) { y -> scrollView.smoothScrollTo(0, y) }

    private fun scrollToAndHighlight(
        container: ViewGroup,
        setting: View,
        scrollTo: (Int) -> Unit,
    ) {
        setting.post {
            val bounds = Rect()
            setting.getDrawingRect(bounds)
            container.offsetDescendantRectToMyCoords(setting, bounds)
            scrollTo(bounds.top)
            pulse(setting)
        }
    }

    private fun pulse(setting: View) {
        val restingBackground = setting.background
        val highlight = ColorUtils.setAlphaComponent(setting.context.getColorFromAttr(R.attr.daxColorAccentBlue), HIGHLIGHT_ALPHA)
        val pulses = ValueAnimator.ofArgb(Color.TRANSPARENT, highlight, Color.TRANSPARENT, highlight).apply {
            duration = PULSE_DURATION_MS
        }
        val fadeOut = ValueAnimator.ofArgb(highlight, Color.TRANSPARENT).apply {
            startDelay = HOLD_DURATION_MS
            duration = FADE_OUT_DURATION_MS
        }
        listOf(pulses, fadeOut).forEach { animator ->
            animator.addUpdateListener { setting.setBackgroundColor(it.animatedValue as Int) }
        }
        AnimatorSet().apply {
            playSequentially(pulses, fadeOut)
            // Restores the row's ripple, which setBackgroundColor replaced.
            doOnEnd { setting.background = restingBackground }
            start()
        }
    }

    private companion object {
        const val HIGHLIGHT_ALPHA = 0x40
        const val PULSE_DURATION_MS = 1_200L
        const val HOLD_DURATION_MS = 1_000L
        const val FADE_OUT_DURATION_MS = 400L
    }
}
