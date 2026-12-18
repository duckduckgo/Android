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

package com.duckduckgo.duckchat.impl.contextual

import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.duckchat.impl.store.DuckChatContextualDataStore
import dev.zacsweers.metro.ContributesBinding
import javax.inject.Inject

interface ContextualChatInProgress {
    /** Returns the URL of [tabId]'s contextual chat if the sheet would reopen it, or null if the sheet would start a new chat. */
    suspend fun chatUrl(tabId: String): String?
}

@ContributesBinding(AppScope::class)
class RealContextualChatInProgress @Inject constructor(
    private val contextualDataStore: DuckChatContextualDataStore,
    private val sessionTimeoutProvider: DuckChatContextualSessionTimeoutProvider,
    private val timeProvider: DuckChatContextualTimeProvider,
) : ContextualChatInProgress {

    override suspend fun chatUrl(tabId: String): String? {
        val chatUrl = contextualDataStore.getTabChatUrl(tabId)?.takeIf { it.isNotBlank() } ?: return null
        return chatUrl.takeIf { shouldReuseStoredChatUrl(tabId) }
    }

    private suspend fun shouldReuseStoredChatUrl(tabId: String): Boolean {
        val lastClosedTimestamp = contextualDataStore.getTabClosedTimestamp(tabId) ?: return true
        val timeoutMs = sessionTimeoutProvider.sessionTimeoutMillis()
        if (timeoutMs <= 0) return false
        return timeProvider.currentTimeMillis() - lastClosedTimestamp <= timeoutMs
    }
}
