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

package com.duckduckgo.pagetranslation.impl.banner

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.AnimatedVectorDrawable
import android.text.format.Formatter
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import com.duckduckgo.pagetranslation.impl.R
import com.duckduckgo.pagetranslation.impl.databinding.ViewTranslationBannerBinding
import com.duckduckgo.pagetranslation.impl.language.DeviceLanguages
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

class TranslationBannerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {

    private var controller: BannerController? = null
    private var deviceLanguages: DeviceLanguages? = null
    private var mainDispatcher: CoroutineDispatcher? = null
    private var scope: CoroutineScope? = null

    // every tab gets a banner but few pages are offered one, so the layout is only inflated when the banner first shows
    private var inflated: ViewTranslationBannerBinding? = null
    private val binding: ViewTranslationBannerBinding
        get() = inflated ?: ViewTranslationBannerBinding.inflate(LayoutInflater.from(context), this).also {
            inflated = it
            setUp(it)
        }
    private val card: View get() = binding.translationBannerCard
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val minFlingVelocity = ViewConfiguration.get(context).scaledMinimumFlingVelocity * FLING_FACTOR
    private var downX = 0f
    private var downY = 0f
    private var dragging = false
    private var dismissing = false
    private var velocityTracker: VelocityTracker? = null
    private var shownContent: Class<out BannerContent>? = null

    init {
        visibility = GONE
        clipChildren = false
    }

    private fun setUp(binding: ViewTranslationBannerBinding) {
        val card = binding.translationBannerCard
        ViewCompat.setAccessibilityLiveRegion(card, ViewCompat.ACCESSIBILITY_LIVE_REGION_POLITE)
        ViewCompat.addAccessibilityAction(card, context.getString(R.string.pageTranslationBannerDismissAction)) { _, _ ->
            controller?.onDismiss(Dismissal.AccessibilityAction)
            true
        }
        binding.translationBannerButton.setOnClickListener { controller?.onTranslate() }
    }

    fun bind(
        controller: BannerController,
        deviceLanguages: DeviceLanguages,
        mainDispatcher: CoroutineDispatcher,
    ) {
        this.controller = controller
        this.deviceLanguages = deviceLanguages
        this.mainDispatcher = mainDispatcher
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        val controller = controller ?: return
        val dispatcher = mainDispatcher ?: return
        val newScope = CoroutineScope(SupervisorJob() + dispatcher)
        scope = newScope
        controller.state.onEach { render(it) }.launchIn(newScope)
        controller.progress.onEach { renderProgress(it) }.launchIn(newScope)
        newScope.launch { controller.run() }
        updateOnScreen()
    }

    override fun onDetachedFromWindow() {
        controller?.setOnScreen(false)
        controller?.setInteracting(false)
        scope?.cancel()
        scope = null
        inflated?.translationBannerCard?.animate()?.cancel()
        dismissing = false
        velocityTracker?.recycle()
        velocityTracker = null
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val card = inflated?.translationBannerCard ?: return super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val params = card.layoutParams as MarginLayoutParams
        val available = MeasureSpec.getSize(widthMeasureSpec) - params.marginStart - params.marginEnd
        val maxWidth = resources.getDimensionPixelSize(R.dimen.translationBannerMaxWidth)
        params.width = if (available > maxWidth) maxWidth else LayoutParams.MATCH_PARENT
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        updateOnScreen()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        updateOnScreen()
    }

    private fun updateOnScreen() {
        controller?.setOnScreen(isShown && windowVisibility == VISIBLE)
    }

    private fun render(state: BannerState) {
        when (state) {
            is BannerState.Showing -> show(state.content)
            is BannerState.Hidden -> hide(state.reason)
        }
    }

    private fun show(content: BannerContent) {
        val names = deviceLanguages ?: return
        val pairNames = context.getString(
            R.string.pageTranslationPromptLanguages,
            names.displayName(content.pair.source),
            names.displayName(content.pair.target),
        )
        val (title, subtitle) = when (content) {
            is BannerContent.Offer -> context.getString(R.string.pageTranslationPromptTitle) to pairNames
            is BannerContent.Downloading -> context.getString(
                R.string.pageTranslationProgressDownloadingTitle,
                names.displayName(content.pair.source),
            ) to content.sizeBytes?.let {
                context.getString(R.string.pageTranslationProgressDownloadingSubtitle, Formatter.formatShortFileSize(context, it))
            }.orEmpty()
            is BannerContent.Translating -> context.getString(R.string.pageTranslationProgressTranslatingTitle) to pairNames
            is BannerContent.Translated -> context.getString(R.string.pageTranslationProgressTranslatedTitle) to pairNames
        }
        binding.translationBannerTitle.text = title
        binding.translationBannerLanguages.text = subtitle
        binding.translationBannerLanguages.visibility = if (subtitle.isEmpty()) INVISIBLE else VISIBLE
        val isOffer = content is BannerContent.Offer
        // the hidden button keeps the card's size, so every content has the same height
        binding.translationBannerButton.visibility = if (isOffer) VISIBLE else INVISIBLE
        binding.translationBannerButton.isEnabled = isOffer
        binding.translationBannerProgress.isVisible = content is BannerContent.Progress

        // a new kind of progress starts empty, not with the previous ring, and then shows the current value, which isn't emitted again
        if (content is BannerContent.Progress && content.javaClass != shownContent) {
            binding.translationBannerProgress.setProgressCompat(0, false)
            controller?.let { renderProgress(it.progress.value) }
        }
        shownContent = content.javaClass
        showTranslated(content is BannerContent.Translated)
        card.contentDescription = if (subtitle.isEmpty()) title else "$title $subtitle"
        val inGesture = dragging || dismissing
        if (!inGesture) {
            val wasVisible = isVisible
            card.animate().cancel()
            card.translationX = 0f
            if (!wasVisible) card.alpha = 0f
        }
        visibility = VISIBLE
        if (!inGesture) card.animate().alpha(1f).setDuration(FADE_MILLIS).start()
    }

