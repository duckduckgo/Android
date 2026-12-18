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

import android.annotation.SuppressLint
import android.webkit.WebView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.duckduckgo.autoconsent.api.AutoconsentCallback
import com.duckduckgo.autoconsent.api.AutoconsentResult
import com.duckduckgo.autoconsent.impl.AutoconsentHeuristicModeProvider
import com.duckduckgo.autoconsent.impl.AutoconsentReloadLoopDetector
import com.duckduckgo.autoconsent.impl.FakeSettingsRepository
import com.duckduckgo.autoconsent.impl.RealAutoconsentHeuristicModeProvider
import com.duckduckgo.autoconsent.impl.adapters.JSONObjectAdapter
import com.duckduckgo.autoconsent.impl.cache.RealAutoconsentSettingsCache
import com.duckduckgo.autoconsent.impl.handlers.InitMessageHandlerPlugin.InitResp
import com.duckduckgo.autoconsent.impl.pixels.AutoConsentPixel
import com.duckduckgo.autoconsent.impl.pixels.AutoconsentPixelManager
import com.duckduckgo.autoconsent.impl.remoteconfig.AutoconsentFeature
import com.duckduckgo.autoconsent.impl.remoteconfig.AutoconsentFeatureModels.CompactRules
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle
import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.Moshi
import kotlinx.coroutines.test.TestScope
import org.junit.Assert.*
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.Shadows.shadowOf

@SuppressLint("DenyListedApi")
@RunWith(AndroidJUnit4::class)
class InitMessageHandlerPluginTest {
    @get:Rule var coroutineRule = CoroutineTestRule()

    private val mockCallback: AutoconsentCallback = mock()
    private val mockPixelManager: AutoconsentPixelManager = mock()
    private val webView: WebView = WebView(InstrumentationRegistry.getInstrumentation().targetContext)
    private val settingsRepository = FakeSettingsRepository()
    private var settingsCache = RealAutoconsentSettingsCache()
    private val feature = FakeFeatureToggleFactory.create(AutoconsentFeature::class.java)
    private val mockReloadLoopDetector: AutoconsentReloadLoopDetector = mock()
    private val heuristicModeProvider: AutoconsentHeuristicModeProvider = RealAutoconsentHeuristicModeProvider(
        settingsRepository,
        feature,
    )

    init {
        feature.cookiePopUpPreferenceSetting().setRawStoredState(Toggle.State(enable = true))
    }

    @Suppress("ktlint:standard:max-line-length")
    private val mockRulesetJson = "{\"disabledCMPs\":[],\"compactRuleList\":{\"v\":1,\"s\":[\".cc-type-categories[aria-describedby=\\\"cookieconsent:desc\\\"]\",\".cc-type-categories[aria-describedby=\\\"cookieconsent:desc\\\"] .cc-dismiss\",\".cc-dismiss\",\".cc-type-categories input[type=checkbox]:not([disabled]):checked\",\".cc-save\",\"#gdpr-cookie-consent-bar\",\"#gdpr-cookie-consent-bar #cookie_action_reject\",\"wpl_viewed_cookie=no\",\".cookie-alert-extended\",\".cookie-alert-extended-modal\",\"a[data-controller='cookie-alert/extended/detail-link']\",\".cookie-alert-configuration-input:checked\",\"button[data-controller='cookie-alert/extended/button/configuration']\",\"body > div#root > div#ccpa-iframe-theme-provider[data-testid=\\\"ccpa-iframe-theme-provider\\\"] > div#ccpa-iframe[data-testid=\\\"ccpa-iframe\\\"] > div#ccpa_consent_banner[data-testid=\\\"ccpa_consent_banner\\\"] > div:not([id]) > div:nth-child(3):not([id]) > span:not([id]) > span:not([id]) > div:nth-child(2):not([id]) > span:nth-child(1):not([id]) > button#decline_cookies_button[data-testid=\\\"decline_cookies_button\\\"]\",\"body:not([id]) > div#didomi-host > div:not([id]) > div#didomi-popup > div:nth-child(2):not([id]) > div:not([id]) > div:nth-child(2):not([id]) > span:nth-child(1):not([id])\"],\"r\":[[1,\"Complianz categories\",2,\"\",22,[0],[{\"e\":0}],[{\"v\":0}],[{\"if\":{\"e\":1},\"then\":[{\"k\":2}],\"else\":[{\"all\":true,\"optional\":true,\"k\":3},{\"k\":4}]}],[],{}],[1,\"WP Cookie Notice for GDPR\",2,\"\",22,[5],[{\"e\":5}],[{\"v\":5}],[{\"c\":6}],[{\"cc\":7}],{}],[1,\"cookiealert\",2,\"\",11,[],[{\"e\":8}],[{\"v\":9}],[{\"k\":10},{\"all\":true,\"optional\":true,\"k\":11},{\"k\":12},{\"eval\":\"EVAL_COOKIEALERT_0\"}],[{\"eval\":\"EVAL_COOKIEALERT_2\"}],{\"intermediate\":false}],[1,\"auto_AU_help.dropbox.com_4ad\",0,\"^https?://(www\\\\.)?dropbox\\\\.com/\",1,[],[{\"e\":13}],[{\"v\":13}],[{\"wait\":500},{\"c\":13}],[{\"timeout\":1000,\"check\":\"none\",\"wv\":13}],{}],[1,\"auto_AU_24h-lemans.com_2ab\",0,\"^https?://(www\\\\.)?24h-lemans\\\\.com/\",10,[],[{\"e\":14}],[{\"v\":14}],[{\"c\":14}],[],{}]],\"index\":{\"genericRuleRange\":[0,3],\"frameRuleRange\":[2,4],\"specificRuleRange\":[3,5],\"genericStringEnd\":13,\"frameStringEnd\":14}}}"

