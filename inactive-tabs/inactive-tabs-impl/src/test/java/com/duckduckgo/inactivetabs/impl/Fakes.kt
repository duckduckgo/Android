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

import com.duckduckgo.common.utils.CurrentTimeProvider
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.FakeToggleStore
import com.duckduckgo.feature.toggles.api.internal.CachedToggleStore
import com.duckduckgo.inactivetabs.impl.store.InactiveTabsSettingsStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.LocalDateTime
import kotlin.coroutines.CoroutineContext

internal class FakeTimeProvider(var now: LocalDateTime) : CurrentTimeProvider {
    override fun elapsedRealtime(): Long = throw UnsupportedOperationException()
    override fun currentTimeMillis(): Long = throw UnsupportedOperationException()
    override fun localDateTimeNow(): LocalDateTime = now
}

/** Its IO work only runs when [runIo] is called, as if every IO worker were busy until then. */
internal class BusyIoDispatcherProvider : DispatcherProvider {
    private val waiting = ArrayDeque<Runnable>()

    private val ioDispatcher = object : CoroutineDispatcher() {
        override fun dispatch(context: CoroutineContext, block: Runnable) {
            waiting.addLast(block)
        }
    }

    override fun io(): CoroutineDispatcher = ioDispatcher

    fun runIo() {
        while (waiting.isNotEmpty()) waiting.removeFirst().run()
    }
}

internal class FakeInactiveTabsSettingsStore : InactiveTabsSettingsStore {
    override val threshold = MutableStateFlow(InactiveTabsThreshold.DEFAULT)
    override val isFirstTimeTipShown = MutableStateFlow(false)

    override suspend fun setThreshold(threshold: InactiveTabsThreshold) {
        this.threshold.value = threshold
    }

    override suspend fun setFirstTimeTipShown() {
        isFirstTimeTipShown.value = true
    }
}

internal fun inactiveTabsFeature(ioDispatcher: CoroutineDispatcher): InactiveTabsFeature = FakeFeatureToggleFactory.create(
    toggles = InactiveTabsFeature::class.java,
    store = CachedToggleStore(FakeToggleStore()),
    ioDispatcher = ioDispatcher,
)
