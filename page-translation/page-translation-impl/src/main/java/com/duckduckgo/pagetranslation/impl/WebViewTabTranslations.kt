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

package com.duckduckgo.pagetranslation.impl

import android.webkit.WebView
import androidx.annotation.MainThread
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.pagetranslation.impl.session.TabTranslation
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import javax.inject.Inject

/** Finds the translation of the tab an attached WebView belongs to, for page events that only carry the WebView. */
interface WebViewTabTranslations {
    @MainThread
    fun put(webView: WebView, tabTranslation: TabTranslation)

    @MainThread
    fun remove(webView: WebView)

    /** Null for a WebView that isn't attached. */
    @MainThread
    fun get(webView: WebView): TabTranslation?
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class RealWebViewTabTranslations @Inject constructor() : WebViewTabTranslations {
    // a tab's translation holds its WebView, so weak keys wouldn't free it: every attach is paired with a detach that removes it
    private val tabs = mutableMapOf<WebView, TabTranslation>()

    override fun put(webView: WebView, tabTranslation: TabTranslation) {
        tabs[webView] = tabTranslation
    }

    override fun remove(webView: WebView) {
        tabs.remove(webView)
    }

    override fun get(webView: WebView): TabTranslation? = tabs[webView]
}