    private val lemansRuleName = "auto_AU_24h-lemans.com_2ab"

    private val initHandlerPlugin = InitMessageHandlerPlugin(
        TestScope(),
        coroutineRule.testDispatcherProvider,
        settingsRepository,
        settingsCache,
        feature,
        mockPixelManager,
        mockReloadLoopDetector,
        heuristicModeProvider,
    )

    @Test
    fun whenProcessIfMessageTypeIsNotInitThenDoNothing() {
        initHandlerPlugin.process("noMatching", "", webView, mockCallback)

        assertNull(shadowOf(webView).lastEvaluatedJavascript)
    }

    @Test
    fun whenProcessIfCannotParseMessageThenDoNothing() {
        val message = """
            {"type":"${initHandlerPlugin.supportedTypes.first()}", url: "http://www.example.com"}
        """.trimIndent()

        initHandlerPlugin.process(initHandlerPlugin.supportedTypes.first(), message, webView, mockCallback)

        assertNull(shadowOf(webView).lastEvaluatedJavascript)
    }

    @Test
    fun whenProcessIfNotUrlSchemaThenDoNothing() {
        val message = """
            {"type":"${initHandlerPlugin.supportedTypes.first()}", "url": "ftp://www.example.com"}
        """.trimIndent()

        initHandlerPlugin.process(initHandlerPlugin.supportedTypes.first(), message, webView, mockCallback)

        assertNull(shadowOf(webView).lastEvaluatedJavascript)
    }

    @Test
    @Ignore("Only valid when firstPopupHandled is being used")
    fun whenProcessIfAutoconsentIsDisabledAndAlreadyHandledThenDoNothing() {
        settingsCache.updateSettings("{\"disabledCMPs\": [], \"compactRuleList\": {\"v\": 1, \"s\": [], \"r\": []}}")
        settingsRepository.userSetting = false
        settingsRepository.firstPopupHandled = true

        initHandlerPlugin.process(initHandlerPlugin.supportedTypes.first(), message(), webView, mockCallback)

        assertNull(shadowOf(webView).lastEvaluatedJavascript)
    }

    @Test
    @Ignore("Only valid when firstPopupHandled is being used")
    fun whenProcessIfAutoconsentIsDisabledAndNotHandledThenDoNotCallEvaluate() {
        settingsCache.updateSettings("{\"disabledCMPs\": [], \"compactRuleList\": {\"v\": 1, \"s\": [], \"r\": []}}")
        settingsRepository.userSetting = false
        settingsRepository.firstPopupHandled = false

        initHandlerPlugin.process(initHandlerPlugin.supportedTypes.first(), message(), webView, mockCallback)

        assertNull(shadowOf(webView).lastEvaluatedJavascript)
    }

