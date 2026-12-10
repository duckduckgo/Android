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
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@SuppressLint("DenyListedApi") // setRawStoredState
@RunWith(AndroidJUnit4::class)
class RealWebScriptletsConfigProviderTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val feature = FakeFeatureToggleFactory.create(WebScriptletsFeature::class.java)
    private val provider = RealWebScriptletsConfigProvider(feature, coroutineRule.testScope, coroutineRule.testDispatcherProvider)

    private val settingsJson = """
        {
            "version": "2026.12.8",
            "scriptlets": {
                "web-scriptlets/main/scriptlets.js": { "url": "https://cdn.example/main.js", "signature": "main-sig" }
            },
            "rules": [
                { "scriptlet": "admiralStub", "domains": ["example.com"] },
                { "scriptlet": "exampleFix", "args": ["x", 1, { "k": [true] }], "domains": ["*"], "excludeDomains": ["example.com"] }
            ]
        }
    """.trimIndent()

    @Test
    fun whenSettingsAreValidThenVersionScriptletsAndRulesAreParsed() = runTest {
        setSettings(settingsJson)

        val settings = provider.settings.value

        assertEquals("2026.12.8", settings?.version)
        assertEquals(
            mapOf(MAIN_SCRIPTLET_FILE to WebScriptletEntry(url = "https://cdn.example/main.js", signature = "main-sig")),
            settings?.scriptlets,
        )
        assertEquals(
            listOf(
                WebScriptletRule(scriptlet = "admiralStub", domains = listOf("example.com")),
                WebScriptletRule(
                    scriptlet = "exampleFix",
                    args = listOf("x", 1.0, mapOf("k" to listOf(true))),
                    domains = listOf("*"),
                    excludeDomains = listOf("example.com"),
                ),
            ),
            settings?.rules,
        )
    }

    @Test
    fun whenRulesAreMissingThenRulesAreNull() = runTest {
        setSettings("""{"version": "2026.12.8", "scriptlets": {}}""")

        assertEquals("2026.12.8", provider.settings.value?.version)
        assertNull(provider.settings.value?.rules)
    }

    @Test
    fun whenSettingsAreMissingThenSettingsAreNull() = runTest {
        setSettings(null)

        assertNull(provider.settings.value)
    }

    @Test
    fun whenSettingsJsonIsMalformedThenSettingsAreNull() = runTest {
        setSettings("{ not valid json")

        assertNull(provider.settings.value)
    }

    @Test
    fun whenVersionIsEmptyThenSettingsAreNull() = runTest {
        setSettings("""{"version": "", "scriptlets": {}}""")

        assertNull(provider.settings.value)
    }

    @Test
    fun whenSettingsChangeThenNewSettingsAreEmitted() = runTest {
        setSettings(settingsJson)
        setSettings(settingsJson.replace("admiralStub", "otherStub"))

        assertEquals("otherStub", provider.settings.value?.rules?.first()?.scriptlet)
    }

    private fun setSettings(json: String?) {
        feature.self().setRawStoredState(Toggle.State(remoteEnableState = true, settings = json))
        provider.onPrivacyConfigDownloaded()
    }
}
