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

package com.duckduckgo.app.browser.nativeinput

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.view.doOnPreDraw
import androidx.core.widget.NestedScrollView
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.app.browser.R
import com.duckduckgo.app.browser.newtab.BottomUpLinearLayout
import com.duckduckgo.app.browser.newtab.CardAnchoredLinearLayout
import com.duckduckgo.app.browser.newtab.FADE_OUT_MS
import com.duckduckgo.app.browser.newtab.anchoredContentHeight
import com.duckduckgo.app.browser.newtab.isLogoCovered
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w1080dp-h2400dp-mdpi")
class NewTabPageAnchoringTest {

    private lateinit var activity: Activity
    private lateinit var root: CoordinatorLayout
    private lateinit var scrollView: NestedScrollView
    private lateinit var hatch: View
    private lateinit var hatchCard: View
    private lateinit var inputCard: View
    private lateinit var stack: BottomUpLinearLayout
    private var navBar: View? = null
    private lateinit var page: TestPage
    private lateinit var widgetView: FrameLayout
    private lateinit var coordinator: NativeInputLayoutCoordinator

    @After
    fun tearDown() {
        ShadowChoreographer.setPaused(false)
    }

    @Before
    fun setUp() {
        activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        root = CoordinatorLayout(activity)
        activity.setContentView(root)
    }

    @Test
    fun whenAnchoredThenTheNearestCardSitsTheTopLayoutsSectionSpacingAboveAPinnedInput() {
        givenNewTabPage(sectionHeight = SECTION_HEIGHT, hatchCardTopMargin = SECTION_SPACING_PX)
        // The input sits at the bottom of the root, lifted above the keyboard by translation alone.
        widgetView.translationY = -KEYBOARD_HEIGHT.toFloat()

        anchor()

        assertEquals(screenTop(widgetView) - SECTION_SPACING_PX, screenBottom(hatchCard))
        assertEquals(screenTop(hatchCard), screenBottom(page.section))
    }

    @Test
    fun whenHatchAndAppTpHangOffTheCardThenEveryGapMatchesTheTopLayout() {
        assertGapsMatchBetweenPlacements(
            pageSections = listOf(cardSection(topMargin = 45, bottomMargin = 45)),
        )
    }

    @Test
    fun whenHatchAppTpAndAMessageHangOffTheCardThenEveryGapMatchesTheTopLayout() {
        assertGapsMatchBetweenPlacements(
            pageSections = listOf(
                cardSection(topMargin = 45, bottomMargin = 45),
                cardSection(topMargin = 30, bottomMargin = 12),
            ),
        )
    }

    @Test
    fun whenCardsHangOffTheInputThenEachKeepsItsTopDownHeight() {
        // The middle card grows when offered an at-most height, as a card can when a page fills its viewport.
        val sections = listOf(
            cardSection(topMargin = 45, bottomMargin = 45),
            cardSection(topMargin = 30, bottomMargin = 12, card = RoomTakingCard(activity)),
        )
        givenNewTabPage(sectionHeight = SECTION_HEIGHT, hatchCardTopMargin = SECTION_SPACING_PX, pageSections = sections)
        page.logo.visibility = View.GONE
        val cards = listOf(hatchCard) + sections.map { (it as FrameLayout).getChildAt(0) }
        placeInputAtTop()
        val topHeights = cards.map { it.height }

        hangPageOffInputAtBottom()

        assertEquals(topHeights, cards.map { it.height })
    }

    @Test
    fun whenTheHatchIsGoneThenTheNearestSectionKeepsItsOwnGapToTheInput() {
        assertGapsMatchBetweenPlacements(
            pageSections = listOf(cardSection(topMargin = 45, bottomMargin = 45), cardSection(topMargin = 30, bottomMargin = 12)),
            withHatch = false,
        )
    }

