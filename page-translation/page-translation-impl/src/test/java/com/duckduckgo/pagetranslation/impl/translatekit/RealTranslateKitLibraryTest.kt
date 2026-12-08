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

package com.duckduckgo.pagetranslation.impl.translatekit

import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle.State
import com.duckduckgo.pagetranslation.impl.PageTranslationDeviceSupport
import com.duckduckgo.pagetranslation.impl.PageTranslationFeature
import com.duckduckgo.pagetranslation.impl.pixels.PageTranslationPixels
import com.duckduckgo.pagetranslation.impl.pixels.verifyCountAndDaily
import org.junit.Assert.assertFalse
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.verifyNoInteractions

class RealTranslateKitLibraryTest {
    private val pixel: Pixel = mock()
    private val feature = FakeFeatureToggleFactory.create(PageTranslationFeature::class.java)
    private val supported: PageTranslationDeviceSupport = mock { on { isSupported() }.thenReturn(true) }
    private val library = RealTranslateKitLibrary(PageTranslationPixels(pixel), mock(), feature, supported) {
        throw IllegalStateException("private", UnsatisfiedLinkError("private"))
    }

    @Test
    fun reportInitializationFailureOncePerProcess() = kotlinx.coroutines.test.runTest {
        feature.translation().setRawStoredState(State(enable = true))

        assertFalse(library.init())
        assertFalse(library.init())

        pixel.verifyCountAndDaily(
            "setup_failed",
            mapOf("component" to "translate-kit", "error" to "IllegalStateException", "cause" to "UnsatisfiedLinkError"),
        )
    }

    @Test
    fun doNotReportInitializationFailureWhenTranslationIsDisabled() = kotlinx.coroutines.test.runTest {
        feature.translation().setRawStoredState(State(enable = false))

        assertFalse(library.init())
        verifyNoInteractions(pixel)
    }
}
