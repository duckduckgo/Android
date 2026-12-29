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

import android.view.View
import androidx.recyclerview.widget.RecyclerView.ViewHolder
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.duckduckgo.app.tabs.model.TabSwitcherData.LayoutType
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(manifest = Config.NONE)
class TabTouchHelperTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val touchHelper = TabTouchHelper(
        numberGridColumns = 2,
        touchSlop = 10,
        onTabSwiped = {},
        onTabMoved = { _, _ -> true },
        onTabDraggingStarted = {},
        onTabLongPressed = { false },
        onTabDragged = {},
        onTabDraggingFinished = {},
    )

    @Test
    fun whenGridDragAlignsWithTabInTheSameColumnThenItTargetsThatTab() {
        val dragged = tabAt(left = 110, top = 110)
        val target = tabAt(left = 110, top = 0)

        assertSame(target, touchHelper.chooseDropTarget(dragged, listOf(target), curX = 110, curY = 0))
    }

    @Test
    fun whenGridDragOverlapsTwoTabsThenItTargetsTheTabUnderItsCenter() {
        val dragged = tabAt(left = 0, top = 110)
        val adjacent = tabAt(left = 0, top = 0)
        val target = tabAt(left = 110, top = 0)

        assertSame(target, touchHelper.chooseDropTarget(dragged, listOf(adjacent, target), curX = 70, curY = 0))
    }

    @Test
    fun whenGridDragCenterIsBetweenTabsThenItHasNoTarget() {
        val dragged = tabAt(left = 0, top = 110)
        val leftTab = tabAt(left = 0, top = 0)
        val rightTab = tabAt(left = 110, top = 0)

        assertNull(touchHelper.chooseDropTarget(dragged, listOf(leftTab, rightTab), curX = 55, curY = 0))
    }

    @Test
    fun whenListDragAlignsWithAnotherTabThenItUsesTheDefaultDropTargetBehavior() {
        touchHelper.onLayoutTypeChanged(LayoutType.LIST)
        val dragged = tabAt(left = 0, top = 110)
        val target = tabAt(left = 0, top = 0)

        assertNull(touchHelper.chooseDropTarget(dragged, listOf(target), curX = 0, curY = 0))
        assertSame(target, touchHelper.chooseDropTarget(dragged, listOf(target), curX = 0, curY = -1))
    }

    private fun tabAt(left: Int, top: Int): ViewHolder {
        val view = View(context).apply { layout(left, top, left + 100, top + 100) }
        return object : ViewHolder(view) {}
    }
}
