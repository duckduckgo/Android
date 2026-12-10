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

package com.duckduckgo.app.browser.newtab

import android.app.Activity
import android.os.Looper
import android.view.View
import android.widget.FrameLayout
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

@RunWith(AndroidJUnit4::class)
class ViewFadeTest {

    private lateinit var root: FrameLayout
    private lateinit var view: View

    @Before
    fun setUp() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        root = FrameLayout(activity)
        activity.setContentView(root)
        view = View(activity)
        root.addView(view, FrameLayout.LayoutParams(100, 100))
        ShadowChoreographer.setPaused(true)
    }

    @After
    fun tearDown() {
        ShadowChoreographer.setPaused(false)
    }

    @Test
    fun whenFadingThenAlphaRunsToItsTargetOverTheDurationAndTheEndActionRunsOnce() {
        var ended = 0

        ViewFade.fadeTo(view, alpha = 0f, durationMs = 100) { ended++ }
        frame(0)
        assertEquals(1f, view.alpha)
        assertEquals(0f, ViewFade.target(view))
        frame(50)
        assertEquals(0.5f, view.alpha, 0.01f)
        frame(50)
        frame(16)

        assertEquals(0f, view.alpha)
        assertEquals(1, ended)
        assertFalse(ViewFade.isFading(view))
    }

    @Test
    fun whenAFadeStartsAnotherAsItEndsThenTheNextOneRunsFromThatSameFrame() {
        ViewFade.fadeTo(view, alpha = 0f, durationMs = 100) {
            ViewFade.fadeTo(view, alpha = 1f, durationMs = 100)
        }
        frame(0)
        frame(100)
        assertEquals(0f, view.alpha)
        frame(50)

        assertEquals(0.5f, view.alpha, 0.01f)
    }

    @Test
    fun whenAFadeWaitsForItsGateThenItHoldsAndStartsOnlyOnceTheGateOpens() {
        view.alpha = 0f
        var open = false
        var started = 0

        ViewFade.fadeTo(view, alpha = 1f, durationMs = 100, after = { open }, onStart = {
            started++
            true
        })
        frame(0)
        frame(200)
        assertEquals(0f, view.alpha)
        assertNull(ViewFade.target(view))
        open = true
        frame(16)
        frame(50)

        assertEquals(1, started)
        assertEquals(0.5f, view.alpha, 0.01f)
    }

    @Test
    fun whenAGatedFadeIsHandedOverAsAnotherEndsThenItsGateIsFirstAskedOnTheNextFrame() {
        val asked = mutableListOf<Long>()
        var frames = 0L
        ViewFade.fadeTo(view, alpha = 0f, durationMs = 100) {
            ViewFade.fadeTo(view, alpha = 1f, durationMs = 100, after = {
                asked += frames
                true
            })
        }

        frame(0).also { frames++ }
        frame(100).also { frames++ }
        assertTrue(asked.isEmpty())
        frame(16)

        assertEquals(listOf(2L), asked)
    }

    @Test
    fun whenAFadeDropsItselfAtItsGateThenTheViewStaysAsItIsAndTheEndActionNeverRuns() {
        view.alpha = 0f
        var ended = 0

        ViewFade.fadeTo(view, alpha = 1f, durationMs = 100, onStart = { false }) { ended++ }
        frame(0)
        frame(200)

        assertEquals(0f, view.alpha)
        assertEquals(0, ended)
        assertFalse(ViewFade.isFading(view))
    }

    @Test
    fun whenSnappedThenTheFadeStopsWithoutItsEndAction() {
        var ended = 0
        ViewFade.fadeTo(view, alpha = 0f, durationMs = 100) { ended++ }
        frame(0)

        ViewFade.snap(view, 1f)
        frame(200)

        assertEquals(1f, view.alpha)
        assertEquals(0, ended)
        assertFalse(ViewFade.isFading(view))
    }

    @Test
    fun whenTheViewIsOffTheWindowThenItTakesTheTargetAtOnce() {
        val detached = View(root.context)
        var ended = 0

        ViewFade.fadeTo(detached, alpha = 0f, durationMs = 100) { ended++ }

        assertEquals(0f, detached.alpha)
        assertEquals(1, ended)
        assertTrue(!ViewFade.isFading(detached))
    }

    private fun frame(advanceMs: Long) {
        ShadowSystemClock.advanceBy(Duration.ofMillis(advanceMs))
        shadowOf(Looper.getMainLooper()).idle()
        root.viewTreeObserver.dispatchOnPreDraw()
    }
}
