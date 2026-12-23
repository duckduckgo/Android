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

import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.duckchat.impl.models.AIChatModel
import com.duckduckgo.duckchat.impl.ui.nativeinput.attachment.ImageAttachment
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.Deferred
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject

sealed interface PendingChatAttachment {
    /** The browser mode the launch came from; only a chat in the same mode can take the attachment. */
    val mode: BrowserMode

    /**
     * An image still downloading; null once it could not be fetched. [model] is the model the new chat starts on, which may still be
     * loading; null when no model takes images. Whoever takes it owns both and cancels them when done with them.
     */
    data class Image(
        val image: Deferred<ImageAttachment?>,
        val model: Deferred<AIChatModel?>,
        override val mode: BrowserMode,
    ) : PendingChatAttachment

    /** Open tabs to attach as page context. Tabs with no usable page are left out. */
    data class Tabs(val tabIds: List<String>, override val mode: BrowserMode) : PendingChatAttachment
}

/** Holds what a launch attaches to its new chat, so the launch itself only carries a token. */
interface PendingChatAttachmentsStore {
    /** Stores [attachment], dropping one that was never taken, and returns the token that takes it. */
    fun put(attachment: PendingChatAttachment): String

    /**
     * Returns the attachment stored under [token] and removes it; null when the token is unknown or already taken.
     * An attachment from another browser mode than [mode] is dropped instead.
     */
    fun take(token: String, mode: BrowserMode): PendingChatAttachment?

    /**
     * Drops the attachment waiting to be taken when it came from one of [modes], and cancels the image downloads from those modes
     * that are still running, taken or not.
     */
    fun clear(modes: Set<BrowserMode>)
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class RealPendingChatAttachmentsStore @Inject constructor() : PendingChatAttachmentsStore {

    private val pending = AtomicReference<Pair<String, PendingChatAttachment>?>(null)

    // A download carries its mode's cookies, so clearing that mode stops it even after a chat took it.
    private val downloads: MutableSet<PendingChatAttachment.Image> = ConcurrentHashMap.newKeySet()

    override fun put(attachment: PendingChatAttachment): String {
        if (attachment is PendingChatAttachment.Image) {
            downloads += attachment
            attachment.image.invokeOnCompletion { downloads -= attachment }
        }
        val token = UUID.randomUUID().toString()
        pending.getAndSet(token to attachment)?.second?.drop()
        return token
    }

    override fun take(token: String, mode: BrowserMode): PendingChatAttachment? {
        val attachment = pending.getAndUpdate { if (it?.first == token) null else it }?.takeIf { it.first == token }?.second
        if (attachment?.mode == mode) return attachment
        attachment?.drop()
        return null
    }

    override fun clear(modes: Set<BrowserMode>) {
        pending.getAndUpdate { if (it?.second?.mode in modes) null else it }?.second?.takeIf { it.mode in modes }?.drop()
        downloads.filter { it.mode in modes }.forEach { it.image.cancel() }
    }

    private fun PendingChatAttachment.drop() {
        when (this) {
            is PendingChatAttachment.Image -> {
                image.cancel()
                model.cancel()
            }
            is PendingChatAttachment.Tabs -> Unit
        }
    }
}
