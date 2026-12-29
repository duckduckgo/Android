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

import androidx.lifecycle.LifecycleOwner
import com.duckduckgo.app.lifecycle.MainProcessLifecycleObserver
import com.duckduckgo.common.utils.CurrentTimeProvider
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalDateTime
import javax.inject.Inject

/**
 * The time tabs are compared against. It moves only when the app comes to the foreground or on [refresh].
 *
 * Kept apart from [RealInactiveTabs] because lifecycle observers are created at app start, which would create the tab repository too.
 */
@SingleIn(AppScope::class)
@ContributesIntoSet(AppScope::class, binding = binding<MainProcessLifecycleObserver>())
class InactiveTabsClock @Inject constructor(
    private val timeProvider: CurrentTimeProvider,
) : MainProcessLifecycleObserver {

    private val _now = MutableStateFlow(timeProvider.localDateTimeNow())
    val now: StateFlow<LocalDateTime> = _now.asStateFlow()

    override fun onStart(owner: LifecycleOwner) = refresh()

    fun refresh() {
        _now.value = timeProvider.localDateTimeNow()
    }
}
