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

import android.content.Context
import android.view.MotionEvent
import android.widget.EditText
import android.widget.FrameLayout
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class InputFieldScrollGestureTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun whenTextCanScrollUpThenTouchDownKeepsTheGestureFromParents() {
        val parent = RecordingParent(context)
        val field = inputField(parent, scrollableDirections = setOf(SCROLL_UP))

        field.touch(MotionEvent.ACTION_DOWN)

        assertTrue(parent.interceptDisallowed)
    }

    @Test
    fun whenTextCanScrollDownThenTouchDownKeepsTheGestureFromParents() {
        val parent = RecordingParent(context)
        val field = inputField(parent, scrollableDirections = setOf(SCROLL_DOWN))

        field.touch(MotionEvent.ACTION_DOWN)

        assertTrue(parent.interceptDisallowed)
    }

    @Test
    fun whenTextFitsThenParentsCanStillInterceptTheGesture() {
        val parent = RecordingParent(context)
        val field = inputField(parent, scrollableDirections = emptySet())

        field.touch(MotionEvent.ACTION_DOWN)

        assertFalse(parent.interceptDisallowed)
    }

    @Test
    fun whenTextStartsOverflowingMidGestureThenParentsCanStillInterceptTheGesture() {
        val parent = RecordingParent(context)
        val scrollableDirections = mutableSetOf<Int>()
        val field = inputField(parent, scrollableDirections)

        field.touch(MotionEvent.ACTION_DOWN)
        scrollableDirections += SCROLL_DOWN
        field.touch(MotionEvent.ACTION_MOVE)

        assertFalse(parent.interceptDisallowed)
    }

    private fun inputField(parent: FrameLayout, scrollableDirections: Set<Int>): EditText {
        val field = object : EditText(context) {
            override fun canScrollVertically(direction: Int): Boolean = direction in scrollableDirections
        }
        parent.addView(field)
        field.keepScrollGestureWhileTextOverflows()
        return field
    }

    private fun EditText.touch(action: Int) {
        val event = MotionEvent.obtain(0L, 0L, action, 0f, 0f, 0)
        dispatchTouchEvent(event)
        event.recycle()
    }

    private class RecordingParent(context: Context) : FrameLayout(context) {
        var interceptDisallowed = false
            private set

        override fun requestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {
            interceptDisallowed = disallowIntercept
            super.requestDisallowInterceptTouchEvent(disallowIntercept)
        }
    }

    private companion object {
        const val SCROLL_UP = -1
        const val SCROLL_DOWN = 1
    }
}
