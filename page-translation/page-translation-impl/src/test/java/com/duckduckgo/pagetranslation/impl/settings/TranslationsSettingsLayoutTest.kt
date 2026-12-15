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

import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View.MeasureSpec
import androidx.recyclerview.widget.RecyclerView
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.pagetranslation.impl.R
import com.duckduckgo.pagetranslation.impl.language.LanguagePair
import com.duckduckgo.pagetranslation.impl.settings.TranslationsSettingsViewState.PackRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import com.duckduckgo.mobile.android.R as CommonR

@RunWith(AndroidJUnit4::class)
class TranslationsSettingsLayoutTest {

    @Test
    fun whenTheListIsInflatedAndFilledThenTheHeaderAndPacksAreLaidOut() {
        val context = ContextThemeWrapper(RuntimeEnvironment.getApplication(), CommonR.style.Theme_DuckDuckGo_Light)
        val root = LayoutInflater.from(context).inflate(R.layout.activity_translations_settings, null)
        val list = root.findViewById<RecyclerView>(R.id.translationsList)
        assertNotNull("The list needs a layout manager or it renders blank", list.layoutManager)

        val adapter = TranslationsSettingsAdapter(onAskToTranslateToggled = {}, onPackOptionsClicked = { _, _ -> })
        list.adapter = adapter
        val state = TranslationsSettingsViewState(
            askToTranslate = true,
            packs = listOf(PackRow(LanguagePair("fr", "en"), "French", 10L), PackRow(LanguagePair("de", "en"), "German", null)),
        )
        adapter.submitList(state.toItems())
        root.measure(MeasureSpec.makeMeasureSpec(1080, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(4000, MeasureSpec.EXACTLY))
        root.layout(0, 0, 1080, 4000)

        assertEquals(3, adapter.itemCount)
        assertTrue("Header and packs must be attached to the list", list.childCount >= 3)
    }
}
