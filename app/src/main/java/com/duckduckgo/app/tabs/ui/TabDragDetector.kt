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
 * Tells a long-press that turns into a drag apart from one that stays in place.
 */
class TabDragDetector(private val touchSlop: Int) {

    private var hasDragged = false

    fun onLongPress() {
        hasDragged = false
    }

    /**
     * Returns true the first time the tab moves past the touch slop after a long-press.
     */
    fun onMove(
        dX: Float,
        dY: Float,
    ): Boolean {
        if (hasDragged || dX * dX + dY * dY <= touchSlop * touchSlop) return false
        hasDragged = true
        return true
    }
}
