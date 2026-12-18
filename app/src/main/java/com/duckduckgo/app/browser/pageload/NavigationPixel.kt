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

package com.duckduckgo.app.browser.pageload

import com.duckduckgo.app.browser.WebViewPixelName
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesBinding
import javax.inject.Inject
import kotlin.random.Random

/**
 * Counts website navigations. The Android counterpart of iOS's `navigation` and macOS's `m_mac_navigation` pixels,
 * sampled at [SAMPLE_PERCENTAGE]% like iOS.
 */
interface NavigationPixel {
    /**
     * A main-frame page load started. Same-document navigations (fragment changes, history.pushState) never reach
     * WebViewClient.onPageStarted, so they aren't counted, matching iOS.
     */
    fun onMainFrameNavigationStarted()

    companion object {
        const val SAMPLE_PERCENTAGE = 2
    }
}

@ContributesBinding(AppScope::class)
class RealNavigationPixel @Inject constructor(
    private val pixel: Pixel,
    private val random: Random = Random.Default,
) : NavigationPixel {

    override fun onMainFrameNavigationStarted() {
        if (random.nextInt(100) >= NavigationPixel.SAMPLE_PERCENTAGE) return
        // Mirrors the `kind` parameter on iOS and macOS. Only regular (full-page) navigations are reported here;
        // macOS's `client` kind covers same-document navigations, which onPageStarted doesn't see.
        pixel.fire(WebViewPixelName.WEB_NAVIGATION, mapOf(PARAM_KIND to KIND_REGULAR))
    }

    private companion object {
        const val PARAM_KIND = "kind"
        const val KIND_REGULAR = "regular"
    }
}
