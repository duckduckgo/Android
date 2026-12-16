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

package com.duckduckgo.settings.api.promo

import android.view.View
import android.widget.ScrollView
import androidx.core.widget.NestedScrollView

/**
 * Draws attention to a setting on a promo's landing screen. Call it once [setting] is in the hierarchy; it waits
 * for layout itself.
 */
interface SettingHighlighter {
    /** Scrolls [scrollView] so [setting] is at the top, then pulses the background of [setting]. */
    fun scrollToAndHighlight(scrollView: ScrollView, setting: View)

    /** [NestedScrollView] variant of the [ScrollView] overload. */
    fun scrollToAndHighlight(scrollView: NestedScrollView, setting: View)
}