    @Test
    @Ignore("Only valid when firstPopupHandled is being used")
    fun whenProcessMessageForFirstTimeThenDoNotCallEvaluate() {
        settingsCache.updateSettings("{\"disabledCMPs\": [], \"compactRuleList\": {\"v\": 1, \"s\": [], \"r\": []}}")
        settingsRepository.userSetting = true
        settingsRepository.firstPopupHandled = false

        initHandlerPlugin.process(initHandlerPlugin.supportedTypes.first(), message(), webView, mockCallback)

        val shadow = shadowOf(webView)
        val result = shadow.lastEvaluatedJavascript
        assertNull(result)
    }

    @Test
    fun whenProcessIfAutoconsentIsDisabledThenDoNothing() {
        settingsCache.updateSettings("{\"disabledCMPs\": [], \"compactRuleList\": {\"v\": 1, \"s\": [], \"r\": []}}")
        settingsRepository.userSetting = false

        initHandlerPlugin.process(initHandlerPlugin.supportedTypes.first(), message(), webView, mockCallback)

        assertNull(shadowOf(webView).lastEvaluatedJavascript)
    }

    @Test
    fun whenProcessMessageIfNoSettingsThenDoNotCallEvaluate() {
        settingsCache = RealAutoconsentSettingsCache()
        settingsRepository.userSetting = true

        initHandlerPlugin.process(initHandlerPlugin.supportedTypes.first(), message(), webView, mockCallback)

        val shadow = shadowOf(webView)
        val result = shadow.lastEvaluatedJavascript
        assertNull(result)
    }

    @Test
    fun whenProcessMessageIfCanNotParseSettingsThenDoNotCallEvaluate() {
        settingsCache.updateSettings("{\"random\": []}")
        settingsRepository.userSetting = true

        initHandlerPlugin.process(initHandlerPlugin.supportedTypes.first(), message(), webView, mockCallback)

        val shadow = shadowOf(webView)
        val result = shadow.lastEvaluatedJavascript
        assertNull(result)
    }

    @Test
    fun whenProcessMessageWithMaxPreferenceThenHeuristicModeIsTier2() {
        settingsRepository.userSetting = true
        settingsRepository.clickAcceptEnabled = true
        feature.heuristicAction().setRawStoredState(Toggle.State(enable = true))
        settingsCache.updateSettings("{\"disabledCMPs\": [], \"compactRuleList\": {}}")

        initHandlerPlugin.process(initHandlerPlugin.supportedTypes.first(), message(), webView, mockCallback)

        val initResp = jsonToInitResp(shadowOf(webView).lastEvaluatedJavascript)
        assertEquals("optOut", initResp!!.config.autoAction)
        assertTrue(initResp.config.enablePrehide)
        assertTrue(initResp.config.enabled)
        assertTrue(initResp.config.enableHeuristicDetection)
        assertEquals("tier2", initResp.config.heuristicMode)
        assertNotNull(initResp.rules.compact)
        assertEquals(20, initResp.config.detectRetries)
        assertEquals("initResp", initResp.type)
    }

    @Test
    fun whenProcessMessageWithDefaultPreferenceThenHeuristicModeIsTier1() {
        settingsRepository.userSetting = true
        feature.heuristicAction().setRawStoredState(Toggle.State(enable = true))
        settingsCache.updateSettings("{\"disabledCMPs\": [], \"compactRuleList\": {\"v\": 1, \"s\": [], \"r\": []}}")

        initHandlerPlugin.process(initHandlerPlugin.supportedTypes.first(), message(), webView, mockCallback)

        val initResp = jsonToInitResp(shadowOf(webView).lastEvaluatedJavascript)
        assertEquals("optOut", initResp!!.config.autoAction)
        assertTrue(initResp.config.enablePrehide)
        assertTrue(initResp.config.enabled)
        assertTrue(initResp.config.enableHeuristicDetection)
        assertEquals("tier1", initResp.config.heuristicMode)
        assertNotNull(initResp.rules.compact)
        assertEquals(20, initResp.config.detectRetries)
        assertEquals("initResp", initResp.type)
    }

    @Test
    @Ignore("Only valid when firstPopupHandled is being used")
    fun whenProcessMessageAndPopupHandledResponseSentIsCorrect() {
        settingsRepository.userSetting = true
        settingsRepository.clickAcceptEnabled = true
        settingsRepository.firstPopupHandled = true
        settingsCache.updateSettings("{\"disabledCMPs\": [], \"compactRuleList\": {\"v\": 1, \"s\": [], \"r\": []}}")

        initHandlerPlugin.process(initHandlerPlugin.supportedTypes.first(), message(), webView, mockCallback)

        val shadow = shadowOf(webView)
        val result = shadow.lastEvaluatedJavascript
        val initResp = jsonToInitResp(result)
        assertEquals("optOut", initResp!!.config.autoAction)
        assertTrue(initResp.config.enablePrehide)
        assertTrue(initResp.config.enabled)
        assertTrue(initResp.config.enableHeuristicDetection)
        assertNotNull(initResp.rules.compact)
        assertEquals(20, initResp.config.detectRetries)
        assertEquals("initResp", initResp.type)
    }

