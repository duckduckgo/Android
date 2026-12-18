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

package com.duckduckgo.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.widget.RemoteViews

/**
 * Builds the search box widget design and counts every widget instance that shows it.
 * Instances are a [SearchBoxWidget] anywhere, or a classic [SearchWidget] docked in a launcher search bar while the
 * searchBoxWidget flag is on. Rendering the design for an unseen widget id fires the added pixel once, and
 * [onWidgetsDeleted] fires the deleted pixel for each tracked id. Classic widgets elsewhere are never counted.
 */
interface SearchBoxWidgetRenderer {

    /**
     * Returns the search box design only when the searchBoxWidget flag is on and the widget is hosted in a launcher
     * search bar. Returns null otherwise, and the caller must then build its own classic views.
     */
    suspend fun renderIfEligible(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
    ): RemoteViews?

    /**
     * Builds the search box design without checking the flag or the host. For [SearchBoxWidget], which always shows it.
     * Other callers should use [renderIfEligible].
     */
    suspend fun render(
        context: Context,
        appWidgetId: Int,
    ): RemoteViews

    /**
     * Fires the deleted pixel for each of [appWidgetIds] that was counted, and forgets them. Other ids are ignored.
     * A counted widget stays counted until deleted, even if the flag later turns off or it leaves the search bar.
     */
    suspend fun onWidgetsDeleted(appWidgetIds: IntArray)
}
