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

package com.duckduckgo.duckchat.impl.history

import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import javax.inject.Inject

/** A chat picked in the Chats list, for the Duck.ai page in [tabId] to open in place, or to load from [fallbackUrl] if it can't. */
data class OpenChatRequest(
    val tabId: String,
    val chatId: String,
    val fallbackUrl: String,
)

/** Hands an [OpenChatRequest] from the Chats list to the tab it targets. */
@SingleIn(AppScope::class)
class OpenChatRequestStore @Inject constructor() {

    private val pending = MutableStateFlow<OpenChatRequest?>(null)

    /** Replaces any request no tab has taken yet. */
    fun request(request: OpenChatRequest) {
        pending.value = request
    }

    /**
     * Requests for [tabId], each taken exactly once. Held in memory until taken or replaced, so a tab
     * whose view model starts collecting after the request was made (e.g. recreated on reselect) still gets it.
     */
    fun requestsFor(tabId: String): Flow<OpenChatRequest> =
        pending.filterNotNull().filter { it.tabId == tabId && pending.compareAndSet(it, null) }
}
