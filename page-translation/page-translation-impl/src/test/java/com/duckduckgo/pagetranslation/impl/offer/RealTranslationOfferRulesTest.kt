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

import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.pagetranslation.api.TabContent
import com.duckduckgo.pagetranslation.impl.language.DeviceLanguages
import com.duckduckgo.pagetranslation.impl.language.LanguagePair
import com.duckduckgo.pagetranslation.impl.manifest.ModelsManifest
import com.duckduckgo.pagetranslation.impl.manifest.ModelsManifestStore
import com.duckduckgo.pagetranslation.impl.pixels.PageTranslationPixels
import com.duckduckgo.pagetranslation.impl.pixels.verifyDailyOnly
import com.duckduckgo.pagetranslation.impl.store.TranslationPreferencesStore
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

class RealTranslationOfferRulesTest {

    private val preferencesStore: TranslationPreferencesStore = mock()
    private val deviceLanguages: DeviceLanguages = mock()
    private val manifestStore: ModelsManifestStore = mock()
    private val pixel: Pixel = mock()
    private val testee = RealTranslationOfferRules(deviceLanguages, preferencesStore, manifestStore, PageTranslationPixels(pixel))

    private val pairs = setOf("fr-en", "de-en", "es-en", "en-fr", "en-en", "de-fr", "es-fr", "fr-fr")

    @Before
    fun setUp() {
        whenever(preferencesStore.askToTranslatePages).thenReturn(flowOf(true))
        whenever(deviceLanguages.get()).thenReturn(listOf("en"))
    }

    private suspend fun decide(
        content: TabContent = TabContent.WebPage,
        detection: Detection? = Detection.Reliable("es"),
        bannerSuppressed: Boolean = false,
        availablePairs: Set<String>? = pairs,
    ): TranslationOffer {
        whenever(manifestStore.readManifest()).thenReturn(availablePairs?.let(::manifestOf))
        return testee.decide(content, detection, bannerSuppressed)
    }

    private fun TranslationOffer.withBanner(): Boolean? = (this as? TranslationOffer.Translate)?.withBanner

    private fun manifestOf(pairs: Set<String>) = ModelsManifest(
        schemaVersion = 1,
        baseUrl = "https://example.com",
        models = pairs.associateWith { pair ->
            ModelsManifest.TranslationModel(
                sourceLanguage = pair.substringBefore('-'),
                targetLanguage = pair.substringAfter('-'),
                version = "1",
                architecture = "base",
                totalBytes = 1L,
                files = emptyMap(),
            )
        },
    )

    @Test
    fun whenContentIsNotABrowserOrCustomTabWebPageThenNone() = runTest {
        TabContent.entries.filter { it != TabContent.WebPage }.forEach {
            assertEquals(TranslationOffer.None, decide(content = it))
        }
    }

    @Test
    fun whenMainFrameHasNotFinishedLoadingThenNone() = runTest {
        assertEquals(TranslationOffer.None, decide(detection = null))
        org.mockito.kotlin.verifyNoInteractions(pixel)
    }

    @Test
    fun whenDetectionIsNotReliableThenNone() = runTest {
        assertEquals(TranslationOffer.None, decide(detection = Detection.Unreliable))
        pixel.verifyDailyOnly("offer_not_offered", "_reason_unreliable", mapOf("reason" to "unreliable"))
    }

    @Test
    fun whenNoPairFromDetectedToPreferredLanguageThenNone() = runTest {
        assertEquals(TranslationOffer.None, decide(detection = Detection.Reliable("ja")))
        pixel.verifyDailyOnly(
            "offer_not_offered",
            "_reason_missing-language_source_language_ja",
            mapOf("reason" to "missing-language", "source_language" to "ja"),
        )
    }

    @Test
    fun whenManifestIsNotAvailableThenNone() = runTest {
        assertEquals(TranslationOffer.None, decide(availablePairs = null))
    }

    @Test
    fun whenManifestHasNoModelsThenNone() = runTest {
        assertEquals(TranslationOffer.None, decide(availablePairs = emptySet()))
    }

    @Test
    fun whenPairIsInTheOppositeDirectionOnlyThenNone() = runTest {
        assertEquals(TranslationOffer.None, decide(availablePairs = setOf("en-es")))
    }

    @Test
    fun whenDetectedLanguageIsSecondaryDeviceLanguageWithNoPairThenNone() = runTest {
        whenever(deviceLanguages.get()).thenReturn(listOf("en", "ja"))
        assertEquals(TranslationOffer.None, decide(detection = Detection.Reliable("ja")))
    }

    @Test
    fun whenPairExistsOnlyToASecondaryDeviceLanguageThenTranslatesIntoIt() = runTest {
        whenever(deviceLanguages.get()).thenReturn(listOf("de", "fr"))
        assertEquals(
            TranslationOffer.Translate(LanguagePair("es", "fr"), withBanner = true),
            decide(detection = Detection.Reliable("es"), availablePairs = setOf("es-fr")),
        )
    }

