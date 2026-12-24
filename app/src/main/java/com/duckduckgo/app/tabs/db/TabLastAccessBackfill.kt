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
import logcat.LogPriority.ERROR
import logcat.asLog
import logcat.logcat
import javax.inject.Inject

@ContributesIntoSet(AppScope::class, binding = binding<MainProcessLifecycleObserver>())
class TabLastAccessBackfill @Inject constructor(
    @RegularMode private val tabsDao: TabsDao,
    private val tabSwitcherDataStore: TabSwitcherDataStore,
    private val timeProvider: CurrentTimeProvider,
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
) : MainProcessLifecycleObserver {

    override fun onCreate(owner: LifecycleOwner) {
        appCoroutineScope.launch(dispatchers.io()) {
            runCatching { fillInMissingLastAccess() }
                .onFailure { logcat(ERROR) { "Filling in missing tab access times failed, will retry on next start: ${it.asLog()}" } }
        }
    }

    private suspend fun fillInMissingLastAccess() {
        if (tabSwitcherDataStore.isLastAccessBackfillDone().firstOrNull() == true) return

        val now = timeProvider.localDateTimeNow()
        // TabDataRepository reads and writes back whole rows on this thread without a transaction, so an update from another thread could be lost.
        awaitTabDatabaseOperation {
            tabsDao.fillInMissingLastAccess(neverViewedTime = now, viewedTime = now.minusDays(VIEWED_TAB_AGE_DAYS))
        }
        tabSwitcherDataStore.setLastAccessBackfillDone(true)
    }

    private companion object {
        const val VIEWED_TAB_AGE_DAYS = 14L
    }
}
