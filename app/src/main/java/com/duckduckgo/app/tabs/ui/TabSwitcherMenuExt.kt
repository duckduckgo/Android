/*
 * Copyright (c) 2025 DuckDuckGo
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

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.util.TypedValue
import android.view.Gravity
import android.view.Menu
import android.view.View
import androidx.appcompat.content.res.AppCompatResources
import androidx.appcompat.widget.Toolbar
import androidx.cardview.widget.CardView
import androidx.core.animation.doOnEnd
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.withSave
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import com.duckduckgo.app.browser.R
import com.duckduckgo.app.browser.databinding.PopupInactiveTabsMenuBinding
import com.duckduckgo.app.browser.databinding.PopupTabContextMenuBinding
import com.duckduckgo.app.browser.databinding.PopupTabsMenuBinding
import com.duckduckgo.app.browser.navigation.bar.view.BrowserNavigationBarView
import com.duckduckgo.app.tabs.ui.TabSwitcherItem.InactiveTabsBanner
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.TabContextMenu
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.TabContextMenuAction
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.ViewState.BackButtonType.ARROW
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.ViewState.BackButtonType.CLOSE
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.ViewState.DynamicInterface
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.ViewState.LayoutMode.GRID
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.ViewState.LayoutMode.HIDDEN
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.ViewState.LayoutMode.LIST
import com.duckduckgo.common.ui.menu.PopupMenu
import com.duckduckgo.mobile.android.R as commonR

fun Menu.createDynamicInterface(
    numSelectedTabs: Int,
    popupMenu: PopupTabsMenuBinding,
    toolbar: Toolbar,
    dynamicMenu: DynamicInterface,
    navigationBar: BrowserNavigationBarView,
) {
    popupMenu.selectAllMenuItem.isVisible = dynamicMenu.isSelectAllVisible
    popupMenu.deselectAllMenuItem.isVisible = dynamicMenu.isDeselectAllVisible
    popupMenu.selectionActionsDivider.isVisible = dynamicMenu.isSelectionActionsDividerVisible
    popupMenu.shareSelectedLinksMenuItem.isVisible = dynamicMenu.isShareSelectedLinksVisible
    popupMenu.bookmarkSelectedTabsMenuItem.isVisible = dynamicMenu.isBookmarkSelectedTabsVisible
    popupMenu.selectTabsDivider.isVisible = dynamicMenu.isSelectTabsDividerVisible
    popupMenu.selectTabsMenuItem.isVisible = dynamicMenu.isSelectTabsVisible
    popupMenu.closeSelectedTabsMenuItem.isVisible = dynamicMenu.isCloseSelectedTabsVisible
    popupMenu.closeOtherTabsMenuItem.isVisible = dynamicMenu.isCloseOtherTabsVisible
    popupMenu.closeAllTabsDivider.isVisible = dynamicMenu.isCloseAllTabsDividerVisible
    popupMenu.closeAllTabsMenuItem.isVisible = dynamicMenu.isCloseAllTabsVisible

    popupMenu.shareSelectedLinksMenuItem.apply {
        setPrimaryText(resources.getQuantityString(R.plurals.shareLinksMenuItem, numSelectedTabs, numSelectedTabs))
    }
    popupMenu.bookmarkSelectedTabsMenuItem.apply {
        setPrimaryText(resources.getQuantityString(R.plurals.bookmarkTabsMenuItem, numSelectedTabs, numSelectedTabs))
    }
    popupMenu.closeSelectedTabsMenuItem.apply {
        setPrimaryText(resources.getQuantityString(R.plurals.closeTabsMenuItem, numSelectedTabs, numSelectedTabs))
    }

    popupMenu.gridLayoutMenuItem.apply {
        when (dynamicMenu.layoutMenuMode) {
            GRID -> {
                setTrailingIconVisibility(false)
                isVisible = true
            }
            LIST -> {
                setTrailingIconVisibility(true)
                isVisible = true
            }
            HIDDEN -> isVisible = false
        }
    }

    popupMenu.listLayoutMenuItem.apply {
        when (dynamicMenu.layoutMenuMode) {
            GRID -> {
                setTrailingIconVisibility(true)
                isVisible = true
            }
            LIST -> {
                setTrailingIconVisibility(false)
                isVisible = true
            }
            HIDDEN -> isVisible = false
        }
    }

    toolbar.navigationIcon = when (dynamicMenu.backButtonType) {
        ARROW -> AppCompatResources.getDrawable(toolbar.context, commonR.drawable.ic_arrow_left_24)
        CLOSE -> AppCompatResources.getDrawable(toolbar.context, commonR.drawable.ic_close_24)
    }

    findItem(R.id.fireToolbarButton).isVisible = dynamicMenu.isFireButtonVisible
    findItem(R.id.duckAIToolbarButton).isVisible = dynamicMenu.isDuckAIButtonVisible
    findItem(R.id.newTabToolbarButton).isVisible = dynamicMenu.isNewTabButtonVisible
    findItem(R.id.popupMenuToolbarButton).isVisible = dynamicMenu.isMenuButtonVisible

    navigationBar.isVisible = dynamicMenu.isBottomBarVisible
}

fun PopupMenu.bindTabContextMenu(
    menu: TabContextMenu,
    onItemClicked: (TabContextMenuAction) -> Unit,
) {
    val binding = PopupTabContextMenuBinding.bind(contentView)

    binding.tabContextMenuHeader.apply {
        isVisible = menu.host != null
        text = menu.host
    }
    binding.shareTabMenuItem.apply {
        isVisible = menu.showShare
        setPrimaryText(resources.getQuantityString(R.plurals.shareLinksMenuItem, 1, 1))
    }
    binding.bookmarkTabMenuItem.apply {
        isVisible = menu.showBookmark
        setPrimaryText(resources.getQuantityString(R.plurals.bookmarkTabsMenuItem, 1, 1))
    }
    binding.closeTabMenuItem.apply {
        setPrimaryText(resources.getQuantityString(R.plurals.closeTabsMenuItem, 1, 1))
    }
    binding.closeOtherTabsDivider.isVisible = menu.showCloseOthers
    binding.closeOtherTabsMenuItem.isVisible = menu.showCloseOthers

    onMenuItemClicked(binding.shareTabMenuItem) { onItemClicked(TabContextMenuAction.SHARE) }
    onMenuItemClicked(binding.bookmarkTabMenuItem) { onItemClicked(TabContextMenuAction.BOOKMARK) }
    onMenuItemClicked(binding.selectTabsMenuItem) { onItemClicked(TabContextMenuAction.SELECT) }
    onMenuItemClicked(binding.closeTabMenuItem) { onItemClicked(TabContextMenuAction.CLOSE) }
    onMenuItemClicked(binding.closeOtherTabsMenuItem) { onItemClicked(TabContextMenuAction.CLOSE_OTHERS) }
}

fun PopupMenu.bindInactiveTabsMenu(
    banner: InactiveTabsBanner,
    onItemClicked: (InactiveTabsBannerAction) -> Unit,
) {
    val binding = PopupInactiveTabsMenuBinding.bind(contentView)
    val items = mapOf(
        InactiveTabsBannerAction.RESTORE to binding.restoreInactiveTabsMenuItem,
        InactiveTabsBannerAction.CLOSE to binding.closeInactiveTabsMenuItem,
        InactiveTabsBannerAction.DELETE to binding.deleteInactiveTabsMenuItem,
        InactiveTabsBannerAction.SETTINGS to binding.inactiveTabsSettingsMenuItem,
    )
    val availableActions = banner.availableActions
    items.forEach { (action, item) ->
        item.isVisible = action in availableActions
        item.setPrimaryText(action.label(item.resources, banner.tabIds.size))
        onMenuItemClicked(item) { onItemClicked(action) }
    }
}

/**
 * Shows the menu below [card], or above it if it only fits there, lined up with the card's nearer screen edge,
 * or with its end when [alwaysAlignToEnd] is set.
 * With no room on either side, it goes on the side with more room and covers part of the card.
 * The rest of the screen is dimmed while the menu is open.
 */