    @Test
    fun whenProcessMessageThenOnResultReceivedCalled() {
        settingsRepository.userSetting = true

        initHandlerPlugin.process(initHandlerPlugin.supportedTypes.first(), message(), webView, mockCallback)

        verify(mockCallback).onResultReceived(
            AutoconsentResult(
                consentManaged = false,
                optOutFailed = false,
                selfTestFailed = false,
                isCosmetic = false,
                consentRule = null,
                consentReloadLoop = false,
            ),
        )
    }

    @Test
    fun whenProcessAndAutoconsentIsDisabledThenFireDisabledForSitePixel() {
        settingsRepository.userSetting = false

        initHandlerPlugin.process(initHandlerPlugin.supportedTypes.first(), message(), webView, mockCallback)

        verify(mockPixelManager).fireDailyPixel(AutoConsentPixel.AUTOCONSENT_DISABLED_FOR_SITE_DAILY)
    }

    @Test
    fun whenProcessAndAutoconsentIsEnabledThenFireInitPixel() {
        settingsRepository.userSetting = true

        initHandlerPlugin.process(initHandlerPlugin.supportedTypes.first(), message(), webView, mockCallback)

        verify(mockPixelManager).fireDailyPixel(AutoConsentPixel.AUTOCONSENT_INIT_DAILY)
    }

    @Test
    fun whenCookiePopUpPreferenceSettingDisabledAndUserSettingEnabledThenInitProceeds() {
        feature.cookiePopUpPreferenceSetting().setRawStoredState(Toggle.State(enable = false))
        settingsRepository.userSetting = true
        settingsCache.updateSettings("{\"disabledCMPs\": [], \"compactRuleList\": {\"v\": 1, \"s\": [], \"r\": []}}")

        initHandlerPlugin.process(initHandlerPlugin.supportedTypes.first(), message(), webView, mockCallback)

        verify(mockPixelManager).fireDailyPixel(AutoConsentPixel.AUTOCONSENT_INIT_DAILY)
        assertNotNull(shadowOf(webView).lastEvaluatedJavascript)
    }

    @Test
    @Ignore("Only valid when firstPopupHandled is being used")
    fun whenProcessMessageAndFirstPopupHandledThenOnResultReceivedCalled() {
        settingsRepository.userSetting = true
        settingsRepository.firstPopupHandled = true

        initHandlerPlugin.process(initHandlerPlugin.supportedTypes.first(), message(), webView, mockCallback)

        verify(mockCallback).onResultReceived(
            AutoconsentResult(
                consentManaged = false,
                optOutFailed = false,
                selfTestFailed = false,
                isCosmetic = false,
                consentRule = null,
                consentReloadLoop = false,
            ),
        )
    }

    @Test
    fun whenReloadLoopDetectedThenAutoActionIsNull() {
        settingsRepository.userSetting = true
        settingsCache.updateSettings("{\"disabledCMPs\": [], \"compactRuleList\": {\"v\": 1, \"s\": [], \"r\": []}}")
        whenever(mockReloadLoopDetector.isReloadLoopDetected(webView)).thenReturn(true)

        initHandlerPlugin.process(initHandlerPlugin.supportedTypes.first(), message(), webView, mockCallback)

        val shadow = shadowOf(webView)
        val result = shadow.lastEvaluatedJavascript
        val initResp = jsonToInitResp(result)
        assertNull(initResp!!.config.autoAction)
    }

    @Test
    fun whenNoReloadLoopThenAutoActionIsOptOut() {
        settingsRepository.userSetting = true
        settingsCache.updateSettings("{\"disabledCMPs\": [], \"compactRuleList\": {\"v\": 1, \"s\": [], \"r\": []}}")
        whenever(mockReloadLoopDetector.isReloadLoopDetected(webView)).thenReturn(false)

        initHandlerPlugin.process(initHandlerPlugin.supportedTypes.first(), message(), webView, mockCallback)

        val shadow = shadowOf(webView)
        val result = shadow.lastEvaluatedJavascript
        val initResp = jsonToInitResp(result)
        assertEquals("optOut", initResp!!.config.autoAction)
    }

