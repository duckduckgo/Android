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

package com.duckduckgo.app.browser.tabs.transition

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import kotlin.math.max
import kotlin.math.roundToInt

data class SwitcherOpenCapture(
    val tabId: String,
    val window: Bitmap,
    val page: Rect,
    val cardPreview: Bitmap?,
)

fun cardPreviewFrom(
    window: Bitmap,
    page: Rect,
    cardHeightPx: Int,
): Bitmap? {
    if (page.isEmpty || !Rect(0, 0, window.width, window.height).contains(page)) return null
    val crop = Bitmap.createBitmap(window, page.left, page.top, page.width(), page.height())
    val width = (page.width() * cardHeightPx.toFloat() / page.height()).roundToInt().coerceAtLeast(1)
    return crop.scale(width, cardHeightPx, filter = true)
}

fun cardPreviewFitted(
    window: Bitmap,
    page: Rect,
    width: Int,
    height: Int,
    cornerRadius: Float,
): Bitmap {
    val source = cardSourceRect(page, width, height)
    return createBitmap(width, height).also {
        val canvas = Canvas(it)
        canvas.clipPath(Path().apply { addRoundRect(0f, 0f, width.toFloat(), height.toFloat(), cornerRadius, cornerRadius, Path.Direction.CW) })
        canvas.drawBitmap(window, source, Rect(0, 0, width, height), Paint(Paint.FILTER_BITMAP_FLAG))
    }
}

internal fun cardSourceRect(
    page: Rect,
    width: Int,
    height: Int,
): Rect {
    val scale = max(width.toFloat() / page.width(), height.toFloat() / page.height())
    val sourceWidth = width / scale
    val sourceLeft = page.exactCenterX() - sourceWidth / 2f
    return Rect(
        sourceLeft.roundToInt(),
        page.top,
        (sourceLeft + sourceWidth).roundToInt(),
        page.top + (height / scale).roundToInt(),
    ).apply { intersect(page) }
}
