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

import android.content.Context
import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.duckduckgo.app.browser.DuckDuckGoUrlDetector
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Daily
import com.duckduckgo.app.tabs.DuckChatLaunch
import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.browser.api.autocomplete.AutoComplete
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteResult
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteSuggestion.AutoCompleteHistoryRelatedSuggestion.AutoCompleteHistorySearchSuggestion
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteSuggestion.AutoCompleteHistoryRelatedSuggestion.AutoCompleteHistorySuggestion
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteSuggestion.AutoCompleteSearchSuggestion
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteSuggestion.AutoCompleteUrlSuggestion.AutoCompleteBookmarkSuggestion
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteSuggestion.AutoCompleteUrlSuggestion.AutoCompleteSwitchToTabSuggestion
import com.duckduckgo.browser.api.autocomplete.AutoCompleteFactory
import com.duckduckgo.browser.api.autocomplete.AutoCompleteSettings
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.browsermode.api.BrowserModeDataProvider
import com.duckduckgo.browsermode.api.BrowserModeStateHolder
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.utils.plugins.ActivePluginPoint
import com.duckduckgo.duckchat.api.DuckAiFeatureState
import com.duckduckgo.duckchat.api.DuckChatEntryPoint
import com.duckduckgo.duckchat.api.nativeinput.NativeInputState
import com.duckduckgo.duckchat.api.nativeinput.NativeInputStateProvider
import com.duckduckgo.duckchat.api.nativeinput.NativeInputStatePublisher
import com.duckduckgo.duckchat.impl.ChatState
import com.duckduckgo.duckchat.impl.DuckChatInternal
import com.duckduckgo.duckchat.impl.EditPromptRequest
import com.duckduckgo.duckchat.impl.feature.DuckAiChatHistoryFeature
import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import com.duckduckgo.duckchat.impl.helper.PendingNativePromptStore
import com.duckduckgo.duckchat.impl.models.AIChatModel
import com.duckduckgo.duckchat.impl.models.AvailableReasoningMode
import com.duckduckgo.duckchat.impl.models.DuckAiModelManager
import com.duckduckgo.duckchat.impl.models.ModelSource
import com.duckduckgo.duckchat.impl.models.ModelState
import com.duckduckgo.duckchat.impl.models.ReasoningEffort
import com.duckduckgo.duckchat.impl.models.ReasoningEffortAccess
import com.duckduckgo.duckchat.impl.models.ReasoningMode
import com.duckduckgo.duckchat.impl.models.Tool
import com.duckduckgo.duckchat.impl.nativeinput.ChatStateStore
import com.duckduckgo.duckchat.impl.nativeinput.NativeInputHost
import com.duckduckgo.duckchat.impl.nativeinput.NativeInputPlugin
import com.duckduckgo.duckchat.impl.nativeinput.NewChatDetector
import com.duckduckgo.duckchat.impl.nativeinput.NewChatHintsPixels
import com.duckduckgo.duckchat.impl.nativeinput.NewChatHintsUsage
import com.duckduckgo.duckchat.impl.nativeinput.RealNativeInputStateStore
import com.duckduckgo.duckchat.impl.pendingresponse.DuckAiPendingResponseTracker
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelPageType
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelSurface
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixels
import com.duckduckgo.duckchat.impl.pixel.InputOutcomeTracker
import com.duckduckgo.duckchat.impl.pixel.InputSubmitMethod
import com.duckduckgo.duckchat.impl.terms.DuckAiTermsRepository
import com.duckduckgo.duckchat.impl.ui.nativeinput.suggestions.ChatSuggestion
import com.duckduckgo.duckchat.impl.ui.nativeinput.suggestions.reader.ChatSuggestionsReader
import com.duckduckgo.duckchat.impl.ui.nativeinput.textselection.RealTextSelectionRepository
import com.duckduckgo.duckchat.impl.wideevents.DuckAiResponseWaitWideEvent
import com.duckduckgo.duckchat.store.impl.DuckAiChat
import com.duckduckgo.duckchat.store.impl.DuckAiChatStore
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.history.api.NavigationHistory
import com.duckduckgo.subscriptions.api.Product
import com.duckduckgo.subscriptions.api.Subscriptions
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.clearInvocations
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.eq
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.isNull
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.stub
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import java.time.LocalDateTime
import kotlin.coroutines.CoroutineContext

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class NativeInputModeWidgetViewModelTest {

    @get:Rule
    @Suppress("unused")
    val coroutineRule = CoroutineTestRule()

    private val duckChatInternal: DuckChatInternal = mock()
    private val duckDuckGoUrlDetector: DuckDuckGoUrlDetector = mock()
    private val duckAiFeatureState: DuckAiFeatureState = mock()
    private val subscriptions: Subscriptions = mock()
    private val pendingNativePromptStore: PendingNativePromptStore = mock()
    private val chatSuggestionsReader: ChatSuggestionsReader = mock()
    private val autoCompleteFactory: AutoCompleteFactory = mock()
    private val autoComplete: AutoComplete = mock()
    private val autoCompleteSettings: AutoCompleteSettings = mock()
    private val duckAiChatHistoryFeature: DuckAiChatHistoryFeature = mock()
    private val pixel: Pixel = mock()
    private val duckChatPixels: DuckChatPixels = mock()
    private val modelManager: DuckAiModelManager = mock()
    private val duckAiChatStore: DuckAiChatStore = mock()
    private val history: NavigationHistory = mock()
    private val termsRepository: DuckAiTermsRepository = mock()
    private val inputOutcomeTracker: InputOutcomeTracker = mock()
    private val termsAccepted = MutableStateFlow(true)
    private val duckChatFeature = FakeFeatureToggleFactory.create(DuckChatFeature::class.java, ioDispatcher = coroutineRule.testDispatcher)

    private val selectedTabFlow = MutableStateFlow<TabEntity?>(null)
    private val tabRepository: TabRepository = mock<TabRepository>().also {
        whenever(it.flowSelectedTab).thenReturn(selectedTabFlow)
    }
    private val tabRepositoryProvider = object : BrowserModeDataProvider<TabRepository> {
        override fun forMode(mode: BrowserMode): TabRepository = tabRepository
    }
    private val browserModeStateHolder: BrowserModeStateHolder = mock<BrowserModeStateHolder>().also {
        whenever(it.currentMode).thenReturn(MutableStateFlow(BrowserMode.REGULAR))
    }
    private val chatStateStore = ChatStateStore()
    private val responseWaitWideEvent: DuckAiResponseWaitWideEvent = mock()
    private val pendingResponseTracker: DuckAiPendingResponseTracker = mock()
    private val newChatHintsUsage: NewChatHintsUsage = mock()
    private val newChatHintsPixels: NewChatHintsPixels = mock()
    private val newChatDetector: NewChatDetector = mock { on { observe(any()) } doReturn emptyFlow() }
    private val realNativeInputStateStore = RealNativeInputStateStore(
        lazy { tabRepositoryProvider },
        browserModeStateHolder,
        RealTextSelectionRepository(lazy { mock() }, mock()),
        mock(),
        chatStateStore,
    )
    private val nativeInputStatePublisher: NativeInputStatePublisher = realNativeInputStateStore
    private val nativeInputStateProvider: NativeInputStateProvider = realNativeInputStateStore

    private val showSettingsFlow = MutableStateFlow(false)
    private val duckChatUserEnabledFlow = MutableStateFlow(false)
    private val inputScreenUserSettingFlow = MutableStateFlow(false)
    private val chatSuggestionsUserEnabledFlow = MutableStateFlow(true)
    private val entitlementsFlow = MutableStateFlow<List<Product>>(emptyList())
    private val modelStateFlow = MutableStateFlow(ModelState())
    private val showModelPickerEvents = MutableSharedFlow<String>(extraBufferCapacity = 1)
    private val editPromptRequestsFlow = MutableSharedFlow<EditPromptRequest>(extraBufferCapacity = 1)

    private var fakePlugins: List<NativeInputPlugin> = emptyList()
    private val fakePluginPoint = object : ActivePluginPoint<NativeInputPlugin> {
        override suspend fun getPlugins(): Collection<NativeInputPlugin> = fakePlugins
    }

    private lateinit var testee: NativeInputModeWidgetViewModel

    @Before
    fun setUp() {
        whenever(termsRepository.observeTermsAccepted(BrowserMode.REGULAR)).thenReturn(termsAccepted)
        duckChatFeature.nativeToSConsent().setRawStoredState(Toggle.State(enable = true))
        whenever(duckAiFeatureState.showSettings).thenReturn(showSettingsFlow)
        whenever(duckChatInternal.observeEnableDuckChatUserSetting()).thenReturn(duckChatUserEnabledFlow)
        whenever(duckChatInternal.observeInputScreenUserSettingEnabled()).thenReturn(inputScreenUserSettingFlow)
        whenever(duckChatInternal.observeChatSuggestionsUserSettingEnabled()).thenReturn(chatSuggestionsUserEnabledFlow)
        whenever(duckChatInternal.showModelPickerEvents).thenReturn(showModelPickerEvents)
        whenever(duckChatInternal.editPromptRequests).thenReturn(editPromptRequestsFlow)
        whenever(subscriptions.getEntitlementStatus()).thenReturn(entitlementsFlow)
        whenever(modelManager.modelState).thenReturn(modelStateFlow)
        whenever(autoCompleteFactory.create(any(), any())).thenReturn(autoComplete)
        whenever(autoCompleteSettings.autoCompleteSuggestionsEnabled).thenReturn(false)

        testee = createViewModel()
        testee.configure(tabId = "test-tab", isDuckAiMode = false, isBottom = false)
    }

    @Test
    fun whenTermsAreNotAcceptedThenTermsAreRequired() = runTest {
        termsAccepted.value = false
        testee = createViewModel()

        testee.termsRequired.test {
            assertTrue(awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenTermsGetAcceptedThenTermsAreNoLongerRequired() = runTest {
        termsAccepted.value = false
        testee = createViewModel()

        testee.termsRequired.test {
            assertTrue(awaitItem())

            termsAccepted.value = true

            assertFalse(awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenConsentFlagIsOffThenTermsAreNeverRequired() = runTest {
        termsAccepted.value = false
        duckChatFeature.nativeToSConsent().setRawStoredState(Toggle.State(enable = false))
        testee = createViewModel()

        testee.termsRequired.test {
            assertFalse(awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    private fun createViewModel(
        plugins: List<NativeInputPlugin> = emptyList(),
        browserMode: BrowserMode = BrowserMode.REGULAR,
    ): NativeInputModeWidgetViewModel {
        fakePlugins = plugins
        return NativeInputModeWidgetViewModel(
            duckChatInternal = duckChatInternal,
            duckDuckGoUrlDetector = duckDuckGoUrlDetector,
            duckAiFeatureState = duckAiFeatureState,
            subscriptions = subscriptions,
            pendingNativePromptStore = pendingNativePromptStore,
            chatSuggestionsReader = chatSuggestionsReader,
            nativeInputPlugins = fakePluginPoint,
            autoCompleteFactory = autoCompleteFactory,
            browserMode = browserMode,
            autoCompleteSettings = autoCompleteSettings,
            duckAiChatHistoryFeature = duckAiChatHistoryFeature,
            dispatchers = coroutineRule.testDispatcherProvider,
            pixel = pixel,
            duckChatPixels = duckChatPixels,
            nativeInputStatePublisher = nativeInputStatePublisher,
            nativeInputStateProvider = nativeInputStateProvider,
            modelManager = modelManager,
            duckAiChatStore = duckAiChatStore,
            history = history,
            termsRepository = termsRepository,
            duckChatFeature = duckChatFeature,
            inputOutcomeTracker = inputOutcomeTracker,
            appCoroutineScope = TestScope(coroutineRule.testDispatcher),
            chatStateStore = chatStateStore,
            responseWaitWideEvent = responseWaitWideEvent,
            pendingResponseTracker = pendingResponseTracker,
            newChatHintsUsage = newChatHintsUsage,
            newChatHintsPixels = newChatHintsPixels,
            newChatDetector = newChatDetector,
            tabRepository = tabRepository,
        )
    }

    @After
    fun tearDownStore() {
        realNativeInputStateStore.clearAll()
    }

    private fun setIsEnabled(enabled: Boolean) {
        showSettingsFlow.value = enabled
        duckChatUserEnabledFlow.value = enabled
    }

    @Test
    fun whenInitialStateThenInputModeReflectsObservedSources() = runTest {
        setIsEnabled(true)
        inputScreenUserSettingFlow.value = true

        val freshTestee = createViewModel()
        freshTestee.configure(tabId = "test-tab", isDuckAiMode = false, isBottom = false)

        assertEquals(NativeInputState.InputMode.SEARCH_AND_DUCK_AI, freshTestee.state.firstOrNull()!!.inputMode)
    }

    @Test
    fun whenInitialContextThenBrowser() = runTest {
        assertEquals(NativeInputState.InputContext.BROWSER, testee.state.firstOrNull()!!.inputContext)
    }

    @Test
    fun whenIsEnabledFlowEmitsTrueAndInputScreenSettingTrueThenSearchAndDuckAi() = runTest {
        setIsEnabled(true)
        inputScreenUserSettingFlow.value = true

        assertEquals(NativeInputState.InputMode.SEARCH_AND_DUCK_AI, testee.state.firstOrNull()!!.inputMode)
    }

    @Test
    fun whenIsEnabledFlowFlipsToFalseThenSearchOnly() = runTest {
        setIsEnabled(true)
        inputScreenUserSettingFlow.value = true
        assertEquals(NativeInputState.InputMode.SEARCH_AND_DUCK_AI, testee.state.firstOrNull()!!.inputMode)

        setIsEnabled(false)

        assertEquals(NativeInputState.InputMode.SEARCH_ONLY, testee.state.firstOrNull()!!.inputMode)
    }

    @Test
    fun whenInputScreenUserSettingFlipsToFalseThenSearchOnly() = runTest {
        setIsEnabled(true)
        inputScreenUserSettingFlow.value = true
        assertEquals(NativeInputState.InputMode.SEARCH_AND_DUCK_AI, testee.state.firstOrNull()!!.inputMode)

        inputScreenUserSettingFlow.value = false

        assertEquals(NativeInputState.InputMode.SEARCH_ONLY, testee.state.firstOrNull()!!.inputMode)
    }

    @Test
    fun whenIsEnabledTrueButInputScreenSettingFalseThenSearchOnly() = runTest {
        setIsEnabled(true)
        inputScreenUserSettingFlow.value = false

        assertEquals(NativeInputState.InputMode.SEARCH_ONLY, testee.state.firstOrNull()!!.inputMode)
    }

    @Test
    fun whenChatHistoryAvailableThenIsHistoryAvailableEmitsTrue() = runTest {
        whenever(duckChatInternal.isChatHistoryAvailable()).thenReturn(true)

        val freshTestee = createViewModel()

        assertTrue(freshTestee.isHistoryAvailable.first { it })
    }

    @Test
    fun whenChatHistoryNotAvailableThenIsHistoryAvailableStaysFalse() = runTest {
        whenever(duckChatInternal.isChatHistoryAvailable()).thenReturn(false)

        val freshTestee = createViewModel()
        advanceUntilIdle()

        assertFalse(freshTestee.isHistoryAvailable.value)
    }

    @Test
    fun whenEmptyQueryFetchReturnsChatsThenHadRecentChatsTrue() = runTest {
        whenever(chatSuggestionsReader.fetchSuggestions("")).thenReturn(
            listOf(ChatSuggestion(chatId = "id", title = "t", lastEdit = LocalDateTime.now(), pinned = false)),
        )

        testee.fetchChatTabSuggestions(query = "", chatSuggestionsEnabled = true)

        assertTrue(testee.hadRecentChats())
    }

    @Test
    fun whenEmptyQueryFetchReturnsNoChatsThenHadRecentChatsFalse() = runTest {
        whenever(chatSuggestionsReader.fetchSuggestions("")).thenReturn(emptyList())

        testee.fetchChatTabSuggestions(query = "", chatSuggestionsEnabled = true)

        assertFalse(testee.hadRecentChats())
    }

    @Test
    fun whenChatSuggestionsDisabledThenEmptyQueryDoesNotReportRecentChats() = runTest {
        whenever(chatSuggestionsReader.fetchSuggestions("")).thenReturn(
            listOf(ChatSuggestion(chatId = "id", title = "t", lastEdit = LocalDateTime.now(), pinned = false)),
        )

        testee.fetchChatTabSuggestions(query = "", chatSuggestionsEnabled = false)

        assertFalse(testee.hadRecentChats())
    }

    @Test
    fun whenNonEmptyQueryFetchedThenCachedRecentChatsUnchanged() = runTest {
        whenever(chatSuggestionsReader.fetchSuggestions("")).thenReturn(
            listOf(ChatSuggestion(chatId = "id", title = "t", lastEdit = LocalDateTime.now(), pinned = false)),
        )
        whenever(chatSuggestionsReader.fetchSuggestions("weather")).thenReturn(emptyList())

        testee.fetchChatTabSuggestions(query = "", chatSuggestionsEnabled = true)
        assertTrue(testee.hadRecentChats())

        testee.fetchChatTabSuggestions(query = "weather", chatSuggestionsEnabled = true)

        assertTrue(testee.hadRecentChats())
    }

    @Test
    fun whenSearchAndDuckAiThenToggleVisible() = runTest {
        setIsEnabled(true)
        inputScreenUserSettingFlow.value = true

        assertTrue(testee.state.firstOrNull()!!.toggleVisible)
    }

    @Test
    fun whenSearchOnlyThenToggleNotVisible() = runTest {
        setIsEnabled(false)
        inputScreenUserSettingFlow.value = false

        assertFalse(testee.state.firstOrNull()!!.toggleVisible)
    }

    @Test
    fun whenSetDuckAiModeTrueThenContextIsDuckAi() = runTest {
        testee.setDuckAiMode(true)

        assertEquals(NativeInputState.InputContext.DUCK_AI, testee.state.firstOrNull()!!.inputContext)
    }

    @Test
    fun whenSetDuckAiModeFalseThenContextIsBrowser() = runTest {
        testee.setDuckAiMode(true)
        testee.setDuckAiMode(false)

        assertEquals(NativeInputState.InputContext.BROWSER, testee.state.firstOrNull()!!.inputContext)
    }

    @Test
    fun whenContextIsDuckAiThenDefaultToggleSelectionIsDuckAi() = runTest {
        testee.setDuckAiMode(true)

        assertEquals(NativeInputState.ToggleSelection.DUCK_AI, testee.state.firstOrNull()!!.toggleSelection)
    }

    @Test
    fun whenContextIsBrowserThenDefaultToggleSelectionIsSearch() = runTest {
        assertEquals(NativeInputState.ToggleSelection.SEARCH, testee.state.firstOrNull()!!.toggleSelection)
    }

    @Test
    fun whenContextIsDuckAiAndModeIsSearchAndDuckAiThenToggleNotVisible() = runTest {
        setIsEnabled(true)
        inputScreenUserSettingFlow.value = true
        testee.setDuckAiMode(true)

        assertFalse(testee.state.firstOrNull()!!.toggleVisible)
    }

    @Test
    fun whenConfigureContextualThenContextIsDuckAiContextual() = runTest {
        testee.configureContextual(tabId = "test-tab")

        assertEquals(NativeInputState.InputContext.DUCK_AI_CONTEXTUAL, testee.state.firstOrNull()!!.inputContext)
    }

    @Test
    fun whenContextIsDuckAiContextualAndModeIsSearchAndDuckAiThenToggleNotVisible() = runTest {
        setIsEnabled(true)
        inputScreenUserSettingFlow.value = true
        testee.configureContextual(tabId = "test-tab")

        assertFalse(testee.state.firstOrNull()!!.toggleVisible)
    }

    @Test
    fun whenContextIsDuckAiContextualThenDefaultToggleSelectionIsDuckAi() = runTest {
        testee.configureContextual(tabId = "test-tab")

        assertEquals(NativeInputState.ToggleSelection.DUCK_AI, testee.state.firstOrNull()!!.toggleSelection)
    }

    @Test
    fun whenConfiguredForEditThenPublishesUnderTheSyntheticKeyOnly() = runTest {
        testee.configureForEdit(sessionId = "session-1")
        advanceUntilIdle()

        val editKey = NativeInputModeWidgetViewModel.editStateKey("session-1")
        assertEquals(
            NativeInputState.InputContext.DUCK_AI,
            nativeInputStateProvider.stateForTab(editKey).value.inputContext,
        )
        assertEquals(
            NativeInputState.InputContext.BROWSER,
            nativeInputStateProvider.stateForTab("test-tab").value.inputContext,
        )
    }

    @Test
    fun whenConfiguredForEditThenContextIsDuckAiAndToggleIsDuckAi() = runTest {
        testee.configureForEdit(sessionId = "session-1")

        val state = testee.state.first()
        assertEquals(NativeInputState.InputContext.DUCK_AI, state.inputContext)
        assertEquals(NativeInputState.ToggleSelection.DUCK_AI, state.toggleSelection)
    }

    @Test
    fun reproCameraWithUploadDisabledBeforeModelsLoad() = runTest {
        whenever(duckChatInternal.isImageUploadEnabled()).thenReturn(false)
        assertTrue(modelStateFlow.value.models.isEmpty())
        val launchCamera = com.duckduckgo.duckchat.impl.ui.nativeinput.views.shouldLaunchCameraCapture(
            true,
            DuckChatLaunch.CameraCapture(),
            testee.supportsImageUpload(),
        )
        assertEquals("launch camera while image uploads are remotely disabled", false, launchCamera)
    }

    @Test
    fun reproColdImageWidgetLosesSelectionAfterCatalogArrives() = runTest {
        val service = mock<com.duckduckgo.duckchat.impl.models.DuckAiModelsService>()
        val dataStore = mock<com.duckduckgo.duckchat.impl.store.DuckChatDataStore>()
        val host = mock<com.duckduckgo.duckchat.api.DuckAiHostProvider>()
        whenever(host.getHost()).thenReturn("duck.ai")
        whenever(subscriptions.getEntitlements()).thenReturn(flowOf(emptySet()))
        whenever(subscriptions.getSubscriptionStatusFlow()).thenReturn(flowOf(com.duckduckgo.subscriptions.api.SubscriptionStatus.INACTIVE))
        whenever(subscriptions.getSubscriptionStatus()).thenReturn(com.duckduckgo.subscriptions.api.SubscriptionStatus.INACTIVE)
        val manager = com.duckduckgo.duckchat.impl.models.RealDuckAiModelManager(
            service, dataStore, subscriptions, host, lazy { duckChatFeature }, lazy { duckChatPixels }, mock(),
            mock(), mock(), mock(), coroutineRule.testDispatcherProvider, coroutineRule.testScope,
        )
        whenever(modelManager.modelState).thenReturn(manager.modelState)
        modelManager.stub { onBlocking { ensureImageCapableModelSelected() } doSuspendableAnswer { manager.ensureImageCapableModelSelected() } }
        testee = createViewModel()
        assertTrue(manager.modelState.value.models.isEmpty())
        val model = com.duckduckgo.duckchat.impl.models.RemoteAIChatModel(
            id = "image",
            name = "image",
            accessTier = listOf("free"),
            entityHasAccess = true,
            supportedTools = listOf(Tool.IMAGE_GENERATION.rawValue),
        )
        whenever(service.getModels(any(), org.mockito.kotlin.anyOrNull(), org.mockito.kotlin.anyOrNull()))
            .thenReturn(com.duckduckgo.duckchat.impl.models.AIChatModelsResponse(listOf(model)))
        testee.configure("cold-tab", true, false, DuckChatLaunch.ImageGeneration())
        advanceUntilIdle()
        assertTrue(manager.modelState.value.models.single().supportsTool(Tool.IMAGE_GENERATION))
        assertEquals(
            "image-capable catalog loaded",
            Tool.IMAGE_GENERATION.rawValue,
            nativeInputStateProvider.stateForTab("cold-tab").value.selectedTool,
        )
    }

    @Test
    fun whenImageLaunchPendingThenExplicitToolChoiceWins() = runTest {
        val ready = kotlinx.coroutines.CompletableDeferred<Boolean>()
        modelManager.stub { onBlocking { ensureImageCapableModelSelected() } doSuspendableAnswer { ready.await() } }
        testee.configure("tab-1", true, false, DuckChatLaunch.ImageGeneration())

        testee.setSelectedTool(null)
        ready.complete(true)
        advanceUntilIdle()

        assertNull(nativeInputStateProvider.stateForTab("tab-1").value.selectedTool)
    }

    @Test
    fun whenImageLaunchPendingThenNewLaunchWins() = runTest {
        val ready = kotlinx.coroutines.CompletableDeferred<Boolean>()
        modelManager.stub { onBlocking { ensureImageCapableModelSelected() } doSuspendableAnswer { ready.await() } }
        testee.configure("tab-1", true, false, DuckChatLaunch.ImageGeneration())

        testee.configure("tab-1", true, false, DuckChatLaunch.Open())
        ready.complete(true)
        advanceUntilIdle()

        assertNull(nativeInputStateProvider.stateForTab("tab-1").value.selectedTool)
    }

    @Test
    fun whenConfigureDuckAiModeAndForceImageGenerationThenImageToolSelectedForTab() = runTest {
        whenever(modelManager.ensureImageCapableModelSelected()).thenReturn(true)

        testee.configure(tabId = "tab-1", isDuckAiMode = true, isBottom = false, launch = DuckChatLaunch.ImageGeneration())

        assertEquals(
            Tool.IMAGE_GENERATION.rawValue,
            nativeInputStateProvider.stateForTab("tab-1").value.selectedTool,
        )
        verify(modelManager).ensureImageCapableModelSelected()
    }

    @Test
    fun whenConfigureForImageGenerationAndNoCapableModelThenToolNotSelected() = runTest {
        whenever(modelManager.ensureImageCapableModelSelected()).thenReturn(false)

        testee.configure(tabId = "tab-1", isDuckAiMode = true, isBottom = false, launch = DuckChatLaunch.ImageGeneration())

        assertNull(nativeInputStateProvider.stateForTab("tab-1").value.selectedTool)
    }

    @Test
    fun whenSelectedModelSupportsImageUploadAndSettingOnThenSupportsImageUpload() = runTest {
        whenever(duckChatInternal.isImageUploadEnabled()).thenReturn(true)
        modelStateFlow.value = ModelState(models = listOf(toolModel("m", imageUpload = true)), selectedModelId = "m")

        assertTrue(testee.supportsImageUpload())
    }

    @Test
    fun whenImageUploadSettingOffThenDoesNotSupportImageUpload() = runTest {
        whenever(duckChatInternal.isImageUploadEnabled()).thenReturn(false)
        modelStateFlow.value = ModelState(models = listOf(toolModel("m", imageUpload = true)), selectedModelId = "m")

        assertFalse(testee.supportsImageUpload())
    }

    @Test
    fun whenSelectedModelDoesNotSupportImageUploadThenDoesNotSupportImageUpload() = runTest {
        whenever(duckChatInternal.isImageUploadEnabled()).thenReturn(true)
        modelStateFlow.value = ModelState(models = listOf(toolModel("m", imageUpload = false)), selectedModelId = "m")

        assertFalse(testee.supportsImageUpload())
    }

    private fun toolModel(
        id: String,
        vararg tools: Tool,
        imageUpload: Boolean = false,
    ) = AIChatModel(
        id = id,
        name = id,
        displayName = id,
        shortName = id,
        accessTier = emptyList(),
        isAccessible = true,
        supportedTools = tools.toList(),
        supportsImageUpload = imageUpload,
    )

    @Test
    fun whenConfigureDuckAiModeAndNotForceImageGenerationThenNoToolSelected() = runTest {
        testee.configure(tabId = "tab-1", isDuckAiMode = true, isBottom = false, launch = DuckChatLaunch.Open())

        assertNull(nativeInputStateProvider.stateForTab("tab-1").value.selectedTool)
    }

    @Test
    fun whenConfigureBrowserModeAndForceImageGenerationThenNoToolSelected() = runTest {
        testee.configure(tabId = "tab-1", isDuckAiMode = false, isBottom = false, launch = DuckChatLaunch.ImageGeneration())

        assertNull(nativeInputStateProvider.stateForTab("tab-1").value.selectedTool)
    }

    @Test
    fun whenEditRequestTargetsThisTabThenItIsEmitted() = runTest {
        testee.configure(tabId = "tab-1", isDuckAiMode = true, isBottom = false)

        val emissions = mutableListOf<EditPromptRequest>()
        // Advance once to establish the collector's subscription before emitting — tryEmit on a
        // replay=0 SharedFlow is lost if no subscriber has started collecting yet.
        val job = launch { testee.editPromptRequests.toList(emissions) }
        advanceUntilIdle()
        editPromptRequestsFlow.tryEmit(EditPromptRequest("session-1", "tab-1", contextual = false))
        advanceUntilIdle()

        assertEquals(1, emissions.size)
        assertEquals("session-1", emissions.single().sessionId)
        job.cancel()
    }

    @Test
    fun whenEditRequestTargetsAnotherTabThenItIsIgnored() = runTest {
        testee.configure(tabId = "tab-1", isDuckAiMode = true, isBottom = false)

        val emissions = mutableListOf<EditPromptRequest>()
        val job = launch { testee.editPromptRequests.toList(emissions) }
        advanceUntilIdle()
        editPromptRequestsFlow.tryEmit(EditPromptRequest("session-1", "tab-2", contextual = false))
        advanceUntilIdle()

        assertTrue(emissions.isEmpty())
        job.cancel()
    }

    @Test
    fun whenEditRequestTargetsThisTabButWrongSurfaceThenItIsIgnored() = runTest {
        testee.configureContextual(tabId = "tab-1")

        val emissions = mutableListOf<EditPromptRequest>()
        val job = launch { testee.editPromptRequests.toList(emissions) }
        advanceUntilIdle()
        editPromptRequestsFlow.tryEmit(EditPromptRequest("session-2", "tab-1", contextual = false))
        advanceUntilIdle()

        assertTrue(emissions.isEmpty())
        job.cancel()
    }

    @Test
    fun whenEditRequestTargetsThisTabAndSurfaceMatchesThenTheContextualWidgetEmitsIt() = runTest {
        testee.configureContextual(tabId = "tab-1")

        val emissions = mutableListOf<EditPromptRequest>()
        val job = launch { testee.editPromptRequests.toList(emissions) }
        advanceUntilIdle()
        editPromptRequestsFlow.tryEmit(EditPromptRequest("session-1", "tab-1", contextual = true))
        advanceUntilIdle()

        assertEquals(1, emissions.size)
        assertEquals("session-1", emissions.single().sessionId)
        job.cancel()
    }

    @Test
    fun whenSetDuckAiModeThenInputModeUnchanged() = runTest {
        setIsEnabled(true)
        inputScreenUserSettingFlow.value = true
        val initialMode = testee.state.firstOrNull()!!.inputMode

        testee.setDuckAiMode(true)

        assertEquals(initialMode, testee.state.firstOrNull()!!.inputMode)
    }

    @Test
    fun whenInitialPositionThenTop() = runTest {
        assertEquals(NativeInputState.InputPosition.TOP, testee.state.firstOrNull()!!.inputPosition)
    }

    @Test
    fun whenSetInputPositionBottomThenPositionIsBottom() = runTest {
        testee.setWidgetPosition(isBottom = true)

        assertEquals(NativeInputState.InputPosition.BOTTOM, testee.state.firstOrNull()!!.inputPosition)
    }

    @Test
    fun whenSetInputPositionTopThenPositionIsTop() = runTest {
        testee.setWidgetPosition(isBottom = true)
        testee.setWidgetPosition(isBottom = false)

        assertEquals(NativeInputState.InputPosition.TOP, testee.state.firstOrNull()!!.inputPosition)
    }

    @Test
    fun whenPositionIsBottomThenIsBottomTrue() = runTest {
        testee.setWidgetPosition(isBottom = true)

        assertTrue(testee.state.firstOrNull()!!.isBottom)
    }

    @Test
    fun whenPositionIsTopThenIsBottomFalse() = runTest {
        assertFalse(testee.state.firstOrNull()!!.isBottom)
    }

    @Test
    fun whenSetInputPositionThenInputModeUnchanged() = runTest {
        setIsEnabled(true)
        inputScreenUserSettingFlow.value = true
        val initialMode = testee.state.firstOrNull()!!.inputMode

        testee.setWidgetPosition(isBottom = true)

        assertEquals(initialMode, testee.state.firstOrNull()!!.inputMode)
    }

    @Test
    fun whenConfigureThenBothContextAndPositionSetAtomically() = runTest {
        testee.configure(tabId = "test-tab", isDuckAiMode = true, isBottom = true)

        val state = testee.state.firstOrNull()!!
        assertEquals(NativeInputState.InputContext.DUCK_AI, state.inputContext)
        assertEquals(NativeInputState.InputPosition.BOTTOM, state.inputPosition)
    }

    @Test
    fun whenStorePendingPromptThenDelegatesToStoreWithModelId() = runTest {
        val plugin = fakePlugin(containerId = 1)
        val viewModel = createViewModel(plugins = listOf(plugin))

        viewModel.storePendingPrompt("hello", "model-1", null)

        verify(pendingNativePromptStore).store("hello", "model-1", null, null, emptyList(), emptyList())
    }

    @Test
    fun whenStorePendingPromptWithNoPluginsThenModelIdIsNull() = runTest {
        val viewModel = createViewModel(plugins = emptyList())

        viewModel.storePendingPrompt("hello", null, null)

        verify(pendingNativePromptStore).store("hello", null, null, null, emptyList(), emptyList())
    }

    @Test
    fun whenStorePendingPromptWithoutTermsConsentThenTheStoreIsToldNotToCarryIt() = runTest {
        val viewModel = createViewModel(plugins = emptyList())

        viewModel.storePendingPrompt("hello", null, null, carriesTermsConsent = false)

        verify(pendingNativePromptStore).store("hello", null, null, null, emptyList(), emptyList(), emptyList(), false)
    }

    @Test
    fun whenStorePendingPromptWithAttachedTabPagesThenTheStoreReceivesThem() = runTest {
        val viewModel = createViewModel(plugins = emptyList())
        val pages = JSONArray().put(JSONObject().put("tabId", "tab-a"))

        viewModel.storePendingPrompt("hello", null, null, pageContext = pages)

        verify(pendingNativePromptStore).store("hello", null, null, null, emptyList(), emptyList(), emptyList(), true, pages)
    }

    @Test
    fun whenStorePendingPromptWithReasoningEffortThenForwardsEffort() = runTest {
        val viewModel = createViewModel(plugins = emptyList())

        viewModel.storePendingPrompt("hello", "model-1", "low")

        verify(pendingNativePromptStore).store("hello", "model-1", "low", null, emptyList(), emptyList())
    }

    @Test
    fun whenCancelChatSuggestionsThenDelegatesToReader() {
        testee.cancelChatSuggestions()

        verify(chatSuggestionsReader).tearDown()
    }

    @Test
    fun whenBuildChatSuggestionUrlThenDelegatesToDuckChat() {
        whenever(duckChatInternal.buildChatUrl("abc-123"))
            .thenReturn("https://duckduckgo.com/?ia=chat&duckai=5&chatID=abc-123")
        val suggestion = ChatSuggestion(
            chatId = "abc-123",
            title = "Title",
            lastEdit = LocalDateTime.now(),
            pinned = false,
        )

        val url = testee.buildChatSuggestionUrl(suggestion)

        assertTrue(url.contains("chatID=abc-123"))
    }

    @Test
    fun `state isChatStreaming is true when chatState is STREAMING`() = runTest {
        chatStateStore.update("test-tab", ChatState.STREAMING)
        assertTrue(testee.state.firstOrNull()!!.isChatStreaming)
    }

    @Test
    fun `state isChatStreaming is true when chatState is LOADING`() = runTest {
        chatStateStore.update("test-tab", ChatState.LOADING)
        assertTrue(testee.state.firstOrNull()!!.isChatStreaming)
    }

    @Test
    fun `state isChatStreaming is false when chatState is READY`() = runTest {
        chatStateStore.update("test-tab", ChatState.READY)
        assertFalse(testee.state.firstOrNull()!!.isChatStreaming)
    }

    @Test
    fun `state isChatStreaming is false when chatState is HIDE`() = runTest {
        chatStateStore.update("test-tab", ChatState.HIDE)
        assertFalse(testee.state.firstOrNull()!!.isChatStreaming)
    }

    @Test
    fun `state isChatStreaming is false for the edit widget even when chatState is STREAMING`() = runTest {
        chatStateStore.update("test-tab", ChatState.STREAMING)
        testee.configureForEdit(sessionId = "session-1")

        assertFalse(testee.state.firstOrNull()!!.isChatStreaming)
    }

    @Test
    fun `state isChatStreaming ignores another tab streaming`() = runTest {
        chatStateStore.update("other-tab", ChatState.STREAMING)

        assertFalse(testee.state.firstOrNull()!!.isChatStreaming)
    }

    @Test
    fun `state isChatStreaming ignores the contextual sheet streaming on the same tab`() = runTest {
        chatStateStore.update(ChatStateStore.contextualKey("test-tab"), ChatState.STREAMING)

        assertFalse(testee.state.firstOrNull()!!.isChatStreaming)
    }

    @Test
    fun `contextual widget reads the contextual chat state`() = runTest {
        chatStateStore.update("test-tab", ChatState.READY)
        chatStateStore.update(ChatStateStore.contextualKey("test-tab"), ChatState.STREAMING)
        testee.configureContextual(tabId = "test-tab")

        assertEquals(ChatState.STREAMING, testee.chatState.firstOrNull()!!)
    }

    @Test
    fun `contextual widget never sees the tab chat state`() = runTest {
        val vm = createViewModel()
        chatStateStore.update("probe-tab", ChatState.READY)
        chatStateStore.update(ChatStateStore.contextualKey("probe-tab"), ChatState.STREAMING)
        val seen = mutableListOf<ChatState>()
        val job = launch(UnconfinedTestDispatcher(testScheduler)) { vm.chatState.collect { seen += it } }
        vm.configureContextual(tabId = "probe-tab")
        job.cancel()
        assertEquals(listOf(ChatState.STREAMING), seen)
    }

    @Test
    fun `contextual widget collecting on an immediate main dispatcher never sees the tab chat state`() = runTest {
        // Mirrors Dispatchers.Main.immediate: resumptions run inline, while yield() is posted for later.
        val posted = ArrayDeque<Runnable>()
        val immediateMain = object : CoroutineDispatcher() {
            override fun isDispatchNeeded(context: CoroutineContext) = false
            override fun dispatch(context: CoroutineContext, block: Runnable) {
                posted += block
            }
        }
        val vm = createViewModel()
        chatStateStore.update("probe-tab", ChatState.READY)
        chatStateStore.update(ChatStateStore.contextualKey("probe-tab"), ChatState.STREAMING)
        val seen = mutableListOf<ChatState>()
        val job = CoroutineScope(immediateMain).launch { vm.chatState.collect { seen += it } }

        vm.configureContextual(tabId = "probe-tab")
        while (posted.isNotEmpty()) posted.removeFirst().run()
        job.cancel()

        assertEquals(listOf(ChatState.STREAMING), seen)
    }

    @Test
    fun whenChatStateFlowEmitsThenViewModelChatStateMirrorsIt() = runTest {
        chatStateStore.update("test-tab", ChatState.STREAMING)

        assertEquals(ChatState.STREAMING, testee.chatState.firstOrNull()!!)
    }

    @Test
    fun whenChatStateFlowFlipsThenSubsequentValueObserved() = runTest {
        chatStateStore.update("test-tab", ChatState.LOADING)
        assertEquals(ChatState.LOADING, testee.chatState.firstOrNull()!!)

        chatStateStore.update("test-tab", ChatState.HIDE)

        assertEquals(ChatState.HIDE, testee.chatState.firstOrNull()!!)
    }

    @Test
    fun whenEntitlementsContainDuckAiPlusThenIsPaidTierTrue() = runTest {
        entitlementsFlow.value = listOf(Product.DuckAiPlus)

        assertTrue(testee.isPaidTier.firstOrNull()!!)
    }

    @Test
    fun whenEntitlementsAreEmptyThenIsPaidTierFalse() = runTest {
        entitlementsFlow.value = emptyList()

        assertFalse(testee.isPaidTier.firstOrNull()!!)
    }

    @Test
    fun whenModelStateSubscriptionEligibleThenIsSubscriptionEligibleTrue() = runTest {
        modelStateFlow.value = ModelState(isSubscriptionEligible = true)

        assertTrue(testee.isSubscriptionEligible.firstOrNull()!!)
    }

    @Test
    fun whenModelStateNotSubscriptionEligibleThenIsSubscriptionEligibleFalse() = runTest {
        modelStateFlow.value = ModelState(isSubscriptionEligible = false)

        assertFalse(testee.isSubscriptionEligible.firstOrNull()!!)
    }

    @Test
    fun whenEntitlementsContainOnlyOtherProductsThenIsPaidTierFalse() = runTest {
        entitlementsFlow.value = listOf(Product.NetP, Product.ITR, Product.PIR)

        assertFalse(testee.isPaidTier.firstOrNull()!!)
    }

    @Test
    fun whenEntitlementsContainDuckAiPlusAlongsideOthersThenIsPaidTierTrue() = runTest {
        entitlementsFlow.value = listOf(Product.NetP, Product.DuckAiPlus, Product.PIR)

        assertTrue(testee.isPaidTier.firstOrNull()!!)
    }

    @Test
    fun whenChatSuggestionsUserEnabledFlowEmitsTrueThenObservedTrue() = runTest {
        chatSuggestionsUserEnabledFlow.value = true

        assertTrue(testee.chatSuggestionsUserEnabled.firstOrNull()!!)
    }

    @Test
    fun whenChatSuggestionsUserEnabledFlowEmitsFalseThenObservedFalse() = runTest {
        chatSuggestionsUserEnabledFlow.value = false

        assertFalse(testee.chatSuggestionsUserEnabled.firstOrNull()!!)
    }

    @Test
    fun whenNoPluginsThenPluginsStateIsEmpty() = runTest {
        val viewModel = createViewModel(plugins = emptyList())

        assertTrue(viewModel.plugins.value.isEmpty())
    }

    @Test
    fun whenPluginsExistThenPluginsStateContainsThem() = runTest {
        val plugin = fakePlugin(containerId = 42)
        val viewModel = createViewModel(plugins = listOf(plugin))

        val plugins = viewModel.plugins.value
        assertEquals(1, plugins.size)
        assertEquals(42, plugins[0].containerId)
    }

    @Test
    fun whenDuckAiIsSelectedThenFooterContextReportsDuckAi() = runTest {
        testee.setToggleSelection(NativeInputState.ToggleSelection.DUCK_AI)

        assertTrue(testee.footerContext.first { it.isDuckAiSelected }.isDuckAiSelected)
    }

    @Test
    fun whenConfiguredForEditThenFooterContextReportsEditing() = runTest {
        testee.configureForEdit(sessionId = "session-1")

        assertTrue(testee.footerContext.first { it.isEditing }.isEditing)
    }

    @Test
    fun whenBrowserModeIsFireThenFooterContextReportsFireMode() = runTest {
        whenever(termsRepository.observeTermsAccepted(BrowserMode.FIRE)).thenReturn(termsAccepted)
        val viewModel = createViewModel(browserMode = BrowserMode.FIRE)

        assertEquals(BrowserMode.FIRE, viewModel.footerContext.value.browserMode)
    }

    @Test
    fun whenPromptsAreSubmittedThenFooterContextCountsThemAndCarriesTheInputContext() = runTest {
        testee.onPromptSubmitted()
        testee.onPromptSubmitted()

        assertEquals(2, testee.footerContext.value.promptSubmissions)
        assertEquals(NativeInputState.InputContext.BROWSER, testee.footerContext.value.inputContext)
    }

    @Test
    fun whenInputFocusChangesThenFooterContextReportsFocus() = runTest {
        testee.setFooterInputFocused(true)
        assertTrue(testee.footerContext.value.isInputFocused)

        testee.setFooterInputFocused(false)
        assertFalse(testee.footerContext.value.isInputFocused)
    }

    @Test
    fun whenModelManagerHasNoSelectedModelThenGetSelectedModelIdReturnsNull() = runTest {
        whenever(modelManager.getSelectedModelId()).thenReturn(null)
        val viewModel = createViewModel()

        assertNull(viewModel.getSelectedModelId())
    }

    @Test
    fun whenModelManagerReportsSelectedModelThenGetSelectedModelIdReturnsIt() = runTest {
        whenever(modelManager.getSelectedModelId()).thenReturn("claude-3")
        val viewModel = createViewModel()

        assertEquals("claude-3", viewModel.getSelectedModelId())
    }

    @Test
    fun whenModelPickerDisabledThenGetSelectedModelIdReturnsNull() = runTest {
        whenever(modelManager.getSelectedModelId()).thenReturn("claude-3")
        val viewModel = createViewModel()

        viewModel.setModelPickerEnabled(false)

        assertNull(viewModel.getSelectedModelId())
    }

    @Test
    fun whenModelPickerReEnabledThenGetSelectedModelIdReturnsSelection() = runTest {
        whenever(modelManager.getSelectedModelId()).thenReturn("claude-3")
        val viewModel = createViewModel()

        viewModel.setModelPickerEnabled(false)
        assertNull(viewModel.getSelectedModelId())

        viewModel.setModelPickerEnabled(true)
        assertEquals("claude-3", viewModel.getSelectedModelId())
    }

    @Test
    fun whenModelManagerResolvesReasoningEffortThenGetResolvedReasoningEffortReturnsIt() = runTest {
        whenever(modelManager.getResolvedReasoningEffort()).thenReturn("low")
        val viewModel = createViewModel()

        assertEquals("low", viewModel.getResolvedReasoningEffort())
    }

    @Test
    fun whenModelManagerReturnsNoReasoningEffortThenGetResolvedReasoningEffortReturnsNull() = runTest {
        whenever(modelManager.getResolvedReasoningEffort()).thenReturn(null)
        val viewModel = createViewModel()

        assertNull(viewModel.getResolvedReasoningEffort())
    }

    // region chat-aware submission getters

    @Test
    fun whenChatIdSetThenGetSelectedModelIdReturnsChatsModel() = runTest {
        whenever(modelManager.getSelectedModelId()).thenReturn("global-model")
        val modelStateFlow = MutableStateFlow(
            ModelState(models = listOf(aiModel(id = "chat-model", supported = listOf(ReasoningEffort.NONE)))),
        )
        whenever(modelManager.modelState).thenReturn(modelStateFlow)
        whenever(duckAiChatStore.getChatById("chat-1")).thenReturn(
            DuckAiChat(chatId = "chat-1", title = "t", model = "chat-model", lastEdit = "now", pinned = false),
        )
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false)
        viewModel.setActiveChatId("chat-1")
        advanceUntilIdle()

        assertEquals("chat-model", viewModel.getSelectedModelId())
    }

    @Test
    fun whenChatModelNotInModelsListThenGetSelectedModelIdFallsBackToGlobal() = runTest {
        // Chat references "missing-model" no longer offered server-side. Submission must fall back to
        // global on both halves — chat-model + global-effort would be a mismatched pair.
        // Picker is disabled here to mirror production (host binds modelPickerEnabled to chatId == null).
        whenever(modelManager.getSelectedModelId()).thenReturn("global-model")
        val modelStateFlow = MutableStateFlow(
            ModelState(
                models = listOf(aiModel(id = "other-model", supported = listOf(ReasoningEffort.NONE))),
            ),
        )
        whenever(modelManager.modelState).thenReturn(modelStateFlow)
        whenever(duckAiChatStore.getChatById("chat-1")).thenReturn(
            DuckAiChat(chatId = "chat-1", title = "t", model = "missing-model", lastEdit = "now", pinned = false),
        )
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false)
        viewModel.setActiveChatId("chat-1")
        viewModel.setModelPickerEnabled(false)
        advanceUntilIdle()

        assertEquals("global-model", viewModel.getSelectedModelId())
    }

    @Test
    fun whenChatIdSetAndPickerDisabledThenGetSelectedModelIdStillReturnsChatsModel() = runTest {
        // Production binds modelPickerEnabled to `chatId == null`, so existing chats always have the
        // picker disabled. Submission must still carry the chat's stored model.
        whenever(modelManager.getSelectedModelId()).thenReturn("global-model")
        val modelStateFlow = MutableStateFlow(
            ModelState(models = listOf(aiModel(id = "chat-model", supported = listOf(ReasoningEffort.NONE)))),
        )
        whenever(modelManager.modelState).thenReturn(modelStateFlow)
        whenever(duckAiChatStore.getChatById("chat-1")).thenReturn(
            DuckAiChat(chatId = "chat-1", title = "t", model = "chat-model", lastEdit = "now", pinned = false),
        )
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false)
        viewModel.setActiveChatId("chat-1")
        viewModel.setModelPickerEnabled(false)
        advanceUntilIdle()

        assertEquals("chat-model", viewModel.getSelectedModelId())
    }

    @Test
    fun whenChatIdNullAndPickerDisabledThenGetSelectedModelIdReturnsNull() = runTest {
        whenever(modelManager.getSelectedModelId()).thenReturn("global-model")
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = false, isBottom = false)
        viewModel.setModelPickerEnabled(false)
        advanceUntilIdle()

        assertNull(viewModel.getSelectedModelId())
    }

    @Test
    fun whenSetInteractionLockThenReflectedInState() = runTest {
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false)
        advanceUntilIdle()

        viewModel.setInteractionLock(NativeInputState.InteractionLock.Locked)
        advanceUntilIdle()
        assertEquals(NativeInputState.InteractionLock.Locked, viewModel.state.firstOrNull()!!.interactionLock)

        viewModel.setInteractionLock(NativeInputState.InteractionLock.LockedExceptDuckAiFireButton)
        advanceUntilIdle()
        assertEquals(
            NativeInputState.InteractionLock.LockedExceptDuckAiFireButton,
            viewModel.state.firstOrNull()!!.interactionLock,
        )

        viewModel.setInteractionLock(NativeInputState.InteractionLock.Unlocked)
        advanceUntilIdle()
        assertEquals(NativeInputState.InteractionLock.Unlocked, viewModel.state.firstOrNull()!!.interactionLock)
    }

    @Test
    fun whenSetDuckAiFireButtonHighlightedThenReflectedInState() = runTest {
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false)
        advanceUntilIdle()

        viewModel.setDuckAiFireButtonHighlighted(true)
        advanceUntilIdle()
        assertTrue(viewModel.state.firstOrNull()!!.duckAiFireButtonHighlighted)

        viewModel.setDuckAiFireButtonHighlighted(false)
        advanceUntilIdle()
        assertFalse(viewModel.state.firstOrNull()!!.duckAiFireButtonHighlighted)
    }

    @Test
    fun whenSetInteractionLockBeforeConfigureThenAppliedOnConfigure() = runTest {
        val viewModel = createViewModel()
        viewModel.setInteractionLock(NativeInputState.InteractionLock.Locked)

        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false)
        advanceUntilIdle()

        assertEquals(NativeInputState.InteractionLock.Locked, viewModel.state.firstOrNull()!!.interactionLock)
    }

    @Test
    fun whenShowModelPickerEventThenModelChangeModeSetTrueOnActiveTab() = runTest {
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false)
        advanceUntilIdle()

        showModelPickerEvents.tryEmit("tab-A")
        advanceUntilIdle()

        assertTrue(nativeInputStateProvider.stateForTab("tab-A").value.modelChangeMode)
    }

    @Test
    fun whenShowModelPickerEventForOtherTabThenModelChangeModeNotSet() = runTest {
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false)
        advanceUntilIdle()

        showModelPickerEvents.tryEmit("tab-B")
        advanceUntilIdle()

        assertFalse(nativeInputStateProvider.stateForTab("tab-A").value.modelChangeMode)
    }

    @Test
    fun whenChatIdChangesThenModelChangeModeCleared() = runTest {
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false)
        advanceUntilIdle()
        showModelPickerEvents.tryEmit("tab-A")
        advanceUntilIdle()
        assertTrue(nativeInputStateProvider.stateForTab("tab-A").value.modelChangeMode)

        viewModel.setActiveChatId("new-chat")
        advanceUntilIdle()

        assertFalse(nativeInputStateProvider.stateForTab("tab-A").value.modelChangeMode)
    }

    @Test
    fun whenSetModelPickerEnabledThenPublishedToActiveTabState() = runTest {
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false)
        advanceUntilIdle()

        viewModel.setModelPickerEnabled(false)
        advanceUntilIdle()
        assertFalse(nativeInputStateProvider.stateForTab("tab-A").value.modelPickerEnabled)

        viewModel.setModelPickerEnabled(true)
        advanceUntilIdle()
        assertTrue(nativeInputStateProvider.stateForTab("tab-A").value.modelPickerEnabled)
    }

    @Test
    fun whenSetModelPickerEnabledBeforeConfigureThenReplayedOnConfigure() = runTest {
        val viewModel = createViewModel()

        // The enable source (distinctUntilChanged) emits its value before configure sets the active
        // tab. Without buffering, this false is dropped and never re-emitted, leaving the picker
        // enabled for an existing chat.
        viewModel.setModelPickerEnabled(false)
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false)
        advanceUntilIdle()

        assertFalse(nativeInputStateProvider.stateForTab("tab-A").value.modelPickerEnabled)
    }

    @Test
    fun whenSetHasTextThenPublishedToActiveTabState() = runTest {
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false)
        advanceUntilIdle()

        viewModel.setHasText(true)
        advanceUntilIdle()
        assertTrue(nativeInputStateProvider.stateForTab("tab-A").value.hasText)

        viewModel.setHasText(false)
        advanceUntilIdle()
        assertFalse(nativeInputStateProvider.stateForTab("tab-A").value.hasText)
    }

    @Test
    fun whenSetAttachmentStateThenPublishedToActiveTabState() = runTest {
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false)
        advanceUntilIdle()

        viewModel.setAttachmentState(hasAttachments = true, hasUploadAttachments = true, limitExceeded = true)
        advanceUntilIdle()

        val state = nativeInputStateProvider.stateForTab("tab-A").value
        assertTrue(state.hasAttachments)
        assertTrue(state.attachmentLimitExceeded)
    }

    @Test
    fun whenSetVoiceAvailabilityThenPublishedToActiveTabState() = runTest {
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false)
        advanceUntilIdle()

        viewModel.setVoiceSearchAvailable(true)
        viewModel.setVoiceChatAvailable(true)
        advanceUntilIdle()

        val state = nativeInputStateProvider.stateForTab("tab-A").value
        assertTrue(state.voiceSearchAvailable)
        assertTrue(state.voiceChatAvailable)
    }

    @Test
    fun whenPromptSubmittedThenModelChangeModeClearedOnActiveTab() = runTest {
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false)
        advanceUntilIdle()
        showModelPickerEvents.tryEmit("tab-A")
        advanceUntilIdle()

        viewModel.onPromptSubmitted()

        assertFalse(nativeInputStateProvider.stateForTab("tab-A").value.modelChangeMode)
    }

    @Test
    fun whenPromptSubmittedInANewDuckAiChatThenNewChatHintsUsageCountsIt() = runTest {
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false)
        advanceUntilIdle()

        viewModel.onPromptSubmitted()

        verify(newChatHintsUsage).onPromptSubmitted("tab-A", isNewChat = true)
    }

    @Test
    fun whenPromptSubmittedInAnExistingChatThenNewChatHintsUsageDoesNotCountIt() = runTest {
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false)
        viewModel.setActiveChatId("chat-X")
        advanceUntilIdle()

        viewModel.onPromptSubmitted()

        verify(newChatHintsUsage).onPromptSubmitted("tab-A", isNewChat = false)
    }

    @Test
    fun whenPromptSubmittedOutsideDuckAiThenNewChatHintsUsageDoesNotCountIt() = runTest {
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = false, isBottom = false)
        advanceUntilIdle()

        viewModel.onPromptSubmitted()

        verify(newChatHintsUsage).onPromptSubmitted("tab-A", isNewChat = false)
    }

    @Test
    fun whenPromptSubmittedFromTheContextualSheetThenNewChatHintsUsageDoesNotCountIt() = runTest {
        val viewModel = createViewModel()
        viewModel.configureContextual(tabId = "tab-A")
        advanceUntilIdle()

        viewModel.onPromptSubmitted()

        verify(newChatHintsUsage).onPromptSubmitted("tab-A", isNewChat = false)
    }

    @Test
    fun whenSubmissionPixelsFireInANewDuckAiChatThenNewChatHintsPixelsGetTheFirstPrompt() = runTest {
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false)
        viewModel.setSelectedTool(Tool.IMAGE_GENERATION.rawValue)
        advanceUntilIdle()

        viewModel.fireSubmissionPixels(
            hasText = true,
            hasImageAttachment = true,
            hasFileAttachment = false,
            hasPastedText = false,
            addressBarEntryPoint = DuckChatEntryPoint.ADDRESS_BAR_PROMPT,
            submitMethod = InputSubmitMethod.BUTTON,
            isContextualEntry = false,
        )

        verify(newChatHintsPixels).onPromptSubmitted(
            tabId = "tab-A",
            isNewChat = true,
            hasImageAttachment = true,
            hasFileAttachment = false,
            selectedTool = "image_generation",
            modelSource = null,
        )
    }

    @Test
    fun whenSubmissionPixelsFireWithPastedTextThenPromptSubmittedCarriesIt() = runTest {
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false)
        advanceUntilIdle()

        viewModel.fireSubmissionPixels(
            hasText = false,
            hasImageAttachment = false,
            hasFileAttachment = false,
            hasPastedText = true,
            addressBarEntryPoint = DuckChatEntryPoint.ADDRESS_BAR_PROMPT,
            submitMethod = InputSubmitMethod.BUTTON,
            isContextualEntry = false,
        )

        verify(duckChatPixels).firePromptSubmitted(
            selectedTool = any(),
            modelId = anyOrNull(),
            reasoningEffort = anyOrNull(),
            hasImageAttachment = any(),
            hasFileAttachment = any(),
            hasPastedText = eq(true),
            hasText = any(),
            surface = any(),
            defaultMode = anyOrNull(),
            tabId = anyOrNull(),
            pageType = any(),
            addressBarEntryPoint = anyOrNull(),
            modelSource = anyOrNull(),
            browserMode = any(),
        )
    }

    @Test
    fun whenConfiguredThenNewChatsInTheTabAreTracked() = runTest {
        val viewModel = createViewModel()

        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false)
        advanceUntilIdle()

        verify(newChatHintsPixels).track(eq("tab-A"), any(), any())
    }

    @Test
    fun whenConfiguredInBrowserModeThenNewChatsInTheTabAreNotTracked() = runTest {
        val viewModel = createViewModel()

        viewModel.configure(tabId = "tab-A", isDuckAiMode = false, isBottom = false)
        advanceUntilIdle()

        verify(newChatHintsPixels, never()).track(any(), any(), any())
    }

    @Test
    fun whenSubmissionPixelsFireFromTheContextualSheetThenNewChatHintsPixelsAreToldItIsNotANewChat() = runTest {
        val viewModel = createViewModel()
        viewModel.configureContextual(tabId = "tab-A")
        advanceUntilIdle()

        viewModel.fireSubmissionPixels(
            hasText = true,
            hasImageAttachment = false,
            hasFileAttachment = false,
            hasPastedText = false,
            addressBarEntryPoint = DuckChatEntryPoint.ADDRESS_BAR_PROMPT,
            submitMethod = InputSubmitMethod.BUTTON,
            isContextualEntry = false,
        )

        verify(newChatHintsPixels).onPromptSubmitted(
            tabId = "tab-A",
            isNewChat = false,
            hasImageAttachment = false,
            hasFileAttachment = false,
            selectedTool = "none",
            modelSource = null,
        )
    }

    @Test
    fun whenExitModelChangeModeThenModelChangeModeClearedOnActiveTab() = runTest {
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false)
        advanceUntilIdle()
        showModelPickerEvents.tryEmit("tab-A")
        advanceUntilIdle()

        viewModel.exitModelChangeMode()

        assertFalse(nativeInputStateProvider.stateForTab("tab-A").value.modelChangeMode)
    }

    @Test
    fun whenPromptSubmittedDuringRecoveryThenSubmitChangeModelPromptSentPixelFired() = runTest {
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false)
        advanceUntilIdle()
        showModelPickerEvents.tryEmit("tab-A")
        advanceUntilIdle()

        viewModel.onPromptSubmitted()

        verify(duckChatPixels).fireSubmitChangeModelPromptSent(any())
    }

    @Test
    fun whenPromptSubmittedOutsideRecoveryThenSubmitChangeModelPromptSentPixelNotFired() = runTest {
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false)
        advanceUntilIdle()

        viewModel.onPromptSubmitted()

        verify(duckChatPixels, never()).fireSubmitChangeModelPromptSent(any())
    }

    @Test
    fun whenChatIdChangesThenSubmitEnabledResetsToTrue() = runTest {
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false)
        viewModel.setActiveChatId("chat-X")
        advanceUntilIdle()
        // Simulate the FE having disabled submit for the previous (unsupported-model) chat.
        nativeInputStatePublisher.update("tab-A") { it.copy(submitEnabled = false) }

        viewModel.setActiveChatId("new-chat")
        advanceUntilIdle()

        assertTrue(nativeInputStateProvider.stateForTab("tab-A").value.submitEnabled)
    }

    @Test
    fun whenSameChatIdReappliedThenSubmitEnabledPreserved() = runTest {
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false)
        viewModel.setActiveChatId("chat-X")
        advanceUntilIdle()
        // FE disabled submit for chat-X (unsupported model).
        nativeInputStatePublisher.update("tab-A") { it.copy(submitEnabled = false) }

        // Re-applying the same chatId (e.g. tab re-selection / widget re-attach) must not re-enable.
        viewModel.setActiveChatId("chat-X")
        advanceUntilIdle()

        assertFalse(nativeInputStateProvider.stateForTab("tab-A").value.submitEnabled)
    }

    @Test
    fun whenChatIdFlipsAndNewLookupInFlightThenGetSelectedModelIdFallsBackToGlobalNotPreviousChat() = runTest {
        // Warm transition: currentChat is still chat-A while _chatId is "chat-B" and the lookup
        // for chat-B is suspended. Submission must fall back to global rather than return chat-A's
        // model tagged to chat-B.
        whenever(modelManager.getSelectedModelId()).thenReturn("global-model")
        val modelStateFlow = MutableStateFlow(
            ModelState(
                models = listOf(
                    aiModel(id = "chat-A-model", supported = listOf(ReasoningEffort.NONE)),
                    aiModel(id = "chat-B-model", supported = listOf(ReasoningEffort.NONE)),
                ),
            ),
        )
        whenever(modelManager.modelState).thenReturn(modelStateFlow)
        whenever(duckAiChatStore.getChatById("chat-A")).thenReturn(
            DuckAiChat(chatId = "chat-A", title = "t", model = "chat-A-model", lastEdit = "now", pinned = false),
        )
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false)
        viewModel.setActiveChatId("chat-A")
        advanceUntilIdle()
        assertEquals("chat-A-model", viewModel.getSelectedModelId())

        val pending = CompletableDeferred<DuckAiChat?>()
        duckAiChatStore.stub {
            onBlocking { getChatById("chat-B") } doSuspendableAnswer { pending.await() }
        }
        viewModel.setActiveChatId("chat-B")
        advanceUntilIdle()

        // During the transition: currentChat is null, submission falls back to global.
        assertEquals("global-model", viewModel.getSelectedModelId())

        pending.complete(
            DuckAiChat(chatId = "chat-B", title = "t", model = "chat-B-model", lastEdit = "now", pinned = false),
        )
        advanceUntilIdle()
        assertEquals("chat-B-model", viewModel.getSelectedModelId())
    }

    @Test
    fun whenChatIdJustSetAndLookupInFlightThenSubmissionFallsBackToGlobal() = runTest {
        // setActiveChatId nulls currentChat synchronously and launches the lookup. During the in-
        // flight window, submission must fall back to global rather than return chat-A's data.
        whenever(modelManager.getSelectedModelId()).thenReturn("global-model")
        val modelStateFlow = MutableStateFlow(
            ModelState(models = listOf(aiModel(id = "chat-A-model", supported = listOf(ReasoningEffort.NONE)))),
        )
        whenever(modelManager.modelState).thenReturn(modelStateFlow)
        whenever(duckAiChatStore.getChatById("chat-A")).thenReturn(
            DuckAiChat(chatId = "chat-A", title = "t", model = "chat-A-model", lastEdit = "now", pinned = false),
        )
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false)
        viewModel.setActiveChatId("chat-A")
        advanceUntilIdle()
        assertEquals("chat-A-model", viewModel.getSelectedModelId())

        // Flip to chat-B without yielding — currentChat is now null, lookup is launched but unfinished.
        viewModel.setActiveChatId("chat-B")
        // Intentionally no advanceUntilIdle() here.

        assertEquals("global-model", viewModel.getSelectedModelId())
    }

    @Test
    fun whenChatIdNullThenGetSelectedModelIdReturnsGlobal() = runTest {
        whenever(modelManager.getSelectedModelId()).thenReturn("global-model")
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = false, isBottom = false)
        viewModel.setActiveChatId(null)
        advanceUntilIdle()

        assertEquals("global-model", viewModel.getSelectedModelId())
    }

    @Test
    fun whenNewChatModelPickedThenSubmissionUsesItAndOnlyThatTabCarriesIt() = runTest {
        modelStateFlow.value = pickableModels()
        whenever(modelManager.getSelectedModelId()).thenReturn("global-model")
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = true)

        viewModel.pickNewChatModel("picked-model")
        viewModel.pickNewChatReasoningMode(ReasoningMode.REASONING)

        assertEquals("picked-model", viewModel.getSelectedModelId())
        assertEquals("low", viewModel.getResolvedReasoningEffort())
        assertNull(nativeInputStateProvider.stateForTab("tab-B").value.newChatModelId)
        viewModel.configure(tabId = "tab-B", isDuckAiMode = true, isBottom = true)
        assertEquals("global-model", viewModel.getSelectedModelId())
    }

    @Test
    fun whenPromptSubmittedThenNewChatPickIsKeptUntilTheTabEntersAChat() = runTest {
        modelStateFlow.value = pickableModels()
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = true)
        viewModel.pickNewChatModel("picked-model")
        viewModel.pickNewChatReasoningMode(ReasoningMode.REASONING)

        viewModel.onPromptSubmitted()

        assertEquals("picked-model", nativeInputStateProvider.stateForTab("tab-A").value.newChatModelId)

        viewModel.setActiveChatId("chat-1")

        val state = nativeInputStateProvider.stateForTab("tab-A").value
        assertNull(state.newChatModelId)
        assertNull(state.newChatReasoningMode)
    }

    @Test
    fun whenPromptIsHandedOffThenNewChatPickIsCleared() = runTest {
        modelStateFlow.value = pickableModels()
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = false, isBottom = true)
        viewModel.pickNewChatModel("picked-model")
        viewModel.pickNewChatReasoningMode(ReasoningMode.REASONING)

        viewModel.storePendingPrompt("hello", modelId = "picked-model", reasoningEffort = "low")

        val state = nativeInputStateProvider.stateForTab("tab-A").value
        assertNull(state.newChatModelId)
        assertNull(state.newChatReasoningMode)
    }

    @Test
    fun whenTabHasAChatThenNewChatPickIsIgnoredOnSubmission() = runTest {
        modelStateFlow.value = pickableModels()
        whenever(modelManager.getSelectedModelId()).thenReturn("global-model")
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = true)
        viewModel.pickNewChatModel("picked-model")

        viewModel.setActiveChatId("missing-chat")
        advanceUntilIdle()

        assertEquals("global-model", viewModel.getSelectedModelId())
    }

    @Test
    fun whenResetModelForNewChatsAndFooterSwitchesModelInNewChatThenTabPickIsWritten() = runTest {
        duckChatFeature.resetModelForNewChats().setRawStoredState(Toggle.State(enable = true))
        modelStateFlow.value = pickableModels()
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = true)

        viewModel.selectModelById("picked-model")
        advanceUntilIdle()

        assertEquals("picked-model", nativeInputStateProvider.stateForTab("tab-A").value.newChatModelId)
        verify(modelManager, never()).selectModel(any())
    }

    @Test
    fun whenFooterSwitchesModelWithResetOffThenGlobalSelectionChangesAndNoTabPick() = runTest {
        modelStateFlow.value = pickableModels()
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = true)

        viewModel.selectModelById("picked-model")
        advanceUntilIdle()

        assertNull(nativeInputStateProvider.stateForTab("tab-A").value.newChatModelId)
        verify(modelManager).selectModel(pickableModels().models.last())
    }

    @Test
    fun whenResetModelForNewChatsAndImageGenerationLaunchOnAModelWithoutItThenTabPicksAnImageModel() = runTest {
        duckChatFeature.resetModelForNewChats().setRawStoredState(Toggle.State(enable = true))
        val imageModel = aiModel(id = "image-model", supported = emptyList()).copy(supportedTools = listOf(Tool.IMAGE_GENERATION))
        modelStateFlow.value = pickableModels().let { it.copy(models = it.models + imageModel) }
        whenever(modelManager.ensureImageCapableModelSelected()).thenReturn(true)
        val viewModel = createViewModel()

        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = true, launch = DuckChatLaunch.ImageGeneration())
        advanceUntilIdle()

        assertEquals("image-model", nativeInputStateProvider.stateForTab("tab-A").value.newChatModelId)
        assertEquals(Tool.IMAGE_GENERATION.rawValue, nativeInputStateProvider.stateForTab("tab-A").value.selectedTool)
    }

    @Test
    fun whenResetModelForNewChatsAndImageGenerationLaunchOnAnImageModelThenNoTabPick() = runTest {
        duckChatFeature.resetModelForNewChats().setRawStoredState(Toggle.State(enable = true))
        val imageModel = aiModel(id = "global-model", supported = emptyList()).copy(supportedTools = listOf(Tool.IMAGE_GENERATION))
        modelStateFlow.value = ModelState(models = listOf(imageModel), selectedModelId = "global-model")
        whenever(modelManager.ensureImageCapableModelSelected()).thenReturn(true)
        val viewModel = createViewModel()

        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = true, launch = DuckChatLaunch.ImageGeneration())
        advanceUntilIdle()

        assertNull(nativeInputStateProvider.stateForTab("tab-A").value.newChatModelId)
        assertEquals(Tool.IMAGE_GENERATION.rawValue, nativeInputStateProvider.stateForTab("tab-A").value.selectedTool)
    }

    @Test
    fun whenConfiguredWithOverrideModelThenTabPicksIt() = runTest {
        modelStateFlow.value = pickableModels()
        val viewModel = createViewModel()

        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = true, launch = DuckChatLaunch.Open(overrideModelId = "picked-model"))

        assertEquals("picked-model", viewModel.getSelectedModelId())
    }

    private fun pickableModels() = ModelState(
        models = listOf(
            aiModel(id = "global-model", supported = listOf(ReasoningEffort.NONE)),
            aiModel(id = "picked-model", supported = listOf(ReasoningEffort.NONE, ReasoningEffort.LOW)),
        ),
        selectedModelId = "global-model",
    )

    @Test
    fun whenChatHasReasoningModeThenGetResolvedReasoningEffortMatchesChatsMode() = runTest {
        val modelStateFlow = MutableStateFlow(
            ModelState(
                models = listOf(
                    aiModel(id = "chat-model", supported = listOf(ReasoningEffort.NONE, ReasoningEffort.LOW)),
                ),
            ),
        )
        whenever(modelManager.modelState).thenReturn(modelStateFlow)
        whenever(duckAiChatStore.getChatById("chat-1")).thenReturn(
            DuckAiChat(
                chatId = "chat-1",
                title = "t",
                model = "chat-model",
                lastEdit = "now",
                pinned = false,
                reasoningMode = ReasoningMode.REASONING.rawValue,
            ),
        )
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false)
        viewModel.setActiveChatId("chat-1")
        advanceUntilIdle()

        assertEquals(ReasoningEffort.LOW.rawValue, viewModel.getResolvedReasoningEffort())
    }

    @Test
    fun whenChatStoredModeIsGatedForCurrentTierThenGetResolvedReasoningEffortFallsBackToAccessible() = runTest {
        // Chat was saved with extended_reasoning (PRO-only on this model). Current user is FREE.
        // Submission must NOT send the gated effort; it must fall back to the first accessible mode's
        // effort — mirroring what the picker UI shows via resolveMode's accessibility filter.
        val gatedModel = AIChatModel(
            id = "chat-model",
            name = "chat-model",
            displayName = "chat-model",
            shortName = "chat-model",
            accessTier = listOf("free", "plus", "pro"),
            isAccessible = true,
            supportedReasoningEfforts = listOf(ReasoningEffort.NONE, ReasoningEffort.LOW, ReasoningEffort.MEDIUM),
            reasoningEffortAccess = listOf(
                ReasoningEffortAccess(effort = ReasoningEffort.NONE, accessTier = listOf("free", "plus", "pro"), isAccessible = true),
                ReasoningEffortAccess(effort = ReasoningEffort.LOW, accessTier = listOf("free", "plus", "pro"), isAccessible = true),
                ReasoningEffortAccess(effort = ReasoningEffort.MEDIUM, accessTier = listOf("pro"), isAccessible = false),
            ),
        )
        val modelStateFlow = MutableStateFlow(ModelState(models = listOf(gatedModel)))
        whenever(modelManager.modelState).thenReturn(modelStateFlow)
        whenever(duckAiChatStore.getChatById("chat-1")).thenReturn(
            DuckAiChat(
                chatId = "chat-1",
                title = "t",
                model = "chat-model",
                lastEdit = "now",
                pinned = false,
                reasoningMode = ReasoningMode.EXTENDED_REASONING.rawValue,
            ),
        )
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false)
        viewModel.setActiveChatId("chat-1")
        advanceUntilIdle()

        // FAST is the first accessible mode (effort NONE). MEDIUM (extended_reasoning) is gated.
        assertEquals(ReasoningEffort.NONE.rawValue, viewModel.getResolvedReasoningEffort())
    }

    @Test
    fun whenChatScopedReasoningModeSetThenGetResolvedReasoningEffortOverridesChatStoredMode() = runTest {
        val modelStateFlow = MutableStateFlow(
            ModelState(
                models = listOf(
                    aiModel(id = "chat-model", supported = listOf(ReasoningEffort.NONE, ReasoningEffort.LOW)),
                ),
            ),
        )
        whenever(modelManager.modelState).thenReturn(modelStateFlow)
        whenever(duckAiChatStore.getChatById("chat-1")).thenReturn(
            DuckAiChat(
                chatId = "chat-1",
                title = "t",
                model = "chat-model",
                lastEdit = "now",
                pinned = false,
                reasoningMode = ReasoningMode.FAST.rawValue,
            ),
        )
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false)
        viewModel.setActiveChatId("chat-1")
        advanceUntilIdle()
        modelStateFlow.value = modelStateFlow.value.copy(chatScopedReasoningMode = ReasoningMode.REASONING)

        assertEquals(ReasoningEffort.LOW.rawValue, viewModel.getResolvedReasoningEffort())
    }

    // endregion

    // region tab-switch chatId clear

    @Test
    fun whenChatIdChangesThenChatScopedReasoningModeIsClearedOnManager() = runTest {
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false)
        viewModel.setActiveChatId("chat-X")
        advanceUntilIdle()
        // Manager's setter is called every time _chatId emits (including the initial null on configure
        // and the chat-X value). Reset verification to focus on the chatId-Y transition.
        clearInvocations(modelManager)

        viewModel.setActiveChatId("chat-Y")
        advanceUntilIdle()

        verify(modelManager).setChatScopedReasoningMode(null)
    }

    private fun aiModel(id: String, supported: List<ReasoningEffort>): AIChatModel = AIChatModel(
        id = id,
        name = id,
        displayName = id,
        shortName = id,
        accessTier = listOf("free", "plus", "pro"),
        isAccessible = true,
        supportedReasoningEfforts = supported,
    )

    // endregion

    @Test
    fun whenNoTabIsActiveThenGetSelectedToolReturnsNull() = runTest {
        val freshViewModel = createViewModel()

        assertNull(freshViewModel.getSelectedTool())
    }

    @Test
    fun whenSelectedToolWasPublishedThenGetSelectedToolReturnsIt() = runTest {
        val tabId = "tab-A"
        val viewModel = createViewModel()
        viewModel.configure(tabId = tabId, isDuckAiMode = false, isBottom = false)
        advanceUntilIdle()
        viewModel.setSelectedTool("WEB_SEARCH")

        assertEquals("WEB_SEARCH", viewModel.getSelectedTool())
    }

    @Test
    fun whenSelectedToolClearedThenGetSelectedToolReturnsNull() = runTest {
        val tabId = "tab-A"
        val viewModel = createViewModel()
        viewModel.configure(tabId = tabId, isDuckAiMode = false, isBottom = false)
        advanceUntilIdle()
        viewModel.setSelectedTool("WEB_SEARCH")
        viewModel.setSelectedTool(null)

        assertNull(viewModel.getSelectedTool())
    }

    @Test
    fun whenStorePendingPromptWithSelectedToolThenForwardsTool() = runTest {
        val viewModel = createViewModel(plugins = emptyList())

        viewModel.storePendingPrompt("hello", "model-1", null, selectedTool = "GenerateImage")

        verify(pendingNativePromptStore).store("hello", "model-1", null, "GenerateImage", emptyList(), emptyList())
    }

    private fun fakePlugin(containerId: Int): NativeInputPlugin {
        return object : NativeInputPlugin {
            override val containerId: Int = containerId
            override fun createView(context: Context, host: NativeInputHost): View = View(context)
        }
    }

    // region fetchChatTabSuggestions

    @Test
    fun whenFetchChatTabSuggestionsThenReturnsBothFetchResults() = runTest {
        val chat = ChatSuggestion(chatId = "id", title = "t", lastEdit = LocalDateTime.now(), pinned = false)
        val url = AutoCompleteBookmarkSuggestion(phrase = "ddg", title = "DDG", url = "https://duckduckgo.com")
        whenever(autoCompleteSettings.autoCompleteSuggestionsEnabled).thenReturn(true)
        whenever(chatSuggestionsReader.fetchSuggestions("query")).thenReturn(listOf(chat))
        whenever(autoComplete.autoComplete("query")).thenReturn(flowOf(AutoCompleteResult("query", listOf(url))))

        val result = testee.fetchChatTabSuggestions(query = "query", chatSuggestionsEnabled = true)

        assertEquals(listOf(chat), result.chatHistory)
        assertEquals(listOf(url), result.urlSuggestions.suggestions)
    }

    @Test
    fun whenChatSuggestionsDisabledThenChatHistoryEmpty() = runTest {
        whenever(autoCompleteSettings.autoCompleteSuggestionsEnabled).thenReturn(true)
        whenever(autoComplete.autoComplete(any())).thenReturn(flowOf(AutoCompleteResult("q", emptyList())))

        val result = testee.fetchChatTabSuggestions(query = "q", chatSuggestionsEnabled = false)

        assertTrue(result.chatHistory.isEmpty())
    }

    @Test
    fun whenAutoCompleteSettingDisabledThenUrlSuggestionsEmpty() = runTest {
        whenever(autoCompleteSettings.autoCompleteSuggestionsEnabled).thenReturn(false)
        whenever(chatSuggestionsReader.fetchSuggestions(any())).thenReturn(emptyList())

        val result = testee.fetchChatTabSuggestions(query = "q", chatSuggestionsEnabled = true)

        assertTrue(result.urlSuggestions.suggestions.isEmpty())
    }

    @Test
    fun whenQueryEmptyThenUrlSuggestionsEmpty() = runTest {
        whenever(autoCompleteSettings.autoCompleteSuggestionsEnabled).thenReturn(true)
        whenever(chatSuggestionsReader.fetchSuggestions(any())).thenReturn(emptyList())

        val result = testee.fetchChatTabSuggestions(query = "", chatSuggestionsEnabled = true)

        assertTrue(result.urlSuggestions.suggestions.isEmpty())
    }

    @Test
    fun whenAutoCompleteFetchFailsThenUrlSuggestionsEmpty() = runTest {
        whenever(autoCompleteSettings.autoCompleteSuggestionsEnabled).thenReturn(true)
        whenever(chatSuggestionsReader.fetchSuggestions(any())).thenReturn(emptyList())
        whenever(autoComplete.autoComplete("q")).thenThrow(RuntimeException("boom"))

        val result = testee.fetchChatTabSuggestions(query = "q", chatSuggestionsEnabled = true)

        assertTrue(result.urlSuggestions.suggestions.isEmpty())
    }

    @Test
    fun whenChatHistoryFetchFailsThenChatHistoryEmpty() = runTest {
        whenever(autoCompleteSettings.autoCompleteSuggestionsEnabled).thenReturn(false)
        whenever(chatSuggestionsReader.fetchSuggestions(any())).thenAnswer { throw RuntimeException("boom") }

        val result = testee.fetchChatTabSuggestions(query = "q", chatSuggestionsEnabled = true)

        assertTrue(result.chatHistory.isEmpty())
    }

    @Test
    fun whenFetchChatTabSuggestionsThenFiltersOutDisallowedTypes() = runTest {
        // Three allowed types kept under the default maxUrlSuggestions cap (3) so this test
        // exercises the filter without conflating with the cap (covered separately below).
        val bookmark = AutoCompleteBookmarkSuggestion(phrase = "b", title = "B", url = "https://b")
        val switchToTab = AutoCompleteSwitchToTabSuggestion(phrase = "s", title = "S", url = "https://s", tabId = "1")
        val historyUrl = AutoCompleteHistorySuggestion(phrase = "h", title = "H", url = "https://h", isAllowedInTopHits = true)
        val phraseSearchSuggestion = AutoCompleteSearchSuggestion(phrase = "phrase", isUrl = false, isAllowedInTopHits = true)
        val historySearchSuggestion = AutoCompleteHistorySearchSuggestion(phrase = "hs", isAllowedInTopHits = true)
        val rawSuggestions = listOf(bookmark, switchToTab, historyUrl, phraseSearchSuggestion, historySearchSuggestion)

        whenever(autoCompleteSettings.autoCompleteSuggestionsEnabled).thenReturn(true)
        whenever(chatSuggestionsReader.fetchSuggestions(any())).thenReturn(emptyList())
        whenever(autoComplete.autoComplete("q")).thenReturn(flowOf(AutoCompleteResult("q", rawSuggestions)))

        val result = testee.fetchChatTabSuggestions(query = "q", chatSuggestionsEnabled = true)

        // search-phrase and history-search are filtered out; bookmark, switch-to-tab, and history-url remain.
        assertEquals(listOf(bookmark, switchToTab, historyUrl), result.urlSuggestions.suggestions)
    }

    @Test
    fun whenFetchChatTabSuggestionsThenSearchSuggestionMarkedAsUrlIsAllowed() = runTest {
        val searchAsUrl = AutoCompleteSearchSuggestion(phrase = "https://x", isUrl = true, isAllowedInTopHits = true)
        whenever(autoCompleteSettings.autoCompleteSuggestionsEnabled).thenReturn(true)
        whenever(chatSuggestionsReader.fetchSuggestions(any())).thenReturn(emptyList())
        whenever(autoComplete.autoComplete("q")).thenReturn(flowOf(AutoCompleteResult("q", listOf(searchAsUrl))))

        val result = testee.fetchChatTabSuggestions(query = "q", chatSuggestionsEnabled = true)

        assertEquals(listOf(searchAsUrl), result.urlSuggestions.suggestions)
    }

    @Test
    fun whenFetchChatTabSuggestionsThenAppliesMaxUrlSuggestionsCap() = runTest {
        // Default cap from DuckAiChatHistoryFeature is 3.
        val urls = (1..10).map {
            AutoCompleteBookmarkSuggestion(phrase = "p$it", title = "t$it", url = "https://x$it")
        }
        whenever(autoCompleteSettings.autoCompleteSuggestionsEnabled).thenReturn(true)
        whenever(chatSuggestionsReader.fetchSuggestions(any())).thenReturn(emptyList())
        whenever(autoComplete.autoComplete("q")).thenReturn(flowOf(AutoCompleteResult("q", urls)))

        val result = testee.fetchChatTabSuggestions(query = "q", chatSuggestionsEnabled = true)

        assertEquals(3, result.urlSuggestions.suggestions.size)
        assertEquals(urls.take(3), result.urlSuggestions.suggestions)
    }

    // endregion

    // region fireChatUrlSuggestionPixel

    @Test
    fun whenFireChatUrlSuggestionPixelThenFiresWithLastChatUrlListAndExperimentalFlag() = runTest {
        val url = AutoCompleteBookmarkSuggestion(phrase = "u", title = "U", url = "https://u")
        whenever(autoCompleteSettings.autoCompleteSuggestionsEnabled).thenReturn(true)
        whenever(chatSuggestionsReader.fetchSuggestions(any())).thenReturn(emptyList())
        whenever(autoComplete.autoComplete("q")).thenReturn(flowOf(AutoCompleteResult("q", listOf(url))))
        // Drive a fetch first so lastChatUrlSuggestions is populated.
        testee.fetchChatTabSuggestions(query = "q", chatSuggestionsEnabled = true)

        testee.fireChatUrlSuggestionPixel(url)

        verify(autoComplete).fireAutocompletePixel(eq(listOf(url)), eq(url), experimentalInputScreen = eq(true), duckAiSurface = eq(true))
    }

    @Test
    fun whenFireChatUrlSuggestionPixelWithoutPriorFetchThenFiresWithEmptyList() = runTest {
        val url = AutoCompleteBookmarkSuggestion(phrase = "u", title = "U", url = "https://u")

        testee.fireChatUrlSuggestionPixel(url)

        verify(autoComplete).fireAutocompletePixel(eq(emptyList()), eq(url), experimentalInputScreen = eq(true), duckAiSurface = eq(true))
    }

    @Test
    fun whenCancelChatSuggestionsThenLastChatUrlListIsReset() = runTest {
        val url = AutoCompleteBookmarkSuggestion(phrase = "u", title = "U", url = "https://u")
        whenever(autoCompleteSettings.autoCompleteSuggestionsEnabled).thenReturn(true)
        whenever(chatSuggestionsReader.fetchSuggestions(any())).thenReturn(emptyList())
        whenever(autoComplete.autoComplete("q")).thenReturn(flowOf(AutoCompleteResult("q", listOf(url))))
        testee.fetchChatTabSuggestions(query = "q", chatSuggestionsEnabled = true)

        testee.cancelChatSuggestions()
        testee.fireChatUrlSuggestionPixel(url)

        verify(autoComplete).fireAutocompletePixel(eq(emptyList()), eq(url), experimentalInputScreen = eq(true), duckAiSurface = eq(true))
    }

    // endregion

    // region publisher.update preserves plugin-owned fields

    @Test
    fun whenWidgetVmPublishesThenPluginOwnedSelectedToolIsPreserved() = runTest {
        val tabId = "tab-A"
        // Plugin writes selectedTool first (via the publisher interface of the same store)
        nativeInputStatePublisher.update(tabId) { it.copy(selectedTool = "WEB_SEARCH") }

        // Widget VM configures and triggers its publish loop
        val viewModel = createViewModel()
        viewModel.configure(tabId = tabId, isDuckAiMode = false, isBottom = false)

        // Allow the combine to emit and the publish loop to run
        advanceUntilIdle()

        // selectedTool must survive the widget VM's update
        assertEquals("WEB_SEARCH", nativeInputStateProvider.stateForTab(tabId).value.selectedTool)
    }

    // endregion

    // region setSelectedTool

    @Test
    fun whenSetSelectedToolThenPublisherUpdatesSelectedToolForActiveTab() = runTest {
        val tabId = "tab-A"
        testee.configure(tabId = tabId, isDuckAiMode = false, isBottom = false)
        advanceUntilIdle()

        testee.setSelectedTool("WEB_SEARCH")

        assertEquals("WEB_SEARCH", nativeInputStateProvider.stateForTab(tabId).value.selectedTool)
    }

    @Test
    fun whenSetSelectedToolWithNullThenPublisherClearsSelectedTool() = runTest {
        val tabId = "tab-A"
        testee.configure(tabId = tabId, isDuckAiMode = false, isBottom = false)
        advanceUntilIdle()
        testee.setSelectedTool("WEB_SEARCH")

        testee.setSelectedTool(null)

        assertNull(nativeInputStateProvider.stateForTab(tabId).value.selectedTool)
    }

    @Test
    fun whenSetSelectedToolAndNoActiveTabThenNothingHappens() = runTest {
        val freshViewModel = createViewModel()

        freshViewModel.setSelectedTool("WEB_SEARCH")

        // No active tab → no publisher write. Sample an arbitrary tab to confirm.
        assertNull(nativeInputStateProvider.stateForTab("any-tab").value.selectedTool)
    }

    // endregion

    // region setActiveChatId

    @Test
    fun whenSetActiveChatIdThenPublisherUpdatesChatIdForActiveTab() = runTest {
        val tabId = "tab-A"
        testee.configure(tabId = tabId, isDuckAiMode = false, isBottom = false)
        testee.setActiveChatId("chat-123")
        advanceUntilIdle()

        assertEquals("chat-123", nativeInputStateProvider.stateForTab(tabId).value.chatId)
    }

    @Test
    fun whenSetActiveChatIdWithNullThenPublisherClearsChatId() = runTest {
        val tabId = "tab-A"
        testee.configure(tabId = tabId, isDuckAiMode = false, isBottom = false)
        testee.setActiveChatId("chat-123")
        advanceUntilIdle()

        testee.setActiveChatId(null)
        advanceUntilIdle()

        assertNull(nativeInputStateProvider.stateForTab(tabId).value.chatId)
    }

    @Test
    fun whenSetActiveChatIdBeforeConfigureThenChatIdIsBufferedAndPublishedOnConfigure() = runTest {
        // Defensive: setActiveChatId fires before activeTabId is set. The pending value must be
        // replayed once configure runs.
        val freshViewModel = createViewModel()

        freshViewModel.setActiveChatId("chat-123")
        advanceUntilIdle()

        freshViewModel.configure(tabId = "tab-A", isDuckAiMode = false, isBottom = false)
        advanceUntilIdle()

        assertEquals("chat-123", nativeInputStateProvider.stateForTab("tab-A").value.chatId)
    }

    @Test
    fun whenSetActiveChatIdThenStateExposesChatId() = runTest {
        val tabId = "tab-A"
        testee.configure(tabId = tabId, isDuckAiMode = true, isBottom = false)
        advanceUntilIdle()

        assertNull(testee.state.first().chatId)

        testee.setActiveChatId("chat-123")
        advanceUntilIdle()

        assertEquals("chat-123", testee.state.first { it.chatId != null }.chatId)
    }

    @Test
    fun whenSetActiveChatIdWithNullThenStateClearsChatId() = runTest {
        val tabId = "tab-A"
        testee.configure(tabId = tabId, isDuckAiMode = true, isBottom = false)
        testee.setActiveChatId("chat-123")
        advanceUntilIdle()
        assertEquals("chat-123", testee.state.first { it.chatId != null }.chatId)

        testee.setActiveChatId(null)
        advanceUntilIdle()

        assertNull(testee.state.first().chatId)
    }

    // endregion

    // region fireChatHistorySelectedPixel

    @Test
    fun whenFireChatHistorySelectedPixelPinnedThenFiresPinnedPixels() {
        testee.fireChatHistorySelectedPixel(pinned = true)

        verify(pixel).fire(DuckChatPixelName.DUCK_CHAT_RECENT_CHAT_SELECTED_PINNED_COUNT)
        verify(pixel).fire(DuckChatPixelName.DUCK_CHAT_RECENT_CHAT_SELECTED_PINNED_DAILY, type = Daily())
        verify(pixel, never()).fire(DuckChatPixelName.DUCK_CHAT_RECENT_CHAT_SELECTED_COUNT)
        verify(pixel, never()).fire(DuckChatPixelName.DUCK_CHAT_RECENT_CHAT_SELECTED_DAILY, type = Daily())
    }

    @Test
    fun whenFireChatHistorySelectedPixelNotPinnedThenFiresRegularPixels() {
        testee.fireChatHistorySelectedPixel(pinned = false)

        verify(pixel).fire(DuckChatPixelName.DUCK_CHAT_RECENT_CHAT_SELECTED_COUNT)
        verify(pixel).fire(DuckChatPixelName.DUCK_CHAT_RECENT_CHAT_SELECTED_DAILY, type = Daily())
        verify(pixel, never()).fire(DuckChatPixelName.DUCK_CHAT_RECENT_CHAT_SELECTED_PINNED_COUNT)
        verify(pixel, never()).fire(DuckChatPixelName.DUCK_CHAT_RECENT_CHAT_SELECTED_PINNED_DAILY, type = Daily())
        verify(duckChatPixels).fireDuckAiChatHistorySuggestionClicked()
    }

    // endregion

    // region fireRecentChatDeleteButtonTappedPixel

    @Test
    fun whenFireRecentChatDeleteButtonTappedPixelThenDelegatesToDuckChatPixels() {
        testee.fireRecentChatDeleteButtonTappedPixel()

        verify(duckChatPixels).fireRecentChatDeleteButtonTapped()
    }

    @Test
    fun whenFireRecentChatDeleteConfirmedPixelThenDelegatesToDuckChatPixels() {
        testee.fireRecentChatDeleteConfirmedPixel()

        verify(duckChatPixels).fireRecentChatDeleteConfirmed()
    }

    @Test
    fun whenFireRecentChatDeleteCancelledPixelThenDelegatesToDuckChatPixels() {
        testee.fireRecentChatDeleteCancelledPixel()

        verify(duckChatPixels).fireRecentChatDeleteCancelled()
    }

    // endregion

    // region duckai autocomplete-family pixels

    @Test
    fun whenFireDuckAiSearchForQuerySubmittedPixelThenFiresSearchDuckDuckGoPixel() {
        testee.fireDuckAiSearchForQuerySubmittedPixel()

        verify(duckChatPixels).fireDuckAiSearchDuckDuckGoSuggestionClicked()
    }

    // endregion

    // region setToggleSelection

    @Test
    fun whenSetToggleSelectionThenStateReflectsTheSelection() = runTest {
        testee.setToggleSelection(NativeInputState.ToggleSelection.DUCK_AI)

        val emitted = testee.state.first()

        assertEquals(NativeInputState.ToggleSelection.DUCK_AI, emitted.toggleSelection)
    }

    @Test
    fun whenConfigureCalledThenToggleSelectionFallsBackToContextDefault() = runTest {
        testee.setToggleSelection(NativeInputState.ToggleSelection.DUCK_AI)
        testee.state.first { it.toggleSelection == NativeInputState.ToggleSelection.DUCK_AI }

        testee.configure(tabId = "test-tab", isDuckAiMode = false, isBottom = false)

        val emitted = testee.state.first()
        assertEquals(NativeInputState.ToggleSelection.SEARCH, emitted.toggleSelection)
    }

    // endregion

    // region fireSubmissionPixels

    @Test
    fun whenSearchSubmittedWithVisibleToggleThenResolvedDefaultModeIsPassedToPixels() = runTest {
        setIsEnabled(true)
        inputScreenUserSettingFlow.value = true
        whenever(duckChatInternal.resolvedTogglePosition()).thenReturn(NativeInputState.ToggleSelection.SEARCH)
        advanceUntilIdle()

        testee.fireOmnibarQuerySubmitted("query")

        verify(duckChatPixels).fireOmnibarQuerySubmitted("query", NativeInputState.ToggleSelection.SEARCH)
    }

    @Test
    fun whenSearchSubmittedOutsideBrowserContextThenDefaultModeIsOmitted() = runTest {
        setIsEnabled(true)
        inputScreenUserSettingFlow.value = true
        whenever(duckChatInternal.resolvedTogglePosition()).thenReturn(NativeInputState.ToggleSelection.SEARCH)
        testee.configure(tabId = "test-tab", isDuckAiMode = true, isBottom = false)
        advanceUntilIdle()

        testee.fireOmnibarQuerySubmitted("query")

        verify(duckChatPixels).fireOmnibarQuerySubmitted("query", null)
    }

    @Test
    fun whenImageGenerationToolSelectedThenFiresPromptSubmittedAndImageGenerationSubmitted() = runTest {
        val tabId = "tab-A"
        whenever(modelManager.getSelectedModelId()).thenReturn("model-1")
        whenever(modelManager.getResolvedReasoningEffort()).thenReturn("fast")
        val viewModel = createViewModel()
        viewModel.configure(tabId = tabId, isDuckAiMode = true, isBottom = false)
        advanceUntilIdle()
        viewModel.setSelectedTool(Tool.IMAGE_GENERATION.rawValue)

        viewModel.fireSubmissionPixels(
            hasText = true,
            hasImageAttachment = true,
            hasFileAttachment = false,
            hasPastedText = false,
            addressBarEntryPoint = DuckChatEntryPoint.ADDRESS_BAR_PROMPT,
            submitMethod = InputSubmitMethod.BUTTON,
            isContextualEntry = false,
        )

        verify(duckChatPixels).firePromptSubmitted(
            selectedTool = "image_generation",
            modelId = "model-1",
            reasoningEffort = "fast",
            hasImageAttachment = true,
            hasFileAttachment = false,
            hasPastedText = false,
            hasText = true,
            surface = DuckChatPixelSurface.DUCK_AI,
            defaultMode = null,
            tabId = tabId,
            pageType = DuckChatPixelPageType.DUCK_AI,
            addressBarEntryPoint = DuckChatEntryPoint.ADDRESS_BAR_PROMPT,
            modelSource = null,
            browserMode = BrowserMode.REGULAR,
        )
        verify(duckChatPixels).fireImageGenerationSubmitted(any())
        verify(duckChatPixels, never()).fireWebSearchSubmitted(any())
    }

    @Test
    fun whenPromptSubmittedInFireModeThenPromptSubmittedPixelReportsFireMode() = runTest {
        whenever(termsRepository.observeTermsAccepted(BrowserMode.FIRE)).thenReturn(termsAccepted)
        val viewModel = createViewModel(browserMode = BrowserMode.FIRE)
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false)
        advanceUntilIdle()

        viewModel.fireSubmissionPixels(
            hasText = true,
            hasImageAttachment = false,
            hasFileAttachment = false,
            hasPastedText = false,
            addressBarEntryPoint = DuckChatEntryPoint.ADDRESS_BAR_PROMPT,
            submitMethod = InputSubmitMethod.BUTTON,
            isContextualEntry = false,
        )

        verify(duckChatPixels).firePromptSubmitted(
            selectedTool = any(),
            modelId = anyOrNull(),
            reasoningEffort = anyOrNull(),
            hasImageAttachment = any(),
            hasFileAttachment = any(),
            hasPastedText = any(),
            hasText = any(),
            surface = any(),
            defaultMode = anyOrNull(),
            tabId = anyOrNull(),
            pageType = any(),
            addressBarEntryPoint = anyOrNull(),
            modelSource = anyOrNull(),
            browserMode = eq(BrowserMode.FIRE),
        )
    }

    @Test
    fun whenPromptSubmittedInDuckAiTabThenResponseWaitGetsTabModeEffortAndTool() = runTest {
        whenever(modelManager.getResolvedReasoningEffort()).thenReturn("medium")
        whenever(termsRepository.observeTermsAccepted(BrowserMode.FIRE)).thenReturn(termsAccepted)
        val viewModel = createViewModel(browserMode = BrowserMode.FIRE)
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false)
        advanceUntilIdle()
        viewModel.setSelectedTool(Tool.IMAGE_GENERATION.rawValue)

        viewModel.fireSubmissionPixels(
            hasText = true,
            hasImageAttachment = false,
            hasFileAttachment = false,
            hasPastedText = false,
            addressBarEntryPoint = DuckChatEntryPoint.ADDRESS_BAR_PROMPT,
            submitMethod = InputSubmitMethod.BUTTON,
            isContextualEntry = false,
        )

        verify(responseWaitWideEvent).onNativePromptSubmitted("tab-A", BrowserMode.FIRE, "medium", Tool.IMAGE_GENERATION.rawValue)
        verify(pendingResponseTracker).onNativePromptSubmitted("tab-A", BrowserMode.FIRE)
    }

    @Test
    fun whenPromptSubmittedFromAddressBarThenResponseWaitIsNotCalled() = runTest {
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = false, isBottom = false)
        advanceUntilIdle()

        viewModel.fireSubmissionPixels(
            hasText = true,
            hasImageAttachment = false,
            hasFileAttachment = false,
            hasPastedText = false,
            addressBarEntryPoint = DuckChatEntryPoint.ADDRESS_BAR_PROMPT,
            submitMethod = InputSubmitMethod.BUTTON,
            isContextualEntry = false,
        )

        verifyNoInteractions(responseWaitWideEvent)
        verifyNoInteractions(pendingResponseTracker)
    }

    @Test
    fun whenEditedPromptSubmittedThenResponseWaitIsNotCalled() = runTest {
        val viewModel = createViewModel()
        viewModel.configureForEdit(sessionId = "session-1")
        advanceUntilIdle()

        viewModel.fireSubmissionPixels(
            hasText = true,
            hasImageAttachment = false,
            hasFileAttachment = false,
            hasPastedText = false,
            addressBarEntryPoint = DuckChatEntryPoint.ADDRESS_BAR_PROMPT,
            submitMethod = InputSubmitMethod.BUTTON,
            isContextualEntry = false,
        )
        viewModel.fireStopGenerationTapped()

        verifyNoInteractions(responseWaitWideEvent)
        verifyNoInteractions(pendingResponseTracker)
    }

    @Test
    fun whenStopTappedInDuckAiTabThenResponseWaitGetsOnStopTapped() = runTest {
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false)
        advanceUntilIdle()

        viewModel.fireStopGenerationTapped()

        verify(responseWaitWideEvent).onStopTapped("tab-A")
        verify(pendingResponseTracker).onStopTapped("tab-A")
    }

    @Test
    fun whenNoToolSelectedThenFiresPromptSubmittedWithNoneAndNoPerToolPixel() = runTest {
        val tabId = "tab-A"
        whenever(modelManager.getSelectedModelId()).thenReturn("model-1")
        whenever(modelManager.getResolvedReasoningEffort()).thenReturn("fast")
        val viewModel = createViewModel()
        viewModel.configure(tabId = tabId, isDuckAiMode = true, isBottom = false)
        advanceUntilIdle()

        viewModel.fireSubmissionPixels(
            hasText = true,
            hasImageAttachment = false,
            hasFileAttachment = false,
            hasPastedText = false,
            addressBarEntryPoint = DuckChatEntryPoint.ADDRESS_BAR_PROMPT,
            submitMethod = InputSubmitMethod.BUTTON,
            isContextualEntry = false,
        )

        verify(duckChatPixels).firePromptSubmitted(
            selectedTool = "none",
            modelId = "model-1",
            reasoningEffort = "fast",
            hasImageAttachment = false,
            hasFileAttachment = false,
            hasPastedText = false,
            hasText = true,
            surface = DuckChatPixelSurface.DUCK_AI,
            defaultMode = null,
            tabId = tabId,
            pageType = DuckChatPixelPageType.DUCK_AI,
            addressBarEntryPoint = DuckChatEntryPoint.ADDRESS_BAR_PROMPT,
            modelSource = null,
            browserMode = BrowserMode.REGULAR,
        )
        verify(duckChatPixels, never()).fireImageGenerationSubmitted(any())
        verify(duckChatPixels, never()).fireWebSearchSubmitted(any())
    }

    @Test
    fun whenPromptSubmittedFromAddressBarThenResolvedDefaultModeIsPassedToPixels() = runTest {
        setIsEnabled(true)
        inputScreenUserSettingFlow.value = true
        whenever(duckChatInternal.resolvedTogglePosition()).thenReturn(NativeInputState.ToggleSelection.SEARCH)
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = false, isBottom = false)
        advanceUntilIdle()

        viewModel.fireSubmissionPixels(
            hasText = true,
            hasImageAttachment = false,
            hasFileAttachment = false,
            hasPastedText = false,
            addressBarEntryPoint = DuckChatEntryPoint.ADDRESS_BAR_PROMPT,
            submitMethod = InputSubmitMethod.BUTTON,
            isContextualEntry = false,
        )

        verify(duckChatPixels).firePromptSubmitted(
            selectedTool = "none",
            modelId = null,
            reasoningEffort = null,
            hasImageAttachment = false,
            hasFileAttachment = false,
            hasPastedText = false,
            hasText = true,
            surface = DuckChatPixelSurface.ADDRESS_BAR,
            defaultMode = NativeInputState.ToggleSelection.SEARCH,
            tabId = "tab-A",
            pageType = DuckChatPixelPageType.NTP,
            addressBarEntryPoint = DuckChatEntryPoint.ADDRESS_BAR_PROMPT,
            modelSource = null,
            browserMode = BrowserMode.REGULAR,
        )
    }

    @Test
    fun whenPromptSubmittedFromAddressBarWithHiddenToggleThenDefaultModeIsOmitted() = runTest {
        whenever(duckChatInternal.resolvedTogglePosition()).thenReturn(NativeInputState.ToggleSelection.SEARCH)
        advanceUntilIdle()

        testee.fireSubmissionPixels(
            hasText = true,
            hasImageAttachment = false,
            hasFileAttachment = false,
            hasPastedText = false,
            addressBarEntryPoint = DuckChatEntryPoint.ADDRESS_BAR_PROMPT,
            submitMethod = InputSubmitMethod.BUTTON,
            isContextualEntry = false,
        )

        verify(duckChatPixels).firePromptSubmitted(
            selectedTool = "none",
            modelId = null,
            reasoningEffort = null,
            hasImageAttachment = false,
            hasFileAttachment = false,
            hasPastedText = false,
            hasText = true,
            surface = DuckChatPixelSurface.ADDRESS_BAR,
            defaultMode = null,
            tabId = "test-tab",
            pageType = DuckChatPixelPageType.NTP,
            addressBarEntryPoint = DuckChatEntryPoint.ADDRESS_BAR_PROMPT,
            modelSource = null,
            browserMode = BrowserMode.REGULAR,
        )
    }

    @Test
    fun whenWebSearchToolSelectedThenFiresPromptSubmittedAndWebSearchSubmitted() = runTest {
        val tabId = "tab-A"
        whenever(modelManager.getSelectedModelId()).thenReturn("model-1")
        whenever(modelManager.getResolvedReasoningEffort()).thenReturn("fast")
        val viewModel = createViewModel()
        viewModel.configure(tabId = tabId, isDuckAiMode = true, isBottom = false)
        advanceUntilIdle()
        viewModel.setSelectedTool(Tool.WEB_SEARCH.rawValue)

        viewModel.fireSubmissionPixels(
            hasText = true,
            hasImageAttachment = false,
            hasFileAttachment = false,
            hasPastedText = false,
            addressBarEntryPoint = DuckChatEntryPoint.ADDRESS_BAR_PROMPT,
            submitMethod = InputSubmitMethod.BUTTON,
            isContextualEntry = false,
        )

        verify(duckChatPixels).firePromptSubmitted(
            selectedTool = "web_search",
            modelId = "model-1",
            reasoningEffort = "fast",
            hasImageAttachment = false,
            hasFileAttachment = false,
            hasPastedText = false,
            hasText = true,
            surface = DuckChatPixelSurface.DUCK_AI,
            defaultMode = null,
            tabId = tabId,
            pageType = DuckChatPixelPageType.DUCK_AI,
            addressBarEntryPoint = DuckChatEntryPoint.ADDRESS_BAR_PROMPT,
            modelSource = null,
            browserMode = BrowserMode.REGULAR,
        )
        verify(duckChatPixels).fireWebSearchSubmitted(any())
        verify(duckChatPixels, never()).fireImageGenerationSubmitted(any())
    }

    @Test
    fun whenSentPromptInChatFromDuckAiTabThenDuckAiSurface() = runTest {
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false)
        advanceUntilIdle()

        viewModel.fireSentPromptInChat()

        verify(duckChatPixels).fireSentPromptInChat(DuckChatPixelSurface.DUCK_AI, BrowserMode.REGULAR)
    }

    @Test
    fun whenSentPromptInChatInFireModeThenReportsFireMode() = runTest {
        whenever(termsRepository.observeTermsAccepted(BrowserMode.FIRE)).thenReturn(termsAccepted)
        val viewModel = createViewModel(browserMode = BrowserMode.FIRE)
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false)
        advanceUntilIdle()

        viewModel.fireSentPromptInChat()

        verify(duckChatPixels).fireSentPromptInChat(DuckChatPixelSurface.DUCK_AI, BrowserMode.FIRE)
    }

    @Test
    fun whenSentPromptInChatFromContextualSheetThenContextualSurface() = runTest {
        val viewModel = createViewModel()
        viewModel.configureContextual(tabId = "tab-A")
        advanceUntilIdle()

        viewModel.fireSentPromptInChat()

        verify(duckChatPixels).fireSentPromptInChat(DuckChatPixelSurface.CONTEXTUAL_CHAT, BrowserMode.REGULAR)
    }

    // endregion

    // region voice / stop pixels

    @Test
    fun whenVoiceTappedThenVoicePixel() {
        testee.fireVoiceTapped()
        verify(duckChatPixels).fireVoiceTapped(any())
    }

    @Test
    fun whenVoiceSearchTappedThenVoiceSearchPixel() {
        testee.fireVoiceSearchTapped()
        verify(duckChatPixels).fireVoiceSearchTapped(any())
    }

    @Test
    fun whenStopGenerationTappedThenStopPixel() {
        testee.fireStopGenerationTapped()
        verify(duckChatPixels).fireStopGenerationTapped(any())
    }

    // endregion

    // region search-history delete

    @Test
    fun whenDeleteHistorySuggestionThenRemovesByUrl() = runTest {
        testee.onDeleteChatUrlSuggestion(
            AutoCompleteHistorySuggestion(phrase = "q", title = "T", url = "https://example.com", isAllowedInTopHits = true),
        )
        advanceUntilIdle()

        verify(history).removeHistoryEntryByUrl("https://example.com")
    }

    @Test
    fun whenDeleteHistorySearchSuggestionThenRemovesByQuery() = runTest {
        testee.onDeleteChatUrlSuggestion(
            AutoCompleteHistorySearchSuggestion(phrase = "cats", isAllowedInTopHits = true),
        )
        advanceUntilIdle()

        verify(history).removeHistoryEntryByQuery("cats")
    }

    @Test
    fun whenDeleteNonHistorySuggestionThenNoHistoryRemoval() = runTest {
        testee.onDeleteChatUrlSuggestion(
            AutoCompleteBookmarkSuggestion(phrase = "b", title = "B", url = "https://b"),
        )
        advanceUntilIdle()

        verify(history, never()).removeHistoryEntryByUrl(any())
        verify(history, never()).removeHistoryEntryByQuery(any())
    }

    @Test
    fun whenDeleteHistorySuggestionThenOnDeletedInvokedAfterRemoval() = runTest {
        val onDeleted: () -> Unit = mock()

        testee.onDeleteChatUrlSuggestion(
            AutoCompleteHistorySuggestion(phrase = "q", title = "T", url = "https://example.com", isAllowedInTopHits = true),
            onDeleted,
        )
        advanceUntilIdle()

        // Refresh callback must fire only after the removal commits, else the re-fetch races the delete.
        inOrder(history, onDeleted) {
            verify(history).removeHistoryEntryByUrl("https://example.com")
            verify(onDeleted).invoke()
        }
    }

    // endregion

    @Test
    fun whenResolvedTogglePositionThenDelegatesToDuckChat() = runTest {
        setIsEnabled(true)
        inputScreenUserSettingFlow.value = true
        whenever(duckChatInternal.resolvedTogglePosition()).thenReturn(NativeInputState.ToggleSelection.DUCK_AI)
        advanceUntilIdle()

        assertEquals(NativeInputState.ToggleSelection.DUCK_AI, testee.resolvedTogglePosition())
    }

    @Test
    fun whenNoToggleOfferedThenResolvedTogglePositionIsNull() = runTest {
        whenever(duckChatInternal.resolvedTogglePosition()).thenReturn(NativeInputState.ToggleSelection.DUCK_AI)
        advanceUntilIdle()

        assertNull(testee.resolvedTogglePosition())
    }

    // region model_source

    @Test
    fun whenResetOnAndFirstPromptOfANewChatThenBothPixelsCarryTheSameModelSource() = runTest {
        givenResetOnWithTierDefaultSelected()
        givenCountedNewChatFirstPrompt()
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false)
        advanceUntilIdle()

        viewModel.fireNewChatSubmission()

        verifyFirstPromptSentModelSource(ModelSource.DEFAULT)
        verifyUnifiedModelSource(ModelSource.DEFAULT)
    }

    @Test
    fun whenResetOnAndTheTabPickedAModelThenBothPixelsCarryPicked() = runTest {
        givenResetOnWithTierDefaultSelected()
        givenCountedNewChatFirstPrompt()
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false)
        advanceUntilIdle()
        viewModel.pickNewChatModel("other-model")

        viewModel.fireNewChatSubmission()

        verifyFirstPromptSentModelSource(ModelSource.PICKED)
        verifyUnifiedModelSource(ModelSource.PICKED)
    }

    @Test
    fun whenResetOnAndNotTheCountedFirstPromptThenUnifiedPixelOmitsModelSource() = runTest {
        givenResetOnWithTierDefaultSelected()
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false)
        advanceUntilIdle()

        viewModel.fireNewChatSubmission()

        verifyUnifiedModelSource(null)
    }

    @Test
    fun whenResetOnAndSubmittedFromTheBrowserThenUnifiedPixelOmitsModelSource() = runTest {
        givenResetOnWithTierDefaultSelected()
        givenCountedNewChatFirstPrompt()
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = false, isBottom = false)
        advanceUntilIdle()

        viewModel.fireNewChatSubmission()

        verifyUnifiedModelSource(null)
    }

    @Test
    fun whenResetOffAndFirstPromptOfANewChatThenBothPixelsAreUnchanged() = runTest {
        modelStateFlow.value = tierDefaultModelState()
        whenever(modelManager.getSelectedModelId()).thenReturn("gpt-6-luna")
        whenever(modelManager.getResolvedReasoningEffort()).thenReturn("none")
        givenCountedNewChatFirstPrompt()
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false, launch = DuckChatLaunch.Open())
        advanceUntilIdle()

        viewModel.fireNewChatSubmission()

        verify(newChatHintsPixels).onPromptSubmitted(
            tabId = "tab-A",
            isNewChat = true,
            hasImageAttachment = false,
            hasFileAttachment = false,
            selectedTool = "none",
            modelSource = null,
        )
        verify(duckChatPixels).firePromptSubmitted(
            selectedTool = "none",
            modelId = "gpt-6-luna",
            reasoningEffort = "none",
            hasImageAttachment = false,
            hasFileAttachment = false,
            hasPastedText = false,
            hasText = true,
            surface = DuckChatPixelSurface.DUCK_AI,
            defaultMode = null,
            tabId = "tab-A",
            pageType = DuckChatPixelPageType.DUCK_AI,
            addressBarEntryPoint = DuckChatEntryPoint.ADDRESS_BAR_PROMPT,
            modelSource = null,
            browserMode = BrowserMode.REGULAR,
        )
    }

    @Test
    fun whenOpenedFromOnboardingThenModelSourceIsOnboarding() = runTest {
        givenResetOnWithTierDefaultSelected()
        givenCountedNewChatFirstPrompt()
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false, launch = DuckChatLaunch.Open(overrideModelId = "other-model"))
        advanceUntilIdle()

        viewModel.fireNewChatSubmission()

        verifyFirstPromptSentModelSource(ModelSource.ONBOARDING)
        verifyUnifiedModelSource(ModelSource.ONBOARDING)
    }

    @Test
    fun whenOnboardingModelReplacedByAManualPickOfTheTierDefaultThenModelSourceIsPicked() = runTest {
        givenResetOnWithTierDefaultSelected()
        givenCountedNewChatFirstPrompt()
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false, launch = DuckChatLaunch.Open(overrideModelId = "other-model"))
        advanceUntilIdle()
        viewModel.pickNewChatModel("gpt-6-luna")

        viewModel.fireNewChatSubmission()

        verifyUnifiedModelSource(ModelSource.PICKED)
    }

    @Test
    fun whenOnboardingPickChangedAwayAndBackThenModelSourceIsOnboarding() = runTest {
        givenResetOnWithTierDefaultSelected()
        givenCountedNewChatFirstPrompt()
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false, launch = DuckChatLaunch.Open(overrideModelId = "other-model"))
        advanceUntilIdle()
        viewModel.pickNewChatModel("gpt-6-luna")
        viewModel.pickNewChatModel("other-model")

        viewModel.fireNewChatSubmission()

        verifyUnifiedModelSource(ModelSource.ONBOARDING)
    }

    @Test
    fun whenOnboardingPickDroppedThenTheNewChatIsJudgedAgainstTheGlobalSelection() = runTest {
        givenResetOnWithTierDefaultSelected()
        givenCountedNewChatFirstPrompt()
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false, launch = DuckChatLaunch.Open(overrideModelId = "other-model"))
        advanceUntilIdle()
        nativeInputStatePublisher.update("tab-A") { it.copy(newChatModelId = null, newChatReasoningMode = null) }

        viewModel.fireNewChatSubmission()

        verifyUnifiedModelSource(ModelSource.DEFAULT)
    }

    @Test
    fun whenExistingChatOpenedAfterOnboardingThenAPickOfTheOnboardingModelIsPicked() = runTest {
        givenResetOnWithTierDefaultSelected()
        givenCountedNewChatFirstPrompt()
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false, launch = DuckChatLaunch.Open(overrideModelId = "other-model"))
        advanceUntilIdle()
        viewModel.setActiveChatId("existing-chat")
        viewModel.setActiveChatId(null)
        advanceUntilIdle()

        viewModel.pickNewChatModel("other-model")
        viewModel.fireNewChatSubmission()

        verifyUnifiedModelSource(ModelSource.PICKED)
    }

    @Test
    fun whenExistingChatOpenedAfterOnboardingThenAPickOfTheTierDefaultIsDefault() = runTest {
        givenResetOnWithTierDefaultSelected()
        givenCountedNewChatFirstPrompt()
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false, launch = DuckChatLaunch.Open(overrideModelId = "other-model"))
        advanceUntilIdle()
        viewModel.setActiveChatId("existing-chat")
        viewModel.setActiveChatId(null)
        advanceUntilIdle()

        viewModel.pickNewChatModel("gpt-6-luna")
        viewModel.fireNewChatSubmission()

        verifyUnifiedModelSource(ModelSource.DEFAULT)
    }

    @Test
    fun whenOnboardingChatWasSentThenTheNextNewChatOnThatModelIsPicked() = runTest {
        givenResetOnWithTierDefaultSelected()
        givenCountedNewChatFirstPrompt()
        val viewModel = createViewModel()
        viewModel.configure(tabId = "tab-A", isDuckAiMode = true, isBottom = false, launch = DuckChatLaunch.Open(overrideModelId = "other-model"))
        advanceUntilIdle()
        viewModel.onPromptSubmitted()
        clearInvocations(duckChatPixels)

        viewModel.pickNewChatModel("other-model")
        viewModel.fireNewChatSubmission()

        verifyUnifiedModelSource(ModelSource.PICKED)
    }

    @Test
    fun whenContextualEntryPromptSentThenUnifiedPixelCarriesModelSource() = runTest {
        givenResetOnWithTierDefaultSelected()
        val viewModel = createViewModel()
        viewModel.configureContextual(tabId = "tab-A")
        advanceUntilIdle()

        viewModel.fireNewChatSubmission(isContextualEntry = true)

        verifyUnifiedModelSource(ModelSource.DEFAULT)
    }

    @Test
    fun whenContextualFollowUpSentThenUnifiedPixelOmitsModelSource() = runTest {
        givenResetOnWithTierDefaultSelected()
        val viewModel = createViewModel()
        viewModel.configureContextual(tabId = "tab-A")
        advanceUntilIdle()

        viewModel.fireNewChatSubmission(isContextualEntry = false)

        verifyUnifiedModelSource(null)
    }

    @Test
    fun whenResetOffAndContextualEntryPromptSentThenUnifiedPixelOmitsModelSource() = runTest {
        modelStateFlow.value = tierDefaultModelState()
        whenever(modelManager.getSelectedModelId()).thenReturn("gpt-6-luna")
        whenever(modelManager.getResolvedReasoningEffort()).thenReturn("none")
        val viewModel = createViewModel()
        viewModel.configureContextual(tabId = "tab-A")
        advanceUntilIdle()

        viewModel.fireNewChatSubmission(isContextualEntry = true)

        verifyUnifiedModelSource(null)
    }

    private fun givenResetOnWithTierDefaultSelected() {
        duckChatFeature.resetModelForNewChats().setRawStoredState(Toggle.State(enable = true))
        modelStateFlow.value = tierDefaultModelState()
        whenever(modelManager.getSelectedModelId()).thenReturn("gpt-6-luna")
        whenever(modelManager.getResolvedReasoningEffort()).thenReturn("none")
    }

    private fun tierDefaultModelState() = ModelState(
        models = listOf(
            aiModel(id = "gpt-6-luna", supported = listOf(ReasoningEffort.NONE)),
            aiModel(id = "other-model", supported = listOf(ReasoningEffort.NONE)),
        ),
        selectedModelId = "gpt-6-luna",
        selectedReasoningMode = ReasoningMode.FAST,
        availableReasoningModes = listOf(AvailableReasoningMode(ReasoningMode.FAST, ReasoningEffort.NONE)),
    )

    private fun givenCountedNewChatFirstPrompt() {
        whenever(newChatHintsPixels.onPromptSubmitted(any(), eq(true), any(), any(), any(), anyOrNull())).thenReturn(true)
    }

    private fun NativeInputModeWidgetViewModel.fireNewChatSubmission(isContextualEntry: Boolean = false) = fireSubmissionPixels(
        hasText = true,
        hasImageAttachment = false,
        hasFileAttachment = false,
        hasPastedText = false,
        addressBarEntryPoint = DuckChatEntryPoint.ADDRESS_BAR_PROMPT,
        submitMethod = InputSubmitMethod.BUTTON,
        isContextualEntry = isContextualEntry,
    )

    private fun verifyUnifiedModelSource(expected: ModelSource?) {
        verify(duckChatPixels).firePromptSubmitted(
            selectedTool = any(),
            modelId = anyOrNull(),
            reasoningEffort = anyOrNull(),
            hasImageAttachment = any(),
            hasFileAttachment = any(),
            hasPastedText = any(),
            hasText = any(),
            surface = any(),
            defaultMode = anyOrNull(),
            tabId = anyOrNull(),
            pageType = any(),
            addressBarEntryPoint = anyOrNull(),
            modelSource = if (expected == null) isNull() else eq(expected),
            browserMode = any(),
        )
    }

    private fun verifyFirstPromptSentModelSource(expected: ModelSource) {
        verify(newChatHintsPixels).onPromptSubmitted(any(), any(), any(), any(), any(), eq(expected))
    }

    // endregion
}
