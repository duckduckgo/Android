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

package com.duckduckgo.duckchat.impl.ask

import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.tabs.BrowserNav
import com.duckduckgo.app.tabs.DuckChatLaunch
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.browsermode.api.BrowserModeStateHolder
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.duckchat.api.AskAboutImageResult
import com.duckduckgo.duckchat.api.AskAboutTabsResult
import com.duckduckgo.duckchat.api.DuckAiAskActions
import com.duckduckgo.duckchat.api.DuckChatEntryPoint
import com.duckduckgo.duckchat.api.toChatIdOrNull
import com.duckduckgo.duckchat.impl.DuckChatInternal
import com.duckduckgo.duckchat.impl.contextual.ContextualChatInProgress
import com.duckduckgo.duckchat.impl.contextual.ContextualPendingImages
import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import com.duckduckgo.duckchat.impl.helper.PendingChatAttachment
import com.duckduckgo.duckchat.impl.helper.PendingChatAttachmentsStore
import com.duckduckgo.duckchat.impl.models.DuckAiModelManager
import com.duckduckgo.duckchat.impl.models.ModelState
import com.duckduckgo.duckchat.impl.models.capableModel
import com.duckduckgo.duckchat.impl.ui.nativeinput.tabattachment.TabAttachmentRepository
import com.duckduckgo.duckchat.impl.ui.nativeinput.tabattachment.TabAttachmentResolver
import com.duckduckgo.duckchat.store.impl.DuckAiChatStore
import dev.zacsweers.metro.ContributesBinding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

