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

import android.animation.LayoutTransition
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.MarginLayoutParams
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import com.duckduckgo.app.browser.R

class NativeInputLayoutCoordinator(
    private val rootView: ViewGroup,
    private val omnibarState: OmnibarState,
    private val recalculateContentPaddingOnTabSwitch: Boolean,
) {
    private data class Padding(val left: Int, val top: Int, val right: Int, val bottom: Int)

    private fun View.snapshotPadding() = Padding(paddingLeft, paddingTop, paddingRight, paddingBottom)

    private var pendingContentLayoutTransition: Pair<ViewGroup, LayoutTransition>? = null

    /** Set in [configureContentOffset]; invoked per-frame from the enter/exit animators. */
    private var widgetAnimationFrameHandler: ((card: View) -> Unit)? = null

    /**
     * While true the [configureContentOffset] layout listener no-ops. Set by the manager around
     * animateEnter/animateExit so their setup phase doesn't snap the offset to an intermediate state;
     * [onWidgetAnimationFrame] drives the offset during the animation instead.
     */
    private var isWidgetAnimating: Boolean = false

    private var navBarInsetPx: Int = 0
    private var reapplyContentOffset: (() -> Unit)? = null

    /** Restores content targets to the padding snapshotted in [configureContentOffset]. */
    private var resetContentOffset: (() -> Unit)? = null
    private var reapplyAutocompleteOffset: (() -> Unit)? = null
    private var clearForcedBottomTranslationListeners: (() -> Unit)? = null
    private var clearAutocompleteLayoutResources: (() -> Unit)? = null
    private var clearContentOffsetResources: (() -> Unit)? = null

    // The content-reflow LayoutTransition is suspended while a per-frame content-offset drive is running
    // (nav bar slide or widget exit) so that drive is the only thing moving the content. Captured on suspend.
    private var contentTransitionGroup: ViewGroup? = null
    private var suspendedContentTransition: LayoutTransition? = null
    private var isContentReflowSuspended: Boolean = false
    private var isReflowSuspendRequested: Boolean = false
    private var isImeAnimating: Boolean = false

    fun buildWidgetLayoutParams(isBottom: Boolean, topInsetPx: Int = 0): ViewGroup.LayoutParams {
        return CoordinatorLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
            gravity = if (isBottom) Gravity.BOTTOM else Gravity.TOP
            // In top mode the persistent nav bar occupies the top strip, so offset the widget below it
            // instead of overlapping. Bottom mode sits at the bottom and needs no offset.
            topMargin = if (isBottom) 0 else topInsetPx
        }
    }

    fun buildNavBarLayoutParams(heightPx: Int): ViewGroup.LayoutParams {
        return CoordinatorLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            heightPx,
        ).apply {
            gravity = Gravity.TOP
        }
    }

    fun configureNewChatHints(widgetView: View, hintsView: View) {
        val spacing = rootView.resources.getDimensionPixelSize(com.duckduckgo.mobile.android.R.dimen.keyline_2)
        hintsView.layoutParams = CoordinatorLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.BOTTOM
        }
        // The input root is raised and opaque; matching its Z keeps the chips (added later) drawn on top of it.
        hintsView.elevation = widgetView.elevation
        hintsView.translationZ = widgetView.translationZ
        val card = widgetView.findViewById<View>(R.id.inputModeWidgetCard)
        val preDrawListener = ViewTreeObserver.OnPreDrawListener {
            if (!hintsView.isVisible) return@OnPreDrawListener true
            val targetBottom = widgetView.top + widgetView.translationY + card.topWithin(widgetView) - spacing
            hintsView.translationY = targetBottom - hintsView.bottom
            hintsView.alpha = if (card.isShown) widgetView.alpha * card.alpha else 0f
            true
        }
        var observer: ViewTreeObserver? = null
        hintsView.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                observer = v.viewTreeObserver.also { it.addOnPreDrawListener(preDrawListener) }
            }

            override fun onViewDetachedFromWindow(v: View) {
                observer?.takeIf { it.isAlive }?.removeOnPreDrawListener(preDrawListener)
                observer = null
            }
        })
    }

    private fun View.topWithin(ancestor: View): Float {
        var offset = 0f
        var view: View = this
        while (view !== ancestor) {
            offset += view.top + view.translationY
            view = view.parent as? View ?: break
        }
        return offset
    }

    private var isChatSuggestionsShown: Boolean = false

    fun setChatSuggestionsShown(shown: Boolean) {
        if (isChatSuggestionsShown == shown) return
        isChatSuggestionsShown = shown
        reapplyAutocompleteOffset?.invoke()
    }

    fun configureAutocompleteLayout(widgetView: View, isBottom: Boolean) {
        val autoCompleteList = rootView.findViewById<View?>(R.id.autoCompleteSuggestionsList) ?: return
        val focusedView = rootView.findViewById<View?>(R.id.focusedView)
        val returnHatch = rootView.findViewById<View?>(R.id.newTabReturnHatchView)
        val baseTopMargin = (autoCompleteList.layoutParams as? MarginLayoutParams)?.topMargin ?: 0

        // In duck.ai mode the legacy AppBar stays visible; float overlays over it so AppBar
        // behavior/elevation doesn't push or cover them. Restored when the widget is removed.
        val restoreFloats: List<() -> Unit> = if (omnibarState.isDuckAiMode()) {
            listOfNotNull(autoCompleteList, focusedView).map { it.floatOverLegacyOmnibar() }
        } else {
            emptyList()
        }

        // Keep widget above the (possibly raised) overlay views.
        val baseElevation = maxOf(autoCompleteList.elevation, focusedView?.elevation ?: 0f)
        val targetElevation = baseElevation + widgetView.resources.displayMetrics.density
        widgetView.elevation = maxOf(widgetView.elevation, targetElevation)
        widgetView.bringToFront()

        val targets =
            buildList {
                add(autoCompleteList to autoCompleteList.snapshotPadding())
                focusedView?.let { add(it to it.snapshotPadding()) }
            }
        fun applyPadding(deltaTop: Int, deltaBottom: Int) {
            targets.forEach { (view, padding) ->
                val newTop = padding.top + deltaTop
                val newBottom = padding.bottom + deltaBottom
                // Only post requestLayout when padding actually changed to avoid extra layout passes in steady state
                if (view.paddingTop != newTop || view.paddingBottom != newBottom) {
                    view.setPadding(padding.left, newTop, padding.right, newBottom)
                    // Force RecyclerView to reposition items after padding changes during widget enter animation
                    view.post { view.requestLayout() }
                }
            }
        }

        // The margin the list's current top was laid out with. The requested margin can be ahead of it until the next layout,
        // and subtracting that one from a stale top makes the clearance flip between values on every frame.
        var laidOutExtra = 0
        val laidOutExtraTracker = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            laidOutExtra = ((autoCompleteList.layoutParams as? MarginLayoutParams)?.topMargin ?: baseTopMargin) - baseTopMargin
        }
        autoCompleteList.addOnLayoutChangeListener(laidOutExtraTracker)

        fun applyTopMargin(extra: Int) {
            val params = autoCompleteList.layoutParams as? MarginLayoutParams ?: return
            if (params.topMargin != baseTopMargin + extra) {
                params.topMargin = baseTopMargin + extra
                autoCompleteList.layoutParams = params
            }
        }

        // The list is opaque, so padding can't reveal the return hatch beneath it; the recent chats list starts below it instead,
        // with a gap matching the card's top margin so its shadow isn't cut off.
        fun hatchClearance(): Int {
            val hatch = returnHatch?.takeIf { isChatSuggestionsShown && it.isShown && it.height > 0 } ?: return 0
            val listParent = autoCompleteList.parent as? View ?: return 0
            val hatchGap = rootView.resources.getDimensionPixelSize(com.duckduckgo.mobile.android.R.dimen.keyline_4)
            val hatchLocation = IntArray(2).also { hatch.getLocationInWindow(it) }
            val parentLocation = IntArray(2).also { listParent.getLocationInWindow(it) }
            return maxOf(0, hatchLocation[1] + hatch.height + hatchGap - parentLocation[1] - (autoCompleteList.top - laidOutExtra))
        }

        fun applyForWidgetPosition() {
            applyTopMargin(hatchClearance())
            // Top mode uses the widget's on-screen bottom (layout bottom + translationY): the nav bar hide
            // rides the widget up via translationY (a render transform, not a layout change), so .bottom
            // alone would offset for the old nav-bar-shown position and leave a gap the size of the nav bar.
            // Bottom mode's nav bar doesn't ride the widget, so its offset stays layout-based.
            val topOffset = autocompleteTopOffset(isBottom, widgetView.bottom + widgetView.translationY.toInt(), autoCompleteList.top, navBarInsetPx)
            val bottomOffset = autocompleteBottomOffset(isBottom, autoCompleteList.bottom, widgetView.top)
            applyPadding(deltaTop = topOffset, deltaBottom = bottomOffset)
        }

        reapplyAutocompleteOffset = { applyForWidgetPosition() }
        widgetView.post { applyForWidgetPosition() }
        val layoutListener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            applyForWidgetPosition()
        }
        // The NTP reflow (content padding, LayoutTransition margins and translations on its scroll view) moves the hatch
        // without a layout change on any view we listen to, so the clearance is checked before every frame instead.
        val hatchTracker = ViewTreeObserver.OnPreDrawListener {
            applyTopMargin(hatchClearance())
            true
        }
        fun addListeners() {
            widgetView.addOnLayoutChangeListener(layoutListener)
            autoCompleteList.addOnLayoutChangeListener(layoutListener)
            focusedView?.addOnLayoutChangeListener(layoutListener)
            autoCompleteList.viewTreeObserver.apply {
                removeOnPreDrawListener(hatchTracker)
                addOnPreDrawListener(hatchTracker)
            }
        }
        fun removeListeners() {
            widgetView.removeOnLayoutChangeListener(layoutListener)
            autoCompleteList.removeOnLayoutChangeListener(layoutListener)
            focusedView?.removeOnLayoutChangeListener(layoutListener)
            autoCompleteList.viewTreeObserver.takeIf { it.isAlive }?.removeOnPreDrawListener(hatchTracker)
        }
        addListeners()
        val attachListener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                if (recalculateContentPaddingOnTabSwitch) {
                    addListeners()
                    v.post { if (v.isAttachedToWindow) applyForWidgetPosition() }
                }
            }

            override fun onViewDetachedFromWindow(v: View) {
                if (recalculateContentPaddingOnTabSwitch) {
                    removeListeners()
                } else {
                    clearAutocompleteLayoutResources?.invoke()
                }
            }
        }
        clearAutocompleteLayoutResources = {
            removeListeners()
            applyPadding(deltaTop = 0, deltaBottom = 0)
            applyTopMargin(0)
            autoCompleteList.removeOnLayoutChangeListener(laidOutExtraTracker)
            reapplyAutocompleteOffset = null
            restoreFloats.forEach { it() }
            widgetView.removeOnAttachStateChangeListener(attachListener)
            clearAutocompleteLayoutResources = null
        }
        widgetView.addOnAttachStateChangeListener(attachListener)
    }

    // Clears the CoordinatorLayout behavior and raises elevation so the view floats over
    // the legacy AppBar. Returns a lambda that restores the previous state.
    private fun View.floatOverLegacyOmnibar(): () -> Unit {
        val previousBehavior = (layoutParams as? CoordinatorLayout.LayoutParams)?.behavior
        val previousElevation = elevation
        val raisedElevation = resources.getDimension(com.duckduckgo.mobile.android.R.dimen.omnibarFloatElevation)
        updateLayoutParams<CoordinatorLayout.LayoutParams> { behavior = null }
        elevation = maxOf(elevation, raisedElevation)
        return {
            updateLayoutParams<CoordinatorLayout.LayoutParams> { behavior = previousBehavior }
            elevation = previousElevation
        }
    }

    fun configureContentOffset(widgetView: View, isBottom: Boolean, navBarInsetPx: Int = 0) {
        this.navBarInsetPx = navBarInsetPx
        data class Target(val view: View, val basePadding: Padding, val restorePadding: Padding = basePadding)

        // Drop any prior session's applied inset before snapshotting. Otherwise a leftover top/bottom
        // padding (incomplete close, or ShowKeyboard → showNativeInput after a tab swipe) becomes the
        // new baseline and stacks on every reopen.
        resetContentOffset?.invoke()
        clearNtpScrollArtifacts()

        val newTabContent: View? = rootView.findViewById<View?>(R.id.newTabPage)
            ?: rootView.findViewById(R.id.includeNewBrowserTab)
        // newTabPage has no XML padding — any top/bottom here is from a prior offset session. Zero it
        // so the snapshot can't inherit a dirty baseline.
        newTabContent?.setPadding(newTabContent.paddingLeft, 0, newTabContent.paddingRight, 0)

        // With the widget at the bottom the offset is the absolute overlap, so browserLayout's bottom padding
        // (set by BottomOmnibarBrowserContainerLayoutBehavior) is dropped for the session. The behavior only
        // reacts to omnibar changes, so it can't re-apply it on close: hand the original back on reset.
        val browserLayout = rootView.findViewById<View?>(R.id.browserLayout)
        val browserRestorePadding = browserLayout?.snapshotPadding()
        if (isBottom && browserLayout != null) {
            browserLayout.setPadding(browserLayout.paddingLeft, browserLayout.paddingTop, browserLayout.paddingRight, 0)
        }

        val targets =
            listOfNotNull(browserLayout, newTabContent).map { view ->
                val base = view.snapshotPadding()
                Target(view, base, restorePadding = browserRestorePadding.takeIf { view === browserLayout } ?: base)
            }
        if (targets.isEmpty()) return
        val anchor = widgetView.findViewById(R.id.inputModeWidgetCard) ?: widgetView
        val footer = widgetView.findViewById<View?>(R.id.nativeInputFooter)

        // Cached once: isLogoOnlyContent runs on every layout pass and findViewById walks the tree.
        // Safe to cache (they inflate with newTabContent); live visibility/height are read each pass.
        val ddgLogoView = rootView.findViewById<View?>(R.id.ddgLogo)
        val returnHatchView = rootView.findViewById<View?>(R.id.newTabReturnHatchView)
        // NTP content that renders above the logo and must clear the widget. Checked by height, not
        // visibility: these containers stay attached and collapse to zero height when empty.
        val nonLogoContentViews = listOfNotNull(
            rootView.findViewById(R.id.appTrackingProtectionStateView),
            rootView.findViewById(R.id.indonesiaNewTabSectionView),
            rootView.findViewById(R.id.messageCta),
        )
        // CTA bubbles live inside newTabContent and must clear the widget, so a visible one
        // overrides the logo-only suppression below.
        val onboardingCtaViews = listOfNotNull(
            rootView.findViewById(R.id.brandDesignDialogScrollView),
        )

        // Animate content reflow when the widget toggles Search ↔ DuckAI. Staged here but only assigned
        // once the enter animation completes (enableContentLayoutTransition); otherwise per-frame
        // setPadding during the enter would spawn CHANGING animators and the content would lag the widget.
        val ntpGroup = newTabContent as? ViewGroup
        val previousNtpTransition = ntpGroup?.layoutTransition
        // Fresh session: reset any stale nav bar slide bookkeeping and track this NTP group as the reflow
        // transition owner so begin/endNavBarSlide can suspend it.
        contentTransitionGroup = ntpGroup
        isContentReflowSuspended = false
        isReflowSuspendRequested = false
        suspendedContentTransition = null
        syncContentReflow()
        if (ntpGroup != null) {
            pendingContentLayoutTransition =
                ntpGroup to
                LayoutTransition().apply {
                    disableTransitionType(LayoutTransition.APPEARING)
                    disableTransitionType(LayoutTransition.DISAPPEARING)
                    disableTransitionType(LayoutTransition.CHANGE_APPEARING)
                    disableTransitionType(LayoutTransition.CHANGE_DISAPPEARING)
                    enableTransitionType(LayoutTransition.CHANGING)
                    setDuration(RealNativeInputAnimator.ANIMATION_DURATION_MS)
                    setAnimateParentHierarchy(false)
                }
        }

        fun applyPadding(view: View, padding: Padding, deltaTop: Int, deltaBottom: Int) {
            val newTop = padding.top + deltaTop
            val newBottom = padding.bottom + deltaBottom
            if (view.paddingTop == newTop && view.paddingBottom == newBottom) return
            view.setPadding(padding.left, newTop, padding.right, newBottom)
            // Force a layout pass for children (e.g. WebView) that cache their measured size and
            // otherwise leave a gap until the next user interaction.
            view.post { view.requestLayout() }
        }

        fun isLogoOnlyContent(view: View): Boolean {
            if (view != newTabContent) return false
            val logoVisible = ddgLogoView?.visibility == View.VISIBLE
            val hatchHeightPx = returnHatchView?.height ?: 0
            val onboardingCtaVisible = onboardingCtaViews.any { it.isVisible }
            val sectionsVisible = nonLogoContentViews.any { it.isVisible && it.height > 0 }
            return isLogoOnly(logoVisible, hatchHeightPx, onboardingCtaVisible, sectionsVisible)
        }

        fun computeDeltaTop(view: View, anchorBottomInWindow: Int): Int {
            val logoOnly = isLogoOnlyContent(view)
            val widgetTopOffsetPx = if (!logoOnly && !isBottom) {
                val viewLocation = IntArray(2).also { view.getLocationInWindow(it) }
                anchorBottomInWindow - viewLocation[1]
            } else {
                0
            }
            return contentTopInset(isBottom, logoOnly, this@NativeInputLayoutCoordinator.navBarInsetPx, widgetTopOffsetPx)
        }

        fun computeDeltaBottom(view: View, anchorTopInWindow: Int): Int {
            if (!isBottom) return 0
            val viewLocation = IntArray(2).also { view.getLocationInWindow(it) }
            val viewBottomInWindow = viewLocation[1] + view.height
            return maxOf(0, viewBottomInWindow - anchorTopInWindow)
        }

        fun applyOffsetWithBottom(anchorTopInWindow: Int, anchorBottomInWindow: Int) {
            targets.forEach { target ->
                val deltaTop = computeDeltaTop(target.view, anchorBottomInWindow)
                val deltaBottom = computeDeltaBottom(target.view, anchorTopInWindow)
                applyPadding(target.view, target.basePadding, deltaTop, deltaBottom)
            }
        }

        fun visibleFooterExtent(anchorBottomInWindow: Int): Int {
            val visibleFooter = footer?.takeIf { it.isVisible } ?: return 0
            val footerLocation = IntArray(2).also { visibleFooter.getLocationInWindow(it) }
            val footerGapBelow = (visibleFooter.layoutParams as? MarginLayoutParams)?.bottomMargin ?: 0
            return maxOf(0, footerLocation[1] + visibleFooter.height + footerGapBelow - anchorBottomInWindow)
        }

        fun applyOffset() {
            if (!widgetView.isShown) {
                targets.forEach { applyPadding(it.view, it.restorePadding, deltaTop = 0, deltaBottom = 0) }
                clearNtpScrollArtifacts()
                return
            }
            val anchorLocation = IntArray(2).also { anchor.getLocationInWindow(it) }
            val widgetTopInWindow = IntArray(2).also { widgetView.getLocationInWindow(it) }[1]
            val widgetBottomInWindow = anchorLocation[1] + anchor.height
            val anchorBottomInWindow = contentAnchorBottom(
                isBottom = isBottom,
                widgetBottomInWindow = widgetBottomInWindow,
                visibleFooterExtent = visibleFooterExtent(widgetBottomInWindow),
            )
            applyOffsetWithBottom(anchorTopInWindow = widgetTopInWindow, anchorBottomInWindow = anchorBottomInWindow)
        }

        // Called from the animators' onUpdate before the layout pass. Projects the card's visual bottom
        // from the values the animator just wrote (layoutParams + translation) so this setPadding and the
        // card's requestLayout coalesce into one pass — content tracks the widget in the same frame.
        widgetAnimationFrameHandler = lambda@{ card ->
            if (!widgetView.isShown) return@lambda
            val parent = card.parent as? View ?: return@lambda
            val params = card.layoutParams as? FrameLayout.LayoutParams
            if (params == null) {
                // Layout params don't carry position info we can project — fall back to reading
                // the anchor's actual position for this frame.
                applyOffset()
                return@lambda
            }
            val parentLocation = IntArray(2).also { parent.getLocationInWindow(it) }
            val cardVisualTopInWindow = parentLocation[1] + params.topMargin + card.translationY.toInt()
            val cardVisualBottomInWindow = contentAnchorBottom(
                isBottom = isBottom,
                widgetBottomInWindow = cardVisualTopInWindow + params.height,
                visibleFooterExtent = visibleFooterExtent(cardVisualTopInWindow + params.height),
            )
            applyOffsetWithBottom(anchorTopInWindow = cardVisualTopInWindow, anchorBottomInWindow = cardVisualBottomInWindow)
        }

        reapplyContentOffset = { applyOffset() }
        resetContentOffset = {
            targets.forEach { applyPadding(it.view, it.restorePadding, deltaTop = 0, deltaBottom = 0) }
            clearNtpScrollArtifacts()
        }
        widgetView.post { applyOffset() }
        val layoutListener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (isWidgetAnimating) return@OnLayoutChangeListener
            applyOffset()
        }

        // Some offset inputs change without moving rootView/widgetView (hatch height, logo visibility,
        // NTP reflow), which the per-view listeners miss. The window-shared viewTreeObserver fires on
        // every global layout pass — broad by design; kept cheap via the isWidgetAnimating skip and
        // no-op applyPadding. Needed in both modes: bottom mode's nav bar top inset also flips with
        // logo-only transitions (hatch/RMF/AppTP banner appearing).
        val globalLayoutListener = ViewTreeObserver.OnGlobalLayoutListener {
            if (isWidgetAnimating) return@OnGlobalLayoutListener
            applyOffset()
        }

        // In order to avoid leaking the globalLayoutListener, keep a reference to the observer
        // that we used to register the listener on and unregister from it on detach.
        // When recalculating on tab switch, it's only registered while the NTP content is attached.
        // A detached view returns a temporary observer, so registering then and again when the
        // widget re-attaches would leave a copy that's never removed from the temporary observer.
        var ntpObserver: ViewTreeObserver? = null

        fun addListeners() {
            widgetView.addOnLayoutChangeListener(layoutListener)
            rootView.addOnLayoutChangeListener(layoutListener)
            if (newTabContent != null && (!recalculateContentPaddingOnTabSwitch || newTabContent.isAttachedToWindow)) {
                ntpObserver = newTabContent.viewTreeObserver.also {
                    it.addOnGlobalLayoutListener(globalLayoutListener)
                }
            }
        }
        fun removeListeners() {
            widgetView.removeOnLayoutChangeListener(layoutListener)
            rootView.removeOnLayoutChangeListener(layoutListener)
            ntpObserver?.takeIf { it.isAlive }?.removeOnGlobalLayoutListener(globalLayoutListener)
            ntpObserver = null
        }
        addListeners()
        val attachListener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                if (recalculateContentPaddingOnTabSwitch) {
                    addListeners()
                    v.post { if (v.isAttachedToWindow) applyOffset() }
                }
            }

            override fun onViewDetachedFromWindow(v: View) {
                if (recalculateContentPaddingOnTabSwitch) {
                    removeListeners()
                } else {
                    clearContentOffsetResources?.invoke()
                }
            }
        }
        clearContentOffsetResources = {
            removeListeners()
            ntpGroup?.layoutTransition = previousNtpTransition
            pendingContentLayoutTransition = null
            widgetAnimationFrameHandler = null
            reapplyContentOffset = null
            resetContentOffset = null
            isWidgetAnimating = false
            contentTransitionGroup = null
            suspendedContentTransition = null
            isContentReflowSuspended = false
            isReflowSuspendRequested = false
            targets.forEach { target ->
                applyPadding(target.view, target.restorePadding, deltaTop = 0, deltaBottom = 0)
            }
            clearNtpScrollArtifacts()
            widgetView.removeOnAttachStateChangeListener(attachListener)
            clearContentOffsetResources = null
        }
        widgetView.addOnAttachStateChangeListener(attachListener)
    }

    /**
     * LayoutTransition CHANGING (Search ↔ Duck.ai reflow) can leave temporary margins/translations on
     * [R.id.newTabContainerScrollView]. Clear them whenever we restore the content baseline so tab-swipe
     * reopen cycles can't accumulate a growing gap above the NTP content.
     */
    private fun clearNtpScrollArtifacts() {
        val scrollView = rootView.findViewById<View?>(R.id.newTabContainerScrollView) ?: return
        val lp = scrollView.layoutParams as? ViewGroup.MarginLayoutParams
        if (lp != null && (lp.topMargin != 0 || lp.bottomMargin != 0 || lp.leftMargin != 0 || lp.rightMargin != 0)) {
            lp.setMargins(0, 0, 0, 0)
            scrollView.layoutParams = lp
        }
        if (scrollView.translationX != 0f) scrollView.translationX = 0f
        if (scrollView.translationY != 0f) scrollView.translationY = 0f
    }

    /**
     * Must be invoked when the widget is removed from the root view. Restores the padding, floated
     * overlays and reflow transition that [configureAutocompleteLayout] and
     * [configureContentOffset] set up for it.
     */
    fun onWidgetRemoved() {
        if (recalculateContentPaddingOnTabSwitch) {
            clearAutocompleteLayoutResources?.invoke()
            clearContentOffsetResources?.invoke()
        }
    }

    /**
     * Around a nav bar show/hide slide (widget stays open): silence the layout listeners and suspend the
     * content-reflow transition so the per-frame [updateNavBarInset] drive moves the content in lock-step
     * with the bar. Paired with [endNavBarSlide]; both idempotent, so a rapid re-toggle that cancels the
     * previous slide stays suspended until the last slide ends. [configureContentOffset]/[onWidgetRemoved] reset it.
     */
    fun beginNavBarSlide() {
        isWidgetAnimating = true
        suspendContentReflow()
    }

    /**
     * Ends a [beginNavBarSlide] session. Resumes content reflow but leaves [isWidgetAnimating] alone —
     * the slide may run alongside enter/exit, which owns that flag until its own complete/cancel.
     * Callers that solely own the session (mid-session show/hide) should clear it after this returns.
     */
    fun endNavBarSlide() {
        resumeContentReflow()
    }

    /**
     * Suspends the content-reflow [LayoutTransition] so a per-frame content-offset drive (nav bar slide or
     * widget exit) moves the content instantly, instead of the transition animating each change on its own
     * clock and lagging the driver. Idempotent; paired with [resumeContentReflow].
     */
    fun suspendContentReflow() {
        isReflowSuspendRequested = true
        syncContentReflow()
    }

    /**
     * Ends a [suspendContentReflow]. Reflow stays suspended while the keyboard is still animating
     * ([setImeAnimating]), so the keyboard ending can't re-enable it mid-exit and vice versa.
     */
    fun resumeContentReflow() {
        isReflowSuspendRequested = false
        syncContentReflow()
    }

    fun setImeAnimating(animating: Boolean) {
        isImeAnimating = animating
        syncContentReflow()
    }

    /**
     * Single writer of the suspended state: the transition is parked while either a [suspendContentReflow] caller
     * or the keyboard needs it off, and only reinstalled once both have ended. Called without a group (no widget attached)
     * it no-ops; the next [configureContentOffset] re-applies the current reasons to the new group.
     */
    private fun syncContentReflow() {
        val suspend = isReflowSuspendRequested || isImeAnimating
        if (suspend == isContentReflowSuspended) return
        val group = contentTransitionGroup ?: return
        isContentReflowSuspended = suspend
        if (suspend) {
            suspendedContentTransition = group.layoutTransition
            group.layoutTransition = null
        } else {
            group.layoutTransition = suspendedContentTransition
            suspendedContentTransition = null
        }
    }

    /**
     * Instantly restores content padding to the [configureContentOffset] baseline. Call while the
     * content-reflow transition is suspended (e.g. exit teardown) so a [LayoutTransition] can't race
     * the reset and leave stale top padding after the omnibar returns.
     */
    fun resetContentOffsetToBase() {
        resetContentOffset?.invoke()
    }

    fun updateNavBarInset(px: Int) {
        navBarInsetPx = px
        reapplyContentOffset?.invoke()
        // Recompute the autocomplete offset too: the nav bar toggle rides the widget via translationY,
        // which fires no layout listener, so this is the only signal that the widget's screen edges moved.
        reapplyAutocompleteOffset?.invoke()
    }

    fun onWidgetAnimationFrame(card: View) {
        widgetAnimationFrameHandler?.invoke(card)
    }

    fun setWidgetAnimating(animating: Boolean) {
        isWidgetAnimating = animating
    }

    fun enableContentLayoutTransition() {
        val (ntpGroup, transition) = pendingContentLayoutTransition ?: return
        // The enter often completes while the keyboard is still opening; hand it to the resume rather than install it mid-suspension.
        if (isContentReflowSuspended) suspendedContentTransition = transition else ntpGroup.layoutTransition = transition
        pendingContentLayoutTransition = null
    }

    fun applyForcedBottomTranslation(widgetView: View, isBottom: Boolean) {
        clearForcedBottomTranslationListeners?.invoke()
        clearForcedBottomTranslationListeners = null
        val shouldForce = isBottom && !omnibarState.isOmnibarBottom()
        if (!shouldForce) {
            // Only reset bottom-anchored widgets. A top-anchored widget's translationY is owned by the
            // nav bar visibility — the widget rides up by the nav bar height when the bar hides — so
            // zeroing it here (this runs a frame after attach) would clobber that ride-up and leave a
            // gap under the top chrome when reopening with prefilled text.
            if (isBottom) widgetView.translationY = 0f
            return
        }
        fun applyOffset() {
            // Before the first layout there is no bottom to measure, and translating by the full root
            // height would throw the host off screen.
            if (widgetView.bottom == 0) return
            val gap = maxOf(0, rootView.height - widgetView.bottom)
            if (widgetView.translationY != gap.toFloat()) {
                widgetView.translationY = gap.toFloat()
            }
        }
        applyOffset()
        val layoutListener =
            View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                applyOffset()
            }
        // Both views matter: the root resizes when the keyboard hides, and the host is re-laid out a
        // frame later. Listening to the root alone measured the gap against the host's pre-resize
        // bottom and left the input parked below the screen.
        if (widgetView.isAttachedToWindow) {
            rootView.addOnLayoutChangeListener(layoutListener)
            widgetView.addOnLayoutChangeListener(layoutListener)
        }
        val attachListener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                rootView.addOnLayoutChangeListener(layoutListener)
                v.addOnLayoutChangeListener(layoutListener)
                applyOffset()
            }

            override fun onViewDetachedFromWindow(v: View) {
                rootView.removeOnLayoutChangeListener(layoutListener)
                v.removeOnLayoutChangeListener(layoutListener)
            }
        }
        widgetView.addOnAttachStateChangeListener(attachListener)
        clearForcedBottomTranslationListeners = {
            rootView.removeOnLayoutChangeListener(layoutListener)
            widgetView.removeOnLayoutChangeListener(layoutListener)
            widgetView.removeOnAttachStateChangeListener(attachListener)
        }
    }
}

