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
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.lifecycle.MainProcessLifecycleObserver
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.browsermode.api.RegularMode
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import javax.inject.Inject

@ContributesIntoSet(
    scope = AppScope::class,
    binding = binding<MainProcessLifecycleObserver>(),
)
class InactiveTabsDailyPixelSender @Inject constructor(
    private val inactiveTabs: InactiveTabs,
    private val settingsStore: InactiveTabsSettingsStore,
    @RegularMode private val tabRepository: TabRepository,
    private val pixel: Pixel,
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
) : MainProcessLifecycleObserver {

    override fun onStart(owner: LifecycleOwner) {
        appCoroutineScope.launch(dispatchers.io()) {
            inactiveTabs.refresh()
            val inactiveCount = when (val state = inactiveTabs.state.firstOrNull()) {
                null, InactiveTabsState.Unavailable -> return@launch
                InactiveTabsState.NeverMove -> 0
                is InactiveTabsState.On -> state.tabIds.size
            }
            val moveThreshold = settingsStore.moveThreshold.firstOrNull() ?: return@launch
            val closeThreshold = settingsStore.closeThreshold.firstOrNull() ?: return@launch

            pixel.fireInactiveTabsDaily(
                InactiveTabsPixelName.STATE,
                mapOf(
                    InactiveTabsPixelParameter.MOVE_SETTING to moveThreshold.pixelValue,
                    InactiveTabsPixelParameter.CLOSE_SETTING to closeThreshold.pixelValue,
                    InactiveTabsPixelParameter.INACTIVE_BUCKET to openTabsBucket(inactiveCount),
                ),
            )
            pixel.fireInactiveTabsDaily(
                InactiveTabsPixelName.NO_LAST_ACCESS,
                mapOf(
                    InactiveTabsPixelParameter.NO_LAST_ACCESS_BUCKET to
                        openTabsBucket(tabRepository.getTabs().count { it.lastAccessTime == null }),
                ),
            )
        }
    }
}
