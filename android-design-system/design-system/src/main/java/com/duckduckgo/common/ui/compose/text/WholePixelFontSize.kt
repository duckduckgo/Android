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

package com.duckduckgo.common.ui.compose.text

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import kotlin.math.roundToInt

/**
 * The font size a TextView uses for this text appearance size, which it rounds to whole pixels.
 *
 * At some font scales the conversion from px to sp and back loses a fraction and lands just under the whole pixel, where the glyphs are
 * measured a size smaller. The nudge keeps it on or just above the pixel.
 */
internal fun Density.wholePixelFontSize(fontSize: TextUnit): TextUnit = (fontSize.toPx().roundToInt() + ROUND_TRIP_NUDGE_PX).toSp()

private const val ROUND_TRIP_NUDGE_PX = 0.001f
