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

import android.graphics.Rect
import android.graphics.RectF
import com.duckduckgo.app.browser.tabs.transition.SwitcherOpenCapture

sealed interface SwitcherOpenPlan {
    data class Zoom(
        val target: RectF,
        val clip: Rect,
    ) : SwitcherOpenPlan

    data object Fade : SwitcherOpenPlan

    data object None : SwitcherOpenPlan
}

fun coverPlan(
    capture: SwitcherOpenCapture,
    windowWidth: Int,
    windowHeight: Int,
): Boolean = capture.window.width == windowWidth && capture.window.height == windowHeight

fun planFor(
    capture: SwitcherOpenCapture,
    activeTabId: String?,
    isGrid: Boolean,
    activeCard: Rect?,
    recyclerVisible: Rect,
    timedOut: Boolean,
): SwitcherOpenPlan {
    if (activeTabId != capture.tabId) return SwitcherOpenPlan.None
    if (timedOut || !isGrid || capture.cardPreview == null || activeCard == null) return SwitcherOpenPlan.Fade
    if (!recyclerVisible.contains(activeCard)) return SwitcherOpenPlan.Fade
    return SwitcherOpenPlan.Zoom(landingRect(RectF(activeCard), capture.page.width(), capture.page.height()), Rect(activeCard))
}
