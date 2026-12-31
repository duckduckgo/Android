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

package com.duckduckgo.localmodels.internal

import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.codegen.annotations.PriorityKey
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.localmodels.api.LocalModelError
import com.duckduckgo.localmodels.api.LocalModelRequest
import com.duckduckgo.localmodels.api.LocalModelRunEvent
import com.duckduckgo.localmodels.api.LocalModelState
import com.duckduckgo.localmodels.impl.LocalModelEngine
import com.duckduckgo.localmodels.impl.LocalModelEngine.Companion.PRIORITY_LITERT
import com.duckduckgo.localmodels.impl.LocalModelsSettings
import com.duckduckgo.localmodels.impl.LocalModelsSettingsStore
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@SingleIn(AppScope::class)
@PriorityKey(PRIORITY_LITERT)
@ContributesIntoMap(AppScope::class, binding = binding<LocalModelEngine>())
class LiteRtEngine @Inject constructor(
    settingsStore: LocalModelsSettingsStore,
    devSettings: LocalModelsDevSettings,
    private val deviceMemory: DeviceMemory,
    private val nativeLibrary: LiteRtNativeLibrary,
    @AppCoroutineScope appCoroutineScope: CoroutineScope,
    dispatcherProvider: DispatcherProvider,
) : LocalModelEngine {
    override val id: String = ID

    // Loaded only once a device passes the other checks, so ineligible devices never map LiteRT's native code.
    private val nativeLibraryLoaded by lazy { nativeLibrary.load() }

    override val state: StateFlow<LocalModelState> =
        combine(
            settingsStore.settings,
            devSettings.minRamGbOverride(),
            devSettings.forceLiteRtEligible(),
        ) { settings, minRamGbOverride, skipDeviceChecks ->
            when {
                !settings.allowsLiteRt() -> LocalModelState.Unsupported
                !skipDeviceChecks && !deviceFits(minRamGbOverride ?: settings.minRamGb) -> LocalModelState.Unsupported
                !nativeLibraryLoaded -> LocalModelState.Unsupported
                else -> LocalModelState.NotSetUp()
            }
        }
            .flowOn(dispatcherProvider.io())
            .stateIn(appCoroutineScope, SharingStarted.Eagerly, LocalModelState.Unsupported)

    override fun refresh() = Unit

    override fun setUp() = Unit

    override fun remove() = Unit

    override fun run(request: LocalModelRequest): Flow<LocalModelRunEvent> =
        flowOf(LocalModelRunEvent.Failed(LocalModelError.MODEL_UNAVAILABLE))

    private fun LocalModelsSettings.allowsLiteRt(): Boolean = enabled && runtimes?.contains(ID) != false

    // Devices report less than their marketed RAM (an 8 GB Pixel 6 reports ~7.4 GiB), so the floor allows 10% slack.
    private fun deviceFits(minRamGb: Int): Boolean =
        ARM64 in deviceMemory.supportedAbis &&
            !deviceMemory.isLowRamDevice &&
            deviceMemory.totalBytes >= (minRamGb * RAM_FLOOR_RATIO * BYTES_PER_GIB).toLong()

    companion object {
        const val ID = "litert"
        private const val ARM64 = "arm64-v8a"
        private const val RAM_FLOOR_RATIO = 0.9
        private const val BYTES_PER_GIB = 1024.0 * 1024 * 1024
    }
}
