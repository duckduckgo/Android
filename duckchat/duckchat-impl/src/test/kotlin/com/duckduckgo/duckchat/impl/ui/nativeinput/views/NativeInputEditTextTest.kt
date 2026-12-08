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

package com.duckduckgo.duckchat.impl.ui.nativeinput.views

import android.view.KeyEvent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NativeInputEditTextTest {

    private val field = NativeInputEditText(ApplicationProvider.getApplicationContext())

    @Test
    fun whenHostTakesBackThenBothHalvesOfThePressAreConsumedAndHostRunsOnce() {
        var calls = 0
        field.onBackBeforeKeyboard = {
            calls++
            true
        }

        assertTrue(field.onKeyPreIme(KeyEvent.KEYCODE_BACK, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)))
        assertEquals(0, calls)
        assertTrue(field.onKeyPreIme(KeyEvent.KEYCODE_BACK, KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK)))
        assertEquals(1, calls)
    }

    @Test
    fun whenNoHostHandlerThenBackIsLeftToTheKeyboard() {
        assertFalse(field.onKeyPreIme(KeyEvent.KEYCODE_BACK, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)))
        assertFalse(field.onKeyPreIme(KeyEvent.KEYCODE_BACK, KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK)))
    }

    @Test
    fun whenHandlerClearedAfterTheDownThenTheUpStillGoesNowhereElse() {
        var calls = 0
        field.onBackBeforeKeyboard = {
            calls++
            true
        }
        field.onKeyPreIme(KeyEvent.KEYCODE_BACK, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
        field.onBackBeforeKeyboard = null

        assertTrue(field.onKeyPreIme(KeyEvent.KEYCODE_BACK, KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK)))
        assertEquals(0, calls)
    }

    @Test
    fun whenOtherKeysThenHandlerIsNotAsked() {
        var calls = 0
        field.onBackBeforeKeyboard = {
            calls++
            true
        }

        field.onKeyPreIme(KeyEvent.KEYCODE_ENTER, KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))

        assertEquals(0, calls)
    }
}
