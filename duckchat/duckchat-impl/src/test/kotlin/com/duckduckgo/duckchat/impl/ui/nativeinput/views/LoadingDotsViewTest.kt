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

import android.app.Activity
import android.os.Looper
import android.view.ContextThemeWrapper
import android.widget.FrameLayout
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.duckchat.impl.ui.nativeinput.views.LoadingDotsView.Companion.dotAlpha
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class LoadingDotsViewTest {

    private val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    private val dots = LoadingDotsView(ContextThemeWrapper(activity, com.duckduckgo.mobile.android.R.style.Theme_DuckDuckGo_Light))

    // Robolectric never makes the window visible, so the framework's visibility callback is driven directly.
    @Test
    fun whenItBecomesVisibleThenItAnimatesAndWhenHiddenThenItStops() {
        assertFalse(dots.isAnimating)

        dots.onVisibilityAggregated(true)
        assertTrue(dots.isAnimating)

        dots.onVisibilityAggregated(false)
        assertFalse(dots.isAnimating)
    }

    @Test
    fun whenDetachedThenItStops() {
        val container = FrameLayout(activity).also { activity.setContentView(it) }
        container.addView(dots)
        shadowOf(Looper.getMainLooper()).idle()
        dots.onVisibilityAggregated(true)

        container.removeView(dots)

        assertFalse(dots.isAnimating)
    }

    @Test
    fun whenPhaseIsOnADotThenThatDotLeadsAndTheOnesBehindFade() {
        assertEquals(0.24f, dotAlpha(phase = 1f, dot = 1), DELTA)
        assertEquals(0.16f, dotAlpha(phase = 1f, dot = 0), DELTA)
        assertEquals(0.09f, dotAlpha(phase = 1f, dot = 2), DELTA)
    }

    @Test
    fun whenPhaseIsBetweenDotsThenOpacityMovesHalfway() {
        assertEquals(0.20f, dotAlpha(phase = 0.5f, dot = 0), DELTA)
        assertEquals(0.165f, dotAlpha(phase = 0.5f, dot = 1), DELTA)
    }

    @Test
    fun whenPhaseCompletesACycleThenItMatchesTheStart() {
        for (dot in 0..2) {
            assertEquals(dotAlpha(phase = 0f, dot = dot), dotAlpha(phase = 3f, dot = dot), DELTA)
        }
    }

    private companion object {
        const val DELTA = 0.0001f
    }
}
