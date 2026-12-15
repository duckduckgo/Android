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

package com.duckduckgo.app.tabs.ui.transition

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.graphics.RectF
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.app.browser.tabs.transition.SwitcherOpenCapture
import com.duckduckgo.app.browser.tabs.transition.SwitcherOpenMotion
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(AndroidJUnit4::class)
@Config(sdk = [28])
class SwitcherOpenPlayerTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val root = FrameLayout(context)
    private val grid = View(context)
    private val backdrop = ImageView(context).apply { visibility = View.GONE }
    private val page = ImageView(context).apply { visibility = View.GONE }
    private val motion = SwitcherOpenMotion(durationMs = 300L)
    private val capture = SwitcherOpenCapture(
        tabId = "a",
        window = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888),
        page = Rect(0, 100, WIDTH, HEIGHT - 100),
        cardPreview = null,
    )

    private val testee = SwitcherOpenPlayer(backdrop, page)

    @Before
    fun setUp() {
        listOf(grid, backdrop, page).forEach { root.addView(it, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)) }
        root.measure(
            View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY),
        )
        root.layout(0, 0, WIDTH, HEIGHT)
        grid.alpha = 0f
    }

    @After
    fun tearDown() {
        testee.finish()
        setAnimatorDurationScale(1f)
    }

    @Test
    fun whenCoveredThenBothOverlaysShowTheCapture() {
        testee.cover(capture)

        assertEquals(View.VISIBLE, backdrop.visibility)
        assertEquals(View.VISIBLE, page.visibility)
        assertTrue(testee.isActive)
    }

    @Test
    fun whenZoomRunsToTheEndThenRevealIsOpaqueAndOverlaysGone() {
        var ended = 0
        testee.cover(capture)
        testee.zoom(TARGET, CLIP, cornerRadius = 12f, reveal = listOf(grid), motion = motion) { ended++ }

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1_000))

        assertFinished()
        assertEquals(1, ended)
    }

    @Test
    fun whenFinishedMidZoomThenRevealIsOpaqueAndOverlaysGone() {
        var ended = 0
        testee.cover(capture)
        testee.zoom(TARGET, CLIP, cornerRadius = 12f, reveal = listOf(grid), motion = motion) { ended++ }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))

        testee.finish()

        assertFinished()
        assertEquals(1, ended)
    }

    @Test
    fun whenFinishedTwiceThenOnEndRunsOnce() {
        var ended = 0
        testee.cover(capture)
        testee.fade(reveal = listOf(grid), motion = motion) { ended++ }

        testee.finish()
        testee.finish()

        assertEquals(1, ended)
    }

    @Test
    fun whenAnimatorsDisabledThenZoomEndsImmediately() {
        var ended = 0
        testee.cover(capture)
        setAnimatorDurationScale(0f)

        testee.zoom(TARGET, CLIP, cornerRadius = 12f, reveal = listOf(grid), motion = motion) { ended++ }

        assertFinished()
        assertEquals(1, ended)
    }

    @Test
    fun whenNothingWasCoveredThenFadeEndsImmediately() {
        var ended = 0

        testee.fade(reveal = listOf(grid), motion = motion) { ended++ }

        assertFinished()
        assertEquals(1, ended)
    }

    private fun assertFinished() {
        assertEquals(1f, grid.alpha)
        assertEquals(View.GONE, backdrop.visibility)
        assertEquals(View.GONE, page.visibility)
        assertNull(backdrop.drawable)
        assertNull(page.drawable)
        assertTrue(!testee.isActive)
    }

    private fun setAnimatorDurationScale(scale: Float) {
        ValueAnimator::class.java.getDeclaredMethod("setDurationScale", Float::class.javaPrimitiveType).invoke(null, scale)
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, scale)
    }

    private companion object {
        const val WIDTH = 1080
        const val HEIGHT = 2400
        val TARGET = RectF(200f, 300f, 287f, 462f)
        val CLIP = Rect(100, 300, 400, 462)
    }
}
