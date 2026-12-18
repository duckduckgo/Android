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

package com.duckduckgo.duckchat.impl.localmodels

import androidx.lifecycle.LifecycleOwner
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.lifecycle.MainProcessLifecycleObserver
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import com.duckduckgo.duckchat.impl.store.DuckChatDataStore
import com.duckduckgo.localmodels.api.LocalModelError
import com.duckduckgo.localmodels.api.LocalModelState
import com.duckduckgo.localmodels.api.LocalModels
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

@ContributesIntoSet(
    scope = AppScope::class,
    binding = binding<MainProcessLifecycleObserver>(),
)
class LocalModelsRefresher @Inject constructor(
    private val duckChatFeature: DuckChatFeature,
    private val localModels: LocalModels,
    private val duckChatDataStore: DuckChatDataStore,
    private val dispatcherProvider: DispatcherProvider,
    @param:AppCoroutineScope private val appCoroutineScope: CoroutineScope,
) : MainProcessLifecycleObserver {

    override fun onStart(owner: LifecycleOwner) {
        appCoroutineScope.launch(dispatcherProvider.io()) {
            if (!duckChatFeature.localModels().isEnabled()) return@launch
            localModels.refresh()
            retrySetUpIfMissing()
        }
    }

    // Retrying only on a return to the foreground covers a failed download and one cut short by a restart.
    // Retrying straight after a failure would spin, since AICore can fail at once with no network.
    // A full disk isn't retried: it can't succeed until the user frees space, so the user turns it on again then.
    private suspend fun retrySetUpIfMissing() {
        if (!duckChatDataStore.isOnDeviceAiEnabled()) return
        val state = withTimeoutOrNull(ENGINE_SELECTION_TIMEOUT) {
            localModels.state.first { it !is LocalModelState.Unsupported }
        }
        if (state is LocalModelState.NotSetUp && state.errorCode != LocalModelError.DISK_FULL) localModels.setUp()
    }

    private companion object {
        val ENGINE_SELECTION_TIMEOUT = 10.seconds
    }
}
