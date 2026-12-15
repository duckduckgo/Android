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

package com.duckduckgo.pagetranslation.impl.banner

import android.content.Context
import android.os.Build
import android.view.View
import android.view.accessibility.AccessibilityManager
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.pagetranslation.impl.PageTranslationDeviceSupport
import com.duckduckgo.pagetranslation.impl.PageTranslationFeature
import com.duckduckgo.pagetranslation.impl.language.DeviceLanguages
import com.duckduckgo.pagetranslation.impl.pixels.PageTranslationPixels
import com.duckduckgo.pagetranslation.impl.session.TabTranslation
import com.duckduckgo.pagetranslation.impl.settings
import javax.inject.Inject

class TranslationBannerFactory @Inject constructor(
    private val progressSource: BannerProgressSource,
    private val tabTranslation: TabTranslation,
    private val deviceLanguages: DeviceLanguages,
    private val dispatchers: DispatcherProvider,
    private val feature: PageTranslationFeature,
    private val deviceSupport: PageTranslationDeviceSupport,
    private val pixels: PageTranslationPixels,
) {
    /** An empty view when page translation is off, so tabs don't build a banner they can never show. */
    fun create(context: Context): View {
        if (!feature.self().isEnabled() || !feature.translation().isEnabled() || !deviceSupport.isSupported()) return View(context)

        val settings = feature.settings()
        val controller = BannerController(
            progressSource = progressSource,
            tabTranslation = tabTranslation,
            pixels = pixels,
            timeoutMillis = recommendedTimeoutMillis(context, settings.bannerDismissDelayMilliseconds),
            offerDelayMillis = settings.bannerDelayMilliseconds.toLong(),
        )
        return TranslationBannerView(context).also { it.bind(controller, deviceLanguages, dispatchers.main()) }
    }

    private fun recommendedTimeoutMillis(context: Context, timeoutMillis: Int): Long {
        val accessibilityManager = context.getSystemService(AccessibilityManager::class.java)
        return when {
            Build.VERSION.SDK_INT >= 29 -> accessibilityManager.getRecommendedTimeoutMillis(
                timeoutMillis,
                AccessibilityManager.FLAG_CONTENT_ICONS or AccessibilityManager.FLAG_CONTENT_TEXT or AccessibilityManager.FLAG_CONTENT_CONTROLS,
            ).toLong()
            accessibilityManager.isTouchExplorationEnabled -> Long.MAX_VALUE
            else -> timeoutMillis.toLong()
        }
    }
}
