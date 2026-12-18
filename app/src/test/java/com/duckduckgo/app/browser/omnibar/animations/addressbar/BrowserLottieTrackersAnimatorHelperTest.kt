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

import android.content.ContextWrapper
import android.graphics.drawable.ColorDrawable
import android.os.Looper
import android.view.View
import android.widget.FrameLayout
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.airbnb.lottie.LottieAnimationView
import com.duckduckgo.app.browser.R
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.ui.store.AppBrandDesignUpdateToggles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.spy
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.Shadows.shadowOf
import java.time.Duration
import com.duckduckgo.mobile.android.R as DesignSystemR

@RunWith(AndroidJUnit4::class)
class BrowserLottieTrackersAnimatorHelperTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext.let { base ->
        val resources = spy(base.resources)
        doReturn(ColorDrawable()).whenever(resources).getDrawable(eq(DesignSystemR.drawable.animated_icon_dummy_background), anyOrNull())
        object : ContextWrapper(base) {
            override fun getResources() = resources
        }
    }
    private val toggles = mock<AppBrandDesignUpdateToggles>().also { whenever(it.addressBar()).thenReturn(mock()) }
    private val commonHelper = CommonAddressBarAnimationHelper()
    private val testee = BrowserLottieTrackersAnimatorHelper(
        coroutineRule.testDispatcherProvider,
        mock(),
        AddressBarTrackersAnimator(TrackerCountAnimator(), commonHelper, toggles),
        commonHelper,
        toggles,
    )
    private val scene = FrameLayout(context).apply { visibility = View.GONE }
    private val background = View(context).apply { alpha = 0f }
    private val omnibarText = View(context)
    private val shield = View(context).apply { alpha = 0.6f }
    private val cookie = mock<LottieAnimationView>()

    @Test
    fun whenCookieFadeIsCanceledThenItsCompletionCannotShowTheScene() {
        scene.addView(View(context))
        requestCookie(enqueue = false)

        testee.cancelAnimations()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5))

        verify(cookie, never()).playAnimation()
        assertEquals(View.GONE, scene.visibility)
        assertEquals(0, scene.childCount)
        assertEquals(1f, omnibarText.alpha, 0f)
        assertEquals(0.6f, shield.alpha, 0f)
        assertEquals(0f, background.alpha, 0f)
    }

    @Test
    fun whenTrackersAreSkippedThenQueuedCookiePlaysOnce() {
        requestCookie(enqueue = true)

        skipTrackers()
        skipTrackers()

        verify(cookie).setAnimation(R.raw.cookie_icon_animated_dark)
        assertNotNull(background.background)
        testee.cancelAnimations()
    }

    @Test
    fun whenQueueIsCanceledThenSkippedTrackersCannotRestartIt() {
        requestCookie(enqueue = true)
        testee.cancelAnimations()

        skipTrackers()

        verify(cookie, never()).setAnimation(R.raw.cookie_icon_animated_dark)
    }

    private fun requestCookie(enqueue: Boolean) {
        testee.createCookiesAnimation(
            context,
            listOf(omnibarText),
            listOf(shield),
            background,
            cookie,
            scene,
            cookieCosmeticHide = false,
            enqueueCookieAnimation = enqueue,
        )
    }

    private fun skipTrackers() {
        testee.startAddressBarTrackersAnimation(
            context,
            scene,
            background,
            mock(),
            listOf(omnibarText),
            listOf(shield),
            entities = null,
        )
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()
    }
}
