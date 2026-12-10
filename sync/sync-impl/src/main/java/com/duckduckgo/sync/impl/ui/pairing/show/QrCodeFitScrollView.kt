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

package com.duckduckgo.sync.impl.ui.pairing.show

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.widget.ScrollView
import androidx.annotation.Px
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.isGone

class QrCodeFitScrollView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = android.R.attr.scrollViewStyle,
) : ScrollView(context, attrs, defStyleAttr) {
    private var fit: Fit? = null

    fun fitQrCode(
        qrCode: View,
        @Px minSize: Int,
        @Px maxSize: Int,
    ) {
        fit = Fit(qrCode, minSize, maxSize)
        requestLayout()
    }

    override fun onMeasure(
        widthMeasureSpec: Int,
        heightMeasureSpec: Int,
    ) {
        fit?.let { fitQrCode(it, widthMeasureSpec, heightMeasureSpec) }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    private fun fitQrCode(
        fit: Fit,
        widthMeasureSpec: Int,
        heightMeasureSpec: Int,
    ) {
        val content = getChildAt(0) ?: return
        if (MeasureSpec.getMode(heightMeasureSpec) != MeasureSpec.EXACTLY || fit.qrCode.isGone) return

        val qrCodeParams = fit.qrCode.layoutParams as ConstraintLayout.LayoutParams
        qrCodeParams.matchConstraintMaxWidth = fit.maxSize
        forceLayoutBetween(fit.qrCode)
        measureChildWithMargins(content, widthMeasureSpec, 0, heightMeasureSpec, 0)

        val contentParams = content.layoutParams as MarginLayoutParams
        val naturalHeight = content.measuredHeight + contentParams.topMargin + contentParams.bottomMargin
        val viewportHeight = MeasureSpec.getSize(heightMeasureSpec) - paddingTop - paddingBottom
        qrCodeParams.matchConstraintMaxWidth = fittedQrCodeSize(
            viewportHeight = viewportHeight,
            naturalHeight = naturalHeight,
            qrCodeSizeAtMax = fit.qrCode.measuredHeight,
            minSize = fit.minSize,
        )
    }

    private fun forceLayoutBetween(descendant: View) {
        var view: View? = descendant
        while (view != null && view !== this) {
            view.forceLayout()
            view = view.parent as? View
        }
    }

    private class Fit(
        val qrCode: View,
        @Px val minSize: Int,
        @Px val maxSize: Int,
    )
}

internal fun fittedQrCodeSize(
    viewportHeight: Int,
    naturalHeight: Int,
    qrCodeSizeAtMax: Int,
    minSize: Int,
): Int {
    val sizeThatFits = viewportHeight - (naturalHeight - qrCodeSizeAtMax)
    return sizeThatFits.coerceIn(minOf(minSize, qrCodeSizeAtMax), qrCodeSizeAtMax)
}
