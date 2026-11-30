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

package com.duckduckgo.duckchat.impl.ui

import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.duckduckgo.app.browser.DuckDuckGoUrlDetector
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Daily
import com.duckduckgo.app.tabs.DuckChatLaunch
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.browser.api.autocomplete.AutoComplete
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteResult
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteSuggestion
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteSuggestion.AutoCompleteHistoryRelatedSuggestion.AutoCompleteHistorySearchSuggestion
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteSuggestion.AutoCompleteHistoryRelatedSuggestion.AutoCompleteHistorySuggestion
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteSuggestion.AutoCompleteSearchSuggestion
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteSuggestion.AutoCompleteUrlSuggestion.AutoCompleteBookmarkSuggestion
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteSuggestion.AutoCompleteUrlSuggestion.AutoCompleteSwitchToTabSuggestion
import com.duckduckgo.browser.api.autocomplete.AutoCompleteFactory
import com.duckduckgo.browser.api.autocomplete.AutoCompleteSettings
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.codegen.annotations.ContributesViewModel
import com.duckduckgo.common.utils.ConflatedJob
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.common.utils.plugins.ActivePluginPoint
import com.duckduckgo.di.scopes.ViewScope
import com.duckduckgo.duckchat.api.DuckAiFeatureState
import com.duckduckgo.duckchat.api.DuckChatEntryPoint
import com.duckduckgo.duckchat.api.nativeinput.NativeInputState
import com.duckduckgo.duckchat.api.nativeinput.NativeInputState.InteractionLock
import com.duckduckgo.duckchat.api.nativeinput.NativeInputStateProvider
import com.duckduckgo.duckchat.api.nativeinput.NativeInputStatePublisher
import com.duckduckgo.duckchat.impl.ChatState
import com.duckduckgo.duckchat.impl.DuckChatInternal
import com.duckduckgo.duckchat.impl.EditPromptRequest
import com.duckduckgo.duckchat.impl.attention.DuckAiResponseAttentionTracker
import com.duckduckgo.duckchat.impl.feature.DuckAiChatHistoryFeature
import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import com.duckduckgo.duckchat.impl.feature.maxUrlSuggestions
import com.duckduckgo.duckchat.impl.helper.PendingNativeFile
import com.duckduckgo.duckchat.impl.helper.PendingNativeImage
import com.duckduckgo.duckchat.impl.helper.PendingNativePromptStore
import com.duckduckgo.duckchat.impl.models.DuckAiModelManager
import com.duckduckgo.duckchat.impl.models.ModelState
import com.duckduckgo.duckchat.impl.models.ReasoningMode
import com.duckduckgo.duckchat.impl.models.ReasoningResolver
import com.duckduckgo.duckchat.impl.models.Tool
import com.duckduckgo.duckchat.impl.models.forTab
import com.duckduckgo.duckchat.impl.models.modelSourceFor
import com.duckduckgo.duckchat.impl.nativeinput.ChatStateStore
import com.duckduckgo.duckchat.impl.nativeinput.NativeInputPlugin
import com.duckduckgo.duckchat.impl.nativeinput.NewChatDetector
import com.duckduckgo.duckchat.impl.nativeinput.NewChatHintsPixels
import com.duckduckgo.duckchat.impl.nativeinput.NewChatHintsUsage
import com.duckduckgo.duckchat.impl.nativeinput.footer.NativeInputFooterContext
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelPageType
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelParameters
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelSurface
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixels
import com.duckduckgo.duckchat.impl.pixel.InputOutcomeTracker
import com.duckduckgo.duckchat.impl.pixel.InputSubmitMethod
import com.duckduckgo.duckchat.impl.terms.DuckAiTermsRepository
import com.duckduckgo.duckchat.impl.ui.nativeinput.suggestions.ChatSuggestion
import com.duckduckgo.duckchat.impl.ui.nativeinput.suggestions.reader.ChatSuggestionsReader
import com.duckduckgo.duckchat.impl.wideevents.DuckAiResponseWaitWideEvent
import com.duckduckgo.duckchat.store.impl.DuckAiChat
import com.duckduckgo.duckchat.store.impl.DuckAiChatStore
import com.duckduckgo.history.api.NavigationHistory
import com.duckduckgo.subscriptions.api.Product
import com.duckduckgo.subscriptions.api.Subscriptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class ChatTabSuggestions(
    val chatHistory: List<ChatSuggestion>,
    val urlSuggestions: AutoCompleteResult,
)