    @Test
    fun whenHeuristicActionToggleDisabledThenHeuristicModeIsOff() {
        settingsRepository.userSetting = true
        settingsRepository.clickAcceptEnabled = true
        settingsCache.updateSettings("{\"disabledCMPs\": [], \"compactRuleList\": {\"v\": 1, \"s\": [], \"r\": []}}")

        initHandlerPlugin.process(initHandlerPlugin.supportedTypes.first(), message(), webView, mockCallback)

        val result = shadowOf(webView).lastEvaluatedJavascript
        val initResp = jsonToInitResp(result)
        assertEquals("off", initResp!!.config.heuristicMode)
    }

    @SuppressLint("DenyListedApi")
    @Test
    fun whenHeuristicActionToggleEnabledThenHeuristicModeIsTier2() {
        settingsRepository.userSetting = true
        settingsRepository.clickAcceptEnabled = true
        settingsCache.updateSettings("{\"disabledCMPs\": [], \"compactRuleList\": {\"v\": 1, \"s\": [], \"r\": []}}")
        feature.heuristicAction().setRawStoredState(Toggle.State(enable = true))

        initHandlerPlugin.process(initHandlerPlugin.supportedTypes.first(), message(), webView, mockCallback)

        val result = shadowOf(webView).lastEvaluatedJavascript
        val initResp = jsonToInitResp(result)
        assertEquals("tier2", initResp!!.config.heuristicMode)
    }

    @SuppressLint("DenyListedApi")
    @Test
    fun whenHeuristicHitTestToggleChangesThenConfigFollowsIt() {
        settingsRepository.userSetting = true
        settingsCache.updateSettings("{\"disabledCMPs\": [], \"compactRuleList\": {\"v\": 1, \"s\": [], \"r\": []}}")

        feature.heuristicHitTest().setRawStoredState(Toggle.State(enable = false))
        initHandlerPlugin.process(initHandlerPlugin.supportedTypes.first(), message(), webView, mockCallback)
        assertFalse(jsonToInitResp(shadowOf(webView).lastEvaluatedJavascript)!!.config.enableHeuristicHitTest)

        feature.heuristicHitTest().setRawStoredState(Toggle.State(enable = true))
        initHandlerPlugin.process(initHandlerPlugin.supportedTypes.first(), message(), webView, mockCallback)
        assertTrue(jsonToInitResp(shadowOf(webView).lastEvaluatedJavascript)!!.config.enableHeuristicHitTest)
    }

    @SuppressLint("DenyListedApi")
    @Test
    fun whenPopupMutationObserverToggleChangesThenConfigFollowsIt() {
        settingsRepository.userSetting = true
        settingsCache.updateSettings("{\"disabledCMPs\": [], \"compactRuleList\": {\"v\": 1, \"s\": [], \"r\": []}}")

        feature.popupMutationObserver().setRawStoredState(Toggle.State(enable = false))
        initHandlerPlugin.process(initHandlerPlugin.supportedTypes.first(), message(), webView, mockCallback)
        assertFalse(jsonToInitResp(shadowOf(webView).lastEvaluatedJavascript)!!.config.enablePopupMutationObserver)

        feature.popupMutationObserver().setRawStoredState(Toggle.State(enable = true))
        initHandlerPlugin.process(initHandlerPlugin.supportedTypes.first(), message(), webView, mockCallback)
        assertTrue(jsonToInitResp(shadowOf(webView).lastEvaluatedJavascript)!!.config.enablePopupMutationObserver)
    }

    @Test
    fun whenHeuristicPopupSearchTimeoutIsSetThenConfigUsesIt() {
        settingsRepository.userSetting = true
        settingsCache.updateSettings(settingsWithTimeoutField("\"heuristicPopupSearchTimeout\": 250,"))

        initHandlerPlugin.process(initHandlerPlugin.supportedTypes.first(), message(), webView, mockCallback)

        assertEquals(250, jsonToInitResp(shadowOf(webView).lastEvaluatedJavascript)!!.config.heuristicPopupSearchTimeout)
    }

