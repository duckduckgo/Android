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

package com.duckduckgo.app.tabs.ui.transition

import android.graphics.RectF
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SwitcherOpenFramesTest {

    private val from = RectF(0f, 200f, 1080f, 2200f)
    private val to = RectF(100f, 300f, 154f, 400f)
    private val card = RectF(100f, 300f, 154f, 360f)

    @Test
    fun whenProgressIsZeroThenPageFillsItsWindowRect() {
        val frame = zoomFrame(0f, from, to, card, endCornerRadius = 12f)

        assertRect(from, frame.pageRect)
        assertRect(from, frame.clip)
        assertEquals(0f, frame.cornerRadius, DELTA)
        assertEquals(1f, frame.backdropAlpha, DELTA)
        assertEquals(0f, frame.revealAlpha, DELTA)
    }

    @Test
    fun whenProgressIsOneThenPageLandsOnTarget() {
        val frame = zoomFrame(1f, from, to, card, endCornerRadius = 12f)

        assertRect(to, frame.pageRect)
        assertRect(card, frame.clip)
        assertEquals(12f, frame.cornerRadius, DELTA)
        assertEquals(0f, frame.backdropAlpha, DELTA)
        assertEquals(1f, frame.revealAlpha, DELTA)
    }

    @Test
    fun whenProgressIsHalfThenBackdropIsGone() {
        assertEquals(0f, zoomFrame(0.4f, from, to, card, endCornerRadius = 12f).backdropAlpha, DELTA)
        assertEquals(0f, zoomFrame(0.5f, from, to, card, endCornerRadius = 12f).backdropAlpha, DELTA)
    }

    @Test
    fun whenZoomingThenPageKeepsItsAspect() {
        val rect = zoomFrame(0.3f, from, to, card, endCornerRadius = 12f).pageRect

        assertEquals(from.width() / from.height(), rect.width() / rect.height(), DELTA)
    }

    @Test
    fun whenLandingThenPageFillsTheCardWidthFromItsTop() {
        assertRect(RectF(10f, 20f, 510f, 1020f), landingRect(RectF(10f, 20f, 510f, 465f), pageWidth = 1000, pageHeight = 2000))
    }

    @Test
    fun whenPageIsWiderThanTheCardThenPageFillsTheCardHeightCentred() {
        assertRect(RectF(-90f, 20f, 610f, 300f), landingRect(RectF(10f, 20f, 510f, 300f), pageWidth = 2000, pageHeight = 800))
    }

    @Test
    fun whenHalfwayThenVisibleAreaIsBetweenThePageAndTheCard() {
        assertRect(RectF(50f, 250f, 617f, 1280f), zoomFrame(0.5f, from, to, card, endCornerRadius = 12f).clip)
    }

    private fun assertRect(
        expected: RectF,
        actual: RectF,
    ) {
        assertEquals(expected.left, actual.left, DELTA)
        assertEquals(expected.top, actual.top, DELTA)
        assertEquals(expected.right, actual.right, DELTA)
        assertEquals(expected.bottom, actual.bottom, DELTA)
    }

    private companion object {
        const val DELTA = 0.01f
    }
}
