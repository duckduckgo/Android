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

package com.duckduckgo.duckchat.impl.helper

import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject

sealed interface PendingChatAttachment {
    /** An image in the app's cache. Whoever takes it deletes [file]. */
    data class Image(val file: File) : PendingChatAttachment
}

/** Holds what a launch attaches to its new chat, so the launch itself only carries a token. */
interface PendingChatAttachmentsStore {
    /** Stores [attachment], replacing one that was never taken, and returns the token that takes it. */
    fun put(attachment: PendingChatAttachment): String

    /** Returns the attachment stored under [token] and removes it; null when the token is unknown or already taken. */
    fun take(token: String): PendingChatAttachment?
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class RealPendingChatAttachmentsStore @Inject constructor() : PendingChatAttachmentsStore {

    private val pending = AtomicReference<Pair<String, PendingChatAttachment>?>(null)

    override fun put(attachment: PendingChatAttachment): String {
        val token = UUID.randomUUID().toString()
        pending.set(token to attachment)
        return token
    }

    override fun take(token: String): PendingChatAttachment? =
        pending.getAndUpdate { if (it?.first == token) null else it }?.takeIf { it.first == token }?.second
}
