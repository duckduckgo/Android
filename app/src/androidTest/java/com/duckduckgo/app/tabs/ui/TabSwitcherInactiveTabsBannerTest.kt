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

package com.duckduckgo.app.tabs.ui

import android.content.Context
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.view.ContextThemeWrapper
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.RecyclerView.ViewHolder
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.duckduckgo.app.browser.R
import com.duckduckgo.app.tabs.ui.TabSwitcherAdapter.TabSwitcherViewHolder.Companion.INACTIVE_TABS_BANNER
import com.duckduckgo.app.tabs.ui.TabSwitcherItem.InactiveTabsBanner
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.ViewState.Mode
import com.duckduckgo.common.test.CoroutineTestRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import com.duckduckgo.mobile.android.R as CommonR

@RunWith(AndroidJUnit4::class)
class TabSwitcherInactiveTabsBannerTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val context: Context =
        ContextThemeWrapper(InstrumentationRegistry.getInstrumentation().targetContext, CommonR.style.Theme_DuckDuckGo_Light)
    private val recyclerView = RecyclerView(context).apply { layoutManager = LinearLayoutManager(context) }
    private val listener: InactiveTabsBannerListener = mock()
    private val banner = InactiveTabsBanner(tabIds = List(5) { "$it" }, thresholdDays = 21, canDeleteSiteData = true)

    @Test
    fun bannerIsReadAsOneButton() {
        val view = bind(banner).itemView

        assertEquals("5 Inactive Tabs", view.findViewById<TextView>(R.id.inactiveTabsBannerTitle).text.toString())
        assertEquals("Last used 21+ days ago", view.findViewById<TextView>(R.id.inactiveTabsBannerSubtitle).text.toString())
        assertEquals("5 Inactive Tabs, Last used 21+ days ago", view.contentDescription)
        assertEquals(Button::class.java.name, view.createAccessibilityNodeInfo().className)
        assertTrue(view.isClickable)
    }

    @Test
    fun menuActionsAreAvailableAsAccessibilityActions() {
        val view = bind(banner).itemView

        val actions = view.menuActions()
        assertEquals(listOf("Restore 5 Tabs", "Close 5 Tabs", "Delete 5 Tabs", "Inactive Tabs Settings"), actions.map { it.label })

        view.performAccessibilityAction(actions[1].id, null)
        verify(listener).onInactiveTabsBannerActionSelected(banner, InactiveTabsBannerAction.CLOSE)
    }

    @Test
    fun whenBoundAgainThenAccessibilityActionsAreReplaced() {
        val holder = bind(banner)
        val oneTab = InactiveTabsBanner(tabIds = listOf("1"), thresholdDays = 7, canDeleteSiteData = false)

        adapterShowing(oneTab).onBindViewHolder(holder, 0)

        assertEquals(listOf("Restore Tab", "Close Tab", "Inactive Tabs Settings"), holder.itemView.menuActions().map { it.label })
    }

    @Test
    fun tapAndLongPressReachTheListener() {
        val view = bind(banner).itemView

        view.performClick()
        verify(listener).onInactiveTabsBannerClicked()
        assertTrue(view.performLongClick())
        verify(listener).onInactiveTabsBannerLongClicked(banner)
    }

    @Test
    fun bannerCanBeSwipedButNotDragged() {
        val holder = bind(banner)
        val touchHelper = touchHelper()

        val swipeOnly = ItemTouchHelper.Callback.makeMovementFlags(0, ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT)
        assertEquals(swipeOnly, touchHelper.getMovementFlags(recyclerView, holder))

        touchHelper.mode = Mode.Selection()
        assertEquals(0, touchHelper.getMovementFlags(recyclerView, holder))
    }

    @Test
    fun whenSwipedBannerIsReusedThenItIsVisible() {
        val holder = bind(banner)
        holder.itemView.alpha = 0f

        touchHelper().clearView(recyclerView, holder)

        assertEquals(1f, holder.itemView.alpha)
    }

    private fun adapterShowing(banner: InactiveTabsBanner) =
        TabSwitcherAdapter(mock(), mock(), mock(), mock(), mock(), TrackerCountAnimator(), mock(), mock()).apply {
            setInactiveTabsBannerListener(listener)
            updateData(listOf(banner))
        }

    private fun bind(banner: InactiveTabsBanner): ViewHolder {
        val adapter = adapterShowing(banner)
        return adapter.onCreateViewHolder(recyclerView, INACTIVE_TABS_BANNER).also { adapter.onBindViewHolder(it, 0) }
    }

    private fun View.menuActions(): List<AccessibilityNodeInfo.AccessibilityAction> =
        createAccessibilityNodeInfo().actionList.filter { it.label != null && it.id != AccessibilityNodeInfo.ACTION_LONG_CLICK }

    private fun touchHelper() = TabTouchHelper(
        numberGridColumns = 2,
        touchSlop = 8,
        onTabSwiped = {},
        onTabMoved = { _, _ -> },
        onTabDraggingStarted = {},
        onTabLongPressed = { false },
        onTabDragged = {},
        onTabDraggingFinished = {},
    )
}
