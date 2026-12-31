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

import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.common.utils.CurrentTimeProvider
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.FakeToggleStore
import com.duckduckgo.feature.toggles.api.internal.CachedToggleStore
import com.duckduckgo.inactivetabs.impl.store.InactiveTabsSettingsStore
import com.duckduckgo.inactivetabs.impl.store.InactiveTabsThresholdSnapshot
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import org.mockito.kotlin.mock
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
    override val closeThreshold = MutableStateFlow(InactiveTabsCloseThreshold.DEFAULT)
    override val isFirstTimeTipShown = MutableStateFlow(false)

    private val writes = MutableStateFlow(0)
    override val writeRevision: Int
        get() = writes.value
    override val thresholdSnapshots = writes.map { revision -> InactiveTabsThresholdSnapshot(threshold.value, revision) }

    private val pendingWrites = MutableStateFlow(0)
    override val hasPendingWrites = pendingWrites.map { it > 0 }

    var beforeWrite: suspend () -> Unit = {}

    override suspend fun setThreshold(threshold: InactiveTabsThreshold) = write {
        this.threshold.value = threshold
        if (threshold == InactiveTabsThreshold.NEVER) closeThreshold.value = InactiveTabsCloseThreshold.NEVER
    }

    override suspend fun setCloseThreshold(closeThreshold: InactiveTabsCloseThreshold) = write {
        if (threshold.value != InactiveTabsThreshold.NEVER) this.closeThreshold.value = closeThreshold
    }

    override suspend fun setFirstTimeTipShown() {
        isFirstTimeTipShown.value = true
    }

    private suspend fun write(change: () -> Unit) {
        pendingWrites.update { it + 1 }
        try {
            beforeWrite()
            change()
            writes.update { it + 1 }
        } finally {
            pendingWrites.update { it - 1 }
        }
    }
}

/** Keeps what is stored apart from what the flows last emitted, because Room's flows re-query on their own, after the write. */
internal class FakeTabRepository(
    var storedTabs: List<TabEntity> = emptyList(),
    var storedSelectedTabId: String? = null,
) : TabRepository by mock() {
    var beforeTabsAreRead: () -> Unit = {}
    var afterTabsAreRead: () -> Unit = {}

    override val flowTabs = MutableStateFlow(storedTabs)
    override val flowSelectedTab = MutableStateFlow(storedSelectedTab())

    override suspend fun getTabs(): List<TabEntity> {
        beforeTabsAreRead()
        return storedTabs.also { afterTabsAreRead() }
    }

    override suspend fun getSelectedTab(): TabEntity? = storedSelectedTab()

    fun emitTabs() {
        flowTabs.value = storedTabs
    }

    fun emitSelectedTab() {
        flowSelectedTab.value = storedSelectedTab()
    }

    private fun storedSelectedTab() = storedTabs.find { it.tabId == storedSelectedTabId }
}

internal fun inactiveTabsFeature(ioDispatcher: CoroutineDispatcher): InactiveTabsFeature = FakeFeatureToggleFactory.create(
    toggles = InactiveTabsFeature::class.java,
    store = CachedToggleStore(FakeToggleStore()),
    ioDispatcher = ioDispatcher,
)