/**
 * Whether the new-tab page shows only the dax logo. When true the content is NOT offset below the widget
 * so the logo stays centered (otherwise it shifts between Search and the taller Duck.ai tab).
 *
 * [hatchHeightPx] is used instead of hatch visibility: the container is always VISIBLE and only collapses
 * to zero height when no hatch is shown. [onboardingCtaVisible]/[sectionsVisible] force a non-logo-only
 * result — a CTA bubble or a section above the logo (AppTP banner, RMF, Indonesia message) must clear the widget.
 */
internal fun isLogoOnly(logoVisible: Boolean, hatchHeightPx: Int, onboardingCtaVisible: Boolean, sectionsVisible: Boolean): Boolean =
    logoVisible && hatchHeightPx <= 0 && !onboardingCtaVisible && !sectionsVisible

/**
 * The top padding the NTP/browser content needs to clear the input-mode chrome.
 *
 * - Logo-only content is never inset, so the centered logo doesn't shift between Search and the taller
 *   Duck.ai tab (and it can't collide with the short top nav bar anyway).
 * - Bottom mode: the widget sits at the bottom, so the only top chrome is the persistent nav bar — inset by
 *   [navBarInsetPx] so the content isn't drawn under it.
 * - Top mode: the widget sits below the nav bar, so [widgetTopOffsetPx] (content top → widget bottom) already
 *   accounts for the nav bar; clamp negatives to zero.
 */
