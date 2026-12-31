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

package com.duckduckgo.inactivetabs.impl

import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.common.utils.CurrentTimeProvider
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.inactivetabs.api.InactiveTabsPolicy
import com.duckduckgo.inactivetabs.impl.store.InactiveTabsSettingsStore
import com.duckduckgo.inactivetabs.impl.store.InactiveTabsThresholdSnapshot
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.plus
import java.time.LocalDateTime
import javax.inject.Inject

// The tab repository depends on this class, so this class can't depend on the tab repository.
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class RealInactiveTabsPolicy @Inject constructor(
    private val feature: InactiveTabsFeature,
    private val settingsStore: InactiveTabsSettingsStore,
    private val timeProvider: CurrentTimeProvider,
    private val dispatchers: DispatcherProvider,
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
) : InactiveTabsPolicy {

    // Adding and selecting tabs waits for the cutoff on the database thread, so only the first read goes to disk.
    private val threshold: StateFlow<InactiveTabsThresholdSnapshot?> by lazy {
        settingsStore.thresholdSnapshots.stateIn(appCoroutineScope + dispatchers.io(), SharingStarted.Eagerly, initialValue = null)
    }

    override suspend fun inactiveCutoff(): LocalDateTime? {
        if (!feature.self().isEnabled()) return null
        val snapshot = threshold.filterNotNull().transform { candidate ->
            // A finished write can precede the cache's observation of that write.
            when {
                settingsStore.hasPendingWrites.firstOrNull { !it } == null -> emit(null)
                candidate.writeRevision == settingsStore.writeRevision -> emit(candidate)
            }
        }.firstOrNull() ?: return null
        if (!feature.self().isEnabled()) return null
        return snapshot.threshold.cutoff(timeProvider.localDateTimeNow())
    }
}
