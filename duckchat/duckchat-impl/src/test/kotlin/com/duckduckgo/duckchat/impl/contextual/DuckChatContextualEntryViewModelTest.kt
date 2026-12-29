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

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.duckchat.api.DuckAiHostProvider
import com.duckduckgo.duckchat.api.DuckAiPdfMetadata
import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import com.duckduckgo.duckchat.impl.models.AIChatModel
import com.duckduckgo.duckchat.impl.models.AvailableReasoningMode
import com.duckduckgo.duckchat.impl.models.DuckAiModelManager
import com.duckduckgo.duckchat.impl.models.ModelSource
import com.duckduckgo.duckchat.impl.models.ModelState
import com.duckduckgo.duckchat.impl.models.ReasoningEffort
import com.duckduckgo.duckchat.impl.models.ReasoningMode
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelPageType
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelSurface
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixels
import com.duckduckgo.duckchat.impl.pixel.InputOutcomeTracker
import com.duckduckgo.duckchat.impl.pixel.PageContextErrorShown
import com.duckduckgo.duckchat.impl.ui.nativeinput.textselection.RealTextSelectionPayloadBuilder
import com.duckduckgo.duckchat.impl.ui.nativeinput.textselection.RealTextSelectionRepository
import com.duckduckgo.duckchat.impl.ui.nativeinput.textselection.TextSelectionPayloadBuilder
import com.duckduckgo.duckchat.impl.ui.nativeinput.textselection.TextSelectionRepository
import com.duckduckgo.duckchat.impl.wideevents.DuckAiEntryWideEvent
import com.duckduckgo.duckchat.impl.wideevents.DuckAiSelectionJourneyWideEvent
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.RuntimeEnvironment

