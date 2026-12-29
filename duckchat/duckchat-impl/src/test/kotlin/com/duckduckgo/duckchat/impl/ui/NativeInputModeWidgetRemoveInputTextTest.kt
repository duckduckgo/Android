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

package com.duckduckgo.duckchat.impl.ui

import android.content.Context
import android.view.ContextThemeWrapper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.duckchat.impl.ui.nativeinput.views.NativeInputModeWidget
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NativeInputModeWidgetRemoveInputTextTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val widget = NativeInputModeWidget(ContextThemeWrapper(context, com.duckduckgo.mobile.android.R.style.Theme_DuckDuckGo_Light))

    @Test
    fun whenARangeIsRemovedThenTheRestOfTheTextStaysAndTheCaretSitsWhereTheRangeStarted() {
        widget.inputField.setText("ask @du now")
        widget.inputField.setSelection(7)

        widget.removeInputText(4, 7)

        assertEquals("ask  now", widget.inputField.text.toString())
        assertEquals(4, widget.inputField.selectionStart)
        assertEquals(4, widget.inputField.selectionEnd)
    }

    @Test
    fun whenARangeIsRemovedThenTheInputListenerHearsTheTextWithoutIt() {
        val heard = mutableListOf<String>()
        widget.inputField.setText("ask @du")
        widget.setInputChangedListener { text, _, _ -> heard += text }

        widget.removeInputText(4, 7)

        assertEquals("ask ", heard.last())
    }

    @Test
    fun whenTheRangeDoesNotFitTheTextThenNothingIsRemoved() {
        widget.inputField.setText("@du")

        widget.removeInputText(2, 9)
        widget.removeInputText(-1, 2)
        widget.removeInputText(2, 2)

        assertEquals("@du", widget.inputField.text.toString())
    }
}
