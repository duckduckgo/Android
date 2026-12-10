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

/** Holds the token of an image asked about from a page until that tab's contextual Duck.ai input takes it. */
interface ContextualPendingImages {
    /** Leaves [token] for the contextual input of [tabId], replacing one not yet taken. */
    fun put(tabId: String, token: String)

    /** Whether an image waits for the contextual input of [tabId]. */
    fun has(tabId: String): Boolean

    /** Returns the token waiting for [tabId] and removes it; null when none waits. */
    fun take(tabId: String): String?
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class RealContextualPendingImages @Inject constructor() : ContextualPendingImages {

    private data class Pending(val tabId: String, val token: String)

    private val pending = AtomicReference<Pending?>(null)

    override fun put(tabId: String, token: String) {
        pending.set(Pending(tabId, token))
    }

    override fun has(tabId: String): Boolean = pending.get()?.tabId == tabId

    override fun take(tabId: String): String? =
        pending.getAndUpdate { if (it?.tabId == tabId) null else it }?.takeIf { it.tabId == tabId }?.token
}
