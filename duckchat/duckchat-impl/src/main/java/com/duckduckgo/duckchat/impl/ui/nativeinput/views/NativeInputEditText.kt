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
import android.util.AttributeSet
import android.view.KeyEvent
import android.view.inputmethod.InputMethodManager
import androidx.appcompat.widget.AppCompatEditText

/**
 * The native input's text field. It lets the host take a back press before the keyboard does, so one back can close
 * the whole input instead of only the keyboard.
 */
class NativeInputEditText @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = android.R.attr.editTextStyle,
) : AppCompatEditText(context, attrs, defStyleAttr) {

    /** Returns true when it handled the back press. Null leaves back to the keyboard and the activity. */
    var onBackBeforeKeyboard: (() -> Boolean)? = null

    // Set on the DOWN the host claims, so its UP goes to the host and the keyboard never sees half a back press.
    private var claimedBackDown = false

    override fun onKeyPreIme(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode != KeyEvent.KEYCODE_BACK) return super.onKeyPreIme(keyCode, event)
        when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                claimedBackDown = onBackBeforeKeyboard != null && event.repeatCount == 0
                if (claimedBackDown) return true
            }
            KeyEvent.ACTION_UP -> if (claimedBackDown) {
                claimedBackDown = false
                if (event.isCanceled) return true
                if (onBackBeforeKeyboard?.invoke() != true) hideKeyboard()
                return true
            }
        }
        return super.onKeyPreIme(keyCode, event)
    }

    private fun hideKeyboard() {
        context.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(windowToken, 0)
    }
}
