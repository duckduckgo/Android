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

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.codegen.annotations.ContributesViewModel
import com.duckduckgo.di.scopes.FragmentScope
import com.duckduckgo.duckchat.impl.DuckChatConstants.PDF_MIME_TYPE
import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import com.duckduckgo.duckchat.impl.models.DuckAiModelManager
import com.duckduckgo.duckchat.impl.models.modelSourceFor
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelPageType
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelSurface
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixels
import com.duckduckgo.duckchat.impl.pixel.InputOutcomeTracker
import com.duckduckgo.duckchat.impl.ui.nativeinput.textselection.TextSelectionPayloadBuilder
import com.duckduckgo.duckchat.impl.ui.nativeinput.textselection.TextSelectionRepository
import com.duckduckgo.duckchat.impl.wideevents.DuckAiEntryWideEvent
import com.duckduckgo.duckchat.impl.wideevents.DuckAiSelectionJourneyWideEvent
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import javax.inject.Inject

/**
 * Owns the entry dialog's INPUT-stage state: page-context attach/validity and the prompt hand-off to
 * the contextual sheet. View/Android concerns (the dialog window, insets, focus, file pickers, and the
 * suggestion/input view wiring) stay in [DuckChatContextualEntryDialog].
 */
@ContributesViewModel(FragmentScope::class)
class DuckChatContextualEntryViewModel @Inject constructor(
    private val contextualEntryPromptStore: ContextualEntryPromptStore,
    private val duckChatPixels: DuckChatPixels,
    private val modelManager: DuckAiModelManager,
    private val textSelectionRepository: TextSelectionRepository,
    private val selectionPayloadBuilder: TextSelectionPayloadBuilder,
    private val selectionJourney: DuckAiSelectionJourneyWideEvent,
    private val inputOutcomeTracker: InputOutcomeTracker,
    private val entryWideEvent: DuckAiEntryWideEvent,
    private val duckChatFeature: DuckChatFeature,
    private val browserMode: BrowserMode,
    private val pdfPageContextResolver: PdfPageContextResolver,
    private val attachErrors: PageContextAttachErrors,
) : ViewModel() {

    data class ViewState(
        val attachedContext: AttachedPageContext? = null,
        val latestPageContext: String? = null,
    )

    data class AttachedPageContext(
        val serialized: String,
        val title: String,
        val url: String,
        val mimeType: String = "",
    )

    sealed class Command {
        /** The prompt is parked in the store; the host should open the sheet and the dialog should close. */
        data object HandOffToSheet : Command()

        data object RequestPageContext : Command()
    }

    private val _viewState = MutableStateFlow(ViewState())
    val viewState: StateFlow<ViewState> = _viewState.asStateFlow()

    private val commandChannel = Channel<Command>(capacity = 1, onBufferOverflow = DROP_OLDEST)
    val commands = commandChannel.receiveAsFlow()

    private var tabId: String = ""

    // The latest valid page context delivered for this tab — the source for auto- and manual attachment.
    private var latestValidPageContext: String? = null

    // Set once the user explicitly removes the context, so a later context update doesn't silently re-attach.
    private var userRemovedContext: Boolean = false

    private var requestedAttach: Job? = null

    private var mainPageLoading: Flow<Boolean> = flowOf(false)

    // When the user asks about an image, the page isn't attached automatically, the same as for a text selection.
    private var hasAttachedImage: Boolean = false

    fun start(tabId: String, askedAboutPage: Boolean = false, mainPageLoading: Flow<Boolean> = flowOf(false)) {
        val firstStart = this.tabId.isEmpty()
        this.tabId = tabId
        this.mainPageLoading = mainPageLoading
        duckChatPixels.reportContextualFloatingInputShown()
        if (firstStart && askedAboutPage) awaitRequestedPage()
    }

    fun onPageContextReceived(serializedPageContext: String) {
        if (!isContextValid(serializedPageContext)) {
            if (PdfPageContextResolver.isPdf(serializedPageContext)) {
                latestValidPageContext = null
                _viewState.update { it.copy(attachedContext = null, latestPageContext = serializedPageContext) }
                if (requestedAttach != null) {
                    stopAwaitingRequestedPage()
                    showPdfError()
                }
            }
            return
        }
        val requested = requestedAttach != null
        stopAwaitingRequestedPage()
        latestValidPageContext = serializedPageContext
        _viewState.update { it.copy(latestPageContext = serializedPageContext) }
        // The dialog is only shown from "Ask about page", so attach regardless of the auto-attach feature
        // flag — unless the user explicitly removed the context this session. If the user asked for the page, it's always attached.
        if (requested || (!userRemovedContext && !hasTextSelections() && !hasAttachedImage)) attach(serializedPageContext, byUser = requested)
    }

    fun onImageAttached() {
        hasAttachedImage = true
    }

    /** The composer's "attach page context" affordance (shown when nothing is attached). */
    fun onAttachContextRequested() {
        val pageContext = latestValidPageContext
        when {
            pageContext != null -> {
                duckChatPixels.reportContextualPageContextManuallyAttachedNative()
                attach(pageContext, byUser = true)
            }
            _viewState.value.latestPageContext?.let { PdfPageContextResolver.isPdf(it) } == true -> showPdfError()
            else -> {
                commandChannel.trySend(Command.RequestPageContext)
                awaitRequestedPage()
            }
        }
    }

    private fun awaitRequestedPage() {
        requestedAttach?.cancel()
        requestedAttach = viewModelScope.launch {
            attachErrors.awaitRequestedPage(tabId, mainPageLoading)
            requestedAttach = null
        }
    }

    private fun stopAwaitingRequestedPage() {
        requestedAttach?.cancel()
        requestedAttach = null
    }

    private fun showPdfError() {
        viewModelScope.launch {
            attachErrors.showFor(tabId, pdfPageContextResolver.getMetadata(tabId)?.availability)
        }
    }

    fun onContextRemoved() {
        userRemovedContext = true
        _viewState.update { it.copy(attachedContext = null) }
        duckChatPixels.reportContextualPageContextRemovedNative()
    }

    /** A suggested prompt was picked. Page suggestions are about the page, so attach it first, unless the prompt has an image. */
    fun onSuggestionSubmitted(
        prompt: NativeInputPrompt,
        suggestionId: String,
    ) {
        if (_viewState.value.attachedContext == null && !hasTextSelections() && !prompt.hasImages()) {
            latestValidPageContext?.let { attach(it, byUser = true) }
        }
        fireUnifiedInputPromptSubmitted(prompt)
        inputOutcomeTracker.suggestedPrompt()
        submit(prompt.withSuggestion(suggestionId), carriesTermsConsent = false)
    }

    fun onSummarizeSubmitted(prompt: NativeInputPrompt) {
        fireUnifiedInputPromptSubmitted(prompt)
        inputOutcomeTracker.suggestedPrompt()
        submit(prompt.withSuggestion(SUGGESTION_ID_SUMMARIZE_PAGE), carriesTermsConsent = false)
    }

    // Duck.ai decides which chips run on the local model, by suggestionId. localTask stays on the page summary for Duck.ai
    // builds that don't read suggestionId, which would run any summarize prompt as a plain page summary.
    private fun NativeInputPrompt.withSuggestion(suggestionId: String): NativeInputPrompt {
        if (!duckChatFeature.localModels().isEnabled()) return this
        return copy(
            suggestionId = suggestionId,
            localTask = LOCAL_TASK_SUMMARIZE.takeIf { suggestionId == SUGGESTION_ID_SUMMARIZE_PAGE },
        )
    }

    fun onPromptSubmitted(prompt: NativeInputPrompt, voice: Boolean = false) {
        submit(prompt, voice = voice)
    }

    // Falls back to the global selection exactly like the sheet does for the request, so the pixels report what is sent.
    // These are only offered on the entry, so each one starts a new chat; the sheet drops the tab's pick on open, so there
    // is never an onboarding model.
    private fun fireUnifiedInputPromptSubmitted(prompt: NativeInputPrompt) {
        val sentModelId = prompt.modelId ?: modelManager.getSelectedModelId()
        val sentReasoningEffort = prompt.reasoningEffort ?: modelManager.getResolvedReasoningEffort()
        val modelSource = modelSourceFor(
            isResetEnabled = duckChatFeature.resetModelForNewChats().isEnabled(),
            global = modelManager.modelState.value,
            onboardingModelId = null,
            sentModelId = sentModelId,
            sentReasoningEffort = sentReasoningEffort,
        )
        duckChatPixels.firePromptSubmitted(
            selectedTool = "none",
            modelId = sentModelId,
            reasoningEffort = sentReasoningEffort,
            hasImageAttachment = prompt.hasImages(),
            hasFileAttachment = (prompt.filesJson?.length() ?: 0) > 0,
            hasPastedText = (prompt.pastedJson?.length() ?: 0) > 0,
            hasText = true,
            surface = DuckChatPixelSurface.CONTEXTUAL_CHAT,
            defaultMode = null,
            tabId = tabId,
            pageType = DuckChatPixelPageType.CONTEXTUAL,
            addressBarEntryPoint = null,
            modelSource = modelSource,
            browserMode = browserMode,
        )
    }

    private fun submit(
        prompt: NativeInputPrompt,
        carriesTermsConsent: Boolean = true,
        voice: Boolean = false,
    ) {
        val selectionsJson = prompt.selectionsJson ?: selectionPayloadBuilder.toJson(textSelectionRepository.consume(tabId))
        selectionsJson?.length()?.takeIf { it > 0 }?.let {
            duckChatPixels.reportContextualPromptSubmittedWithSelections(it)
            selectionJourney.onPromptSubmitted(tabId)
        }
        contextualEntryPromptStore.store(
            ContextualEntryPrompt(
                tabId = tabId,
                prompt = prompt,
                serializedPageContext = _viewState.value.attachedContext?.serialized,
                selectionsJson = selectionsJson,
                carriesTermsConsent = carriesTermsConsent,
                voice = voice,
            ),
        )
        duckChatPixels.reportContextualFloatingInputPromotedToSheet()
        commandChannel.trySend(Command.HandOffToSheet)
    }

    private fun hasTextSelections(): Boolean = textSelectionRepository.selections(tabId).value.isNotEmpty()

    private fun attach(serializedPageContext: String, byUser: Boolean) {
        val json = runCatching { JSONObject(serializedPageContext) }.getOrNull() ?: return
        userRemovedContext = false
        attachErrors.onPageAttached(tabId)
        if (byUser && _viewState.value.attachedContext == null) duckChatPixels.reportContextualEntryPageContextAttached()
        _viewState.update {
            it.copy(
                attachedContext = AttachedPageContext(
                    serialized = serializedPageContext,
                    title = json.optString("title"),
                    url = json.optString("url"),
                    mimeType = json.optString("mimeType"),
                ),
            )
        }
    }

    private fun isContextValid(serializedPageContext: String): Boolean {
        val json = runCatching { JSONObject(serializedPageContext) }.getOrNull() ?: return false
        return json.optString("title").isNotBlank() && json.optBoolean("attachable", true) &&
            (json.optString("content").isNotBlank() || json.optString("mimeType") == PDF_MIME_TYPE)
    }

    fun onDismiss() {
        duckChatPixels.reportContextualFloatingInputDismissedWithoutSubmission()
        selectionJourney.onSurfaceDismissed(tabId)
        entryWideEvent.onContextualSheetClosed(tabId)
    }

    private companion object {
        const val LOCAL_TASK_SUMMARIZE = "summarize"
        const val SUGGESTION_ID_SUMMARIZE_PAGE = "summarize-page"
    }
}

private fun NativeInputPrompt.hasImages(): Boolean = (imagesJson?.length() ?: 0) > 0
