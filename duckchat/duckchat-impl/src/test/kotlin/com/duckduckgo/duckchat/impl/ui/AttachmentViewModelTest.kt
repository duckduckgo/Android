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
import android.content.res.Resources
import android.graphics.Bitmap
import android.net.Uri
import android.util.Base64
import androidx.lifecycle.viewModelScope
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.browsermode.api.BrowserModeDataProvider
import com.duckduckgo.browsermode.api.BrowserModeStateHolder
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.duckchat.api.nativeinput.NativeInputState
import com.duckduckgo.duckchat.impl.DuckChatInternal
import com.duckduckgo.duckchat.impl.clienttools.CachedTabPages
import com.duckduckgo.duckchat.impl.clienttools.FakeTabPageContextRepository
import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import com.duckduckgo.duckchat.impl.helper.DuckChatJSHelper
import com.duckduckgo.duckchat.impl.helper.PendingChatAttachment
import com.duckduckgo.duckchat.impl.helper.RealPendingChatAttachmentsStore
import com.duckduckgo.duckchat.impl.models.AIChatModel
import com.duckduckgo.duckchat.impl.models.AttachmentLimits
import com.duckduckgo.duckchat.impl.models.DuckAiModelManager
import com.duckduckgo.duckchat.impl.models.FileLimits
import com.duckduckgo.duckchat.impl.models.ImageLimits
import com.duckduckgo.duckchat.impl.models.ModelState
import com.duckduckgo.duckchat.impl.models.Tool
import com.duckduckgo.duckchat.impl.nativeinput.ChatStateStore
import com.duckduckgo.duckchat.impl.nativeinput.EffectiveModel
import com.duckduckgo.duckchat.impl.nativeinput.EffectiveModelProvider
import com.duckduckgo.duckchat.impl.nativeinput.RealNativeInputStateStore
import com.duckduckgo.duckchat.impl.nativeinput.footer.error.NativeInputError
import com.duckduckgo.duckchat.impl.nativeinput.footer.error.NativeInputErrorScope
import com.duckduckgo.duckchat.impl.nativeinput.footer.error.RealNativeInputErrorStore
import com.duckduckgo.duckchat.impl.nativeinput.footer.error.TEMPORARY_ERROR_DURATION
import com.duckduckgo.duckchat.impl.nativeinput.footer.imagefailure.ImageAttachmentFailures
import com.duckduckgo.duckchat.impl.pixel.AttachMenuItem
import com.duckduckgo.duckchat.impl.pixel.AttachmentEntryPoint
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelSurface
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixels
import com.duckduckgo.duckchat.impl.pixel.TabAttachmentSource
import com.duckduckgo.duckchat.impl.pixel.TabPickerSource
import com.duckduckgo.duckchat.impl.pixel.TabSubmissionOutcome
import com.duckduckgo.duckchat.impl.ui.nativeinput.attachment.ConversationFileUsage
import com.duckduckgo.duckchat.impl.ui.nativeinput.attachment.ImageAttachment
import com.duckduckgo.duckchat.impl.ui.nativeinput.attachment.ImageAttachmentProcessor
import com.duckduckgo.duckchat.impl.ui.nativeinput.attachment.LimitsHandler
import com.duckduckgo.duckchat.impl.ui.nativeinput.attachment.PageContextAttachment
import com.duckduckgo.duckchat.impl.ui.nativeinput.attachment.PromptLength
import com.duckduckgo.duckchat.impl.ui.nativeinput.edit.SubmittedFile
import com.duckduckgo.duckchat.impl.ui.nativeinput.edit.SubmittedImage
import com.duckduckgo.duckchat.impl.ui.nativeinput.file.FileAttachment
import com.duckduckgo.duckchat.impl.ui.nativeinput.file.FileAttachmentProcessor
import com.duckduckgo.duckchat.impl.ui.nativeinput.tabattachment.RealTabAttachmentRepository
import com.duckduckgo.duckchat.impl.ui.nativeinput.tabattachment.TabAttachment
import com.duckduckgo.duckchat.impl.ui.nativeinput.tabattachment.TabAttachmentResolver
import com.duckduckgo.duckchat.impl.ui.nativeinput.textselection.RealTextSelectionRepository
import com.duckduckgo.duckchat.impl.ui.nativeinput.textselection.TextSelectionPayloadBuilder
import com.duckduckgo.duckchat.impl.ui.nativeinput.textselection.TextSelectionRepository
import com.duckduckgo.duckchat.impl.ui.nativeinput.views.AvailableTools
import com.duckduckgo.duckchat.impl.wideevents.DuckAiSelectionJourneyWideEvent
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.io.ByteArrayOutputStream
import java.time.LocalDateTime
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class AttachmentViewModelTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val duckChatInternal: DuckChatInternal = mock()
    private val appBuildConfig: AppBuildConfig = mock()
    private val limitsHandler: FakeLimitsHandler = FakeLimitsHandler()
    private val fileAttachmentProcessor: FakeFileAttachmentProcessor = FakeFileAttachmentProcessor()
    private val modelStateFlow = MutableStateFlow(ModelState())
    private val modelManager: DuckAiModelManager = mock<DuckAiModelManager>().also {
        whenever(it.modelState).thenReturn(modelStateFlow)
    }
    private val resources: Resources = mock()
    private val context: Context = mock<Context>().also {
        whenever(it.resources).thenReturn(resources)
        whenever(it.getString(com.duckduckgo.duckchat.impl.R.string.duckChatImageAttachmentLimitPerConversation, 5))
            .thenReturn("Conversation limit reached")
        whenever(it.getString(com.duckduckgo.duckchat.impl.R.string.duckAiTextSelectionLimitReached, TextSelectionRepository.MAX_SELECTIONS))
            .thenReturn("Selection limit reached")
        whenever(it.getString(com.duckduckgo.duckchat.impl.R.string.duckChatImageAttachmentLimitPerMessage, 3))
            .thenReturn("Per-message limit reached")
        whenever(it.getString(com.duckduckgo.duckchat.impl.R.string.duckChatFileAttachmentLimitPerConversationError, 2))
            .thenReturn("File conversation limit reached")
        whenever(it.getString(com.duckduckgo.duckchat.impl.R.string.duckChatFileAttachmentLimitPerConversationError, 3))
            .thenReturn("File conversation limit reached")
        whenever(it.getString(com.duckduckgo.duckchat.impl.R.string.duckChatFileAttachmentTooLargeError, 5))
            .thenReturn("File too large")
        whenever(it.getString(com.duckduckgo.duckchat.impl.R.string.duckChatFileAttachmentTooManyPagesError, 5))
            .thenReturn("Too many pages")
        whenever(it.getString(com.duckduckgo.duckchat.impl.R.string.duckChatFileAttachmentTooManyPagesError, 10))
            .thenReturn("Too many pages")
        whenever(it.getString(com.duckduckgo.duckchat.impl.R.string.duckChatFileAttachmentTotalSizeLimitExceededError, 5))
            .thenReturn("Total file size limit exceeded")
        whenever(it.getString(com.duckduckgo.duckchat.impl.R.string.duckChatFileAttachmentTotalSizeLimitExceededError, 10))
            .thenReturn("Total file size limit exceeded")
    }

    private val duckChatPixels: DuckChatPixels = mock()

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
    private val nativeInputStateStore = RealNativeInputStateStore(
        lazy { tabRepositoryProvider },
        browserModeStateHolder,
        RealTextSelectionRepository(lazy { mock() }, mock()),
        mock(),
        ChatStateStore(),
    )

    private lateinit var viewModel: AttachmentViewModel

    private val selectionJourney: DuckAiSelectionJourneyWideEvent = mock()
    private val simplifiedPromptBox = MutableStateFlow(false)
    private val errorFooterEnabled = MutableStateFlow(true)
    private val pastedTextEnabled = MutableStateFlow(false)
    private val resetModelForNewChats = FakeFeatureToggleFactory.create(DuckChatFeature::class.java).resetModelForNewChats().apply {
        setRawStoredState(Toggle.State(enable = true))
    }
    private val tabAttachmentsFeature = FakeFeatureToggleFactory.create(DuckChatFeature::class.java).apply {
        chatTabAttachments().setRawStoredState(Toggle.State(enable = true))
    }
    private val duckChatFeature: DuckChatFeature = mock<DuckChatFeature>().also { feature ->
        whenever(feature.resetModelForNewChats()).thenReturn(resetModelForNewChats)
        whenever(feature.chatTabAttachments()).thenReturn(tabAttachmentsFeature.chatTabAttachments())
        val toggle: Toggle = mock<Toggle>().also { whenever(it.enabled()).thenReturn(simplifiedPromptBox) }
        whenever(feature.unifiedToggleInputSimplifiedPromptBox()).thenReturn(toggle)
        val errorFooterToggle: Toggle = mock<Toggle>().also { whenever(it.enabled()).thenReturn(errorFooterEnabled) }
        whenever(feature.nativeInputErrorFooter()).thenReturn(errorFooterToggle)
        val pastedTextToggle: Toggle = mock<Toggle>().also { whenever(it.enabled()).thenReturn(pastedTextEnabled) }
        whenever(feature.nativeInputPastedText()).thenReturn(pastedTextToggle)
    }
    private val errorStore = RealNativeInputErrorStore(coroutineRule.testScope)
    private val effectiveModelFlow = MutableStateFlow<EffectiveModel>(EffectiveModel.Unresolved)
    private val effectiveModelProvider = object : EffectiveModelProvider {
        override val effectiveModel: Flow<EffectiveModel> = effectiveModelFlow
        override fun onRecoveryModelPicked(chatId: String?, modelId: String) = Unit
        override fun clearRecoveryModelPick(chatId: String?) = Unit
    }
    private val textSelectionRepository = RealTextSelectionRepository(lazy { duckChatPixels }, selectionJourney)
    private val textSelectionPayloadBuilder: TextSelectionPayloadBuilder = mock()
    private val pendingChatAttachmentsStore = RealPendingChatAttachmentsStore()
    private val tabAttachmentRepository = RealTabAttachmentRepository(duckChatFeature)
    private val pageContexts = FakeTabPageContextRepository()
    private var pagesRead = CompletableDeferred(Unit)
    private val duckChatJSHelper: DuckChatJSHelper = mock {
        onBlocking { enrichPageContextIfPossible(any(), any()) } doSuspendableAnswer {
            pagesRead.await()
            it.getArgument<String>(1)
        }
    }
    private val tabAttachmentResolver = TabAttachmentResolver(
        CachedTabPages(lazy { tabRepositoryProvider }, pageContexts, duckChatInternal),
        duckChatJSHelper,
    )

    private val imageAttachmentFailures = ImageAttachmentFailures()

    @Before
    fun setUp() {
        viewModel = buildViewModel()
    }

    private fun buildViewModel(): AttachmentViewModel =
        AttachmentViewModel(
            duckChatInternal = duckChatInternal,
            dispatchers = coroutineRule.testDispatcherProvider,
            modelManager = modelManager,
            limitsHandler = limitsHandler,
            fileAttachmentProcessor = fileAttachmentProcessor,
            context = context,
            imageAttachmentProcessor = ImageAttachmentProcessor(context, appBuildConfig),
            nativeInputStateProvider = nativeInputStateStore,
            nativeInputStatePublisher = nativeInputStateStore,
            duckChatPixels = duckChatPixels,
            textSelectionRepository = textSelectionRepository,
            textSelectionPayloadBuilder = textSelectionPayloadBuilder,
            selectionJourney = selectionJourney,
            duckChatFeature = duckChatFeature,
            availableTools = AvailableTools(nativeInputStateStore, modelManager, effectiveModelProvider),
            effectiveModelProvider = effectiveModelProvider,
            errorStore = errorStore,
            pendingChatAttachmentsStore = pendingChatAttachmentsStore,
            tabAttachmentRepository = tabAttachmentRepository,
            tabAttachmentResolver = tabAttachmentResolver,
            browserMode = BrowserMode.REGULAR,
            imageAttachmentFailures = imageAttachmentFailures,
        )

    private fun enablePastedText() {
        pastedTextEnabled.value = true
        viewModel = buildViewModel()
    }

    private fun holdPageCacheRead(): CompletableDeferred<Unit> = CompletableDeferred<Unit>().also { pagesRead = it }

    private suspend fun givenInputOnCachedWebPage() {
        givenTab(INPUT_TAB, INPUT_URL)
        givenCachedPage(INPUT_TAB, INPUT_URL)
        viewModel.bindTabAttachments(INPUT_TAB)
    }

    private suspend fun givenTab(
        tabId: String,
        url: String?,
    ) {
        whenever(tabRepository.getTab(tabId)).thenReturn(TabEntity(tabId = tabId, url = url, position = 0))
    }

    private suspend fun givenCachedPage(
        tabId: String,
        url: String,
    ) {
        pageContexts.storePageContext(tabId, url, JSONObject().put("title", "Page title").put("url", url).put("content", "content").toString())
    }

    private suspend fun givenOpenTabs(vararg tabs: Pair<String, Long>) {
        whenever(tabRepository.getTabs()).thenReturn(
            tabs.mapIndexed { index, (tabId, accessedAt) ->
                TabEntity(tabId = tabId, position = index, lastAccessTime = LocalDateTime.of(2026, 1, 1, 0, 0).plusMinutes(accessedAt))
            },
        )
    }

    private fun tabAttachment(tabId: String) = TabAttachment(tabId = tabId, title = "Title $tabId", url = "https://example.com/$tabId")

    private fun selectDuckAiTab(tabId: String = "tab-duckai") {
        nativeInputStateStore.publish(
            tabId,
            NativeInputState.zero().copy(inputContext = NativeInputState.InputContext.DUCK_AI),
        )
        selectedTabFlow.value = TabEntity(tabId = tabId, position = 0)
    }

    @Test
    fun whenSimplifiedPromptBoxFlagChangesThenMergedMenuFollows() = runTest {
        assertFalse(viewModel.isMergedMenu.value)

        simplifiedPromptBox.value = true
        advanceUntilIdle()
        assertTrue(viewModel.isMergedMenu.value)

        simplifiedPromptBox.value = false
        advanceUntilIdle()
        assertFalse(viewModel.isMergedMenu.value)
    }

    @Test
    fun whenToolPickedFromMergedMenuThenItIsReportedAsSelectedAndPixelFires() = runTest {
        selectDuckAiTab()
        advanceUntilIdle()

        assertTrue(viewModel.onToolPickedFromMergedMenu(Tool.WEB_SEARCH))
        verify(duckChatPixels).fireWebSearchSelected(DuckChatPixelSurface.DUCK_AI)
    }

    @Test
    fun whenActiveToolPickedAgainFromMergedMenuThenNothingChanges() = runTest {
        nativeInputStateStore.publish(
            "tab-active",
            NativeInputState.zero().copy(inputContext = NativeInputState.InputContext.DUCK_AI, selectedTool = Tool.WEB_SEARCH.rawValue),
        )
        selectedTabFlow.value = TabEntity(tabId = "tab-active", position = 0)
        advanceUntilIdle()

        assertFalse(viewModel.onToolPickedFromMergedMenu(Tool.WEB_SEARCH))
        verify(duckChatPixels, never()).fireWebSearchSelected(any())
    }

    @Test
    fun whenModelsListIsEmptyAndFeatureEnabledThenSupportsUploadIsTrue() = runTest {
        whenever(duckChatInternal.isImageUploadEnabled()).thenReturn(true)
        modelStateFlow.value = ModelState(models = emptyList(), selectedModelId = "m1")

        assertTrue(viewModel.attachmentState.value.supportsUpload)
    }

    @Test
    fun whenModelsListIsEmptyAndFeatureDisabledThenSupportsUploadIsFalse() = runTest {
        whenever(duckChatInternal.isImageUploadEnabled()).thenReturn(false)
        modelStateFlow.value = ModelState(models = emptyList(), selectedModelId = "m1")

        assertFalse(viewModel.attachmentState.value.supportsUpload)
        assertFalse(viewModel.attachmentState.value.supportsImageUpload)
    }

    @Test
    fun whenSelectedModelSupportsImageUploadAndFeatureEnabledThenSupportsUploadIsTrue() = runTest {
        whenever(duckChatInternal.isImageUploadEnabled()).thenReturn(true)
        val model = aModel(id = "m1", supportsImageUpload = true)
        modelStateFlow.value = ModelState(models = listOf(model), selectedModelId = "m1")

        assertTrue(viewModel.attachmentState.value.supportsUpload)
    }

    @Test
    fun whenFeatureDisabledThenSupportsUploadIsFalse() = runTest {
        whenever(duckChatInternal.isImageUploadEnabled()).thenReturn(false)
        val model = aModel(id = "m1", supportsImageUpload = true)
        modelStateFlow.value = ModelState(models = listOf(model), selectedModelId = "m1")

        assertFalse(viewModel.attachmentState.value.supportsUpload)
    }

    @Test
    fun whenModelDoesNotSupportImageUploadThenSupportsUploadIsFalse() = runTest {
        whenever(duckChatInternal.isImageUploadEnabled()).thenReturn(true)
        val model = aModel(id = "m1", supportsImageUpload = false)
        modelStateFlow.value = ModelState(models = listOf(model), selectedModelId = "m1")

        assertFalse(viewModel.attachmentState.value.supportsUpload)
    }

    @Test
    fun whenModelHasSupportedFileTypesThenSupportsUploadIsTrue() = runTest {
        whenever(duckChatInternal.isImageUploadEnabled()).thenReturn(false)
        val model = aModel(id = "m1", supportedFileTypes = listOf("application/pdf"))
        modelStateFlow.value = ModelState(models = listOf(model), selectedModelId = "m1")

        assertTrue(viewModel.attachmentState.value.supportsUpload)
    }

    @Test
    fun whenModelHasSupportedFileTypesThenAcceptedMimeTypesContainsThem() = runTest {
        val model = aModel(id = "m1", supportedFileTypes = listOf("application/pdf", "text/plain"))
        modelStateFlow.value = ModelState(models = listOf(model), selectedModelId = "m1")

        val mimeTypes = viewModel.attachmentState.value.acceptedMimeTypes
        assertTrue(mimeTypes.contains("application/pdf"))
        assertTrue(mimeTypes.contains("text/plain"))
    }

    @Test
    fun whenNewChatPickDoesNotSupportImageUploadThenImageUploadFollowsThePickNotTheGlobalModel() = runTest {
        whenever(duckChatInternal.isImageUploadEnabled()).thenReturn(true)
        val global = aModel(id = "global", supportsImageUpload = true)
        val picked = aModel(id = "picked", supportsImageUpload = false)
        modelStateFlow.value = ModelState(models = listOf(global, picked), selectedModelId = "global")
        assertTrue(viewModel.attachmentState.value.supportsImageUpload)

        nativeInputStateStore.publish(
            "tab-duckai",
            NativeInputState.zero().copy(inputContext = NativeInputState.InputContext.DUCK_AI, newChatModelId = "picked"),
        )
        effectiveModelFlow.value = EffectiveModel.Resolved(chatId = null, modelId = "picked")
        selectedTabFlow.value = TabEntity(tabId = "tab-duckai", position = 0)
        advanceUntilIdle()

        assertFalse(viewModel.attachmentState.value.supportsImageUpload)
    }

    @Test
    fun whenNewChatPickIsSetAndEffectiveModelIsUnresolvedThenImageUploadFollowsThePick() = runTest {
        whenever(duckChatInternal.isImageUploadEnabled()).thenReturn(true)
        val global = aModel(id = "global", supportsImageUpload = true)
        val picked = aModel(id = "picked", supportsImageUpload = false)
        modelStateFlow.value = ModelState(models = listOf(global, picked), selectedModelId = "global")

        nativeInputStateStore.publish(
            "tab-duckai",
            NativeInputState.zero().copy(inputContext = NativeInputState.InputContext.DUCK_AI, newChatModelId = "picked"),
        )
        effectiveModelFlow.value = EffectiveModel.Unresolved
        selectedTabFlow.value = TabEntity(tabId = "tab-duckai", position = 0)
        advanceUntilIdle()

        assertFalse(viewModel.attachmentState.value.supportsImageUpload)
    }

    @Test
    fun whenExistingChatModelDoesNotSupportImageUploadThenImageUploadFollowsTheChatNotTheGlobalModel() = runTest {
        whenever(duckChatInternal.isImageUploadEnabled()).thenReturn(true)
        givenExistingChat(globalSupportsImages = true, chatModelSupportsImages = false)

        effectiveModelFlow.value = EffectiveModel.Resolved(chatId = "chat-1", modelId = "chat-model")
        advanceUntilIdle()

        assertFalse(viewModel.attachmentState.value.supportsImageUpload)
        assertFalse(viewModel.attachmentState.value.supportsUpload)
    }

    @Test
    fun whenExistingChatModelSupportsImagesAndFilesThenAttachmentsFollowTheChatNotTheGlobalModel() = runTest {
        whenever(duckChatInternal.isImageUploadEnabled()).thenReturn(true)
        givenExistingChat(globalSupportsImages = false, chatModelSupportsImages = true, chatModelFileTypes = listOf("application/pdf"))

        effectiveModelFlow.value = EffectiveModel.Resolved(chatId = "chat-1", modelId = "chat-model")
        advanceUntilIdle()

        assertTrue(viewModel.attachmentState.value.supportsImageUpload)
        assertEquals(listOf("application/pdf"), viewModel.attachmentState.value.supportedFileTypes)
    }

    @Test
    fun whenExistingChatModelIsUnresolvedThenImageUploadFollowsTheGlobalModel() = runTest {
        whenever(duckChatInternal.isImageUploadEnabled()).thenReturn(true)
        givenExistingChat(globalSupportsImages = true, chatModelSupportsImages = false)

        effectiveModelFlow.value = EffectiveModel.Unresolved
        advanceUntilIdle()

        assertTrue(viewModel.attachmentState.value.supportsImageUpload)
    }

    @Test
    fun whenEffectiveModelBelongsToAnotherChatThenImageUploadFollowsTheGlobalModel() = runTest {
        whenever(duckChatInternal.isImageUploadEnabled()).thenReturn(true)
        givenExistingChat(globalSupportsImages = true, chatModelSupportsImages = false)

        effectiveModelFlow.value = EffectiveModel.Resolved(chatId = "previous-chat", modelId = "chat-model")
        advanceUntilIdle()

        assertTrue(viewModel.attachmentState.value.supportsImageUpload)
    }

    private fun givenExistingChat(
        globalSupportsImages: Boolean,
        chatModelSupportsImages: Boolean,
        chatModelFileTypes: List<String> = emptyList(),
    ) {
        val global = aModel(id = "global", supportsImageUpload = globalSupportsImages)
        val chatModel = aModel(id = "chat-model", supportsImageUpload = chatModelSupportsImages, supportedFileTypes = chatModelFileTypes)
        modelStateFlow.value = ModelState(models = listOf(global, chatModel), selectedModelId = "global")
        nativeInputStateStore.publish(
            "tab-duckai",
            NativeInputState.zero().copy(inputContext = NativeInputState.InputContext.DUCK_AI, chatId = "chat-1"),
        )
        selectedTabFlow.value = TabEntity(tabId = "tab-duckai", position = 0)
    }

    @Test
    fun whenModelSupportsImageUploadThenAcceptedMimeTypesContainsImageWildcard() = runTest {
        whenever(duckChatInternal.isImageUploadEnabled()).thenReturn(true)
        val model = aModel(id = "m1", supportsImageUpload = true)
        modelStateFlow.value = ModelState(models = listOf(model), selectedModelId = "m1")

        assertTrue(viewModel.attachmentState.value.acceptedMimeTypes.contains("image/*"))
    }

    @Test
    fun whenModelSupportsFilesAndImagesThenAcceptedMimeTypesContainsBoth() = runTest {
        whenever(duckChatInternal.isImageUploadEnabled()).thenReturn(true)
        val model = aModel(id = "m1", supportsImageUpload = true, supportedFileTypes = listOf("application/pdf"))
        modelStateFlow.value = ModelState(models = listOf(model), selectedModelId = "m1")

        val mimeTypes = viewModel.attachmentState.value.acceptedMimeTypes
        assertTrue(mimeTypes.contains("application/pdf"))
        assertTrue(mimeTypes.contains("image/*"))
    }

    @Test
    fun whenUnderAllLimitsThenImageLimitErrorIsNull() = runTest {
        assertNull(viewModel.attachmentState.value.imageLimitError)
    }

    @Test
    fun whenTotalImagesOverConversationLimitThenConversationErrorShown() = runTest {
        val limits = ImageLimits(maxPerTurn = 10, maxPerConversation = 5)
        modelStateFlow.value = ModelState(attachmentLimits = AttachmentLimits(images = limits))
        selectDuckAiTab()
        advanceUntilIdle()
        limitsHandler.addConversationImagesSent(3)
        addImages(3)

        assertEquals("Conversation limit reached", viewModel.attachmentState.value.imageLimitError)
    }

    @Test
    fun whenCurrentImagesOverPerTurnLimitThenPerTurnErrorShown() = runTest {
        val limits = ImageLimits(maxPerTurn = 3, maxPerConversation = 20)
        modelStateFlow.value = ModelState(attachmentLimits = AttachmentLimits(images = limits))
        addImages(4)

        assertEquals("Per-message limit reached", viewModel.attachmentState.value.imageLimitError)
    }

    @Test
    fun whenConversationImagesSentCountedInTotal() = runTest {
        val limits = ImageLimits(maxPerTurn = 10, maxPerConversation = 5)
        modelStateFlow.value = ModelState(attachmentLimits = AttachmentLimits(images = limits))
        selectDuckAiTab()
        advanceUntilIdle()
        limitsHandler.addConversationImagesSent(4)
        addImages(2)

        assertNotNull(viewModel.attachmentState.value.imageLimitError)
    }

    @Test
    fun whenNoAttachmentsThenHasAttachmentsIsFalse() = runTest {
        assertFalse(viewModel.attachmentState.value.hasAttachments)
    }

    @Test
    fun whenImagesAddedThenHasAttachmentsIsTrue() = runTest {
        addImages(1)

        assertTrue(viewModel.attachmentState.value.hasAttachments)
    }

    @Test
    fun whenFilesAddedThenHasAttachmentsIsTrue() = runTest {
        addFiles(aFileAttachment())

        assertTrue(viewModel.attachmentState.value.hasAttachments)
    }

    @Test
    fun whenAtSelectionLimitThenNoLimitErrorUntilAnotherIsAttempted() = runTest {
        viewModel.bindTextSelections("tab-1")
        repeat(TextSelectionRepository.MAX_SELECTIONS) { textSelectionRepository.add("tab-1", "selection $it", "https://example.com") }

        assertNull(viewModel.attachmentState.value.textSelectionLimitError)
    }

    @Test
    fun whenSelectionRefusedAtLimitThenLimitErrorShown() = runTest {
        viewModel.bindTextSelections("tab-1")
        repeat(TextSelectionRepository.MAX_SELECTIONS) { textSelectionRepository.add("tab-1", "selection $it", "https://example.com") }

        textSelectionRepository.add("tab-1", "one too many", "https://example.com")

        assertEquals("Selection limit reached", viewModel.attachmentState.value.textSelectionLimitError)
    }

    @Test
    fun whenSelectionRemovedAfterLimitThenLimitErrorCleared() = runTest {
        viewModel.bindTextSelections("tab-1")
        repeat(TextSelectionRepository.MAX_SELECTIONS) { textSelectionRepository.add("tab-1", "selection $it", "https://example.com") }
        textSelectionRepository.add("tab-1", "one too many", "https://example.com")
        val target = textSelectionRepository.selections("tab-1").value.first()

        viewModel.removeTextSelection(target.id)

        assertNull(viewModel.attachmentState.value.textSelectionLimitError)
    }

    @Test
    fun whenOnlyTextSelectionsAttachedThenHasNoStandaloneAttachments() = runTest {
        viewModel.addAttachments("tab-1", textSelection = "selected words", files = emptyList())

        assertTrue(viewModel.attachmentState.value.hasAttachments)
        assertFalse(viewModel.attachmentState.value.hasStandaloneAttachments)
    }

    @Test
    fun whenOnlyPageContextAttachedThenHasNoStandaloneAttachments() = runTest {
        viewModel.setPageContext(PageContextAttachment(title = "Title", url = "https://example.com", tabId = "tab-1"))

        assertTrue(viewModel.attachmentState.value.hasAttachments)
        assertFalse(viewModel.attachmentState.value.hasStandaloneAttachments)
    }

    @Test
    fun whenOnlyTabsAttachedThenHasNoStandaloneAttachments() = runTest {
        viewModel.bindTabAttachments(INPUT_TAB)
        viewModel.attachTab(tabAttachment("tab-a"), TabAttachmentSource.TAB_PICKER)

        assertTrue(viewModel.attachmentState.value.hasAttachments)
        assertFalse(viewModel.attachmentState.value.hasStandaloneAttachments)
    }

    @Test
    fun whenTabAttachedThenItIsInStateForTheBoundInput() = runTest {
        viewModel.bindTabAttachments(INPUT_TAB)

        assertTrue(viewModel.attachTab(tabAttachment("tab-a"), TabAttachmentSource.TAB_PICKER))

        assertEquals(listOf(tabAttachment("tab-a")), viewModel.attachmentState.value.tabAttachments)
        assertEquals(listOf(tabAttachment("tab-a")), tabAttachmentRepository.attachments(INPUT_TAB).value)
    }

    @Test
    fun whenTabAttachedBeforeBindingThenNothingIsAttached() = runTest {
        assertFalse(viewModel.attachTab(tabAttachment("tab-a"), TabAttachmentSource.TAB_PICKER))

        assertTrue(viewModel.attachmentState.value.tabAttachments.isEmpty())
    }

    @Test
    fun whenBoundToAnotherInputThenThatInputsTabsAreShown() = runTest {
        tabAttachmentRepository.add("other-input", tabAttachment("tab-b"))
        viewModel.bindTabAttachments(INPUT_TAB)
        viewModel.attachTab(tabAttachment("tab-a"), TabAttachmentSource.TAB_PICKER)

        viewModel.bindTabAttachments("other-input")

        assertEquals(listOf("tab-b"), viewModel.attachmentState.value.tabAttachments.map { it.tabId })
    }

    @Test
    fun whenTabAttachmentRemovedThenItIsDroppedFromStateAndStore() = runTest {
        viewModel.bindTabAttachments(INPUT_TAB)
        viewModel.attachTab(tabAttachment("tab-a"), TabAttachmentSource.TAB_PICKER)
        viewModel.attachTab(tabAttachment("tab-b"), TabAttachmentSource.TAB_PICKER)

        viewModel.removeTabAttachment("tab-a")

        assertEquals(listOf("tab-b"), viewModel.attachmentState.value.tabAttachments.map { it.tabId })
        assertEquals(listOf("tab-b"), tabAttachmentRepository.attachments(INPUT_TAB).value.map { it.tabId })
    }

    @Test
    fun whenAnAttachedTabIsClosedThenItsChipIsDropped() = runTest {
        viewModel.bindTabAttachments(INPUT_TAB)
        viewModel.attachTab(tabAttachment("tab-a"), TabAttachmentSource.TAB_PICKER)
        viewModel.attachTab(tabAttachment("tab-b"), TabAttachmentSource.TAB_PICKER)

        tabAttachmentRepository.clear("tab-a")

        assertEquals(listOf("tab-b"), viewModel.attachmentState.value.tabAttachments.map { it.tabId })
    }

    @Test
    fun whenClearAttachmentsCalledThenTabAttachmentsAreEmpty() = runTest {
        viewModel.bindTabAttachments(INPUT_TAB)
        viewModel.attachTab(tabAttachment("tab-a"), TabAttachmentSource.TAB_PICKER)

        viewModel.clearAttachments()

        assertTrue(viewModel.attachmentState.value.tabAttachments.isEmpty())
        assertTrue(tabAttachmentRepository.attachments(INPUT_TAB).value.isEmpty())
    }

    @Test
    fun whenClearAttachmentsForNewChatCalledThenTabAttachmentsAreEmpty() = runTest {
        viewModel.bindTabAttachments(INPUT_TAB)
        viewModel.attachTab(tabAttachment("tab-a"), TabAttachmentSource.TAB_PICKER)

        viewModel.clearAttachmentsForNewChat()

        assertTrue(viewModel.attachmentState.value.tabAttachments.isEmpty())
        assertTrue(tabAttachmentRepository.attachments(INPUT_TAB).value.isEmpty())
    }

    @Test
    fun whenTabPickerOpensThenAttachableOpenTabsAreListedWithTheInputTabFirst() = runTest {
        givenInputOnCachedWebPage()
        givenOpenTabs(INPUT_TAB to 1L, "tab-b" to 3L, "tab-c" to 2L)
        givenTab("tab-b", "https://example.com/b")
        givenCachedPage("tab-b", "https://example.com/b")
        givenTab("tab-c", "https://example.com/c")
        viewModel.attachTab(tabAttachment("tab-b"), TabAttachmentSource.TAB_PICKER)

        val content = viewModel.tabPickerContent()

        assertEquals(listOf(INPUT_TAB, "tab-b"), content?.candidates?.map { it.tabId })
        assertEquals(INPUT_TAB, content?.currentTabId)
        assertEquals(setOf("tab-b"), content?.attachedTabIds)
        assertEquals(3, content?.limit)
    }

    @Test
    fun whenAnAttachedTabIsNoLongerAttachableThenTheTabPickerListsItLastSoItCanBeUnticked() = runTest {
        givenInputOnCachedWebPage()
        givenOpenTabs(INPUT_TAB to 1L, "tab-gone" to 2L)
        givenTab("tab-gone", "https://example.com/gone")
        viewModel.attachTab(tabAttachment("tab-gone"), TabAttachmentSource.TAB_PICKER)

        val content = viewModel.tabPickerContent()!!
        assertEquals(listOf(INPUT_TAB, "tab-gone"), content.candidates.map { it.tabId })
        assertEquals(setOf("tab-gone"), content.attachedTabIds)

        viewModel.onTabPickerConfirmed(content.candidates, selectedTabIds = emptySet())

        assertTrue(viewModel.attachmentState.value.tabAttachments.isEmpty())
    }

    @Test
    fun whenTabAttachmentsDisabledThenTabPickerIsNotOffered() = runTest {
        givenInputOnCachedWebPage()
        duckChatFeature.chatTabAttachments().setRawStoredState(Toggle.State(enable = false))

        assertFalse(viewModel.offersTabPicker())
        assertNull(viewModel.tabPickerContent())
    }

    @Test
    fun whenSurfaceNeverBoundTabAttachmentsThenTabPickerIsNotOffered() = runTest {
        assertFalse(viewModel.offersTabPicker())
        assertNull(viewModel.tabPickerContent())
    }

    @Test
    fun whenTabPickerConfirmedThenTickedTabsAreAttachedAndUntickedOnesRemoved() = runTest {
        viewModel.bindTabAttachments(INPUT_TAB)
        viewModel.attachTab(tabAttachment("tab-b"), TabAttachmentSource.TAB_PICKER)
        val candidates = listOf(tabAttachment(INPUT_TAB), tabAttachment("tab-b"), tabAttachment("tab-c"))

        viewModel.onTabPickerConfirmed(candidates, selectedTabIds = setOf(INPUT_TAB, "tab-c"))

        assertEquals(listOf(INPUT_TAB, "tab-c"), viewModel.attachmentState.value.tabAttachments.map { it.tabId })
        verify(duckChatPixels, times(3)).fireTabAttached(TabAttachmentSource.TAB_PICKER, DuckChatPixelSurface.ADDRESS_BAR)
        verify(duckChatPixels).fireTabRemoved(DuckChatPixelSurface.ADDRESS_BAR)
    }

    @Test
    fun whenTabPickerConfirmedThenAnAttachedTabItDidNotListStaysAttached() = runTest {
        viewModel.bindTabAttachments(INPUT_TAB)
        viewModel.attachTab(tabAttachment("tab-gone"), TabAttachmentSource.TAB_PICKER)

        viewModel.onTabPickerConfirmed(listOf(tabAttachment(INPUT_TAB)), selectedTabIds = setOf("tab-gone"))

        assertEquals(listOf("tab-gone"), viewModel.attachmentState.value.tabAttachments.map { it.tabId })
    }

    @Test
    fun whenPromptSentWithAttachedTabsThenTheirPagesAreReadBeforeItIsSent() = runTest {
        val cacheRead = holdPageCacheRead()
        givenInputOnCachedWebPage()
        givenTab("tab-b", "https://example.com/b")
        givenCachedPage("tab-b", "https://example.com/b")
        viewModel.attachTab(tabAttachment("tab-b"), TabAttachmentSource.TAB_PICKER)
        viewModel.attachTab(tabAttachment(INPUT_TAB), TabAttachmentSource.TAB_PICKER)
        var sent: String? = null

        viewModel.withTabAttachments { sent = viewModel.takeTabAttachmentsForPrompt().toString() }

        assertNull(sent)
        assertTrue(viewModel.attachmentState.value.tabAttachments.isEmpty())

        cacheRead.complete(Unit)

        assertEquals(
            """[{"title":"Page title","favicon":[],"url":"https:\/\/example.com\/b","content":"content","mimeType":"text\/html","tabId":"tab-b"},""" +
                """{"title":"Page title","favicon":[],"url":"https:\/\/example.com\/page","content":"content","mimeType":"text\/html",""" +
                """"tabId":"input-tab"}]""",
            sent,
        )
        assertNull(viewModel.takeTabAttachmentsForPrompt())
    }

    @Test
    fun whenTabAttachedThenAttachedPixelFiresWithItsSource() = runTest {
        viewModel.bindTabAttachments(INPUT_TAB)

        viewModel.attachTab(tabAttachment("tab-a"), TabAttachmentSource.TAB_PICKER)

        verify(duckChatPixels).fireTabAttached(TabAttachmentSource.TAB_PICKER, DuckChatPixelSurface.ADDRESS_BAR)
    }

    @Test
    fun whenTabPickerShownThenShownPixelFires() = runTest {
        viewModel.bindTabAttachments(INPUT_TAB)

        viewModel.onTabPickerShown()

        verify(duckChatPixels).fireTabPickerShown(TabPickerSource.TAB_PICKER, DuckChatPixelSurface.ADDRESS_BAR)
    }

    @Test
    fun whenTabPickerCanceledThenCanceledPixelFires() = runTest {
        viewModel.bindTabAttachments(INPUT_TAB)

        viewModel.onTabPickerCanceled()

        verify(duckChatPixels).fireTabPickerCanceled(TabPickerSource.TAB_PICKER, DuckChatPixelSurface.ADDRESS_BAR)
    }

    @Test
    fun whenTabIsRefusedThenAttachedPixelDoesNotFire() = runTest {
        viewModel.bindTabAttachments(INPUT_TAB)
        viewModel.attachTab(tabAttachment("tab-a"), TabAttachmentSource.TAB_PICKER)

        assertFalse(viewModel.attachTab(tabAttachment("tab-a"), TabAttachmentSource.TAB_PICKER))

        verify(duckChatPixels, times(1)).fireTabAttached(any(), any())
    }

    @Test
    fun whenTabAttachmentRemovedThenRemovedPixelFires() = runTest {
        viewModel.bindTabAttachments(INPUT_TAB)
        viewModel.attachTab(tabAttachment("tab-a"), TabAttachmentSource.TAB_PICKER)

        viewModel.removeTabAttachment("tab-a")

        verify(duckChatPixels).fireTabRemoved(DuckChatPixelSurface.ADDRESS_BAR)
    }

    @Test
    fun whenRemovingATabThatIsNotAttachedThenRemovedPixelDoesNotFire() = runTest {
        viewModel.bindTabAttachments(INPUT_TAB)

        viewModel.removeTabAttachment("tab-a")

        verify(duckChatPixels, never()).fireTabRemoved(any())
    }

    @Test
    fun whenEveryAttachedTabHasAUsablePageThenOnlyTheSentPixelFires() = runTest {
        givenInputOnCachedWebPage()
        givenTab("tab-b", "https://example.com/b")
        givenCachedPage("tab-b", "https://example.com/b")
        viewModel.attachTab(tabAttachment(INPUT_TAB), TabAttachmentSource.TAB_PICKER)
        viewModel.attachTab(tabAttachment("tab-b"), TabAttachmentSource.TAB_PICKER)

        viewModel.withTabAttachments { viewModel.takeTabAttachmentsForPrompt() }

        verify(duckChatPixels).fireTabsSent(2, DuckChatPixelSurface.ADDRESS_BAR)
        verify(duckChatPixels, never()).fireTabsSubmissionIncomplete(any(), any())
    }

    @Test
    fun whenSomeAttachedTabsHaveNoUsablePageThenSubmissionIsReportedPartial() = runTest {
        givenInputOnCachedWebPage()
        viewModel.attachTab(tabAttachment(INPUT_TAB), TabAttachmentSource.TAB_PICKER)
        viewModel.attachTab(tabAttachment("tab-closed"), TabAttachmentSource.TAB_PICKER)

        viewModel.withTabAttachments { viewModel.takeTabAttachmentsForPrompt() }

        verify(duckChatPixels).fireTabsSent(1, DuckChatPixelSurface.ADDRESS_BAR)
        verify(duckChatPixels).fireTabsSubmissionIncomplete(TabSubmissionOutcome.PARTIAL, DuckChatPixelSurface.ADDRESS_BAR)
    }

    @Test
    fun whenNoAttachedTabHasAUsablePageThenSubmissionIsReportedAllMissing() = runTest {
        viewModel.bindTabAttachments(INPUT_TAB)
        viewModel.attachTab(tabAttachment("tab-closed"), TabAttachmentSource.TAB_PICKER)

        viewModel.withTabAttachments { viewModel.takeTabAttachmentsForPrompt() }

        verify(duckChatPixels).fireTabsSubmissionIncomplete(TabSubmissionOutcome.ALL, DuckChatPixelSurface.ADDRESS_BAR)
    }

    @Test
    fun whenResolvedTabPagesAreNotTakenForAPromptThenNoSubmissionPixelsFire() = runTest {
        givenInputOnCachedWebPage()
        viewModel.attachTab(tabAttachment(INPUT_TAB), TabAttachmentSource.TAB_PICKER)
        viewModel.attachTab(tabAttachment("tab-closed"), TabAttachmentSource.TAB_PICKER)

        viewModel.withTabAttachments {}

        assertNull(viewModel.takeTabAttachmentsForPrompt())
        verify(duckChatPixels, never()).fireTabsSent(any(), any())
        verify(duckChatPixels, never()).fireTabsSubmissionIncomplete(any(), any())
    }

    @Test
    fun whenPromptSentWithoutAttachedTabsThenNoTabPixelFires() = runTest {
        viewModel.bindTabAttachments(INPUT_TAB)

        viewModel.withTabAttachments { viewModel.takeTabAttachmentsForPrompt() }

        verify(duckChatPixels, never()).fireTabsSent(any(), any())
        verify(duckChatPixels, never()).fireTabsSubmissionIncomplete(any(), any())
    }

    @Test
    fun whenPromptSubmittedAgainWhileItsPagesAreReadThenItIsSentOnce() = runTest {
        val cacheRead = holdPageCacheRead()
        givenInputOnCachedWebPage()
        viewModel.attachTab(tabAttachment(INPUT_TAB), TabAttachmentSource.TAB_PICKER)
        var sends = 0

        viewModel.withTabAttachments { sends++ }
        viewModel.withTabAttachments { sends++ }
        cacheRead.complete(Unit)

        assertEquals(1, sends)
    }

    @Test
    fun whenNoAttachedTabHasAUsablePageThenPromptIsSentWithoutPages() = runTest {
        givenInputOnCachedWebPage()
        viewModel.attachTab(tabAttachment(INPUT_TAB), TabAttachmentSource.TAB_PICKER)
        givenTab(INPUT_TAB, "https://example.com/navigated")
        var sent = false
        var pages: JSONArray? = JSONArray()

        viewModel.withTabAttachments {
            sent = true
            pages = viewModel.takeTabAttachmentsForPrompt()
        }

        assertTrue(sent)
        assertNull(pages)
    }

    @Test
    fun whenNoTabIsAttachedThenPromptIsSentWithoutWaitingForThePageCache() = runTest {
        holdPageCacheRead()
        givenInputOnCachedWebPage()
        var sent = false

        viewModel.withTabAttachments { sent = true }

        assertTrue(sent)
        assertNull(viewModel.takeTabAttachmentsForPrompt())
        verify(tabRepository, never()).getTab(any())
    }

    @Test
    fun whenSurfaceNeverBoundTabAttachmentsThenPromptIsSentStraightAway() = runTest {
        holdPageCacheRead()
        tabAttachmentRepository.add(INPUT_TAB, tabAttachment("tab-a"))
        var sent = false

        viewModel.withTabAttachments { sent = true }

        assertTrue(sent)
        assertEquals(listOf("tab-a"), tabAttachmentRepository.attachments(INPUT_TAB).value.map { it.tabId })
    }

    @Test
    fun whenImagesAddedThenHasStandaloneAttachments() = runTest {
        addImages(1)

        assertTrue(viewModel.attachmentState.value.hasStandaloneAttachments)
    }

    @Test
    fun whenFilesAddedThenHasStandaloneAttachments() = runTest {
        addFiles(aFileAttachment())

        assertTrue(viewModel.attachmentState.value.hasStandaloneAttachments)
    }

    @Test
    fun whenTextSelectionAddedThenItIsAttachedToThatTab() = runTest {
        viewModel.addAttachments("tab-1", textSelection = "selected words", files = emptyList())

        assertEquals(listOf("selected words"), viewModel.attachmentState.value.textSelections.map { it.text })
    }

    @Test
    fun whenBoundWithNoSelectionsThenNothingIsAttached() = runTest {
        viewModel.bindTextSelections("tab-1")

        assertTrue(viewModel.attachmentState.value.textSelections.isEmpty())
    }

    @Test
    fun whenBoundToADifferentTabThenOtherTabsSelectionsAreNotShown() = runTest {
        textSelectionRepository.add("tab-other", "not mine", "https://example.com")

        viewModel.bindTextSelections("tab-1")

        assertTrue(viewModel.attachmentState.value.textSelections.isEmpty())
    }

    @Test
    fun whenTextSelectionRemovedThenItIsDroppedFromState() = runTest {
        viewModel.addAttachments("tab-1", textSelection = "keep me", files = emptyList())
        viewModel.addAttachments("tab-1", textSelection = "remove me", files = emptyList())
        val idToRemove = viewModel.attachmentState.value.textSelections.last().id

        viewModel.removeTextSelection(idToRemove)

        assertEquals(listOf("keep me"), viewModel.attachmentState.value.textSelections.map { it.text })
    }

    @Test
    fun whenTextSelectionsConsumedThenTheyAreClearedFromState() = runTest {
        viewModel.addAttachments("tab-1", textSelection = "selected words", files = emptyList())

        viewModel.getTextSelectionsJson()

        assertTrue(viewModel.attachmentState.value.textSelections.isEmpty())
        verify(selectionJourney).onPromptSubmitted("tab-1")
    }

    @Test
    fun whenNoTextSelectionsToConsumeThenJourneyNotSubmitted() = runTest {
        viewModel.bindTextSelections("tab-1")

        viewModel.getTextSelectionsJson()

        verify(selectionJourney, never()).onPromptSubmitted(any())
    }

    @Test
    fun whenNotBoundThenTextSelectionsJsonIsNull() = runTest {
        assertNull(viewModel.getTextSelectionsJson())
    }

    @Test
    fun whenImageRemovedByIdThenItIsNoLongerInState() = runTest {
        addImages(2)
        val idToRemove = viewModel.attachmentState.value.images[0].id

        viewModel.removeImageAttachment(idToRemove)

        val remaining = viewModel.attachmentState.value.images
        assertEquals(1, remaining.size)
        assertTrue(remaining.none { it.id == idToRemove })
    }

    @Test
    fun whenRemovingNonExistentImageIdThenListUnchanged() = runTest {
        addImages(2)

        viewModel.removeImageAttachment("nonexistent-id")

        assertEquals(2, viewModel.attachmentState.value.images.size)
    }

    @Test
    fun whenClearAttachmentsCalledThenImagesAreEmpty() = runTest {
        addImages(2)

        viewModel.clearAttachments()

        assertTrue(viewModel.attachmentState.value.images.isEmpty())
    }

    @Test
    fun whenClearAttachmentsForNewChatCalledThenImagesAreEmpty() = runTest {
        addImages(2)

        viewModel.clearAttachmentsForNewChat()

        assertTrue(viewModel.attachmentState.value.images.isEmpty())
    }

    @Test
    fun whenFileRemovedByIdThenItIsNoLongerInState() = runTest {
        val file = aFileAttachment(id = "file-1")
        addFiles(file)

        viewModel.removeFileAttachment("file-1")

        assertTrue(viewModel.attachmentState.value.files.isEmpty())
    }

    @Test
    fun whenRemovingNonExistentFileIdThenListUnchanged() = runTest {
        addFiles(aFileAttachment(), aFileAttachment())

        viewModel.removeFileAttachment("nonexistent-id")

        assertEquals(2, viewModel.attachmentState.value.files.size)
    }

    @Test
    fun whenClearAttachmentsCalledThenFilesAreEmpty() = runTest {
        addFiles(aFileAttachment())

        viewModel.clearAttachments()

        assertTrue(viewModel.attachmentState.value.files.isEmpty())
    }

    @Test
    fun whenClearAttachmentsForNewChatCalledThenFilesAreEmpty() = runTest {
        addFiles(aFileAttachment())

        viewModel.clearAttachmentsForNewChat()

        assertTrue(viewModel.attachmentState.value.files.isEmpty())
    }

    @Test
    fun whenProcessFileReturnsNullThenFileNotAdded() = runTest {
        val uri: Uri = mock()

        viewModel.onFilesPicked(listOf(uri), AttachmentEntryPoint.ATTACHMENT_MENU)
        advanceUntilIdle()

        assertTrue(viewModel.attachmentState.value.files.isEmpty())
    }

    @Test
    fun whenUnderFileLimitThenFileLimitErrorIsNull() = runTest {
        val limits = FileLimits(maxPerConversation = 3)
        modelStateFlow.value = ModelState(attachmentLimits = AttachmentLimits(files = limits))
        addFiles(aFileAttachment(), aFileAttachment())

        assertNull(viewModel.attachmentState.value.fileLimitError)
    }

    @Test
    fun whenTotalFilesOverConversationLimitThenFileLimitErrorShown() = runTest {
        val limits = FileLimits(maxPerConversation = 2)
        modelStateFlow.value = ModelState(attachmentLimits = AttachmentLimits(files = limits))
        selectDuckAiTab()
        advanceUntilIdle()
        limitsHandler.addConversationFilesSent(2)
        addFiles(aFileAttachment())

        assertEquals("File conversation limit reached", viewModel.attachmentState.value.fileLimitError)
    }

    @Test
    fun whenConversationFilesSentCountedInTotal() = runTest {
        val limits = FileLimits(maxPerConversation = 3)
        modelStateFlow.value = ModelState(attachmentLimits = AttachmentLimits(files = limits))
        selectDuckAiTab()
        advanceUntilIdle()
        limitsHandler.addConversationFilesSent(2)
        addFiles(aFileAttachment(), aFileAttachment())

        assertNotNull(viewModel.attachmentState.value.fileLimitError)
    }

    @Test
    fun whenFileSizeWithinLimitThenFileSizeErrorIsNull() = runTest {
        val maxBytes = 5L * 1024 * 1024
        val limits = FileLimits(maxFileSizeBytes = maxBytes)
        modelStateFlow.value = ModelState(attachmentLimits = AttachmentLimits(files = limits))
        addFiles(aFileAttachment(sizeBytes = maxBytes - 1))

        assertNull(viewModel.attachmentState.value.fileSizeError)
    }

    @Test
    fun whenFileSizeExceedsLimitThenFileSizeErrorShown() = runTest {
        val maxBytes = 5L * 1024 * 1024
        val limits = FileLimits(maxFileSizeBytes = maxBytes)
        modelStateFlow.value = ModelState(attachmentLimits = AttachmentLimits(files = limits))
        addFiles(aFileAttachment(sizeBytes = maxBytes + 1))

        assertEquals("File too large", viewModel.attachmentState.value.fileSizeError)
    }

    @Test
    fun whenFilesHaveDifferentSizesThenOnlyFilesAboveLimitAreMarkedOversized() = runTest {
        val maxBytes = 5L * 1024 * 1024
        modelStateFlow.value = ModelState(attachmentLimits = AttachmentLimits(files = FileLimits(maxFileSizeBytes = maxBytes)))
        addFiles(
            aFileAttachment(id = "small", sizeBytes = maxBytes - 1),
            aFileAttachment(id = "exact", sizeBytes = maxBytes),
            aFileAttachment(id = "large", sizeBytes = maxBytes + 1),
        )

        assertEquals(setOf("large"), viewModel.attachmentState.value.oversizedFileIds)
    }

    @Test
    fun whenFileSizeLimitChangesThenExistingFileOversizeStateUpdates() = runTest {
        val maxBytes = 5L * 1024 * 1024
        addFiles(aFileAttachment(id = "file", sizeBytes = maxBytes + 1))
        assertEquals(setOf("file"), viewModel.attachmentState.value.oversizedFileIds)

        modelStateFlow.value = ModelState(attachmentLimits = AttachmentLimits(files = FileLimits(maxFileSizeBytes = maxBytes * 2)))
        advanceUntilIdle()
        assertTrue(viewModel.attachmentState.value.oversizedFileIds.isEmpty())

        modelStateFlow.value = ModelState(attachmentLimits = AttachmentLimits(files = FileLimits(maxFileSizeBytes = maxBytes)))
        advanceUntilIdle()
        assertEquals(setOf("file"), viewModel.attachmentState.value.oversizedFileIds)
    }

    @Test
    fun whenOversizedFileRemovedThenFileSizeErrorClears() = runTest {
        val maxBytes = 5L * 1024 * 1024
        val limits = FileLimits(maxFileSizeBytes = maxBytes)
        modelStateFlow.value = ModelState(attachmentLimits = AttachmentLimits(files = limits))
        val file = aFileAttachment(id = "big-file", sizeBytes = maxBytes + 1)
        addFiles(file)
        assertNotNull(viewModel.attachmentState.value.fileSizeError)

        viewModel.removeFileAttachment("big-file")

        assertNull(viewModel.attachmentState.value.fileSizeError)
    }

    @Test
    fun whenFilePageCountWithinLimitThenPageCountErrorIsNull() = runTest {
        val limits = FileLimits(maxPagesPerFile = 10)
        modelStateFlow.value = ModelState(attachmentLimits = AttachmentLimits(files = limits))
        addFiles(aFileAttachment(pageCount = 10))

        assertNull(viewModel.attachmentState.value.filePageCountError)
    }

    @Test
    fun whenFilePageCountExceedsLimitThenPageCountErrorShown() = runTest {
        val limits = FileLimits(maxPagesPerFile = 10)
        modelStateFlow.value = ModelState(attachmentLimits = AttachmentLimits(files = limits))
        addFiles(aFileAttachment(pageCount = 11))

        assertEquals("Too many pages", viewModel.attachmentState.value.filePageCountError)
    }

    @Test
    fun whenNonPdfFileHasNoPageCountThenPageCountErrorIsNull() = runTest {
        val limits = FileLimits(maxPagesPerFile = 5)
        modelStateFlow.value = ModelState(attachmentLimits = AttachmentLimits(files = limits))
        addFiles(aFileAttachment(mimeType = "text/plain", pageCount = null))

        assertNull(viewModel.attachmentState.value.filePageCountError)
    }

    @Test
    fun whenAFileHasTooManyPagesThenOnlyThatFileIsAtFault() = runTest {
        modelStateFlow.value = ModelState(attachmentLimits = AttachmentLimits(files = FileLimits(maxPagesPerFile = 10)))
        addFiles(aFileAttachment(id = "long", pageCount = 11), aFileAttachment(id = "short", pageCount = 2))

        assertEquals(setOf("long"), viewModel.attachmentState.value.tooManyPagesFileIds)
    }

    @Test
    fun whenALimitErrorIsReportedThenTheFooterShowsItAsPersistent() = runTest {
        viewModel.reportLimitError(errorScope, "Too many pages")

        errorStore.shown(errorScope).test {
            val shown = awaitItem()
            assertEquals("Too many pages", shown?.message)
            assertEquals(NativeInputError.Lifetime.PERSISTENT, shown?.lifetime)
        }
    }

    @Test
    fun whenATemporaryLimitErrorIsReportedThenTheFooterShowsItAsTemporary() = runTest {
        viewModel.reportLimitError(errorScope, "Selection limit reached", NativeInputError.Lifetime.TEMPORARY)

        errorStore.shown(errorScope).test {
            assertEquals(NativeInputError.Lifetime.TEMPORARY, awaitItem()?.lifetime)
        }
    }

    @Test
    fun whenTheLimitErrorStopsApplyingThenTheFooterClears() = runTest {
        viewModel.reportLimitError(errorScope, "Too many pages")

        viewModel.reportLimitError(errorScope, null)

        errorStore.shown(errorScope).test {
            assertNull(awaitItem())
        }
    }

    @Test
    fun whenTheSameLimitErrorIsReportedAgainThenANewerErrorStaysOnTop() = runTest {
        val newer = NativeInputError(key = "page_context", message = "Can't read page", lifetime = NativeInputError.Lifetime.TEMPORARY)
        viewModel.reportLimitError(errorScope, "Too many pages")
        errorStore.show(errorScope, newer)

        viewModel.reportLimitError(errorScope, "Too many pages")

        errorStore.shown(errorScope).test {
            assertEquals(newer, awaitItem())
        }
    }

    @Test
    fun whenAnExpiredTemporaryLimitErrorIsReportedAgainAfterADetachThenItDoesNotComeBack() = runTest {
        viewModel.reportLimitError(errorScope, "Selection limit reached", NativeInputError.Lifetime.TEMPORARY)
        advanceTimeBy(TEMPORARY_ERROR_DURATION.inWholeMilliseconds + 1)
        viewModel.reportLimitError(null, null)

        viewModel.reportLimitError(errorScope, "Selection limit reached", NativeInputError.Lifetime.TEMPORARY)

        errorStore.shown(errorScope).test {
            assertNull(awaitItem())
        }
    }

    @Test
    fun whenATemporaryLimitErrorClearsAndHappensAgainThenItShowsAgain() = runTest {
        viewModel.reportLimitError(errorScope, "Selection limit reached", NativeInputError.Lifetime.TEMPORARY)
        advanceTimeBy(TEMPORARY_ERROR_DURATION.inWholeMilliseconds + 1)
        viewModel.reportLimitError(errorScope, null)

        viewModel.reportLimitError(errorScope, "Selection limit reached", NativeInputError.Lifetime.TEMPORARY)

        errorStore.shown(errorScope).test {
            assertEquals("Selection limit reached", awaitItem()?.message)
        }
    }

    @Test
    fun whenTheLimitErrorMovesToAnotherScopeThenTheOldScopeClears() = runTest {
        val otherScope = NativeInputErrorScope(tabId = "other", contextual = false)
        viewModel.reportLimitError(errorScope, "Too many pages")

        viewModel.reportLimitError(otherScope, "Too many pages")

        errorStore.shown(errorScope).test {
            assertNull(awaitItem())
        }
    }

    @Test
    fun whenTooManyPagesFileRemovedThenPageCountErrorClears() = runTest {
        val limits = FileLimits(maxPagesPerFile = 5)
        modelStateFlow.value = ModelState(attachmentLimits = AttachmentLimits(files = limits))
        val file = aFileAttachment(id = "big-pdf", pageCount = 100)
        addFiles(file)
        assertNotNull(viewModel.attachmentState.value.filePageCountError)

        viewModel.removeFileAttachment("big-pdf")

        assertNull(viewModel.attachmentState.value.filePageCountError)
    }

    @Test
    fun whenTotalFileSizeWithinLimitThenFileTotalSizeErrorIsNull() = runTest {
        val maxTotal = 5L * 1024 * 1024
        val limits = FileLimits(maxTotalFileSizeBytes = maxTotal)
        modelStateFlow.value = ModelState(attachmentLimits = AttachmentLimits(files = limits))
        addFiles(aFileAttachment(sizeBytes = maxTotal - 1))

        assertNull(viewModel.attachmentState.value.fileTotalSizeError)
    }

    @Test
    fun whenTotalFileSizeExactlyAtLimitThenFileTotalSizeErrorIsNull() = runTest {
        val maxTotal = 5L * 1024 * 1024
        val limits = FileLimits(maxTotalFileSizeBytes = maxTotal)
        modelStateFlow.value = ModelState(attachmentLimits = AttachmentLimits(files = limits))
        addFiles(aFileAttachment(sizeBytes = maxTotal))

        assertNull(viewModel.attachmentState.value.fileTotalSizeError)
    }

    @Test
    fun whenCurrentSessionFilesExceedTotalLimitThenFileTotalSizeErrorShown() = runTest {
        val maxTotal = 5L * 1024 * 1024
        val limits = FileLimits(maxTotalFileSizeBytes = maxTotal)
        modelStateFlow.value = ModelState(attachmentLimits = AttachmentLimits(files = limits))
        addFiles(aFileAttachment(sizeBytes = maxTotal + 1))

        assertEquals("Total file size limit exceeded", viewModel.attachmentState.value.fileTotalSizeError)
    }

    @Test
    fun whenMultipleFilesTogetherExceedTotalLimitThenFileTotalSizeErrorShown() = runTest {
        val maxTotal = 5L * 1024 * 1024
        val limits = FileLimits(maxTotalFileSizeBytes = maxTotal)
        modelStateFlow.value = ModelState(attachmentLimits = AttachmentLimits(files = limits))
        addFiles(
            aFileAttachment(sizeBytes = 3L * 1024 * 1024),
            aFileAttachment(sizeBytes = 3L * 1024 * 1024),
        )

        assertEquals("Total file size limit exceeded", viewModel.attachmentState.value.fileTotalSizeError)
    }

    @Test
    fun whenConversationFileSizeSentPushesTotalOverLimitInDuckAiModeThenFileTotalSizeErrorShown() = runTest {
        val maxTotal = 5L * 1024 * 1024
        val limits = FileLimits(maxTotalFileSizeBytes = maxTotal)
        modelStateFlow.value = ModelState(attachmentLimits = AttachmentLimits(files = limits))
        selectDuckAiTab()
        advanceUntilIdle()
        limitsHandler.addConversationFileSizeSent(4L * 1024 * 1024)
        addFiles(aFileAttachment(sizeBytes = 2L * 1024 * 1024))

        assertEquals("Total file size limit exceeded", viewModel.attachmentState.value.fileTotalSizeError)
    }

    @Test
    fun whenConversationFileSizeSentAloneExceedsLimitInDuckAiModeThenFileTotalSizeErrorShown() = runTest {
        val maxTotal = 5L * 1024 * 1024
        val limits = FileLimits(maxTotalFileSizeBytes = maxTotal)
        modelStateFlow.value = ModelState(attachmentLimits = AttachmentLimits(files = limits))
        selectDuckAiTab()
        advanceUntilIdle()
        limitsHandler.addConversationFileSizeSent(maxTotal + 1)

        assertEquals("Total file size limit exceeded", viewModel.attachmentState.value.fileTotalSizeError)
    }

    @Test
    fun whenNotInDuckAiModeConversationFileSizeSentIsNotCountedTowardsTotal() = runTest {
        val maxTotal = 5L * 1024 * 1024
        val limits = FileLimits(maxTotalFileSizeBytes = maxTotal)
        modelStateFlow.value = ModelState(attachmentLimits = AttachmentLimits(files = limits))
        limitsHandler.addConversationFileSizeSent(maxTotal + 1)
        addFiles(aFileAttachment(sizeBytes = 1024L))

        assertNull(viewModel.attachmentState.value.fileTotalSizeError)
    }

    @Test
    fun whenFileRemovedSoTotalDropsBelowLimitThenFileTotalSizeErrorClears() = runTest {
        val maxTotal = 5L * 1024 * 1024
        val limits = FileLimits(maxTotalFileSizeBytes = maxTotal)
        modelStateFlow.value = ModelState(attachmentLimits = AttachmentLimits(files = limits))
        val bigFile = aFileAttachment(id = "big-file", sizeBytes = 3L * 1024 * 1024)
        addFiles(bigFile, aFileAttachment(sizeBytes = 3L * 1024 * 1024))
        assertNotNull(viewModel.attachmentState.value.fileTotalSizeError)

        viewModel.removeFileAttachment("big-file")

        assertNull(viewModel.attachmentState.value.fileTotalSizeError)
    }

    @Test
    fun whenClearAttachmentsForNewChatCalledThenConversationFileSizeSentIsReset() = runTest {
        val maxTotal = 5L * 1024 * 1024
        val limits = FileLimits(maxTotalFileSizeBytes = maxTotal)
        modelStateFlow.value = ModelState(attachmentLimits = AttachmentLimits(files = limits))
        selectDuckAiTab()
        advanceUntilIdle()
        limitsHandler.addConversationFileSizeSent(maxTotal + 1)

        viewModel.clearAttachmentsForNewChat()

        assertNull(viewModel.attachmentState.value.fileTotalSizeError)
        assertEquals(0L, limitsHandler.conversationFilesUsed.value.sizeBytes)
    }

    @Test
    fun whenNoFilesThenGetFileAttachmentsReturnsEmptyList() = runTest {
        assertTrue(viewModel.getFileAttachments().isEmpty())
    }

    @Test
    fun whenFilesAddedThenGetFileAttachmentsReturnsThem() = runTest {
        addFiles(aFileAttachment(), aFileAttachment())

        assertEquals(2, viewModel.getFileAttachments().size)
    }

    @Test
    fun whenNoFilesThenGetFileAttachmentsJsonReturnsNull() = runTest {
        assertNull(viewModel.getFileAttachmentsJson())
    }

    @Test
    fun whenFilesAddedThenGetFileAttachmentsJsonContainsCorrectFields() = runTest {
        addFiles(aFileAttachment(fileName = "doc.pdf", mimeType = "application/pdf", base64Data = "base64abc"))

        val json = viewModel.getFileAttachmentsJson()

        assertNotNull(json)
        assertEquals(1, json!!.length())
        val item = json.getJSONObject(0)
        assertEquals("base64abc", item.getString("data"))
        assertEquals("doc.pdf", item.getString("fileName"))
        assertEquals("application/pdf", item.getString("mimeType"))
    }

    @Test
    fun whenNoImagesThenGetImageAttachmentsReturnsEmptyList() = runTest {
        assertTrue(viewModel.getImageAttachments().isEmpty())
    }

    @Test
    fun whenImagesAddedThenGetImageAttachmentsReturnsThem() = runTest {
        addImages(2)

        assertEquals(2, viewModel.getImageAttachments().size)
    }

    @Test
    fun whenNoImagesThenGetImageAttachmentsJsonReturnsNull() = runTest {
        assertNull(viewModel.getImageAttachmentsJson())
    }

    @Test
    fun whenImagesAddedThenGetImageAttachmentsJsonContainsCorrectFields() = runTest {
        addImages(1, base64 = "abc123", format = "jpeg")

        val json = viewModel.getImageAttachmentsJson()

        assertNotNull(json)
        assertEquals(1, json!!.length())
        val item = json.getJSONObject(0)
        assertEquals("abc123", item.getString("data"))
        assertEquals("jpeg", item.getString("format"))
    }

    @Test
    fun whenContentResolverReturnsNullStreamThenImageAttachmentListRemainsUnchanged() = runTest {
        val contentResolver: android.content.ContentResolver = mock()
        whenever(context.contentResolver).thenReturn(contentResolver)
        whenever(contentResolver.openInputStream(any())).thenReturn(null)
        val uri: Uri = mock()

        viewModel.onImagesPicked(listOf(uri), AttachmentViewModel.ImageSource.PHOTO_LIBRARY)
        advanceUntilIdle()

        assertTrue(viewModel.attachmentState.value.images.isEmpty())
    }

    @Test
    fun whenMixedAttachmentsPickedWithFileMimeTypeThenFileIsAdded() = runTest {
        val contentResolver: android.content.ContentResolver = mock()
        whenever(context.contentResolver).thenReturn(contentResolver)
        val fileUri: Uri = mock()
        whenever(contentResolver.getType(fileUri)).thenReturn("application/pdf")
        val file = aFileAttachment()
        fileAttachmentProcessor.givenProcessFileReturns(fileUri, file)

        viewModel.onMixedAttachmentsPicked(listOf(fileUri), AttachmentViewModel.ImageSource.PHOTO_LIBRARY, AttachmentEntryPoint.SHARE)
        advanceUntilIdle()

        assertEquals(1, viewModel.attachmentState.value.files.size)
    }

    @Test
    fun whenFileAddedBeforeModelsLoadThenItIsAttachedOnceTheyLoad() = runTest {
        val uri = givenSharedPdf("content://com.other.app.provider/doc.pdf", providerPackage = "com.other.app")
        modelStateFlow.value = ModelState()

        viewModel.addAttachments("tab-1", textSelection = null, files = listOf(uri))
        advanceUntilIdle()
        assertTrue(viewModel.attachmentState.value.files.isEmpty())

        modelStateFlow.value = ModelState(models = listOf(aModel(id = "m1", supportedFileTypes = listOf("application/pdf"))), selectedModelId = "m1")
        advanceUntilIdle()

        assertEquals(1, viewModel.attachmentState.value.files.size)
    }

    @Test
    fun whenFileFromAnotherAppsProviderAddedThenItIsAttached() = runTest {
        val uri = givenSharedPdf("content://com.other.app.provider/doc.pdf", providerPackage = "com.other.app")

        viewModel.addAttachments("tab-1", textSelection = null, files = listOf(uri))
        advanceUntilIdle()

        assertEquals(1, viewModel.attachmentState.value.files.size)
    }

    @Test
    fun whenFileFromOwnProviderAddedThenItIsDropped() = runTest {
        val uri = givenSharedPdf("content://com.duckduckgo.provider/private.pdf", providerPackage = ownPackage)

        viewModel.addAttachments("tab-1", textSelection = null, files = listOf(uri))
        advanceUntilIdle()

        assertTrue(viewModel.attachmentState.value.files.isEmpty())
    }

    @Test
    fun whenDownloadFromOwnProviderAddedThenItIsAttached() = runTest {
        val uri = givenSharedPdf("content://$ownPackage.provider/external_files/Download/doc.pdf", providerPackage = ownPackage)

        viewModel.addAttachments("tab-1", textSelection = null, files = listOf(uri))
        advanceUntilIdle()

        assertEquals(1, viewModel.attachmentState.value.files.size)
    }

    @Test
    fun whenAppSpecificExternalFileFromOwnProviderAddedThenItIsDropped() = runTest {
        val uri = givenSharedPdf("content://$ownPackage.provider/external_files/Download/../Android/data/doc.pdf", providerPackage = ownPackage)

        viewModel.addAttachments("tab-1", textSelection = null, files = listOf(uri))
        advanceUntilIdle()

        assertTrue(viewModel.attachmentState.value.files.isEmpty())
    }

    @Test
    fun whenOwnProviderPathCannotBeResolvedThenItIsDroppedWithoutCrashing() = runTest {
        val uri = givenSharedPdf("content://$ownPackage.provider/external_files/Download/a%00.pdf", providerPackage = ownPackage)

        viewModel.addAttachments("tab-1", textSelection = null, files = listOf(uri))
        advanceUntilIdle()

        assertTrue(viewModel.attachmentState.value.files.isEmpty())
    }

    @Test
    fun whenOwnProviderFileAddedWithEncodedUserIdPrefixThenItIsDropped() = runTest {
        val uri = givenSharedPdf("content://0%40$ownPackage.provider/sync/recovery.pdf", providerPackage = ownPackage)

        viewModel.addAttachments("tab-1", textSelection = null, files = listOf(uri))
        advanceUntilIdle()

        assertTrue(viewModel.attachmentState.value.files.isEmpty())
    }

    @Test
    fun whenOwnProviderFileAddedWithUserIdPrefixThenItIsDropped() = runTest {
        val uri = givenSharedPdf("content://0@$ownPackage.provider/sync/recovery.pdf", providerPackage = ownPackage)

        viewModel.addAttachments("tab-1", textSelection = null, files = listOf(uri))
        advanceUntilIdle()

        assertTrue(viewModel.attachmentState.value.files.isEmpty())
    }

    @Test
    fun whenFileSchemeUriAddedThenItIsDropped() = runTest {
        val uri = givenSharedPdf("file:///data/data/com.duckduckgo/private.pdf", providerPackage = null)

        viewModel.addAttachments("tab-1", textSelection = null, files = listOf(uri))
        advanceUntilIdle()

        assertTrue(viewModel.attachmentState.value.files.isEmpty())
    }

    @Test
    fun whenFileTypeUnsupportedBySelectedModelAddedThenItIsDropped() = runTest {
        val uri = givenSharedPdf("content://com.other.app.provider/doc.pdf", providerPackage = "com.other.app")
        modelStateFlow.value = ModelState(
            models = listOf(
                aModel(id = "m1", supportedFileTypes = listOf("text/plain")),
                aModel(id = "m2", supportedFileTypes = listOf("application/pdf")),
            ),
            selectedModelId = "m1",
        )

        viewModel.addAttachments("tab-1", textSelection = null, files = listOf(uri))
        advanceUntilIdle()

        assertTrue(viewModel.attachmentState.value.files.isEmpty())
    }

    @Test
    fun whenImageSharedAndImageUploadDisabledThenItIsDropped() = runTest {
        val uri = givenSharedPdf("content://com.other.app.provider/photo.jpg", providerPackage = "com.other.app")
        whenever(context.contentResolver.getType(uri)).thenReturn("image/jpeg")
        whenever(duckChatInternal.isImageUploadEnabled()).thenReturn(false)
        modelStateFlow.value = ModelState(models = listOf(aModel(id = "m1", supportsImageUpload = true)), selectedModelId = "m1")

        viewModel.addAttachments("tab-1", textSelection = null, files = listOf(uri))
        advanceUntilIdle()

        assertTrue(viewModel.attachmentState.value.images.isEmpty())
    }

    @Test
    fun whenImageSharedAndImageUploadEnabledThenItIsAdded() = runTest {
        val uri = givenSharedPdf("content://com.other.app.provider/photo.jpg", providerPackage = "com.other.app")
        whenever(context.contentResolver.getType(uri)).thenReturn("image/jpeg")
        whenever(context.contentResolver.openInputStream(uri)).thenAnswer { java.io.ByteArrayInputStream(ByteArray(8)) }
        whenever(duckChatInternal.isImageUploadEnabled()).thenReturn(true)
        modelStateFlow.value = ModelState(models = listOf(aModel(id = "m1", supportsImageUpload = true)), selectedModelId = "m1")

        viewModel.addAttachments("tab-1", textSelection = null, files = listOf(uri))
        advanceUntilIdle()

        assertEquals(1, viewModel.attachmentState.value.images.size)
    }

    @Test
    fun whenPendingImageAddedThenItLoadsAndBlocksSendingUntilItArrives() = runTest {
        val download = CompletableDeferred<ImageAttachment?>()
        viewModel.addPendingAttachments(INPUT_TAB, pendingImageToken(download))
        advanceUntilIdle()

        val loading = viewModel.attachmentState.value
        assertNotNull(loading.pendingImage)
        assertTrue(loading.isImageLoading)
        assertTrue(loading.blocksSending)
        assertTrue(loading.hasStandaloneAttachments)
        assertTrue(loading.images.isEmpty())

        download.complete(pendingImage)
        advanceUntilIdle()

        val loaded = viewModel.attachmentState.value
        assertNull(loaded.pendingImage)
        assertFalse(loaded.isImageLoading)
        assertFalse(loaded.blocksSending)
        assertEquals(listOf(pendingImage), loaded.images)
    }

    @Test
    fun whenAttachmentsAreOverALimitThenTheyBlockSending() {
        assertTrue(AttachmentViewModel.AttachmentState(images = listOf(pendingImage), imageLimitError = "limit").blocksSending)
        assertTrue(AttachmentViewModel.AttachmentState(images = listOf(pendingImage), fileSizeError = "size").blocksSending)
        assertFalse(AttachmentViewModel.AttachmentState(imageLimitError = "limit").blocksSending)
        assertFalse(AttachmentViewModel.AttachmentState(images = listOf(pendingImage)).blocksSending)
    }

    @Test
    fun whenPromptIsOverTheLengthLimitThenItBlocksSending() {
        assertTrue(AttachmentViewModel.AttachmentState(promptLength = PromptLength(count = 16_001, limit = 16_000)).blocksSending)
        assertFalse(AttachmentViewModel.AttachmentState(promptLength = PromptLength(count = 16_000, limit = 16_000)).blocksSending)
    }

    @Test
    fun whenPendingImageFailsThenItIsGoneAndTheFailureIsReportedForTheTab() = runTest {
        viewModel.addPendingAttachments(INPUT_TAB, pendingImageToken(CompletableDeferred(value = null)))
        advanceUntilIdle()

        val state = viewModel.attachmentState.value
        assertNull(state.pendingImage)
        assertFalse(state.isImageLoading)
        assertFalse(state.hasAttachments)
        assertNull(viewModel.getImageAttachmentsJson())
        assertEquals(setOf(INPUT_TAB), imageAttachmentFailures.tabIds.value)
    }

    @Test
    fun whenPendingImageDownloadIsCancelledElsewhereThenItIsGoneAndTheFailureIsReportedForTheTab() = runTest {
        val download = CompletableDeferred<ImageAttachment?>()
        viewModel.addPendingAttachments(INPUT_TAB, pendingImageToken(download))
        advanceUntilIdle()

        download.cancel()
        advanceUntilIdle()

        val state = viewModel.attachmentState.value
        assertNull(state.pendingImage)
        assertFalse(state.isImageLoading)
        assertEquals(setOf(INPUT_TAB), imageAttachmentFailures.tabIds.value)
    }

    @Test
    fun whenPendingImageRemovedThenItIsGoneSendingIsUnblockedAndItsDownloadIsCancelled() = runTest {
        val download = CompletableDeferred<ImageAttachment?>()
        viewModel.addPendingAttachments(INPUT_TAB, pendingImageToken(download))
        advanceUntilIdle()

        viewModel.removePendingImage()
        advanceUntilIdle()

        val state = viewModel.attachmentState.value
        assertNull(state.pendingImage)
        assertFalse(state.isImageLoading)
        assertFalse(state.hasAttachments)
        assertTrue(download.isCancelled)
        assertTrue(imageAttachmentFailures.tabIds.value.isEmpty())
    }

    @Test
    fun whenPendingImageStartsLoadingThenAnEarlierFailureForTheTabIsCleared() = runTest {
        imageAttachmentFailures.report(INPUT_TAB)

        viewModel.addPendingAttachments(INPUT_TAB, pendingImageToken(CompletableDeferred()))
        advanceUntilIdle()

        assertTrue(imageAttachmentFailures.tabIds.value.isEmpty())
    }

    @Test
    fun whenPendingImageHasNoModelYetThenItShowsLoadingAndBlocksSending() = runTest {
        viewModel.addPendingAttachments(INPUT_TAB, pendingImageToken(CompletableDeferred(pendingImage), model = CompletableDeferred()))
        advanceUntilIdle()

        assertNotNull(viewModel.attachmentState.value.pendingImage)
        assertTrue(viewModel.attachmentState.value.isImageLoading)
        assertTrue(viewModel.attachmentState.value.images.isEmpty())
    }

    @Test
    fun whenNoModelTakesThePendingImageThenNothingIsAttachedAndItsDownloadIsCancelled() = runTest {
        val download = CompletableDeferred<ImageAttachment?>()
        viewModel.addPendingAttachments(INPUT_TAB, pendingImageToken(download, model = CompletableDeferred(value = null)))
        advanceUntilIdle()

        assertFalse(viewModel.attachmentState.value.hasAttachments)
        assertNull(viewModel.attachmentState.value.pendingImage)
        assertTrue(download.isCancelled)
    }

    @Test
    fun whenNoModelTakesThePendingImageInARunningChatThenTheImageIsStillAttached() = runTest {
        viewModel.addPendingAttachments(
            INPUT_TAB,
            pendingImageToken(CompletableDeferred(pendingImage), model = CompletableDeferred(value = null)),
            startsNewChat = false,
        )
        advanceUntilIdle()

        assertEquals(1, viewModel.attachmentState.value.images.size)
        assertNull(viewModel.attachmentState.value.pendingImage)
    }

    @Test
    fun whenPendingImageModelIsTheSelectedOneThenTheModelIsLeftAlone() = runTest {
        modelStateFlow.value = ModelState(models = listOf(imageModel), selectedModelId = imageModel.id)

        viewModel.addPendingAttachments(INPUT_TAB, pendingImageToken(CompletableDeferred(pendingImage)))
        advanceUntilIdle()

        assertNull(nativeInputStateStore.stateForTab(INPUT_TAB).value.newChatModelId)
        verify(modelManager, never()).selectModel(any())
        assertEquals(1, viewModel.attachmentState.value.images.size)
    }

    @Test
    fun whenPendingImageModelIsNotSelectedAndNewChatsResetTheModelThenOnlyTheTabsNewChatMovesToIt() = runTest {
        modelStateFlow.value = ModelState(models = listOf(aModel(id = "text"), imageModel), selectedModelId = "text")

        viewModel.addPendingAttachments(INPUT_TAB, pendingImageToken(CompletableDeferred(pendingImage)))
        advanceUntilIdle()

        assertEquals(imageModel.id, nativeInputStateStore.stateForTab(INPUT_TAB).value.newChatModelId)
        verify(modelManager, never()).selectModel(any())
        assertEquals(1, viewModel.attachmentState.value.images.size)
    }

    @Test
    fun whenPendingImageModelIsNotSelectedAndNewChatsKeepTheModelThenItIsSelected() = runTest {
        resetModelForNewChats.setRawStoredState(Toggle.State(enable = false))
        modelStateFlow.value = ModelState(models = listOf(aModel(id = "text"), imageModel), selectedModelId = "text")

        viewModel.addPendingAttachments(INPUT_TAB, pendingImageToken(CompletableDeferred(pendingImage)))
        advanceUntilIdle()

        assertNull(nativeInputStateStore.stateForTab(INPUT_TAB).value.newChatModelId)
        verify(modelManager).selectModel(imageModel)
    }

    @Test
    fun whenPendingImageIsAddedToARunningChatThenTheModelIsLeftAlone() = runTest {
        resetModelForNewChats.setRawStoredState(Toggle.State(enable = false))
        modelStateFlow.value = ModelState(models = listOf(aModel(id = "text"), imageModel), selectedModelId = "text")

        viewModel.addPendingAttachments(INPUT_TAB, pendingImageToken(CompletableDeferred(pendingImage)), startsNewChat = false)
        advanceUntilIdle()

        assertNull(nativeInputStateStore.stateForTab(INPUT_TAB).value.newChatModelId)
        verify(modelManager, never()).selectModel(any())
        assertEquals(1, viewModel.attachmentState.value.images.size)
    }

    @Test
    fun whenPendingImageAddedTwiceThenItIsAttachedOnce() = runTest {
        val token = pendingImageToken(CompletableDeferred(pendingImage))

        viewModel.addPendingAttachments(INPUT_TAB, token)
        viewModel.addPendingAttachments(INPUT_TAB, token)
        advanceUntilIdle()

        assertEquals(1, viewModel.attachmentState.value.images.size)
    }

    @Test
    fun whenInputGoesAwayWhileImageLoadsThenItsDownloadIsCancelled() = runTest {
        val download = CompletableDeferred<ImageAttachment?>()
        viewModel.addPendingAttachments(INPUT_TAB, pendingImageToken(download))
        advanceUntilIdle()

        viewModel.viewModelScope.cancel()

        assertTrue(download.isCancelled)
    }

    @Test
    fun whenPendingImageCameFromAnotherModeThenNothingIsAttachedAndItsDownloadIsCancelled() = runTest {
        val download = CompletableDeferred<ImageAttachment?>()
        val token = pendingChatAttachmentsStore.put(PendingChatAttachment.Image(download, CompletableDeferred(imageModel), BrowserMode.FIRE))

        viewModel.addPendingAttachments(INPUT_TAB, token)
        advanceUntilIdle()

        assertFalse(viewModel.attachmentState.value.hasAttachments)
        assertNull(viewModel.attachmentState.value.pendingImage)
        assertTrue(download.isCancelled)
    }

    @Test
    fun whenPendingAttachmentsTokenIsUnknownThenNothingIsAttached() = runTest {
        val download = CompletableDeferred<ImageAttachment?>()
        pendingImageToken(download)

        viewModel.addPendingAttachments(INPUT_TAB, "forged")
        advanceUntilIdle()

        assertFalse(viewModel.attachmentState.value.hasAttachments)
        assertFalse(download.isCancelled)
    }

    private val pendingImage = ImageAttachment(id = "pending", bitmap = mock(), base64Data = "data", format = "jpeg")

    private val imageModel = aModel(id = "image", supportsImageUpload = true)

    private fun pendingImageToken(
        download: CompletableDeferred<ImageAttachment?>,
        model: CompletableDeferred<AIChatModel?> = CompletableDeferred(imageModel),
    ): String = pendingChatAttachmentsStore.put(PendingChatAttachment.Image(download, model, BrowserMode.REGULAR))

    @Test
    fun whenPendingTabsAddedThenTheyAreAttachedInTheGivenOrder() = runTest {
        givenTabsOnCachedPages("tab-b", "tab-a")
        val token = pendingChatAttachmentsStore.put(PendingChatAttachment.Tabs(listOf("tab-b", "tab-a"), BrowserMode.REGULAR))

        viewModel.addPendingAttachments(INPUT_TAB, token)
        viewModel.bindTabAttachments(INPUT_TAB)
        advanceUntilIdle()

        assertEquals(listOf("tab-b", "tab-a"), viewModel.attachmentState.value.tabAttachments.map { it.tabId })
    }

    @Test
    fun whenPendingTabHasNoUsablePageThenItIsLeftOut() = runTest {
        givenTabsOnCachedPages("tab-a")
        givenTab("tab-uncached", "https://example.com/tab-uncached")
        val token = pendingChatAttachmentsStore.put(PendingChatAttachment.Tabs(listOf("tab-uncached", "tab-a"), BrowserMode.REGULAR))

        viewModel.addPendingAttachments(INPUT_TAB, token)
        viewModel.bindTabAttachments(INPUT_TAB)
        advanceUntilIdle()

        assertEquals(listOf("tab-a"), viewModel.attachmentState.value.tabAttachments.map { it.tabId })
    }

    @Test
    fun whenPendingTabsExceedTheLimitThenTheOnesPastItAreNotAttached() = runTest {
        val limit = tabAttachmentRepository.limit()
        val tabIds = (0..limit).map { "tab-$it" }
        givenTabsOnCachedPages(*tabIds.toTypedArray())
        val token = pendingChatAttachmentsStore.put(PendingChatAttachment.Tabs(tabIds, BrowserMode.REGULAR))

        viewModel.addPendingAttachments(INPUT_TAB, token)
        viewModel.bindTabAttachments(INPUT_TAB)
        advanceUntilIdle()

        assertEquals(tabIds.take(limit), viewModel.attachmentState.value.tabAttachments.map { it.tabId })
    }

    @Test
    fun whenPendingTabsAddedThenAttachedPixelFiresOncePerAttachedTab() = runTest {
        givenTabsOnCachedPages("tab-a", "tab-b")
        givenTab("tab-uncached", "https://example.com/tab-uncached")
        val token = pendingChatAttachmentsStore.put(PendingChatAttachment.Tabs(listOf("tab-a", "tab-uncached", "tab-b"), BrowserMode.REGULAR))

        viewModel.addPendingAttachments(INPUT_TAB, token)
        advanceUntilIdle()

        verify(duckChatPixels, times(2)).fireTabAttached(TabAttachmentSource.TAB_MANAGER, DuckChatPixelSurface.ADDRESS_BAR)
        verify(duckChatPixels, times(2)).fireTabAttached(any(), any())
    }

    @Test
    fun whenPendingTabsTokenIsUnknownThenNothingIsAttached() = runTest {
        givenTabsOnCachedPages("tab-a")
        pendingChatAttachmentsStore.put(PendingChatAttachment.Tabs(listOf("tab-a"), BrowserMode.REGULAR))

        viewModel.addPendingAttachments(INPUT_TAB, "forged")
        viewModel.bindTabAttachments(INPUT_TAB)
        advanceUntilIdle()

        assertTrue(viewModel.attachmentState.value.tabAttachments.isEmpty())
        verify(duckChatPixels, never()).fireTabAttached(any(), any())
    }

    private suspend fun givenTabsOnCachedPages(vararg tabIds: String) {
        tabIds.forEach {
            givenTab(it, "https://example.com/$it")
            givenCachedPage(it, "https://example.com/$it")
        }
    }

    private val ownPackage = "com.duckduckgo.mobile.android"

    private fun givenSharedPdf(rawUri: String, providerPackage: String?): Uri {
        val uri = Uri.parse(rawUri)
        val contentResolver: android.content.ContentResolver = mock()
        val packageManager: android.content.pm.PackageManager = mock()
        whenever(context.contentResolver).thenReturn(contentResolver)
        whenever(context.packageManager).thenReturn(packageManager)
        whenever(context.packageName).thenReturn(ownPackage)
        whenever(contentResolver.getType(uri)).thenReturn("application/pdf")
        modelStateFlow.value = ModelState(models = listOf(aModel(id = "m1", supportedFileTypes = listOf("application/pdf"))), selectedModelId = "m1")
        uri.authority?.substringAfterLast('@')?.let { authority ->
            val provider = providerPackage?.let { android.content.pm.ProviderInfo().apply { packageName = it } }
            whenever(packageManager.resolveContentProvider(authority, 0)).thenReturn(provider)
        }
        fileAttachmentProcessor.givenProcessFileReturns(uri, aFileAttachment())
        return uri
    }

    @Test
    fun whenMixedAttachmentsPickedWithImageMimeTypeThenUriNotRoutedToFileProcessor() = runTest {
        val contentResolver: android.content.ContentResolver = mock()
        whenever(context.contentResolver).thenReturn(contentResolver)
        val imageUri: Uri = mock()
        whenever(contentResolver.getType(imageUri)).thenReturn("image/jpeg")

        viewModel.onMixedAttachmentsPicked(listOf(imageUri), AttachmentViewModel.ImageSource.PHOTO_LIBRARY, AttachmentEntryPoint.SHARE)
        advanceUntilIdle()

        assertTrue(viewModel.attachmentState.value.files.isEmpty())
    }

    @Test
    fun whenMixedAttachmentsPickedWithBothTypesThenEachIsRoutedCorrectly() = runTest {
        val contentResolver: android.content.ContentResolver = mock()
        whenever(context.contentResolver).thenReturn(contentResolver)
        val imageUri: Uri = mock()
        val fileUri: Uri = mock()
        whenever(contentResolver.getType(imageUri)).thenReturn("image/png")
        whenever(contentResolver.getType(fileUri)).thenReturn("application/pdf")
        val file = aFileAttachment()
        fileAttachmentProcessor.givenProcessFileReturns(fileUri, file)
        whenever(contentResolver.openInputStream(imageUri)).thenReturn(null)

        viewModel.onMixedAttachmentsPicked(listOf(imageUri, fileUri), AttachmentViewModel.ImageSource.PHOTO_LIBRARY, AttachmentEntryPoint.SHARE)
        advanceUntilIdle()

        assertEquals(1, viewModel.attachmentState.value.files.size)
        assertTrue(viewModel.attachmentState.value.images.isEmpty())
    }

    @Test
    fun whenMixedAttachmentsPickedAndProcessFileReturnsNullThenFileNotAdded() = runTest {
        val contentResolver: android.content.ContentResolver = mock()
        whenever(context.contentResolver).thenReturn(contentResolver)
        val uri: Uri = mock()
        whenever(contentResolver.getType(uri)).thenReturn("application/pdf")

        viewModel.onMixedAttachmentsPicked(listOf(uri), AttachmentViewModel.ImageSource.PHOTO_LIBRARY, AttachmentEntryPoint.SHARE)
        advanceUntilIdle()

        assertTrue(viewModel.attachmentState.value.files.isEmpty())
    }

    @Test
    fun whenMixedAttachmentsPickedAndMimeTypeIsNullThenUriRoutedToFileProcessor() = runTest {
        val contentResolver: android.content.ContentResolver = mock()
        whenever(context.contentResolver).thenReturn(contentResolver)
        val uri: Uri = mock()
        whenever(contentResolver.getType(uri)).thenReturn(null)
        val file = aFileAttachment()
        fileAttachmentProcessor.givenProcessFileReturns(uri, file)

        viewModel.onMixedAttachmentsPicked(listOf(uri), AttachmentViewModel.ImageSource.PHOTO_LIBRARY, AttachmentEntryPoint.SHARE)
        advanceUntilIdle()

        assertEquals(1, viewModel.attachmentState.value.files.size)
    }

    @Test
    fun whenAttachMenuShownThenAttachMenuShownPixelFiredWithSurface() = runTest {
        selectDuckAiTab()
        advanceUntilIdle()

        viewModel.onAttachMenuShown()

        verify(duckChatPixels).fireAttachMenuShown(DuckChatPixelSurface.DUCK_AI)
    }

    @Test
    fun whenAttachMenuItemSelectedThenItemSelectedPixelFiredWithItemAndSurface() = runTest {
        selectDuckAiTab()
        advanceUntilIdle()

        AttachMenuItem.entries.forEach { viewModel.onAttachMenuItemSelected(it) }

        AttachMenuItem.entries.forEach {
            verify(duckChatPixels).fireAttachMenuItemSelected(it, DuckChatPixelSurface.DUCK_AI)
        }
    }

    @Test
    fun whenImagePickedFromPhotoLibraryThenImageAttachedPixelFiredWithPhotoLibrarySource() = runTest {
        val uri = givenImageDecodes()

        viewModel.onImagesPicked(listOf(uri), AttachmentViewModel.ImageSource.PHOTO_LIBRARY)
        advanceUntilIdle()

        verify(duckChatPixels).fireImageAttached(eq("photo_library"), any())
    }

    @Test
    fun whenImageCapturedFromCameraThenImageAttachedPixelFiredWithCameraSource() = runTest {
        val uri = givenImageDecodes()

        viewModel.onImagesPicked(listOf(uri), AttachmentViewModel.ImageSource.CAMERA)
        advanceUntilIdle()

        verify(duckChatPixels).fireImageAttached(eq("camera"), any())
    }

    @Test
    fun whenImageDecodeFailsThenImageAttachedPixelNotFired() = runTest {
        val contentResolver: android.content.ContentResolver = mock()
        whenever(context.contentResolver).thenReturn(contentResolver)
        whenever(contentResolver.openInputStream(any())).thenReturn(null)
        val uri: Uri = mock()

        viewModel.onImagesPicked(listOf(uri), AttachmentViewModel.ImageSource.PHOTO_LIBRARY)
        advanceUntilIdle()

        verify(duckChatPixels, never()).fireImageAttached(any(), any())
    }

    @Test
    fun whenImageExceedsPerTurnLimitThenImageValidationFailedCountExceeded() = runTest {
        modelStateFlow.value = ModelState(attachmentLimits = AttachmentLimits(images = ImageLimits(maxPerTurn = 1, maxPerConversation = 10)))
        addImages(1)
        val uri = givenImageDecodes()

        viewModel.onImagesPicked(listOf(uri), AttachmentViewModel.ImageSource.PHOTO_LIBRARY)
        advanceUntilIdle()

        verify(duckChatPixels).fireImageValidationFailed(eq("count_exceeded"), any())
        verify(duckChatPixels, never()).fireImageAttached(any(), any())
    }

    @Test
    fun whenImageDecodeFailsThenImageValidationFailedOther() = runTest {
        val contentResolver: android.content.ContentResolver = mock()
        whenever(context.contentResolver).thenReturn(contentResolver)
        whenever(contentResolver.openInputStream(any())).thenReturn(null)
        val uri: Uri = mock()

        viewModel.onImagesPicked(listOf(uri), AttachmentViewModel.ImageSource.PHOTO_LIBRARY)
        advanceUntilIdle()

        verify(duckChatPixels).fireImageValidationFailed(eq("other"), any())
        verify(duckChatPixels, never()).fireImageAttached(any(), any())
    }

    @Test
    fun whenImageRemovedThenImageRemovedPixelFired() = runTest {
        addImages(1)
        val id = viewModel.attachmentState.value.images[0].id

        viewModel.removeImageAttachment(id)

        verify(duckChatPixels).fireImageRemoved(any())
    }

    @Test
    fun whenFileRemovedThenFileRemovedPixelFired() = runTest {
        addFiles(aFileAttachment(id = "file-1"))

        viewModel.removeFileAttachment("file-1")

        verify(duckChatPixels).fireFileRemoved(any())
    }

    @Test
    fun whenFileAddedWithinLimitsThenFileAttachedPixelFired() = runTest {
        addFiles(aFileAttachment())
        advanceUntilIdle()

        verify(duckChatPixels).fireFileAttached(any(), any())
    }

    @Test
    fun whenFileAddedWithinLimitsThenValidationFailedPixelNotFired() = runTest {
        addFiles(aFileAttachment())
        advanceUntilIdle()

        verify(duckChatPixels, never()).fireFileValidationFailed(any(), any(), any())
    }

    @Test
    fun whenFileExceedsSizeLimitThenValidationFailedPixelFiredWithSizeExceeded() = runTest {
        val maxBytes = 5L * 1024 * 1024
        val limits = FileLimits(maxFileSizeBytes = maxBytes, maxTotalFileSizeBytes = 100L * 1024 * 1024)
        modelStateFlow.value = ModelState(attachmentLimits = AttachmentLimits(files = limits))
        addFiles(aFileAttachment(sizeBytes = maxBytes + 1))
        advanceUntilIdle()

        verify(duckChatPixels).fireFileValidationFailed(eq("size_exceeded"), any(), any())
        verify(duckChatPixels, never()).fireFileAttached(any(), any())
    }

    @Test
    fun whenFileExceedsConversationLimitThenValidationFailedPixelFiredWithCountExceeded() = runTest {
        val limits = FileLimits(maxPerConversation = 2)
        modelStateFlow.value = ModelState(attachmentLimits = AttachmentLimits(files = limits))
        selectDuckAiTab()
        advanceUntilIdle()
        limitsHandler.addConversationFilesSent(2)

        addFiles(aFileAttachment())
        advanceUntilIdle()

        verify(duckChatPixels).fireFileValidationFailed(eq("count_exceeded"), any(), any())
        verify(duckChatPixels, never()).fireFileAttached(any(), any())
    }

    @Test
    fun whenFileExceedsPageCountThenValidationFailedPixelFiredWithPageCountExceeded() = runTest {
        val limits = FileLimits(maxPagesPerFile = 10)
        modelStateFlow.value = ModelState(attachmentLimits = AttachmentLimits(files = limits))
        addFiles(aFileAttachment(pageCount = 11))
        advanceUntilIdle()

        verify(duckChatPixels).fireFileValidationFailed(eq("page_count_exceeded"), any(), any())
        verify(duckChatPixels, never()).fireFileAttached(any(), any())
    }

    @Test
    fun whenProcessFileReturnsNullThenValidationFailedPixelFiredWithOther() = runTest {
        val uri: Uri = mock()

        viewModel.onFilesPicked(listOf(uri), AttachmentEntryPoint.ATTACHMENT_MENU)
        advanceUntilIdle()

        verify(duckChatPixels).fireFileValidationFailed(eq("other"), any(), any())
        verify(duckChatPixels, never()).fireFileAttached(any(), any())
    }

    @Test
    fun whenFilePickedFromNewChatHintThenFileAttachedPixelHasNewChatHintEntryPoint() = runTest {
        addFiles(aFileAttachment(), entryPoint = AttachmentEntryPoint.NEW_CHAT_HINT)
        advanceUntilIdle()

        verify(duckChatPixels).fireFileAttached(any(), eq(AttachmentEntryPoint.NEW_CHAT_HINT))
    }

    @Test
    fun whenFilePickedFromAttachmentMenuThenFileAttachedPixelHasAttachmentMenuEntryPoint() = runTest {
        addFiles(aFileAttachment(), entryPoint = AttachmentEntryPoint.ATTACHMENT_MENU)
        advanceUntilIdle()

        verify(duckChatPixels).fireFileAttached(any(), eq(AttachmentEntryPoint.ATTACHMENT_MENU))
    }

    @Test
    fun whenFileFromNewChatHintExceedsSizeLimitThenValidationFailedPixelHasNewChatHintEntryPoint() = runTest {
        val maxBytes = 5L * 1024 * 1024
        val limits = FileLimits(maxFileSizeBytes = maxBytes, maxTotalFileSizeBytes = 100L * 1024 * 1024)
        modelStateFlow.value = ModelState(attachmentLimits = AttachmentLimits(files = limits))
        addFiles(aFileAttachment(sizeBytes = maxBytes + 1), entryPoint = AttachmentEntryPoint.NEW_CHAT_HINT)
        advanceUntilIdle()

        verify(duckChatPixels).fireFileValidationFailed(eq("size_exceeded"), any(), eq(AttachmentEntryPoint.NEW_CHAT_HINT))
    }

    @Test
    fun whenProcessFileReturnsNullForNewChatHintThenValidationFailedPixelHasNewChatHintEntryPoint() = runTest {
        viewModel.onFilesPicked(listOf(mock()), AttachmentEntryPoint.NEW_CHAT_HINT)
        advanceUntilIdle()

        verify(duckChatPixels).fireFileValidationFailed(eq("other"), any(), eq(AttachmentEntryPoint.NEW_CHAT_HINT))
    }

    @Test
    fun whenFileSharedIntoDuckAiThenFileAttachedPixelHasShareEntryPoint() = runTest {
        val uri = givenSharedPdf("content://com.other.app.provider/doc.pdf", providerPackage = "com.other.app")

        viewModel.addAttachments("tab-1", textSelection = null, files = listOf(uri))
        advanceUntilIdle()

        verify(duckChatPixels).fireFileAttached(any(), eq(AttachmentEntryPoint.SHARE))
    }

    @Test
    fun whenSharedFileFailsProcessingThenValidationFailedPixelHasShareEntryPoint() = runTest {
        val uri = givenSharedPdf("content://com.other.app.provider/doc.pdf", providerPackage = "com.other.app")
        fileAttachmentProcessor.givenProcessFileReturns(uri, null)

        viewModel.addAttachments("tab-1", textSelection = null, files = listOf(uri))
        advanceUntilIdle()

        verify(duckChatPixels).fireFileValidationFailed(eq("other"), any(), eq(AttachmentEntryPoint.SHARE))
    }

    @Test
    fun whenImagePastedFromAnotherAppThenItIsAttachedWithPasteSource() = runTest {
        givenPasteAttachments(enabled = true)
        val uri = givenCopiedImage("content://media/external/images/media/1")

        val consumed = viewModel.onContentPasted(listOf(uri))
        advanceUntilIdle()

        assertTrue(consumed)
        assertEquals(1, viewModel.attachmentState.value.images.size)
        verify(duckChatPixels).fireImageAttached(eq("paste"), any())
    }

    @Test
    fun whenImagePastedIntoExistingChatWhoseModelTakesOnlyFilesThenItIsDropped() = runTest {
        givenPasteAttachments(enabled = true)
        val uri = givenCopiedImage("content://media/external/images/media/1")
        givenExistingChat(globalSupportsImages = true, chatModelSupportsImages = false, chatModelFileTypes = listOf("application/pdf"))
        effectiveModelFlow.value = EffectiveModel.Resolved(chatId = "chat-1", modelId = "chat-model")
        advanceUntilIdle()

        viewModel.onContentPasted(listOf(uri))
        advanceUntilIdle()

        assertTrue(viewModel.attachmentState.value.images.isEmpty())
    }

    @Test
    fun whenFilePastedFromOwnProviderThenItIsDropped() = runTest {
        givenPasteAttachments(enabled = true)
        val uri = givenSharedPdf("content://com.duckduckgo.provider/private.pdf", providerPackage = ownPackage)

        viewModel.onContentPasted(listOf(uri))
        advanceUntilIdle()

        assertTrue(viewModel.attachmentState.value.files.isEmpty())
    }

    @Test
    fun whenPasteAttachmentsDisabledThenPastedFileIsNotConsumed() = runTest {
        givenPasteAttachments(enabled = false)
        val uri = givenSharedPdf("content://com.other.app.provider/doc.pdf", providerPackage = "com.other.app")

        val consumed = viewModel.onContentPasted(listOf(uri))
        advanceUntilIdle()

        assertFalse(consumed)
        assertTrue(viewModel.attachmentState.value.files.isEmpty())
    }

    private fun givenPasteAttachments(enabled: Boolean) {
        val toggle: Toggle = mock<Toggle>().also { whenever(it.isEnabled()).thenReturn(enabled) }
        whenever(duckChatFeature.nativeInputPasteAttachments()).thenReturn(toggle)
        viewModel = buildViewModel()
    }

    private fun givenCopiedImage(rawUri: String): Uri {
        val uri = Uri.parse(rawUri)
        val contentResolver: android.content.ContentResolver = mock()
        val packageManager: android.content.pm.PackageManager = mock()
        whenever(context.contentResolver).thenReturn(contentResolver)
        whenever(context.packageManager).thenReturn(packageManager)
        whenever(context.packageName).thenReturn(ownPackage)
        whenever(contentResolver.getType(uri)).thenReturn("image/png")
        whenever(contentResolver.openInputStream(uri)).thenAnswer { java.io.ByteArrayInputStream(ByteArray(8)) }
        whenever(duckChatInternal.isImageUploadEnabled()).thenReturn(true)
        modelStateFlow.value = ModelState(models = listOf(aModel(id = "m1", supportsImageUpload = true)), selectedModelId = "m1")
        return uri
    }

    private fun givenImageDecodes(): Uri {
        val contentResolver: android.content.ContentResolver = mock()
        whenever(context.contentResolver).thenReturn(contentResolver)
        val uri: Uri = mock()
        whenever(contentResolver.openInputStream(uri))
            .thenAnswer { java.io.ByteArrayInputStream(ByteArray(8)) }
        whenever(contentResolver.getType(uri)).thenReturn("image/png")
        return uri
    }

    private fun addImages(
        count: Int,
        base64: String = "data",
        format: String = "png",
    ) {
        val bitmap: Bitmap = mock()
        val newImages = (1..count).map {
            ImageAttachment(
                id = UUID.randomUUID().toString(),
                bitmap = bitmap,
                base64Data = base64,
                format = format,
            )
        }
        viewModel.imageAttachments.value += newImages
    }

    private fun addFiles(vararg attachments: FileAttachment, entryPoint: AttachmentEntryPoint = AttachmentEntryPoint.ATTACHMENT_MENU) {
        for (attachment in attachments) {
            val uri: Uri = mock()
            fileAttachmentProcessor.givenProcessFileReturns(uri, attachment)
            viewModel.onFilesPicked(listOf(uri), entryPoint)
        }
    }

    private fun aFileAttachment(
        id: String = UUID.randomUUID().toString(),
        fileName: String = "test.pdf",
        mimeType: String = "application/pdf",
        sizeBytes: Long = 1024L,
        base64Data: String = "filedata",
        pageCount: Int? = null,
    ): FileAttachment = FileAttachment(
        id = id,
        uri = mock(),
        fileName = fileName,
        mimeType = mimeType,
        sizeBytes = sizeBytes,
        base64Data = base64Data,
        pageCount = pageCount,
    )

    private fun aModel(
        id: String,
        supportsImageUpload: Boolean = false,
        supportedFileTypes: List<String> = emptyList(),
    ) = AIChatModel(
        id = id,
        name = id,
        displayName = id,
        shortName = id,
        accessTier = emptyList(),
        isAccessible = true,
        supportsImageUpload = supportsImageUpload,
        supportedFileTypes = supportedFileTypes,
    )

    private class FakeLimitsHandler : LimitsHandler {
        private val _conversationImagesSent = MutableStateFlow(0)
        override val conversationImagesSent: StateFlow<Int> = _conversationImagesSent

        private val _conversationFilesUsed = MutableStateFlow(ConversationFileUsage(0, 0L))
        override val conversationFilesUsed: StateFlow<ConversationFileUsage> = _conversationFilesUsed

        override fun setConversationImagesUsed(count: Int) {
            _conversationImagesSent.value = count
        }

        override fun setConversationFilesUsed(count: Int, sizeBytes: Long) {
            _conversationFilesUsed.value = ConversationFileUsage(count, sizeBytes)
        }

        fun addConversationImagesSent(count: Int) {
            _conversationImagesSent.value += count
        }

        fun addConversationFilesSent(count: Int) {
            _conversationFilesUsed.value = _conversationFilesUsed.value.copy(count = _conversationFilesUsed.value.count + count)
        }

        fun addConversationFileSizeSent(sizeBytes: Long) {
            _conversationFilesUsed.value = _conversationFilesUsed.value.copy(sizeBytes = _conversationFilesUsed.value.sizeBytes + sizeBytes)
        }
    }

    private class FakeFileAttachmentProcessor : FileAttachmentProcessor {
        private val responses = mutableMapOf<Uri, FileAttachment?>()

        fun givenProcessFileReturns(uri: Uri, attachment: FileAttachment?) {
            responses[uri] = attachment
        }

        override suspend fun processFile(context: Context, uri: Uri): FileAttachment? = responses[uri]
    }

    @Test
    fun whenSetPageContextThenAttachmentStateAndGetterReflectIt() = runTest {
        val pageContext = PageContextAttachment(title = "Example", url = "https://example.com", tabId = "tab-1")

        viewModel.setPageContext(pageContext)

        assertEquals(pageContext, viewModel.attachmentState.value.pageContext)
        assertEquals(pageContext, viewModel.getPageContext())
    }

    @Test
    fun whenSetPageContextTwiceThenLatestReplaces() = runTest {
        viewModel.setPageContext(PageContextAttachment("First", "https://first.com", "tab-1"))
        val latest = PageContextAttachment("Second", "https://second.com", "tab-2")

        viewModel.setPageContext(latest)

        assertEquals(latest, viewModel.attachmentState.value.pageContext)
    }

    @Test
    fun whenRemovePageContextThenStateIsNull() = runTest {
        viewModel.setPageContext(PageContextAttachment("Example", "https://example.com", "tab-1"))

        viewModel.removePageContext()

        assertNull(viewModel.attachmentState.value.pageContext)
        assertNull(viewModel.getPageContext())
    }

    @Test
    fun whenOnlyPageContextPresentThenHasAttachmentsIsTrue() = runTest {
        viewModel.setPageContext(PageContextAttachment("Example", "https://example.com", "tab-1"))

        assertTrue(viewModel.attachmentState.value.hasAttachments)
    }

    @Test
    fun whenClearAttachmentsThenPageContextCleared() = runTest {
        viewModel.setPageContext(PageContextAttachment("Example", "https://example.com", "tab-1"))

        viewModel.clearAttachments()

        assertNull(viewModel.attachmentState.value.pageContext)
    }

    @Test
    fun whenAdoptingImagesThenTheyAppearInStateWithBase64Preserved() = runTest {
        val png = validPngBase64()

        viewModel.adopt(images = listOf(SubmittedImage(data = png, format = "png")), files = emptyList())

        val adopted = viewModel.getImageAttachments()
        assertEquals(1, adopted.size)
        assertEquals(png, adopted.first().base64Data)
        assertEquals("png", adopted.first().format)
    }

    @Test
    fun whenAdoptingAnUndecodableImageThenItIsStillAdoptedWithAPlaceholderBitmap() = runTest {
        viewModel.adopt(images = listOf(SubmittedImage(data = "not-base64-image-bytes", format = "png")), files = emptyList())

        val adopted = viewModel.getImageAttachments()
        assertEquals(1, adopted.size)
        assertEquals("not-base64-image-bytes", adopted.first().base64Data)
        assertFalse(adopted.first().bitmap.isRecycled)
    }

    @Test
    fun whenAdoptingFilesThenSizeIsDerivedFromTheDecodedBytes() = runTest {
        val base64 = Base64.encodeToString(ByteArray(1024), Base64.NO_WRAP)

        viewModel.adopt(
            images = emptyList(),
            files = listOf(SubmittedFile(data = base64, fileName = "doc.pdf", mimeType = "application/pdf")),
        )

        val adopted = viewModel.getFileAttachments()
        assertEquals(1, adopted.size)
        assertEquals("doc.pdf", adopted.first().fileName)
        assertEquals(1024L, adopted.first().sizeBytes)
        assertNull(adopted.first().pageCount)
    }

    @Test
    fun whenAdoptedAttachmentIsRemovedThenItLeavesTheReplyPayload() = runTest {
        viewModel.adopt(images = listOf(SubmittedImage(data = validPngBase64(), format = "png")), files = emptyList())
        val id = viewModel.getImageAttachments().first().id

        viewModel.removeImageAttachment(id)

        assertNull(viewModel.getImageAttachmentsJson())
    }

    @Test
    fun whenSubmittedFileAttachmentIsRemovedThenItLeavesTheReplyPayload() = runTest {
        val base64 = Base64.encodeToString(ByteArray(1024), Base64.NO_WRAP)
        viewModel.adopt(
            images = emptyList(),
            files = listOf(SubmittedFile(data = base64, fileName = "doc.pdf", mimeType = "application/pdf")),
        )
        val id = viewModel.getFileAttachments().first().id

        viewModel.removeFileAttachment(id)

        assertNull(viewModel.getFileAttachmentsJson())
    }

    @Test
    fun whenAdoptCalledAgainThenPreviouslyAdoptedBitmapsAreRecycled() = runTest {
        viewModel.adopt(images = listOf(SubmittedImage(data = validPngBase64(), format = "png")), files = emptyList())
        val firstRoundBitmap = viewModel.getImageAttachments().first().bitmap

        viewModel.adopt(images = listOf(SubmittedImage(data = validPngBase64(), format = "png")), files = emptyList())
        advanceUntilIdle()

        assertTrue(firstRoundBitmap.isRecycled)
    }

    @Test
    fun whenPastedTextDisabledThenLongInsertionStaysInline() = runTest {
        assertFalse(viewModel.onTextInserted("a".repeat(5_000)))

        assertTrue(viewModel.getPastedTexts().isEmpty())
        assertNull(viewModel.attachmentState.value.promptLength)
    }

    @Test
    fun whenLongTextInsertedThenItBecomesAStandaloneAttachment() = runTest {
        enablePastedText()

        assertTrue(viewModel.onTextInserted("a".repeat(4_000)))
        advanceUntilIdle()

        val state = viewModel.attachmentState.value
        assertEquals(1, state.pastedTexts.size)
        assertTrue(state.hasAttachments)
        assertTrue(state.hasStandaloneAttachments)
    }

    @Test
    fun whenShortTextInsertedThenItStaysInline() = runTest {
        enablePastedText()

        assertFalse(viewModel.onTextInserted("a".repeat(3_999)))
        advanceUntilIdle()

        assertFalse(viewModel.attachmentState.value.hasAttachments)
    }

    @Test
    fun whenPastedTextsAddedThenJsonKeepsPasteOrder() = runTest {
        enablePastedText()
        val first = "first\n" + "a".repeat(4_000)
        val second = "second " + "b".repeat(4_000)

        viewModel.onTextInserted(first)
        viewModel.onTextInserted(second)

        val json = viewModel.getPastedTextsJson()!!
        assertEquals(2, json.length())
        assertEquals(first, json.getJSONObject(0).getString("content"))
        assertEquals(second, json.getJSONObject(1).getString("content"))
        assertEquals(setOf("content"), json.getJSONObject(0).keys().asSequence().toSet())
    }

    @Test
    fun whenNoPastedTextsThenJsonIsNull() = runTest {
        assertNull(viewModel.getPastedTextsJson())
    }

    @Test
    fun whenPastedTextEditedThenContentAndLengthFollow() = runTest {
        enablePastedText()
        viewModel.onTextInserted("a".repeat(4_000))
        val id = viewModel.getPastedTexts().first().id

        viewModel.updatePastedText(id, "short")

        assertEquals("short", viewModel.getPastedTexts().single().content)
        assertEquals(5, viewModel.attachmentState.value.promptLength?.count)
    }

    @Test
    fun whenPastedTextRemovedThenItLeavesThePayload() = runTest {
        enablePastedText()
        viewModel.onTextInserted("a".repeat(4_000))

        viewModel.removePastedText(viewModel.getPastedTexts().first().id)

        assertNull(viewModel.getPastedTextsJson())
    }

    @Test
    fun whenLongTextInsertedThenPastedTextAttachedPixelFires() = runTest {
        enablePastedText()

        viewModel.onTextInserted("a".repeat(4_000))

        verify(duckChatPixels).firePastedTextAttached(any())
    }

    @Test
    fun whenShortTextInsertedThenPastedTextAttachedPixelDoesNotFire() = runTest {
        enablePastedText()

        viewModel.onTextInserted("a".repeat(3_999))

        verify(duckChatPixels, never()).firePastedTextAttached(any())
    }

    @Test
    fun whenPastedTextSavedThenPastedTextEditedPixelFires() = runTest {
        enablePastedText()
        viewModel.onTextInserted("a".repeat(4_000))

        viewModel.updatePastedText(viewModel.getPastedTexts().first().id, "short")

        verify(duckChatPixels).firePastedTextEdited(any())
    }

    @Test
    fun whenPastedTextRemovedThenPastedTextRemovedPixelFires() = runTest {
        enablePastedText()
        viewModel.onTextInserted("a".repeat(4_000))

        viewModel.removePastedText(viewModel.getPastedTexts().first().id)

        verify(duckChatPixels).firePastedTextRemoved(any())
    }

    @Test
    fun whenUnknownPastedTextRemovedThenPastedTextRemovedPixelDoesNotFire() = runTest {
        viewModel.removePastedText("missing")

        verify(duckChatPixels, never()).firePastedTextRemoved(any())
    }

    @Test
    fun whenAttachmentsClearedThenPastedTextRemovedPixelDoesNotFire() = runTest {
        enablePastedText()
        viewModel.onTextInserted("a".repeat(4_000))

        viewModel.clearAttachments()

        verify(duckChatPixels, never()).firePastedTextRemoved(any())
    }

    @Test
    fun whenPastedTextSheetOpenedThenSheetOpenedPixelFires() = runTest {
        viewModel.onPastedTextSheetOpened()

        verify(duckChatPixels).firePastedTextSheetOpened(any())
    }

    @Test
    fun whenAttachmentsClearedThenPastedTextsCleared() = runTest {
        enablePastedText()
        viewModel.onTextInserted("a".repeat(4_000))

        viewModel.clearAttachments()

        assertTrue(viewModel.getPastedTexts().isEmpty())
        assertFalse(viewModel.attachmentState.value.hasAttachments)
    }

    @Test
    fun whenPastedTextsAdoptedThenTheyRoundTripToJson() = runTest {
        viewModel.adopt(images = emptyList(), files = emptyList(), pastedTexts = listOf("one", "two"))
        advanceUntilIdle()

        val json = viewModel.getPastedTextsJson()!!
        assertEquals(listOf("one", "two"), (0 until json.length()).map { json.getJSONObject(it).getString("content") })
        assertTrue(viewModel.attachmentState.value.hasStandaloneAttachments)
    }

    @Test
    fun whenTypedAndPastedTextExceedLimitThenPromptIsOverLimitWithError() = runTest {
        whenever(resources.getQuantityString(com.duckduckgo.duckchat.impl.R.plurals.duckAiPromptTooLong, 1, 1)).thenReturn("Too long")
        enablePastedText()
        viewModel.onTextInserted("a".repeat(12_000))

        viewModel.setTypedLength(4_001)
        advanceUntilIdle()

        val state = viewModel.attachmentState.value
        assertEquals(PromptLength(count = 16_001, limit = 16_000), state.promptLength)
        assertEquals("Too long", state.promptLengthError)
    }

    @Test
    fun whenImageAttachedThenPromptIsMeasuredAgainstTheModelImageLimit() = runTest {
        enablePastedText()
        modelStateFlow.value = ModelState(attachmentLimits = AttachmentLimits(images = ImageLimits(maxInputCharsWithAttachments = 4_200)))
        viewModel.onTextInserted("a".repeat(4_000))
        addImages(1)

        viewModel.setTypedLength(201)
        advanceUntilIdle()

        val promptLength = viewModel.attachmentState.value.promptLength!!
        assertEquals(PromptLength(count = 4_201, limit = 4_200), promptLength)
        assertTrue(promptLength.isOverLimit)
    }

    @Test
    fun whenTypedTextAloneExceedsLimitThenPromptIsOverLimit() = runTest {
        enablePastedText()

        viewModel.setTypedLength(16_001)
        advanceUntilIdle()

        assertTrue(viewModel.attachmentState.value.promptLength!!.isOverLimit)
        assertFalse(viewModel.attachmentState.value.hasAttachments)
    }

    private fun validPngBase64(): String {
        val bitmap = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    private val errorScope = NativeInputErrorScope(tabId = "tab", contextual = false)
    private companion object {
        const val INPUT_TAB = "input-tab"
        const val INPUT_URL = "https://example.com/page"
    }
}
