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

import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.codegen.annotations.ContributesViewModel
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.FragmentScope
import com.duckduckgo.duckchat.api.DuckAiTermsConsent
import com.duckduckgo.duckchat.api.DuckChat
import com.duckduckgo.duckchat.api.DuckChatEntryPoint
import com.duckduckgo.duckchat.api.PageContextTrigger
import com.duckduckgo.duckchat.api.toChatIdOrNull
import com.duckduckgo.duckchat.impl.DuckChatConstants.PDF_MIME_TYPE
import com.duckduckgo.duckchat.impl.DuckChatInternal
import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import com.duckduckgo.duckchat.impl.helper.DuckChatJSHelper
import com.duckduckgo.duckchat.impl.helper.NativeAction
import com.duckduckgo.duckchat.impl.helper.RealDuckChatJSHelper
import com.duckduckgo.duckchat.impl.history.ChatHistoryItem
import com.duckduckgo.duckchat.impl.history.ChatHistoryRepository
import com.duckduckgo.duckchat.impl.models.DuckAiModelManager
import com.duckduckgo.duckchat.impl.nativeinput.ChatStateStore
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixels
import com.duckduckgo.duckchat.impl.promo.messaging.PromoCampaignJSHelper
import com.duckduckgo.duckchat.impl.store.DuckChatContextualDataStore
import com.duckduckgo.duckchat.impl.ui.nativeinput.attachment.LimitsHandler
import com.duckduckgo.duckchat.impl.ui.nativeinput.textselection.TextSelectionRepository
import com.duckduckgo.duckchat.impl.wideevents.DuckAiEntryWideEvent
import com.duckduckgo.duckchat.impl.wideevents.DuckAiSelectionJourneyWideEvent
import com.duckduckgo.duckchat.impl.wideevents.SelectionTerminalReason
import com.duckduckgo.js.messaging.api.SubscriptionEventData
import com.google.android.material.bottomsheet.BottomSheetBehavior
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import logcat.logcat
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject

