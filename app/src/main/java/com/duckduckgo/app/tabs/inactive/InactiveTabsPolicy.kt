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

package com.duckduckgo.app.tabs.inactive

import androidx.lifecycle.LifecycleOwner
import com.duckduckgo.app.lifecycle.MainProcessLifecycleObserver
import com.duckduckgo.app.tabs.db.TabWithSelection
import com.duckduckgo.app.tabs.inactive.InactiveTabsRule.MoveAfter
import com.duckduckgo.app.tabs.inactive.InactiveTabsRule.NeverMove
import com.duckduckgo.app.tabs.inactive.InactiveTabsRule.Unavailable
import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.common.utils.CurrentTimeProvider
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import javax.inject.Inject

/**
 * The only place that decides whether a tab is inactive.
 *
 * @param cutoff tabs last used before this are inactive; null means no tab is.
 */
fun TabEntity.isInactive(
    cutoff: LocalDateTime?,
    selectedTabId: String?,
): Boolean = cutoff != null && tabId != selectedTabId && lastAccessTime?.isBefore(cutoff) == true

fun List<TabWithSelection>.activeTabs(cutoff: LocalDateTime?): List<TabEntity> = filterNot { it.isInactive(cutoff) }.map { it.tab }

fun List<TabWithSelection>.inactiveTabs(cutoff: LocalDateTime?): List<TabEntity> = filter { it.isInactive(cutoff) }.map { it.tab }

private fun TabWithSelection.isInactive(cutoff: LocalDateTime?): Boolean =
    tab.isInactive(cutoff, selectedTabId = tab.tabId.takeIf { selected })

sealed interface InactiveTabsRule {
    val cutoff: LocalDateTime?

    data object Unavailable : InactiveTabsRule {
        override val cutoff = null
    }

    data object NeverMove : InactiveTabsRule {
        override val cutoff = null
    }

    data class MoveAfter(
        val days: Int,
        override val cutoff: LocalDateTime,
    ) : InactiveTabsRule
}

/** Applies to regular tabs only. Depends on nothing that reads tabs, so the tab repository can use it. */
interface InactiveTabsPolicy {
    /** Follows flag and setting changes at once. Time only moves on when the app is foregrounded or [refresh] is called. */
    val rule: Flow<InactiveTabsRule>

    /** The cutoff as of now, or null when no tab can be inactive. */
    suspend fun inactiveCutoff(): LocalDateTime?

    fun refresh()
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class, binding = binding<InactiveTabsPolicy>())
@ContributesIntoSet(AppScope::class, binding = binding<MainProcessLifecycleObserver>())
class RealInactiveTabsPolicy @Inject constructor(
    private val feature: InactiveTabsFeature,
    private val settingsStore: InactiveTabsSettingsStore,
    private val timeProvider: CurrentTimeProvider,
    private val dispatchers: DispatcherProvider,
) : InactiveTabsPolicy, MainProcessLifecycleObserver {

    private val now = MutableStateFlow(timeProvider.localDateTimeNow())

    @OptIn(ExperimentalCoroutinesApi::class)
    override val rule: Flow<InactiveTabsRule> = feature.self().enabled()
        .distinctUntilChanged()
        .flatMapLatest { enabled ->
            if (enabled) combine(settingsStore.moveThreshold, now, ::ruleFor) else flowOf(Unavailable)
        }
        .distinctUntilChanged()

    override suspend fun inactiveCutoff(): LocalDateTime? = withContext(dispatchers.io()) {
        if (feature.self().isEnabled()) {
            settingsStore.moveThreshold.firstOrNull()?.let { ruleFor(it, timeProvider.localDateTimeNow()).cutoff }
        } else {
            null
        }
    }

    override fun refresh() {
        now.value = timeProvider.localDateTimeNow()
    }

    override fun onStart(owner: LifecycleOwner) {
        refresh()
    }

    private fun ruleFor(
        threshold: MoveThreshold,
        now: LocalDateTime,
    ): InactiveTabsRule = threshold.days?.let { MoveAfter(it, now.minusDays(it.toLong())) } ?: NeverMove
}
