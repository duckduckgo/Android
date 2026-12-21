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

import androidx.annotation.IdRes
import com.duckduckgo.app.browser.R

/**
 * The search widgets rendered by [SearchWidgetConfigurator].
 * [backgroundViewId] is the view that receives the themed background drawable, or null when the layout's own
 * resources provide it.
 */
enum class SearchWidgetVariant(
    val allowsDuckAi: Boolean,
    val offersVoiceSearchSetup: Boolean,
    @IdRes val backgroundViewId: Int?,
) {
    SEARCH(allowsDuckAi = true, offersVoiceSearchSetup = false, backgroundViewId = R.id.widgetContainer),
    SEARCH_ONLY(allowsDuckAi = false, offersVoiceSearchSetup = false, backgroundViewId = R.id.widgetContainer),
    SEARCH_AND_FAVORITES(allowsDuckAi = true, offersVoiceSearchSetup = false, backgroundViewId = R.id.widgetSearchBarContainer),
    SEARCH_BOX(allowsDuckAi = true, offersVoiceSearchSetup = true, backgroundViewId = null),
}
