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

package com.duckduckgo.app.fire

import com.duckduckgo.app.fire.store.FireDataStore
import com.duckduckgo.app.settings.clear.FireClearOption
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.dataclearing.api.plugin.ClearableData
import com.duckduckgo.dataclearing.api.settings.DataClearingSettings
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.duckchat.api.DuckAiFeatureState
import dev.zacsweers.metro.ContributesBinding
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import javax.inject.Inject

@ContributesBinding(AppScope::class)
class DataClearingSettingsImpl @Inject constructor(
    private val fireDataStore: FireDataStore,
    private val duckAiFeatureState: DuckAiFeatureState,
) : DataClearingSettings {

    override fun automaticallyCleared(): Flow<Set<ClearableData>> =
        combine(
            fireDataStore.getAutomaticClearOptionsFlow(),
            duckAiFeatureState.showClearDuckAIChatHistory,
        ) { options, canClearDuckAiChats ->
            regularModeClearableData(options, canClearDuckAiChats)
        }.distinctUntilChanged()
}

/** The Regular mode data a clear with [options] removes, in the order it is cleared. */
internal fun regularModeClearableData(options: Set<FireClearOption>, canClearDuckAiChats: Boolean): Set<ClearableData> = buildSet {
    if (FireClearOption.TABS in options) add(ClearableData.Tabs.AllForMode(BrowserMode.REGULAR))
    if (FireClearOption.DATA in options) add(ClearableData.BrowserData.AllForMode(BrowserMode.REGULAR))
    if (FireClearOption.DUCKAI_CHATS in options && canClearDuckAiChats) add(ClearableData.DuckChats.AllForMode(BrowserMode.REGULAR))
}
