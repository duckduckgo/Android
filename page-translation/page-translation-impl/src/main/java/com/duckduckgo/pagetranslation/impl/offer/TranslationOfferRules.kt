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

package com.duckduckgo.pagetranslation.impl.offer

import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.pagetranslation.api.TabContent
import com.duckduckgo.pagetranslation.impl.language.DeviceLanguages
import com.duckduckgo.pagetranslation.impl.language.LanguagePair
import com.duckduckgo.pagetranslation.impl.manifest.ModelsManifestStore
import com.duckduckgo.pagetranslation.impl.pixels.PageTranslationPixels
import com.duckduckgo.pagetranslation.impl.store.TranslationPreferencesStore
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.binding
import kotlinx.coroutines.flow.firstOrNull
import javax.inject.Inject

interface TranslationOfferRules {
    /**
     * Decides what to offer for the page described by the parameters: [TranslationOffer.Translate] or [TranslationOffer.None].
     *
     * @param content What the tab currently shows.
     * @param detection Null while detection isn't available yet, e.g. the main frame hasn't finished loading.
     * @param bannerSuppressed True on the reload after Show Original or after a failed translation.
     */
    suspend fun decide(
        content: TabContent,
        detection: Detection?,
        bannerSuppressed: Boolean,
    ): TranslationOffer
}

@ContributesBinding(AppScope::class, binding = binding<TranslationOfferRules>())
class RealTranslationOfferRules @Inject constructor(
    private val deviceLanguages: DeviceLanguages,
    private val preferencesStore: TranslationPreferencesStore,
    private val manifestStore: ModelsManifestStore,
    private val pixels: PageTranslationPixels,
) : TranslationOfferRules {

    override suspend fun decide(
        content: TabContent,
        detection: Detection?,
        bannerSuppressed: Boolean,
    ): TranslationOffer {
        if (content != TabContent.WebPage || detection == null) return TranslationOffer.None

        val languages = deviceLanguages.get().map { it.baseLanguage() }
        val preferred = languages.firstOrNull() ?: return TranslationOffer.None
        if (detection !is Detection.Reliable) {
            pixels.offerUnreliable()
            return TranslationOffer.None
        }

        val detected = detection.language
        if (detected == preferred) return TranslationOffer.None
        val manifest = manifestStore.readManifest()
        // a pair listed in the manifest is offered even if its language pack isn't installed yet, the download sheet installs it
        val pair = languages.filter { it != detected }
            .map { LanguagePair(detected, it) }
            .firstOrNull { manifest?.getModel(it) != null }
        if (pair == null) {
            pixels.offerMissingLanguage(detected)
            return TranslationOffer.None
        }

        val bannerAllowed = detected !in languages && !bannerSuppressed && (preferencesStore.askToTranslatePages.firstOrNull() ?: true)
        return TranslationOffer.Translate(pair, withBanner = bannerAllowed)
    }

    private fun String.baseLanguage(): String = substringBefore('-').substringBefore('_').lowercase()
}
