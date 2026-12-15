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

package com.duckduckgo.duckchat.impl.clearing

import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.dataclearing.api.plugin.ClearableData
import com.duckduckgo.dataclearing.api.plugin.DataClearingPlugin
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.duckchat.impl.helper.PendingChatAttachmentsStore
import dev.zacsweers.metro.ContributesIntoSet
import javax.inject.Inject

/** A launch's attachment was read with the browsing data of its mode, so it goes when that mode's browsing data or tabs do. */
@ContributesIntoSet(AppScope::class)
class PendingChatAttachmentsClearingPlugin @Inject constructor(
    private val pendingChatAttachments: PendingChatAttachmentsStore,
) : DataClearingPlugin {

    override suspend fun onClearData(types: Set<ClearableData>) {
        val modes = types.flatMapTo(mutableSetOf()) { type ->
            when (type) {
                ClearableData.BrowserData.All, ClearableData.Tabs.All -> BrowserMode.entries
                is ClearableData.BrowserData.AllForMode -> listOf(type.mode)
                is ClearableData.Tabs.AllForMode -> listOf(type.mode)
                else -> emptyList()
            }
        }
        if (modes.isNotEmpty()) pendingChatAttachments.clear(modes)
    }
}