    @Test
    fun whenHeuristicPopupSearchTimeoutIsMissingOrInvalidThenConfigUsesDefault() {
        settingsRepository.userSetting = true
        listOf(
            "",
            "\"heuristicPopupSearchTimeout\": null,",
            "\"heuristicPopupSearchTimeout\": 0,",
            "\"heuristicPopupSearchTimeout\": -5,",
            "\"heuristicPopupSearchTimeout\": 12.5,",
            "\"heuristicPopupSearchTimeout\": \"250\",",
        ).forEach { timeoutField ->
            settingsCache.updateSettings(settingsWithTimeoutField(timeoutField))

            initHandlerPlugin.process(initHandlerPlugin.supportedTypes.first(), message(), webView, mockCallback)

            assertEquals(
                timeoutField,
                InitMessageHandlerPlugin.DEFAULT_HEURISTIC_POPUP_SEARCH_TIMEOUT_MS,
                jsonToInitResp(shadowOf(webView).lastEvaluatedJavascript)!!.config.heuristicPopupSearchTimeout,
            )
        }
    }

    @Test
    fun whenSettingsHaveExtraKeysThenConfigPassesThemAsRemoteSettingsWithoutRules() {
        settingsRepository.userSetting = true
        settingsCache.updateSettings(
            """
            {"disabledCMPs": ["cmp-a"], "detectMultipleCmps": true, "someFutureKey": 1, "nested": {"a": ["x", false]},
             "compactRuleList": {"v": 1, "s": [], "r": []}}
            """.trimIndent(),
        )

        initHandlerPlugin.process(initHandlerPlugin.supportedTypes.first(), message(), webView, mockCallback)

        val js = shadowOf(webView).lastEvaluatedJavascript
        val remoteSettings = jsonToInitResp(js)!!.config.remoteSettings!!
        assertEquals(true, remoteSettings["detectMultipleCmps"])
        assertEquals(1.0, remoteSettings["someFutureKey"])
        assertEquals(listOf("cmp-a"), remoteSettings["disabledCMPs"])
        assertEquals(mapOf("a" to listOf("x", false)), remoteSettings["nested"])
        assertFalse(remoteSettings.containsKey("compactRuleList"))
        assertFalse(js.contains("compactRuleList"))
    }

    @Test
    fun whenSettingsHaveOnlyRulesThenRemoteSettingsIsEmpty() {
        settingsCache.updateSettings("{\"compactRuleList\": {\"v\": 1, \"s\": [], \"r\": []}}")

        assertEquals(emptyMap<String, Any?>(), settingsCache.getRemoteSettings())
    }

    @Test
    fun whenSettingsAreUpdatedThenRemoteSettingsFollowThem() {
        settingsCache.updateSettings(settingsWithTimeoutField("\"someFutureKey\": \"a\","))
        assertEquals("a", settingsCache.getRemoteSettings()!!["someFutureKey"])

        settingsCache.updateSettings(settingsWithTimeoutField(""))
        assertFalse(settingsCache.getRemoteSettings()!!.containsKey("someFutureKey"))
    }

    @Test
    fun whenInitProcessedThenUpdateUrlCalledOnDetector() {
        settingsRepository.userSetting = true
        settingsCache.updateSettings("{\"disabledCMPs\": [], \"compactRuleList\": {\"v\": 1, \"s\": [], \"r\": []}}")

        initHandlerPlugin.process(initHandlerPlugin.supportedTypes.first(), message(), webView, mockCallback)

        verify(mockReloadLoopDetector).updateUrl(webView, "http://www.example.com")
    }

    @Test
    fun filterCompactRulesWhenUnsupportedVersionRturnsEmptyRuleset() {
        settingsCache.updateSettings("{\"compactRuleList\": {\"v\": 2, \"r\": [], \"s\": [] }}")
        val rules = settingsCache.getSettings()!!.compactRuleList
        val result = invokeFilterCompactRules(rules, "https://www.example.com")
        val compact = result.compact as CompactRules

        assertEquals(1, compact.v)
        assertTrue(compact.r.isEmpty())
        assertTrue(compact.s.isEmpty())
        assertNull(compact.index)
    }

    @Test
    fun filterCompactRulesNoSpecificMatchReturnsGenericAndStringsUpToGenericEnd() {
        settingsCache.updateSettings(mockRulesetJson)
        val rules = settingsCache.getSettings()!!.compactRuleList

        val result = invokeFilterCompactRules(rules, "https://www.example.com")
        val compact = result.compact as CompactRules

        assertEquals(1, compact.v)
        assertEquals(3, compact.r.size)
        assertEquals(13, compact.s.size)
    }