@RunWith(AndroidJUnit4::class)
class DuckChatContextualEntryViewModelTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val store: ContextualEntryPromptStore = mock()
    private val duckChatPixels: DuckChatPixels = mock()
    private val modelStateFlow = MutableStateFlow(ModelState())
    private val modelManager: DuckAiModelManager = mock { on { modelState } doReturn modelStateFlow }
    private val selectionJourney: DuckAiSelectionJourneyWideEvent = mock()
    private val inputOutcomeTracker: InputOutcomeTracker = mock()
    private val entryWideEvent: DuckAiEntryWideEvent = mock()
    private val duckChatFeature = FakeFeatureToggleFactory.create(DuckChatFeature::class.java)
    private val textSelectionRepository = RealTextSelectionRepository(lazy { duckChatPixels }, selectionJourney)
    private val pdfPageContextResolver: PdfPageContextResolver = mock()
    private val errorStore = FakeNativeInputErrorStore()
    private val viewModel = createViewModel(BrowserMode.REGULAR).also {
        duckChatFeature.nativeInputErrorFooter().setRawStoredState(Toggle.State(enable = true))
    }

    private fun createViewModel(browserMode: BrowserMode) = DuckChatContextualEntryViewModel(
        store,
        duckChatPixels,
        modelManager,
        textSelectionRepository,
        RealTextSelectionPayloadBuilder(RuntimeEnvironment.getApplication(), object : DuckAiHostProvider {}),
        selectionJourney,
        inputOutcomeTracker,
        entryWideEvent,
        duckChatFeature,
        browserMode,
        pdfPageContextResolver,
        PageContextAttachErrors(
            RuntimeEnvironment.getApplication(),
            errorStore,
            duckChatPixels,
            duckChatFeature,
        ),
    )

    private val validContext = """{"title":"Example","url":"https://example.com","content":"some page content"}"""
    private val samplePrompt = NativeInputPrompt("hi", "model-1", "high", "tool-1", null, null)
    private val sampleImages = JSONArray().put(JSONObject().put("data", "abc").put("format", "png"))

    @Test
    fun whenOpenedToAskAboutPageAndNoPageArrivesThenCantReadErrorAfterTimeout() {
        viewModel.start("tab-1", askedAboutPage = true)

        coroutineRule.testScope.testScheduler.advanceTimeBy(4_999)
        assertNull(errorStore.shownMessage("tab-1"))
        verify(duckChatPixels, never()).reportContextualPageContextErrorShown(any())
        coroutineRule.testScope.testScheduler.advanceTimeBy(2)

        assertEquals("This page can't be read. Try adding it again.", errorStore.shownMessage("tab-1"))
        coroutineRule.testScope.testScheduler.advanceTimeBy(10_000)
        verify(duckChatPixels, times(1)).reportContextualPageContextErrorShown(PageContextErrorShown.CANT_READ_PAGE_TIMEOUT)
    }

    @Test
    fun whenPageArrivesAfterTheTimeoutThenAttachedAndErrorCleared() {
        viewModel.start("tab-1", askedAboutPage = true)
        coroutineRule.testScope.testScheduler.advanceTimeBy(5_001)

        viewModel.onPageContextReceived(validContext)

        assertEquals(validContext, viewModel.viewState.value.attachedContext?.serialized)
        assertNull(errorStore.shownMessage("tab-1"))
        verify(duckChatPixels, times(1)).reportContextualPageContextErrorShown(PageContextErrorShown.CANT_READ_PAGE_TIMEOUT)
    }

    @Test
    fun whenAskedAboutSlowPageThenNoErrorWhileLoadingAndLateAttachOnArrival() {
        val loading = MutableStateFlow(true)
        viewModel.start("tab-1", askedAboutPage = true, mainPageLoading = loading)

        coroutineRule.testScope.testScheduler.advanceTimeBy(8_000)
        assertNull(errorStore.shownMessage("tab-1"))
        verify(duckChatPixels).reportContextualPageContextErrorShown(PageContextErrorShown.CANT_READ_PAGE_TIMEOUT)
        loading.value = false
        viewModel.onPageContextReceived(validContext)

        assertEquals(validContext, viewModel.viewState.value.attachedContext?.serialized)
        assertNull(errorStore.shownMessage("tab-1"))
        verify(duckChatPixels).reportContextualPageContextLateAttached()
    }

    @Test
    fun whenPageAttachedThenEntryAttachPixelFiresOncePerAttachment() {
        viewModel.start("tab-1", askedAboutPage = true)

        viewModel.onPageContextReceived(validContext)
        viewModel.onPageContextReceived(validContext)
        verify(duckChatPixels, times(1)).reportContextualEntryPageContextAttached()
        viewModel.onContextRemoved()
        viewModel.onAttachContextRequested()

        verify(duckChatPixels, times(2)).reportContextualEntryPageContextAttached()
        verify(duckChatPixels, never()).reportContextualPageContextLateAttached()
    }

    @Test
    fun whenPageAutoAttachesForNewChatThenNoEntryAttachPixel() {
        viewModel.start("tab-1")

        viewModel.onPageContextReceived(validContext)

        assertEquals(validContext, viewModel.viewState.value.attachedContext?.serialized)
        verify(duckChatPixels, never()).reportContextualEntryPageContextAttached()
    }

    @Test
    fun whenOpenedForNewChatAndNoPageArrivesThenNoError() {
        viewModel.start("tab-1")

        coroutineRule.testScope.testScheduler.advanceTimeBy(10_000)

        assertNull(errorStore.shownMessage("tab-1"))
        verify(duckChatPixels, never()).reportContextualPageContextErrorShown(any())
    }

    @Test
    fun whenOpenedToAskAboutPageAndPageArrivesInTimeThenAttachedWithoutError() {
        viewModel.start("tab-1", askedAboutPage = true)

        viewModel.onPageContextReceived(validContext)
        coroutineRule.testScope.testScheduler.advanceTimeBy(10_000)

        assertEquals(validContext, viewModel.viewState.value.attachedContext?.serialized)
        assertNull(errorStore.shownMessage("tab-1"))
    }

    @Test
    fun whenOpenedToAskAboutPageOnTooLargePdfThenFileSizeError() = runTest {
        whenever(pdfPageContextResolver.getMetadata("tab-1")).thenReturn(
            DuckAiPdfMetadata("document.pdf", "https://example.com/document.pdf", DuckAiPdfMetadata.Availability.TOO_LARGE),
        )
        viewModel.start("tab-1", askedAboutPage = true)

        viewModel.onPageContextReceived(
            """{"title":"document.pdf","url":"https://example.com/document.pdf","mimeType":"application/pdf","attachable":false}""",
        )

        assertEquals("This file is too large. The maximum file size is 30MB.", errorStore.shownMessage("tab-1"))
        assertNull(viewModel.viewState.value.attachedContext)
        verify(duckChatPixels).reportContextualPageContextErrorShown(PageContextErrorShown.PDF_TOO_LARGE)
    }

    @Test
    fun whenAttachRequestedWithoutPageThenPageRequestedAndCantReadErrorAfterTimeout() = runTest {
        viewModel.start("tab-1")

        viewModel.commands.test {
            viewModel.onAttachContextRequested()
            assertEquals(DuckChatContextualEntryViewModel.Command.RequestPageContext, awaitItem())
        }
        coroutineRule.testScope.testScheduler.advanceTimeBy(5_001)

        assertEquals("This page can't be read. Try adding it again.", errorStore.shownMessage("tab-1"))
    }

    @Test
    fun whenValidPageContextReceivedThenAttached() {
        viewModel.onPageContextReceived(validContext)

        val attached = viewModel.viewState.value.attachedContext
        assertEquals(validContext, attached?.serialized)
        assertEquals("Example", attached?.title)
        assertEquals("https://example.com", attached?.url)
    }

    @Test
    fun whenPageContextInvalidThenNotAttached() {
        viewModel.onPageContextReceived("""{"title":"Example","url":"https://example.com","content":""}""")

        assertNull(viewModel.viewState.value.attachedContext)
    }

    @Test
    fun whenContextRemovedThenLaterContextNotReAttached() {
        viewModel.onPageContextReceived(validContext)
        viewModel.onContextRemoved()
        assertNull(viewModel.viewState.value.attachedContext)

        viewModel.onPageContextReceived(validContext)

        assertNull(viewModel.viewState.value.attachedContext)
    }

    @Test
    fun whenDictatedPromptSubmittedThenVoiceAttributionIsStored() = runTest {
        viewModel.start("tab-1")
        viewModel.onPromptSubmitted(samplePrompt, voice = true)

        val captor = argumentCaptor<ContextualEntryPrompt>()
        verify(store).store(captor.capture())
        assertTrue(captor.firstValue.voice)
    }

    @Test
    fun whenPromptSubmittedThenStoredWithAttachedContextAndHandsOff() = runTest {
        viewModel.start("tab-1")
        viewModel.onPageContextReceived(validContext)

        viewModel.commands.test {
            viewModel.onPromptSubmitted(samplePrompt)
            assertEquals(DuckChatContextualEntryViewModel.Command.HandOffToSheet, awaitItem())
        }

        val captor = argumentCaptor<ContextualEntryPrompt>()
        verify(store).store(captor.capture())
        assertEquals("tab-1", captor.firstValue.tabId)
        assertEquals(samplePrompt, captor.firstValue.prompt)
        assertEquals(validContext, captor.firstValue.serializedPageContext)
    }

    @Test
    fun whenSuggestionSubmittedAfterRemovalThenReAttachesContextBeforeStoring() = runTest {
        viewModel.start("tab-1")
        viewModel.onPageContextReceived(validContext)
        viewModel.onContextRemoved()

        viewModel.commands.test {
            viewModel.onSuggestionSubmitted(samplePrompt, "key-takeaways")
            assertEquals(DuckChatContextualEntryViewModel.Command.HandOffToSheet, awaitItem())
        }

        val captor = argumentCaptor<ContextualEntryPrompt>()
        verify(store).store(captor.capture())
        assertEquals(validContext, captor.firstValue.serializedPageContext)
    }

    @Test
    fun whenSuggestionSubmittedThenTermsConsentIsNotCarried() = runTest {
        viewModel.start("tab-1")

        viewModel.commands.test {
            viewModel.onSuggestionSubmitted(samplePrompt, "key-takeaways")
            assertEquals(DuckChatContextualEntryViewModel.Command.HandOffToSheet, awaitItem())
        }

        val captor = argumentCaptor<ContextualEntryPrompt>()
        verify(store).store(captor.capture())
        assertFalse(captor.firstValue.carriesTermsConsent)
    }

    @Test
    fun whenSummarizeSubmittedThenTermsConsentIsNotCarried() = runTest {
        viewModel.start("tab-1")

        viewModel.commands.test {
            viewModel.onSummarizeSubmitted(samplePrompt)
            assertEquals(DuckChatContextualEntryViewModel.Command.HandOffToSheet, awaitItem())
        }

        val captor = argumentCaptor<ContextualEntryPrompt>()
        verify(store).store(captor.capture())
        assertFalse(captor.firstValue.carriesTermsConsent)
    }

    @Test
    fun whenSummarizeSubmittedWithLocalModelsOnThenPromptCarriesSummarizeLocalTask() = runTest {
        duckChatFeature.localModels().setRawStoredState(Toggle.State(enable = true))
        viewModel.start("tab-1")

        viewModel.commands.test {
            viewModel.onSummarizeSubmitted(samplePrompt)
            assertEquals(DuckChatContextualEntryViewModel.Command.HandOffToSheet, awaitItem())
        }

        val captor = argumentCaptor<ContextualEntryPrompt>()
        verify(store).store(captor.capture())
        assertEquals("summarize", captor.firstValue.prompt.localTask)
        assertEquals("summarize-page", captor.firstValue.prompt.suggestionId)
    }

    @Test
    fun whenSummarizeSubmittedWithLocalModelsOffThenNoLocalTask() = runTest {
        duckChatFeature.localModels().setRawStoredState(Toggle.State(enable = false))
        viewModel.start("tab-1")

        viewModel.commands.test {
            viewModel.onSummarizeSubmitted(samplePrompt)
            assertEquals(DuckChatContextualEntryViewModel.Command.HandOffToSheet, awaitItem())
        }

        val captor = argumentCaptor<ContextualEntryPrompt>()
        verify(store).store(captor.capture())
        assertNull(captor.firstValue.prompt.localTask)
        assertNull(captor.firstValue.prompt.suggestionId)
    }

    @Test
    fun whenSuggestionSubmittedWithLocalModelsOnThenPromptCarriesItsSuggestionIdAndNoLocalTask() = runTest {
        duckChatFeature.localModels().setRawStoredState(Toggle.State(enable = true))
        viewModel.start("tab-1")

        viewModel.commands.test {
            viewModel.onSuggestionSubmitted(samplePrompt, "key-takeaways")
            assertEquals(DuckChatContextualEntryViewModel.Command.HandOffToSheet, awaitItem())
        }

        val captor = argumentCaptor<ContextualEntryPrompt>()
        verify(store).store(captor.capture())
        assertEquals("key-takeaways", captor.firstValue.prompt.suggestionId)
        assertNull(captor.firstValue.prompt.localTask)
    }

    @Test
    fun whenSuggestionSubmittedWithLocalModelsOffThenNoSuggestionId() = runTest {
        duckChatFeature.localModels().setRawStoredState(Toggle.State(enable = false))
        viewModel.start("tab-1")

        viewModel.commands.test {
            viewModel.onSuggestionSubmitted(samplePrompt, "key-takeaways")
            assertEquals(DuckChatContextualEntryViewModel.Command.HandOffToSheet, awaitItem())
        }

        val captor = argumentCaptor<ContextualEntryPrompt>()
        verify(store).store(captor.capture())
        assertNull(captor.firstValue.prompt.suggestionId)
    }

    @Test
    fun whenPromptTypedThenNoLocalTask() = runTest {
        viewModel.start("tab-1")

        viewModel.commands.test {
            viewModel.onPromptSubmitted(samplePrompt)
            assertEquals(DuckChatContextualEntryViewModel.Command.HandOffToSheet, awaitItem())
        }

        val captor = argumentCaptor<ContextualEntryPrompt>()
        verify(store).store(captor.capture())
        assertEquals(null, captor.firstValue.prompt.localTask)
    }

    @Test
    fun whenPromptTypedThenTermsConsentIsCarried() = runTest {
        viewModel.start("tab-1")

        viewModel.commands.test {
            viewModel.onPromptSubmitted(samplePrompt)
            assertEquals(DuckChatContextualEntryViewModel.Command.HandOffToSheet, awaitItem())
        }

        val captor = argumentCaptor<ContextualEntryPrompt>()
        verify(store).store(captor.capture())
        assertTrue(captor.firstValue.carriesTermsConsent)
    }

    @Test
    fun whenSuggestionSubmittedWithAttachedImageThenImageIsStoredAndReportedInPixel() = runTest {
        val images = JSONArray().put(JSONObject().put("data", "abc").put("format", "png"))
        viewModel.start("tab-1")

        viewModel.commands.test {
            viewModel.onSuggestionSubmitted(samplePrompt.copy(imagesJson = images), "key-takeaways")
            assertEquals(DuckChatContextualEntryViewModel.Command.HandOffToSheet, awaitItem())
        }

        val captor = argumentCaptor<ContextualEntryPrompt>()
        verify(store).store(captor.capture())
        assertEquals(images, captor.firstValue.prompt.imagesJson)
        verify(duckChatPixels).firePromptSubmitted(
            selectedTool = eq("none"),
            modelId = any(),
            reasoningEffort = any(),
            hasImageAttachment = eq(true),
            hasFileAttachment = eq(false),
            hasPastedText = eq(false),
            hasText = eq(true),
            surface = any(),
            defaultMode = anyOrNull(),
            tabId = any(),
            pageType = any(),
            addressBarEntryPoint = anyOrNull(),
            modelSource = anyOrNull(),
            browserMode = any(),
        )
    }

    @Test
    fun whenSuggestionSubmittedThenUnifiedInputPromptSubmittedPixelReportsThePromptsModel() = runTest {
        viewModel.start("tab-1")
        whenever(modelManager.getSelectedModelId()).thenReturn("gpt-5.2")
        whenever(modelManager.getResolvedReasoningEffort()).thenReturn("low")

        viewModel.commands.test {
            viewModel.onSuggestionSubmitted(samplePrompt, "key-takeaways")
            assertEquals(DuckChatContextualEntryViewModel.Command.HandOffToSheet, awaitItem())
        }

        verify(duckChatPixels).firePromptSubmitted(
            selectedTool = "none",
            modelId = "model-1",
            reasoningEffort = "high",
            hasImageAttachment = false,
            hasFileAttachment = false,
            hasPastedText = false,
            hasText = true,
            surface = DuckChatPixelSurface.CONTEXTUAL_CHAT,
            defaultMode = null,
            tabId = "tab-1",
            pageType = DuckChatPixelPageType.CONTEXTUAL,
            addressBarEntryPoint = null,
            modelSource = null,
            browserMode = BrowserMode.REGULAR,
        )
    }

    @Test
    fun whenSuggestionSubmittedInFireModeThenUnifiedInputPromptSubmittedPixelReportsFireMode() = runTest {
        val viewModel = createViewModel(BrowserMode.FIRE)
        viewModel.start("tab-1")

        viewModel.commands.test {
            viewModel.onSuggestionSubmitted(samplePrompt, "key-takeaways")
            assertEquals(DuckChatContextualEntryViewModel.Command.HandOffToSheet, awaitItem())
        }

        verify(duckChatPixels).firePromptSubmitted(
            selectedTool = "none",
            modelId = "model-1",
            reasoningEffort = "high",
            hasImageAttachment = false,
            hasFileAttachment = false,
            hasPastedText = false,
            hasText = true,
            surface = DuckChatPixelSurface.CONTEXTUAL_CHAT,
            defaultMode = null,
            tabId = "tab-1",
            pageType = DuckChatPixelPageType.CONTEXTUAL,
            addressBarEntryPoint = null,
            modelSource = null,
            browserMode = BrowserMode.FIRE,
        )
    }

    @Test
    fun whenSuggestionPromptCarriesNoModelThenPixelReportsTheGlobalSelectionTheRequestFallsBackTo() = runTest {
        viewModel.start("tab-1")
        whenever(modelManager.getSelectedModelId()).thenReturn("gpt-5.2")
        whenever(modelManager.getResolvedReasoningEffort()).thenReturn("low")

        viewModel.commands.test {
            viewModel.onSuggestionSubmitted(samplePrompt.copy(modelId = null, reasoningEffort = null), "key-takeaways")
            assertEquals(DuckChatContextualEntryViewModel.Command.HandOffToSheet, awaitItem())
        }

        verify(duckChatPixels).firePromptSubmitted(
            selectedTool = "none",
            modelId = "gpt-5.2",
            reasoningEffort = "low",
            hasImageAttachment = false,
            hasFileAttachment = false,
            hasPastedText = false,
            hasText = true,
            surface = DuckChatPixelSurface.CONTEXTUAL_CHAT,
            defaultMode = null,
            tabId = "tab-1",
            pageType = DuckChatPixelPageType.CONTEXTUAL,
            addressBarEntryPoint = null,
            modelSource = null,
            browserMode = BrowserMode.REGULAR,
        )
    }

    @Test
    fun whenSummarizeSubmittedThenUnifiedInputPromptSubmittedPixelReportsThePromptsModel() = runTest {
        viewModel.start("tab-1")
        viewModel.onPageContextReceived(validContext)
        whenever(modelManager.getSelectedModelId()).thenReturn("gpt-5.2")
        whenever(modelManager.getResolvedReasoningEffort()).thenReturn("low")

        viewModel.commands.test {
            viewModel.onSummarizeSubmitted(samplePrompt)
            assertEquals(DuckChatContextualEntryViewModel.Command.HandOffToSheet, awaitItem())
        }

        verify(duckChatPixels).firePromptSubmitted(
            selectedTool = "none",
            modelId = "model-1",
            reasoningEffort = "high",
            hasImageAttachment = false,
            hasFileAttachment = false,
            hasPastedText = false,
            hasText = true,
            surface = DuckChatPixelSurface.CONTEXTUAL_CHAT,
            defaultMode = null,
            tabId = "tab-1",
            pageType = DuckChatPixelPageType.CONTEXTUAL,
            addressBarEntryPoint = null,
            modelSource = null,
            browserMode = BrowserMode.REGULAR,
        )
    }

    @Test
    fun whenResetOnAndSummarizeSentOnTheDefaultThenModelSourceIsDefault() = runTest {
        givenResetOnWithTierDefaultSelected()
        viewModel.start("tab-1")
        viewModel.onPageContextReceived(validContext)

        viewModel.onSummarizeSubmitted(NativeInputPrompt("Summarize", "gpt-6-luna", "none", null, null, null))

        verifyUnifiedPixel(modelId = "gpt-6-luna", reasoningEffort = "none", modelSource = ModelSource.DEFAULT)
    }

    @Test
    fun whenResetOnAndSuggestionSentOnASheetPickThenModelSourceIsPicked() = runTest {
        givenResetOnWithTierDefaultSelected()
        viewModel.start("tab-1")

        viewModel.onSuggestionSubmitted(NativeInputPrompt("hi", "other-model", null, null, null, null), "key-takeaways")

        verifyUnifiedPixel(modelId = "other-model", reasoningEffort = null, modelSource = ModelSource.PICKED)
    }

    @Test
    fun whenResetOffAndSummarizeSentThenNoModelSource() = runTest {
        modelStateFlow.value = tierDefaultState()
        viewModel.start("tab-1")
        viewModel.onPageContextReceived(validContext)

        viewModel.onSummarizeSubmitted(NativeInputPrompt("Summarize", "gpt-6-luna", "none", null, null, null))

        verifyUnifiedPixel(modelId = "gpt-6-luna", reasoningEffort = "none", modelSource = null)
    }

    private fun givenResetOnWithTierDefaultSelected() {
        duckChatFeature.resetModelForNewChats().setRawStoredState(Toggle.State(enable = true))
        modelStateFlow.value = tierDefaultState()
    }

    private fun tierDefaultState(): ModelState {
        val fast = AvailableReasoningMode(ReasoningMode.FAST, ReasoningEffort.NONE)
        return ModelState(
            models = listOf(
                AIChatModel("gpt-6-luna", "Luna", "Luna", "Luna", listOf("free"), true, supportedReasoningEfforts = listOf(ReasoningEffort.NONE)),
                AIChatModel("other-model", "Other", "Other", "Other", listOf("free"), true),
            ),
            selectedModelId = "gpt-6-luna",
            selectedReasoningMode = ReasoningMode.FAST,
            availableReasoningModes = listOf(fast),
        )
    }

    private fun verifyUnifiedPixel(modelId: String?, reasoningEffort: String?, modelSource: ModelSource?) {
        verify(duckChatPixels).firePromptSubmitted(
            selectedTool = "none",
            modelId = modelId,
            reasoningEffort = reasoningEffort,
            hasImageAttachment = false,
            hasFileAttachment = false,
            hasPastedText = false,
            hasText = true,
            surface = DuckChatPixelSurface.CONTEXTUAL_CHAT,
            defaultMode = null,
            tabId = "tab-1",
            pageType = DuckChatPixelPageType.CONTEXTUAL,
            addressBarEntryPoint = null,
            modelSource = modelSource,
            browserMode = BrowserMode.REGULAR,
        )
    }

    @Test
    fun whenPromptSubmittedThenUnifiedInputPromptSubmittedPixelNotFired() = runTest {
        viewModel.start("tab-1")

        viewModel.commands.test {
            viewModel.onPromptSubmitted(samplePrompt)
            assertEquals(DuckChatContextualEntryViewModel.Command.HandOffToSheet, awaitItem())
        }

        verify(duckChatPixels, never()).firePromptSubmitted(
            selectedTool = any(),
            modelId = any(),
            reasoningEffort = any(),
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
            browserMode = any(),
        )
    }

    @Test
    fun whenPromptSubmittedWithoutContextThenStoredWithNullContext() = runTest {
        viewModel.start("tab-1")

        viewModel.commands.test {
            viewModel.onPromptSubmitted(samplePrompt)
            assertEquals(DuckChatContextualEntryViewModel.Command.HandOffToSheet, awaitItem())
        }

        val captor = argumentCaptor<ContextualEntryPrompt>()
        verify(store).store(captor.capture())
        assertNull(captor.firstValue.serializedPageContext)
    }

    @Test
    fun whenContextRemovedThenPromptStoredWithNullContext() = runTest {
        viewModel.start("tab-1")
        viewModel.onPageContextReceived(validContext)
        viewModel.onContextRemoved()

        viewModel.commands.test {
            viewModel.onPromptSubmitted(samplePrompt)
            assertEquals(DuckChatContextualEntryViewModel.Command.HandOffToSheet, awaitItem())
        }

        val captor = argumentCaptor<ContextualEntryPrompt>()
        verify(store).store(captor.capture())
        assertNull(captor.firstValue.serializedPageContext)
    }

    @Test
    fun whenStartedThenReportsFloatingInputShown() {
        viewModel.start("tab-1")

        verify(duckChatPixels).reportContextualFloatingInputShown()
    }

    @Test
    fun whenStartedThenDoesNotReportSheetOpened() {
        viewModel.start("tab-1")

        verify(duckChatPixels, never()).reportContextualSheetOpened()
    }

    @Test
    fun whenDismissedThenDoesNotReportSheetDismissed() {
        viewModel.onDismiss()

        verify(duckChatPixels, never()).reportContextualSheetDismissed()
    }

    @Test
    fun whenPromptSubmittedThenReportsFloatingInputPromotedToSheet() = runTest {
        viewModel.start("tab-1")
        viewModel.commands.test {
            viewModel.onPromptSubmitted(samplePrompt)
            assertEquals(DuckChatContextualEntryViewModel.Command.HandOffToSheet, awaitItem())
        }

        verify(duckChatPixels).reportContextualFloatingInputPromotedToSheet()
    }

    @Test
    fun whenDismissedWithAttachedContextThenReportsDismissed() {
        viewModel.onDismiss()

        verify(duckChatPixels).reportContextualFloatingInputDismissedWithoutSubmission()
    }

    @Test
    fun whenDismissedThenReportsSurfaceDismissedToSelectionJourney() {
        viewModel.start("tab-1")

        viewModel.onDismiss()

        verify(selectionJourney).onSurfaceDismissed("tab-1")
    }

    @Test
    fun whenDismissedThenClosesTheContextualDuckAiEntry() {
        viewModel.start("tab-1")

        viewModel.onDismiss()

        verify(entryWideEvent).onContextualSheetClosed("tab-1")
    }

    @Test
    fun whenContextManuallyAttachedThenReportsManualAttachPixel() {
        viewModel.onPageContextReceived(validContext)
        viewModel.onContextRemoved()

        viewModel.onAttachContextRequested()

        assertEquals(validContext, viewModel.viewState.value.attachedContext?.serialized)
        verify(duckChatPixels).reportContextualPageContextManuallyAttachedNative()
    }

    @Test
    fun whenNoValidContextToAttachThenDoesNotReportManualAttachPixel() {
        viewModel.onAttachContextRequested()

        assertNull(viewModel.viewState.value.attachedContext)
        verify(duckChatPixels, never()).reportContextualPageContextManuallyAttachedNative()
    }

    @Test
    fun whenContextRemovedThenReportsRemoveAttachmentPixel() {
        viewModel.onPageContextReceived(validContext)

        viewModel.onContextRemoved()

        verify(duckChatPixels).reportContextualPageContextRemovedNative()
    }

    @Test
    fun whenTextSelectionAttachedThenPageContextNotAttached() = runTest {
        viewModel.start("tab-1")
        textSelectionRepository.add("tab-1", "selected words", "https://example.com")

        viewModel.onPageContextReceived(validContext)

        assertNull(viewModel.viewState.value.attachedContext)
    }

    @Test
    fun whenImageAttachedThenPageContextNotAttached() {
        viewModel.start("tab-1")
        viewModel.onImageAttached()

        viewModel.onPageContextReceived(validContext)

        assertNull(viewModel.viewState.value.attachedContext)
    }

    @Test
    fun whenSuggestionSubmittedWithImageThenPageContextNotAttached() = runTest {
        viewModel.start("tab-1")
        viewModel.onImageAttached()
        viewModel.onPageContextReceived(validContext)

        viewModel.commands.test {
            viewModel.onSuggestionSubmitted(samplePrompt.copy(imagesJson = sampleImages), "key-takeaways")
            assertEquals(DuckChatContextualEntryViewModel.Command.HandOffToSheet, awaitItem())
        }

        val captor = argumentCaptor<ContextualEntryPrompt>()
        verify(store).store(captor.capture())
        assertNull(captor.firstValue.serializedPageContext)
    }

    @Test
    fun whenPageRemovedAndSuggestionSubmittedWithImageFromComposerThenRemovedPageNotReAttached() = runTest {
        viewModel.start("tab-1")
        viewModel.onPageContextReceived(validContext)
        viewModel.onContextRemoved()

        viewModel.commands.test {
            viewModel.onSuggestionSubmitted(samplePrompt.copy(imagesJson = sampleImages), "key-takeaways")
            assertEquals(DuckChatContextualEntryViewModel.Command.HandOffToSheet, awaitItem())
        }

        val captor = argumentCaptor<ContextualEntryPrompt>()
        verify(store).store(captor.capture())
        assertNull(captor.firstValue.serializedPageContext)
    }

    @Test
    fun whenAskedAboutImageIsRemovedAndPageSuggestionSubmittedThenPageContextAttached() = runTest {
        viewModel.start("tab-1")
        viewModel.onImageAttached()
        viewModel.onPageContextReceived(validContext)

        viewModel.commands.test {
            viewModel.onSuggestionSubmitted(samplePrompt, "key-takeaways")
            assertEquals(DuckChatContextualEntryViewModel.Command.HandOffToSheet, awaitItem())
        }

        val captor = argumentCaptor<ContextualEntryPrompt>()
        verify(store).store(captor.capture())
        assertEquals(validContext, captor.firstValue.serializedPageContext)
    }

    @Test
    fun whenPageRequestedWithImageBeforePageArrivesThenPageAttachedOnArrival() = runTest {
        viewModel.start("tab-1")
        viewModel.onImageAttached()

        viewModel.commands.test {
            viewModel.onAttachContextRequested()
            assertEquals(DuckChatContextualEntryViewModel.Command.RequestPageContext, awaitItem())
        }
        viewModel.onPageContextReceived(validContext)
        coroutineRule.testScope.testScheduler.advanceTimeBy(5_001)

        assertEquals(validContext, viewModel.viewState.value.attachedContext?.serialized)
        assertNull(errorStore.shownMessage("tab-1"))
    }

    @Test
    fun whenPageRequestedWithTextSelectionBeforePageArrivesThenPageAttachedOnArrival() = runTest {
        viewModel.start("tab-1")
        textSelectionRepository.add("tab-1", "selected words", "https://example.com")

        viewModel.commands.test {
            viewModel.onAttachContextRequested()
            assertEquals(DuckChatContextualEntryViewModel.Command.RequestPageContext, awaitItem())
        }
        viewModel.onPageContextReceived(validContext)

        assertEquals(validContext, viewModel.viewState.value.attachedContext?.serialized)
    }

    @Test
    fun whenContextManuallyAttachedWithImageThenPageContextAttached() {
        viewModel.start("tab-1")
        viewModel.onImageAttached()
        viewModel.onPageContextReceived(validContext)

        viewModel.onAttachContextRequested()

        assertEquals(validContext, viewModel.viewState.value.attachedContext?.serialized)
    }

    @Test
    fun whenContextManuallyAttachedWithTextSelectionThenPageContextAttached() = runTest {
        viewModel.start("tab-1")
        textSelectionRepository.add("tab-1", "selected words", "https://example.com")
        viewModel.onPageContextReceived(validContext)

        viewModel.onAttachContextRequested()

        assertEquals(validContext, viewModel.viewState.value.attachedContext?.serialized)
    }

    @Test
    fun whenPromptSubmittedWithTextSelectionsThenSelectionsSentOnOwnKeyAndCleared() = runTest {
        viewModel.start("tab-1")
        viewModel.onPageContextReceived(validContext)
        textSelectionRepository.add("tab-1", "first selection", "https://example.com")
        textSelectionRepository.add("tab-1", "second selection", "https://example.com")

        viewModel.commands.test {
            viewModel.onPromptSubmitted(samplePrompt)
            assertEquals(DuckChatContextualEntryViewModel.Command.HandOffToSheet, awaitItem())
        }

        val captor = argumentCaptor<ContextualEntryPrompt>()
        verify(store).store(captor.capture())
        val selections = captor.firstValue.selectionsJson!!
        assertEquals(2, selections.length())
        val first = selections.getJSONObject(0)
        assertEquals("first selection", first.getString("content"))
        assertEquals("https://example.com", first.getString("url"))
        assertEquals(2, first.getInt("wordCount"))
        assertEquals(15, first.getInt("fullContentLength"))
        assertFalse(first.getBoolean("truncated"))
        assertTrue(textSelectionRepository.selections("tab-1").value.isEmpty())
        verify(duckChatPixels).reportContextualPromptSubmittedWithSelections(2)
        verify(selectionJourney).onPromptSubmitted("tab-1")
    }

    @Test
    fun whenPromptSubmittedWithoutTextSelectionsThenNoSelectionsKey() = runTest {
        viewModel.start("tab-1")
        viewModel.onPageContextReceived(validContext)

        viewModel.commands.test {
            viewModel.onPromptSubmitted(samplePrompt)
            assertEquals(DuckChatContextualEntryViewModel.Command.HandOffToSheet, awaitItem())
        }

        val captor = argumentCaptor<ContextualEntryPrompt>()
        verify(store).store(captor.capture())
        assertNull(captor.firstValue.selectionsJson)
        assertEquals(validContext, captor.firstValue.serializedPageContext)
        verify(duckChatPixels, never()).reportContextualPromptSubmittedWithSelections(any())
        verify(selectionJourney, never()).onPromptSubmitted(any())
    }

    @Test
    fun whenComposerAlreadyBuiltSelectionsThenTheyAreNotDroppedByTheStoreRead() = runTest {
        val composerSelections = JSONArray().apply { put(JSONObject().apply { put("content", "typed prompt selection") }) }
        viewModel.start("tab-1")

        viewModel.commands.test {
            viewModel.onPromptSubmitted(samplePrompt.copy(selectionsJson = composerSelections))
            assertEquals(DuckChatContextualEntryViewModel.Command.HandOffToSheet, awaitItem())
        }

        val captor = argumentCaptor<ContextualEntryPrompt>()
        verify(store).store(captor.capture())
        assertEquals(composerSelections, captor.firstValue.selectionsJson)
    }

    @Test
    fun whenSelectionHasNoSourcePageThenPayloadReportsDuckAi() = runTest {
        viewModel.start("tab-1")
        textSelectionRepository.add("tab-1", "from another app", "")

        viewModel.commands.test {
            viewModel.onPromptSubmitted(samplePrompt)
            assertEquals(DuckChatContextualEntryViewModel.Command.HandOffToSheet, awaitItem())
        }

        val captor = argumentCaptor<ContextualEntryPrompt>()
        verify(store).store(captor.capture())
        assertEquals("https://duck.ai", captor.firstValue.selectionsJson!!.getJSONObject(0).getString("url"))
    }

    @Test
    fun whenSelectionsComeFromDifferentPagesThenEachCarriesItsOwnUrl() = runTest {
        viewModel.start("tab-1")
        textSelectionRepository.add("tab-1", "from imdb", "https://imdb.com")
        textSelectionRepository.add("tab-1", "from wikipedia", "https://wikipedia.org")

        viewModel.commands.test {
            viewModel.onPromptSubmitted(samplePrompt)
            assertEquals(DuckChatContextualEntryViewModel.Command.HandOffToSheet, awaitItem())
        }

        val captor = argumentCaptor<ContextualEntryPrompt>()
        verify(store).store(captor.capture())
        val selections = captor.firstValue.selectionsJson!!
        assertEquals("https://imdb.com", selections.getJSONObject(0).getString("url"))
        assertEquals("https://wikipedia.org", selections.getJSONObject(1).getString("url"))
    }

    @Test
    fun whenSelectionExceedsMaxContentLengthThenTruncatedButSizeReported() = runTest {
        val long = "word ".repeat(3000)
        viewModel.start("tab-1")
        textSelectionRepository.add("tab-1", long, "https://example.com")

        viewModel.commands.test {
            viewModel.onPromptSubmitted(samplePrompt)
            assertEquals(DuckChatContextualEntryViewModel.Command.HandOffToSheet, awaitItem())
        }

        val captor = argumentCaptor<ContextualEntryPrompt>()
        verify(store).store(captor.capture())
        val selection = captor.firstValue.selectionsJson!!.getJSONObject(0)
        assertTrue(selection.getBoolean("truncated"))
        assertEquals(TextSelectionPayloadBuilder.MAX_CONTENT_LENGTH, selection.getString("content").length)
        assertEquals(long.trim().length, selection.getInt("fullContentLength"))
        assertEquals(3000, selection.getInt("wordCount"))
    }

    @Test
    fun whenFirstSelectionAttachedThenJourneyRecordsIt() {
        textSelectionRepository.add("tab-1", "selected words", "https://example.com")

        verify(selectionJourney).onSelectionAttached("tab-1", 1)
    }

    @Test
    fun whenLastSelectionRemovedThenJourneyRecordsEmptyState() {
        textSelectionRepository.add("tab-1", "selected words", "https://example.com")
        val target = textSelectionRepository.selections("tab-1").value.first()

        textSelectionRepository.remove("tab-1", target.id)

        verify(selectionJourney).onSelectionRemoved("tab-1", 0)
    }

    @Test
    fun whenSelectionAttachedThenPixelSent() {
        textSelectionRepository.add("tab-1", "selected words", "https://example.com")

        verify(duckChatPixels).reportContextualSelectionAttached()
        verify(duckChatPixels, never()).reportContextualSelectionLimitReached()
    }

    @Test
    fun whenSameSelectionAttachedTwiceThenOnlyOneAttachedPixelSent() {
        textSelectionRepository.add("tab-1", "selected words", "https://example.com")
        textSelectionRepository.add("tab-1", "selected words", "https://example.com")

        verify(duckChatPixels).reportContextualSelectionAttached()
        verify(duckChatPixels, never()).reportContextualSelectionLimitReached()
    }

    @Test
    fun whenSelectionRefusedAtLimitThenLimitReachedPixelSent() {
        repeat(TextSelectionRepository.MAX_SELECTIONS) { textSelectionRepository.add("tab-1", "selection $it", "https://example.com") }

        textSelectionRepository.add("tab-1", "one too many", "https://example.com")

        verify(duckChatPixels).reportContextualSelectionLimitReached()
    }

    @Test
    fun whenSelectionRemovedThenPixelSent() {
        textSelectionRepository.add("tab-1", "selected words", "https://example.com")
        val target = textSelectionRepository.selections("tab-1").value.first()

        textSelectionRepository.remove("tab-1", target.id)

        verify(duckChatPixels).reportContextualSelectionRemoved()
    }

    @Test
    fun whenSelectionsExceedMaxThenExtrasDropped() {
        repeat(
            TextSelectionRepository.MAX_SELECTIONS + 2,
        ) { index -> textSelectionRepository.add("tab-1", "selection $index", "https://example.com") }

        assertEquals(TextSelectionRepository.MAX_SELECTIONS, textSelectionRepository.consume("tab-1").size)
    }

    @Test
    fun whenSelectionRemovedThenDroppedFromStore() {
        textSelectionRepository.add("tab-1", "keep me", "https://example.com")
        textSelectionRepository.add("tab-1", "remove me", "https://example.com")
        val target = textSelectionRepository.selections("tab-1").value.last()

        textSelectionRepository.remove("tab-1", target.id)

        assertEquals(listOf("keep me"), textSelectionRepository.consume("tab-1").map { it.text })
    }

    @Test
    fun whenSuggestionSubmittedThenReportsSuggestedPromptOutcome() = runTest {
        viewModel.start("tab-1")

        viewModel.onSuggestionSubmitted(samplePrompt, "key-takeaways")

        verify(inputOutcomeTracker).suggestedPrompt()
    }

    @Test
    fun whenSummarizeSubmittedThenReportsSuggestedPromptOutcome() = runTest {
        viewModel.start("tab-1")

        viewModel.onSummarizeSubmitted(samplePrompt)

        verify(inputOutcomeTracker).suggestedPrompt()
    }
}
