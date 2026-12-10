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
import androidx.core.net.toUri
import com.duckduckgo.adblocking.impl.domain.AdBlockingStatusChecker
import com.duckduckgo.adblocking.impl.remoteconfig.AdBlockingExtensionFeature
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.global.model.Site
import com.duckduckgo.browser.api.JsInjectorPlugin
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.feature.toggles.api.Toggle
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
    private val videoSites: AdBlockingVideoSites,
    private val feature: AdBlockingExtensionFeature,
    private val contingencyMessageHandler: ContingencyMessageHandler,
    @AppCoroutineScope appScope: CoroutineScope,
) : JsInjectorPlugin {

    private val payload: StateFlow<Payload?> = repository
        .scriptletsFlow()
        .map(::buildPayload)
        .stateIn(appScope, SharingStarted.Eagerly, initialValue = null)

    @UiThread
    override fun onPageStarted(
        webView: WebView,
        url: String?,
        isDesktopMode: Boolean?,
        activeExperiments: List<Toggle>,
    ) {
        contingencyMessageHandler.cancelPendingShow()
        when (val current = payload.value) {
            null -> logcat { "Empty payload, skipping" }
            is Payload.Scriptlets -> injectScriptlets(webView, url, current.script)
            is Payload.ContentScripts -> injectContentScripts(webView, url, current.entries)
        }
    }

    override fun onPageFinished(webView: WebView, url: String?, site: Site?) {
        contingencyMessageHandler.onPageLoaded(webView, url)
    }

    private fun injectScriptlets(webView: WebView, url: String?, script: String) {
        if (!statusChecker.canInject()) {
            logcat { "Status checker rejected injection, skipping" }
            return
        }
        if (!isVideoSite(url)) {
            logcat { "No domains matching, skipping" }
            return
        }

        logcat { "Injecting script" }
        webView.evaluateJavascript("javascript:$script", null)
    }

    private fun injectContentScripts(webView: WebView, url: String?, entries: List<ContentScriptPayload>) {
        val uri = url?.toUri() ?: return
        val adBlockingOn by lazy { statusChecker.canInject() }
        val onVideoSite by lazy { isVideoSite(url) }
        val allUsersOn by lazy { feature.self().isEnabled() && feature.allUsersScripts().isEnabled() }

        // Android has no isolated world, so every entry runs in the page's main world whatever its `world` says.
        entries.forEach { entry ->
            val shouldRun = when (entry.contentScript.group) {
                ContentScriptGroup.AD_BLOCKING -> adBlockingOn && (entry.contentScript.appliesTo(uri) || (entry.runsOnVideoSites && onVideoSite))
                ContentScriptGroup.ALL_USERS -> allUsersOn && entry.contentScript.appliesTo(uri)
            }
            if (shouldRun) {
                logcat { "Injecting ${entry.contentScript.group} content script" }
                webView.evaluateJavascript("javascript:${entry.script}", null)
            }
        }
    }

    private fun isVideoSite(url: String?): Boolean = domainMatcher.matches(url) || videoSites.shouldInject(url)

    private fun buildPayload(scriptlets: List<Scriptlet>): Payload? {
        val contentByName = scriptlets.associate { it.name to it.content }
        val contentScripts = contentByName[EXTENSION_MANIFEST_NAME]?.let(ContentScriptsParser::parse)
            ?: return buildScript(scriptlets)?.let(Payload::Scriptlets)
        return Payload.ContentScripts(
            contentScripts.mapNotNull { contentScript ->
                // Empty placeholder files aren't stored, so we run whichever of the entry's files we have.
                contentScript.js
                    .mapNotNull(contentByName::get)
                    .takeUnless { it.isEmpty() }
                    ?.let { files ->
                        ContentScriptPayload(
                            contentScript = contentScript,
                            script = files.joinToString(separator = "\n"),
                            runsOnVideoSites = contentScript.js.all { it in ALLOWED_SCRIPTLET_NAMES },
                        )
                    }
            },
        )
    }

    private fun buildScript(scriptlets: List<Scriptlet>): String? =
        scriptlets
            .filter { it.name in ALLOWED_SCRIPTLET_NAMES }
            .takeUnless { it.isEmpty() }
            ?.sortedBy { it.name }
            ?.joinToString(separator = "\n") { it.content }

    private sealed interface Payload {
        data class Scriptlets(val script: String) : Payload
        data class ContentScripts(val entries: List<ContentScriptPayload>) : Payload
    }

    /**
     * [runsOnVideoSites] is true for entries made only of the uBlock Origin bundles. These also run on YouTube and on the
     * `videoSites` domains (where that sub-feature checks Protections), whatever their own matches say.
     */
    private data class ContentScriptPayload(
        val contentScript: ContentScript,
        val script: String,
        val runsOnVideoSites: Boolean,
    )
}