    @Test
    fun filterCompactRulesWithSpecificMatchMergesRulesAndFiltersStrings() {
        settingsCache.updateSettings(mockRulesetJson)
        val rules = settingsCache.getSettings()!!.compactRuleList

        val result = invokeFilterCompactRules(rules, "https://www.24h-lemans.com/")
        val compact = result.compact as CompactRules

        assertEquals(1, compact.v)
        assertEquals(4, compact.r.size)
        assertEquals(15, compact.s.size)
    }

    @Test
    fun filterCompactRulesWithSpecificMatchOnDeeperPathIncludesSpecificRule() {
        settingsCache.updateSettings(mockRulesetJson)
        val rules = settingsCache.getSettings()!!.compactRuleList

        val result = invokeFilterCompactRules(rules, "https://www.24h-lemans.com/en/news")
        val compact = result.compact as CompactRules

        assertEquals(4, compact.r.size)
        assertEquals(15, compact.s.size)
        assertTrue(compact.r.any { it[1] == lemansRuleName })
    }

    @Test
    fun filterCompactRulesWithSpecificMatchAndQueryStringIncludesSpecificRule() {
        settingsCache.updateSettings(mockRulesetJson)
        val rules = settingsCache.getSettings()!!.compactRuleList

        val result = invokeFilterCompactRules(rules, "https://24h-lemans.com/?lang=en")
        val compact = result.compact as CompactRules

        assertEquals(4, compact.r.size)
        assertEquals(15, compact.s.size)
        assertTrue(compact.r.any { it[1] == lemansRuleName })
    }

    @Test
    fun filterCompactRulesWhenSiteUrlIsOnlyInQueryThenSpecificRuleNotIncluded() {
        settingsCache.updateSettings(mockRulesetJson)
        val rules = settingsCache.getSettings()!!.compactRuleList

        val result = invokeFilterCompactRules(rules, "https://example.com/?ref=https://www.24h-lemans.com/")
        val compact = result.compact as CompactRules

        assertEquals(3, compact.r.size)
        assertEquals(13, compact.s.size)
        assertFalse(compact.r.any { it[1] == lemansRuleName })
    }

    @Test
    fun filterCompactRulesNoIndexAppliesPredicateAndFiltersStrings() {
        settingsCache.updateSettings(mockRulesetJson)
        val originalRules = settingsCache.getSettings()!!.compactRuleList
        val rules = CompactRules(1, originalRules.r, originalRules.s, index = null)
        val result = invokeFilterCompactRules(rules, "https://example.com/")
        val compact = result.compact as CompactRules

        assertEquals(1, compact.v)
        assertEquals(3, compact.r.size)
        assertEquals(13, compact.s.size)
    }

    @Test
    fun filterCompactRulesNoIndexMatchesSpecificRuleOnDeeperPath() {
        settingsCache.updateSettings(mockRulesetJson)
        val originalRules = settingsCache.getSettings()!!.compactRuleList
        val rules = CompactRules(1, originalRules.r, originalRules.s, index = null)
        val result = invokeFilterCompactRules(rules, "https://www.24h-lemans.com/en/news")
        val compact = result.compact as CompactRules

        assertEquals(4, compact.r.size)
        assertEquals(15, compact.s.size)
        assertTrue(compact.r.any { it[1] == lemansRuleName })
    }

    @Test
    fun filterCompactRulesAlwaysFiltersFrameOnlyRule() {
        settingsCache.updateSettings(mockRulesetJson)
        val rules = settingsCache.getSettings()!!.compactRuleList

        val result = invokeFilterCompactRules(rules, "http://help.dropbox.com/")
        val compact = result.compact as CompactRules

        assertEquals(1, compact.v)
        assertEquals(3, compact.r.size)
        assertEquals(13, compact.s.size)
    }

    @Test
    fun filterCompactRulesWhenSpecificRuleUsesNoStringsThenGenericStringsAreKept() {
        settingsCache.updateSettings(stringEdgeCaseRulesetJson)
        val rules = settingsCache.getSettings()!!.compactRuleList

        val result = invokeFilterCompactRules(rules, "https://no-strings.example/")
        val compact = result.compact as CompactRules

        assertEquals(listOf("generic-a", "site-no-strings"), compact.r.map { it[1] })
        assertEquals(listOf("#generic-a", "#generic-b"), compact.s)
    }

