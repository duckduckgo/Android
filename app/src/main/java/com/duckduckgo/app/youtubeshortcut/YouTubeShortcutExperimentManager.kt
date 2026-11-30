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

package com.duckduckgo.app.youtubeshortcut

import com.duckduckgo.app.youtubeshortcut.YouTubeShortcutToggles.YouTubeShortcutCohorts
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.withContext
import javax.inject.Inject

interface YouTubeShortcutExperimentManager {
    suspend fun enroll()
    suspend fun isTreatment(): Boolean
}

@ContributesBinding(AppScope::class, binding = binding<YouTubeShortcutExperimentManager>())
@SingleIn(AppScope::class)
class YouTubeShortcutExperimentManagerImpl @Inject constructor(
    private val toggles: YouTubeShortcutToggles,
    private val dispatcherProvider: DispatcherProvider,
) : YouTubeShortcutExperimentManager {

    override suspend fun enroll() = withContext(dispatcherProvider.io()) {
        if (toggles.self().isEnabled()) {
            toggles.youTubeShortcutPromptExperiment().enroll()
        }
    }

    override suspend fun isTreatment(): Boolean = withContext(dispatcherProvider.io()) {
        toggles.self().isEnabled() &&
            toggles.youTubeShortcutPromptExperiment().isEnrolledAndEnabled(YouTubeShortcutCohorts.TREATMENT)
    }
}
