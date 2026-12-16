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

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.RelativeLayout
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Moves the screen between the two places without it reading as navigation: the bars stay put, the new place grows
 * in from the side of the toggle half that was tapped, and the old one scales back and dims underneath.
 *
 * The old place is a screenshot, because the tab underneath is swapped for the new one before the move starts.
 */
class BrowserPlaceTransition(
    private val activity: Activity,
    private val root: ViewGroup,
) {

    suspend fun run(
        place: BrowserPlace,
        content: View,
        staticBars: List<View>,
        arrived: suspend () -> Unit,
        open: suspend () -> Unit,
    ) {
        val shot = captureRoot()
        if (shot == null) {
            open()
            return
        }
        val width = root.width.toFloat()
        val oldPlace = ImageView(activity).apply {
            setImageBitmap(shot)
            scaleType = ImageView.ScaleType.FIT_XY
        }
        val dim = View(activity).apply {
            setBackgroundColor(Color.BLACK)
            alpha = 0f
        }
        val backdrop = FrameLayout(activity).apply {
            setBackgroundColor(Color.BLACK)
            addView(oldPlace, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(dim, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        }
        root.addView(backdrop, 0, pinnedAt(Rect(0, 0, root.width, root.height)))
        val bars = staticBars.mapNotNull { pinnedCopyOf(it, shot) }
        bars.forEach { root.addView(it) }

        content.translationX = if (place == BrowserPlace.DuckAi) width else -width
        try {
            open()
            withTimeoutOrNull(ARRIVAL_TIMEOUT_MS) { arrived() }
            // The new tab needs a couple of frames to lay out and draw before it slides in.
            delay(SETTLE_MS)
            AnimatorSet().apply {
                duration = MOVE_MS
                interpolator = FastOutSlowInInterpolator()
                playTogether(
                    ObjectAnimator.ofFloat(content, View.TRANSLATION_X, content.translationX, 0f),
                    ObjectAnimator.ofFloat(oldPlace, View.SCALE_X, 1f, OLD_PLACE_SCALE),
                    ObjectAnimator.ofFloat(oldPlace, View.SCALE_Y, 1f, OLD_PLACE_SCALE),
                    ObjectAnimator.ofFloat(dim, View.ALPHA, 0f, OLD_PLACE_DIM),
                )
            }.awaitEnd()
            AnimatorSet().apply {
                duration = BARS_FADE_MS
                playTogether(bars.map { ObjectAnimator.ofFloat(it, View.ALPHA, 1f, 0f) })
            }.awaitEnd()
        } finally {
            content.translationX = 0f
            bars.forEach { root.removeView(it) }
            root.removeView(backdrop)
            shot.recycle()
        }
    }

    private fun pinnedCopyOf(bar: View, shot: Bitmap): View? {
        val rect = boundsInRoot(bar).apply { intersect(0, 0, shot.width, shot.height) }
        if (rect.isEmpty) return null
        return ImageView(activity).apply {
            setImageBitmap(Bitmap.createBitmap(shot, rect.left, rect.top, rect.width(), rect.height()))
            layoutParams = pinnedAt(rect)
        }
    }

    // Margins in a RelativeLayout start inside its padding, and the root is padded for the system bars.
    private fun pinnedAt(rect: Rect) = RelativeLayout.LayoutParams(rect.width(), rect.height()).apply {
        leftMargin = rect.left - root.paddingLeft
        topMargin = rect.top - root.paddingTop
    }

    private fun boundsInRoot(view: View): Rect {
        val rootLocation = IntArray(2).also { root.getLocationInWindow(it) }
        val location = IntArray(2).also { view.getLocationInWindow(it) }
        val left = location[0] - rootLocation[0]
        val top = location[1] - rootLocation[1]
        return Rect(left, top, left + view.width, top + view.height)
    }

    private suspend fun captureRoot(): Bitmap? {
        if (root.width == 0 || root.height == 0) return null
        val location = IntArray(2).also { root.getLocationInWindow(it) }
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        val source = Rect(location[0], location[1], location[0] + root.width, location[1] + root.height)
        return suspendCancellableCoroutine { continuation ->
            PixelCopy.request(
                activity.window,
                source,
                bitmap,
                { result -> continuation.resume(bitmap.takeIf { result == PixelCopy.SUCCESS }) },
                Handler(Looper.getMainLooper()),
            )
        }
    }

    private suspend fun Animator.awaitEnd() = suspendCancellableCoroutine { continuation ->
        addListener(
            object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (continuation.isActive) continuation.resume(Unit)
                }
            },
        )
        continuation.invokeOnCancellation { cancel() }
        start()
    }

    private companion object {
        const val ARRIVAL_TIMEOUT_MS = 1_000L
        const val SETTLE_MS = 120L
        const val MOVE_MS = 380L
        const val BARS_FADE_MS = 140L
        const val OLD_PLACE_SCALE = 0.92f
        const val OLD_PLACE_DIM = 0.45f
    }
}

inline fun <reified T : View> View.findAncestor(): T? {
    var current = parent
    while (current != null) {
        if (current is T) return current
        current = current.parent
    }
    return null
}