fun PopupMenu.showNextToTab(
    rootView: View,
    card: View,
    cardCornerRadius: Float = (card as? CardView)?.radius ?: 0f,
    alwaysAlignToEnd: Boolean = false,
) {
    val screen = rootView.rootView
    val margin = card.resources.getDimensionPixelSize(commonR.dimen.keyline_4)
    val insets = ViewCompat.getRootWindowInsets(screen)
        ?.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
    val cardLocation = IntArray(2).also(card::getLocationInWindow)
    val cardLeft = cardLocation[0]
    val cardTop = cardLocation[1]

    contentView.measure(
        View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
    )
    val menuTop = tabContextMenuTop(
        cardTop = cardTop,
        cardBottom = cardTop + card.height,
        menuHeight = contentView.measuredHeight,
        gap = card.resources.getDimensionPixelSize(commonR.dimen.keyline_2),
        areaTop = (insets?.top ?: 0) + margin,
        areaBottom = screen.height - (insets?.bottom ?: 0) - margin,
    )
    val alignToCardStart = !alwaysAlignToEnd && cardLeft + card.width / 2 < screen.width / 2
    val menuLeft = (if (alignToCardStart) cardLeft else cardLeft + card.width - width)
        .coerceIn(margin, maxOf(margin, screen.width - margin - width))

    showAtLocation(rootView, Gravity.NO_GRAVITY, menuLeft, menuTop)
    dimAroundTab(screen, card, cardCornerRadius)
}

