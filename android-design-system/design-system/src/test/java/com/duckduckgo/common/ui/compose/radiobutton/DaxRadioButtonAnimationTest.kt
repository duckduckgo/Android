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

package com.duckduckgo.common.ui.compose.radiobutton

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.common.ui.compose.theme.DuckDuckGoTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The View radio button plays each toggle animation, about 500ms long, from its start, even when it interrupts another one. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DaxRadioButtonAnimationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private var selected by mutableStateOf(false)
    private lateinit var view: View

    @Test
    fun whenDeselectedDuringSelectAnimationThenDeselectAnimationPlaysInFull() = assertInterruptedTogglePlaysInFull(target = false)

    @Test
    fun whenSelectedDuringDeselectAnimationThenSelectAnimationPlaysInFull() = assertInterruptedTogglePlaysInFull(target = true)

    private fun assertInterruptedTogglePlaysInFull(target: Boolean) {
        selected = target
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            view = LocalView.current
            DuckDuckGoTheme { DaxRadioButton(selected = selected, onClick = null) }
        }
        composeRule.mainClock.advanceTimeByFrame()
        val atRest = capture()

        select(!target)
        composeRule.mainClock.advanceTimeBy(INTERRUPT_AFTER_MS)
        select(target)

        composeRule.mainClock.advanceTimeBy(BEFORE_END_MS)
        assertFalse(capture().sameAs(atRest))
        composeRule.mainClock.advanceTimeBy(AFTER_END_MS - BEFORE_END_MS)
        assertTrue(capture().sameAs(atRest))
    }

    private fun select(value: Boolean) {
        selected = value
        Snapshot.sendApplyNotifications()
    }

    private fun capture(): Bitmap = composeRule.runOnUiThread<Bitmap> {
        Bitmap.createBitmap(SIZE_PX, SIZE_PX, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
    }

    private companion object {
        const val INTERRUPT_AFTER_MS = 150L
        const val BEFORE_END_MS = 400L
        const val AFTER_END_MS = 600L
        const val SIZE_PX = 72
    }
}
