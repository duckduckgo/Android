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

package com.duckduckgo.autoconsent.impl.handlers

import android.webkit.WebView
import androidx.core.net.toUri
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.autoconsent.api.AutoconsentCallback
import com.duckduckgo.autoconsent.api.AutoconsentResult
import com.duckduckgo.autoconsent.impl.AutoconsentHeuristicModeProvider
import com.duckduckgo.autoconsent.impl.AutoconsentReloadLoopDetector
import com.duckduckgo.autoconsent.impl.CpmPerfLogger
import com.duckduckgo.autoconsent.impl.MessageHandlerPlugin
import com.duckduckgo.autoconsent.impl.adapters.JSONObjectAdapter
import com.duckduckgo.autoconsent.impl.cache.AutoconsentSettingsCache
import com.duckduckgo.autoconsent.impl.pixels.AutoConsentPixel
import com.duckduckgo.autoconsent.impl.pixels.AutoconsentPixelManager
import com.duckduckgo.autoconsent.impl.remoteconfig.AutoconsentFeature
import com.duckduckgo.autoconsent.impl.remoteconfig.AutoconsentFeatureModels.CompactRules
import com.duckduckgo.autoconsent.impl.store.AutoconsentSettingsRepository
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.common.utils.isHttp
import com.duckduckgo.common.utils.isHttps
import com.duckduckgo.di.scopes.AppScope
import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.Moshi
import dev.zacsweers.metro.ContributesIntoSet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import logcat.logcat
import javax.inject.Inject

