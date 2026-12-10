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

package com.duckduckgo.pagetranslation.impl.pixels

import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType
import com.duckduckgo.pagetranslation.impl.language.LanguagePair
import com.duckduckgo.pagetranslation.impl.languagepack.PackTransferResult
import com.duckduckgo.pagetranslation.impl.manifest.ManifestFetchResult
import com.duckduckgo.pagetranslation.impl.session.TranslationFailureStage
import javax.inject.Inject

enum class TranslationEntry(val pixelValue: String) {
    Banner("banner"),
    Menu("menu"),
    Retry("retry"),
}

enum class Frequency { CountAndDaily, Daily }

enum class PageTranslationPixelNames(
    override val pixelName: String,
    val frequency: Frequency = Frequency.CountAndDaily,
) : Pixel.PixelName {
    OFFER_BANNER_SHOWN("m_page_translation_offer_banner_shown"),
    OFFER_NOT_OFFERED("m_page_translation_offer_not_offered"),
    TRANSLATE_STARTED("m_page_translation_translate_started"),
    DOWNLOAD_SHEET_SHOWN("m_page_translation_download_sheet_shown"),
    SHOW_ORIGINAL("m_page_translation_show_original"),
    SETTINGS_ASK_TOGGLED("m_page_translation_settings_ask_toggled"),
    TRANSLATION_FAILED("m_page_translation_translation_failed"),
    DOWNLOAD_FAILED("m_page_translation_download_failed"),
    SETUP_FAILED("m_page_translation_setup_failed"),
    LANGUAGE_DETECTION_FAILED("m_page_translation_language_detection_failed"),
    MANIFEST_UNAVAILABLE("m_page_translation_manifest_unavailable_daily", Frequency.Daily),
}

class PageTranslationPixels @Inject constructor(private val pixel: Pixel) {
    fun offerBannerShown() = fireDaily(PageTranslationPixelNames.OFFER_BANNER_SHOWN)

    fun offerUnreliable() = fireDaily(PageTranslationPixelNames.OFFER_NOT_OFFERED, mapOf("reason" to "unreliable"))

    fun offerMissingLanguage(language: String) {
        if (!LANGUAGE_CODE.matches(language)) return
        fireDaily(PageTranslationPixelNames.OFFER_NOT_OFFERED, mapOf("reason" to "missing-language", "source_language" to language))
    }

    fun translateStarted(pair: LanguagePair, entry: TranslationEntry, downloaded: Boolean) {
        fire(PageTranslationPixelNames.TRANSLATE_STARTED, pair, mapOf("entry" to entry.pixelValue, "downloaded" to downloaded.toString()))
    }

    fun downloadSheetShown() = fire(PageTranslationPixelNames.DOWNLOAD_SHEET_SHOWN)

    fun showOriginal() = fire(PageTranslationPixelNames.SHOW_ORIGINAL)

    fun settingsAskToggled(enabled: Boolean) = fire(
        PageTranslationPixelNames.SETTINGS_ASK_TOGGLED,
        parameters = mapOf("enabled" to enabled.toString()),
    )

    fun downloadFailed(pair: LanguagePair, reason: PackTransferResult.Reason, exception: Throwable?) {
        fire(PageTranslationPixelNames.DOWNLOAD_FAILED, pair, mapOf("reason" to reason.pixelValue), exception)
    }

    fun downloadFailedOffline(pair: LanguagePair) = fire(PageTranslationPixelNames.DOWNLOAD_FAILED, pair, mapOf("reason" to "offline"))

    fun downloadFailedToQueue(pair: LanguagePair, exception: Throwable?) {
        fire(PageTranslationPixelNames.DOWNLOAD_FAILED, pair, mapOf("reason" to "queue"), exception)
    }

    fun translationFailed(pair: LanguagePair, stage: TranslationFailureStage, partial: Boolean) {
        fire(PageTranslationPixelNames.TRANSLATION_FAILED, pair, mapOf("stage" to stage.pixelValue, "partial" to partial.toString()))
    }

    fun translateKitSetupFailed(exception: Throwable?) {
        fire(PageTranslationPixelNames.SETUP_FAILED, parameters = mapOf("component" to "translate-kit"), exception = exception)
    }

    fun languageDetectionFailed(exception: Throwable) = fire(PageTranslationPixelNames.LANGUAGE_DETECTION_FAILED, exception = exception)

    fun manifestUnavailable(reason: ManifestFetchResult.Reason, exception: Throwable?) {
        fire(PageTranslationPixelNames.MANIFEST_UNAVAILABLE, parameters = mapOf("reason" to reason.pixelValue), exception = exception)
    }

    private fun fire(
        event: PageTranslationPixelNames,
        pair: LanguagePair? = null,
        parameters: Map<String, String> = emptyMap(),
        exception: Throwable? = null,
    ) {
        if (pair != null && (!LANGUAGE_CODE.matches(pair.source) || !LANGUAGE_CODE.matches(pair.target))) return
        val params = buildMap {
            putAll(parameters)
            pair?.let { put("pair", it.key) }
            exception?.pixelClassName()?.let { put("error", it) }
            exception?.cause?.pixelClassName()?.let { put("cause", it) }
        }
        when (event.frequency) {
            Frequency.CountAndDaily -> {
                pixel.enqueueFire("${event.pixelName}_c", params)
                pixel.enqueueFire("${event.pixelName}_d", params, type = PixelType.Daily())
            }
            Frequency.Daily -> pixel.enqueueFire(event.pixelName, params, type = PixelType.Daily())
        }
    }

    private fun fireDaily(event: PageTranslationPixelNames, parameters: Map<String, String> = emptyMap()) {
        val name = "${event.pixelName}_d"
        val tag = parameters.toSortedMap().entries.joinToString(separator = "", prefix = name) { "_${it.key}_${it.value}" }
        pixel.enqueueFire(name, parameters, type = PixelType.Daily(tag))
    }

    private fun Throwable.pixelClassName(): String? = javaClass.simpleName.takeIf(CLASS_NAME::matches)

    private companion object {
        val CLASS_NAME = Regex("[A-Za-z_$][A-Za-z0-9_$]{0,119}")
        val LANGUAGE_CODE = Regex("[a-z]{2,3}")
    }
}
