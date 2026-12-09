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

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.feature.toggles.api.Toggle
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock

internal fun translationFeature(settings: String? = null): PageTranslationFeature {
    val root: Toggle = mock {
        on { isEnabled() } doReturn true
        on { getSettings() } doReturn settings
    }
    val translation: Toggle = mock { on { isEnabled() } doReturn true }
    return mock {
        on { self() } doReturn root
        on { translation() } doReturn translation
    }
}

@RunWith(AndroidJUnit4::class)
class PageTranslationSettingsTest {
    @Test
    fun readAllFourSettingsFromTheFeature() {
        val settings = translationFeature(
            """{"sampleLength":123,"batchCharacterLimit":456,"bannerDelayMilliseconds":700,"bannerDismissDelayMilliseconds":800}""",
        ).settings()

        assertEquals(PageTranslationSettings(123, 456, 700, 800), settings)
    }

    @Test
    fun useTheDefaultForEachMissingOrInvalidValue() {
        val mixed = translationFeature(
            """{"sampleLength":-1,"batchCharacterLimit":"100","bannerDelayMilliseconds":1.5,"bannerDismissDelayMilliseconds":800}""",
        ).settings()

        assertEquals(PageTranslationSettings(4_096, 2_000, 500, 800), mixed)
        for (settings in listOf(null, "{}", "bad", """{"sampleLength":2147483648,"bannerDismissDelayMilliseconds":null}""")) {
            assertEquals(PageTranslationSettings(4_096, 2_000, 500, 5_000), translationFeature(settings).settings())
        }
    }

    @Test
    fun whenTheBannerDelayIsZeroThenTheBannerShowsWithoutDelay() {
        assertEquals(0, translationFeature("""{"bannerDelayMilliseconds":0}""").settings().bannerDelayMilliseconds)
    }
}
