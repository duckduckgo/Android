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

package com.duckduckgo.app.tabs.ui.transition

import android.graphics.RectF
import kotlin.math.max

data class ZoomFrame(
    val pageRect: RectF,
    val clip: RectF,
    val cornerRadius: Float,
    val backdropAlpha: Float,
    val revealAlpha: Float,
)

fun landingRect(
    cardPreview: RectF,
    pageWidth: Int,
    pageHeight: Int,
): RectF {
    val scale = max(cardPreview.width() / pageWidth, cardPreview.height() / pageHeight)
    val halfWidth = pageWidth * scale / 2f
    return RectF(
        cardPreview.centerX() - halfWidth,
        cardPreview.top,
        cardPreview.centerX() + halfWidth,
        cardPreview.top + pageHeight * scale,
    )
}

fun zoomFrame(
    progress: Float,
    from: RectF,
    to: RectF,
    clipTo: RectF,
    endCornerRadius: Float,
): ZoomFrame {
    val height = lerp(from.height(), to.height(), progress)
    val width = if (from.height() > 0f) height * from.width() / from.height() else lerp(from.width(), to.width(), progress)
    val centerX = lerp(from.centerX(), to.centerX(), progress)
    val centerY = lerp(from.centerY(), to.centerY(), progress)
    return ZoomFrame(
        pageRect = RectF(centerX - width / 2f, centerY - height / 2f, centerX + width / 2f, centerY + height / 2f),
        clip = RectF(
            lerp(from.left, clipTo.left, progress),
            lerp(from.top, clipTo.top, progress),
            lerp(from.right, clipTo.right, progress),
            lerp(from.bottom, clipTo.bottom, progress),
        ),
        cornerRadius = lerp(0f, endCornerRadius, progress),
        backdropAlpha = 1f - (progress / BACKDROP_FADE_END).coerceIn(0f, 1f),
        revealAlpha = ((progress - REVEAL_START) / (1f - REVEAL_START)).coerceIn(0f, 1f),
    )
}

private fun lerp(
    from: Float,
    to: Float,
    progress: Float,
): Float = from + (to - from) * progress

private const val BACKDROP_FADE_END = 0.4f
private const val REVEAL_START = 0.2f
