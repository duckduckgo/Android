/*
 * Copyright (c) 2021 DuckDuckGo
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

import android.content.Context
import android.view.View
import android.view.ViewGroup.MarginLayoutParams
import android.view.ViewTreeObserver
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.core.view.updateLayoutParams

fun TextView.leftDrawable(@DrawableRes id: Int = 0) {
    this.setCompoundDrawablesWithIntrinsicBounds(id, 0, 0, 0)
}

fun TextView.rightDrawable(@DrawableRes id: Int = 0) {
    this.setCompoundDrawablesWithIntrinsicBounds(0, 0, id, 0)
}

fun TextView.alignToFirstLine(icon: View) {
    val metrics = paint.fontMetricsInt
    val firstBaseline = paddingTop - if (includeFontPadding) metrics.top else metrics.ascent
    val textTop = (layoutParams as MarginLayoutParams).topMargin
    icon.updateLayoutParams<MarginLayoutParams> {
        topMargin = (textTop + firstBaseline + (metrics.ascent + metrics.descent) / 2 - height / 2).coerceAtLeast(0)
    }
}

/**
 * Sets or clears [EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING], which asks the keyboard not to learn from what is typed in this field.
 * The keyboard reads it when it next connects to the field.
 */
fun EditText.setIncognitoKeyboardEnabled(enabled: Boolean) {
    imeOptions = if (enabled) {
        imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
    } else {
        imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING.inv()
    }
}

/**
 * Sets or clears [EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING] on this field to match [isEnabled]. Call it once per field, at setup.
 * It calls [isEnabled] now, when the field attaches to a window, and each time that window regains focus,
 * because the setting can only change on another screen. A change while the field has focus restarts the keyboard's input.
 */
fun EditText.bindIncognitoKeyboard(isEnabled: () -> Boolean) {
    val apply = { applyIncognitoKeyboard(isEnabled()) }
    val windowFocusListener = ViewTreeObserver.OnWindowFocusChangeListener { hasWindowFocus -> if (hasWindowFocus) apply() }
    addOnAttachStateChangeListener(
        object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) {
                apply()
                view.viewTreeObserver.addOnWindowFocusChangeListener(windowFocusListener)
            }

            override fun onViewDetachedFromWindow(view: View) {
                view.viewTreeObserver.removeOnWindowFocusChangeListener(windowFocusListener)
            }
        },
    )
    if (isAttachedToWindow) viewTreeObserver.addOnWindowFocusChangeListener(windowFocusListener)
    apply()
}

private fun EditText.applyIncognitoKeyboard(enabled: Boolean) {
    val previousImeOptions = imeOptions
    setIncognitoKeyboardEnabled(enabled)
    if (imeOptions != previousImeOptions && hasFocus()) {
        (context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).restartInput(this)
    }
}
