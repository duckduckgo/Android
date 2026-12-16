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
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.core.graphics.ColorUtils
import com.duckduckgo.app.browser.R
import com.duckduckgo.common.ui.view.getColorFromAttr
import com.duckduckgo.common.ui.view.toPx
import com.duckduckgo.mobile.android.R as CommonR

/** A Web | Duck.ai pill. The thumb slides to the tapped half, then the [BrowserPlaceSwitcher] in context moves the screen. */
class BrowserPlaceToggleView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr) {

    private val inset = 3.toPx()
    private val halfWidth = 38.toPx()
    private val primaryIcon = context.getColorFromAttr(CommonR.attr.daxColorPrimaryIcon)
    private val secondaryIcon = context.getColorFromAttr(CommonR.attr.daxColorSecondaryIcon)

    private val thumb = View(context).apply {
        background = pill(context.getColorFromAttr(CommonR.attr.daxColorControlRaisedFillPrimary))
    }
    private val webIcon = icon(CommonR.drawable.ic_globe_24, R.string.browserPlaceWeb)
    private val duckAiIcon = icon(CommonR.drawable.ic_ai_chat_24, R.string.browserPlaceDuckAi)

    var place: BrowserPlace = BrowserPlace.Web
        private set

    init {
        background = pill(ColorUtils.setAlphaComponent(context.getColorFromAttr(CommonR.attr.daxColorControlFillSecondary), 0x73))
        setPadding(inset, inset, inset, inset)
        addView(thumb, LayoutParams(halfWidth, LayoutParams.MATCH_PARENT))
        addView(
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(webIcon, LinearLayout.LayoutParams(halfWidth, LinearLayout.LayoutParams.MATCH_PARENT))
                addView(duckAiIcon, LinearLayout.LayoutParams(halfWidth, LinearLayout.LayoutParams.MATCH_PARENT))
            },
            LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT),
        )
        contentDescription = context.getString(R.string.browserPlaceToggle)
        render(BrowserPlace.Web, animate = false)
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
        val target = if (place == BrowserPlace.Web) 0f else halfWidth.toFloat()
        thumb.animate().cancel()
        if (animate) {
            thumb.animate().translationX(target).setDuration(THUMB_SLIDE_MS).setInterpolator(DecelerateInterpolator()).start()
        } else {
            thumb.translationX = target
        }
        webIcon.imageTintList = ColorStateList.valueOf(if (place == BrowserPlace.Web) primaryIcon else secondaryIcon)
        duckAiIcon.imageTintList = ColorStateList.valueOf(if (place == BrowserPlace.DuckAi) primaryIcon else secondaryIcon)
        webIcon.isSelected = place == BrowserPlace.Web
        duckAiIcon.isSelected = place == BrowserPlace.DuckAi
    }

    private fun select(place: BrowserPlace) {
        val switcher = context.findPlaceSwitcher() ?: return
        render(place, animate = true)
        postDelayed({ switcher.switchTo(place, this) }, THUMB_SLIDE_MS)
    }

    private fun icon(drawable: Int, description: Int) = ImageView(context).apply {
        setImageResource(drawable)
        scaleType = ImageView.ScaleType.FIT_CENTER
        val pad = 7.toPx()
        setPadding(pad, pad, pad, pad)
        contentDescription = context.getString(description)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun pill(color: Int) = GradientDrawable().apply {
        cornerRadius = 99.toPx().toFloat()
        setColor(color)
    }

    companion object {
        const val THUMB_SLIDE_MS = 160L
    }
}