    @Test
    fun whenTheCardMovesToTheBottomThenTheGapToTheNearestCardMatchesTheTopLayout() {
        givenNewTabPage(sectionHeight = SECTION_HEIGHT, hatchCardTopMargin = SECTION_SPACING_PX)
        // At the top the card's bounds reach below its visible surface by its shadow padding.
        inputCard.setPadding(0, 0, 0, TOP_CARD_SHADOW_PADDING)
        widgetView.layoutParams = CoordinatorLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { gravity = Gravity.TOP }
        coordinator.configureContentOffset(widgetView, isBottom = false)
        layOut()
        val topGap = screenTop(hatchCard) - (screenBottom(inputCard) - inputCard.paddingBottom)

        val topCardShadowGap = inputCard.paddingBottom
        inputCard.setPadding(0, 0, 0, 0)
        widgetView.layoutParams = CoordinatorLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { gravity = Gravity.BOTTOM }
        coordinator.moveContentOffset(widgetView, isBottom = true)
        coordinator.anchorNewTabPageToCard(anchored = true, animate = false, topCardShadowGap = topCardShadowGap)
        page.anchorToCard(anchored = true, animate = false)
        layOut()
        val bottomGap = (screenTop(inputCard) + inputCard.paddingTop) - screenBottom(hatchCard)

        assertEquals(SECTION_SPACING_PX + TOP_CARD_SHADOW_PADDING, topGap)
        assertEquals(topGap, bottomGap)
    }

    @Test
    fun whenAnchoredThenTheNearestCardsShadowIsNotClipped() {
        givenNewTabPage(sectionHeight = SECTION_HEIGHT)

        anchor(topCardShadowGap = TOP_CARD_SHADOW_PADDING)

        assertFalse(stack.clipToPadding)
        assertEquals(TOP_CARD_SHADOW_PADDING, stack.paddingBottom)
    }

    @Test
    fun whenAnInputNavBarShowsAcrossTheTopThenTheFreeSpaceStartsBelowIt() {
        givenNewTabPage(sectionHeight = SECTION_HEIGHT, navBarHeight = NAV_BAR_HEIGHT)

        anchor()

        assertEquals(screenBottom(navBar!!), screenTop(scrollView) + scrollView.paddingTop)
    }

    @Test
    fun whenOpenedOnTheComposerWithoutAnimationThenTheLogoIsDecidedOnTheFirstFrame() {
        givenNewTabPage(sectionHeight = SECTION_HEIGHT)

        anchor()

        assertTrue(page.isFloatingLogoShown)
        assertEquals(1f, logoCell().alpha)
    }

    @Test
    fun whenAnchoredContentFitsThenNothingScrollsAndTheLogoIsCentredBetweenTopBarAndCards() {
        givenNewTabPage(sectionHeight = SECTION_HEIGHT, navBarHeight = NAV_BAR_HEIGHT)

        anchor()

        assertEquals(0, scrollRange())
        assertLogoCentredAboveTheCards()
    }

    @Test
    fun whenCardsFitButLeaveNoRoomForTheLogoThenItStaysHiddenWithoutForcingAScroll() {
        givenNewTabPage(sectionHeight = 1_300)

        anchor()

        assertEquals(0, scrollRange())
        assertFalse(page.isFloatingLogoShown)
        assertEquals(0f, logoCell().alpha)
    }

    @Test
    fun whenCardsOverflowThenTheyScrollFromTheBottomAndTheLogoIsHidden() {
        givenNewTabPage(sectionHeight = 2_200, hatchCardTopMargin = SECTION_SPACING_PX)

        anchor()

        assertTrue(scrollRange() > 0)
        assertEquals(scrollRange(), scrollView.scrollY)
        assertEquals(screenTop(widgetView) - SECTION_SPACING_PX, screenBottom(hatchCard))
        assertFalse(page.isFloatingLogoShown)
    }

