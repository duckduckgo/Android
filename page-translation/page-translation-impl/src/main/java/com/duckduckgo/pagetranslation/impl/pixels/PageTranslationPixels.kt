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
import javax.inject.Inject

enum class TranslationEntry(val pixelValue: String) {
    Banner("banner"),
    Menu("menu"),
    Retry("retry"),
}

enum class PageTranslationPixelNames(override val pixelName: String) : Pixel.PixelName {
    OFFER_BANNER_SHOWN("m_page_translation_offer_banner_shown"),
    OFFER_NOT_OFFERED("m_page_translation_offer_not_offered"),
    TRANSLATE_STARTED("m_page_translation_translate_started"),
    DOWNLOAD_SHEET_SHOWN("m_page_translation_download_sheet_shown"),
    SHOW_ORIGINAL("m_page_translation_show_original"),
    SETTINGS_ASK_TOGGLED("m_page_translation_settings_ask_toggled"),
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

    private fun fire(event: PageTranslationPixelNames, pair: LanguagePair? = null, parameters: Map<String, String> = emptyMap()) {
        if (pair != null && (!LANGUAGE_CODE.matches(pair.source) || !LANGUAGE_CODE.matches(pair.target))) return
        val params = if (pair == null) parameters else parameters + ("pair" to pair.key)
        pixel.fire("${event.pixelName}_c", params)
        pixel.fire("${event.pixelName}_d", params, type = PixelType.Daily())
    }

    private fun fireDaily(event: PageTranslationPixelNames, parameters: Map<String, String> = emptyMap()) {
        val name = "${event.pixelName}_d"
        val tag = parameters.toSortedMap().entries.joinToString(separator = "", prefix = name) { "_${it.key}_${it.value}" }
        pixel.fire(name, parameters, type = PixelType.Daily(tag))
    }

    private companion object {
        val LANGUAGE_CODE = Regex("[a-z]{2,3}")
    }
}
