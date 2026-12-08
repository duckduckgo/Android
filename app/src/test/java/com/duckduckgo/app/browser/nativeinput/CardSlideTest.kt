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

import android.app.Activity
import android.os.Looper
import android.view.View
import android.widget.FrameLayout
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import java.time.Duration

@RunWith(AndroidJUnit4::class)
class CardSlideTest {

    private lateinit var activity: Activity
    private lateinit var root: FrameLayout
    private var ended = 0

    @Before
    fun setUp() {
        activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        root = FrameLayout(activity)
        activity.setContentView(root)
    }

    @Test
    fun whenTheCardIsNotAttachedThenItRestsAndTheSlideEndsAtOnce() {
        val card = View(activity)

        slideToRestOnScreen(card, offset = 300f) { ended++ }
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(0f, card.translationY)
        assertEquals(1, ended)
        assertFalse(CardSlide.isRunning(card))
    }

    @Test
    fun whenTheCardIsNotShownThenItRestsAndTheSlideEndsAtOnce() {
        val card = attachedCard().apply { visibility = View.GONE }

        slideToRestOnScreen(card, offset = 300f) { ended++ }
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(0f, card.translationY)
        assertEquals(1, ended)
    }

    @Test
    fun whenFramesStopComingMidSlideThenTheSlideStillEnds() {
        val card = attachedCard()

        slideToRestOnScreen(card, offset = 300f) { ended++ }
        card.visibility = View.INVISIBLE
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(RealNativeInputAnimator.ANIMATION_DURATION_MS * 3))

        assertEquals(0f, card.translationY)
        assertEquals(1, ended)
        assertFalse(CardSlide.isRunning(card))
    }

    @Test
    fun whenTheSlideIsCancelledThenItsEndActionNeverRuns() {
        val card = attachedCard()

        slideToRestOnScreen(card, offset = 300f) { ended++ }
        CardSlide.cancel(card)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(RealNativeInputAnimator.ANIMATION_DURATION_MS * 3))

        assertEquals(0f, card.translationY)
        assertEquals(0, ended)
    }

    private fun attachedCard(): View = View(activity).also { card ->
        root.addView(card, FrameLayout.LayoutParams(100, 100))
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.EXACTLY),
        )
        root.layout(0, 0, 1080, 2000)
    }
}
