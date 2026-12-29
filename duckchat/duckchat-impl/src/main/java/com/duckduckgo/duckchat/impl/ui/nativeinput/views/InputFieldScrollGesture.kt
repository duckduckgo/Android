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

import android.annotation.SuppressLint
import android.view.MotionEvent
import android.view.View
import android.widget.EditText

/**
 * Claim the gesture up front while the text overflows, so scrolling it never swipes the tab away or dismisses the sheet.
 */
@SuppressLint("ClickableViewAccessibility")
internal fun EditText.keepScrollGestureWhileTextOverflows() {
    setOnTouchListener { field, event ->
        if (event.actionMasked == MotionEvent.ACTION_DOWN && field.overflowsVertically()) {
            field.parent?.requestDisallowInterceptTouchEvent(true)
        }
        false
    }
}

private fun View.overflowsVertically() = canScrollVertically(-1) || canScrollVertically(1)