    @Test
    fun whenTheInputSlidesDownThenTheCardsFadeOutAppearAtTheirFinalPlacesAndFadeInOnceItLands() {
        givenNewTabPage(sectionHeight = SECTION_HEIGHT, hatchCardTopMargin = SECTION_SPACING_PX)
        placeInputAtTop()
        val cardStart = screenTop(inputCard)

        val frames = movePlacement(toBottom = true, latePinning = LATE_PINNING)
        repeat(4) { frame() }

        // The input slides through intermediate positions to where it then stays.
        val cardEnd = frames.last().cardTop
        assertTrue(frames.any { it.cardTop in (cardStart + 1) until cardEnd })
        val cardSteps = (listOf(cardStart) + frames.map { it.cardTop }).zipWithNext { before, after -> abs(after - before) }
        assertTrue("largest card step ${cardSteps.max()} of ${abs(cardEnd - cardStart)}", cardSteps.max() < abs(cardEnd - cardStart) / 2)
        assertEquals(cardEnd, screenTop(inputCard))
        // The cards never travel: they sit at their final places, hidden while the input moves, and fade in once after.
        assertFadedOutThenInOnce(frames.map { it.hatchAlpha }, frames)
        assertFadedOutThenInOnce(frames.map { it.sectionAlpha }, frames)
        assertTrue(frames.all { it.hatchTranslation == 0f })
        assertEquals(1, frames.map { it.hatchTop }.distinct().size)
        assertEquals(screenTop(inputCard) - TOP_CARD_SHADOW_PADDING - SECTION_SPACING_PX, screenBottom(hatchCard))
    }

    @Test
    fun whenTheInputSlidesDownThenTheLogoFadesInWithTheCardsAtItsFinalPlace() {
        givenNewTabPage(sectionHeight = SECTION_HEIGHT, hatchCardTopMargin = SECTION_SPACING_PX)
        placeInputAtTop()

        val frames = movePlacement(toBottom = true)

        assertFadedOutThenInOnce(frames.map { it.logoAlpha }, frames)
        assertEquals(1, frames.filter { it.logoAlpha > 0f && it.cardAtRest }.map { it.logoTop }.distinct().size)
        assertLogoCentredAboveTheCards()
    }

    @Test
    fun whenTheInputSlideRunsLongThenTheCardsAndLogoStayHiddenUntilItIsAtRestAndThenFadeInOnce() {
        givenNewTabPage(sectionHeight = SECTION_HEIGHT, hatchCardTopMargin = SECTION_SPACING_PX)
        placeInputAtTop()

        // The slide starts four frames late, so the card comes to rest at about 260ms, not 200ms.
        val frames = movePlacement(toBottom = true, cardSlideDelayFrames = 4)

        assertTrue(frames.first { it.cardAtRest && it.elapsed >= FADE_OUT_MS }.elapsed > 200)
        assertFadedOutThenInOnce(frames.map { it.hatchAlpha }, frames)
        assertFadedOutThenInOnce(frames.map { it.sectionAlpha }, frames)
        assertFadedOutThenInOnce(frames.map { it.logoAlpha }, frames)
    }

    @Test
    fun whenTheLogoWouldNotFitThenItStaysHiddenThroughThePlacementChange() {
        givenNewTabPage(sectionHeight = 1_300, hatchCardTopMargin = SECTION_SPACING_PX)
        placeInputAtTop()

        val frames = movePlacement(toBottom = true)

        assertTrue(frames.filter { it.elapsed >= FADE_OUT_MS }.all { it.logoAlpha == 0f })
        assertFalse(page.isFloatingLogoShown)
    }

    @Test
    fun whenTheInputSlidesBackUpThenTheCardsFadeOutAppearTopDownAndFadeInOnceItLands() {
        givenNewTabPage(sectionHeight = SECTION_HEIGHT, hatchCardTopMargin = SECTION_SPACING_PX)
        placeInputAtTop()
        hangPageOffInputAtBottom()

        val frames = movePlacement(toBottom = false)

        assertFadedOutThenInOnce(frames.map { it.hatchAlpha }, frames)
        assertFadedOutThenInOnce(frames.map { it.sectionAlpha }, frames)
        assertTrue(frames.all { it.hatchTranslation == 0f })
        assertEquals(1, frames.map { it.hatchTop }.distinct().size)
        assertTrue(screenTop(hatchCard) < screenTop(page.section))
    }

    @Test
    fun whenTheInputSlidesDownThenTheLogoFadesOutWhereItWasTopDown() {
        givenNewTabPage(sectionHeight = SECTION_HEIGHT, hatchCardTopMargin = SECTION_SPACING_PX)
        placeInputAtTop()
        val topDownTop = screenTop(page.logo)

        val frames = movePlacement(toBottom = true)

        val landing = frames.indexOfFirst { it.cardAtRest && it.elapsed >= FADE_OUT_MS }
        val fadingOut = frames.take(landing).filter { it.logoAlpha > 0f }
        assertTrue(fadingOut.isNotEmpty())
        assertTrue(fadingOut.all { it.logoTop == topDownTop })
    }

