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

package com.duckduckgo.app.browser.nativeinput

import com.duckduckgo.codegen.annotations.ContributesRemoteFeature
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.feature.toggles.api.Toggle.DefaultFeatureValue

/**
 * Gates moving the New Tab Page input down to where the Duck.ai chat composer sits when the user picks Duck.ai on
 * the Search/Duck.ai toggle under a top address bar, and back up when they pick Search.
 */
@ContributesRemoteFeature(
    scope = AppScope::class,
    featureName = "duckAiNtpToggleAnimation",
)
interface DuckAiNtpToggleAnimationFeature {
    // Off even in internal builds: it changes where the NTP input sits, so it is flipped on only on purpose.
    @Toggle.DefaultValue(DefaultFeatureValue.FALSE)
    fun self(): Toggle

    /**
     * With the input at the bottom on Duck.ai, Enter inserts a newline and only the card's submit button sends, as in a
     * bottom address bar. Off, the input keeps its address bar's keyboard setup down there and Enter submits.
     */
    @Toggle.DefaultValue(DefaultFeatureValue.FALSE)
    fun enterInsertsNewline(): Toggle
}
