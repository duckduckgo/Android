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

package com.duckduckgo.app.browser.tabs.transition

import androidx.annotation.MainThread
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.common.utils.CurrentTimeProvider
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds

@MainThread
interface PendingSwitcherOpen {
    fun register(capture: SwitcherOpenCapture)

    fun consume(): SwitcherOpenCapture?

    fun clear()
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class RealPendingSwitcherOpen @Inject constructor(
    private val currentTimeProvider: CurrentTimeProvider,
    @param:AppCoroutineScope private val appCoroutineScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
) : PendingSwitcherOpen {

    private var pending: Entry? = null
    private var expiry: Job? = null

    override fun register(capture: SwitcherOpenCapture) {
        clear()
        val entry = Entry(capture, currentTimeProvider.elapsedRealtime())
        pending = entry
        expiry = appCoroutineScope.launch(dispatchers.main()) {
            delay(PENDING_TTL_MS.milliseconds)
            if (pending === entry) pending = null
        }
    }

    override fun consume(): SwitcherOpenCapture? {
        val entry = pending ?: return null
        clear()
        return entry.capture.takeIf { currentTimeProvider.elapsedRealtime() - entry.registeredAt <= PENDING_TTL_MS }
    }

    override fun clear() {
        expiry?.cancel()
        expiry = null
        pending = null
    }

    private class Entry(
        val capture: SwitcherOpenCapture,
        val registeredAt: Long,
    )

    private companion object {
        const val PENDING_TTL_MS = 3_000L
    }
}
