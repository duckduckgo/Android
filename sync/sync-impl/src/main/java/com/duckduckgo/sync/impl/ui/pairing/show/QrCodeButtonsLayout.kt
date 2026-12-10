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

package com.duckduckgo.sync.impl.ui.pairing.show

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import androidx.core.view.children
import androidx.core.view.isVisible
import com.duckduckgo.common.ui.view.toPx

class QrCodeButtonsLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : ViewGroup(context, attrs, defStyleAttr) {
    private val sideBySideGap = 8.toPx(context)
    private var isStacked = false

    var isStackForced = false
        set(value) {
            if (field != value) {
                field = value
                requestLayout()
            }
        }

    override fun onMeasure(
        widthMeasureSpec: Int,
        heightMeasureSpec: Int,
    ) {
        val buttons = visibleButtons()
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val contentWidth = width - paddingLeft - paddingRight
        val sideBySideWidth = if (buttons.isEmpty()) contentWidth else (contentWidth - sideBySideGap * (buttons.size - 1)) / buttons.size

        isStacked = isStackForced || buttons.any { it.singleLineWidth() > sideBySideWidth }
        val contentHeight = if (isStacked) {
            measureStacked(buttons, contentWidth)
        } else {
            measureSideBySide(buttons, sideBySideWidth)
        }
        setMeasuredDimension(width, resolveSize(contentHeight + paddingTop + paddingBottom, heightMeasureSpec))
    }

    override fun onLayout(
        changed: Boolean,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
    ) {
        val buttons = visibleButtons()
        if (isStacked) {
            layoutStacked(buttons)
        } else {
            layoutSideBySide(if (layoutDirection == LAYOUT_DIRECTION_RTL) buttons.asReversed() else buttons)
        }
    }

    private fun measureSideBySide(
        buttons: List<View>,
        buttonWidth: Int,
    ): Int {
        buttons.forEach { it.measure(exactly(buttonWidth), unspecified()) }
        val maxHeight = buttons.maxOfOrNull { it.measuredHeight } ?: 0
        buttons.forEach { it.measure(exactly(buttonWidth), exactly(maxHeight)) }
        return maxHeight
    }

    private fun layoutSideBySide(buttons: List<View>) {
        var x = paddingLeft
        buttons.forEach { button ->
            button.layout(x, paddingTop, x + button.measuredWidth, paddingTop + button.measuredHeight)
            x += button.measuredWidth + sideBySideGap
        }
    }

    private fun measureStacked(
        buttons: List<View>,
        buttonWidth: Int,
    ): Int {
        buttons.forEach { it.measure(exactly(buttonWidth), unspecified()) }
        return buttons.sumOf { it.measuredHeight }
    }

    private fun layoutStacked(buttons: List<View>) {
        var y = paddingTop
        buttons.forEach { button ->
            button.layout(paddingLeft, y, paddingLeft + button.measuredWidth, y + button.measuredHeight)
            y += button.measuredHeight
        }
    }

    private fun visibleButtons(): List<View> = children.filter { it.isVisible }.toList()

    private fun View.singleLineWidth(): Int {
        measure(unspecified(), unspecified())
        return measuredWidth
    }

    private fun exactly(size: Int) = MeasureSpec.makeMeasureSpec(size, MeasureSpec.EXACTLY)

    private fun unspecified() = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
}
