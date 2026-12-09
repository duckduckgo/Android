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

package com.duckduckgo.pagetranslation.impl.menu

import android.view.ContextThemeWrapper
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.common.ui.view.MenuItemView
import com.duckduckgo.common.ui.view.text.DaxTextView
import com.duckduckgo.pagetranslation.impl.language.DeviceLanguages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.robolectric.RuntimeEnvironment
import com.duckduckgo.mobile.android.R as DesignSystemR

@RunWith(AndroidJUnit4::class)
class TranslationMenuRowViewTest {
    @Test
    fun showTheTargetLanguageAsSeparateTrailingTextOnlyWhenOfferingTranslation() {
        val context = ContextThemeWrapper(RuntimeEnvironment.getApplication(), DesignSystemR.style.Theme_DuckDuckGo_Light)
        val languages: DeviceLanguages = mock { on { displayName("en") } doReturn "English" }
        val row = TranslationMenuRowView(context).also { it.deviceLanguages = languages }
        val item = row.getChildAt(0) as MenuItemView

        row.render(TranslationMenuViewState.Translate("en", enabled = true))

        val textViews = item.children.filterIsInstance<DaxTextView>().filter { it.isVisible }.toList()
        assertEquals(listOf("Translate Page", "English"), textViews.map { it.text.toString() })
        assertEquals("Translate Page, English", item.contentDescription.toString())

        row.render(TranslationMenuViewState.ShowOriginal(showDot = false))

        assertFalse(textViews.last().isVisible)
        assertEquals("Show Original Page", item.contentDescription.toString())
    }
}
