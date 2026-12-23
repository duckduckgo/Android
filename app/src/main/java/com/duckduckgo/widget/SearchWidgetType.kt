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

import android.appwidget.AppWidgetProvider
import com.duckduckgo.app.pixels.AppPixelName

/**
 * A kind of search widget as its added and deleted pixels count it. Several providers can share a type.
 *
 * @property installedKey the preference key that stores whether a widget of this type is placed. Changing it loses that state.
 */
enum class SearchWidgetType(
    val installedKey: String,
    val providers: List<Class<out AppWidgetProvider>>,
    val addedPixel: AppPixelName,
    val deletedPixel: AppPixelName,
) {
    SEARCH(
        installedKey = "search",
        providers = listOf(SearchWidget::class.java, SearchWidgetLight::class.java),
        addedPixel = AppPixelName.SEARCH_WIDGET_ADDED,
        deletedPixel = AppPixelName.SEARCH_WIDGET_DELETED,
    ),
    SEARCH_AND_FAVORITES(
        installedKey = "search_and_favorites",
        providers = listOf(SearchAndFavoritesWidget::class.java),
        addedPixel = AppPixelName.SEARCH_AND_FAVORITES_WIDGET_ADDED,
        deletedPixel = AppPixelName.SEARCH_AND_FAVORITES_WIDGET_DELETED,
    ),
    SEARCH_ONLY(
        installedKey = "search_only",
        providers = listOf(SearchOnlyWidget::class.java),
        addedPixel = AppPixelName.SEARCH_ONLY_WIDGET_ADDED,
        deletedPixel = AppPixelName.SEARCH_ONLY_WIDGET_DELETED,
    ),
}
