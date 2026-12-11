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
import android.view.View
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.pagetranslation.impl.PageTranslationDeviceSupport
import com.duckduckgo.pagetranslation.impl.PageTranslationFeature
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock

@RunWith(AndroidJUnit4::class)
class TranslationBannerFactoryTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val feature = FakeFeatureToggleFactory.create(PageTranslationFeature::class.java)
    private val deviceSupport: PageTranslationDeviceSupport = mock { on { isSupported() } doReturn true }
    private val factory = TranslationBannerFactory(mock(), mock(), mock(), mock(), feature, deviceSupport, mock())

    @Test
    fun whenPageTranslationIsOffThenTheTabGetsAnEmptyViewInsteadOfTheBanner() {
        assertEquals(View::class.java, factory.create(context).javaClass)
    }

    @Test
    fun whenTheBannerIsCreatedThenItsLayoutIsNotInflatedUntilItShows() {
        assertEquals(0, TranslationBannerView(context).childCount)
    }
}
