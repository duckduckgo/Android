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

package com.duckduckgo.pagetranslation.impl.settings

import android.content.Context
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle.State
import com.duckduckgo.navigation.api.GlobalActivityStarter
import com.duckduckgo.pagetranslation.impl.PageTranslationDeviceSupport
import com.duckduckgo.pagetranslation.impl.PageTranslationFeature
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify

@RunWith(AndroidJUnit4::class)
class TranslationsSettingsEntryTest {

    private val context: Context = ApplicationProvider.getApplicationContext<Context>().apply {
        setTheme(com.duckduckgo.mobile.android.R.style.Theme_DuckDuckGo_Light)
    }
    private val feature = FakeFeatureToggleFactory.create(PageTranslationFeature::class.java)
    private val starter: GlobalActivityStarter = mock()
    private var isDeviceSupported = true

    private val testee = TranslationsSettingsEntry(
        starter,
        feature,
        object : PageTranslationDeviceSupport {
            override fun isSupported() = isDeviceSupported
        },
    )

    @Test
    fun whenTheFeatureIsOffThenTheRowIsHidden() {
        assertEquals(View.GONE, testee.getView(context).visibility)
    }

    @Test
    fun whenOnlyTheParentToggleIsOnThenTheRowIsHidden() {
        feature.self().setRawStoredState(State(enable = true))

        assertEquals(View.GONE, testee.getView(context).visibility)
    }

    @Test
    fun whenTheFeatureIsOnAndTheDeviceIsSupportedThenTheRowIsShown() {
        enableFeature()

        assertEquals(View.VISIBLE, testee.getView(context).visibility)
    }

    @Test
    fun whenTheDeviceIsNotSupportedThenTheRowIsHidden() {
        enableFeature()
        isDeviceSupported = false

        assertEquals(View.GONE, testee.getView(context).visibility)
    }

    @Test
    fun whenTheRowIsClickedThenTheScreenOpens() {
        enableFeature()

        (testee.getView(context) as ViewGroup).getChildAt(0).performClick()

        verify(starter).start(context, TranslationsSettingsNoParams)
    }

    private fun enableFeature() {
        feature.self().setRawStoredState(State(enable = true))
        feature.translation().setRawStoredState(State(enable = true))
    }
}