    @Test
    fun whenTheHiddenLogoIsLeftBehindAsTheInputSlidesBackUpThenItNeverShowsBeforeTheInputLands() {
        givenNewTabPage(sectionHeight = 1_300, hatchCardTopMargin = SECTION_SPACING_PX)
        placeInputAtTop()
        hangPageOffInputAtBottom()
        assertFalse(page.isFloatingLogoShown)

        val frames = movePlacement(toBottom = false)

        val landing = frames.indexOfFirst { it.cardAtRest && it.elapsed >= FADE_OUT_MS }
        assertTrue(frames.take(landing).all { it.logoAlpha == 0f })
        assertEquals(1f, frames.last().logoAlpha)
        assertEquals(0f, logoCell().translationY)
    }

    @Test
    fun whenTheShownLogoIsLeftBehindAsTheInputSlidesBackUpThenItFadesOutWhereItFloated() {
        givenNewTabPage(sectionHeight = SECTION_HEIGHT, hatchCardTopMargin = SECTION_SPACING_PX)
        placeInputAtTop()
        hangPageOffInputAtBottom()
        assertLogoCentredAboveTheCards()
        val floatedTop = screenTop(page.logo)

        val frames = movePlacement(toBottom = false)

        val landing = frames.indexOfFirst { it.cardAtRest && it.elapsed >= FADE_OUT_MS }
        val fadingOut = frames.take(landing).filter { it.logoAlpha > 0f }
        assertTrue(fadingOut.isNotEmpty())
        assertTrue(fadingOut.all { it.logoTop == floatedTop })
        assertFadedOutThenInOnce(frames.map { it.logoAlpha }, frames)
        assertEquals(0f, logoCell().translationY)
    }

    @Test
    fun whenThePlacementChangesWithoutAnimationThenEverythingShowsInPlaceAtOnce() {
        givenNewTabPage(sectionHeight = SECTION_HEIGHT, hatchCardTopMargin = SECTION_SPACING_PX)

        anchor()

        assertEquals(1f, hatch.alpha)
        assertEquals(1f, page.section.alpha)
        assertEquals(1f, logoCell().alpha)
        assertEquals(screenTop(widgetView) - SECTION_SPACING_PX, screenBottom(hatchCard))
    }

    /**
     * Hidden from the fade-out's end until the input has landed, never coming back while it moves, then back to full
     * exactly once.
     */
    private fun assertFadedOutThenInOnce(alphas: List<Float>, frames: List<PlacementFrame>) {
        val landing = frames.indexOfFirst { it.cardAtRest && it.elapsed >= FADE_OUT_MS }
        assertTrue(alphas.take(landing).zipWithNext().all { (before, after) -> after <= before })
        // Out for as long as the card moves, however long that is.
        assertTrue(frames.indices.filter { frames[it].elapsed >= FADE_OUT_MS && !frames[it].cardAtRest }.all { alphas[it] == 0f })
        assertTrue(alphas.drop(landing).zipWithNext().all { (before, after) -> after >= before })
        assertEquals(1f, alphas.last())
    }

    private data class PlacementFrame(
        val elapsed: Long,
        val cardAtRest: Boolean,
        val cardTop: Int,
        val hatchTop: Int,
        val hatchTranslation: Float,
        val hatchAlpha: Float,
        val sectionAlpha: Float,
        val logoTop: Int,
        val logoAlpha: Float,
    )

