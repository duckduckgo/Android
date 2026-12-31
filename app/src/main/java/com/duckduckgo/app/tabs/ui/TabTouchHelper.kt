/*
 * Copyright (c) 2019 DuckDuckGo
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

package com.duckduckgo.app.tabs.ui

import android.animation.Animator
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.graphics.Canvas
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import androidx.cardview.widget.CardView
import androidx.core.animation.doOnEnd
import androidx.core.math.MathUtils
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.ItemTouchHelper.ACTION_STATE_DRAG
import androidx.recyclerview.widget.ItemTouchHelper.ACTION_STATE_SWIPE
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.RecyclerView.ViewHolder
import com.duckduckgo.app.tabs.model.TabSwitcherData.LayoutType
import com.duckduckgo.app.tabs.ui.TabSwitcherAdapter.TabSwitcherViewHolder.InactiveTabsBannerViewHolder
import com.duckduckgo.app.tabs.ui.TabSwitcherAdapter.TabSwitcherViewHolder.TrackerAnimationInfoPanelViewHolder
import com.duckduckgo.app.tabs.ui.TabSwitcherItem.InactiveTabsBanner
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.ViewState.Mode
import kotlin.math.abs

class TabTouchHelper(
    private val numberGridColumns: Int,
    touchSlop: Int,
    private val onTabSwiped: (Int) -> Unit,
    private val onInactiveTabsSwiped: (InactiveTabsBanner) -> Unit,
    private val onTabMoved: (Int, Int) -> Unit,
    private val onTabDraggingStarted: () -> Unit,
    private val onTabLongPressed: (ViewHolder) -> Boolean,
    private val onTabDragged: () -> Unit,
    private val onTabDraggingFinished: () -> Unit,
) : ItemTouchHelper.SimpleCallback(
    /* dragDirs = */
    ItemTouchHelper.START or ItemTouchHelper.END or ItemTouchHelper.UP or ItemTouchHelper.DOWN,
    /* swipeDirs = */
    ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT,
) {
    var mode: Mode = Mode.Normal

    private val dragDetector = TabDragDetector(touchSlop)

    // A long-press that opens the menu leaves the card as it is, so it only shrinks once it starts moving.
    private var isShrinkDeferred = false

    override fun onSwiped(viewHolder: ViewHolder, direction: Int) {
        if (viewHolder is InactiveTabsBannerViewHolder) {
            viewHolder.swipeStartBanner?.let(onInactiveTabsSwiped)
            viewHolder.swipeStartBanner = null
        } else {
            onTabSwiped(viewHolder.bindingAdapterPosition)
        }
    }

    override fun onChildDraw(
        c: Canvas,
        recyclerView: RecyclerView,
        viewHolder: ViewHolder,
        dX: Float,
        dY: Float,
        actionState: Int,
        isCurrentlyActive: Boolean,
    ) {
        if (actionState == ACTION_STATE_SWIPE) {
            val swipeWidth = if (viewHolder is InactiveTabsBannerViewHolder) recyclerView.width else recyclerView.width / numberGridColumns
            val alpha = 1 - (abs(dX) / swipeWidth)
            viewHolder.itemView.alpha = MathUtils.clamp(alpha, 0f, 1f)
        }
        if (actionState == ACTION_STATE_DRAG && isCurrentlyActive && dragDetector.onMove(dX, dY)) {
            if (isShrinkDeferred) shrink(viewHolder)
            onTabDragged()
        }
        super.onChildDraw(c, recyclerView, viewHolder, dX, dY, actionState, isCurrentlyActive)
    }

    override fun onMove(recyclerView: RecyclerView, viewHolder: ViewHolder, target: ViewHolder): Boolean {
        val from = viewHolder.bindingAdapterPosition
        val to = target.bindingAdapterPosition
        onTabMoved(from, to)
        return true
    }

    /*
     * Triggered by drag & drop events
     */
    override fun onSelectedChanged(viewHolder: ViewHolder?, actionState: Int) {
        super.onSelectedChanged(viewHolder, actionState)
        if (actionState == ACTION_STATE_SWIPE && viewHolder is InactiveTabsBannerViewHolder) {
            viewHolder.swipeStartBanner = viewHolder.banner
        }
        if (actionState == ACTION_STATE_DRAG) {
            onTabDraggingStarted()
            dragDetector.onLongPress()
            isShrinkDeferred = viewHolder?.let(onTabLongPressed) == true
            if (!isShrinkDeferred) shrink(viewHolder)
        }
    }

    private fun shrink(viewHolder: ViewHolder?) {
        // Change alpha and scale on drag
        (viewHolder?.itemView as? CardView)?.also {
            AnimatorSet().apply {
                this.duration = ANIM_DURATION
                this.interpolator = AccelerateDecelerateInterpolator()

                playTogether(
                    getAlphaAnimator(it, ALPHA_DRAG_MIN),
                    getScaleXAnimator(it, SCALE_DRAG),
                    getScaleYAnimator(it, SCALE_DRAG),
                )
            }.start()
        }
    }

    /**
     * Triggered by drag end
     */
    override fun clearView(recyclerView: RecyclerView, viewHolder: ViewHolder) {
        super.clearView(recyclerView, viewHolder)
        if (viewHolder is InactiveTabsBannerViewHolder) {
            viewHolder.swipeStartBanner = null
            viewHolder.itemView.alpha = 1f
            return
        }

        // Clear alpha, scale and elevation after drag/swipe
        (viewHolder.itemView as? CardView)?.also {
            AnimatorSet().apply {
                this.duration = ANIM_DURATION
                this.interpolator = AccelerateDecelerateInterpolator()

                playTogether(
                    getAlphaAnimator(it, ALPHA_DRAG_MAX),
                    getScaleXAnimator(it, SCALE_NORMAL),
                    getScaleYAnimator(it, SCALE_NORMAL),
                )

                doOnEnd { _ ->
                    onTabDraggingFinished()
                }
            }.start()
        }
    }

    override fun getMovementFlags(
        recyclerView: RecyclerView,
        viewHolder: ViewHolder,
    ): Int {
        return when {
            mode is Mode.Selection || viewHolder is TrackerAnimationInfoPanelViewHolder -> 0
            viewHolder is InactiveTabsBannerViewHolder -> makeMovementFlags(0, ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT)
            else -> super.getMovementFlags(recyclerView, viewHolder)
        }
    }

    fun onLayoutTypeChanged(layoutType: LayoutType) {
        when (layoutType) {
            LayoutType.GRID -> setDefaultDragDirs(ItemTouchHelper.START or ItemTouchHelper.END or ItemTouchHelper.UP or ItemTouchHelper.DOWN)
            LayoutType.LIST -> setDefaultDragDirs(ItemTouchHelper.UP or ItemTouchHelper.DOWN)
        }
    }

    private fun getAlphaAnimator(view: View, alphaTo: Float): Animator {
        return ObjectAnimator.ofFloat(view, View.ALPHA, view.alpha, alphaTo)
    }

    private fun getScaleXAnimator(view: View, scaleTo: Float): Animator {
        return ObjectAnimator.ofFloat(view, View.SCALE_X, view.scaleX, scaleTo)
    }

    private fun getScaleYAnimator(view: View, scaleTo: Float): Animator {
        return ObjectAnimator.ofFloat(view, View.SCALE_Y, view.scaleY, scaleTo)
    }

    companion object {
        private const val ANIM_DURATION = 100L

        private const val ALPHA_DRAG_MIN = 0.7f
        private const val ALPHA_DRAG_MAX = 1f

        private const val SCALE_DRAG = 0.8f
        private const val SCALE_NORMAL = 1f
    }
}
