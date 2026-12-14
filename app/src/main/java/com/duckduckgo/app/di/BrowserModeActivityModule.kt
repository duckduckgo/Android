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

package com.duckduckgo.app.di

import android.content.Context
import androidx.appcompat.app.AppCompatActivity
import com.duckduckgo.app.browser.LongPressHandler
import com.duckduckgo.app.browser.WebViewLongPressHandler
import com.duckduckgo.app.browser.customtabs.CustomTabActivity
import com.duckduckgo.app.browser.webview.WebViewActivity
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.browsermode.api.BrowserModeStateHolder
import com.duckduckgo.browsermode.api.FireMode
import com.duckduckgo.browsermode.api.RegularMode
import com.duckduckgo.customtabs.api.CustomTabDetector
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.duckchat.api.DuckAiAskActions
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn

/**
 * Provides the activity-frozen [BrowserMode] binding, intentionally scoped to [ActivityScope] only
 * (not [AppScope]), plus the unqualified bindings that are derived from it for that same activity:
 * [TabRepository] and [LongPressHandler].
 *
 * Activity- and fragment-scoped consumers (BrowserViewModel, BrowserTabViewModel,
 * OmnibarLayoutViewModel, etc.) are recreated whenever the browser mode changes, so each new
 * instance resolves the right mode — and anything derived from it — at construction time.
 */
@ContributesTo(ActivityScope::class)
@BindingContainer
class BrowserModeActivityModule {
    /**
     * The activity's [BrowserMode] is captured **once** at activity-component creation
     * (`@SingleIn(ActivityScope::class)` on [provideActivityBrowserMode]) and reused for
     * every unqualified [TabRepository] resolution within that activity. This guarantees a frozen
     * mode for the activity's lifetime even if [BrowserModeStateHolder.currentMode] changes
     * mid-construction — the activity recreates on real mode changes, so the next instance
     * captures the new value cleanly.
     *
     * [CustomTabActivity] and [WebViewActivity] always resolve to [BrowserMode.REGULAR] regardless of
     * the state holder: Custom Tabs are launched by third-party apps, and [WebViewActivity] is a
     * standalone in-app web viewer (help/settings/external links), not a browser tab. Neither should
     * inherit the user's Fire-mode session, and both keep their WebView on the default profile.
     */
    @Suppress("DenyListedApi")
    @Provides
    @SingleIn(ActivityScope::class)
    fun provideActivityBrowserMode(
        activity: AppCompatActivity,
        browserModeStateHolder: BrowserModeStateHolder,
    ): BrowserMode = when (activity) {
        is CustomTabActivity, is WebViewActivity -> BrowserMode.REGULAR
        else -> browserModeStateHolder.currentMode.value
    }

    /**
     * AppScope-singleton consumers cannot reach this binding — they must inject the qualified
     * [@RegularMode] or [@FireMode] variants (or both) explicitly, which is what they want anyway:
     * cross-mode work like data clearing operates on both, and one-shot app-launch logic should
     * pick a specific mode rather than silently follow whatever the user last toggled.
     */
    @Provides
    fun provideUnqualifiedTabRepository(
        @RegularMode regular: TabRepository,
        @FireMode fire: TabRepository,
        activityMode: BrowserMode,
    ): TabRepository = when (activityMode) {
        BrowserMode.REGULAR -> regular
        BrowserMode.FIRE -> fire
    }

    /**
     * [WebViewLongPressHandler] only reports the mode for pixels, so it can take the frozen
     * [BrowserMode] directly rather than the live [BrowserModeStateHolder] — its sole consumer,
     * [BrowserTabViewModel][com.duckduckgo.app.browser.BrowserTabViewModel], is fragment-scoped and
     * gets recreated on a real mode change just like the other consumers above.
     */
    @Provides
    fun provideWebViewLongPressHandler(
        context: Context,
        pixel: Pixel,
        customTabDetector: CustomTabDetector,
        activityMode: BrowserMode,
        duckAiAskActions: DuckAiAskActions,
    ): LongPressHandler = WebViewLongPressHandler(context, pixel, customTabDetector, activityMode, duckAiAskActions)
}
