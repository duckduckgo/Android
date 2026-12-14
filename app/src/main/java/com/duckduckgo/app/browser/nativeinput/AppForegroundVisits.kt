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

package com.duckduckgo.app.browser.nativeinput

import com.duckduckgo.browser.api.BrowserLifecycleObserver
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

/** Counts the app's visits to the foreground, so state can tell whether it was recorded in the current visit. */
interface AppForegroundVisits {
    val current: StateFlow<Int>
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class, binding = binding<AppForegroundVisits>())
@ContributesIntoSet(AppScope::class, binding = binding<BrowserLifecycleObserver>())
class RealAppForegroundVisits @Inject constructor() : AppForegroundVisits, BrowserLifecycleObserver {
    private val visits = MutableStateFlow(0)
    override val current: StateFlow<Int> = visits.asStateFlow()

    override fun onOpen(isFreshLaunch: Boolean) {
        visits.value++
    }
}