@ContributesViewModel(ViewScope::class)
class NativeInputModeWidgetViewModel @Inject constructor(
    private val duckChatInternal: DuckChatInternal,
    private val duckDuckGoUrlDetector: DuckDuckGoUrlDetector,
    duckAiFeatureState: DuckAiFeatureState,
    subscriptions: Subscriptions,
    private val pendingNativePromptStore: PendingNativePromptStore,
    private val chatSuggestionsReader: ChatSuggestionsReader,
    private val nativeInputPlugins: ActivePluginPoint<NativeInputPlugin>,
    autoCompleteFactory: AutoCompleteFactory,
    private val browserMode: BrowserMode,
    private val autoCompleteSettings: AutoCompleteSettings,
    private val duckAiChatHistoryFeature: DuckAiChatHistoryFeature,
    private val dispatchers: DispatcherProvider,
    private val pixel: Pixel,
    private val duckChatPixels: DuckChatPixels,
    private val nativeInputStatePublisher: NativeInputStatePublisher,
    private val nativeInputStateProvider: NativeInputStateProvider,
    private val modelManager: DuckAiModelManager,
    private val duckAiChatStore: DuckAiChatStore,
    private val history: NavigationHistory,
    private val termsRepository: DuckAiTermsRepository,
    private val duckChatFeature: DuckChatFeature,
    private val inputOutcomeTracker: InputOutcomeTracker,
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
    chatStateStore: ChatStateStore,
    private val responseWaitWideEvent: DuckAiResponseWaitWideEvent,
    private val attentionTracker: DuckAiResponseAttentionTracker,
    private val newChatHintsUsage: NewChatHintsUsage,
    private val newChatHintsPixels: NewChatHintsPixels,
    private val newChatDetector: NewChatDetector,
    private val tabRepository: TabRepository,
) : ViewModel() {

    // The first prompt is the one that accepts the terms, so while they are pending the keyboard must not submit:
    // Ask is the only way to send it.
    val termsRequired: Flow<Boolean> = combine(
        duckChatFeature.nativeToSConsent().enabled(),
        termsRepository.observeTermsAccepted(browserMode),
    ) { enabled, accepted -> enabled && !accepted }.distinctUntilChanged()

    private val autoComplete: AutoComplete = autoCompleteFactory.create(
        AutoComplete.Config(showInstalledApps = false),
        browserMode,
    )

    // Captures the URL list returned from the most recent fetchChatTabSuggestions so that
    // fireChatUrlSuggestionPixel can credit the right suggestions when the user clicks one.
    @Volatile
    private var lastChatUrlSuggestions: List<AutoCompleteSuggestion> = emptyList()

    // Whether the most recent empty-query chat-history fetch returned any chats. Read synchronously
    // (via [hadRecentChats]) by the widget to decide whether to show the suggestions cover when the
    // Duck.ai tab is selected with empty input. Covering only when content will actually appear keeps
    // the morphing logo from being briefly covered then revealed (a flash) when there are no chats.
    // Stale until the first empty-query fetch completes, so the first such transition will not cover.
    @Volatile
    private var lastEmptyQueryHadChats: Boolean = false

    /** @see lastEmptyQueryHadChats */
    fun hadRecentChats(): Boolean = lastEmptyQueryHadChats

    private val _plugins = MutableStateFlow<List<NativeInputPlugin>>(emptyList())
    val plugins: StateFlow<List<NativeInputPlugin>> = _plugins.asStateFlow()

    private val _modelPickerEnabled = MutableStateFlow(true)
    val modelPickerEnabled: StateFlow<Boolean> = _modelPickerEnabled.asStateFlow()

    private val _isHistoryAvailable = MutableStateFlow(false)
    val isHistoryAvailable: StateFlow<Boolean> = _isHistoryAvailable.asStateFlow()

    private val currentChat = MutableStateFlow<DuckAiChat?>(null)
    private var currentChatJob: Job? = null
    private var newChatShownJob: Job? = null
    private val imageLaunchJob = ConflatedJob()

    // Kept in sync via bindCurrentUrlSource so submission pixels can read the tab's URL
    // synchronously — a suspend re-read at fire time would race the navigation the submission triggers.
    private var latestTabUrl: String? = null

    // The model subscription onboarding opened this tab's new chat on, so its first prompt is judged against it. Other picks
    // keep it as the starting point; it is cleared on send, and by the next pick once the tab's pick has been dropped.
    private var onboardingModelId: String? = null

    // Defensive buffer for the (rare) case where setActiveChatId fires before configure has set
    // activeTabId. Replayed inside configure / configureContextual when activeTabId becomes known.
    private var pendingChatId: String? = null
    private var hasPendingChatId = false
    private var pendingInteractionLock: InteractionLock? = null
    private var pendingModelPickerEnabled: Boolean? = null
    private var pendingDuckAiFireButtonHighlighted: Boolean? = null

    init {
        viewModelScope.launch {
            _plugins.value = nativeInputPlugins.getPlugins().toList()
        }
        viewModelScope.launch {
            _isHistoryAvailable.value = duckChatInternal.isChatHistoryAvailable()
        }
        viewModelScope.launch {
            // FE recovery "Switch Model": enter the model-change mode, but only when the event
            // targets this widget's tab. The event carries a tabId, so other tabs' VMs ignore it.
            duckChatInternal.showModelPickerEvents.collect { eventTabId ->
                if (eventTabId == activeTabId.value) {
                    nativeInputStatePublisher.update(eventTabId) { it.copy(modelChangeMode = true) }
                }
            }
        }
    }

    /**
     * Edit-screen requests for this widget's tab. Both the omnibar and the contextual sheet widget can
     * be configured with the same tabId, so the surface has to match too or both would launch.
     */
    val editPromptRequests: Flow<EditPromptRequest> = duckChatInternal.editPromptRequests
        .filter { it.tabId == activeTabId.value && it.contextual == isContextualSurface() }

    private fun isContextualSurface(): Boolean =
        widgetConfig.value.inputContext == NativeInputState.InputContext.DUCK_AI_CONTEXTUAL

    fun setModelPickerEnabled(enabled: Boolean) {
        _modelPickerEnabled.value = enabled
        val tabId = activeTabId.value
        if (tabId == null) {
            // configure hasn't run yet — buffer until activeTabId is known, replayed in configure.
            // The source is distinctUntilChanged, so a dropped value is never re-emitted (e.g. an
            // existing chat's initial `false` would be lost and the picker would stay enabled).
            pendingModelPickerEnabled = enabled
            return
        }
        nativeInputStatePublisher.update(tabId) { it.copy(modelPickerEnabled = enabled) }
    }

    fun setHasText(hasText: Boolean) {
        val tabId = activeTabId.value ?: return
        nativeInputStatePublisher.update(tabId) { it.copy(hasText = hasText) }
    }

    fun setAttachmentState(hasAttachments: Boolean, hasUploadAttachments: Boolean, limitExceeded: Boolean) {
        footerUploadAttachments.value = hasUploadAttachments
        val tabId = activeTabId.value ?: return
        nativeInputStatePublisher.update(tabId) { it.copy(hasAttachments = hasAttachments, attachmentLimitExceeded = limitExceeded) }
    }

    fun setVoiceSearchAvailable(available: Boolean) {
        val tabId = activeTabId.value ?: return
        nativeInputStatePublisher.update(tabId) { it.copy(voiceSearchAvailable = available) }
    }

    fun setVoiceChatAvailable(available: Boolean) {
        val tabId = activeTabId.value ?: return
        nativeInputStatePublisher.update(tabId) { it.copy(voiceChatAvailable = available) }
    }

    // currentChat can briefly hold the previous chat while a getChatById lookup is in flight.
    // Returns it only when it matches the active tab's published chatId.
    private fun validChat(): DuckAiChat? {
        val activeChatId = activeTabId.value?.let { nativeInputStateProvider.stateForTab(it).value.chatId }
        return currentChat.value?.takeIf { it.chatId == activeChatId }
    }

    fun getSelectedModelId(): String? {
        // Existing chat with its model still in the list: send the chat's stored model.
        val chat = validChat()
        if (chat != null && ReasoningResolver.forChat(chat, modelManager.modelState.value) != null) {
            return chat.model
        }
        // Existing chat whose model is no longer in the list: fall through to global so submission
        // carries (global model, global effort). New chat with picker off: nothing to send.
        if (chat == null && !_modelPickerEnabled.value) return null
        return newChatPick()?.selectedModelId ?: modelManager.getSelectedModelId()
    }

    fun getResolvedReasoningEffort(): String? {
        val chat = validChat() ?: return when (val pick = newChatPick()) {
            null -> modelManager.getResolvedReasoningEffort()
            else -> ReasoningResolver.effortFor(pick.selectedReasoningMode, pick.availableReasoningModes)?.rawValue
        }
        val resolution = ReasoningResolver.forChat(chat, modelManager.modelState.value)
            ?: return modelManager.getResolvedReasoningEffort()
        val mode = ReasoningResolver.resolveMode(persisted = resolution.mode, available = resolution.available)
        return ReasoningResolver.effortFor(mode, resolution.available)?.rawValue
    }

    /** The selection for this tab's new chat when the user picked one for it; null leaves the global selection. */
    private fun newChatPick(): ModelState? = currentInputState()
        ?.takeIf { it.chatId == null && (it.newChatModelId != null || it.newChatReasoningMode != null) }
        ?.let { modelManager.modelState.value.forTab(it) }

    fun pickNewChatModel(modelId: String) {
        imageLaunchJob.cancel()
        val tabId = activeTabId.value ?: return
        // No pick means the onboarding one was dropped (a chat entered, a handoff, the sheet), so it no longer counts.
        if (nativeInputStateProvider.stateForTab(tabId).value.newChatModelId == null) onboardingModelId = null
        nativeInputStatePublisher.update(tabId) { it.copy(newChatModelId = modelId) }
    }

    fun pickNewChatReasoningMode(mode: ReasoningMode) {
        val tabId = activeTabId.value ?: return
        nativeInputStatePublisher.update(tabId) { it.copy(newChatReasoningMode = mode.rawValue) }
    }

    fun getSelectedTool(): String? {
        val tabId = activeTabId.value ?: return null
        return nativeInputStateProvider.stateForTab(tabId).value.selectedTool
    }

    private fun currentInputState(): NativeInputState? =
        activeTabId.value?.let { nativeInputStateProvider.stateForTab(it).value }

    private fun resolvedTogglePositionIfVisible(state: NativeInputState? = currentInputState()): NativeInputState.ToggleSelection? =
        if (state?.toggleVisible == true) duckChatInternal.resolvedTogglePosition() else null

    /** The pixel surface for the active tab, derived from its published input context. */
    private fun currentSurface(state: NativeInputState? = currentInputState()): DuckChatPixelSurface {
        val inputContext = state?.inputContext ?: NativeInputState.InputContext.BROWSER
        return DuckChatPixelSurface.from(inputContext)
    }

    fun fireOmnibarQuerySubmitted(query: String) {
        duckChatPixels.fireOmnibarQuerySubmitted(query, resolvedTogglePositionIfVisible(currentInputState()))
    }

    /**
     * Fires the unified prompt-submitted pixel plus, when a tool is selected, the matching per-tool
     * submitted pixel. Called exactly once per Duck.ai (AI-chat) submission by the widget. Attachment
     * presence is passed in because the attachment lists live in the widget's AttachmentView, not here.
     * [isContextualEntry] is whether the contextual sheet is still on its entry input, where every prompt
     * starts a new chat.
     */
    fun fireSubmissionPixels(
        hasText: Boolean,
        hasImageAttachment: Boolean,
        hasFileAttachment: Boolean,
        addressBarEntryPoint: DuckChatEntryPoint,
        submitMethod: InputSubmitMethod,
        isContextualEntry: Boolean,
    ) {
        val rawTool = getSelectedTool()
        val tool = rawTool?.let { Tool.from(it) }
        val selectedToolParam = when (tool) {
            Tool.IMAGE_GENERATION -> "image_generation"
            Tool.WEB_SEARCH -> "web_search"
            null -> "none"
        }
        val inputState = currentInputState()
        val surface = currentSurface(inputState)
        val modelId = getSelectedModelId()
        val reasoningEffort = getResolvedReasoningEffort()
        val modelSource = modelSourceFor(
            isResetEnabled = duckChatFeature.resetModelForNewChats().isEnabled(),
            global = modelManager.modelState.value,
            onboardingModelId = onboardingModelId?.takeIf { inputState != null && inputState.chatId == null && inputState.newChatModelId != null },
            sentModelId = modelId,
            sentReasoningEffort = reasoningEffort,
        )
        // Decided before the unified pixel fires, so both pixels of a New Chat's first prompt carry the same source.
        val isFirstPromptSent = activeTabId.value?.let { tabId ->
            newChatHintsPixels.onPromptSubmitted(
                tabId = tabId,
                isNewChat = isNewDuckAiChat(tabId),
                hasImageAttachment = hasImageAttachment,
                hasFileAttachment = hasFileAttachment,
                selectedTool = selectedToolParam,
                modelSource = modelSource,
            )
        } == true
        val isNewChatFirstPrompt = if (isContextualSurface()) isContextualEntry else isFirstPromptSent
        duckChatPixels.firePromptSubmitted(
            selectedTool = selectedToolParam,
            modelId = modelId,
            reasoningEffort = reasoningEffort,
            hasImageAttachment = hasImageAttachment,
            hasFileAttachment = hasFileAttachment,
            hasText = hasText,
            surface = surface,
            defaultMode = resolvedTogglePositionIfVisible(inputState),
            tabId = activeTabId.value,
            pageType = resolvePageType(surface, latestTabUrl),
            addressBarEntryPoint = addressBarEntryPoint,
            modelSource = modelSource?.takeIf { isNewChatFirstPrompt },
            browserMode = browserMode,
        )
        when (tool) {
            Tool.IMAGE_GENERATION -> duckChatPixels.fireImageGenerationSubmitted(surface)
            Tool.WEB_SEARCH -> duckChatPixels.fireWebSearchSubmitted(surface)
            null -> {}
        }
        inputOutcomeTracker.promptSubmitted(submitMethod)
        activeDuckAiTabId(surface)?.let {
            responseWaitWideEvent.onNativePromptSubmitted(it, browserMode, reasoningEffort, rawTool)
            attentionTracker.onNativePromptSubmitted(it, browserMode)
        }
    }

    fun fireSentPromptInChat() = duckChatPixels.fireSentPromptInChat(currentSurface(), browserMode)

    fun fireVoiceTapped() {
        duckChatPixels.fireVoiceTapped(currentSurface())
        inputOutcomeTracker.voiceStarted()
    }

    fun fireVoiceSearchTapped() = duckChatPixels.fireVoiceSearchTapped(currentSurface())

    fun fireStopGenerationTapped() {
        val surface = currentSurface()
        duckChatPixels.fireStopGenerationTapped(surface)
        activeDuckAiTabId(surface)?.let {
            responseWaitWideEvent.onStopTapped(it)
            attentionTracker.onStopTapped(it)
        }
    }

    // The edit screen's synthetic key never matches a tab, so a flow started under it could only expire unwatched.
    private fun activeDuckAiTabId(surface: DuckChatPixelSurface): String? =
        activeTabId.value?.takeIf { surface == DuckChatPixelSurface.DUCK_AI && it.isNotEmpty() && !it.startsWith(EDIT_STATE_KEY_PREFIX) }

    fun fireClearPressed(isSearchMode: Boolean) = duckChatPixels.fireOmnibarClearButtonPressed(isSearchMode)
    fun fireKeyboardGoPressed(isSearchMode: Boolean) = duckChatPixels.fireOmnibarKeyboardGoPressed(isSearchMode)
    fun fireFloatingSubmitPressed(isSearchMode: Boolean) = duckChatPixels.fireOmnibarFloatingSubmitPressed(isSearchMode)
    fun fireFloatingReturnPressed() = duckChatPixels.fireOmnibarFloatingReturnPressed()
    fun fireModeSwitched(directionToSearch: Boolean, hadText: Boolean) = duckChatPixels.fireOmnibarModeSwitched(directionToSearch, hadText)

    private data class WidgetConfig(
        val inputContext: NativeInputState.InputContext = NativeInputState.InputContext.BROWSER,
        val inputPosition: NativeInputState.InputPosition = NativeInputState.InputPosition.TOP,
        // null = follow the context-derived default; non-null = user (or widget) has set it explicitly
        // via setToggleSelection. Reset to null on every configure(), then driven by the widget's
        // TabLayout listener.
        val toggleSelection: NativeInputState.ToggleSelection? = null,
    )

    private val widgetConfig = MutableStateFlow(WidgetConfig())

    private val activeTabId = MutableStateFlow<String?>(null)
    private val footerInputFocused = MutableStateFlow(false)
    private val footerPromptSubmissions = MutableStateFlow(0)
    private val footerUploadAttachments = MutableStateFlow(false)

    val footerContext: StateFlow<NativeInputFooterContext> = combine(
        widgetConfig,
        activeTabId,
        footerInputFocused,
        footerPromptSubmissions,
        footerUploadAttachments,
    ) { config, tabId, inputFocused, promptSubmissions, hasUploadAttachments ->
        val selection = config.toggleSelection ?: NativeInputState.defaultToggleFor(config.inputContext)
        NativeInputFooterContext(
            isDuckAiSelected = selection == NativeInputState.ToggleSelection.DUCK_AI,
            isEditing = tabId?.startsWith(EDIT_STATE_KEY_PREFIX) == true,
            browserMode = browserMode,
            isInputFocused = inputFocused,
            inputContext = config.inputContext,
            promptSubmissions = promptSubmissions,
            hasUploadAttachments = hasUploadAttachments,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = NativeInputFooterContext(
            isDuckAiSelected = false,
            isEditing = false,
            browserMode = browserMode,
            isInputFocused = false,
            inputContext = NativeInputState.InputContext.BROWSER,
        ),
    )

    fun setFooterInputFocused(focused: Boolean) {
        footerInputFocused.value = focused
    }

    private data class InputSessionState(
        val active: Boolean,
        val surface: DuckChatPixelSurface,
        val tosDisclaimerShown: Boolean,
    )

    // A Duck.ai input session is the input focused with Duck.ai selected, outside the edit surface. That is when
    // the ToS footer can show, so the disclaimer was shown exactly when the terms were pending during the session.
    private var observedInputSession: InputSessionState? = null
    private var inputWindowVisible = true

    init {
        viewModelScope.launch {
            combine(footerContext, termsRequired) { context, termsRequired ->
                val active = context.isDuckAiSelected && context.isInputFocused && !context.isEditing
                InputSessionState(active, DuckChatPixelSurface.from(context.inputContext), tosDisclaimerShown = active && termsRequired)
            }
                .distinctUntilChanged()
                .collect { state ->
                    val previous = observedInputSession
                    observedInputSession = state
                    if (!inputWindowVisible) return@collect
                    if (state.active) {
                        if (previous?.active != true) inputOutcomeTracker.sessionStarted(state.surface)
                        if (state.tosDisclaimerShown) inputOutcomeTracker.tosDisclaimerDisplayed()
                    } else if (previous?.active == true) {
                        inputOutcomeTracker.sessionEnded()
                    }
                }
        }
    }

    /** The app went to the background or the surface was dismissed: whatever the user was going to send, they have not. */
    fun onInputWindowHidden() {
        inputWindowVisible = false
        inputOutcomeTracker.sessionEnded()
    }

    fun onInputWindowShown() {
        inputWindowVisible = true
        observedInputSession?.takeIf { it.active }?.let {
            inputOutcomeTracker.sessionStarted(it.surface)
            if (it.tosDisclaimerShown) inputOutcomeTracker.tosDisclaimerDisplayed()
        }
    }

    fun selectModelById(modelId: String) {
        imageLaunchJob.cancel()
        if (!hasActiveChat() && duckChatFeature.resetModelForNewChats().isEnabled()) {
            pickNewChatModel(modelId)
            return
        }
        val model = modelManager.modelState.value.models.firstOrNull { it.id == modelId } ?: return
        viewModelScope.launch { modelManager.selectModel(model) }
    }

    fun hasActiveChat(): Boolean = currentInputState()?.chatId != null

    private val baseState: Flow<NativeInputState> = combine(
        duckAiFeatureState.showSettings,
        duckChatInternal.observeEnableDuckChatUserSetting(),
        duckChatInternal.observeInputScreenUserSettingEnabled(),
        widgetConfig,
        activeTabId.filterNotNull(),
    ) { isFeatureEnabled, isUserEnabled, isInputScreenUserSettingEnabled, config, _ ->
        NativeInputState(
            inputMode = getInputMode(isFeatureEnabled && isUserEnabled, isInputScreenUserSettingEnabled),
            inputContext = config.inputContext,
            inputPosition = config.inputPosition,
            toggleSelection = config.toggleSelection ?: NativeInputState.defaultToggleFor(config.inputContext),
        )
    }

    // chatId lives in the per-tab provider state (written by applyChatId), not in baseState. Fold it
    // back in here so widget UI that depends on it (e.g. the chat input hint) sees the real value
    // rather than the baseState default of null. flatMapLatest re-targets on tab switch.
    @OptIn(ExperimentalCoroutinesApi::class)
    private val activeChatId: Flow<String?> = activeTabId.filterNotNull()
        .flatMapLatest { tabId -> nativeInputStateProvider.stateForTab(tabId) }
        .map { it.chatId }
        .distinctUntilChanged()

    @OptIn(ExperimentalCoroutinesApi::class)
    val submitEnabled: Flow<Boolean> = activeTabId.filterNotNull()
        .flatMapLatest { tabId -> nativeInputStateProvider.stateForTab(tabId) }
        .map { it.submitEnabled }
        .distinctUntilChanged()

    // interactionLock / duckAiFireButtonHighlighted live in the per-tab provider state (written by
    // setInteractionLock / setDuckAiFireButtonHighlighted), not in baseState. Fold them back into `state` here
    // — same as chatId above — so the widget's applyState sees the published values rather than the defaults.
    @OptIn(ExperimentalCoroutinesApi::class)
    private val interactionLock: Flow<InteractionLock> = activeTabId.filterNotNull()
        .flatMapLatest { tabId -> nativeInputStateProvider.stateForTab(tabId) }
        .map { it.interactionLock }
        .distinctUntilChanged()

    @OptIn(ExperimentalCoroutinesApi::class)
    private val duckAiFireButtonHighlighted: Flow<Boolean> = activeTabId.filterNotNull()
        .flatMapLatest { tabId -> nativeInputStateProvider.stateForTab(tabId) }
        .map { it.duckAiFireButtonHighlighted }
        .distinctUntilChanged()

    @OptIn(ExperimentalCoroutinesApi::class)
    val chatState: Flow<ChatState> = activeTabId.filterNotNull()
        // Read the context when the tab id arrives: combining it as a flow can lag a frame on Main.immediate, which briefly
        // subscribes the contextual sheet to the tab's key. configureContextual sets the context before the tab id.
        .map { tabId -> if (isContextualSurface()) ChatStateStore.contextualKey(tabId) else tabId }
        .distinctUntilChanged()
        .flatMapLatest { key -> chatStateStore.stateFor(key) }

    val state: SharedFlow<NativeInputState> = combine(
        baseState,
        chatState,
        activeChatId,
        interactionLock,
        duckAiFireButtonHighlighted,
    ) { state, chatState, chatId, lock, fireHighlighted ->
        state.copy(
            isChatStreaming = chatState == ChatState.STREAMING || chatState == ChatState.LOADING,
            chatId = chatId,
            interactionLock = lock,
            duckAiFireButtonHighlighted = fireHighlighted,
        )
    }.shareIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        replay = 1,
    )

    init {
        // Publish only the widget-owned fields via update, leaving plugin-owned contributions (added
        // later by typed host methods) untouched across widget emissions. This keeps the widget VM
        // the single writer for its fields without clobbering anything the publisher.update path
        // wrote on behalf of a plugin.
        //
        // Pair each state with the active tabId via combine so the publish target is captured at
        // emission time rather than read separately from activeTabId.value (which could shift
        // between emission and read on a fast tab switch).
        viewModelScope.launch {
            combine(state, activeTabId.filterNotNull()) { snapshot, tabId -> tabId to snapshot }
                .collect { (tabId, snapshot) ->
                    nativeInputStatePublisher.update(tabId) { current ->
                        current.copy(
                            inputMode = snapshot.inputMode,
                            inputContext = snapshot.inputContext,
                            inputPosition = snapshot.inputPosition,
                            toggleSelection = snapshot.toggleSelection,
                            isChatStreaming = snapshot.isChatStreaming,
                        )
                    }
                }
        }
    }

    val isPaidTier: Flow<Boolean> = subscriptions.getEntitlementStatus()
        .map { entitlements -> entitlements.any { it == Product.DuckAiPlus } }

    val isSubscriptionEligible: Flow<Boolean> = modelManager.modelState
        .map { it.isSubscriptionEligible }
        .distinctUntilChanged()

    val chatSuggestionsUserEnabled: Flow<Boolean> = duckChatInternal.observeChatSuggestionsUserSettingEnabled()

    fun resolvedTogglePosition(): NativeInputState.ToggleSelection? = resolvedTogglePositionIfVisible()

    suspend fun saveLastUsedTogglePosition(position: String) {
        duckChatInternal.saveLastUsedTogglePosition(position)
    }

    fun openNewChat() {
        duckChatInternal.openNewDuckChatSession(DuckChatEntryPoint.ADDRESS_BAR_EDITING_STATE)
    }

    fun setDuckAiMode(isDuckAiMode: Boolean) {
        val context = if (isDuckAiMode) NativeInputState.InputContext.DUCK_AI else NativeInputState.InputContext.BROWSER
        widgetConfig.update { it.copy(inputContext = context) }
    }

    fun setWidgetPosition(isBottom: Boolean) {
        val position = if (isBottom) NativeInputState.InputPosition.BOTTOM else NativeInputState.InputPosition.TOP
        widgetConfig.update { it.copy(inputPosition = position) }
    }

    fun setToggleSelection(selection: NativeInputState.ToggleSelection) {
        widgetConfig.update { it.copy(toggleSelection = selection) }
    }

    fun setSelectedTool(tool: String?) {
        imageLaunchJob.cancel()
        val tabId = activeTabId.value ?: return
        nativeInputStatePublisher.update(tabId) { it.copy(selectedTool = tool) }
    }

    fun setInteractionLock(lock: InteractionLock) {
        val tabId = activeTabId.value
        if (tabId == null) {
            // configure hasn't run yet — buffer until activeTabId is known, replayed in configure.
            pendingInteractionLock = lock
            return
        }
        nativeInputStatePublisher.update(tabId) { it.copy(interactionLock = lock) }
    }

    fun setDuckAiFireButtonHighlighted(highlighted: Boolean) {
        val tabId = activeTabId.value
        if (tabId == null) {
            pendingDuckAiFireButtonHighlighted = highlighted
            return
        }
        nativeInputStatePublisher.update(tabId) { it.copy(duckAiFireButtonHighlighted = highlighted) }
    }

    /**
     * Called when a prompt is submitted
     * */
    fun onPromptSubmitted() {
        footerPromptSubmissions.value += 1
        val tabId = activeTabId.value
        if (tabId != null) newChatHintsUsage.onPromptSubmitted(tabId, isNewChat = isNewDuckAiChat(tabId))
        // A prompt submitted while still in the recovery window means the user sent a prompt after
        // recovering the chat's model — report it before the window is cleared below.
        if (tabId != null && nativeInputStateProvider.stateForTab(tabId).value.modelChangeMode) {
            duckChatPixels.fireSubmitChangeModelPromptSent(currentSurface())
        }
        // Ends the FE recovery model-change window for the active tab.
        endModelChangeMode()
        onboardingModelId = null
    }

    // Read from this widget's own config so the contextual sheet, which shares the browser tab's id, never passes as the full-screen chat.
    private fun isNewDuckAiChat(tabId: String): Boolean =
        widgetConfig.value.inputContext == NativeInputState.InputContext.DUCK_AI &&
            nativeInputStateProvider.stateForTab(tabId).value.chatId == null

    /**
     * Called when the recovery model picker is dismissed without picking a model.
     */
    fun exitModelChangeMode() {
        endModelChangeMode()
    }

    private fun endModelChangeMode() {
        val tabId = activeTabId.value ?: return
        nativeInputStatePublisher.update(tabId) { it.copy(modelChangeMode = false) }
    }

    fun setActiveChatId(chatId: String?) {
        val tabId = activeTabId.value
        if (tabId == null) {
            // configure hasn't run yet — buffer until activeTabId is known, replayed in configure.
            pendingChatId = chatId
            hasPendingChatId = true
            return
        }
        applyChatId(tabId, chatId)
    }

    private fun applyChatId(tabId: String, chatId: String?) {
        nativeInputStatePublisher.update(tabId) { current ->
            // Reset submitEnabled to true if we changed chats.
            // Always end the model-change window since it's per-visit.
            val submitEnabled = if (current.chatId != chatId) true else current.submitEnabled
            // Cleared on entering a chat rather than on send: clearing on send reads to the usage footers as a manual model switch.
            val entered = current.copy(chatId = chatId, submitEnabled = submitEnabled, modelChangeMode = false)
            if (chatId != null) entered.withoutNewChatPick() else entered
        }
        currentChatJob?.cancel()
        currentChat.value = null
        currentChatJob = viewModelScope.launch {
            modelManager.setChatScopedReasoningMode(null)
            if (chatId != null) currentChat.value = duckAiChatStore.getChatById(chatId)
        }
    }

    fun configure(tabId: String, isDuckAiMode: Boolean, isBottom: Boolean, launch: DuckChatLaunch = DuckChatLaunch.Open()) {
        imageLaunchJob.cancel()
        activeTabId.value = tabId
        val context = if (isDuckAiMode) NativeInputState.InputContext.DUCK_AI else NativeInputState.InputContext.BROWSER
        val position = if (isBottom) NativeInputState.InputPosition.BOTTOM else NativeInputState.InputPosition.TOP
        widgetConfig.value = WidgetConfig(inputContext = context, inputPosition = position)
        replayPendingState(tabId)
        newChatShownJob?.cancel()
        // A browser tab that opens Duck.ai is configured again in Duck.ai mode, so tracking only Duck.ai misses nothing.
        newChatShownJob = if (isDuckAiMode) {
            viewModelScope.launch {
                newChatHintsPixels.track(
                    tabId = tabId,
                    isTabSelected = tabRepository.flowSelectedTab.map { it?.tabId == tabId },
                    newChatStates = newChatDetector.observe(tabId),
                )
            }
        } else {
            null
        }
        val overrideModelId = (launch as? DuckChatLaunch.Open)?.overrideModelId
        if (isDuckAiMode && overrideModelId != null) {
            pickNewChatModel(overrideModelId)
            onboardingModelId = overrideModelId
        }
        // Not recorded as the onboarding model, which would report this chat's `model_source` as onboarding.
        if (isDuckAiMode && launch is DuckChatLaunch.Attachments) launch.overrideModelId?.let(::pickNewChatModel)
        // The selected model can change after a launch (a widget tap) was built, so the tool is only preselected
        // once an image-capable model is selected; otherwise the options clear it again. When new chats start on
        // the default model, the global selection stays put and the tab picks the image-capable model instead.
        if (isDuckAiMode && launch is DuckChatLaunch.ImageGeneration) {
            imageLaunchJob += viewModelScope.launch {
                val imageCapable = modelManager.ensureImageCapableModelSelected() &&
                    (!duckChatFeature.resetModelForNewChats().isEnabled() || pickImageCapableModel(tabId))
                if (imageCapable) {
                    nativeInputStatePublisher.update(tabId) { it.copy(selectedTool = Tool.IMAGE_GENERATION.rawValue) }
                }
            }
        }
    }

    private fun pickImageCapableModel(tabId: String): Boolean {
        val modelState = modelManager.modelState.value
        val newChat = modelState.forTab(nativeInputStateProvider.stateForTab(tabId).value)
        if (newChat.models.firstOrNull { it.id == newChat.selectedModelId }?.supportsTool(Tool.IMAGE_GENERATION) == true) return true
        val capable = modelState.models.firstOrNull { it.isAccessible && it.supportsTool(Tool.IMAGE_GENERATION) } ?: return false
        nativeInputStatePublisher.update(tabId) { it.copy(newChatModelId = capable.id) }
        return true
    }

    fun supportsImageUpload(): Boolean = modelManager.modelState.value.supportsImageUpload(duckChatInternal.isImageUploadEnabled())

    private fun replayPendingState(tabId: String) {
        if (hasPendingChatId) {
            val pending = pendingChatId
            pendingChatId = null
            hasPendingChatId = false
            applyChatId(tabId, pending)
        }
        pendingInteractionLock?.let { lock ->
            pendingInteractionLock = null
            nativeInputStatePublisher.update(tabId) { it.copy(interactionLock = lock) }
        }
        pendingModelPickerEnabled?.let { enabled ->
            pendingModelPickerEnabled = null
            nativeInputStatePublisher.update(tabId) { it.copy(modelPickerEnabled = enabled) }
        }
        pendingDuckAiFireButtonHighlighted?.let { highlighted ->
            pendingDuckAiFireButtonHighlighted = null
            nativeInputStatePublisher.update(tabId) { it.copy(duckAiFireButtonHighlighted = highlighted) }
        }
    }

    fun setActiveTabUrl(url: String?) {
        latestTabUrl = url
    }

    /** What the user is looking at. See [DuckChatPixelParameters.PROMPT_PAGE_TYPE]. */
    private fun resolvePageType(surface: DuckChatPixelSurface, currentUrl: String?): DuckChatPixelPageType = when (surface) {
        DuckChatPixelSurface.DUCK_AI -> DuckChatPixelPageType.DUCK_AI
        DuckChatPixelSurface.CONTEXTUAL_CHAT -> DuckChatPixelPageType.CONTEXTUAL
        DuckChatPixelSurface.ADDRESS_BAR -> when {
            currentUrl.isNullOrBlank() -> DuckChatPixelPageType.NTP
            duckChatInternal.isDuckChatUrl(currentUrl.toUri()) -> DuckChatPixelPageType.DUCK_AI
            duckDuckGoUrlDetector.isDuckDuckGoQueryUrl(currentUrl) -> DuckChatPixelPageType.SERP
            else -> DuckChatPixelPageType.WEBSITE
        }
    }

    fun storePendingPrompt(
        query: String,
        modelId: String?,
        reasoningEffort: String?,
        selectedTool: String? = null,
        images: List<PendingNativeImage> = emptyList(),
        files: List<PendingNativeFile> = emptyList(),
        pastedTexts: List<String> = emptyList(),
        carriesTermsConsent: Boolean = true,
    ) {
        pendingNativePromptStore.store(query, modelId, reasoningEffort, selectedTool, images, files, pastedTexts, carriesTermsConsent)
        // The handed-off chat can open in another tab, so this tab never enters a chat to clear its pick.
        activeTabId.value?.let { tabId -> nativeInputStatePublisher.update(tabId) { it.withoutNewChatPick() } }
    }

    private fun NativeInputState.withoutNewChatPick() = copy(newChatModelId = null, newChatReasoningMode = null)

    fun configureContextual(tabId: String) {
        imageLaunchJob.cancel()
        widgetConfig.update {
            it.copy(
                inputContext = NativeInputState.InputContext.DUCK_AI_CONTEXTUAL,
                toggleSelection = NativeInputState.ToggleSelection.DUCK_AI,
            )
        }
        activeTabId.value = tabId
        replayPendingState(tabId)
    }

    /**
     * The edit screen hosts a second widget for a tab that already has one. Publishing under a
     * synthetic key keeps it from overwriting the real tab's state, which nothing would repair:
     * `state` only re-publishes when a value changes.
     */
    fun configureForEdit(sessionId: String) {
        imageLaunchJob.cancel()
        activeTabId.value = editStateKey(sessionId)
        widgetConfig.value = WidgetConfig(
            inputContext = NativeInputState.InputContext.DUCK_AI,
            inputPosition = NativeInputState.InputPosition.TOP,
            toggleSelection = NativeInputState.ToggleSelection.DUCK_AI,
        )
    }

    fun cancelChatSuggestions() {
        chatSuggestionsReader.tearDown()
        lastChatUrlSuggestions = emptyList()
    }

    suspend fun fetchChatTabSuggestions(
        query: String,
        chatSuggestionsEnabled: Boolean,
    ): ChatTabSuggestions = coroutineScope {
        val chatHistoryDeferred = async {
            if (chatSuggestionsEnabled) {
                runCatching { chatSuggestionsReader.fetchSuggestions(query) }.getOrDefault(emptyList())
            } else {
                emptyList()
            }
        }
        val urlSuggestionsDeferred = async(dispatchers.io()) {
            if (autoCompleteSettings.autoCompleteSuggestionsEnabled && query.isNotEmpty()) {
                runCatching {
                    val raw = autoComplete.autoComplete(query).firstOrNull()
                        ?: return@runCatching AutoCompleteResult(query, emptyList())
                    raw.copy(
                        suggestions = raw.suggestions.filter {
                            it is AutoCompleteBookmarkSuggestion ||
                                it is AutoCompleteSwitchToTabSuggestion ||
                                it is AutoCompleteHistorySuggestion ||
                                (it is AutoCompleteSearchSuggestion && it.isUrl)
                        }.take(duckAiChatHistoryFeature.maxUrlSuggestions()),
                    )
                }.getOrDefault(AutoCompleteResult(query, emptyList()))
            } else {
                AutoCompleteResult(query, emptyList())
            }
        }
        val chatHistory = chatHistoryDeferred.await()
        if (query.isEmpty()) {
            // Remember whether an empty query yields chats so the cover decision can predict it next time.
            lastEmptyQueryHadChats = chatHistory.isNotEmpty()
        }
        val result = ChatTabSuggestions(
            chatHistory = chatHistory,
            urlSuggestions = urlSuggestionsDeferred.await(),
        )
        lastChatUrlSuggestions = result.urlSuggestions.suggestions
        result
    }

    fun onDeleteChatUrlSuggestion(
        suggestion: AutoCompleteSuggestion,
        onDeleted: () -> Unit = {},
    ) {
        appCoroutineScope.launch(dispatchers.io()) {
            when (suggestion) {
                is AutoCompleteHistorySuggestion -> {
                    history.removeHistoryEntryByUrl(suggestion.url)
                    withContext(dispatchers.main()) { onDeleted() }
                }

                is AutoCompleteHistorySearchSuggestion -> {
                    history.removeHistoryEntryByQuery(suggestion.phrase)
                    withContext(dispatchers.main()) { onDeleted() }
                }

                else -> {}
            }
        }
    }

    fun fireChatUrlSuggestionPixel(suggestion: AutoCompleteSuggestion) {
        val suggestionsShown = lastChatUrlSuggestions
        // Use appCoroutineScope so the pixel fire survives the widget detach
        appCoroutineScope.launch(dispatchers.io()) {
            autoComplete.fireAutocompletePixel(suggestionsShown, suggestion, experimentalInputScreen = true, duckAiSurface = true)
        }
    }

    fun fireChatHistorySelectedPixel(pinned: Boolean) {
        if (pinned) {
            pixel.fire(DuckChatPixelName.DUCK_CHAT_RECENT_CHAT_SELECTED_PINNED_COUNT)
            pixel.fire(DuckChatPixelName.DUCK_CHAT_RECENT_CHAT_SELECTED_PINNED_DAILY, type = Daily())
        } else {
            pixel.fire(DuckChatPixelName.DUCK_CHAT_RECENT_CHAT_SELECTED_COUNT)
            pixel.fire(DuckChatPixelName.DUCK_CHAT_RECENT_CHAT_SELECTED_DAILY, type = Daily())
        }
        // The autocomplete-family pixel sits alongside the RECENT_CHAT_SELECTED metrics above: those
        // measure recent-chat re-entry, this one credits the Duck.ai-tab autocomplete surface.
        duckChatPixels.fireDuckAiChatHistorySuggestionClicked()
    }

    fun fireDuckAiSearchForQuerySubmittedPixel() {
        duckChatPixels.fireDuckAiSearchDuckDuckGoSuggestionClicked()
    }

    fun fireRecentChatDeleteButtonTappedPixel() {
        duckChatPixels.fireRecentChatDeleteButtonTapped()
    }

    fun fireRecentChatDeleteConfirmedPixel() {
        duckChatPixels.fireRecentChatDeleteConfirmed()
    }

    fun fireRecentChatDeleteCancelledPixel() {
        duckChatPixels.fireRecentChatDeleteCancelled()
    }

    fun buildChatSuggestionUrl(suggestion: ChatSuggestion): String =
        duckChatInternal.buildChatUrl(suggestion.chatId)

    private fun getInputMode(
        isEnabled: Boolean,
        isInputScreenUserSettingEnabled: Boolean,
    ): NativeInputState.InputMode =
        if (isEnabled && isInputScreenUserSettingEnabled) {
            NativeInputState.InputMode.SEARCH_AND_DUCK_AI
        } else {
            NativeInputState.InputMode.SEARCH_ONLY
        }

    companion object {
        private const val EDIT_STATE_KEY_PREFIX = "edit:"
        fun editStateKey(sessionId: String): String = "$EDIT_STATE_KEY_PREFIX$sessionId"
    }
}
