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

package com.duckduckgo.app.browser.placebar

import android.content.Context
import android.content.ContextWrapper
import android.view.View
import com.duckduckgo.codegen.annotations.ContributesRemoteFeature
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.feature.toggles.api.Toggle.DefaultFeatureValue

/** The two places the toggle switches between. A Duck.ai tab is in [DuckAi], every other tab in [Web]. */
enum class BrowserPlace { Web, DuckAi }

/** Implemented by the screen that owns the tabs, so the toggle inside a tab's omnibar can ask it to change place. */
interface BrowserPlaceSwitcher {
    fun switchTo(place: BrowserPlace, toggle: View)
}

fun Context.findPlaceSwitcher(): BrowserPlaceSwitcher? = when (this) {
    is BrowserPlaceSwitcher -> this
    is ContextWrapper -> baseContext.findPlaceSwitcher()
    else -> null
}

@ContributesRemoteFeature(
    scope = AppScope::class,
    featureName = "androidDuckAiPlaceToggle",
)
interface DuckAiPlaceToggleFeature {
    @Toggle.InternalAlwaysEnabled
    @Toggle.DefaultValue(DefaultFeatureValue.INTERNAL)
    fun self(): Toggle
}
