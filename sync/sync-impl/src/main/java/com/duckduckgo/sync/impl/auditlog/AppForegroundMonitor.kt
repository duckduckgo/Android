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

package com.duckduckgo.sync.impl.auditlog

import androidx.lifecycle.LifecycleOwner
import com.duckduckgo.app.lifecycle.MainProcessLifecycleObserver
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import javax.inject.Inject

interface AppForegroundMonitor {
    /** False until the app first comes to the front, so a process started by a background job reads as in the background. */
    fun isInForeground(): Boolean
}

@ContributesBinding(scope = AppScope::class, binding = binding<AppForegroundMonitor>())
@ContributesIntoSet(scope = AppScope::class, binding = binding<MainProcessLifecycleObserver>())
@SingleIn(AppScope::class)
class RealAppForegroundMonitor @Inject constructor() : AppForegroundMonitor, MainProcessLifecycleObserver {

    @Volatile
    private var inForeground = false

    override fun isInForeground(): Boolean = inForeground

    override fun onStart(owner: LifecycleOwner) {
        inForeground = true
    }

    override fun onStop(owner: LifecycleOwner) {
        inForeground = false
    }
}
