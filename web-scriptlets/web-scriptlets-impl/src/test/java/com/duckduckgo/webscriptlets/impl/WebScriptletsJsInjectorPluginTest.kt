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

package com.duckduckgo.webscriptlets.impl

import android.annotation.SuppressLint
import android.webkit.WebView
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.isNull
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify

@SuppressLint("DenyListedApi") // setRawStoredState
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class WebScriptletsJsInjectorPluginTest {

    private val scriptFlow = MutableStateFlow<String?>(null)
    private val settingsFlow = MutableStateFlow<WebScriptletsSettings?>(null)

    private val feature = FakeFeatureToggleFactory.create(WebScriptletsFeature::class.java)
    private val repository: WebScriptletsRepository = mock {
        on { mainScriptletFlow() } doReturn scriptFlow
    }
    private val configProvider: WebScriptletsConfigProvider = mock {
        on { settings } doReturn settingsFlow
    }
    private val webView: WebView = mock()
    private val testScope = CoroutineScope(UnconfinedTestDispatcher())

    private val script = "runRules(rules);"
    private val exampleRule = WebScriptletRule(scriptlet = "fix", domains = listOf("example.com"))

    private val plugin by lazy {
        WebScriptletsJsInjectorPlugin(
            feature = feature,
            repository = repository,
            configProvider = configProvider,
            appScope = testScope,
        )
    }

    @Before
    fun setUp() {
        feature.self().setRawStoredState(Toggle.State(enable = true))
    }

    @After
    fun tearDown() {
        testScope.cancel()
    }

    @Test
    fun whenRuleAppliesToHostThenWrappedScriptIsInjected() {
        scriptFlow.value = script
        settingsFlow.value = settingsWith(listOf(exampleRule))

        plugin.onPageStarted(webView, url = "https://www.example.com/page", isDesktopMode = null)

        verify(webView).evaluateJavascript(eq(wrapScript(script, listOf(exampleRule))), isNull())
    }

    @Test
    fun whenFeatureIsOffThenScriptIsNotInjected() {
        feature.self().setRawStoredState(Toggle.State(enable = false))
        scriptFlow.value = script
        settingsFlow.value = settingsWith(listOf(exampleRule))

        plugin.onPageStarted(webView, url = "https://example.com/page", isDesktopMode = null)

        verify(webView, never()).evaluateJavascript(any(), isNull())
    }

    @Test
    fun whenNoScriptIsStoredThenScriptIsNotInjected() {
        settingsFlow.value = settingsWith(listOf(exampleRule))

        plugin.onPageStarted(webView, url = "https://example.com/page", isDesktopMode = null)

        verify(webView, never()).evaluateJavascript(any(), isNull())
    }

    @Test
    fun whenNoRuleAppliesToHostThenScriptIsNotInjected() {
        scriptFlow.value = script
        settingsFlow.value = settingsWith(listOf(exampleRule))

        plugin.onPageStarted(webView, url = "https://other.com/page", isDesktopMode = null)

        verify(webView, never()).evaluateJavascript(any(), isNull())
    }

    @Test
    fun whenSettingsHaveNoRulesThenScriptIsNotInjected() {
        scriptFlow.value = script
        settingsFlow.value = settingsWith(null)

        plugin.onPageStarted(webView, url = "https://example.com/page", isDesktopMode = null)

        verify(webView, never()).evaluateJavascript(any(), isNull())
    }

    @Test
    fun whenUrlIsNullThenScriptIsNotInjected() {
        scriptFlow.value = script
        settingsFlow.value = settingsWith(listOf(WebScriptletRule(scriptlet = "fix", domains = listOf("*"))))

        plugin.onPageStarted(webView, url = null, isDesktopMode = null)

        verify(webView, never()).evaluateJavascript(any(), isNull())
    }

    @Test
    fun whenRulesChangeWithoutNewScriptThenNextInjectionUsesNewRules() {
        scriptFlow.value = script
        settingsFlow.value = settingsWith(listOf(exampleRule))
        plugin.onPageStarted(webView, url = "https://example.com/page", isDesktopMode = null)

        val newRules = listOf(exampleRule, WebScriptletRule(scriptlet = "other", args = listOf("x"), domains = listOf("example.com")))
        settingsFlow.value = settingsWith(newRules)
        plugin.onPageStarted(webView, url = "https://example.com/page", isDesktopMode = null)

        verify(webView).evaluateJavascript(eq(wrapScript(script, newRules)), isNull())
    }

    @Test
    fun whenScriptChangesThenNextInjectionUsesNewScript() {
        scriptFlow.value = script
        settingsFlow.value = settingsWith(listOf(exampleRule))
        plugin.onPageStarted(webView, url = "https://example.com/page", isDesktopMode = null)

        scriptFlow.value = "updated();"
        plugin.onPageStarted(webView, url = "https://example.com/page", isDesktopMode = null)

        verify(webView).evaluateJavascript(eq(wrapScript("updated();", listOf(exampleRule))), isNull())
    }

    @Test
    fun whenWrappingThenScriptIsCalledWithRulesSerialisedAsJson() {
        val rules = listOf(
            WebScriptletRule(scriptlet = "admiralStub", domains = listOf("example.com")),
            WebScriptletRule(
                scriptlet = "exampleFix",
                args = listOf("x", 1.0, true, null, mapOf("k" to "v")),
                domains = listOf("*"),
                excludeDomains = listOf("example.com"),
            ),
        )

        assertEquals(
            "(function (rules) {\n" +
                "runRules(rules);\n" +
                "})([{\"scriptlet\":\"admiralStub\",\"domains\":[\"example.com\"]}," +
                "{\"scriptlet\":\"exampleFix\",\"args\":[\"x\",1.0,true,null,{\"k\":\"v\"}]," +
                "\"domains\":[\"*\"],\"excludeDomains\":[\"example.com\"]}]);",
            wrapScript(script, rules),
        )
    }

    @Test
    fun whenWrappingWithNoRulesThenScriptIsCalledWithEmptyArray() {
        assertEquals("(function (rules) {\nrunRules(rules);\n})([]);", wrapScript(script, emptyList()))
    }

    private fun settingsWith(rules: List<WebScriptletRule>?) =
        WebScriptletsSettings(version = "2026.12.8", scriptlets = emptyMap(), rules = rules)
}
