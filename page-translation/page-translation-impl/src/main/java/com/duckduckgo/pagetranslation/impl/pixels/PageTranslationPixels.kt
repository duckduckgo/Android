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
import com.duckduckgo.pagetranslation.impl.banner.Dismissal
import com.duckduckgo.pagetranslation.impl.engine.EngineTemperature
import com.duckduckgo.pagetranslation.impl.language.LanguagePair
import com.duckduckgo.pagetranslation.impl.languagepack.PackTransferResult
import com.duckduckgo.pagetranslation.impl.manifest.ManifestFetchResult
import com.duckduckgo.pagetranslation.impl.session.TranslationFailureStage
import javax.inject.Inject
import kotlin.time.Duration

enum class TranslationEntry(val pixelValue: String) {
    Banner("banner"),
    Menu("menu"),
    Retry("retry"),
}

enum class Frequency { CountAndDaily, Daily, Standard, Unique }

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
    DOWNLOAD_COMPLETED("m_page_translation_download_completed", Frequency.Standard),
    VIEWPORT_TRANSLATED("m_page_translation_viewport_translated", Frequency.Standard),
    PAGE_TRANSLATED("m_page_translation_page_translated", Frequency.Standard),
    OFFER_BANNER_DISMISSED("m_page_translation_offer_banner_dismissed"),
    SETTINGS_PACK_DELETED("m_page_translation_settings_pack_deleted"),
    SETTINGS_PACK_DELETE_UNDONE("m_page_translation_settings_pack_delete_undone"),
    TRANSLATED("m_page_translation_translated_u", Frequency.Unique),
    MODEL_LOADED("m_page_translation_model_loaded", Frequency.Standard),
    MODEL_UPDATE_FAILED("m_page_translation_model_update_failed"),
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

    fun downloadCompleted(pair: LanguagePair, duration: Duration) {
        android.util.Log.i("PT_BENCH", "download pair=$pair ms=${duration.inWholeMilliseconds}")
        fire(PageTranslationPixelNames.DOWNLOAD_COMPLETED, pair, mapOf("duration" to bucket(duration.inWholeSeconds, 0, 2, 5, 10, 30, 60)))
    }

    fun viewportTranslated(pair: LanguagePair, duration: Duration, engine: EngineTemperature, units: Int) {
        android.util.Log.i("PT_BENCH", "viewport pair=$pair ms=${duration.inWholeMilliseconds} engine=${engine.pixelValue} units=$units")
        fire(
            PageTranslationPixelNames.VIEWPORT_TRANSLATED,
            pair,
            mapOf("duration" to bucket(duration.inWholeSeconds, 0, 1, 2, 3, 5, 10), "engine" to engine.pixelValue, "units" to unitsBucket(units)),
        )
    }

    fun pageTranslated(pair: LanguagePair, duration: Duration, engine: EngineTemperature, units: Int, written: Int) {
        android.util.Log.i("PT_BENCH", "page pair=$pair ms=${duration.inWholeMilliseconds} engine=${engine.pixelValue} units=$units written=$written")
        val coverage = when {
            written == units -> "100"
            written.toLong() * 100 >= units.toLong() * 90 -> "90-100"
            else -> "0-90"
        }
        fire(
            PageTranslationPixelNames.PAGE_TRANSLATED,
            pair,
            mapOf(
                "duration" to bucket(duration.inWholeSeconds, 0, 5, 10, 20, 30, 60),
                "engine" to engine.pixelValue,
                "units" to unitsBucket(units),
                "coverage" to coverage,
            ),
        )
    }

    fun modelLoaded(pair: LanguagePair, duration: Duration) {
        android.util.Log.i("PT_BENCH", "model pair=$pair ms=${duration.inWholeMilliseconds}")
        fire(PageTranslationPixelNames.MODEL_LOADED, pair, mapOf("duration_ms" to bucket(duration.inWholeMilliseconds, 0, 250, 500, 1000, 2000)))
    }

    fun offerBannerDismissed(by: Dismissal) {
        val reason = when (by) {
            Dismissal.Swipe -> "swipe"
            Dismissal.Timeout -> "timeout"
            Dismissal.AccessibilityAction -> "accessibility"
            Dismissal.Translate -> return
        }
        fire(PageTranslationPixelNames.OFFER_BANNER_DISMISSED, parameters = mapOf("reason" to reason))
    }

    fun translated() = fire(PageTranslationPixelNames.TRANSLATED)

    fun settingsPackDeleted(pair: LanguagePair) = fire(PageTranslationPixelNames.SETTINGS_PACK_DELETED, pair)

    fun settingsPackDeleteUndone(pair: LanguagePair) = fire(PageTranslationPixelNames.SETTINGS_PACK_DELETE_UNDONE, pair)

    fun modelUpdateFailed(pair: LanguagePair, exception: Throwable?) = fire(
        PageTranslationPixelNames.MODEL_UPDATE_FAILED,
        pair,
        exception = exception,
    )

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
            Frequency.Standard -> pixel.enqueueFire(event, params)
            Frequency.Unique -> pixel.enqueueFire(event, params, type = PixelType.Unique())
        }
    }

    private fun fireDaily(event: PageTranslationPixelNames, parameters: Map<String, String> = emptyMap()) {
        val name = "${event.pixelName}_d"
        val tag = parameters.toSortedMap().entries.joinToString(separator = "", prefix = name) { "_${it.key}_${it.value}" }
        pixel.enqueueFire(name, parameters, type = PixelType.Daily(tag))
    }

    private fun unitsBucket(units: Int) = bucket(units.toLong(), 0, 100, 500, 2000)

    private fun bucket(value: Long, vararg bounds: Int): String {
        val index = bounds.indexOfLast { value >= it }.coerceAtLeast(0)
        return bounds.getOrNull(index + 1)?.let { "${bounds[index]}-$it" } ?: "${bounds[index]}+"
    }

    private fun Throwable.pixelClassName(): String? = javaClass.simpleName.takeIf(CLASS_NAME::matches)

    private companion object {
        val CLASS_NAME = Regex("[A-Za-z_$][A-Za-z0-9_$]{0,119}")
        val LANGUAGE_CODE = Regex("[a-z]{2,3}")
    }
}