/**
 * Drives the redesign-ON contextual sheet, which only ever shows the chat-in-progress WebView (the
 * INPUT/entry stage lives in [DuckChatContextualEntryDialog]). Compared to [DuckChatContextualViewModel]
 * this drops all SheetMode/QuickAction/suggestions/keyboard-driven-sheet-state logic; the sheet is
 * always in the WebView state and carries only the follow-up composer alongside the chat.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@ContributesViewModel(FragmentScope::class)
class DuckChatContextualWebViewViewModel @Inject constructor(
    private val dispatchers: DispatcherProvider,
    private val duckChat: DuckChat,
    private val duckChatInternal: DuckChatInternal,
    private val duckChatJSHelper: DuckChatJSHelper,
    private val contextualDataStore: DuckChatContextualDataStore,
    private val sessionTimeoutProvider: DuckChatContextualSessionTimeoutProvider,
    private val timeProvider: DuckChatContextualTimeProvider,
    private val duckChatPixels: DuckChatPixels,
    private val selectionJourney: DuckAiSelectionJourneyWideEvent,
    private val duckChatFeature: DuckChatFeature,
    private val modelManager: DuckAiModelManager,
    private val chatHistoryRepository: ChatHistoryRepository,
    private val contextualEntryPromptStore: ContextualEntryPromptStore,
    private val textSelectionRepository: TextSelectionRepository,
    private val termsConsent: DuckAiTermsConsent,
    private val browserMode: BrowserMode,
    private val entryWideEvent: DuckAiEntryWideEvent,
    promoCampaignJSHelper: PromoCampaignJSHelper,
    private val pdfPageContextResolver: PdfPageContextResolver,
    private val attachErrors: PageContextAttachErrors,
    sheetCloseRequests: ContextualSheetCloseRequests,
    private val limitsHandler: LimitsHandler,
) : ViewModel() {

    private val commandChannel = Channel<Command>(capacity = 1, onBufferOverflow = DROP_OLDEST)
    val commands = commandChannel.receiveAsFlow()

    private val _subscriptionEventDataChannel = Channel<SubscriptionEventData>(capacity = Channel.BUFFERED)
    val subscriptionEventDataFlow = _subscriptionEventDataChannel.receiveAsFlow()

    private var fullModeUrl: String = ""

    private data class PageContextState(
        // The current page reported by the browser — what a manual attach grabs.
        val currentPage: String = "",
        // The frozen snapshot actually submitted for the current attachment, so passive navigation
        // doesn't change what an existing attachment sends.
        val attachedPage: String = "",
    ) {
        override fun toString(): String = "PageContextState"
    }

    private var pageContextState = PageContextState()

    private val pageContextGeneration = AtomicLong()

    private val conversationGeneration = AtomicLong()

    class PageContextRequest internal constructor(internal val tabId: String, internal val generation: Long, internal val conversation: Long)

    fun capturePageContextRequest() = PageContextRequest(_viewState.value.tabId, pageContextGeneration.get(), conversationGeneration.get())

    fun isPageContextRequestCurrent(request: PageContextRequest): Boolean =
        isConversationCurrent(request) && request.generation == pageContextGeneration.get()

    private fun isConversationCurrent(request: PageContextRequest): Boolean =
        request.tabId == _viewState.value.tabId && request.conversation == conversationGeneration.get()

    private val currentPage = MutableStateFlow("")

    var currentPageContext: String
        get() = pageContextState.currentPage
        set(value) {
            if (pageContextState.currentPage != value) pageContextGeneration.incrementAndGet()
            pageContextState = pageContextState.copy(currentPage = value)
            currentPage.value = value
        }

    // Chat id currently shown in the contextual webview, derived from the URL query param.
    private val _chatId = MutableStateFlow<String?>(null)
    val chatId: StateFlow<String?> = _chatId.asStateFlow()

    // A prompt handed over from the contextual entry dialog, submitted once the chat web app signals it
    // is ready (onWebAppReady). Held between opening the sheet and that ready signal.
    private var pendingEntryPrompt: NativeInputPrompt? = null

    // The page context the entry dialog had attached to [pendingEntryPrompt] at hand-off (null if none).
    // Frozen so the first webview prompt reflects the dialog's choice, regardless of the sheet's own
    // native-input auto-attach that may run before the web app is ready.
    private var pendingEntryPageContext: String? = null

    // The selections the entry dialog had attached at hand-off.
    private var pendingEntrySelections: JSONArray? = null

    private var pendingEntryCarriesTermsConsent: Boolean = true

    private var hidingSheetForNewChat = false
    private var fullModeRequested = false
    private var pageRequested = false
    private var pageRequestTimeout: Job? = null

    // When the user asks about an image, the page isn't attached automatically until the prompt is sent, the same as for a text selection.
    private var hasAttachedImage = false

    sealed class Command {
        data class LoadUrl(val url: String) : Command()
        data class OpenFullscreenMode(val url: String) : Command()
        data class ChangeSheetState(
            val newState: Int,
            val prefillNativeInput: String? = null,
            val hideKeyboard: Boolean = false,
        ) : Command()

        data object RequestPageContext : Command()
        data object ShowFireConfirmation : Command()
        data class ShowChatsPopup(val recentChats: List<ChatHistoryItem>) : Command()
        data class ShowNewChatEntryDialog(val tabId: String) : Command()
        data class OpenChatUrl(
            val url: String,
            val sourceTabId: String,
        ) : Command()

        data object LaunchChatHistory : Command()
        data object FocusInput : Command()
        data class OpenSearchInNewTab(val query: String) : Command()
        data class ApplyContextualReopened(val tabId: String) : Command()
        data class ApplyContextualClosed(val tabId: String) : Command()
    }

    private val _viewState: MutableStateFlow<ViewState> = MutableStateFlow(ViewState())
    val viewState: StateFlow<ViewState> = _viewState.asStateFlow()

    init {
        viewModelScope.launch(dispatchers.io()) {
            _viewState.update {
                it.copy(isFireButtonEnabled = duckChatFeature.contextualFireButton().isEnabled())
            }
            observeRecentChats()
        }
        promoCampaignJSHelper.promoRecordEvents
            .onEach { event -> _subscriptionEventDataChannel.trySend(event) }
            .launchIn(viewModelScope)
        _viewState.map { it.tabId }
            .distinctUntilChanged()
            .flatMapLatest { tabId -> duckChatJSHelper.localModelEvents(tabId, contextual = true) }
            .onEach { event -> _subscriptionEventDataChannel.send(event) }
            .launchIn(viewModelScope)
        sheetCloseRequests.tabIds
            .filter { it == _viewState.value.tabId }
            .onEach { onContextualClose() }
            .launchIn(viewModelScope)
    }

    data class ViewState(
        val showFullscreen: Boolean = true,
        val showContext: Boolean = false,
        val contextUrl: String = "",
        val contextTitle: String = "",
        val contextMimeType: String = "",
        val tabId: String = "",
        val userRemovedContext: Boolean = false,
        val isFireButtonEnabled: Boolean = false,
        val recentChats: List<ChatHistoryItem> = emptyList(),
    )

    private suspend fun isStoredChatMissingFromHistory(url: String?): Boolean {
        val chatId = extractChatId(url) ?: return false
        val chats = chatHistoryRepository.observeChats().firstOrNull() ?: return false
        return chats.none { it.chatId == chatId }
    }

    private fun observeRecentChats() {
        combine(chatHistoryRepository.observeChats(), _chatId) { chats, currentChatId ->
            chats
                .asSequence()
                .filterNot { it.chatId == currentChatId }
                .sortedByDescending { it.lastEditMillis }
                .take(MAX_RECENT_CHATS)
                .toList()
        }
            .flowOn(dispatchers.io())
            .onEach { recent -> _viewState.update { it.copy(recentChats = recent) } }
            .launchIn(viewModelScope)
    }

    fun onSheetOpened(tabId: String) {
        conversationGeneration.incrementAndGet()
        pageContextGeneration.incrementAndGet()
        duckChatPixels.reportContextualSheetOpened()
        _viewState.update { it.copy(tabId = tabId) }
        val pendingEntry = contextualEntryPromptStore.consume(tabId)
        entryWideEvent.onContextualSheetOpened(tabId, pendingEntry != null, null, voice = pendingEntry?.voice == true)
        viewModelScope.launch(dispatchers.io()) {
            if (pendingEntry != null) {
                // Composed in the entry dialog: open straight into the chat and auto-submit. Page context
                // came over with the prompt, so there's no need to request it again here.
                startChatFromEntryPrompt(tabId, pendingEntry)
                return@launch
            }
            // No fresh prompt for this open — drop any leftover from an aborted hand-off (sheet dismissed
            // before onWebAppReady) so this load's onWebAppReady doesn't auto-submit a stale prompt.
            pendingEntryPrompt = null
            logcat { "Duck.ai: onSheetOpened for tab=$tabId" }
            withContext(dispatchers.main()) {
                commandChannel.trySend(Command.RequestPageContext)
            }

            val existingChatUrl = contextualDataStore.getTabChatUrl(tabId)
            val isSessionValid = shouldReuseStoredChatUrl(tabId)
            val shouldReuseUrl = !existingChatUrl.isNullOrBlank() &&
                isSessionValid &&
                !isStoredChatMissingFromHistory(existingChatUrl)
            entryWideEvent.onContextualSheetUrlResolved(tabId, existingChatUrl.takeIf { shouldReuseUrl })
            if (shouldReuseUrl) {
                logcat { "Duck.ai: tab=$tabId has an existing url and don't need to restart the session" }
                duckChatPixels.reportContextualSheetSessionRestored()
                loadWebViewUrl(tabId, existingChatUrl!!)
            } else {
                logcat { "Duck.ai: tab=$tabId session expired or absent, starting a new chat" }
                if (!isSessionValid) selectionJourney.onJourneyEnded(tabId, SelectionTerminalReason.SESSION_EXPIRED)
                loadFreshChat(tabId)
            }
        }
    }

    fun onSheetReopened() {
        logcat { "Duck.ai: onSheetReopened" }
        commandChannel.trySend(Command.ApplyContextualReopened(_viewState.value.tabId))

        duckChatPixels.reportContextualSheetOpened()
        val tabId = _viewState.value.tabId
        val pendingEntry = contextualEntryPromptStore.consume(tabId)
        entryWideEvent.onContextualSheetOpened(tabId, pendingEntry != null, null, voice = pendingEntry?.voice == true)
        viewModelScope.launch(dispatchers.io()) {
            if (pendingEntry != null) {
                // Composed in the entry dialog while the (persisted) sheet was hidden: reload into a fresh
                // chat and auto-submit. The reload makes the web app re-request its hand-off data, so
                // onWebAppReady fires again — the same delivery path as the first open.
                startChatFromEntryPrompt(tabId, pendingEntry)
                return@launch
            }
            // No fresh prompt for this reopen — drop any leftover from an aborted hand-off (sheet dismissed
            // before onWebAppReady) so this load's onWebAppReady doesn't auto-submit a stale prompt.
            pendingEntryPrompt = null
            withContext(dispatchers.main()) {
                logcat { "Duck.ai: requesting page context after sheet reopened" }
                commandChannel.trySend(Command.RequestPageContext)
            }
            reopenWebViewState(tabId)
        }
    }

    private suspend fun reopenWebViewState(tabId: String) {
        val shouldReuseSession = shouldReuseStoredChatUrl(tabId)
        val existingChatUrl = contextualDataStore.getTabChatUrl(tabId)
        if (!shouldReuseSession || isStoredChatMissingFromHistory(existingChatUrl)) {
            val reason = if (shouldReuseSession) SelectionTerminalReason.NEW_CHAT else SelectionTerminalReason.SESSION_EXPIRED
            selectionJourney.onJourneyEnded(tabId, reason)
            resetToNewChat()
            hidingSheetForNewChat = true
            withContext(dispatchers.main()) {
                commandChannel.trySend(Command.ShowNewChatEntryDialog(tabId))
            }
            return
        }
        entryWideEvent.onContextualSheetUrlResolved(tabId, existingChatUrl)
        withContext(dispatchers.main()) {
            commandChannel.trySend(Command.ChangeSheetState(BottomSheetBehavior.STATE_EXPANDED))
        }
        if (existingChatUrl == null) {
            loadFreshChat(tabId)
        } else {
            withContext(dispatchers.main()) {
                setSheetUrl(existingChatUrl)
                _viewState.update { state ->
                    state.copy(showFullscreen = hasChatId(existingChatUrl))
                }
            }
            duckChatPixels.reportContextualSheetSessionRestored()
        }
    }

    private suspend fun loadFreshChat(tabId: String) {
        limitsHandler.reset(ChatStateStore.contextualKey(tabId))
        val chatUrl = duckChat.getDuckChatUrl("", false, sidebar = true)
        withContext(dispatchers.main()) {
            setSheetUrl(chatUrl)
            _viewState.update {
                it.copy(showFullscreen = hasChatId(chatUrl), tabId = tabId)
            }
            commandChannel.trySend(Command.ChangeSheetState(BottomSheetBehavior.STATE_EXPANDED))
            commandChannel.trySend(Command.LoadUrl(chatUrl))
        }
    }

    private suspend fun loadWebViewUrl(
        tabId: String,
        existingChatUrl: String,
    ) {
        val hasChatHistory = hasChatId(existingChatUrl)
        withContext(dispatchers.main()) {
            setSheetUrl(existingChatUrl)
            _viewState.update { current ->
                current.copy(showFullscreen = hasChatHistory, tabId = tabId)
            }
            commandChannel.trySend(Command.ChangeSheetState(BottomSheetBehavior.STATE_EXPANDED))
            commandChannel.trySend(Command.LoadUrl(existingChatUrl))
        }
    }

    private suspend fun startChatFromEntryPrompt(
        tabId: String,
        entry: ContextualEntryPrompt,
    ) {
        // Freeze the prompt and the dialog's attachment decision (a page context, or none). The first
        // webview prompt carries exactly this; the sheet's own native-input attachment state must not add
        // to or remove from it.
        pendingEntryPrompt = entry.prompt
        pendingEntryPageContext = entry.serializedPageContext
        entry.serializedPageContext?.let { currentPageContext = it }
        pendingEntrySelections = entry.selectionsJson
        pendingEntryCarriesTermsConsent = entry.carriesTermsConsent
        limitsHandler.reset(ChatStateStore.contextualKey(tabId))
        val handedOffWithoutContext = entry.serializedPageContext == null
        val chatUrl = duckChat.getDuckChatUrl("", false, sidebar = true)
        withContext(dispatchers.main()) {
            setSheetUrl(chatUrl)
            _viewState.update {
                it.copy(
                    showFullscreen = hasChatId(chatUrl),
                    tabId = tabId,
                    showContext = false,
                    userRemovedContext = handedOffWithoutContext,
                )
            }
            commandChannel.trySend(Command.ChangeSheetState(BottomSheetBehavior.STATE_EXPANDED))
            commandChannel.trySend(Command.LoadUrl(chatUrl))
        }
    }

    /**
     * Signalled by the fragment when the chat web app has requested its hand-off data (i.e. it is loaded
     * and subscribed). Submitting the entry-dialog prompt here — rather than at page-finished — avoids a
     * race where the prompt event is emitted before the web app can receive it.
     */
    fun onWebAppReady() {
        val entry = pendingEntryPrompt ?: return
        val entryPageContext = pendingEntryPageContext
        val entrySelections = pendingEntrySelections
        val entryCarriesTermsConsent = pendingEntryCarriesTermsConsent
        pendingEntryPrompt = null
        pendingEntryPageContext = null
        pendingEntrySelections = null
        submitPrompt(
            prompt = entry.prompt,
            modelId = entry.modelId,
            reasoningEffort = entry.reasoningEffort,
            selectedTool = entry.selectedTool,
            imagesJson = entry.imagesJson,
            filesJson = entry.filesJson,
            pageContextSerialized = entryPageContext,
            selectionsJson = entrySelections,
            pastedJson = entry.pastedJson,
            carriesTermsConsent = entryCarriesTermsConsent,
            localTask = entry.localTask,
            suggestionId = entry.suggestionId,
        )
    }

    fun onPromptSent(
        prompt: String,
        followUpPrefill: String? = null,
        modelId: String? = null,
        reasoningEffort: String? = null,
        selectedTool: String? = null,
        imagesJson: JSONArray? = null,
        filesJson: JSONArray? = null,
        selectionsJson: JSONArray? = null,
        pastedJson: JSONArray? = null,
    ) {
        hasAttachedImage = false
        val attachedContext = pageContextState.attachedPage.takeIf { _viewState.value.showContext }
        selectionsJson?.length()?.takeIf { it > 0 }?.let { duckChatPixels.reportContextualPromptSubmittedWithSelections(it) }
        submitPrompt(
            prompt = prompt,
            followUpPrefill = followUpPrefill,
            modelId = modelId,
            reasoningEffort = reasoningEffort,
            selectedTool = selectedTool,
            imagesJson = imagesJson,
            filesJson = filesJson,
            pageContextSerialized = attachedContext,
            selectionsJson = selectionsJson,
            pastedJson = pastedJson,
        )
    }

    private fun submitPrompt(
        prompt: String,
        followUpPrefill: String? = null,
        modelId: String? = null,
        reasoningEffort: String? = null,
        selectedTool: String? = null,
        imagesJson: JSONArray? = null,
        filesJson: JSONArray? = null,
        pageContextSerialized: String?,
        selectionsJson: JSONArray? = null,
        pastedJson: JSONArray? = null,
        carriesTermsConsent: Boolean = true,
        localTask: String? = null,
        suggestionId: String? = null,
    ) {
        val expectedTabId = _viewState.value.tabId
        val attachmentRequest = capturePageContextRequest()
        viewModelScope.launch(dispatchers.io()) {
            val resolvedContext = if (pageContextSerialized != null && PdfPageContextResolver.isPdf(pageContextSerialized)) {
                val resolved = pdfPageContextResolver.resolve(
                    expectedTabId,
                    pageContextSerialized,
                    true,
                    PageContextTrigger.USER_REQUEST,
                )
                if (!isConversationCurrent(attachmentRequest)) return@launch
                if (!isPageContextRequestCurrent(attachmentRequest)) {
                    null
                } else if (resolved !is PdfPageContextResolver.Result.Pdf || resolved.data == null) {
                    if (_viewState.value.tabId == expectedTabId) {
                        attachErrors.showFor(expectedTabId, (resolved as? PdfPageContextResolver.Result.Pdf)?.document?.availability)
                        _viewState.update { it.copy(showContext = false) }
                        commandChannel.trySend(Command.ChangeSheetState(BottomSheetBehavior.STATE_EXPANDED, prefillNativeInput = prompt))
                    }
                    return@launch
                } else {
                    resolved.toJson()
                }
            } else {
                pageContextSerialized?.takeIf { it.isNotBlank() }?.let { runCatching { JSONObject(it) }.getOrNull() }
            }
            if (_viewState.value.tabId != expectedTabId) return@launch
            val prefillText = followUpPrefill?.takeIf { it.isNotEmpty() }
            val prefillEvent = prefillText?.let { generatePrefillEvent(it) }
            withContext(dispatchers.main()) {
                if (!isConversationCurrent(attachmentRequest)) return@withContext
                val contextPrompt =
                    generateContextPrompt(
                        prompt,
                        modelId,
                        reasoningEffort,
                        selectedTool,
                        imagesJson,
                        filesJson,
                        resolvedContext.takeIf { isPageContextRequestCurrent(attachmentRequest) },
                        selectionsJson,
                        pastedJson,
                        carriesTermsConsent,
                        localTask,
                        suggestionId,
                    )

                if (!isConversationCurrent(attachmentRequest)) return@withContext
                if (!isPageContextRequestCurrent(attachmentRequest)) contextPrompt.params.remove("pageContext")
                if (contextPrompt.params.has("pageContext")) {
                    duckChatPixels.reportContextualPromptSubmittedWithContextNative()
                } else {
                    duckChatPixels.reportContextualPromptSubmittedWithoutContextNative()
                }
                _viewState.update {
                    // The context has already been captured in contextPrompt above, so drop the
                    // page-context chip from the composer once the prompt is sent.
                    it.copy(showContext = false)
                }
                _subscriptionEventDataChannel.trySend(contextPrompt)
                prefillEvent?.let { _subscriptionEventDataChannel.trySend(it) }
                // Always pass a non-null prefill: a draft preserves the typed text, empty clears the native
                // chat input so stale text from a previous interaction doesn't reappear.
                commandChannel.trySend(
                    Command.ChangeSheetState(
                        newState = BottomSheetBehavior.STATE_EXPANDED,
                        prefillNativeInput = prefillText.orEmpty(),
                    ),
                )
            }
        }
    }

    fun onVoiceRecognitionSuccess(
        query: String,
        isDuckAiResult: Boolean,
    ) {
        if (query.isBlank()) return
        if (isDuckAiResult) {
            onPromptSent(query)
        } else {
            emitCommand(Command.OpenSearchInNewTab(query))
        }
    }

    private fun emitCommand(command: Command) {
        viewModelScope.launch(dispatchers.main()) {
            commandChannel.trySend(command)
        }
    }

    private fun generatePrefillEvent(text: String): SubscriptionEventData {
        val params = JSONObject().apply {
            put("platform", "android")
            put("tool", "query")
            put(
                "query",
                JSONObject().apply {
                    put("prompt", text)
                    put("autoSubmit", false)
                },
            )
        }
        return SubscriptionEventData(
            featureName = RealDuckChatJSHelper.DUCK_CHAT_FEATURE_NAME,
            subscriptionName = "submitAIChatNativePrompt",
            params = params,
        )
    }

    fun onChatPageLoaded(url: String?) {
        logcat { "Duck.ai: onChatPageLoaded $url" }
        if (url == null) return
        setSheetUrl(url)
        val hasChatId = hasChatId(url)

        viewModelScope.launch {
            _viewState.update { current -> current.copy(showFullscreen = hasChatId) }
        }

        if (hasChatId) {
            val tabId = _viewState.value.tabId
            if (tabId.isNotBlank()) {
                viewModelScope.launch(dispatchers.io()) {
                    contextualDataStore.persistTabChatUrl(tabId, url, browserMode)
                }
            }
        }
    }

    private suspend fun generateContextPrompt(
        prompt: String,
        modelId: String? = null,
        reasoningEffort: String? = null,
        selectedTool: String? = null,
        imagesJson: JSONArray? = null,
        filesJson: JSONArray? = null,
        pageContext: JSONObject?,
        selectionsJson: JSONArray? = null,
        pastedJson: JSONArray? = null,
        carriesTermsConsent: Boolean = true,
        localTask: String? = null,
        suggestionId: String? = null,
    ): SubscriptionEventData {
        // The unified input widget is the source of truth for model/reasoning/tool/attachments when it
        // is the composer; fall back to the shared model manager for callers that don't pass them.
        val resolvedModelId = modelId ?: modelManager.getSelectedModelId()
        val resolvedReasoningEffort = reasoningEffort ?: modelManager.getResolvedReasoningEffort()
        val params =
            JSONObject().apply {
                put("platform", "android")
                put("tool", "query")
                put(
                    "query",
                    JSONObject().apply {
                        put("prompt", prompt)
                        put("autoSubmit", true)
                        if (resolvedModelId != null) {
                            put("modelId", resolvedModelId)
                        }
                        if (resolvedReasoningEffort != null) {
                            put("reasoningEffort", resolvedReasoningEffort)
                        }
                        if (selectedTool != null) {
                            put("toolChoice", JSONArray().apply { put(selectedTool) })
                        }
                        if (imagesJson != null) {
                            put("images", imagesJson)
                        }
                        if (filesJson != null) {
                            put("files", filesJson)
                        }
                        if (pastedJson != null) {
                            put("textPasted", pastedJson)
                        }
                        if (localTask != null) {
                            put("localTask", localTask)
                        }
                        if (suggestionId != null) {
                            put("suggestionId", suggestionId)
                        }
                    },
                )
                pageContext?.let { put("pageContext", it) }
                selectionsJson?.let { put("selections", it) }
            }
        if (carriesTermsConsent) termsConsent.carry(params, browserMode)

        return SubscriptionEventData(
            featureName = RealDuckChatJSHelper.DUCK_CHAT_FEATURE_NAME,
            subscriptionName = "submitAIChatNativePrompt",
            params = params,
        )
    }

    private suspend fun generatePageContextEventData(): SubscriptionEventData {
        val pageContext = if (isContextValid(currentPageContext)) {
            if (PdfPageContextResolver.isPdf(currentPageContext)) {
                pdfPageContextResolver.resolve(
                    _viewState.value.tabId,
                    currentPageContext,
                    duckChatInternal.isAutomaticContextAttachmentEnabled() && _viewState.value.showContext,
                    PageContextTrigger.AUTO,
                )?.toJson()
            } else {
                JSONObject(currentPageContext)
            }
        } else {
            logcat { "Duck.ai: pageContext is not valid" }
            null
        }

        val params = JSONObject().apply {
            if (pageContext?.optString("mimeType") == PDF_MIME_TYPE ||
                (duckChatInternal.isAutomaticContextAttachmentEnabled() && _viewState.value.showContext)
            ) {
                put("pageContext", pageContext ?: JSONObject.NULL)
            } else {
                put("pageContext", JSONObject.NULL)
            }
        }
        return SubscriptionEventData(
            featureName = RealDuckChatJSHelper.DUCK_CHAT_FEATURE_NAME,
            subscriptionName = "submitAIChatPageContext",
            params = params,
        )
    }

    fun onContextualClose() {
        conversationGeneration.incrementAndGet()
        viewModelScope.launch(dispatchers.main()) {
            commandChannel.trySend(Command.ChangeSheetState(BottomSheetBehavior.STATE_HIDDEN))
        }
    }

    fun onSheetClosed() {
        pageRequested = false
        pageRequestTimeout?.cancel()
        pageRequestTimeout = null
        conversationGeneration.incrementAndGet()
        pageContextGeneration.incrementAndGet()
        if (hidingSheetForNewChat) {
            // New Chat hid the sheet only to hand off to the entry dialog — not a user dismissal. Skip
            // onContextualClosed (which would revert the tab's contextual input state and strip the entry
            // dialog composer's affordances) and the dismissed pixel. The STATE_HIDDEN callback lands
            // after the sheet's settle animation, so this consume happens well after the dialog opened.
            hidingSheetForNewChat = false
            return
        }
        val tabId = _viewState.value.tabId
        entryWideEvent.onContextualSheetClosed(tabId)
        duckChatPixels.reportContextualSheetDismissed()
        selectionJourney.onSurfaceDismissed(tabId)
        if (tabId.isNotBlank()) {
            val closedAt = timeProvider.currentTimeMillis()
            viewModelScope.launch(dispatchers.io()) {
                contextualDataStore.persistTabClosedTimestamp(tabId, closedAt, browserMode)
            }
        }
        commandChannel.trySend(Command.ApplyContextualClosed(tabId))
    }

    fun removePageContext() {
        pageContextGeneration.incrementAndGet()
        logcat { "Duck.ai Contextual: removePageContext" }
        _viewState.update { current ->
            current.copy(showContext = false, userRemovedContext = true)
        }
        duckChatPixels.reportContextualPageContextRemovedNative()
    }

    fun addPageContext() {
        logcat { "Duck.ai Contextual: addPageContext" }
        viewModelScope.launch {
            if (!isContextValid(currentPageContext, reportInvalidPixels = true)) return@launch
            val tabId = _viewState.value.tabId
            if (!JSONObject(currentPageContext).optBoolean("attachable", true)) {
                attachErrors.showFor(tabId, pdfPageContextResolver.getMetadata(tabId)?.availability)
                return@launch
            }
            attachErrors.clear(tabId)
            duckChatPixels.reportContextualPageContextManuallyAttachedNative()
            attachCurrentPageContext()
            if (PdfPageContextResolver.isPdf(currentPageContext)) {
                val request = capturePageContextRequest()
                val resolved = pdfPageContextResolver.resolve(
                    _viewState.value.tabId,
                    currentPageContext,
                    true,
                    PageContextTrigger.USER_REQUEST,
                )
                if (!isPageContextRequestCurrent(request) || !_viewState.value.showContext) {
                    return@launch
                }
                if (resolved !is PdfPageContextResolver.Result.Pdf || resolved.data == null) {
                    attachErrors.showFor(tabId, (resolved as? PdfPageContextResolver.Result.Pdf)?.document?.availability)
                    _viewState.update { it.copy(showContext = false) }
                }
                _subscriptionEventDataChannel.send(
                    SubscriptionEventData(
                        RealDuckChatJSHelper.DUCK_CHAT_FEATURE_NAME,
                        "submitAIChatPageContext",
                        JSONObject().put("pageContext", resolved?.toJson() ?: JSONObject.NULL),
                    ),
                )
            }
        }
    }

    private fun attachCurrentPageContext() {
        pageContextState = pageContextState.copy(attachedPage = pageContextState.currentPage)
        val json = JSONObject(currentPageContext)
        _viewState.update { current ->
            current.copy(
                showContext = true,
                userRemovedContext = false,
                contextTitle = json.optString("title"),
                contextMimeType = json.optString("mimeType"),
                contextUrl = json.optString("url"),
            )
        }
    }

    private fun isContextValid(
        pageContext: String,
        reportInvalidPixels: Boolean = false,
    ): Boolean {
        if (pageContext.isEmpty()) {
            logcat { "Duck.ai: pageContext is empty" }
            if (reportInvalidPixels) duckChatPixels.reportContextualPageContextInvalidEmpty()
            return false
        }
        val json = try {
            JSONObject(pageContext)
        } catch (_: JSONException) {
            logcat { "Duck.ai: pageContext is not valid JSON" }
            if (reportInvalidPixels) duckChatPixels.reportContextualPageContextCollectionEmpty()
            return false
        }
        val title = json.optString("title").takeIf { it.isNotBlank() }
        if (json.optString("mimeType") == PDF_MIME_TYPE) {
            return title != null
        }
        val content = json.optString("content").takeIf { it.isNotBlank() }
        if (reportInvalidPixels) {
            if (title == null) duckChatPixels.reportContextualPageContextInvalidNoTitle()
            if (content == null) duckChatPixels.reportContextualPageContextInvalidNoContent()
        }
        return title != null && content != null
    }

    fun onAskAboutPageClicked() {
        if (isContextValid(currentPageContext)) {
            attachRequestedPage()
            return
        }
        pageRequested = true
        pageRequestTimeout?.cancel()
        pageRequestTimeout = viewModelScope.launch {
            commandChannel.trySend(Command.RequestPageContext)
            delay(PageContextAttachErrors.REQUEST_TIMEOUT)
            // The request stays open, so a page that loads late still attaches and clears this error.
            attachErrors.showTimedOut(_viewState.value.tabId)
        }
    }

    private fun attachRequestedPage() {
        addPageContext()
        commandChannel.trySend(Command.FocusInput)
    }

    fun onFullModeRequested() {
        // The sheet stays up until the new tab shows, so a second tap would report the entry again.
        if (fullModeRequested) return
        fullModeRequested = true
        logcat { "Duck.ai: request fullmode url $fullModeUrl" }
        val hasPrompt = fullModeUrl.isNotEmpty()
        val chatUrl = fullModeUrl.ifEmpty { duckChat.getDuckChatUrl("", false, sidebar = false) }
        viewModelScope.launch {
            commandChannel.trySend(Command.OpenFullscreenMode(chatUrl))
        }
        duckChatInternal.reportDuckChatEntry(DuckChatEntryPoint.CONTEXTUAL_CHAT, opensNewTab = true, hasPrompt = hasPrompt)
        duckChatPixels.reportContextualSheetExpanded()
        val tabId = viewState.value.tabId
        selectionJourney.onJourneyEnded(tabId, SelectionTerminalReason.MOVED_TO_TAB)
        textSelectionRepository.consume(tabId)
    }

    fun onImageAttached() {
        hasAttachedImage = true
    }

    fun onPageContextReceived(
        tabId: String,
        pageContext: String,
    ) {
        if (isContextValid(pageContext)) {
            currentPageContext = pageContext
        }
        if (isContextValid(pageContext, reportInvalidPixels = true)) {
            val json = JSONObject(pageContext)
            val title = json.optString("title")
            val url = json.optString("url")

            val current = _viewState.value
            val allowsAutomaticContextAttachment = duckChatInternal.isAutomaticContextAttachmentEnabled()

            val urlChanged = current.contextUrl.isNotEmpty() && url != current.contextUrl
            val remainsUserRemoved = current.userRemovedContext && !urlChanged
            val hasTextSelections = textSelectionRepository.selections(tabId).value.isNotEmpty()
            val dropStaleAttachment = !allowsAutomaticContextAttachment && current.showContext && urlChanged

            val showContext = when {
                !json.optBoolean("attachable", true) -> false
                allowsAutomaticContextAttachment -> !remainsUserRemoved && !hasTextSelections && !hasAttachedImage
                dropStaleAttachment -> false
                else -> current.showContext
            }
            val newlyAutoAttached = showContext && !current.showContext
            if (showContext) {
                pageContextState = pageContextState.copy(attachedPage = pageContext)
            }
            _viewState.update {
                it.copy(
                    contextTitle = title,
                    contextMimeType = json.optString("mimeType"),
                    contextUrl = url,
                    tabId = tabId,
                    showContext = showContext,
                    userRemovedContext = remainsUserRemoved,
                )
            }
            if (newlyAutoAttached) {
                attachErrors.clear(tabId)
                duckChatPixels.reportContextualPageContextAutoAttached()
            }
            if (allowsAutomaticContextAttachment || duckChatInternal.areMultipleContentAttachmentsEnabled() ||
                PdfPageContextResolver.isPdf(pageContext)
            ) {
                viewModelScope.launch(dispatchers.main()) {
                    val request = capturePageContextRequest()
                    val event = generatePageContextEventData()
                    if (isPageContextRequestCurrent(request)) {
                        _subscriptionEventDataChannel.trySend(event)
                    }
                }
            }
            if (pageRequested) {
                pageRequested = false
                pageRequestTimeout?.cancel()
                pageRequestTimeout = null
                // Auto-attach already added the page; adding it again would repeat the attach pixels and the PDF submit.
                if (newlyAutoAttached) commandChannel.trySend(Command.FocusInput) else attachRequestedPage()
            }
        }
    }

    // Like the native sheet, a user's request waits for a page still loading instead of failing at once.
    suspend fun awaitPageForJsCall(
        method: String,
        data: JSONObject?,
    ) {
        val reason = data?.optString(RealDuckChatJSHelper.REASON) ?: RealDuckChatJSHelper.REASON_USER_ACTION
        if (method != RealDuckChatJSHelper.METHOD_GET_PAGE_CONTEXT || reason != RealDuckChatJSHelper.REASON_USER_ACTION) return
        if (currentPage.value.isNotEmpty()) return
        if (pdfPageContextResolver.getMetadata(_viewState.value.tabId) != null) return
        withTimeoutOrNull(PageContextAttachErrors.REQUEST_TIMEOUT) { currentPage.first { it.isNotEmpty() } }
    }

    fun handleJSCall(method: String): Boolean {
        return when (method) {
            RealDuckChatJSHelper.METHOD_CLOSE_AI_CHAT -> {
                logcat { "Duck.ai: $method handled at the VM level" }
                onContextualClose()
                true
            }

            else -> false
        }
    }

    fun onNewChatRequestedFromPopup() {
        // Hand New Chat off to the transparent entry dialog: clear the current chat's stored status now
        // so it isn't resumed, then let the dialog command hide the sheet. Mark the impending hide as a
        // handoff so onSheetClosed doesn't revert the tab's contextual input state.
        duckChatPixels.reportContextualSheetNewChatFromPopup()
        selectionJourney.onJourneyEnded(viewState.value.tabId, SelectionTerminalReason.NEW_CHAT)
        hidingSheetForNewChat = true
        resetToNewChat()
        commandChannel.trySend(Command.ShowNewChatEntryDialog(_viewState.value.tabId))
    }

    fun onChatsIconClicked() {
        val state = _viewState.value
        logcat { "Duck.ai Contextual: onChatsIconClicked recentChats=${state.recentChats.size}" }
        duckChatPixels.reportContextualChatsMenuTapped()
        if (state.recentChats.isEmpty()) {
            // No recent chats means there's no popup to show, so go straight to chat history.
            commandChannel.trySend(Command.LaunchChatHistory)
        } else {
            duckChatPixels.reportContextualRecentChatsPopupDisplayed()
            commandChannel.trySend(Command.ShowChatsPopup(recentChats = state.recentChats))
        }
    }

    fun onOpenDuckAiFromPopup() {
        duckChatPixels.reportContextualOpenDuckAiMenuTapped()
        val url = duckChat.getDuckChatUrl(query = "", autoPrompt = false)
        val sourceTabId = _viewState.value.tabId
        duckChatInternal.reportDuckChatEntry(DuckChatEntryPoint.CONTEXTUAL_CHAT, opensNewTab = true, hasPrompt = false)
        commandChannel.trySend(Command.OpenChatUrl(url = url, sourceTabId = sourceTabId))
    }

    fun onRecentChatClicked(chatId: String) {
        duckChatPixels.reportContextualRecentChatSelected()
        val url = duckChatInternal.buildChatUrl(chatId)
        val sourceTabId = _viewState.value.tabId
        duckChatInternal.reportDuckChatEntry(DuckChatEntryPoint.RECENT_CHAT_CONTEXTUAL, opensNewTab = true, hasPrompt = false)
        commandChannel.trySend(Command.OpenChatUrl(url = url, sourceTabId = sourceTabId))
    }

    fun onViewAllChatsClicked() {
        duckChatPixels.reportContextualViewAllChatsTapped()
        commandChannel.trySend(Command.LaunchChatHistory)
    }

    fun onFireButtonClicked() {
        duckChatPixels.reportContextualFireButtonTapped()
        viewModelScope.launch {
            commandChannel.trySend(Command.ShowFireConfirmation)
        }
    }

    fun onContextualFireConfirmed() {
        duckChatPixels.reportContextualFireButtonConfirmed()
        selectionJourney.onJourneyEnded(viewState.value.tabId, SelectionTerminalReason.CHAT_CLEARED)
        resetToNewChat()
        commandChannel.trySend(Command.ChangeSheetState(BottomSheetBehavior.STATE_HIDDEN))
    }

    // Clears the current chat and resets attachment/context so the next open starts fresh, without
    // touching the sheet position (callers decide what to do with the sheet). Fires the NEW_CHAT
    // native action so the web app resets too.
    private fun resetToNewChat() {
        conversationGeneration.incrementAndGet()
        hasAttachedImage = false
        viewModelScope.launch(dispatchers.io()) {
            val currentTabId = _viewState.value.tabId
            if (currentTabId.isBlank()) return@launch
            contextualDataStore.resetTabChat(currentTabId)
            limitsHandler.reset(ChatStateStore.contextualKey(currentTabId))
            textSelectionRepository.consume(currentTabId)
            withContext(dispatchers.main()) {
                clearSheetUrl()
                pageContextState = pageContextState.copy(attachedPage = "")
                _viewState.update {
                    it.copy(
                        showFullscreen = true,
                        showContext = false,
                        userRemovedContext = false,
                    )
                }
                val subscriptionEvent = duckChatJSHelper.onNativeAction(NativeAction.NEW_CHAT)
                _subscriptionEventDataChannel.trySend(subscriptionEvent)
            }
        }
    }

    private fun hasChatId(url: String?): Boolean = !extractChatId(url).isNullOrBlank()

    private fun extractChatId(url: String?): String? {
        val uri = url?.toUri() ?: return null
        return uri.toChatIdOrNull(duckChat)
    }

    // Owns the coupled (fullModeUrl, _chatId) invariant: _chatId is always extractChatId(fullModeUrl).
    private fun setSheetUrl(url: String) {
        fullModeUrl = url
        _chatId.value = extractChatId(url)
    }

    private fun clearSheetUrl() {
        fullModeUrl = ""
        _chatId.value = null
    }

    private suspend fun shouldReuseStoredChatUrl(tabId: String): Boolean {
        val lastClosedTimestamp = contextualDataStore.getTabClosedTimestamp(tabId) ?: return true
        val timeoutMs = sessionTimeoutProvider.sessionTimeoutMillis()
        if (timeoutMs <= 0) return false
        val elapsedMs = timeProvider.currentTimeMillis() - lastClosedTimestamp
        return elapsedMs <= timeoutMs
    }

    companion object {
        const val MAX_RECENT_CHATS = 5
    }
}
