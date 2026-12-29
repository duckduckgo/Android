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

/**
 * Where each tab in the grid sits in the full tab list, which also has the tabs that the grid leaves out.
 *
 * Follows the moves of a drag itself, because the tab list can still be behind them when the next move comes in.
 */
class TabPositions(positions: List<Int>) {
    private val positions = positions.toMutableList()

    val size: Int get() = positions.size

    /**
     * Moves a tab in the grid. Returns the same move in the full list, as the indexes to move from and to,
     * or null when the grid has no such tabs.
     */
    fun move(
        fromIndex: Int,
        toIndex: Int,
    ): Pair<Int, Int>? {
        val from = positions.getOrNull(fromIndex) ?: return null
        val to = positions.getOrNull(toIndex) ?: return null
        positions.removeAt(fromIndex)
        positions.replaceAll { position ->
            val afterRemoval = if (position > from) position - 1 else position
            if (afterRemoval >= to) afterRemoval + 1 else afterRemoval
        }
        positions.add(toIndex, to)
        return from to to
    }
}
