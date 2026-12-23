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

import com.duckduckgo.app.tabs.db.TabsDao
import com.duckduckgo.app.tabs.model.awaitTabDatabaseOperation
import com.duckduckgo.browsermode.api.RegularMode
import com.duckduckgo.common.utils.CurrentTimeProvider
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject

sealed interface InactiveTabsState {
    /** The feature is off. */
    data object Unavailable : InactiveTabsState

    /** The user chose to never move tabs to Inactive Tabs. */
    data object NeverMove : InactiveTabsState

    data class On(
        val thresholdDays: Int,
        val tabIds: Set<String>,
    ) : InactiveTabsState
}

/** The inactive regular tabs. */
interface InactiveTabs {
    val state: Flow<InactiveTabsState>

    /** Makes the tabs active again without selecting them. The selected tab stays the most recently used. */
    suspend fun restore(tabIds: List<String>)

    /** Re-reads the time, so tabs that have aged since the app was foregrounded become inactive. */
    fun refresh()
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class RealInactiveTabs @Inject constructor(
    @RegularMode private val tabsDao: TabsDao,
    private val policy: InactiveTabsPolicy,
    private val timeProvider: CurrentTimeProvider,
    private val dispatchers: DispatcherProvider,
) : InactiveTabs {

    @OptIn(ExperimentalCoroutinesApi::class)
    override val state: Flow<InactiveTabsState> = policy.rule
        .flatMapLatest { rule ->
            when (rule) {
                InactiveTabsRule.Unavailable -> flowOf(InactiveTabsState.Unavailable)
                InactiveTabsRule.NeverMove -> flowOf(InactiveTabsState.NeverMove)
                is InactiveTabsRule.MoveAfter -> tabsDao.flowTabsWithSelection().map { tabs ->
                    InactiveTabsState.On(
                        thresholdDays = rule.days,
                        tabIds = tabs.inactiveTabs(rule.cutoff).mapTo(linkedSetOf()) { it.tabId },
                    )
                }
            }
        }
        .distinctUntilChanged()

    override suspend fun restore(tabIds: List<String>) = withContext(dispatchers.io() + NonCancellable) {
        awaitTabDatabaseOperation {
            tabsDao.restoreTabs(tabIds, timeProvider.localDateTimeNow())
        }
    }

    override fun refresh() = policy.refresh()
}
