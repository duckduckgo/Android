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

package com.duckduckgo.newtabpage.impl

import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.browsermode.api.BrowserModeDataProvider
import com.duckduckgo.browsermode.api.FireModeAvailability
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.inactivetabs.api.InactiveTabsPolicy
import com.duckduckgo.newtabpage.api.EscapeHatchTarget
import com.duckduckgo.newtabpage.api.EscapeHatchTargetResolver
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import java.time.LocalDateTime
import javax.inject.Inject

@SingleIn(ActivityScope::class)
@ContributesBinding(ActivityScope::class)
class RealEscapeHatchTargetResolver @Inject constructor(
    private val browserMode: BrowserMode,
    private val tabRepositoryProvider: BrowserModeDataProvider<TabRepository>,
    private val fireModeAvailability: FireModeAvailability,
    private val inactiveTabsPolicy: InactiveTabsPolicy,
) : EscapeHatchTargetResolver {

    override suspend fun resolve(): EscapeHatchTarget? {
        // No hatch in Fire mode — also defends against a stale process-global isAfterIdleReturn that
        // was set in Regular before the user switched to Fire.
        if (browserMode == BrowserMode.FIRE) return null

        val candidateModes = if (fireModeAvailability.isAvailable()) {
            listOf(BrowserMode.REGULAR, BrowserMode.FIRE)
        } else {
            listOf(BrowserMode.REGULAR)
        }
        val candidates = candidateModes.mapNotNull { mode ->
            tabRepositoryProvider.forMode(mode).getLastAccessedTab()
                ?.takeUnless { mode == BrowserMode.REGULAR && it.isInactive() }
                ?.let { it to mode }
        }
        val (tab, mode) = candidates.maxByOrNull { (candidate, _) -> candidate.lastAccessTime ?: LocalDateTime.MIN }
            ?: return null
        return EscapeHatchTarget(tab.tabId, mode)
    }

    private suspend fun TabEntity.isInactive(): Boolean {
        val cutoff = inactiveTabsPolicy.inactiveCutoff() ?: return false
        return lastAccessTime?.isBefore(cutoff) == true
    }
}
