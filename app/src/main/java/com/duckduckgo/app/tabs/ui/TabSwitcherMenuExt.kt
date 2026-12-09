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

import android.view.Gravity
import android.view.Menu
import android.view.View
import androidx.appcompat.content.res.AppCompatResources
import androidx.appcompat.widget.Toolbar
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import com.duckduckgo.app.browser.R
import com.duckduckgo.app.browser.databinding.PopupTabContextMenuBinding
import com.duckduckgo.app.browser.databinding.PopupTabsMenuBinding
import com.duckduckgo.app.browser.navigation.bar.view.BrowserNavigationBarView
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

/**
 * Shows the menu below [card], or above it if it only fits there, lined up with the card's nearer screen edge.
 * With no room on either side, it goes on the side with more room and covers part of the card.
 */
fun PopupMenu.showNextToTab(
    rootView: View,
    card: View,
) {
    val screen = rootView.rootView
    val margin = card.resources.getDimensionPixelSize(commonR.dimen.keyline_4)
    val insets = ViewCompat.getRootWindowInsets(screen)
        ?.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
    val cardLocation = IntArray(2).also(card::getLocationOnScreen)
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
    val alignToCardStart = cardLeft + card.width / 2 < screen.width / 2
    val menuLeft = (if (alignToCardStart) cardLeft else cardLeft + card.width - width)
        .coerceIn(margin, maxOf(margin, screen.width - margin - width))

    showAtLocation(rootView, Gravity.NO_GRAVITY, menuLeft, menuTop)
}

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
