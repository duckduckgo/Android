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
import android.view.ViewTreeObserver
import android.view.animation.AnimationUtils
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.core.widget.NestedScrollView
import com.duckduckgo.app.browser.nativeinput.exactWindowTop

/**
 * A vertical [LinearLayout] whose sections can hang off an input card below it. While anchored, the
 * [sectionsBottomUp] stack upward from its bottom edge, and its height counts only them, so a scroll view around it
 * overflows, and scrolls, only when the sections themselves don't fit.
 *
 * The [floatingLogo] is no part of that stack. It stays in this view, so its visibility and animation keep a single
 * owner, but each frame it is translated to the centre of the empty area on screen: from the top of the scrolling
 * ancestor's visible area, right below the top bar, to the top of the stacked sections. That cancels out scrolling, so
 * it reads as a still layer behind the sections. When the card moves to or from here, the sections and the logo are laid
 * out at their new places at once and fade out and back in around the card's slide ([PlacementFade]). Otherwise the
 * logo hides while things move (the keyboard, a scroll) and shows again once they settle, only if it fits above the
 * sections. Children keep their order in the tree.
 */
abstract class CardAnchoredLinearLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0,
) : LinearLayout(context, attrs, defStyle) {

    init {
        orientation = VERTICAL
    }

    /** A direct child [cell] holding the [logo] that floats above the stack. */
    data class FloatingLogo(val cell: View, val logo: View)

    var isAnchoredToCard: Boolean = false
        private set

    /** Whether the floating logo is meant to show: it fits above the sections and nothing is moving. */
    internal var isFloatingLogoShown: Boolean = false
        private set

    // The stack's top within this view, from the last anchored layout.
    private var stackTop = 0
    private var floatingCell: View? = null
    private var logoDecided = false
    private var isMoving = false
    private var restoreAncestorClipping: (() -> Unit)? = null
    private var lastFrame: LogoFrame? = null
    private var lastFrameTime = -1L
    private var heldCell: View? = null
    private var heldCellTop = 0f
    private val placeLogoEachFrame = ViewTreeObserver.OnPreDrawListener {
        holdCellWhileItFadesOut()
        placeFloatingLogo()
        true
    }

    /** Direct children in the stack, nearest the card first. */
    protected abstract fun sectionsBottomUp(): List<View>

    /** The logo above the stack, or null when it is part of the stack. */
    protected abstract fun floatingLogo(): FloatingLogo?

    /** Direct children left at the top, outside the stack and the logo. */
    protected abstract fun pinnedToTop(): List<View>

    /**
     * Hangs the sections off the card, or lets them go. With [animate] the card is about to slide, so the sections and
     * the logo fade out and back in around it at their new places; the logo comes back only if it fits there. Without,
     * everything shows in its new place at once.
     */
    fun anchorToCard(anchored: Boolean, animate: Boolean) {
        if (anchored == isAnchoredToCard) return
        val logoCell = floatingLogo()?.cell
        isAnchoredToCard = anchored
        val animated = animate && isLaidOut
        releaseFloatingCell(restore = !animated || floatingCell !== logoCell)
        restoreAncestorClipping?.invoke()
        restoreAncestorClipping = null
        val fading = sectionsBottomUp() + listOfNotNull(logoCell)
        if (animated) {
            sectionsBottomUp().forEach { PlacementFade.start(it) }
            if (logoCell != null) {
                heldCell = logoCell
                heldCellTop = exactWindowTop(logoCell)
                fadeLogoThroughPlacementChange(logoCell, anchored)
            }
        } else {
            heldCell = null
            fading.forEach { PlacementFade.cancel(it) }
        }
        requestLayout()
    }

    // Anchored, the logo comes back only if it fits above the sections where they now rest; at the top it is the page's
    // own logo again, whose visibility the page decides.
    private fun fadeLogoThroughPlacementChange(cell: View, anchored: Boolean) {
        if (!anchored) {
            PlacementFade.start(cell)
            return
        }
        PlacementFade.start(
            cell,
            comesBack = { lastFrame?.let(::fitsAboveStack) == true },
            onLanded = { shown ->
                isFloatingLogoShown = shown
                logoDecided = true
                isMoving = false
            },
        )
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.addOnPreDrawListener(placeLogoEachFrame)
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnPreDrawListener(placeLogoEachFrame)
        // The ancestors outlive this page (it can be recreated); they clip again until a page unclips them on attach.
        restoreAncestorClipping?.invoke()
        restoreAncestorClipping = null
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        if (!isAnchoredToCard) return
        measureSectionsAsTopDown(widthMeasureSpec)
        if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY) return
        val needed = anchoredContentHeight(
            paddingTop = paddingTop,
            paddingBottom = paddingBottom,
            sectionSlotHeights = sectionsBottomUp().map { it.slotHeight() },
        )
        setMeasuredDimension(measuredWidthAndState, resolveSize(maxOf(needed, suggestedMinimumHeight), heightMeasureSpec))
    }

    /**
     * Top-down the page sits in a scroll view and its sections are measured with no height limit. Anchored, the page
     * fills the viewport, which hands them an at-most height instead, and some (a card stretching into the room it is
     * offered) come out taller. Measuring them as top-down keeps each section exactly its top-down size.
     */
    private fun measureSectionsAsTopDown(widthMeasureSpec: Int) {
        val unboundedHeight = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        sectionsBottomUp().filterNot { it.isGone }.forEach { section ->
            val params = section.layoutParams
            val margins = params as? MarginLayoutParams
            val horizontalSpace = paddingLeft + paddingRight + (margins?.leftMargin ?: 0) + (margins?.rightMargin ?: 0)
            section.measure(
                getChildMeasureSpec(widthMeasureSpec, horizontalSpace, params.width),
                getChildMeasureSpec(unboundedHeight, 0, params.height),
            )
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        if (!isAnchoredToCard) {
            super.onLayout(changed, l, t, r, b)
            return
        }
        val sections = sectionsBottomUp()
        val stackBottom = b - t - paddingBottom
        val tops = stackTopsUpward(bottom = stackBottom, slotHeightsBottomUp = sections.map { it.slotHeight() })
        sections.forEachIndexed { index, section -> section.layoutInSlot(slotTop = tops[index], left = paddingLeft) }
        sections.forEach { it.mirrorSpacingInSlot() }
        stackTop = tops.lastOrNull() ?: stackBottom
        pinnedToTop().forEach { it.layoutInSlot(slotTop = paddingTop, left = paddingLeft) }
        floatingLogo()?.cell?.layoutInSlot(slotTop = paddingTop, left = paddingLeft)
    }

    private fun placeFloatingLogo() {
        if (!isAnchoredToCard) return
        val floating = floatingLogo()
        if (floatingCell != null && floating?.cell !== floatingCell) releaseFloatingCell()
        floating ?: return
        floatingCell = floating.cell
        val scroller = scrollingAncestor() ?: return
        if (restoreAncestorClipping == null) restoreAncestorClipping = unclipAncestorsBelow(scroller)
        val freeTop = exactWindowTop(scroller) + scroller.paddingTop
        // Several pre-draw passes can run for one frame; motion is judged once per frame.
        val frameTime = AnimationUtils.currentAnimationTimeMillis()
        if (frameTime == lastFrameTime) return
        lastFrameTime = frameTime

        val cell = floating.cell
        val logo = floating.logo
        val frame = LogoFrame(
            freeTop = freeTop,
            stackTop = stackTopOnScreen(),
            logoHeight = logo.height,
            viewportHeight = scroller.height,
            pageTop = exactWindowTop(this),
            pageHeight = height,
        )
        val logoTop = centredTop(top = frame.freeTop, bottom = frame.stackTop, height = frame.logoHeight)
        // Measured from the page, not the cell, so the cell's own (sub-pixel) translation can't feed back into it.
        val translation = logoTop - (exactWindowTop(this) + cell.top + logo.top)
        if (cell !== heldCell && cell.translationY != translation) cell.translationY = translation

        val previous = lastFrame
        lastFrame = frame
        // Around a placement change the fade decides; the logo only keeps its place meanwhile.
        if (PlacementFade.isFading(cell)) return
        when {
            !logoDecided && !isMoving -> {
                logoDecided = true
                showLogo(cell, show = fitsAboveStack(frame), animate = false)
            }
            (previous != null && previous != frame) || isAnythingAnimating() -> {
                isMoving = true
                if (isFloatingLogoShown) showLogo(cell, show = false, animate = true)
                // Keeps frames coming until the positions hold still, so the logo gets its decision.
                postInvalidateOnAnimation()
            }
            isMoving -> {
                // The first still frame decides.
                isMoving = false
                logoDecided = true
                if (fitsAboveStack(frame)) showLogo(cell, show = true, animate = true)
            }
        }
    }

    private fun holdCellWhileItFadesOut() {
        val cell = heldCell ?: return
        if (PlacementFade.isFading(cell) && ViewFade.target(cell) == 0f) {
            cell.translationY += heldCellTop - exactWindowTop(cell)
            return
        }
        heldCell = null
        if (!isAnchoredToCard) cell.translationY = 0f
    }

    private fun fitsAboveStack(frame: LogoFrame): Boolean =
        !isLogoCovered(freeTop = frame.freeTop, stackTop = frame.stackTop, logoHeight = frame.logoHeight)

    private fun showLogo(cell: View, show: Boolean, animate: Boolean) {
        isFloatingLogoShown = show
        val alpha = if (show) 1f else 0f
        if (animate) ViewFade.fadeTo(cell, alpha, LOGO_FADE_MS, interpolator = ViewFade.EASED) else ViewFade.snap(cell, alpha)
    }

    private fun releaseFloatingCell(restore: Boolean = true) {
        floatingCell?.takeIf { restore }?.let { cell ->
            cell.translationY = 0f
            ViewFade.snap(cell, 1f)
        }
        floatingCell = null
        isFloatingLogoShown = false
        logoDecided = false
        isMoving = false
        lastFrame = null
        lastFrameTime = -1L
    }

    /** The scroll view the page sits in; its visible area, right below the top bar, is the logo's free space. */
    private fun scrollingAncestor(): View? {
        var ancestor = parent as? View
        while (ancestor != null && ancestor !is NestedScrollView && ancestor !is ScrollView) ancestor = ancestor.parent as? View
        return ancestor
    }

    /**
     * The logo is drawn where the free space is, which can lie outside this page's bounds, or its container's, while
     * they are still reflowing. Only the scroll view, which bounds the free space, may clip it, so the views in between
     * stop clipping while anchored and get their own setting back afterwards.
     */
    private fun unclipAncestorsBelow(scroller: View): () -> Unit {
        val unclipped = generateSequence(this as ViewGroup) { it.parent as? ViewGroup }
            .takeWhile { it !== scroller }
            .filter { it.clipChildren }
            .toList()
        unclipped.forEach { it.clipChildren = false }
        return { unclipped.forEach { it.clipChildren = true } }
    }

    /**
     * Motion the positions don't show yet: a layout transition still reflowing the page around the input (its content
     * offset), anywhere from this page up to the window.
     */
    private fun isAnythingAnimating(): Boolean =
        generateSequence(this as View) { it.parent as? View }.any { (it as? ViewGroup)?.layoutTransition?.isRunning == true }

    /** On-screen top of the topmost stacked section, or this view's bottom (the cards below it) without one. */
    private fun stackTopOnScreen(): Float =
        sectionsBottomUp().filter { it.isVisible && it.height > 0 }.minOfOrNull { exactWindowTop(it) }
            ?: (exactWindowTop(this) + height)

    private data class LogoFrame(
        val freeTop: Float,
        val stackTop: Float,
        val logoHeight: Int,
        val viewportHeight: Int,
        val pageTop: Float,
        val pageHeight: Int,
    )

    private companion object {
        const val LOGO_FADE_MS = 100L
    }
}

/** Height a card-anchored page needs: its padding and its stacked sections. The floating logo takes none. */
internal fun anchoredContentHeight(paddingTop: Int, paddingBottom: Int, sectionSlotHeights: List<Int>): Int =
    paddingTop + paddingBottom + sectionSlotHeights.sum()

/** Top that centres something [height] tall between [top] and [bottom], held at [top] when it doesn't fit. */
internal fun centredTop(top: Float, bottom: Float, height: Int): Float = maxOf(top, top + (bottom - top - height) / 2)

/** The floating logo stays hidden when it doesn't fit between the top bar and the stacked sections. */
internal fun isLogoCovered(freeTop: Float, stackTop: Float, logoHeight: Int): Boolean = stackTop - freeTop < logoHeight
