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

package com.duckduckgo.app.browser.placebar

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import com.duckduckgo.app.browser.R
import com.duckduckgo.common.ui.view.getColorFromAttr
import com.duckduckgo.common.ui.view.text.DaxTextView
import com.duckduckgo.common.ui.view.toPx
import com.duckduckgo.mobile.android.R as CommonR

/** A Web | Duck.ai pill. The thumb slides to the tapped half, then the [BrowserPlaceSwitcher] in context moves the screen. */
class BrowserPlaceToggleView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr) {

    private val compactThumbWidth = 47.toPx()
    private var thumbWidth = compactThumbWidth
    private val primaryIcon = context.getColorFromAttr(CommonR.attr.daxColorPrimaryText)
    private val secondaryIcon = context.getColorFromAttr(CommonR.attr.daxColorSecondaryIcon)

    private val thumb = View(context).apply {
        background = pill(context.getColorFromAttr(CommonR.attr.daxColorControlRaisedFillPrimary))
        elevation = 3.toPx().toFloat()
    }
    private val web = Half(CommonR.drawable.ic_globe_24, CommonR.drawable.ic_globe_16, R.string.browserPlaceWeb)
    private val duckAi = Half(CommonR.drawable.ic_ai_chat_24, CommonR.drawable.ic_ai_chat_16, R.string.browserPlaceDuckAi)

    var place: BrowserPlace = BrowserPlace.Web
        private set

    /** Labelled halves split the pill evenly, as in the typing bar; the compact pill keeps icon-sized halves. */
    var showLabels: Boolean = false
        set(value) {
            field = value
            web.showLabel(value)
            duckAi.showLabel(value)
            requestLayout()
        }

    /** Replaces the default place switch, for hosts where a tap means something else (such as sending typed text). */
    var onSelect: ((BrowserPlace) -> Unit)? = null

    private val thumbTravel: Float get() = (width - thumbWidth).toFloat()

    init {
        // A faint tint of the text colour keeps the track close to the toolbar in both themes, like the design.
        background = pill(ColorUtils.setAlphaComponent(primaryIcon, 0x0D)).apply {
            setStroke(1.toPx(), ColorUtils.setAlphaComponent(primaryIcon, 0x24))
        }
        addView(thumb, LayoutParams(thumbWidth, LayoutParams.MATCH_PARENT))
        // Icons sit above the thumb's shadow, so they need a higher z than its elevation.
        addView(web.view, LayoutParams(thumbWidth, LayoutParams.MATCH_PARENT, Gravity.START))
        addView(duckAi.view, LayoutParams(thumbWidth, LayoutParams.MATCH_PARENT, Gravity.END))
        web.view.translationZ = thumb.elevation + 1
        duckAi.view.translationZ = thumb.elevation + 1
        clipChildren = false
        contentDescription = context.getString(R.string.browserPlaceToggle)
        render(BrowserPlace.Web, animate = false)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        thumbWidth = if (showLabels) MeasureSpec.getSize(widthMeasureSpec) / 2 else compactThumbWidth
        listOf(thumb, web.view, duckAi.view).forEach { child -> child.layoutParams.width = thumbWidth }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        thumb.animate().cancel()
        thumb.translationX = if (place == BrowserPlace.Web) 0f else thumbTravel
    }

    override fun performClick(): Boolean {
        super.performClick()
        select(if (place == BrowserPlace.Web) BrowserPlace.DuckAi else BrowserPlace.Web)
        return true
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_UP) {
            val tapped = if (event.x < width / 2f) BrowserPlace.Web else BrowserPlace.DuckAi
            if (tapped != place) {
                super.performClick()
                select(tapped)
            }
        }
        return true
    }

    fun render(place: BrowserPlace, animate: Boolean = false) {
        this.place = place
        val target = if (place == BrowserPlace.Web) 0f else thumbTravel
        thumb.animate().cancel()
        if (animate) {
            thumb.animate().translationX(target).setDuration(THUMB_SLIDE_MS).setInterpolator(DecelerateInterpolator()).start()
        } else {
            thumb.translationX = target
        }
        web.tint(if (place == BrowserPlace.Web) primaryIcon else secondaryIcon)
        duckAi.tint(if (place == BrowserPlace.DuckAi) primaryIcon else secondaryIcon)
        web.view.isSelected = place == BrowserPlace.Web
        duckAi.view.isSelected = place == BrowserPlace.DuckAi
    }

    private fun select(place: BrowserPlace) {
        val action: (BrowserPlace) -> Unit = onSelect ?: context.findPlaceSwitcher()?.let { { target -> it.switchTo(target, this) } } ?: return
        render(place, animate = true)
        postDelayed({ action(place) }, THUMB_SLIDE_MS)
    }

    private inner class Half(private val compactIcon: Int, private val labelledIcon: Int, label: Int) {
        private val icon = ImageView(context).apply {
            setImageResource(compactIcon)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
        }
        private val text = DaxTextView(context).apply {
            setTypography(DaxTextView.Typography.Body2)
            setText(label)
            isVisible = false
        }
        val view = LinearLayout(context).apply {
            gravity = Gravity.CENTER
            orientation = LinearLayout.HORIZONTAL
            contentDescription = context.getString(label)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            addView(icon, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(
                text,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    marginStart = 6.toPx()
                },
            )
        }

        fun showLabel(show: Boolean) {
            icon.setImageResource(if (show) labelledIcon else compactIcon)
            text.isVisible = show
        }

        fun tint(color: Int) {
            icon.imageTintList = ColorStateList.valueOf(color)
            text.setTextColor(color)
        }
    }

    private fun pill(color: Int) = GradientDrawable().apply {
        cornerRadius = 99.toPx().toFloat()
        setColor(color)
    }

    companion object {
        const val THUMB_SLIDE_MS = 160L
    }
}
