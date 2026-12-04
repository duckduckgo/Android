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

package com.duckduckgo.adblocking.impl

import android.webkit.WebView
import androidx.annotation.UiThread
import com.duckduckgo.adblocking.impl.domain.AdBlockingStatusChecker
import com.duckduckgo.app.browser.UriString
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.global.model.Site
import com.duckduckgo.app.privacy.db.UserAllowListRepository
import com.duckduckgo.browser.api.JsInjectorPlugin
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.privacy.config.api.UnprotectedTemporary
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import logcat.logcat
import javax.inject.Inject

@SingleIn(AppScope::class)
@ContributesIntoSet(AppScope::class)
class AdBlockingExtensionJsInjectorPlugin @Inject constructor(
    private val statusChecker: AdBlockingStatusChecker,
    repository: AdBlockingExtensionRepository,
    private val domainMatcher: AdBlockingExtensionDomainMatcher,
    private val contingencyMessageHandler: ContingencyMessageHandler,
    private val userAllowListRepository: UserAllowListRepository,
    private val unprotectedTemporary: UnprotectedTemporary,
    @AppCoroutineScope appScope: CoroutineScope,
) : JsInjectorPlugin {

    private val payload: StateFlow<String?> = repository
        .scriptletsFlow()
        .map(::buildScript)
        .stateIn(appScope, SharingStarted.Eagerly, initialValue = null)

    @UiThread
    override fun onPageStarted(
        webView: WebView,
        url: String?,
        isDesktopMode: Boolean?,
        activeExperiments: List<Toggle>,
    ) {
        contingencyMessageHandler.cancelPendingShow()
        if (!statusChecker.canInject()) {
            logcat { "Status checker rejected injection, skipping" }
            return
        }
        if (!domainMatcher.matches(url) && !isProtectedVideoSite(url)) {
            logcat { "No domains matching, skipping" }
            return
        }
        val script = payload.value ?: run {
            logcat { "Empty payload, skipping" }
            return
        }

        logcat { "Injecting script" }
        webView.evaluateJavascript("javascript:$script", null)
    }

    override fun onPageFinished(webView: WebView, url: String?, site: Site?) {
        contingencyMessageHandler.onPageLoaded(webView, url)
    }

    private fun isProtectedVideoSite(url: String?): Boolean {
        if (url == null || VIDEO_SITES.none { UriString.sameOrSubdomain(url, it) }) return false
        return !userAllowListRepository.isUrlInUserAllowList(url) && !unprotectedTemporary.isAnException(url)
    }

    private fun buildScript(scriptlets: List<Scriptlet>): String? =
        scriptlets
            .filter { it.name in ALLOWED_SCRIPTLET_NAMES }
            .takeUnless { it.isEmpty() }
            ?.sortedBy { it.name }
            ?.joinToString(separator = "\n") { it.content }

    private companion object {
        // Unlike YouTube, these sites follow the per-site Protections toggle.
        val VIDEO_SITES = listOf("pornhub.com", "xvideos.com", "xhamster.com", "xnxx.com")
    }
}