    /**
     * Moves the input to the bottom (or back to the top) the way the manager does, frame by frame: the card slides with
     * the real animator, and the page and its sections change placement with animation. With [latePinning] the input
     * starts pinned off its final place and is corrected a frame later. Returns each drawn frame until the fades end.
     */
    private fun movePlacement(toBottom: Boolean, latePinning: Float = 0f, cardSlideDelayFrames: Int = 0): List<PlacementFrame> {
        val frames = mutableListOf<PlacementFrame>()
        var start = -1L
        var lastRecorded = -1L
        val recorder = ViewTreeObserver.OnPreDrawListener {
            val now = SystemClock.uptimeMillis()
            if (start < 0) start = now
            if (isDrawingFrame && now != lastRecorded) {
                lastRecorded = now
                frames += PlacementFrame(
                    elapsed = now - start,
                    cardAtRest = inputCard.translationY == 0f,
                    cardTop = screenTop(inputCard),
                    hatchTop = screenTop(hatchCard),
                    hatchTranslation = hatch.translationY,
                    hatchAlpha = hatch.alpha,
                    sectionAlpha = page.section.alpha,
                    logoTop = screenTop(page.logo),
                    logoAlpha = logoCell().alpha,
                )
            }
            true
        }
        // The looper would otherwise run animation frames back to back; each frame is driven by hand here.
        ShadowChoreographer.setPaused(true)
        val cardStart = screenTop(inputCard)
        val topCardShadowGap = if (toBottom) inputCard.paddingBottom else 0
        inputCard.setPadding(0, 0, 0, if (toBottom) 0 else TOP_CARD_SHADOW_PADDING)
        val gravity = if (toBottom) Gravity.BOTTOM else Gravity.TOP
        widgetView.layoutParams = CoordinatorLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { this.gravity = gravity }
        widgetView.translationY = -latePinning
        coordinator.anchorNewTabPageToCard(anchored = toBottom, animate = true, topCardShadowGap = topCardShadowGap)
        page.anchorToCard(anchored = toBottom, animate = true)
        coordinator.moveContentOffset(widgetView, isBottom = toBottom)
        val startCardSlide = {
            RealNativeInputAnimator().animateCardSlide(inputCard, cardStart - (screenTop(inputCard) - inputCard.translationY))
        }
        // Held where it was until its slide starts, as the card is while the slide waits.
        if (cardSlideDelayFrames > 0) inputCard.translationY = cardStart - screenTop(inputCard).toFloat()
        if (cardSlideDelayFrames == 0) widgetView.doOnPreDraw { startCardSlide() }
        layoutFrame()
        widgetView.translationY = 0f
        // Added after the slide's and the fades' own listeners, so each frame is recorded as drawn.
        root.viewTreeObserver.addOnPreDrawListener(recorder)
        repeat(PLACEMENT_FRAMES) { index ->
            if (cardSlideDelayFrames > 0 && index == cardSlideDelayFrames - 1) {
                inputCard.translationY = 0f
                widgetView.doOnPreDraw { startCardSlide() }
            }
            layoutFrame()
        }
        root.viewTreeObserver.removeOnPreDrawListener(recorder)
        ShadowChoreographer.setPaused(false)
        return frames
    }

    @Test
    fun whenTheLogoShowsThenNoAncestorBelowTheScrollViewClipsIt() {
        givenNewTabPage(sectionHeight = SECTION_HEIGHT)

        anchor()

        val visible = Rect()
        assertTrue(page.isFloatingLogoShown)
        assertTrue(page.logo.getGlobalVisibleRect(visible))
        assertEquals(page.logo.height, visible.height())
        assertFalse(page.clipChildren)
        assertFalse(stack.clipChildren)
        assertFalse((page.parent as ViewGroup).clipChildren)
    }

    @Test
    fun whenAnchoringEndsThenTheAncestorsClipAgain() {
        givenNewTabPage(sectionHeight = SECTION_HEIGHT)
        anchor()

        coordinator.anchorNewTabPageToCard(anchored = false, animate = false)
        page.anchorToCard(anchored = false, animate = false)
        layOut()

        assertTrue(page.clipChildren)
        assertTrue(stack.clipChildren)
        assertTrue((page.parent as ViewGroup).clipChildren)
    }

    @Test
    fun whenTheKeyboardMovesTheInputThenTheLogoHidesOnceAndRecentresOnceSettled() {
        givenNewTabPage(sectionHeight = SECTION_HEIGHT)
        anchor()
        assertTrue(page.isFloatingLogoShown)

        // Read on every pre-draw, after the page's own, so a decision taken and undone within one step is still seen.
        val shown = mutableListOf<Boolean>()
        root.viewTreeObserver.addOnPreDrawListener {
            shown += page.isFloatingLogoShown
            true
        }

        widgetView.translationY = -KEYBOARD_HEIGHT.toFloat()
        repeat(KEYBOARD_SETTLE_FRAMES) { frame() }

        // Hidden while things move, then shown again once they settle, never toggled a second time.
        assertEquals(
            listOf(true, false, true),
            (listOf(true) + shown).fold(emptyList<Boolean>()) { runs, it -> if (runs.lastOrNull() == it) runs else runs + it },
        )
        assertEquals(1f, logoCell().alpha)
        assertLogoCentredAboveTheCards()
    }