    private fun showTranslated(translated: Boolean) {
        val check = binding.translationBannerTranslated
        if (check.isVisible == translated) return
        check.isVisible = translated
        if (!translated) return
        check.scaleX = 0f
        check.scaleY = 0f
        check.animate().scaleX(1f).scaleY(1f).setDuration(CHECK_SCALE_MILLIS).setInterpolator(OvershootInterpolator()).start()
        (check.drawable as? AnimatedVectorDrawable)?.run {
            reset()
            start()
        }
    }

    private fun renderProgress(fraction: Float) {
        val indicator = inflated?.translationBannerProgress ?: return
        val value = (fraction.coerceIn(0f, 1f) * PROGRESS_MAX).roundToInt()
        // the translation starts its own fill after the download, which must jump back to empty rather than spin backwards
        indicator.setProgressCompat(value, indicator.isShown && value > indicator.progress)
    }

    private fun hide(reason: HiddenReason) {
        dismissing = false
        if (!isVisible) return
        card.animate().cancel()
        val swiped = (reason is HiddenReason.Dismissed && reason.by == Dismissal.Swipe) ||
            (reason is HiddenReason.ProgressDismissed && reason.by == Dismissal.Swipe)
        if (swiped) {
            gone()
        } else {
            card.animate().alpha(0f).setDuration(FADE_MILLIS).withEndAction { gone() }.start()
        }
    }

    private fun gone() {
        visibility = GONE
        showTranslated(false)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        track(ev)
        return dragging
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        track(ev)
        if (dragging) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_MOVE -> card.translationX = ev.rawX - downX
                MotionEvent.ACTION_UP -> finishDrag(cancelled = false)
                MotionEvent.ACTION_CANCEL -> finishDrag(cancelled = true)
            }
        }
        // Claim the gesture only on the card so a swipe can start on its text, while a tap on the padding falls through.
        return if (ev.actionMasked == MotionEvent.ACTION_DOWN) isOnCard(ev) else dragging
    }

    private fun isOnCard(ev: MotionEvent) = ev.x >= card.left && ev.x <= card.right && ev.y >= card.top && ev.y <= card.bottom

    private fun track(ev: MotionEvent) {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.rawX
                downY = ev.rawY
                dragging = false
                if (isOnCard(ev)) {
                    controller?.setInteracting(true)
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
                velocityTracker?.recycle()
                velocityTracker = VelocityTracker.obtain()
            }

            MotionEvent.ACTION_MOVE -> {
                if (!dragging) {
                    val dx = ev.rawX - downX
                    val dy = ev.rawY - downY
                    if (abs(dx) > slop && abs(dx) > abs(dy)) {
                        dragging = true
                        card.translationX = dx
                        parent?.requestDisallowInterceptTouchEvent(true)
                    } else if (abs(dy) > slop && abs(dy) > abs(dx)) {
                        parent?.requestDisallowInterceptTouchEvent(false)
                    }
                }
            }
        }
        if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) controller?.setInteracting(false)
        velocityTracker?.addMovement(ev)
    }

    private fun finishDrag(cancelled: Boolean) {
        dragging = false
        val tracker = velocityTracker
        tracker?.computeCurrentVelocity(1000)
        val velocityX = tracker?.xVelocity ?: 0f
        tracker?.recycle()
        velocityTracker = null

        val travelled = card.translationX
        val flung = abs(velocityX) > minFlingVelocity && velocityX * travelled > 0
        if (!cancelled && (abs(travelled) > width * DISMISS_FRACTION || flung)) {
            val target = if (travelled >= 0) width.toFloat() else -width.toFloat()
            dismissing = true
            card.animate().translationX(target).alpha(0f).setDuration(FADE_MILLIS)
                .withEndAction {
                    dismissing = false
                    controller?.onDismiss(Dismissal.Swipe)
                }.start()
        } else {
            card.animate().translationX(0f).setDuration(FADE_MILLIS).start()
        }
    }

    private companion object {
        const val FADE_MILLIS = 150L
        const val CHECK_SCALE_MILLIS = 250L
        const val PROGRESS_MAX = 100
        const val DISMISS_FRACTION = 0.35f
        const val FLING_FACTOR = 5
    }
}