internal fun contentTopInset(isBottom: Boolean, isLogoOnly: Boolean, navBarInsetPx: Int, widgetTopOffsetPx: Int): Int =
    when {
        isLogoOnly -> 0
        isBottom -> navBarInsetPx
        else -> maxOf(0, widgetTopOffsetPx)
    }

internal fun contentAnchorBottom(isBottom: Boolean, widgetBottomInWindow: Int, visibleFooterExtent: Int): Int =
    if (isBottom) widgetBottomInWindow else widgetBottomInWindow + visibleFooterExtent

/**
 * Top padding the autocomplete list needs to clear the top chrome.
 * - Top mode: sit below the input widget. [widgetVisualBottomPx] must be the widget's on-screen bottom —
 *   its layout bottom plus translationY — because the nav bar hide slides the widget up via translationY,
 *   and a layout-only bottom would leave a gap the size of the nav bar once the bar is gone.
 * - Bottom mode: the widget is at the bottom, so the only top chrome is the nav bar — inset by
 *   [navBarInsetPx] (zero when the bar is hidden) so the suggestions aren't drawn under it.
 */
internal fun autocompleteTopOffset(isBottom: Boolean, widgetVisualBottomPx: Int, autoCompleteListTopPx: Int, navBarInsetPx: Int): Int =
    if (isBottom) navBarInsetPx else maxOf(0, widgetVisualBottomPx - autoCompleteListTopPx)

/**
 * Bottom counterpart of [autocompleteTopOffset]: in bottom mode the list clears the widget from below.
 * Layout-based [widgetTopPx] is fine here — the bottom-mode nav bar doesn't ride the widget.
 */
internal fun autocompleteBottomOffset(isBottom: Boolean, autoCompleteListBottomPx: Int, widgetTopPx: Int): Int =
    if (isBottom) maxOf(0, autoCompleteListBottomPx - widgetTopPx) else 0
