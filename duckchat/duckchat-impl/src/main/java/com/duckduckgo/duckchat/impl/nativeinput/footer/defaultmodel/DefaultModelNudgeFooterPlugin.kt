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
package com.duckduckgo.duckchat.impl.nativeinput.footer.defaultmodel

import android.content.Context
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.codegen.annotations.ContributesActivePlugin
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.duckchat.api.nativeinput.NativeInputState
import com.duckduckgo.duckchat.api.nativeinput.NativeInputStateProvider
import com.duckduckgo.duckchat.impl.models.DuckAiModelManager
import com.duckduckgo.duckchat.impl.models.UserDefaultModelRepository
import com.duckduckgo.duckchat.impl.models.forTab
import com.duckduckgo.duckchat.impl.nativeinput.footer.FooterCategory
import com.duckduckgo.duckchat.impl.nativeinput.footer.NativeInputFooter
import com.duckduckgo.duckchat.impl.nativeinput.footer.NativeInputFooterContext
import com.duckduckgo.duckchat.impl.nativeinput.footer.NativeInputFooterHost
import com.duckduckgo.duckchat.impl.nativeinput.footer.NativeInputFooterPlugin
import com.duckduckgo.duckchat.impl.nativeinput.footer.NativeInputFooterState
import com.duckduckgo.duckchat.impl.nativeinput.footer.usagewarnings.ModelSelection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.launch
import javax.inject.Inject

@ContributesActivePlugin(
    scope = AppScope::class,
    boundType = NativeInputFooterPlugin::class,
    featureName = "pluginDefaultModelNudgeNativeInputFooter",
    parentFeatureName = "pluginPointNativeInputFooter",
)
class DefaultModelNudgeFooterPlugin @Inject constructor(
    private val modelManager: DuckAiModelManager,
    private val nativeInputStateProvider: NativeInputStateProvider,
    private val userDefaultModelRepository: UserDefaultModelRepository,
    private val store: DefaultModelNudgeStore,
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
) : NativeInputFooterPlugin {

    override val priority: Int = 110
    override val category: FooterCategory = FooterCategory.USAGE_NOTICE

    override fun createFooter(
        context: Context,
        hostContext: StateFlow<NativeInputFooterContext>,
        host: NativeInputFooterHost,
    ): NativeInputFooter {
        val footerView = DefaultModelNudgeFooterView(context)
        val closedInChat = MutableStateFlow(0)
        var promptSubmissions = hostContext.value.promptSubmissions
        var awaitingNextChat = false
        // What a send would count right now; read on the next emission because the page reports the chat after the prompt.
        var sendableChat: SendableChat? = null
        var nudgeChat: NudgeChat? = null
        var nudgeClosed = false
        var showingDueNudge = false

        fun close(record: suspend () -> Unit) {
            // The chat keeps its nudge marker after a close so that it still stays out of the next streak.
            if (nudgeChat == null) nudgeChat = NudgeChat.New(sent = false)
            nudgeClosed = true
            showingDueNudge = false
            closedInChat.value++
            appCoroutineScope.launch { record() }
        }

        fun settlePrompt(submissions: Int) {
            promptSubmissions = submissions
            awaitingNextChat = true
            val sent = sendableChat
            if (sent != null && nudgeChat == null) appCoroutineScope.launch { store.recordSentChat(sent.nonDefaultModelId) }
            (nudgeChat as? NudgeChat.New)?.let { nudgeChat = it.copy(sent = true) }
        }

        footerView.render(
            onSettingsClick = {
                close(store::recordSettingsOpened)
                host.openDefaultModelSettings()
            },
            onDismiss = { close(store::recordDismissal) },
        )

        val featureEligible = combine(
            userDefaultModelRepository.enabled(),
            userDefaultModelRepository.observe(),
        ) { enabled, userDefault -> enabled && userDefault == null }.distinctUntilChanged()

        val chats = combine(modelManager.modelState, nativeInputStateProvider.state) { modelState, inputState ->
            val tabModelState = modelState.forTab(inputState)
            TabChat(ModelSelection.of(tabModelState, inputState), tabModelState.newChatDefault?.modelId, inputState.chatId)
        }

        val state = combine(
            chats,
            hostContext,
            featureEligible,
            store.state,
            closedInChat,
        ) { chat, footerContext, isFeatureEligible, nudge, _ ->
            val selection = chat.selection
            if (footerContext.promptSubmissions != promptSubmissions) settlePrompt(footerContext.promptSubmissions)
            nudgeChat = nudgeChat?.follow(chat.chatId)
            if (nudgeChat == null) nudgeClosed = false
            if (!selection.isNewChat) awaitingNextChat = false

            val eligible = isFeatureEligible && footerContext.browserMode == BrowserMode.REGULAR
            val isBrowserInput = footerContext.inputContext == NativeInputState.InputContext.BROWSER
            // The browser's own input never gets a chat id, so each of its prompts starts a chat.
            val isNewChat = selection.isNewChat && (!awaitingNextChat || isBrowserInput)
            val nonDefaultModelId = selection.selectedModelId?.takeIf { it != chat.defaultModelId }
            sendableChat = SendableChat(nonDefaultModelId).takeIf {
                eligible && isNewChat && selection.selectedModelId != null && footerContext.isDuckAiSelected && !footerContext.isEditing
            }

            // The browser's own input has neither a Duck.ai page nor a sheet to leave for the setting.
            val surfaceActive = !isBrowserInput && footerContext.isDuckAiSelected && !footerContext.isEditing && footerContext.isInputFocused
            showingDueNudge = nudgeChat == null && isNewChat && nudge.isDueFor(nonDefaultModelId)
            val inChat = nudgeChat != null && !nudgeClosed && !nudge.isRetired
            NativeInputFooterState(visible = eligible && surfaceActive && (inChat || showingDueNudge))
        }.distinctUntilChanged()

        return object : NativeInputFooter {
            override val view: DefaultModelNudgeFooterView = footerView
            override val state: Flow<NativeInputFooterState> = state.onCompletion {
                // The NTP removes the widget right after a prompt, before the updated context reaches this flow.
                val submissions = hostContext.value.promptSubmissions
                if (submissions != promptSubmissions) settlePrompt(submissions)
            }

            override fun onDisplayed(displayed: Boolean) {
                // Counted when it reaches the screen, so a higher footer holding the slot keeps the streak intact.
                if (!displayed || !showingDueNudge) return
                showingDueNudge = false
                nudgeChat = NudgeChat.New(sent = false)
                appCoroutineScope.launch { store.recordNudgeShown() }
            }
        }
    }

    private data class TabChat(val selection: ModelSelection, val defaultModelId: String?, val chatId: String?)

    private data class SendableChat(val nonDefaultModelId: String?)

    /** The chat the nudge appeared in; the nudge stays there until closed or the user moves to another chat. */
    private sealed interface NudgeChat {
        fun follow(chatId: String?): NudgeChat?

        data class New(val sent: Boolean) : NudgeChat {
            override fun follow(chatId: String?): NudgeChat? = when {
                chatId == null -> this
                sent -> Existing(chatId)
                else -> null
            }
        }

        data class Existing(val chatId: String) : NudgeChat {
            override fun follow(chatId: String?): NudgeChat? = takeIf { chatId == this.chatId }
        }
    }
}
