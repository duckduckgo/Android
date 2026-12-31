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

package com.duckduckgo.common.ui

import android.view.ContextThemeWrapper
import android.view.View
import android.widget.RadioButton
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.common.ui.view.listitem.RadioListItem
import com.duckduckgo.mobile.android.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RadioListItemAccessibilityTest {

    private val item = RadioListItem(ContextThemeWrapper(ApplicationProvider.getApplicationContext(), R.style.Theme_DuckDuckGo_Light))

    @Test
    fun whenItemHasTextThenTheRowIsOneLabelledRadioButton() {
        item.setPrimaryText("After 7 days")

        val row = row()

        assertEquals(RadioButton::class.java.name, row.className)
        assertEquals("After 7 days", row.contentDescription)
        assertTrue(row.isCheckable)
        assertFalse(item.radioButton.isImportantForAccessibility)
    }

    @Test
    fun whenItemHasSecondaryTextThenTheLabelIncludesIt() {
        item.setPrimaryText("Spain")
        item.setSecondaryText("2 cities")

        assertEquals("Spain, 2 cities", row().contentDescription)
    }

    @Test
    fun whenItemIsCheckedOrUncheckedThenTheRowSaysSo() {
        item.setChecked(true)
        assertTrue(row().isChecked)

        item.setChecked(false)
        assertFalse(row().isChecked)
    }

    private fun row(): AccessibilityNodeInfoCompat {
        val container = item.findViewById<View>(R.id.item_container)
        return AccessibilityNodeInfoCompat.obtain().also { info ->
            ViewCompat.getAccessibilityDelegate(container)!!.onInitializeAccessibilityNodeInfo(container, info)
        }
    }
}