    @Test
    fun whenCardsScrollThenTheLogoStaysStill() {
        givenNewTabPage(sectionHeight = 2_200)
        anchor()
        val logoTop = screenTop(page.logo)

        scrollView.scrollTo(0, 0)
        layOut()

        assertEquals(logoTop, screenTop(page.logo))
    }

    @Test
    fun whenAnchoringEndsThenThePageAndTheLogoReturnTopDown() {
        givenNewTabPage(sectionHeight = 2_200)
        anchor()

        coordinator.anchorNewTabPageToCard(anchored = false, animate = false)
        page.anchorToCard(anchored = false, animate = false)
        layOut()

        assertEquals(screenTop(scrollView), screenTop(hatch))
        assertFalse(scrollView.isFillViewport)
        assertTrue(stack.clipToPadding)
        assertEquals(0, stack.paddingBottom)
        assertEquals(0f, logoCell().translationY)
        assertEquals(1f, logoCell().alpha)
    }

    @Test
    fun whenPageNeedsItsHeightThenOnlyItsSectionsCount() {
        assertEquals(10 + 20 + 300, anchoredContentHeight(10, 20, listOf(100, 200)))
    }

    @Test
    fun whenTheLogoDoesNotFitBetweenTopBarAndCardsThenItIsCovered() {
        assertTrue(isLogoCovered(freeTop = 100f, stackTop = 599f, logoHeight = 500))
        assertFalse(isLogoCovered(freeTop = 100f, stackTop = 600f, logoHeight = 500))
    }

    @Test
    fun whenTopChromeOverlapsThePageThenOnlyTheOverlapIsInset() {
        assertEquals(150, anchoredContentTopInset(topChromeBottomInWindow = 270, viewTopInWindow = 120))
        assertEquals(0, anchoredContentTopInset(topChromeBottomInWindow = 270, viewTopInWindow = 310))
        assertEquals(0, anchoredContentTopInset(topChromeBottomInWindow = null, viewTopInWindow = 310))
    }

    private fun assertLogoCentredAboveTheCards() {
        val freeTop = screenTop(scrollView) + scrollView.paddingTop
        val freeBottom = screenTop(page.section)
        val expected = freeTop + (freeBottom - freeTop - LOGO_HEIGHT) / 2
        assertTrue("logo at ${screenTop(page.logo)}, expected $expected", abs(screenTop(page.logo) - expected) <= 1)
        assertTrue(page.isFloatingLogoShown)
    }

    private fun anchor(topCardShadowGap: Int = 0) {
        coordinator.configureContentOffset(widgetView, isBottom = true)
        coordinator.anchorNewTabPageToCard(anchored = true, animate = false, topCardShadowGap = topCardShadowGap)
        page.anchorToCard(anchored = true, animate = false)
        layOut()
    }

    private fun frame() {
        root.requestLayout()
        // Just under one frame interval, so each step runs a single frame's traversal.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(FRAME_MS - 1))
        root.viewTreeObserver.dispatchOnPreDraw()
    }

