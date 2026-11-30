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
import android.os.Handler
import android.os.Looper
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
        val dismissed = MutableStateFlow(false)
        var promptSubmissions = hostContext.value.promptSubmissions
        var shownThisPrompt = false
        var awaitingNextChat = false
        var lastSelection: ModelSelection? = null

        fun dismiss() {
            if (dismissed.value) return
            dismissed.value = true
            appCoroutineScope.launch { store.markShown() }
        }

        footerView.render(
            onSettingsClick = {
                dismiss()
                host.openDefaultModelSettings()
            },
            onDismiss = ::dismiss,
        )

        val featureEligible = combine(
            userDefaultModelRepository.enabled(),
            userDefaultModelRepository.observe(),
        ) { enabled, userDefault -> enabled && userDefault == null }.distinctUntilChanged()

        val selections = combine(modelManager.modelState, nativeInputStateProvider.state) { modelState, inputState ->
            val tabModelState = modelState.forTab(inputState)
            ModelSelection.of(tabModelState, inputState) to tabModelState.newChatDefault?.modelId
        }

        val state = combine(
            selections,
            hostContext,
            featureEligible,
            store.state,
            dismissed,
        ) { (selection, defaultModelId), footerContext, isFeatureEligible, nudge, isDismissed ->
            if (footerContext.promptSubmissions != promptSubmissions) {
                promptSubmissions = footerContext.promptSubmissions
                shownThisPrompt = false
                awaitingNextChat = true
            }
            if (!selection.isNewChat) awaitingNextChat = false
            val eligible = isFeatureEligible && footerContext.browserMode == BrowserMode.REGULAR
            val previousSelection = lastSelection
            if (selection.selectedModelId != null) lastSelection = selection

            // The setting opens in the Duck.ai page, which the browser's own input does not have.
            val hasDuckAiPage = footerContext.inputContext != NativeInputState.InputContext.BROWSER
            val surfaceActive = hasDuckAiPage && footerContext.isDuckAiSelected && !footerContext.isEditing && footerContext.isInputFocused

            val isOnNonDefaultModel = selection.selectedModelId != null && selection.selectedModelId != defaultModelId
            // Every attached input sees the same tab's model, so only the one the user is typing in counts the pick.
            if (eligible && surfaceActive && !nudge.shown && isOnNonDefaultModel && selection.switchedFrom(previousSelection) != null) {
                appCoroutineScope.launch { store.recordNonDefaultPick() }
            }
            // A sent chat has no chatId until the page reports it.
            val applies = selection.isNewChat && !awaitingNextChat && isOnNonDefaultModel
            NativeInputFooterState(visible = eligible && surfaceActive && applies && !isDismissed && (shownThisPrompt || nudge.isDue))
        }.distinctUntilChanged()

        return object : NativeInputFooter {
            override val view: DefaultModelNudgeFooterView = footerView
            override val state: Flow<NativeInputFooterState> = state

            private val handler = Handler(Looper.getMainLooper())
            private val markSeen = Runnable {
                shownThisPrompt = true
                appCoroutineScope.launch { store.markShown() }
            }

            override fun onDisplayed(displayed: Boolean) {
                handler.removeCallbacks(markSeen)
                // A send clears the attachment privacy footer a moment before the prompt is counted, which flashes
                // the nudge into its slot; only a nudge that stays up long enough to be read counts as shown.
                if (displayed && !shownThisPrompt) handler.postDelayed(markSeen, SEEN_AFTER_MILLIS)
            }
        }
    }

    private companion object {
        const val SEEN_AFTER_MILLIS = 1_000L
    }
}