    @Test
    fun whenPairsExistToSeveralDeviceLanguagesThenTranslatesIntoTheMostPreferred() = runTest {
        whenever(deviceLanguages.get()).thenReturn(listOf("ru", "fr", "en"))
        assertEquals(
            TranslationOffer.Translate(LanguagePair("es", "fr"), withBanner = true),
            decide(detection = Detection.Reliable("es"), availablePairs = setOf("es-en", "es-fr")),
        )
    }

    @Test
    fun whenOfferedThenTranslatesFromDetectedIntoPreferredLanguage() = runTest {
        whenever(manifestStore.readManifest()).thenReturn(manifestOf(pairs))

        val offer = testee.decide(TabContent.WebPage, Detection.Reliable("es"), bannerSuppressed = false)

        assertEquals(TranslationOffer.Translate(LanguagePair("es", "en"), withBanner = true), offer)
    }

    @Test
    fun whenDetectedLanguageIsNotADeviceLanguageThenBannerAndMenuRow() = runTest {
        assertEquals(true, decide().withBanner())
    }

    @Test
    fun whenDetectedLanguageIsASecondaryDeviceLanguageThenMenuRowOnly() = runTest {
        whenever(deviceLanguages.get()).thenReturn(listOf("en", "fr"))
        assertEquals(false, decide(detection = Detection.Reliable("fr")).withBanner())
    }

    @Test
    fun whenDetectedLanguageIsThePreferredDeviceLanguageThenNone() = runTest {
        whenever(deviceLanguages.get()).thenReturn(listOf("en", "fr"))
        assertEquals(TranslationOffer.None, decide(detection = Detection.Reliable("en")))
    }

    @Test
    fun whenFirstDeviceLanguageIsPreferredThenItIsTheTranslationTarget() = runTest {
        whenever(deviceLanguages.get()).thenReturn(listOf("fr-FR", "en-US"))
        assertEquals(TranslationOffer.None, decide(detection = Detection.Reliable("fr")))
        assertEquals(false, decide(detection = Detection.Reliable("en")).withBanner())
    }

    @Test
    fun whenThereAreNoDeviceLanguagesThenNone() = runTest {
        whenever(deviceLanguages.get()).thenReturn(emptyList())
        assertEquals(TranslationOffer.None, decide())
    }

    @Test
    fun whenDeviceLanguagesAreRegionalThenOnlyTheBaseLanguageIsCompared() = runTest {
        whenever(deviceLanguages.get()).thenReturn(listOf("en_US"))
        assertEquals(TranslationOffer.None, decide(detection = Detection.Reliable("en")))
        whenever(deviceLanguages.get()).thenReturn(listOf("pt-BR", "FR-ca"))
        assertEquals(false, decide(detection = Detection.Reliable("fr"), availablePairs = setOf("fr-pt")).withBanner())
    }

    @Test
    fun whenAskToTranslatePagesIsOffThenMenuRowOnly() = runTest {
        whenever(preferencesStore.askToTranslatePages).thenReturn(flowOf(false))
        assertEquals(false, decide().withBanner())
    }

    @Test
    fun whenAskToTranslatePagesIsOffAndLanguageIsSecondaryDeviceLanguageThenMenuRowOnly() = runTest {
        whenever(preferencesStore.askToTranslatePages).thenReturn(flowOf(false))
        whenever(deviceLanguages.get()).thenReturn(listOf("en", "fr"))
        assertEquals(false, decide(detection = Detection.Reliable("fr")).withBanner())
    }

    @Test
    fun whenBannerIsSuppressedAfterShowOriginalThenMenuRowOnly() = runTest {
        assertEquals(false, decide(bannerSuppressed = true).withBanner())
    }

    @Test
    fun whenBannerIsSuppressedAfterFailedTranslationThenMenuRowOnly() = runTest {
        assertEquals(false, decide(bannerSuppressed = true, detection = Detection.Reliable("de")).withBanner())
    }

    @Test
    fun whenBannerIsSuppressedAndLanguageIsSecondaryDeviceLanguageThenMenuRowOnly() = runTest {
        whenever(deviceLanguages.get()).thenReturn(listOf("en", "fr"))
        assertEquals(false, decide(bannerSuppressed = true, detection = Detection.Reliable("fr")).withBanner())
    }

    @Test
    fun whenDetectionIsReliableButNoPairIsSupportedThenNeitherBannerNorMenuRow() = runTest {
        assertEquals(TranslationOffer.None, decide(detection = Detection.Reliable("ja")))
        whenever(preferencesStore.askToTranslatePages).thenReturn(flowOf(false))
        assertEquals(TranslationOffer.None, decide(detection = Detection.Reliable("ja")))
    }
}
