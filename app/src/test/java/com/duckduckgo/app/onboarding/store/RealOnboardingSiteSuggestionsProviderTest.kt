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

package com.duckduckgo.app.onboarding.store

import com.duckduckgo.app.onboarding.OnboardingFeature
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle
import com.squareup.moshi.Moshi
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.util.Locale

class RealOnboardingSiteSuggestionsProviderTest {

    private val defaultLocale = Locale.getDefault()
    private val feature = FakeFeatureToggleFactory.create(OnboardingFeature::class.java)
    private val testee = RealOnboardingSiteSuggestionsProvider(feature, Moshi.Builder().build())

    @Before
    fun setup() {
        Locale.setDefault(Locale.FRANCE)
        feature.self().setRawStoredState(Toggle.State(enable = true))
    }

    @After
    fun tearDown() {
        Locale.setDefault(defaultLocale)
    }

    @Test
    fun whenCountryInSettingsThenReturnsItsSites() {
        setSettings(FR_SETTINGS)

        assertEquals(FR_SITES, testee.getSiteSuggestions())
    }

    @Test
    fun whenCountryNotInSettingsThenReturnsGenericSites() {
        Locale.setDefault(Locale.JAPAN)
        setSettings(FR_SETTINGS)

        assertEquals(GENERIC_SITES, testee.getSiteSuggestions())
    }

    @Test
    fun whenAnyFieldMissingThenReturnsGenericSites() {
        listOf(
            """"news":"news.fr","shopping":"shopping.fr","surpriseMe":"surprise.fr"""",
            """"sports":"sports.fr","shopping":"shopping.fr","surpriseMe":"surprise.fr"""",
            """"sports":"sports.fr","news":"news.fr","surpriseMe":"surprise.fr"""",
            """"sports":"sports.fr","news":"news.fr","shopping":"shopping.fr"""",
        ).forEach { fields ->
            setSettings("""{"countries":{"FR":{$fields}}}""")

            assertEquals(fields, GENERIC_SITES, testee.getSiteSuggestions())
        }
    }

    @Test
    fun whenAnyFieldBlankThenReturnsGenericSites() {
        listOf("sports.fr", "news.fr", "shopping.fr", "surprise.fr").forEach { site ->
            setSettings(FR_SETTINGS.replace(site, " "))

            assertEquals(site, GENERIC_SITES, testee.getSiteSuggestions())
        }
    }

    @Test
    fun whenSettingsMalformedThenReturnsGenericSites() {
        setSettings("not-json")

        assertEquals(GENERIC_SITES, testee.getSiteSuggestions())
    }

    @Test
    fun whenNoSettingsThenReturnsGenericSites() {
        setSettings(null)

        assertEquals(GENERIC_SITES, testee.getSiteSuggestions())
    }

    @Test
    fun whenSubFeatureDisabledThenReturnsGenericSites() {
        feature.localizedSiteSuggestions().setRawStoredState(Toggle.State(enable = false, settings = FR_SETTINGS))

        assertEquals(GENERIC_SITES, testee.getSiteSuggestions())
    }

    @Test
    fun whenParentFeatureDisabledThenReturnsGenericSites() {
        setSettings(FR_SETTINGS)
        feature.self().setRawStoredState(Toggle.State(enable = false))

        assertEquals(GENERIC_SITES, testee.getSiteSuggestions())
    }

    private fun setSettings(settings: String?) {
        feature.localizedSiteSuggestions().setRawStoredState(Toggle.State(enable = true, settings = settings))
    }

    private companion object {
        const val FR_SETTINGS =
            """{"countries":{"FR":{"sports":"sports.fr","news":"news.fr","shopping":"shopping.fr","surpriseMe":"surprise.fr"}}}"""
        val FR_SITES = SiteSuggestions("sports.fr", "news.fr", "shopping.fr", "surprise.fr")
        val GENERIC_SITES = SiteSuggestions("espn.com", "yahoo.com", "ebay.com", "britannica.com/animal/duck")
    }
}