    @Test
    fun filterCompactRulesWhenSpecificRuleUsesOnlyGenericStringsThenAllGenericStringsAreKept() {
        settingsCache.updateSettings(stringEdgeCaseRulesetJson)
        val rules = settingsCache.getSettings()!!.compactRuleList

        val result = invokeFilterCompactRules(rules, "https://shared.example/")
        val compact = result.compact as CompactRules

        assertEquals(listOf("generic-a", "site-shared-string"), compact.r.map { it[1] })
        assertEquals(listOf("#generic-a", "#generic-b"), compact.s)
    }

    @Test
    fun filterCompactRulesKeepsSpecificRulesWithNewerStepVersions() {
        settingsCache.updateSettings(stringEdgeCaseRulesetJson)
        val rules = settingsCache.getSettings()!!.compactRuleList

        val result = invokeFilterCompactRules(rules, "https://v3.example/")
        val compact = result.compact as CompactRules

        assertEquals(listOf("generic-a", "site-step-v3"), compact.r.map { it[1] })
        assertEquals(listOf("#generic-a", "#generic-b", "#site-only"), compact.s)
    }

    @Test
    fun whenRuleFilteringDisabledThenUseOriginalRuleset() {
        settingsRepository.userSetting = true
        settingsCache.updateSettings(mockRulesetJson)
        feature.ruleFiltering().setRawStoredState(Toggle.State(enable = false))

        initHandlerPlugin.process(initHandlerPlugin.supportedTypes.first(), message(), webView, mockCallback)

        val shadow = shadowOf(webView)
        val result = shadow.lastEvaluatedJavascript
        val initResp = jsonToInitResp(result)

        val compact = initResp!!.rules.compact as Map<*, *>
        val rules = compact["r"] as List<*>

        assertEquals(5, rules.size)
    }

    // Generic rule uses strings 0 and 1; site rules use no strings, only string 0, or step version 3.
    private val stringEdgeCaseRulesetJson = """
        {"disabledCMPs": [], "compactRuleList": {"v": 1,
          "s": ["#generic-a", "#generic-b", "#site-only"],
          "r": [
            [1, "generic-a", 2, "", 22, [0], [{"e": 0}], [{"v": 0}], [{"c": 1}], [], {}],
            [1, "site-no-strings", 2, "^https?://no-strings\\.example/", 22, [], [{"eval": "X"}], [{"eval": "X"}], [{"eval": "X"}], [], {}],
            [1, "site-shared-string", 2, "^https?://(www\\.)?shared\\.example/", 22, [], [{"e": 0}], [{"v": 0}], [{"c": 0}], [], {}],
            [3, "site-step-v3", 2, "^https?://(www\\.)?v3\\.example/", 22, [], [{"e": 2}], [{"v": 2}], [{"c": 2}], [], {}]
          ],
          "index": {"genericRuleRange": [0, 1], "frameRuleRange": [1, 1], "specificRuleRange": [1, 4], "genericStringEnd": 2, "frameStringEnd": 2}
        }}
    """.trimIndent()

    private fun invokeFilterCompactRules(
        rules: CompactRules,
        url: String,
    ): InitMessageHandlerPlugin.AutoconsentRuleset {
        val method = InitMessageHandlerPlugin::class.java.getDeclaredMethod(
            "filterCompactRules",
            CompactRules::class.java,
            String::class.java,
        )
        method.isAccessible = true
        return method.invoke(initHandlerPlugin, rules, url) as InitMessageHandlerPlugin.AutoconsentRuleset
    }

    private fun message(): String {
        return """
            {"type":"${initHandlerPlugin.supportedTypes.first()}", "url": "http://www.example.com"}
        """.trimIndent()
    }

    private fun settingsWithTimeoutField(timeoutField: String): String {
        return "{\"disabledCMPs\": [], $timeoutField \"compactRuleList\": {\"v\": 1, \"s\": [], \"r\": []}}"
    }

    private fun jsonToInitResp(json: String): InitResp? {
        val afterPrefix = json.substringAfter("window.autoconsentMessageCallback(")
        val trimmedJson = afterPrefix.substringBefore(", window.origin")
        val moshi = Moshi.Builder().add(JSONObjectAdapter()).build()
        val jsonAdapter: JsonAdapter<InitResp> = moshi.adapter(InitResp::class.java)
        return jsonAdapter.fromJson(trimmedJson)
    }
}
