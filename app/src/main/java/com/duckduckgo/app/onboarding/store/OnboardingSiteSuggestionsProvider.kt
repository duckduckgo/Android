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
import com.duckduckgo.di.scopes.AppScope
import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.Moshi
import dev.zacsweers.metro.ContributesBinding
import java.util.Locale
import javax.inject.Inject

interface OnboardingSiteSuggestionsProvider {
    fun getSiteSuggestions(): SiteSuggestions
}

data class SiteSuggestions(
    val sports: String,
    val news: String,
    val shopping: String,
    val surpriseMe: String,
)

@ContributesBinding(AppScope::class)
class RealOnboardingSiteSuggestionsProvider @Inject constructor(
    private val onboardingFeature: OnboardingFeature,
    private val moshi: Moshi,
) : OnboardingSiteSuggestionsProvider {

    private val settingsAdapter: JsonAdapter<SettingsJson> by lazy { moshi.adapter(SettingsJson::class.java) }

    override fun getSiteSuggestions(): SiteSuggestions =
        localizedSuggestions(Locale.getDefault().country) ?: GENERIC_SUGGESTIONS

    private fun localizedSuggestions(country: String): SiteSuggestions? {
        if (!onboardingFeature.self().isEnabled()) return null
        val toggle = onboardingFeature.localizedSiteSuggestions()
        if (!toggle.isEnabled()) return null
        val settings = toggle.getSettings() ?: return null
        return runCatching { settingsAdapter.fromJson(settings) }.getOrNull()
            ?.countries
            ?.get(country)
            ?.toSiteSuggestions()
    }

    private fun SiteSuggestionsJson.toSiteSuggestions(): SiteSuggestions? {
        return SiteSuggestions(
            sports = sports.orNullIfBlank() ?: return null,
            news = news.orNullIfBlank() ?: return null,
            shopping = shopping.orNullIfBlank() ?: return null,
            surpriseMe = surpriseMe.orNullIfBlank() ?: return null,
        )
    }

    private fun String?.orNullIfBlank(): String? = takeUnless { it.isNullOrBlank() }

    private data class SettingsJson(
        val countries: Map<String, SiteSuggestionsJson?>?,
    )

    private data class SiteSuggestionsJson(
        val sports: String?,
        val news: String?,
        val shopping: String?,
        val surpriseMe: String?,
    )

    private companion object {
        val GENERIC_SUGGESTIONS = SiteSuggestions(
            sports = "espn.com",
            news = "yahoo.com",
            shopping = "ebay.com",
            surpriseMe = "britannica.com/animal/duck",
        )
    }
}