private fun PopupMenu.dimAroundTab(
    screen: View,
    card: View,
    cornerRadius: Float,
) {
    val cardLocation = IntArray(2).also(card::getLocationInWindow)
    val hole = RectF(
        cardLocation[0].toFloat(),
        cardLocation[1].toFloat(),
        (cardLocation[0] + card.width).toFloat(),
        (cardLocation[1] + card.height).toFloat(),
    )
    val dim = DimAroundDrawable(hole, cornerRadius, dimColor(screen)).apply {
        setBounds(0, 0, screen.width, screen.height)
        alpha = 0
    }
    screen.overlay.add(dim)
    val fadeIn = dim.fadeTo(255)
    setOnDismissListener {
        fadeIn.cancel()
        dim.fadeTo(0).doOnEnd { screen.overlay.remove(dim) }
    }
}

private fun Drawable.fadeTo(target: Int): ValueAnimator =
    ValueAnimator.ofInt(alpha, target).apply {
        duration = DIM_DURATION
        addUpdateListener { alpha = it.animatedValue as Int }
        start()
    }

private fun dimColor(view: View): Int {
    val value = TypedValue()
    val amount = if (view.context.theme.resolveAttribute(android.R.attr.backgroundDimAmount, value, true)) value.float else DEFAULT_DIM_AMOUNT
    return ColorUtils.setAlphaComponent(Color.BLACK, (amount * 255).toInt())
}

private class DimAroundDrawable(
    hole: RectF,
    radius: Float,
    color: Int,
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
    private val colorAlpha = Color.alpha(color)
    private val holePath = Path().apply { addRoundRect(hole, radius, radius, Path.Direction.CW) }
    private var drawAlpha = 255

    override fun draw(canvas: Canvas) {
        paint.alpha = colorAlpha * drawAlpha / 255
        canvas.withSave {
            clipOutPath(holePath)
            drawRect(bounds, paint)
        }
    }

    override fun setAlpha(alpha: Int) {
        drawAlpha = alpha
        invalidateSelf()
    }

    override fun getAlpha(): Int = drawAlpha

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

private const val DIM_DURATION = 150L
private const val DEFAULT_DIM_AMOUNT = 0.6f

private fun tabContextMenuTop(
    cardTop: Int,
    cardBottom: Int,
    menuHeight: Int,
    gap: Int,
    areaTop: Int,
    areaBottom: Int,
): Int {
    val roomBelow = areaBottom - cardBottom - gap
    val roomAbove = cardTop - areaTop - gap
    val menuTop = when {
        roomBelow >= menuHeight -> cardBottom + gap
        roomAbove >= menuHeight -> cardTop - gap - menuHeight
        roomBelow >= roomAbove -> areaBottom - menuHeight
        else -> areaTop
    }
    return menuTop.coerceIn(areaTop, maxOf(areaTop, areaBottom - menuHeight))
}