    // One vsync: pending posts run, then a single layout pass and pre-draw, as on device while things animate.
    private fun layoutFrame() {
        shadowOf(Looper.getMainLooper()).idle()
        ShadowSystemClock.advanceBy(Duration.ofMillis(FRAME_MS))
        root.measure(
            View.MeasureSpec.makeMeasureSpec(root.width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(root.height, View.MeasureSpec.EXACTLY),
        )
        root.layout(root.left, root.top, root.right, root.bottom)
        root.viewTreeObserver.dispatchOnGlobalLayout()
        // As the view root does, views that asked for layout during that pass (padding set from a layout listener) get
        // another pass in the same frame.
        repeat(2) {
            // A request made mid-layout leaves the root's own flag cleared; the view root would re-run its requesters.
            root.forceLayout()
            root.measure(
                View.MeasureSpec.makeMeasureSpec(root.width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(root.height, View.MeasureSpec.EXACTLY),
            )
            root.layout(root.left, root.top, root.right, root.bottom)
            root.viewTreeObserver.dispatchOnGlobalLayout()
        }
        isDrawingFrame = true
        root.viewTreeObserver.dispatchOnPreDraw()
        isDrawingFrame = false
    }

    // Set only while a hand-driven frame draws, so frames are recorded after their layout passes, as the view root runs them.
    private var isDrawingFrame = false

    private fun logoCell(): View = page.logo.parent as View

    /**
     * Lays the same page out with the input at the top, then hanging off it at the bottom, and checks each pair of
     * neighbouring cards, and the input and its nearest card, are as far apart in both, by their visible edges.
     */
    private fun assertGapsMatchBetweenPlacements(pageSections: List<View>, withHatch: Boolean = true) {
        givenNewTabPage(sectionHeight = SECTION_HEIGHT, hatchCardTopMargin = SECTION_SPACING_PX, pageSections = pageSections)
        if (!withHatch) hatch.visibility = View.GONE
        // As when cards push the logo out top-down; it floats outside the stack at the bottom anyway.
        page.logo.visibility = View.GONE
        val cardsTopDown = listOfNotNull(hatchCard.takeIf { withHatch }) + pageSections.map { (it as FrameLayout).getChildAt(0) }

        placeInputAtTop()
        val topGaps = listOf(screenTop(cardsTopDown.first()) - (screenBottom(inputCard) - inputCard.paddingBottom)) +
            cardsTopDown.zipWithNext { above, below -> screenTop(below) - screenBottom(above) }
        val topHeights = cardsTopDown.map { it.height }

        hangPageOffInputAtBottom()
        assertEquals(topHeights, cardsTopDown.map { it.height })
        val bottomGaps = listOf((screenTop(inputCard) + inputCard.paddingTop) - screenBottom(cardsTopDown.first())) +
            cardsTopDown.zipWithNext { nearer, farther -> screenTop(nearer) - screenBottom(farther) }

        assertEquals(topGaps, bottomGaps)
    }

    /** The input at the top, its card's bounds reaching below its visible surface by its shadow padding. */
    private fun placeInputAtTop() {
        inputCard.setPadding(0, 0, 0, TOP_CARD_SHADOW_PADDING)
        widgetView.layoutParams = CoordinatorLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { gravity = Gravity.TOP }
        coordinator.configureContentOffset(widgetView, isBottom = false)
        layOut()
    }

    /** The input moved to the bottom, as the manager does it, with the page hanging off it. */
    private fun hangPageOffInputAtBottom() {
        val topCardShadowGap = inputCard.paddingBottom
        inputCard.setPadding(0, 0, 0, 0)
        widgetView.layoutParams = CoordinatorLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { gravity = Gravity.BOTTOM }
        coordinator.moveContentOffset(widgetView, isBottom = true)
        coordinator.anchorNewTabPageToCard(anchored = true, animate = false, topCardShadowGap = topCardShadowGap)
        page.anchorToCard(anchored = true, animate = false)
        layOut()
    }

    /** A view that, like a card stretching into offered room, measures taller when given an at-most height. */
    private class RoomTakingCard(context: Context) : View(context) {
        init {
            background = ColorDrawable(Color.WHITE)
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val extra = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.AT_MOST) ROOM_TAKEN else 0
            setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), SECTION_HEIGHT + extra)
        }
    }

    /** A section like the New Tab Page's: a wrapper whose card (it draws a background) carries the section's margins. */
    private fun cardSection(
        topMargin: Int,
        bottomMargin: Int,
        card: View = View(activity).apply { background = ColorDrawable(Color.WHITE) },
    ): View = FrameLayout(activity).apply {
        addView(
            card,
            FrameLayout.LayoutParams(MATCH_PARENT, if (card is RoomTakingCard) WRAP_CONTENT else SECTION_HEIGHT).apply {
                this.topMargin = topMargin
                this.bottomMargin = bottomMargin
            },
        )
    }

    private fun scrollRange(): Int = maxOf(
        0,
        scrollView.getChildAt(0).height - (scrollView.height - scrollView.paddingTop - scrollView.paddingBottom),
    )

    private fun givenNewTabPage(
        sectionHeight: Int,
        navBarHeight: Int? = null,
        hatchCardTopMargin: Int = 0,
        pageSections: List<View>? = null,
    ) {
        page = TestPage(activity, sectionHeight, pageSections)
        // Like the return hatch: a wrapper whose card carries the section spacing as its top margin.
        hatchCard = View(activity).apply { background = ColorDrawable(Color.WHITE) }
        hatch = FrameLayout(activity).apply {
            addView(hatchCard, FrameLayout.LayoutParams(MATCH_PARENT, HATCH_HEIGHT).apply { topMargin = hatchCardTopMargin })
        }
        stack = BottomUpLinearLayout(activity).apply {
            id = R.id.newTabRootLayout
            orientation = LinearLayout.VERTICAL
            addView(hatch, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(
                FrameLayout(activity).apply {
                    id = R.id.newTabContainerLayout
                    addView(page, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
                },
                LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT),
            )
        }
        scrollView = NestedScrollView(activity).apply {
            id = R.id.newTabContainerScrollView
            addView(stack)
        }
        root.addView(
            FrameLayout(activity).apply {
                id = R.id.newTabPage
                addView(scrollView, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            },
            CoordinatorLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT),
        )
        widgetView = FrameLayout(activity).apply {
            id = R.id.inputModeRoot
            inputCard = View(activity).apply { id = R.id.inputModeWidgetCard }
            addView(inputCard, FrameLayout.LayoutParams(MATCH_PARENT, CARD_HEIGHT))
        }
        root.addView(widgetView, CoordinatorLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { gravity = Gravity.BOTTOM })
        navBar = navBarHeight?.let { height ->
            View(activity).apply { id = R.id.inputModeWidgetNavLayout }.also {
                root.addView(it, CoordinatorLayout.LayoutParams(MATCH_PARENT, height).apply { gravity = Gravity.TOP })
            }
        }
        coordinator = NativeInputLayoutCoordinator(root, mock(), recalculateContentPaddingOnTabSwitch = true)
        layOut()
    }

    private fun layOut() {
        repeat(4) { frame() }
    }

    private fun screenTop(view: View): Int = IntArray(2).also { view.getLocationInWindow(it) }[1]

    private fun screenBottom(view: View): Int = screenTop(view) + view.height

    /** A page with one section and a logo floating above it, like the New Tab Page. */
    private class TestPage(context: Context, sectionHeight: Int, pageSections: List<View>?) : CardAnchoredLinearLayout(context) {
        private val sections = pageSections ?: listOf(View(context))
        val section = sections.first()
        val logo = View(context)
        private val logoCell = FrameLayout(context)

        init {
            orientation = VERTICAL
            logoCell.addView(logo, FrameLayout.LayoutParams(LOGO_HEIGHT, LOGO_HEIGHT).apply { topMargin = LOGO_TOP_MARGIN })
            addView(logoCell, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            sections.forEach { addView(it, LayoutParams(MATCH_PARENT, if (pageSections == null) sectionHeight else WRAP_CONTENT)) }
        }

        // Top-down order, which is also nearest-the-card first when stacked bottom-up.
        override fun sectionsBottomUp(): List<View> = sections

        override fun floatingLogo(): FloatingLogo = FloatingLogo(cell = logoCell, logo = logo)

        override fun pinnedToTop(): List<View> = emptyList()
    }

    private companion object {
        const val KEYBOARD_SETTLE_FRAMES = 12
        const val SECTION_SPACING_PX = 66
        const val KEYBOARD_HEIGHT = 900
        const val CARD_HEIGHT = 400
        const val HATCH_HEIGHT = 166
        const val SECTION_HEIGHT = 180
        const val LOGO_HEIGHT = 495
        const val LOGO_TOP_MARGIN = 407
        const val NAV_BAR_HEIGHT = 154
        const val TOP_CARD_SHADOW_PADDING = 20
        const val ROOM_TAKEN = 48
        const val LATE_PINNING = 180f

        // Comfortably past a late-starting slide and the fade-in after it at one frame per step.
        const val PLACEMENT_FRAMES = 32
        const val FRAME_MS = 16L
    }
}
