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

package com.duckduckgo.app.tabs.db

import androidx.lifecycle.LifecycleOwner
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.lifecycle.MainProcessLifecycleObserver
import com.duckduckgo.app.tabs.model.awaitTabDatabaseOperation
import com.duckduckgo.app.tabs.store.TabSwitcherDataStore
import com.duckduckgo.browsermode.api.RegularMode
import com.duckduckgo.common.utils.CurrentTimeProvider
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Gives regular tabs from before last access was always recorded an estimated time, once, so that they can become inactive.
 *
 * A tab that was never viewed can safely count as used now, because it is never offered as the last used tab. A viewed one gets an older
 * time, to rank below tabs that were really used recently without being close to closing automatically.
 */
@ContributesIntoSet(
    scope = AppScope::class,
    binding = binding<MainProcessLifecycleObserver>(),
)
class MissingLastAccessFiller @Inject constructor(
    @RegularMode private val tabsDao: TabsDao,
    private val tabSwitcherDataStore: TabSwitcherDataStore,
    private val timeProvider: CurrentTimeProvider,
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
) : MainProcessLifecycleObserver {

    override fun onCreate(owner: LifecycleOwner) {
        appCoroutineScope.launch(dispatchers.io()) {
            if (tabSwitcherDataStore.isMissingLastAccessFilledIn().firstOrNull() != false) return@launch

            awaitTabDatabaseOperation {
                val now = timeProvider.localDateTimeNow()
                tabsDao.fillInMissingLastAccess(viewed = now.minusDays(VIEWED_TAB_AGE_DAYS), neverViewed = now)
            }
            tabSwitcherDataStore.setMissingLastAccessFilledIn()
        }
    }

    private companion object {
        const val VIEWED_TAB_AGE_DAYS = 14L
    }
}
