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
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject

/** Keeps the image the user asked about on a page until that tab's contextual Duck.ai input picks it up. */
interface ContextualPendingImages {
    /** Saves [token] for [tabId], replacing any image not picked up yet. Set [startsNewChat] to start a new chat instead of reopening the tab's. */
    fun put(tabId: String, token: String, startsNewChat: Boolean = false)

    fun has(tabId: String): Boolean

    fun startsNewChat(tabId: String): Boolean

    /** Returns and removes the token saved for [tabId], or null if there isn't one. */
    fun take(tabId: String): String?
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class RealContextualPendingImages @Inject constructor() : ContextualPendingImages {

    private data class Pending(val tabId: String, val token: String, val startsNewChat: Boolean)

    private val pending = AtomicReference<Pending?>(null)

    override fun put(tabId: String, token: String, startsNewChat: Boolean) {
        pending.set(Pending(tabId, token, startsNewChat))
    }

    override fun has(tabId: String): Boolean = pending.get()?.tabId == tabId

    override fun startsNewChat(tabId: String): Boolean = pending.get()?.takeIf { it.tabId == tabId }?.startsNewChat == true

    override fun take(tabId: String): String? =
        pending.getAndUpdate { if (it?.tabId == tabId) null else it }?.takeIf { it.tabId == tabId }?.token
}
