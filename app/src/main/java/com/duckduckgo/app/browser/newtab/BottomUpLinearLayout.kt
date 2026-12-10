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

package com.duckduckgo.app.browser.newtab

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.MarginLayoutParams
import android.widget.LinearLayout
import androidx.core.view.isGone

/**
 * A vertical [LinearLayout] that can stack its children upward from its bottom edge, first child lowest, mirroring
 * the usual top-down order. The New Tab Page uses it to hang its sections off an input card at the bottom while each
 * section keeps its distance to the input. Children are only laid out differently, never removed or reordered, so their
 * views and state stay as they are.
 */
class BottomUpLinearLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : LinearLayout(context, attrs) {

    var isStackedFromBottom: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            requestLayout()
        }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        if (!isStackedFromBottom || orientation != VERTICAL) {
            super.onLayout(changed, l, t, r, b)
            return
        }
        val children = (0 until childCount).map(::getChildAt)
        val tops = stackTopsUpward(bottom = b - t - paddingBottom, slotHeightsBottomUp = children.map { it.slotHeight() })
        children.forEachIndexed { index, child -> child.layoutInSlot(slotTop = tops[index], left = paddingLeft) }
        children.forEach { it.mirrorSpacingInSlot() }
    }
}

/** Tops of the slots stacked upward from [bottom], listed nearest-the-bottom first. */
internal fun stackTopsUpward(bottom: Int, slotHeightsBottomUp: List<Int>): List<Int> {
    var edge = bottom
    return slotHeightsBottomUp.map { height ->
        edge -= height
        edge
    }
}

/** Vertical space a child takes in a stack: nothing when gone, else its height and vertical margins. */
internal fun View.slotHeight(): Int {
    if (isGone) return 0
    val margins = layoutParams as? MarginLayoutParams
    return measuredHeight + (margins?.topMargin ?: 0) + (margins?.bottomMargin ?: 0)
}

/**
 * Swaps the space above and below a laid-out child's visible content within its slot. Top-down, each section's
 * spacing lives at its own edges (a card's top margin, an inset above its card); stacked bottom-up the neighbours
 * swap sides, so swapping each section's leading and trailing space keeps every pair exactly as far apart as top-down,
 * and keeps the nearest section as far from the input as it was from the input top-down.
 */
internal fun View.mirrorSpacingInSlot() {
    val shift = mirroredSpacingShift(leading = leadingSpace() ?: return, trailing = trailingSpace() ?: return)
    if (shift != 0) offsetTopAndBottom(shift)
}

/** How far to move a section within its slot so its [leading] (above) and [trailing] (below) space trade places. */
internal fun mirroredSpacingShift(leading: Int, trailing: Int): Int = trailing - leading

private fun View.leadingSpace(): Int? {
    val content = visibleContentSpan() ?: return null
    return ((layoutParams as? MarginLayoutParams)?.topMargin ?: 0) + content.first
}

private fun View.trailingSpace(): Int? {
    val content = visibleContentSpan() ?: return null
    return ((layoutParams as? MarginLayoutParams)?.bottomMargin ?: 0) + (height - content.second)
}

/**
 * Top and bottom, within this view, of what it visibly draws: the first view with a background or elevation found by
 * following lone visible children down from this one. Null when that isn't clear-cut (gone, empty, several children),
 * in which case the section's spacing is left as it is.
 */
private fun View.visibleContentSpan(): Pair<Int, Int>? {
    if (isGone || height == 0) return null
    var view: View = this
    var offset = 0
    while (true) {
        if (view.background != null || view.elevation > 0f) return offset to offset + view.height
        val group = view as? ViewGroup ?: return null
        val only = (0 until group.childCount).map(group::getChildAt).filter { it.visibility == View.VISIBLE }.singleOrNull()
            ?: return null
        offset += only.top
        view = only
    }
}

/** Lays a child out with its slot's top at [slotTop], honouring its margins. */
internal fun View.layoutInSlot(slotTop: Int, left: Int) {
    if (isGone) return
    val margins = layoutParams as? MarginLayoutParams
    val childLeft = left + (margins?.leftMargin ?: 0)
    val childTop = slotTop + (margins?.topMargin ?: 0)
    layout(childLeft, childTop, childLeft + measuredWidth, childTop + measuredHeight)
}
