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
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.app.tabs.model.isAboutBlank
import com.duckduckgo.browsermode.api.RegularMode
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.inactivetabs.api.InactiveTabs
import com.duckduckgo.inactivetabs.api.InactiveTabsState
import com.duckduckgo.inactivetabs.impl.store.InactiveTabsSettingsStore
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.flow.shareIn
import java.time.LocalDateTime
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class RealInactiveTabs @Inject constructor(
    @RegularMode private val tabRepository: TabRepository,
    private val feature: InactiveTabsFeature,
    private val settingsStore: InactiveTabsSettingsStore,
    private val clock: InactiveTabsClock,
    dispatchers: DispatcherProvider,
    @AppCoroutineScope appCoroutineScope: CoroutineScope,
) : InactiveTabs {

    private val sharedState: Flow<InactiveTabsState> = feature.self().enabled()
        .distinctUntilChanged()
        .flatMapLatest { isEnabled -> if (isEnabled) stateForThreshold() else flowOf(InactiveTabsState.Unavailable) }
        .distinctUntilChanged()
        .flowOn(dispatchers.io())
        .shareIn(appCoroutineScope, SharingStarted.WhileSubscribed(replayExpirationMillis = 0), replay = 1)
        .onSubscription { clock.refresh() }

    // Every tab list and count waits for the first state. With the feature off it is known right away, so they don't wait for IO.
    override val state: Flow<InactiveTabsState> = flow {
        if (!feature.self().isEnabled()) emit(InactiveTabsState.Unavailable)
        emitAll(sharedState)
    }.distinctUntilChanged()

    override val shouldShowFirstTimeTip: Flow<Boolean> = combine(
        state,
        settingsStore.isFirstTimeTipShown,
    ) { state, isShown ->
        !isShown && state is InactiveTabsState.MoveAfter && state.inactiveTabIds.isNotEmpty()
    }.distinctUntilChanged()

    override suspend fun onFirstTimeTipShown() = settingsStore.setFirstTimeTipShown()

    private fun stateForThreshold(): Flow<InactiveTabsState> = settingsStore.threshold.flatMapLatest { threshold ->
        when (val days = threshold.days) {
            null -> flowOf(InactiveTabsState.NeverMove)
            else -> inactiveTabIds(threshold).map { InactiveTabsState.MoveAfter(days, it) }
        }
    }

    // The two repository flows query on their own, so they can briefly disagree. They only say when to look, and what counts is read again.
    private fun inactiveTabIds(threshold: InactiveTabsThreshold): Flow<Set<String>> =
        combine(tabRepository.flowTabs, tabRepository.flowSelectedTab, clock.now) { _, _, now -> now }
            .conflate()
            .map { now -> tabRepository.readInactiveTabIds(threshold.cutoff(now)) }
}

private suspend fun TabRepository.readInactiveTabIds(cutoff: LocalDateTime?): Set<String> {
    if (cutoff == null) return emptySet()
    // The selection can move while the tabs are read, so a tab selected before or after the read doesn't count as inactive.
    val selectedBefore = getSelectedTab()?.tabId
    val tabs = getTabs()
    val selectedAfter = getSelectedTab()?.tabId
    return tabs
        // A blank tab has nothing to come back to, and New Tab reuses it. An about:blank popup has no url either, but it is a page.
        .filterNot { it.url.isNullOrBlank() && !it.isAboutBlank }
        .filter { it.tabId != selectedBefore && it.tabId != selectedAfter && it.lastAccessTime?.isBefore(cutoff) == true }
        .mapTo(mutableSetOf()) { it.tabId }
}
