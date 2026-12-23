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

package com.duckduckgo.pagetranslation.impl

import com.duckduckgo.codegen.annotations.ContributesRemoteFeature
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.feature.toggles.api.Toggle.DefaultFeatureValue
import org.json.JSONException
import org.json.JSONObject

@ContributesRemoteFeature(scope = AppScope::class, featureName = "pageTranslation")
interface PageTranslationFeature {
    @Toggle.DefaultValue(DefaultFeatureValue.INTERNAL)
    fun self(): Toggle

    @Toggle.DefaultValue(DefaultFeatureValue.INTERNAL)
    fun translation(): Toggle
}

internal data class PageTranslationSettings(
    val sampleLength: Int = 4_096,
    val batchCharacterLimit: Int = 2_000,
    val bannerDelayMilliseconds: Int = 500,
    val bannerDismissDelayMilliseconds: Int = 5_000,
)

internal fun PageTranslationFeature.settings(): PageTranslationSettings {
    val defaults = PageTranslationSettings()
    val settings = try {
        self().getSettings()?.let(::JSONObject)
    } catch (_: JSONException) {
        null
    } ?: return defaults

    fun int(key: String, default: Int, min: Int = 1): Int = (settings.opt(key) as? Int)?.takeIf { it >= min } ?: default

    return PageTranslationSettings(
        sampleLength = int("sampleLength", defaults.sampleLength),
        batchCharacterLimit = int("batchCharacterLimit", defaults.batchCharacterLimit),
        bannerDelayMilliseconds = int("bannerDelayMilliseconds", defaults.bannerDelayMilliseconds, min = 0),
        bannerDismissDelayMilliseconds = int("bannerDismissDelayMilliseconds", defaults.bannerDismissDelayMilliseconds),
    )
}
