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

import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import com.duckduckgo.localmodels.api.LocalModelsConfig
import com.duckduckgo.privacy.config.api.PrivacyConfigCallbackPlugin
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onSubscription
import javax.inject.Inject

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class, binding = binding<LocalModelsConfig>())
@ContributesIntoSet(AppScope::class, binding = binding<PrivacyConfigCallbackPlugin>())
class DuckChatLocalModelsConfig @Inject constructor(
    private val duckChatFeature: DuckChatFeature,
    private val dispatcherProvider: DispatcherProvider,
) : LocalModelsConfig, PrivacyConfigCallbackPlugin {

    private val configDownloads = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    override val settings: Flow<String?> = configDownloads
        .onSubscription { emit(Unit) }
        .map { readSettings() }
        .distinctUntilChanged()
        .flowOn(dispatcherProvider.io())

    override fun onPrivacyConfigDownloaded() {
        configDownloads.tryEmit(Unit)
    }

    private fun readSettings(): String? {
        val toggle = duckChatFeature.localModels()
        return if (toggle.isEnabled()) toggle.getSettings() ?: "{}" else null
    }
}
