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

package com.duckduckgo.app.tabs

import com.duckduckgo.inactivetabs.api.InactiveTabs
import com.duckduckgo.inactivetabs.api.InactiveTabsState
import kotlinx.coroutines.flow.MutableStateFlow

class FakeInactiveTabs : InactiveTabs {
    override val state = MutableStateFlow<InactiveTabsState>(InactiveTabsState.Unavailable)
    override val shouldShowFirstTimeTip = MutableStateFlow(false)
    var tipShownCount = 0
        private set

    override suspend fun onFirstTimeTipShown() {
        tipShownCount++
        shouldShowFirstTimeTip.value = false
    }

    fun givenInactive(vararg tabIds: String) {
        state.value = InactiveTabsState.MoveAfter(days = 21, inactiveTabIds = tabIds.toSet())
    }
}