@ContributesIntoSet(AppScope::class)
class InitMessageHandlerPlugin @Inject constructor(
    @AppCoroutineScope val appCoroutineScope: CoroutineScope,
    private val dispatcherProvider: DispatcherProvider,
    private val settingsRepository: AutoconsentSettingsRepository,
    private val settingsCache: AutoconsentSettingsCache,
    private val autoconsentFeature: AutoconsentFeature,
    private val autoconsentPixelManager: AutoconsentPixelManager,
    private val reloadLoopDetector: AutoconsentReloadLoopDetector,
    private val heuristicModeProvider: AutoconsentHeuristicModeProvider,
    private val cpmPerfLogger: CpmPerfLogger,
) : MessageHandlerPlugin {

    private val moshi = Moshi.Builder().add(JSONObjectAdapter()).build()

    override fun process(
        messageType: String,
        jsonString: String,
        webView: WebView,
        autoconsentCallback: AutoconsentCallback,
    ) {
        if (supportedTypes.contains(messageType)) {
            // CPM rule-count measurement only: time the handler from the JS bridge call to the reply call.
            val cpmStart = cpmPerfLogger.nowMs()
            val cpmStartEpoch = cpmPerfLogger.epochMs()
            val cpmTimes = mutableMapOf<String, Any?>()
            var cpmMessage: InitMessage? = null
            fun cpmLog(outcome: String, reply: String? = null) {
                cpmPerfLogger.log(
                    mapOf(
                        "kind" to "init",
                        "outcome" to outcome,
                        "url" to cpmMessage?.url,
                        "instanceId" to cpmMessage?.instanceId,
                        "webViewId" to System.identityHashCode(webView),
                        "handlerStartEpochMs" to cpmStartEpoch,
                        "handlerMs" to cpmPerfLogger.nowMs() - cpmStart,
                    ) + cpmTimes,
                    measureBytesOf = reply,
                )
            }
            appCoroutineScope.launch(dispatcherProvider.io()) {
                cpmTimes["toIoMs"] = cpmPerfLogger.nowMs() - cpmStart
                try {
                    val message: InitMessage = parseMessage(jsonString) ?: return@launch cpmLog("malformed")
                    cpmMessage = message
                    val url = message.url
                    val uri = url.toUri()

                    if (!uri.isHttp && !uri.isHttps) {
                        return@launch cpmLog("nonHttp")
                    }

                    reloadLoopDetector.updateUrl(webView, url)

                    if (!settingsRepository.userSetting) {
                        autoconsentPixelManager.fireDailyPixel(AutoConsentPixel.AUTOCONSENT_DISABLED_FOR_SITE_DAILY)
                        return@launch cpmLog("settingOff")
                    }

                    autoconsentPixelManager.fireDailyPixel(AutoConsentPixel.AUTOCONSENT_INIT_DAILY)

                    // Reset site
                    autoconsentCallback.onResultReceived(
                        AutoconsentResult(
                            consentManaged = false,
                            optOutFailed = false,
                            selfTestFailed = false,
                            isCosmetic = false,
                            consentRule = reloadLoopDetector.getLastHandledCMP(webView),
                            consentReloadLoop = reloadLoopDetector.isReloadLoopDetected(webView),
                        ),
                    )

                    val settings = settingsCache.getSettings() ?: return@launch cpmLog("noSettings")
                    val config = buildConfig(settings.disabledCMPs, settings.heuristicPopupSearchTimeout, webView)
                    val cpmFilterStart = cpmPerfLogger.nowMs()
                    val ruleFiltering = autoconsentFeature.ruleFiltering().isEnabled()
                    val initResp = if (ruleFiltering) {
                        InitResp(config = config, rules = filterCompactRules(settings.compactRuleList, url))
                    } else {
                        InitResp(config = config, rules = AutoconsentRuleset(settings.compactRuleList))
                    }
                    cpmTimes["filterMs"] = cpmPerfLogger.nowMs() - cpmFilterStart
                    cpmTimes["ruleFiltering"] = ruleFiltering
                    cpmTimes["sentRuleCount"] = ((initResp.rules.compact as? CompactRules)?.r?.size)

                    val cpmSerializeStart = cpmPerfLogger.nowMs()
                    val response = ReplyHandler.constructReply(getMessage(initResp))
                    cpmTimes["serializeMs"] = cpmPerfLogger.nowMs() - cpmSerializeStart

                    val cpmMainWaitStart = cpmPerfLogger.nowMs()
                    withContext(dispatcherProvider.main()) {
                        cpmTimes["mainWaitMs"] = cpmPerfLogger.nowMs() - cpmMainWaitStart
                        val cpmReplyStart = cpmPerfLogger.nowMs()
                        webView.evaluateJavascript("javascript:$response", null)
                        cpmTimes["replyCallMs"] = cpmPerfLogger.nowMs() - cpmReplyStart
                        cpmTimes["handlerMs"] = cpmPerfLogger.nowMs() - cpmStart
                    }
                    cpmLog("initResp", response)
                    // Outside the timed path, so the measured handler time is unchanged.
                    cpmPerfLogger.onInit(webView)
                } catch (e: Exception) {
                    logcat { e.localizedMessage }
                    cpmLog("error")
                }
            }
        }
    }

    override val supportedTypes: List<String> = listOf("init")

    private fun getAutoAction(webView: WebView): String? {
        if (reloadLoopDetector.isReloadLoopDetected(webView)) {
            return null
        }
        // Remove comment to promote feature
        // return if (!settingsRepository.firstPopupHandled) null else "optOut"
        return "optOut"
    }

    private fun buildConfig(
        disabledCmps: List<String>,
        heuristicPopupSearchTimeout: Any?,
        webView: WebView,
    ): Config {
        return Config(
            enabled = true,
            autoAction = getAutoAction(webView),
            disabledCmps = disabledCmps,
            enablePrehide = true,
            detectRetries = 20,
            isMainWorld = true,
            enableCosmeticRules = true,
            enableHeuristicDetection = true,
            heuristicMode = heuristicModeProvider.getHeuristicMode(),
            enableHeuristicHitTest = autoconsentFeature.heuristicHitTest().isEnabled(),
            enablePopupMutationObserver = autoconsentFeature.popupMutationObserver().isEnabled(),
            heuristicPopupSearchTimeout = toHeuristicPopupSearchTimeout(heuristicPopupSearchTimeout),
        )
    }

    private fun toHeuristicPopupSearchTimeout(value: Any?): Int {
        val timeout = value as? Double ?: return DEFAULT_HEURISTIC_POPUP_SEARCH_TIMEOUT_MS
        val isPositiveInt = timeout > 0 && timeout <= Int.MAX_VALUE && timeout % 1.0 == 0.0
        return if (isPositiveInt) timeout.toInt() else DEFAULT_HEURISTIC_POPUP_SEARCH_TIMEOUT_MS
    }

    private fun parseMessage(jsonString: String): InitMessage? {
        val jsonAdapter: JsonAdapter<InitMessage> = moshi.adapter(InitMessage::class.java)
        return jsonAdapter.fromJson(jsonString)
    }

    private fun getMessage(initResp: InitResp): String {
        val jsonAdapter: JsonAdapter<InitResp> = moshi.adapter(InitResp::class.java).serializeNulls()
        return jsonAdapter.toJson(initResp).toString()
    }

    private fun filterCompactRules(
        rules: CompactRules,
        url: String,
    ): AutoconsentRuleset {
        // If rule format is unsupported, send an empty ruleset.
        if (rules.v > MAX_SUPPORTED_RULES_VERSION || rules.r == null || rules.s == null || rules.r.isEmpty()) {
            return AutoconsentRuleset(compact = CompactRules(v = MAX_SUPPORTED_RULES_VERSION, s = emptyList(), r = emptyList(), index = null))
        }

        // if an index is available, we can use it to filter more efficiently.
        if (rules.index != null) {
            val genericRules = rules.r.slice(IntRange(rules.index.genericRuleRange[0], rules.index.genericRuleRange[1] - 1))
            val specificRules = rules.r.slice(IntRange(rules.index.specificRuleRange[0], rules.index.specificRuleRange[1] - 1)).filter {
                (it[4] as Double).toInt() != 1 &&
                    (it[3] == "" || (it[3] as String).toRegex().containsMatchIn(url))
            }
            if (specificRules.isEmpty()) {
                // no specific rules, return generic rules + strings up to genericStringEnd
                return AutoconsentRuleset(
                    compact = CompactRules(
                        v = rules.v,
                        s = rules.s.slice(IntRange(0, rules.index.genericStringEnd - 1)),
                        r = genericRules,
                        index = null,
                    ),
                )
            }
            // combine generic and specific rules; strings before genericStringEnd belong to generic rules and are always kept.
            val filteredRules = genericRules + specificRules
            val filteredStrings = filterUnusedStrings(specificRules, rules.s, rules.index.genericStringEnd)
            return AutoconsentRuleset(compact = CompactRules(v = rules.v, s = filteredStrings, r = filteredRules, index = null))
        }
        // No index: run rule and string filtering over the entire ruleset.
        val filteredRules = rules.r.filter {
            (it[4] as Double).toInt() != 1 &&
                (it[3] == "" || (it[3] as String).toRegex().containsMatchIn(url))
        }
        val filteredStrings = filterUnusedStrings(filteredRules, rules.s, 0)
        return AutoconsentRuleset(compact = CompactRules(v = rules.v, s = filteredStrings, r = filteredRules, index = null))
    }

    private fun filterUnusedStrings(
        rules: List<List<Any>>,
        strings: List<String>,
        genericStringEnd: Int = 0,
    ): List<String> {
        val usedStringIndices = HashSet<Int>()
        val shortKeys = arrayOf("v", "e", "c", "h", "k", "cc", "w", "wv")
        val nestedKeys = arrayOf("then", "else", "any")
        fun addStringIdsFromRuleSteps(steps: List<Map<String, Any>>) {
            for (s in steps) {
                for (k in shortKeys) {
                    if (s.contains(k)) usedStringIndices.add((s[k] as Double).toInt())
                }
                if (s.contains("if")) {
                    addStringIdsFromRuleSteps(listOf(s["if"] as Map<String, Any>))
                }
                for (k in nestedKeys) {
                    if (s.contains(k)) {
                        addStringIdsFromRuleSteps(s[k] as List<Map<String, Any>>)
                    }
                }
            }
        }
        rules.forEach {
            addStringIdsFromRuleSteps(it[6] as List<Map<String, Any>>)
            addStringIdsFromRuleSteps(it[7] as List<Map<String, Any>>)
            addStringIdsFromRuleSteps(it[8] as List<Map<String, Any>>)
            addStringIdsFromRuleSteps(it[9] as List<Map<String, Any>>)
            (it[5] as List<Int>).forEach { usedStringIndices.add(it) }
        }
        val lastIndex = minOf(strings.lastIndex, maxOf(genericStringEnd - 1, usedStringIndices.maxOrNull() ?: -1))
        return strings.slice(IntRange(start = 0, endInclusive = lastIndex)).mapIndexed { index, str ->
            if (index < genericStringEnd || usedStringIndices.contains(index)) str else ""
        }
    }

    data class InitMessage(
        val type: String,
        val url: String,
        val instanceId: String?,
    )

    data class Config(
        val enabled: Boolean,
        val autoAction: String?,
        val disabledCmps: List<String>,
        val enablePrehide: Boolean,
        val detectRetries: Int,
        val isMainWorld: Boolean,
        val enableCosmeticRules: Boolean,
        val enableHeuristicDetection: Boolean,
        val heuristicMode: String,
        val enableHeuristicHitTest: Boolean,
        val enablePopupMutationObserver: Boolean,
        val heuristicPopupSearchTimeout: Int,
    )

    data class AutoconsentRuleset(val compact: Any?)

    data class InitResp(
        val type: String = "initResp",
        val config: Config,
        val rules: AutoconsentRuleset,
    )

    companion object {
        const val MAX_SUPPORTED_RULES_VERSION = 1
        const val DEFAULT_HEURISTIC_POPUP_SEARCH_TIMEOUT_MS = 100
    }
}
