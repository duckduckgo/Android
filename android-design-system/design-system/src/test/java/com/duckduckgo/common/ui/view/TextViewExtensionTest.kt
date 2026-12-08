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

package com.duckduckgo.common.ui.view

import android.app.Activity
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric

@RunWith(AndroidJUnit4::class)
class TextViewExtensionTest {

    private val controller = Robolectric.buildActivity(Activity::class.java).setup()
    private val activity = controller.get()
    private val container = FrameLayout(activity).also { activity.setContentView(it) }
    private var incognitoKeyboardEnabled = true
    private var settingReads = 0

    @Test
    fun whenBoundWhileEnabledThenFieldAsksKeyboardNotToLearn() {
        val field = EditText(activity)

        field.bindIncognitoKeyboard(::readSetting)

        assertTrue(field.asksKeyboardNotToLearn())
    }

    @Test
    fun whenBoundWhileDisabledThenFieldLetsKeyboardLearnAndKeepsItsOtherOptions() {
        incognitoKeyboardEnabled = false
        val field = EditText(activity).apply {
            imeOptions = EditorInfo.IME_ACTION_GO or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        }

        field.bindIncognitoKeyboard(::readSetting)

        assertFalse(field.asksKeyboardNotToLearn())
        assertEquals(EditorInfo.IME_ACTION_GO, field.imeOptions and EditorInfo.IME_MASK_ACTION)
    }

    @Test
    fun whenFieldAttachesThenItReadsTheSettingAgain() {
        val field = EditText(activity)
        field.bindIncognitoKeyboard(::readSetting)
        incognitoKeyboardEnabled = false

        container.addView(field)

        assertFalse(field.asksKeyboardNotToLearn())
    }

    @Test
    fun whenWindowRegainsFocusThenFieldReadsTheSettingAgain() {
        val field = EditText(activity)
        container.addView(field)
        field.bindIncognitoKeyboard(::readSetting)

        incognitoKeyboardEnabled = false
        leaveAndReturnToWindow()
        assertFalse(field.asksKeyboardNotToLearn())

        incognitoKeyboardEnabled = true
        leaveAndReturnToWindow()
        assertTrue(field.asksKeyboardNotToLearn())
    }

    @Test
    fun whenFieldBoundBeforeAttachThenWindowFocusStillReadsTheSetting() {
        val field = EditText(activity)
        field.bindIncognitoKeyboard(::readSetting)
        container.addView(field)

        incognitoKeyboardEnabled = false
        leaveAndReturnToWindow()

        assertFalse(field.asksKeyboardNotToLearn())
    }

    @Test
    fun whenFieldDetachedThenWindowFocusNoLongerReadsTheSetting() {
        val field = EditText(activity)
        container.addView(field)
        field.bindIncognitoKeyboard(::readSetting)
        container.removeView(field)
        settingReads = 0

        leaveAndReturnToWindow()

        assertEquals(0, settingReads)
    }

    private fun readSetting(): Boolean {
        settingReads++
        return incognitoKeyboardEnabled
    }

    private fun leaveAndReturnToWindow() {
        controller.windowFocusChanged(false)
        controller.windowFocusChanged(true)
    }

    private fun EditText.asksKeyboardNotToLearn(): Boolean {
        val editorInfo = EditorInfo()
        onCreateInputConnection(editorInfo)
        return editorInfo.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0
    }
}
