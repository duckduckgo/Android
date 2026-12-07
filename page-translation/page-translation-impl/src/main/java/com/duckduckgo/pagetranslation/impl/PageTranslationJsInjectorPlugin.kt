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
import com.duckduckgo.app.global.model.Site
import com.duckduckgo.browser.api.JsInjectorPlugin
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.pagetranslation.impl.session.DocumentSampler
import dev.zacsweers.metro.ContributesIntoSet
import javax.inject.Inject

/** Passes a tab's page starts and loaded documents to its translation. */
@ContributesIntoSet(AppScope::class)
class PageTranslationJsInjectorPlugin @Inject constructor(
    private val tabTranslations: WebViewTabTranslations,
    private val sampler: DocumentSampler,
) : JsInjectorPlugin {
    override fun onPageStarted(
        webView: WebView,
        url: String?,
        isDesktopMode: Boolean?,
        activeExperiments: List<Toggle>,
    ) {
        tabTranslations.get(webView)?.onNavigationStarted()
    }

    override fun onPageFinished(webView: WebView, url: String?, site: Site?) {
        if (tabTranslations.get(webView) == null) return

        // the WebView can be detached while the page computes the sample
        sampler.sample(webView) { tabTranslations.get(webView)?.onDocumentLoaded(it.timeOrigin, it.text) }
    }
}
