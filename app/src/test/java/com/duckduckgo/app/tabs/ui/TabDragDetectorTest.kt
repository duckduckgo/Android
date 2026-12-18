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

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TabDragDetectorTest {

    private val testee = TabDragDetector(touchSlop = 10)

    @Test
    fun whenTabDoesNotMoveAfterLongPressThenNoDragDetected() {
        testee.onLongPress()

        assertFalse(testee.onMove(dX = 0f, dY = 0f))
    }

    @Test
    fun whenTabMovesWithinTouchSlopThenNoDragDetected() {
        testee.onLongPress()

        assertFalse(testee.onMove(dX = 10f, dY = 0f))
        assertFalse(testee.onMove(dX = 0f, dY = -10f))
        assertFalse(testee.onMove(dX = 7f, dY = 7f))
    }

    @Test
    fun whenTabMovesPastTouchSlopHorizontallyThenDragDetected() {
        testee.onLongPress()

        assertTrue(testee.onMove(dX = -11f, dY = 0f))
    }

    @Test
    fun whenTabMovesPastTouchSlopVerticallyThenDragDetected() {
        testee.onLongPress()

        assertTrue(testee.onMove(dX = 0f, dY = 11f))
    }

    @Test
    fun whenTabMovesPastTouchSlopDiagonallyThenDragDetected() {
        testee.onLongPress()

        assertTrue(testee.onMove(dX = 8f, dY = 8f))
    }

    @Test
    fun whenTabKeepsMovingThenDragDetectedOnlyOnce() {
        testee.onLongPress()

        assertTrue(testee.onMove(dX = 20f, dY = 0f))
        assertFalse(testee.onMove(dX = 40f, dY = 0f))
        assertFalse(testee.onMove(dX = 0f, dY = 0f))
        assertFalse(testee.onMove(dX = 40f, dY = 40f))
    }

    @Test
    fun whenTabIsLongPressedAgainThenNextDragDetected() {
        testee.onLongPress()
        testee.onMove(dX = 20f, dY = 0f)

        testee.onLongPress()

        assertFalse(testee.onMove(dX = 0f, dY = 0f))
        assertTrue(testee.onMove(dX = 0f, dY = 20f))
    }
}
