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

import android.content.Context
import android.view.View
import android.webkit.WebView
import com.duckduckgo.di.scopes.FragmentScope
import com.duckduckgo.pagetranslation.api.PageTranslation
import com.duckduckgo.pagetranslation.api.TabContent
import com.duckduckgo.pagetranslation.api.TranslationProgress
import com.duckduckgo.pagetranslation.impl.banner.TranslationBannerFactory
import com.duckduckgo.pagetranslation.impl.menu.TabMenu
import com.duckduckgo.pagetranslation.impl.messaging.PageTranslationMessaging
import com.duckduckgo.pagetranslation.impl.session.TabTranslation
import com.duckduckgo.pagetranslation.impl.sheet.LanguagePackSheetPresenter
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@ContributesBinding(FragmentScope::class, binding = binding<PageTranslation>())
@SingleIn(FragmentScope::class)
class RealPageTranslation @Inject constructor(
    private val bannerFactory: TranslationBannerFactory,
    private val attachedWebView: AttachedWebView,
    private val sheetPresenter: LanguagePackSheetPresenter,
    private val tabMenu: TabMenu,
    private val messaging: PageTranslationMessaging,
    private val tabTranslation: TabTranslation,
    private val tabTranslations: WebViewTabTranslations,
) : PageTranslation {

    override val progress: StateFlow<TranslationProgress> = MutableStateFlow(TranslationProgress.Idle)

    override fun getBannerView(context: Context): View = bannerFactory.create(context)

    override fun attach(tabId: String, webView: WebView) {
        tabTranslation.onWebViewAttached()
        attachedWebView.webView?.let(tabTranslations::remove)
        attachedWebView.attach(webView)
        tabTranslations.put(webView, tabTranslation)
        messaging.register(webView)
        sheetPresenter.listen(webView)
        tabMenu.onAttached(tabId)
    }

    override fun detach(webView: WebView) {
        if (attachedWebView.webView !== webView) return

        attachedWebView.detach(webView)
        tabTranslations.remove(webView)
        tabMenu.onDetached()
        tabTranslation.endSession()
    }

    override fun onTabStateChanged(isVisible: Boolean, content: TabContent) {
        tabTranslation.setVisible(isVisible)

        // only a web page can be translated, so content that replaces it, such as an error page or a PDF, ends its translation
        if (content != TabContent.WebPage) tabTranslation.endSession()
        tabMenu.onTabStateChanged(isVisible, content)
    }
}
