/*
 * Copyright (c) 2022 DuckDuckGo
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

package com.duckduckgo.autoconsent.impl

import android.webkit.WebView
import com.duckduckgo.app.browser.UriString
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.di.IsMainProcess
import com.duckduckgo.app.privacy.db.UserAllowListRepository
import com.duckduckgo.autoconsent.api.Autoconsent
import com.duckduckgo.autoconsent.api.AutoconsentCallback
import com.duckduckgo.autoconsent.impl.AutoconsentInterface.Companion.AUTOCONSENT_INTERFACE
import com.duckduckgo.autoconsent.impl.cache.AutoconsentSettingsCache
import com.duckduckgo.autoconsent.impl.handlers.ReplyHandler
import com.duckduckgo.autoconsent.impl.remoteconfig.AutoconsentExceptionsRepository
import com.duckduckgo.autoconsent.impl.remoteconfig.AutoconsentFeature
import com.duckduckgo.autoconsent.impl.store.AutoconsentSettingsRepository
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.common.utils.plugins.PluginPoint
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.privacy.config.api.PrivacyConfigCallbackPlugin
import com.duckduckgo.privacy.config.api.UnprotectedTemporary
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject

@ContributesBinding(
    scope = AppScope::class,
    binding = binding<Autoconsent>(),
)
@ContributesIntoSet(
    scope = AppScope::class,
    binding = binding<PrivacyConfigCallbackPlugin>(),
)
class RealAutoconsent @Inject constructor(
    private val messageHandlerPlugins: PluginPoint<MessageHandlerPlugin>,
    private val settingsRepository: AutoconsentSettingsRepository,
    private val autoconsentExceptionsRepository: AutoconsentExceptionsRepository,
    private val autoconsent: AutoconsentFeature,
    private val userAllowlistRepository: UserAllowListRepository,
    private val unprotectedTemporary: UnprotectedTemporary,
    private val settingsCache: AutoconsentSettingsCache,
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
    private val dispatcherProvider: DispatcherProvider,
    @IsMainProcess isMainProcess: Boolean,
    private val cpmPerfLogger: CpmPerfLogger,
) : Autoconsent, PrivacyConfigCallbackPlugin {

    private lateinit var autoconsentJs: String

    init {
        if (isMainProcess) {
            cacheSettingsFromConfig()
        }
    }

    override fun injectAutoconsent(webView: WebView, url: String) {
        // CPM rule-count measurement only: log when and whether the bundle is injected.
        val cpmStartEpoch = cpmPerfLogger.epochMs()
        val cpmStart = cpmPerfLogger.nowMs()
        var cpmEvalCallMs: Double? = null
        val injected = isAutoconsentEnabled() && !urlInUserAllowList(url) && !isAnException(url)
        val cpmDecisionMs = cpmPerfLogger.nowMs() - cpmStart
        if (injected) {
            val js = getFunctionsJS()
            val cpmEvalStart = cpmPerfLogger.nowMs()
            webView.evaluateJavascript("javascript:$js", null)
            cpmEvalCallMs = cpmPerfLogger.nowMs() - cpmEvalStart
        }
        cpmPerfLogger.log(
            mapOf(
                "kind" to "inject",
                "url" to url,
                "injected" to injected,
                "webViewId" to System.identityHashCode(webView),
                "injectStartEpochMs" to cpmStartEpoch,
                "decisionMs" to cpmDecisionMs,
                "evalCallMs" to cpmEvalCallMs,
            ),
        )
    }

    override fun addJsInterface(webView: WebView, autoconsentCallback: AutoconsentCallback) {
        webView.addJavascriptInterface(
            AutoconsentInterface(messageHandlerPlugins, webView, autoconsentCallback),
            AUTOCONSENT_INTERFACE,
        )
    }

    override fun changeSetting(setting: Boolean) {
        settingsRepository.userSetting = setting
    }

    override fun changeClickAcceptEnabled(enabled: Boolean) {
        settingsRepository.clickAcceptEnabled = enabled
    }

    override fun isSettingEnabled(): Boolean {
        return settingsRepository.userSetting
    }

    override fun isClickAcceptEnabled(): Boolean {
        return settingsRepository.clickAcceptEnabled
    }

    override fun isAutoconsentEnabled(): Boolean {
        return isEnabled() && isSettingEnabled()
    }

    override fun setAutoconsentOptOut(webView: WebView) {
        settingsRepository.userSetting = true
        webView.evaluateJavascript("javascript:${ReplyHandler.constructReply("""{ "type": "optOut" }""")}", null)
    }

    override fun setAutoconsentOptIn() {
        settingsRepository.userSetting = false
    }

    override fun firstPopUpHandled() {
        settingsRepository.firstPopupHandled = true
    }

    private fun urlInUserAllowList(url: String): Boolean {
        return try {
            userAllowlistRepository.isUrlInUserAllowList(url)
        } catch (e: Exception) {
            false
        }
    }

    private fun isEnabled(): Boolean {
        return autoconsent.self().isEnabled()
    }

    private fun isAnException(url: String): Boolean {
        return matches(url) || unprotectedTemporary.isAnException(url)
    }

    private fun matches(url: String): Boolean {
        return autoconsentExceptionsRepository.exceptions.any { UriString.sameOrSubdomain(url, it.domain) }
    }

    private fun getFunctionsJS(): String {
        if (!this::autoconsentJs.isInitialized) {
            autoconsentJs = JsReader.loadJs("autoconsent-bundle.js")
        }
        return autoconsentJs
    }

    override fun onPrivacyConfigDownloaded() {
        settingsRepository.invalidateCache()
        cacheSettingsFromConfig()
    }

    private fun cacheSettingsFromConfig() {
        appCoroutineScope.launch(dispatcherProvider.io()) {
            val settingsJson = autoconsent.self().getSettings()
            if (settingsCache.getHash() != settingsJson.hashCode()) {
                settingsJson?.let {
                    settingsCache.updateSettings(it)
                }
            }
        }
    }
}