// ActivityScope, not AppScope: the image is fetched with the cookies of the host activity's browser mode.
@ContributesBinding(ActivityScope::class)
class RealDuckAiAskActions @Inject constructor(
    private val duckChat: DuckChatInternal,
    private val duckChatFeature: DuckChatFeature,
    private val modelManager: DuckAiModelManager,
    private val imageFetcher: AskImageFetcher,
    private val pendingAttachments: PendingChatAttachmentsStore,
    private val contextualPendingImages: ContextualPendingImages,
    private val contextualChatInProgress: ContextualChatInProgress,
    private val chatStore: DuckAiChatStore,
    private val tabAttachmentResolver: TabAttachmentResolver,
    private val tabAttachmentRepository: TabAttachmentRepository,
    private val browserNav: BrowserNav,
    private val context: Context,
    private val browserMode: BrowserMode,
    private val browserModeStateHolder: BrowserModeStateHolder,
    private val dispatchers: DispatcherProvider,
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
) : DuckAiAskActions {

    override fun canAskAboutImage(): Boolean {
        val models = modelManager.modelState.value
        return isAskAboutImageEnabled() &&
            // The models only load once Duck.ai is used, so until then the action is offered and askAboutImage loads them.
            (models.models.isEmpty() || models.imageModel() != null)
    }

    override suspend fun askAboutImage(imageUrl: String, isDesktop: Boolean, tabId: String): AskAboutImageResult {
        if (!isAskAboutImageEnabled()) return AskAboutImageResult.NotAsked
        // The chat opens without waiting for the model list; its input picks the model, or drops the image when none takes it.
        val model = appCoroutineScope.async {
            if (modelManager.modelState.value.models.isEmpty()) modelManager.fetchModels()
            modelManager.modelState.value.imageModel()
        }
        val image = appCoroutineScope.async { imageFetcher.fetch(imageUrl, browserMode, isDesktop) }
        val token = pendingAttachments.put(PendingChatAttachment.Image(image, model, browserMode))
        // The sheet can only take images through its native input.
        val contextualChat = if (duckChat.isDuckChatContextualModeEnabled() && duckChat.isContextualNativeInputEnabled()) {
            contextualChat(tabId, model)
        } else {
            null
        }
        if (contextualChat == null || contextualChat == ContextualChat.CANNOT_READ_IMAGES) {
            openChat(token, DuckChatEntryPoint.IMAGE_LONG_PRESS)
            return AskAboutImageResult.OpenedNewChat
        }
        withContext(dispatchers.main()) {
            contextualPendingImages.put(tabId, token, startsNewChat = contextualChat == ContextualChat.DELETED)
        }
        return AskAboutImageResult.AttachedToContextualChat
    }

    override suspend fun canAskAboutTabs(tabIds: List<String>): Boolean {
        val limit = tabAttachmentRepository.limit()
        return attachableTabs(tabIds, limit).size in 1..limit
    }

    override suspend fun askAboutTabs(
        tabIds: List<String>,
        entryPoint: DuckChatEntryPoint,
    ): AskAboutTabsResult {
        val limit = tabAttachmentRepository.limit()
        val tabs = attachableTabs(tabIds, limit)
        return when {
            tabs.isEmpty() -> AskAboutTabsResult.NothingAttachable
            tabs.size > limit -> AskAboutTabsResult.TooMany
            !isModeStillActive() -> AskAboutTabsResult.NothingAttachable
            else -> {
                openChat(pendingAttachments.put(PendingChatAttachment.Tabs(tabs, browserMode)), entryPoint)
                AskAboutTabsResult.Opened
            }
        }
    }

    // Mode-transition check: the user can switch modes while the tabs are looked up, and the chat would then open in the new
    // mode, which drops tabs looked up in this one.
    @Suppress("DenyListedApi")
    private fun isModeStillActive(): Boolean = browserModeStateHolder.currentMode.value == browserMode

    // One tab past the limit is enough to tell the selection is too big, so the pages of the rest are not read.
    private suspend fun attachableTabs(
        tabIds: List<String>,
        limit: Int,
    ): List<String> {
        if (!isAskAboutTabsEnabled()) return emptyList()
        return withContext(dispatchers.io()) { tabAttachmentResolver.firstAttachable(tabIds, limit + 1, browserMode).map { it.tabId } }
    }

    private fun isAskAboutTabsEnabled(): Boolean =
        duckChat.isEnabled() &&
            duckChat.isNativeChatInputEnabled() &&
            duckChatFeature.chatTabAttachments().isEnabled() &&
            duckChatFeature.askDuckAiTabs().isEnabled()

    private suspend fun openChat(
        token: String,
        entryPoint: DuckChatEntryPoint,
    ) {
        withContext(dispatchers.main()) {
            duckChat.reportDuckChatEntry(entryPoint, opensNewTab = true, hasPrompt = false)
            browserNav
                .openDuckChat(context, launch = DuckChatLaunch.Attachments(token))
                .apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    context.startActivity(this)
                }
        }
    }

    // A chat can't switch models once it has started. If the chat's model doesn't support images, the image opens in a new tab instead.
    private suspend fun contextualChat(tabId: String, modelFetch: Deferred<*>): ContextualChat {
        val chatUrl = contextualChatInProgress.chatUrl(tabId) ?: return ContextualChat.NONE
        val chatId = chatUrl.toUri().toChatIdOrNull(duckChat) ?: return ContextualChat.READS_IMAGES
        val chat = chatStore.getChatById(chatId) ?: return ContextualChat.DELETED
        // After a cold start the model list may still be loading. Wait briefly for it; if it doesn't arrive, the image goes to the chat.
        if (modelManager.modelState.value.models.isEmpty()) withTimeoutOrNull(MODEL_LIST_WAIT_MS) { modelFetch.await() }
        val readsImages = modelManager.modelState.value.models.find { it.id == chat.model }?.supportsImageUpload ?: true
        return if (readsImages) ContextualChat.READS_IMAGES else ContextualChat.CANNOT_READ_IMAGES
    }

    private enum class ContextualChat { NONE, DELETED, READS_IMAGES, CANNOT_READ_IMAGES }

    private fun isAskAboutImageEnabled(): Boolean =
        duckChat.isEnabled() &&
            duckChat.isNativeChatInputEnabled() &&
            duckChat.isImageUploadEnabled() &&
            duckChatFeature.askDuckAiLongPress().isEnabled()

    private fun ModelState.imageModel() = capableModel { it.supportsImageUpload }

    private companion object {
        const val MODEL_LIST_WAIT_MS = 1_000L
    }
}
