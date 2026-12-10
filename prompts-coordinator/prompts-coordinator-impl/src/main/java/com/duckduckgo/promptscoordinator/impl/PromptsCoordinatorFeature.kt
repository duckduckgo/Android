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

package com.duckduckgo.promptscoordinator.impl

import com.duckduckgo.codegen.annotations.ContributesRemoteFeature
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.feature.toggles.api.Toggle.DefaultFeatureValue

/**
 * Kill-switch for the prompts-coordinator. When enabled, the coordinator owns all prompt gaps and
 * the Modal Coordinator's internal 24h window is bypassed; when disabled, the Modal Coordinator
 * and the RMF card fall back to their independent behaviour. Gap values are declared per type in
 * [com.duckduckgo.promptscoordinator.api.PromptType] and deliberately not remote-configurable.
 */
@ContributesRemoteFeature(
    scope = AppScope::class,
    featureName = "promptsCoordinator",
)
interface PromptsCoordinatorFeature {

    @Toggle.DefaultValue(DefaultFeatureValue.TRUE)
    fun self(): Toggle

    /** When enabled, no modal is evaluated in a foreground arrival that came with an intent rather than from the launcher or Recents. */
    @Toggle.DefaultValue(DefaultFeatureValue.TRUE)
    fun skipPromptsOnIntentLaunch(): Toggle

    /**
     * When enabled, no modal is evaluated in a foreground arrival that comes back soon after the app left, such as a
     * return from a password manager. Settings: `{"minTimeAwaySeconds": 1800}`, defaulting to 30 minutes.
     */
    @Toggle.DefaultValue(DefaultFeatureValue.TRUE)
    fun skipPromptsOnQuickReturn(): Toggle
}
