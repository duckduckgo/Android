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
import app.cash.turbine.Event
import app.cash.turbine.test
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.duckchat.api.DuckAiPdfMetadata
import com.duckduckgo.duckchat.api.DuckAiTermsConsent
import com.duckduckgo.duckchat.api.DuckChatEntryPoint
import com.duckduckgo.duckchat.api.PageContextTrigger
import com.duckduckgo.duckchat.impl.DuckChatInternal
import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import com.duckduckgo.duckchat.impl.helper.DuckChatJSHelper
import com.duckduckgo.duckchat.impl.helper.NativeAction
import com.duckduckgo.duckchat.impl.helper.RealDuckChatJSHelper
import com.duckduckgo.duckchat.impl.history.ChatHistoryItem
import com.duckduckgo.duckchat.impl.history.ChatHistoryRepository
import com.duckduckgo.duckchat.impl.models.AIChatAttachmentUsage
import com.duckduckgo.duckchat.impl.models.ChatType
import com.duckduckgo.duckchat.impl.nativeinput.ChatStateStore
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixels
import com.duckduckgo.duckchat.impl.promo.messaging.PromoCampaignJSHelper
import com.duckduckgo.duckchat.impl.store.DuckChatContextualDataStore
import com.duckduckgo.duckchat.impl.ui.nativeinput.attachment.RealLimitsHandler
import com.duckduckgo.duckchat.impl.ui.nativeinput.textselection.TextSelection
import com.duckduckgo.duckchat.impl.ui.nativeinput.textselection.TextSelectionRepository
import com.duckduckgo.duckchat.impl.wideevents.DuckAiEntryWideEvent
import com.duckduckgo.duckchat.impl.wideevents.DuckAiSelectionJourneyWideEvent
import com.duckduckgo.duckchat.impl.wideevents.SelectionTerminalReason
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.js.messaging.api.SubscriptionEventData
import com.google.android.material.bottomsheet.BottomSheetBehavior
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import org.robolectric.RuntimeEnvironment

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class DuckChatContextualWebViewViewModelTest {

    @get:Rule
    @Suppress("unused")
    val coroutineRule = CoroutineTestRule()

    private lateinit var testee: DuckChatContextualWebViewViewModel
    private val duckChat: com.duckduckgo.duckchat.api.DuckChat = FakeDuckChat()
    private val duckChatInternal: DuckChatInternal = mock()
    private val duckChatJSHelper: DuckChatJSHelper = mock()
    private val contextualDataStore = FakeDuckChatContextualDataStore()
    private val timeProvider = FakeDuckChatContextualTimeProvider()
    private val sessionTimeoutProvider = FakeDuckChatContextualSessionTimeoutProvider()
    private val duckChatPixels: DuckChatPixels = mock()
    private val entryWideEvent: DuckAiEntryWideEvent = mock()
    private val pdfPageContextResolver: PdfPageContextResolver = mock()
    private val selectionJourney: DuckAiSelectionJourneyWideEvent = mock()
    private val duckChatFeature: DuckChatFeature = mock()
    private val termsConsent: DuckAiTermsConsent = mock()
    private val contextualFireButtonToggle: Toggle = mock()
    private val modelManager: com.duckduckgo.duckchat.impl.models.DuckAiModelManager = mock()
    private val chatHistoryRepository: ChatHistoryRepository = mock()
    private val contextualEntryPromptStore: ContextualEntryPromptStore = mock()
    private val textSelectionRepository: TextSelectionRepository = mock()
    private val limitsHandler = RealLimitsHandler()
    private val recentChatsFlow = MutableStateFlow<List<ChatHistoryItem>>(emptyList())
    private val promoRecordEvents = MutableSharedFlow<SubscriptionEventData>()
    private val promoCampaignJSHelper: PromoCampaignJSHelper = mock()
    private val sheetCloseRequests = ContextualSheetCloseRequests()
    private val errorStore = FakeNativeInputErrorStore()

    private val serializedPageData =
        """
        {
            "title": "Page Title",
            "url": "https://example.com",
            "content": "Extracted DOM text...",
            "truncated": false,
            "fullContentLength": 1234
        }
        """.trimIndent()

    @Before
    fun setup() {
        whenever(duckChatFeature.contextualFireButton()).thenReturn(contextualFireButtonToggle)
        whenever(contextualFireButtonToggle.isEnabled()).thenReturn(false)
        whenever(chatHistoryRepository.observeChats()).thenReturn(recentChatsFlow)
        whenever(promoCampaignJSHelper.promoRecordEvents).thenReturn(promoRecordEvents)
        whenever(duckChatJSHelper.localModelEvents(any(), any())).thenReturn(emptyFlow())
        whenever(duckChatInternal.isAutomaticContextAttachmentEnabled()).thenReturn(true)
        whenever(textSelectionRepository.selections(any())).thenReturn(MutableStateFlow(emptyList()))
        whenever(duckChatJSHelper.onNativeAction(NativeAction.NEW_CHAT)).thenReturn(
            SubscriptionEventData(RealDuckChatJSHelper.DUCK_CHAT_FEATURE_NAME, "submitNewChatAction", JSONObject()),
        )
        testee = buildViewModel()
    }

    private fun pdfResult(data: String? = null) = PdfPageContextResolver.Result.Pdf(
        DuckAiPdfMetadata(
            "document.pdf",
            "https://example.com/document.pdf",
            DuckAiPdfMetadata.Availability.AVAILABLE,
        ),
        data,
    )

    @Test
    fun `removing PDF during manual attachment prevents sending bytes`() = runTest {
        whenever(duckChatInternal.isAutomaticContextAttachmentEnabled()).thenReturn(false)
        val pdf = """{"title":"document.pdf","url":"https://example.com/document.pdf","mimeType":"application/pdf","attachable":true}"""
        val pending = kotlinx.coroutines.CompletableDeferred<PdfPageContextResolver.Result?>()
        whenever(
            pdfPageContextResolver.resolve(
                "tab-1",
                pdf,
                true,
                PageContextTrigger.USER_REQUEST,
            ),
        ).doSuspendableAnswer { pending.await() }
        testee.onPageContextReceived("tab-1", pdf)
        testee.subscriptionEventDataFlow.test {
            awaitItem()
            testee.addPageContext()
            testee.removePageContext()
            pending.complete(pdfResult("JVBERi0="))
            expectNoEvents()
        }
    }

    @Test
    fun `failed PDF submission restores prompt for retry`() = runTest {
        whenever(duckChatInternal.isAutomaticContextAttachmentEnabled()).thenReturn(false)
        val pdf = """{"title":"document.pdf","url":"https://example.com/document.pdf","mimeType":"application/pdf","attachable":true}"""
        testee.onPageContextReceived("tab-1", pdf)
        testee.addPageContext()
        whenever(duckChatInternal.isAutomaticContextAttachmentEnabled()).thenReturn(true)
        testee.onPageContextReceived("tab-1", pdf)
        testee.commands.test {
            testee.onPromptSent("Explain this document")
            val command = awaitItem() as DuckChatContextualWebViewViewModel.Command.ChangeSheetState
            assertEquals("Explain this document", command.prefillNativeInput)
        }
    }

    @Test
    fun `PDF metadata with automatic attachment off is pushed without bytes`() = runTest {
        whenever(duckChatInternal.isAutomaticContextAttachmentEnabled()).thenReturn(false)
        val pdf = """{"title":"document.pdf","url":"https://example.com/document.pdf","mimeType":"application/pdf","attachable":true}"""
        whenever(
            pdfPageContextResolver.resolve(
                "tab-1",
                pdf,
                false,
                PageContextTrigger.AUTO,
            ),
        ).thenReturn(pdfResult())
        testee.subscriptionEventDataFlow.test {
            testee.onPageContextReceived("tab-1", pdf)
            val context = awaitItem().params.getJSONObject("pageContext")
            assertEquals("document.pdf", context.getString("title"))
            assertFalse(context.has("data"))
            assertFalse(context.getBoolean("attached"))
        }
        assertFalse(testee.viewState.value.showContext)
        assertEquals("application/pdf", testee.viewState.value.contextMimeType)
    }

    @Test
    fun `oversized PDF removes a previously attached web page`() = runTest {
        testee.onPageContextReceived("tab-1", serializedPageData)
        val pdf = """{"title":"large.pdf","url":"https://example.com/large.pdf","mimeType":"application/pdf","attachable":false}"""
        testee.onPageContextReceived("tab-1", pdf)
        assertFalse(testee.viewState.value.showContext)
        assertEquals("large.pdf", testee.viewState.value.contextTitle)
        testee.addPageContext()
        assertFalse(testee.viewState.value.showContext)
    }

    @Test
    fun `onSheetOpened with no existing chat loads a fresh chat expanded`() = runTest {
        (duckChat as FakeDuckChat).nextUrl = "https://duckduckgo.com/?ia=chat"

        testee.commands.test {
            testee.onSheetOpened("tab-1")

            assertTrue(expectMostRecentItem() is DuckChatContextualWebViewViewModel.Command.LoadUrl)
            cancelAndIgnoreRemainingEvents()
        }
        verify(entryWideEvent).onContextualSheetOpened("tab-1", false, null)
        assertEquals("tab-1", testee.viewState.value.tabId)
        verify(duckChatPixels).reportContextualSheetOpened()
    }

    @Test
    fun `onSheetOpened with pending entry prompt submits it once web app is ready`() = runTest {
        val prompt = NativeInputPrompt("hello", "model-1", "high", null, null, null)
        whenever(contextualEntryPromptStore.consume("tab-1")).thenReturn(ContextualEntryPrompt("tab-1", prompt, null))
        (duckChat as FakeDuckChat).nextUrl = "https://duckduckgo.com/?ia=chat"

        testee.onSheetOpened("tab-1")
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

        testee.subscriptionEventDataFlow.test {
            testee.onWebAppReady()

            val event = awaitItem()
            assertEquals("submitAIChatNativePrompt", event.subscriptionName)
            assertEquals("hello", event.params.getJSONObject("query").getString("prompt"))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `entry prompt with selections does not re-report the submission on web app ready`() = runTest {
        val selections = JSONArray().apply { put(JSONObject().apply { put("content", "picked text") }) }
        val prompt = NativeInputPrompt("hello", "model-1", "high", null, null, null, selectionsJson = selections)
        whenever(contextualEntryPromptStore.consume("tab-1")).thenReturn(ContextualEntryPrompt("tab-1", prompt, null, selectionsJson = selections))
        (duckChat as FakeDuckChat).nextUrl = "https://duckduckgo.com/?ia=chat"

        testee.onSheetOpened("tab-1")
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()
        testee.onWebAppReady()
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

        verify(duckChatPixels, never()).reportContextualPromptSubmittedWithSelections(any())
        verify(selectionJourney, never()).onPromptSubmitted(any())
    }

    @Test
    fun `onPromptSent with selections reports the pixel`() = runTest {
        testee.onSheetOpened("tab-1")
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()
        val selections = JSONArray().apply {
            put(JSONObject().apply { put("content", "one") })
            put(JSONObject().apply { put("content", "two") })
        }

        testee.onPromptSent("Explain", selectionsJson = selections)

        verify(duckChatPixels).reportContextualPromptSubmittedWithSelections(2)
    }

    @Test
    fun `entry prompt aborted before web app ready is not auto-submitted on a later reopen`() = runTest {
        val prompt = NativeInputPrompt("stale", "model-1", "high", null, null, null)
        // Consumed once on open; nothing parked on the subsequent reopen.
        whenever(contextualEntryPromptStore.consume("tab-1")).thenReturn(ContextualEntryPrompt("tab-1", prompt, null), null)
        (duckChat as FakeDuckChat).nextUrl = "https://duckduckgo.com/?ia=chat"

        // Open with a parked prompt, but dismiss before the web app is ready (no onWebAppReady).
        testee.onSheetOpened("tab-1")
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

        // Reopen with nothing parked; the leftover prompt must be dropped.
        testee.onSheetReopened()
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

        testee.subscriptionEventDataFlow.test {
            testee.onWebAppReady()
            expectNoEvents()
        }
    }

    @Test
    fun `reopen with an unreusable session resets to a new chat and hands off to the entry dialog`() = runTest {
        (duckChat as FakeDuckChat).nextUrl = "https://duckduckgo.com/?ia=chat"
        testee.onSheetOpened("tab-1")
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

        contextualDataStore.persistTabClosedTimestamp("tab-1", 1L, BrowserMode.REGULAR)

        testee.commands.test {
            testee.onSheetReopened()
            coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

            assertTrue(expectMostRecentItem() is DuckChatContextualWebViewViewModel.Command.ShowNewChatEntryDialog)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `reopen after the session timed out ends the selection journey as expired`() = runTest {
        (duckChat as FakeDuckChat).nextUrl = "https://duckduckgo.com/?ia=chat"
        testee.onSheetOpened("tab-1")
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()
        contextualDataStore.persistTabClosedTimestamp("tab-1", 0L, BrowserMode.REGULAR)
        sessionTimeoutProvider.timeoutMs = 1_000L
        timeProvider.nowMs = 5_000L

        testee.onSheetReopened()
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

        verify(selectionJourney).onJourneyEnded("tab-1", SelectionTerminalReason.SESSION_EXPIRED)
    }

    @Test
    fun `reopen with the stored chat deleted from history ends the selection journey as new chat`() = runTest {
        (duckChat as FakeDuckChat).nextUrl = "https://duckduckgo.com/?ia=chat"
        testee.onSheetOpened("tab-1")
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()
        contextualDataStore.persistTabChatUrl("tab-1", "https://duckduckgo.com/?ia=chat&chatID=gone", BrowserMode.REGULAR)
        contextualDataStore.persistTabClosedTimestamp("tab-1", 0L, BrowserMode.REGULAR)
        sessionTimeoutProvider.timeoutMs = 10_000L
        timeProvider.nowMs = 1_000L
        recentChatsFlow.value = emptyList()

        testee.onSheetReopened()
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

        verify(selectionJourney).onJourneyEnded("tab-1", SelectionTerminalReason.NEW_CHAT)
    }

    @Test
    fun `sheet closed after reopen entry dialog handoff does not revert the contextual input state`() = runTest {
        (duckChat as FakeDuckChat).nextUrl = "https://duckduckgo.com/?ia=chat"
        testee.onSheetOpened("tab-1")
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

        contextualDataStore.persistTabClosedTimestamp("tab-1", 1L, BrowserMode.REGULAR)

        testee.onSheetReopened()
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

        testee.commands.test {
            // The STATE_HIDDEN that follows the entry dialog handoff must not be treated as a dismissal.
            testee.onSheetClosed()

            assertFalse(expectMostRecentItem() is DuckChatContextualWebViewViewModel.Command.ApplyContextualClosed)
            cancelAndIgnoreRemainingEvents()
        }
        verify(duckChatPixels, never()).reportContextualSheetDismissed()
    }

    @Test
    fun `dictated entry prompt retains voice attribution when sheet opens`() = runTest {
        val prompt = NativeInputPrompt("hello", "model-1", "high", null, null, null)
        whenever(contextualEntryPromptStore.consume("tab-1")).thenReturn(ContextualEntryPrompt("tab-1", prompt, null, voice = true))
        (duckChat as FakeDuckChat).nextUrl = "https://duckduckgo.com/?ia=chat"

        testee.onSheetOpened("tab-1")
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

        verify(entryWideEvent).onContextualSheetOpened("tab-1", true, null, voice = true)
    }

    @Test
    fun `dictated entry prompt retains voice attribution when sheet reopens`() = runTest {
        (duckChat as FakeDuckChat).nextUrl = "https://duckduckgo.com/?ia=chat"
        testee.onSheetOpened("tab-1")
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()
        val prompt = NativeInputPrompt("hello", "model-1", "high", null, null, null)
        whenever(contextualEntryPromptStore.consume("tab-1")).thenReturn(ContextualEntryPrompt("tab-1", prompt, null, voice = true))

        testee.onSheetReopened()
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

        verify(entryWideEvent).onContextualSheetOpened("tab-1", true, null, voice = true)
    }

    @Test
    fun `onSheetOpened reports the sheet opened even for an entry-dialog hand-off`() = runTest {
        val prompt = NativeInputPrompt("hello", "model-1", "high", null, null, null)
        whenever(contextualEntryPromptStore.consume("tab-1")).thenReturn(ContextualEntryPrompt("tab-1", prompt, null))
        (duckChat as FakeDuckChat).nextUrl = "https://duckduckgo.com/?ia=chat"

        testee.onSheetOpened("tab-1")
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

        verify(duckChatPixels).reportContextualSheetOpened()
        verify(entryWideEvent).onContextualSheetOpened("tab-1", true, null)
    }

    @Test
    fun `onSheetOpened reusing an existing chat reports session restored and the sheet opened`() = runTest {
        val chatUrl = "https://duckduckgo.com/?ia=chat&chatID=abc"
        contextualDataStore.persistTabChatUrl("tab-1", chatUrl, BrowserMode.REGULAR)
        recentChatsFlow.value = listOf(
            ChatHistoryItem(
                chatId = "abc",
                displayTitle = "Chat",
                type = ChatType.Discussion,
                model = "",
                pinned = false,
                lastEditMillis = 1L,
            ),
        )

        testee.onSheetOpened("tab-1")
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

        verify(duckChatPixels).reportContextualSheetSessionRestored()
        verify(duckChatPixels).reportContextualSheetOpened()
        verify(entryWideEvent).onContextualSheetOpened("tab-1", false, null)
        verify(entryWideEvent).onContextualSheetUrlResolved("tab-1", chatUrl)
    }

    @Test
    fun `onSheetOpened after the session timed out ends the selection journey as expired`() = runTest {
        contextualDataStore.persistTabChatUrl("tab-1", "https://duckduckgo.com/?ia=chat&chatID=abc", BrowserMode.REGULAR)
        contextualDataStore.persistTabClosedTimestamp("tab-1", 0L, BrowserMode.REGULAR)
        sessionTimeoutProvider.timeoutMs = 1_000L
        timeProvider.nowMs = 5_000L

        testee.onSheetOpened("tab-1")
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

        verify(selectionJourney).onJourneyEnded("tab-1", SelectionTerminalReason.SESSION_EXPIRED)
    }

    @Test
    fun `onSheetOpened after the session timed out stops counting the old chat's attachments`() = runTest {
        contextualDataStore.persistTabChatUrl("tab-1", "https://duckduckgo.com/?ia=chat&chatID=abc", BrowserMode.REGULAR)
        contextualDataStore.persistTabClosedTimestamp("tab-1", 0L, BrowserMode.REGULAR)
        sessionTimeoutProvider.timeoutMs = 1_000L
        timeProvider.nowMs = 5_000L
        limitsHandler.setUsage(ChatStateStore.contextualKey("tab-1"), AIChatAttachmentUsage(imagesUsed = 5))

        testee.onSheetOpened("tab-1")
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(0, limitsHandler.usageFor(ChatStateStore.contextualKey("tab-1")).value.imagesUsed)
    }

    @Test
    fun `entry prompt on sheet reopen stops counting the old chat's attachments`() = runTest {
        (duckChat as FakeDuckChat).nextUrl = "https://duckduckgo.com/?ia=chat"
        testee.onSheetOpened("tab-1")
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()
        limitsHandler.setUsage(ChatStateStore.contextualKey("tab-1"), AIChatAttachmentUsage(imagesUsed = 5))
        val prompt = NativeInputPrompt("hello", "model-1", "high", null, null, null)
        whenever(contextualEntryPromptStore.consume("tab-1")).thenReturn(ContextualEntryPrompt("tab-1", prompt, null))

        testee.onSheetReopened()
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(0, limitsHandler.usageFor(ChatStateStore.contextualKey("tab-1")).value.imagesUsed)
    }

    @Test
    fun `onSheetOpened with no prior session does not expire the selection journey`() = runTest {
        testee.onSheetOpened("tab-1")
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

        verify(selectionJourney, never()).onJourneyEnded(any(), eq(SelectionTerminalReason.SESSION_EXPIRED))
    }

    @Test
    fun `onSheetReopened without a pending entry reports the sheet opened`() = runTest {
        testee.onSheetOpened("tab-1")
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

        testee.onSheetReopened()
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

        // Once for the initial open, once for the reopen.
        verify(duckChatPixels, times(2)).reportContextualSheetOpened()
    }

    @Test
    fun `onSheetReopened reports the sheet opened even for an entry-dialog hand-off`() = runTest {
        testee.onSheetOpened("tab-1")
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

        val prompt = NativeInputPrompt("hello", "model-1", "high", null, null, null)
        whenever(contextualEntryPromptStore.consume("tab-1")).thenReturn(ContextualEntryPrompt("tab-1", prompt, null))
        (duckChat as FakeDuckChat).nextUrl = "https://duckduckgo.com/?ia=chat"

        testee.onSheetReopened()
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

        // Once for the initial open, once for the reopen — the sheet reports the open regardless of hand-off.
        verify(duckChatPixels, times(2)).reportContextualSheetOpened()
    }

    @Test
    fun `onPromptSent with attached page context includes it in the event`() = runTest {
        testee.onSheetOpened("tab-1")
        testee.onPageContextReceived("tab-1", serializedPageData)
        testee.addPageContext()

        testee.subscriptionEventDataFlow.test {
            testee.onPromptSent("Summarize this page")

            val event = expectMostRecentItem()
            assertEquals("submitAIChatNativePrompt", event.subscriptionName)
            val pageContext = event.params.getJSONObject("pageContext")
            assertEquals("Page Title", pageContext.getString("title"))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `onPromptSent with pasted texts includes textPasted in the query`() = runTest {
        testee.onSheetOpened("tab-1")
        val pasted = JSONArray().apply { put(JSONObject().apply { put("content", "long paste") }) }

        testee.subscriptionEventDataFlow.test {
            testee.onPromptSent("Explain", pastedJson = pasted)

            val event = expectMostRecentItem()
            assertEquals(pasted, event.params.getJSONObject("query").getJSONArray("textPasted"))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `entry prompt with a local task carries localTask once web app is ready`() = runTest {
        val prompt = NativeInputPrompt("Summarize this page.", "model-1", "high", null, null, null, localTask = "summarize")
        whenever(contextualEntryPromptStore.consume("tab-1")).thenReturn(ContextualEntryPrompt("tab-1", prompt, null))
        (duckChat as FakeDuckChat).nextUrl = "https://duckduckgo.com/?ia=chat"

        testee.onSheetOpened("tab-1")
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

        testee.subscriptionEventDataFlow.test {
            testee.onWebAppReady()

            val query = awaitItem().params.getJSONObject("query")
            assertEquals("summarize", query.getString("localTask"))
            assertEquals(true, query.getBoolean("autoSubmit"))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `entry prompt from a suggestion carries suggestionId once web app is ready`() = runTest {
        val prompt = NativeInputPrompt("What are the key takeaways?", "model-1", "high", null, null, null, suggestionId = "key-takeaways")
        whenever(contextualEntryPromptStore.consume("tab-1")).thenReturn(ContextualEntryPrompt("tab-1", prompt, null))
        (duckChat as FakeDuckChat).nextUrl = "https://duckduckgo.com/?ia=chat"

        testee.onSheetOpened("tab-1")
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

        testee.subscriptionEventDataFlow.test {
            testee.onWebAppReady()

            val query = awaitItem().params.getJSONObject("query")
            assertEquals("key-takeaways", query.getString("suggestionId"))
            assertFalse(query.has("localTask"))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `onPromptSent sends no localTask`() = runTest {
        testee.onSheetOpened("tab-1")

        testee.subscriptionEventDataFlow.test {
            testee.onPromptSent("hello")

            val query = expectMostRecentItem().params.getJSONObject("query")
            assertFalse(query.has("localTask"))
            assertFalse(query.has("suggestionId"))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `entry prompt with pasted texts carries textPasted once web app is ready`() = runTest {
        val pasted = JSONArray().apply { put(JSONObject().apply { put("content", "long paste") }) }
        val prompt = NativeInputPrompt("hello", "model-1", "high", null, null, null, pastedJson = pasted)
        whenever(contextualEntryPromptStore.consume("tab-1")).thenReturn(ContextualEntryPrompt("tab-1", prompt, null))
        (duckChat as FakeDuckChat).nextUrl = "https://duckduckgo.com/?ia=chat"

        testee.onSheetOpened("tab-1")
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

        testee.subscriptionEventDataFlow.test {
            testee.onWebAppReady()

            val event = awaitItem()
            assertEquals(pasted, event.params.getJSONObject("query").getJSONArray("textPasted"))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `removePageContext hides the attached context`() = runTest {
        testee.onSheetOpened("tab-1")
        testee.onPageContextReceived("tab-1", serializedPageData)
        testee.addPageContext()
        assertTrue(testee.viewState.value.showContext)

        testee.removePageContext()

        assertFalse(testee.viewState.value.showContext)
        verify(duckChatPixels).reportContextualPageContextRemovedNative()
    }

    @Test
    fun `onPageContextReceived auto-attaches the current context when automatic attachment is enabled`() = runTest {
        whenever(duckChatInternal.isAutomaticContextAttachmentEnabled()).thenReturn(true)

        testee.onPageContextReceived("tab-1", serializedPageData)

        assertTrue(testee.viewState.value.showContext)
        assertEquals("Page Title", testee.viewState.value.contextTitle)
        verify(duckChatPixels).reportContextualPageContextAutoAttached()
    }

    @Test
    fun `onPageContextReceived does not auto-attach when text selections are attached`() = runTest {
        whenever(duckChatInternal.isAutomaticContextAttachmentEnabled()).thenReturn(true)
        whenever(textSelectionRepository.selections("tab-1"))
            .thenReturn(MutableStateFlow(listOf(TextSelection(id = "1", text = "selected", url = "https://example.com"))))

        testee.onPageContextReceived("tab-1", serializedPageData)

        assertFalse(testee.viewState.value.showContext)
        verify(duckChatPixels, never()).reportContextualPageContextAutoAttached()
    }

    @Test
    fun `onPageContextReceived does not auto-attach while an image asked about is in the input`() = runTest {
        whenever(duckChatInternal.isAutomaticContextAttachmentEnabled()).thenReturn(true)
        testee.onImageAttached()

        testee.onPageContextReceived("tab-1", serializedPageData)

        assertFalse(testee.viewState.value.showContext)
        verify(duckChatPixels, never()).reportContextualPageContextAutoAttached()
    }

    @Test
    fun `onPageContextReceived auto-attaches again once the image asked about is sent`() = runTest {
        whenever(duckChatInternal.isAutomaticContextAttachmentEnabled()).thenReturn(true)
        testee.onImageAttached()
        testee.onPromptSent("prompt")

        testee.onPageContextReceived("tab-1", serializedPageData)

        assertTrue(testee.viewState.value.showContext)
    }

    @Test
    fun `onPageContextReceived does not auto-attach when automatic attachment is disabled`() = runTest {
        whenever(duckChatInternal.isAutomaticContextAttachmentEnabled()).thenReturn(false)

        testee.onPageContextReceived("tab-1", serializedPageData)

        assertFalse(testee.viewState.value.showContext)
        verify(duckChatPixels, never()).reportContextualPageContextAutoAttached()
    }

    @Test
    fun `onPageContextReceived does not re-attach context the user removed`() = runTest {
        whenever(duckChatInternal.isAutomaticContextAttachmentEnabled()).thenReturn(true)

        testee.onPageContextReceived("tab-1", serializedPageData)
        testee.removePageContext()
        testee.onPageContextReceived("tab-1", serializedPageData)

        assertFalse(testee.viewState.value.showContext)
    }

    @Test
    fun `native input auto-attach during hand-off does not add context to the first prompt`() = runTest {
        whenever(duckChatInternal.isAutomaticContextAttachmentEnabled()).thenReturn(true)
        val prompt = NativeInputPrompt("hello", "model-1", "high", null, null, null)
        whenever(contextualEntryPromptStore.consume("tab-1"))
            .thenReturn(ContextualEntryPrompt("tab-1", prompt, serializedPageContext = null))
        (duckChat as FakeDuckChat).nextUrl = "https://duckduckgo.com/?ia=chat"

        testee.onSheetOpened("tab-1")
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

        testee.subscriptionEventDataFlow.test {
            // The entry dialog handed off no context, so the sheet must not auto-attach the current page...
            testee.onPageContextReceived("tab-1", serializedPageData)
            assertEquals("submitAIChatPageContext", awaitItem().subscriptionName)
            assertFalse(testee.viewState.value.showContext)

            // ...and the first prompt is frozen to the entry dialog's (empty) attachment, so it carries none.
            testee.onWebAppReady()
            val promptEvent = awaitItem()
            assertEquals("submitAIChatNativePrompt", promptEvent.subscriptionName)
            assertTrue(promptEvent.params.isNull("pageContext"))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `first prompt from a with-context entry hand-off carries the entry page context`() = runTest {
        val prompt = NativeInputPrompt("hello", "model-1", "high", null, null, null)
        whenever(contextualEntryPromptStore.consume("tab-1"))
            .thenReturn(ContextualEntryPrompt("tab-1", prompt, serializedPageContext = serializedPageData))
        (duckChat as FakeDuckChat).nextUrl = "https://duckduckgo.com/?ia=chat"

        testee.onSheetOpened("tab-1")
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

        testee.subscriptionEventDataFlow.test {
            testee.onWebAppReady()

            val promptEvent = awaitItem()
            assertEquals("submitAIChatNativePrompt", promptEvent.subscriptionName)
            assertEquals("Page Title", promptEvent.params.getJSONObject("pageContext").getString("title"))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `no-context entry hand-off does not re-attach the current page while it stays put`() = runTest {
        val prompt = NativeInputPrompt("hello", "model-1", "high", null, null, null)
        whenever(contextualEntryPromptStore.consume("tab-1"))
            .thenReturn(ContextualEntryPrompt("tab-1", prompt, serializedPageContext = null))

        testee.onSheetOpened("tab-1")
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

        testee.onPageContextReceived("tab-1", serializedPageData)
        assertFalse(testee.viewState.value.showContext)

        // A repeated report for the same page still must not auto-attach.
        testee.onPageContextReceived("tab-1", serializedPageData)
        assertFalse(testee.viewState.value.showContext)
    }

    @Test
    fun `no-context entry hand-off re-attaches after the user navigates to a new page`() = runTest {
        val prompt = NativeInputPrompt("hello", "model-1", "high", null, null, null)
        whenever(contextualEntryPromptStore.consume("tab-1"))
            .thenReturn(ContextualEntryPrompt("tab-1", prompt, serializedPageContext = null))

        testee.onSheetOpened("tab-1")
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

        testee.onPageContextReceived("tab-1", serializedPageData)
        assertFalse(testee.viewState.value.showContext)

        val otherPageData =
            """
            {
                "title": "Other Page",
                "url": "https://other.example.com",
                "content": "Other extracted DOM text...",
                "truncated": false,
                "fullContentLength": 4321
            }
            """.trimIndent()
        testee.onPageContextReceived("tab-1", otherPageData)

        assertTrue(testee.viewState.value.showContext)
        assertEquals("Other Page", testee.viewState.value.contextTitle)
    }

    @Test
    fun `no-context entry hand-off re-attaches when the user manually attaches`() = runTest {
        val prompt = NativeInputPrompt("hello", "model-1", "high", null, null, null)
        whenever(contextualEntryPromptStore.consume("tab-1"))
            .thenReturn(ContextualEntryPrompt("tab-1", prompt, serializedPageContext = null))

        testee.onSheetOpened("tab-1")
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

        testee.onPageContextReceived("tab-1", serializedPageData)
        assertFalse(testee.viewState.value.showContext)

        testee.addPageContext()

        assertTrue(testee.viewState.value.showContext)
        assertEquals("Page Title", testee.viewState.value.contextTitle)
    }

    @Test
    fun `onNewChatRequestedFromPopup resets chat and hands off to the entry dialog`() = runTest {
        testee.onSheetOpened("tab-1")

        testee.commands.test {
            testee.onNewChatRequestedFromPopup()

            assertTrue(expectMostRecentItem() is DuckChatContextualWebViewViewModel.Command.ShowNewChatEntryDialog)
            cancelAndIgnoreRemainingEvents()
        }
        verify(duckChatPixels).reportContextualSheetNewChatFromPopup()
    }

    @Test
    fun `sheet closed after New Chat handoff does not revert the contextual input state`() = runTest {
        testee.onSheetOpened("tab-1")
        testee.onNewChatRequestedFromPopup()

        testee.commands.test {
            testee.onSheetClosed()

            assertFalse(expectMostRecentItem() is DuckChatContextualWebViewViewModel.Command.ApplyContextualClosed)
            cancelAndIgnoreRemainingEvents()
        }
        verify(duckChatPixels, never()).reportContextualSheetDismissed()
        verify(entryWideEvent, never()).onContextualSheetClosed(any())
    }

    @Test
    fun `sheet closed by the user reverts the contextual input state`() = runTest {
        testee.onSheetOpened("tab-1")

        testee.commands.test {
            testee.onSheetClosed()

            val command = expectMostRecentItem()
            assertTrue(command is DuckChatContextualWebViewViewModel.Command.ApplyContextualClosed)
            assertEquals("tab-1", (command as DuckChatContextualWebViewViewModel.Command.ApplyContextualClosed).tabId)
            cancelAndIgnoreRemainingEvents()
        }
        verify(duckChatPixels).reportContextualSheetDismissed()
        verify(entryWideEvent).onContextualSheetClosed("tab-1")
    }

    @Test
    fun `onContextualFireConfirmed resets chat and hides the sheet`() = runTest {
        testee.onSheetOpened("tab-1")

        testee.commands.test {
            testee.onContextualFireConfirmed()

            val command = expectMostRecentItem()
            assertTrue(command is DuckChatContextualWebViewViewModel.Command.ChangeSheetState)
            assertEquals(BottomSheetBehavior.STATE_HIDDEN, (command as DuckChatContextualWebViewViewModel.Command.ChangeSheetState).newState)
            cancelAndIgnoreRemainingEvents()
        }
        verify(duckChatPixels).reportContextualFireButtonConfirmed()
    }

    @Test
    fun `onContextualFireConfirmed clears attached text selections`() = runTest {
        testee.onSheetOpened("tab-1")

        testee.onContextualFireConfirmed()

        verify(textSelectionRepository).consume("tab-1")
    }

    @Test
    fun `onNewChatRequestedFromPopup clears attached text selections`() = runTest {
        testee.onSheetOpened("tab-1")

        testee.onNewChatRequestedFromPopup()

        verify(textSelectionRepository).consume("tab-1")
    }

    @Test
    fun `onNewChatRequestedFromPopup resets the sheet chat's attachment usage but not the tab's`() = runTest {
        limitsHandler.setUsage("tab-1", AIChatAttachmentUsage(imagesUsed = 2))
        limitsHandler.setUsage(ChatStateStore.contextualKey("tab-1"), AIChatAttachmentUsage(imagesUsed = 5))
        testee.onSheetOpened("tab-1")

        testee.onNewChatRequestedFromPopup()

        assertEquals(0, limitsHandler.usageFor(ChatStateStore.contextualKey("tab-1")).value.imagesUsed)
        assertEquals(2, limitsHandler.usageFor("tab-1").value.imagesUsed)
    }

    @Test
    fun `onFullModeRequested opens fullscreen`() = runTest {
        (duckChat as FakeDuckChat).nextUrl = "https://duckduckgo.com/?ia=chat"

        testee.commands.test {
            testee.onFullModeRequested()

            assertTrue(expectMostRecentItem() is DuckChatContextualWebViewViewModel.Command.OpenFullscreenMode)
            cancelAndIgnoreRemainingEvents()
        }
        verify(duckChatPixels).reportContextualSheetExpanded()
    }

    @Test
    fun `onFullModeRequested twice opens fullscreen and reports once`() = runTest {
        (duckChat as FakeDuckChat).nextUrl = "https://duckduckgo.com/?ia=chat"

        testee.commands.test {
            testee.onFullModeRequested()
            testee.onFullModeRequested()

            assertTrue(awaitItem() is DuckChatContextualWebViewViewModel.Command.OpenFullscreenMode)
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
        verify(duckChatPixels).reportContextualSheetExpanded()
        verify(duckChatInternal).reportDuckChatEntry(DuckChatEntryPoint.CONTEXTUAL_CHAT, opensNewTab = true, hasPrompt = false)
    }

    @Test
    fun `onFullModeRequested ends the selection journey as moved to tab`() = runTest {
        (duckChat as FakeDuckChat).nextUrl = "https://duckduckgo.com/?ia=chat"
        testee.onSheetOpened("tab-1")

        testee.onFullModeRequested()

        verify(selectionJourney).onJourneyEnded("tab-1", SelectionTerminalReason.MOVED_TO_TAB)
        verify(textSelectionRepository).consume("tab-1")
    }

    @Test
    fun `onFullModeRequested with no existing chat reports entry without a prompt`() = runTest {
        (duckChat as FakeDuckChat).nextUrl = "https://duckduckgo.com/?ia=chat"

        testee.onFullModeRequested()

        verify(duckChatInternal).reportDuckChatEntry(DuckChatEntryPoint.CONTEXTUAL_CHAT, opensNewTab = true, hasPrompt = false)
    }

    @Test
    fun `onFullModeRequested with an existing chat reports entry with a prompt`() = runTest {
        testee.onChatPageLoaded("https://duckduckgo.com/?chatID=abc")
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

        testee.onFullModeRequested()

        verify(duckChatInternal).reportDuckChatEntry(DuckChatEntryPoint.CONTEXTUAL_CHAT, opensNewTab = true, hasPrompt = true)
    }

    @Test
    fun `onOpenDuckAiFromPopup opens a new duck ai tab with no prompt`() = runTest {
        (duckChat as FakeDuckChat).nextUrl = "https://duckduckgo.com/?ia=chat"
        testee.onSheetOpened("tab-1")

        testee.commands.test {
            testee.onOpenDuckAiFromPopup()

            val command = expectMostRecentItem()
            assertTrue(command is DuckChatContextualWebViewViewModel.Command.OpenChatUrl)
            command as DuckChatContextualWebViewViewModel.Command.OpenChatUrl
            assertEquals("https://duckduckgo.com/?ia=chat", command.url)
            assertEquals("tab-1", command.sourceTabId)
            cancelAndIgnoreRemainingEvents()
        }
        verify(duckChatPixels).reportContextualOpenDuckAiMenuTapped()
        verify(duckChatInternal).reportDuckChatEntry(DuckChatEntryPoint.CONTEXTUAL_CHAT, opensNewTab = true, hasPrompt = false)
    }

    @Test
    fun `onRecentChatClicked opens the chat and reports the contextual recent chat entry point`() = runTest {
        whenever(duckChatInternal.buildChatUrl("chat-1")).thenReturn("https://duckduckgo.com/?ia=chat&chatID=chat-1")
        testee.onSheetOpened("tab-1")

        testee.commands.test {
            testee.onRecentChatClicked("chat-1")

            val command = expectMostRecentItem()
            assertTrue(command is DuckChatContextualWebViewViewModel.Command.OpenChatUrl)
            command as DuckChatContextualWebViewViewModel.Command.OpenChatUrl
            assertEquals("https://duckduckgo.com/?ia=chat&chatID=chat-1", command.url)
            assertEquals("tab-1", command.sourceTabId)
            cancelAndIgnoreRemainingEvents()
        }
        verify(duckChatPixels).reportContextualRecentChatSelected()
        verify(duckChatInternal).reportDuckChatEntry(DuckChatEntryPoint.RECENT_CHAT_CONTEXTUAL, opensNewTab = true, hasPrompt = false)
    }

    @Test
    fun `onChatsIconClicked with no recent chats launches chat history`() = runTest {
        testee.commands.test {
            testee.onChatsIconClicked()

            assertTrue(expectMostRecentItem() is DuckChatContextualWebViewViewModel.Command.LaunchChatHistory)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `onChatsIconClicked with recent chats shows the popup`() = runTest {
        recentChatsFlow.value = listOf(
            ChatHistoryItem(
                chatId = "c1",
                displayTitle = "Chat",
                type = ChatType.Discussion,
                model = "",
                pinned = false,
                lastEditMillis = 1L,
            ),
        )
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

        testee.commands.test {
            testee.onChatsIconClicked()

            assertTrue(expectMostRecentItem() is DuckChatContextualWebViewViewModel.Command.ShowChatsPopup)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `close request for the sheet's tab hides the sheet`() = runTest {
        testee.onSheetOpened("tab-1")
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

        testee.commands.test {
            sheetCloseRequests.close("tab-1")

            val command = expectMostRecentItem()
            assertEquals(BottomSheetBehavior.STATE_HIDDEN, (command as DuckChatContextualWebViewViewModel.Command.ChangeSheetState).newState)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `close request for another tab leaves the sheet open`() = runTest {
        testee.onSheetOpened("tab-1")
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

        testee.commands.test {
            sheetCloseRequests.close("tab-2")
            coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

            val hidden = cancelAndConsumeRemainingEvents().any {
                val command = (it as? Event.Item)?.value
                command is DuckChatContextualWebViewViewModel.Command.ChangeSheetState && command.newState == BottomSheetBehavior.STATE_HIDDEN
            }
            assertFalse(hidden)
        }
    }

    @Test
    fun `onContextualClose hides the sheet`() = runTest {
        testee.commands.test {
            testee.onContextualClose()

            val command = expectMostRecentItem()
            assertTrue(command is DuckChatContextualWebViewViewModel.Command.ChangeSheetState)
            assertEquals(BottomSheetBehavior.STATE_HIDDEN, (command as DuckChatContextualWebViewViewModel.Command.ChangeSheetState).newState)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `onChatPageLoaded with a chat id persists the url and shows fullscreen`() = runTest {
        testee.onSheetOpened("tab-1")
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

        testee.onChatPageLoaded("https://duckduckgo.com/?chatID=abc")
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

        assertTrue(testee.viewState.value.showFullscreen)
        assertEquals("https://duckduckgo.com/?chatID=abc", contextualDataStore.getTabChatUrl("tab-1"))
    }

    @Test
    fun `handleJSCall close returns true and closes the sheet`() = runTest {
        assertTrue(testee.handleJSCall(RealDuckChatJSHelper.METHOD_CLOSE_AI_CHAT))
        assertFalse(testee.handleJSCall("some.other.method"))
    }

    @Test
    fun `onVoiceRecognitionSuccess opens a search for a non duck ai result`() = runTest {
        testee.commands.test {
            testee.onVoiceRecognitionSuccess("weather today", isDuckAiResult = false)

            assertTrue(expectMostRecentItem() is DuckChatContextualWebViewViewModel.Command.OpenSearchInNewTab)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `when prompt sent then the terms consent is carried on the event`() = runTest {
        testee.onPromptSent("Hello Duck.ai")
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

        verify(termsConsent).carry(any(), eq(BrowserMode.REGULAR))
    }

    @Test
    fun `when a canned entry prompt is sent then the terms consent is not carried`() = runTest {
        val prompt = NativeInputPrompt("Translate this page", null, null, null, null, null)
        whenever(contextualEntryPromptStore.consume("tab-1"))
            .thenReturn(ContextualEntryPrompt("tab-1", prompt, serializedPageContext = null, carriesTermsConsent = false))
        (duckChat as FakeDuckChat).nextUrl = "https://duckduckgo.com/?ia=chat"

        testee.onSheetOpened("tab-1")
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()
        testee.onWebAppReady()
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

        verify(termsConsent, never()).carry(any(), any())
    }

    @Test
    fun `when a typed entry prompt is sent then the terms consent is carried`() = runTest {
        val prompt = NativeInputPrompt("hello", null, null, null, null, null)
        whenever(contextualEntryPromptStore.consume("tab-1"))
            .thenReturn(ContextualEntryPrompt("tab-1", prompt, serializedPageContext = null))
        (duckChat as FakeDuckChat).nextUrl = "https://duckduckgo.com/?ia=chat"

        testee.onSheetOpened("tab-1")
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()
        testee.onWebAppReady()
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

        verify(termsConsent).carry(any(), eq(BrowserMode.REGULAR))
    }

    @Test
    fun `when the promo record changes then its event is sent to the web app`() = runTest {
        val event = SubscriptionEventData(RealDuckChatJSHelper.DUCK_CHAT_FEATURE_NAME, "submitAIChatBonusRecord", JSONObject())

        testee.subscriptionEventDataFlow.test {
            promoRecordEvents.emit(event)

            assertEquals(event, awaitItem())
        }
    }

    @Test
    fun `when a local model event arrives for the sheet's tab then it is sent to the web app`() = runTest {
        val event = SubscriptionEventData(RealDuckChatJSHelper.DUCK_CHAT_FEATURE_NAME, "submitAIChatLocalRunChunk", JSONObject())
        val sheetEvents = MutableSharedFlow<SubscriptionEventData>()
        whenever(duckChatJSHelper.localModelEvents("tab-1", contextual = true)).thenReturn(sheetEvents)

        testee.subscriptionEventDataFlow.test {
            testee.onSheetOpened("tab-1")
            coroutineRule.testScope.testScheduler.runCurrent()
            sheetEvents.emit(event)

            assertEquals(event, expectMostRecentItem())
        }
    }

    @Test
    fun `ask about page without a readable page shows the error after the timeout`() = runTest {
        testee.onSheetOpened("tab-1")

        testee.onAskAboutPageClicked()
        coroutineRule.testScope.testScheduler.advanceTimeBy(4_999)
        assertNull(errorStore.shownMessage("tab-1"))
        coroutineRule.testScope.testScheduler.advanceTimeBy(2)

        assertEquals("This page can't be read. Try adding it again.", errorStore.shownMessage("tab-1"))
        assertFalse(testee.viewState.value.showContext)
    }

    @Test
    fun `ask about page attaches a page that arrives before the timeout`() = runTest {
        whenever(duckChatInternal.isAutomaticContextAttachmentEnabled()).thenReturn(false)
        testee.onSheetOpened("tab-1")

        testee.onAskAboutPageClicked()
        testee.commands.test {
            assertEquals(DuckChatContextualWebViewViewModel.Command.RequestPageContext, expectMostRecentItem())
        }
        testee.onPageContextReceived("tab-1", serializedPageData)
        coroutineRule.testScope.testScheduler.advanceTimeBy(10_000)

        assertTrue(testee.viewState.value.showContext)
        assertNull(errorStore.shownMessage("tab-1"))
    }

    @Test
    fun `ask about page attaches a page that arrives after the timeout and clears the error`() = runTest {
        whenever(duckChatInternal.isAutomaticContextAttachmentEnabled()).thenReturn(false)
        testee.onSheetOpened("tab-1")

        testee.onAskAboutPageClicked()
        coroutineRule.testScope.testScheduler.advanceTimeBy(5_001)
        assertEquals("This page can't be read. Try adding it again.", errorStore.shownMessage("tab-1"))
        testee.onPageContextReceived("tab-1", serializedPageData)

        assertTrue(testee.viewState.value.showContext)
        assertNull(errorStore.shownMessage("tab-1"))
    }

    @Test
    fun `ask about page with auto attach attaches the arriving page once`() = runTest {
        whenever(duckChatInternal.isAutomaticContextAttachmentEnabled()).thenReturn(true)
        testee.onSheetOpened("tab-1")

        testee.onAskAboutPageClicked()
        testee.onPageContextReceived("tab-1", serializedPageData)
        coroutineRule.testScope.testScheduler.advanceUntilIdle()

        assertTrue(testee.viewState.value.showContext)
        verify(duckChatPixels).reportContextualPageContextAutoAttached()
        verify(duckChatPixels, never()).reportContextualPageContextManuallyAttachedNative()
    }

    @Test
    fun `web composer page request waits for a page still loading`() = runTest {
        testee.onSheetOpened("tab-1")
        val request = coroutineRule.testScope.launch {
            testee.awaitPageForJsCall(RealDuckChatJSHelper.METHOD_GET_PAGE_CONTEXT, JSONObject().put("reason", "userAction"))
        }

        coroutineRule.testScope.testScheduler.advanceTimeBy(1_000)
        assertFalse(request.isCompleted)
        testee.onPageContextReceived("tab-1", serializedPageData)
        coroutineRule.testScope.testScheduler.runCurrent()

        assertTrue(request.isCompleted)
        assertEquals(serializedPageData, testee.currentPageContext)
    }

    @Test
    fun `web composer page request stops waiting after the timeout`() = runTest {
        testee.onSheetOpened("tab-1")
        val request = coroutineRule.testScope.launch {
            testee.awaitPageForJsCall(RealDuckChatJSHelper.METHOD_GET_PAGE_CONTEXT, JSONObject().put("reason", "userAction"))
        }

        coroutineRule.testScope.testScheduler.advanceTimeBy(4_999)
        assertFalse(request.isCompleted)
        coroutineRule.testScope.testScheduler.advanceTimeBy(2)

        assertTrue(request.isCompleted)
    }

    @Test
    fun `web composer init request does not wait for a page`() = runTest {
        testee.onSheetOpened("tab-1")
        val request = coroutineRule.testScope.launch {
            testee.awaitPageForJsCall(RealDuckChatJSHelper.METHOD_GET_PAGE_CONTEXT, JSONObject().put("reason", "init"))
        }

        coroutineRule.testScope.testScheduler.runCurrent()

        assertTrue(request.isCompleted)
    }

    @Test
    fun `web composer page request on a PDF does not wait`() = runTest {
        whenever(pdfPageContextResolver.getMetadata("tab-1")).thenReturn(
            DuckAiPdfMetadata("document.pdf", "https://example.com/document.pdf", DuckAiPdfMetadata.Availability.AVAILABLE),
        )
        testee.onSheetOpened("tab-1")
        val request = coroutineRule.testScope.launch {
            testee.awaitPageForJsCall(RealDuckChatJSHelper.METHOD_GET_PAGE_CONTEXT, JSONObject().put("reason", "userAction"))
        }

        coroutineRule.testScope.testScheduler.runCurrent()

        assertTrue(request.isCompleted)
    }

    @Test
    fun `ask about page on a PDF that is too large shows the file size error`() = runTest {
        whenever(duckChatInternal.isAutomaticContextAttachmentEnabled()).thenReturn(false)
        val pdf = """{"title":"document.pdf","url":"https://example.com/document.pdf","mimeType":"application/pdf","attachable":false}"""
        whenever(pdfPageContextResolver.getMetadata("tab-1")).thenReturn(
            DuckAiPdfMetadata("document.pdf", "https://example.com/document.pdf", DuckAiPdfMetadata.Availability.TOO_LARGE),
        )
        testee.onPageContextReceived("tab-1", pdf)

        testee.onAskAboutPageClicked()

        assertEquals("This file is too large. The maximum file size is 30MB.", errorStore.shownMessage("tab-1"))
        assertFalse(testee.viewState.value.showContext)
    }

    @Test
    fun `attaching a PDF that can't be read shows the error`() = runTest {
        whenever(duckChatInternal.isAutomaticContextAttachmentEnabled()).thenReturn(false)
        val pdf = """{"title":"document.pdf","url":"https://example.com/document.pdf","mimeType":"application/pdf","attachable":true}"""
        whenever(pdfPageContextResolver.resolve("tab-1", pdf, true, PageContextTrigger.USER_REQUEST)).thenReturn(
            PdfPageContextResolver.Result.Pdf(
                DuckAiPdfMetadata("document.pdf", "https://example.com/document.pdf", DuckAiPdfMetadata.Availability.UNAVAILABLE),
            ),
        )
        testee.onPageContextReceived("tab-1", pdf)

        testee.onAskAboutPageClicked()

        assertEquals("This page can't be read. Try adding it again.", errorStore.shownMessage("tab-1"))
        assertFalse(testee.viewState.value.showContext)
    }

    private fun buildViewModel() = DuckChatContextualWebViewViewModel(
        pdfPageContextResolver = pdfPageContextResolver,
        attachErrors = PageContextAttachErrors(
            RuntimeEnvironment.getApplication(),
            errorStore,
            duckChatPixels,
            FakeFeatureToggleFactory.create(DuckChatFeature::class.java).apply {
                nativeInputErrorFooter().setRawStoredState(Toggle.State(enable = true))
            },
        ),
        sheetCloseRequests = sheetCloseRequests,
        dispatchers = coroutineRule.testDispatcherProvider,
        duckChat = duckChat,
        duckChatInternal = duckChatInternal,
        duckChatJSHelper = duckChatJSHelper,
        contextualDataStore = contextualDataStore,
        sessionTimeoutProvider = sessionTimeoutProvider,
        timeProvider = timeProvider,
        duckChatPixels = duckChatPixels,
        selectionJourney = selectionJourney,
        duckChatFeature = duckChatFeature,
        modelManager = modelManager,
        chatHistoryRepository = chatHistoryRepository,
        contextualEntryPromptStore = contextualEntryPromptStore,
        textSelectionRepository = textSelectionRepository,
        termsConsent = termsConsent,
        browserMode = BrowserMode.REGULAR,
        entryWideEvent = entryWideEvent,
        promoCampaignJSHelper = promoCampaignJSHelper,
        limitsHandler = limitsHandler,
    )

    private class FakeDuckChat : com.duckduckgo.duckchat.api.DuckChat {
        var nextUrl: String = ""
        private val nativeChatInputEnabled = MutableStateFlow(false)

        override fun isEnabled(): Boolean = true
        override fun openDuckChat(entryPoint: com.duckduckgo.duckchat.api.DuckChatEntryPoint) = Unit
        override fun openDuckChatWithAutoPrompt(query: String, entryPoint: com.duckduckgo.duckchat.api.DuckChatEntryPoint, voice: Boolean) = Unit
        override fun openDuckChatWithPrefill(query: String, entryPoint: com.duckduckgo.duckchat.api.DuckChatEntryPoint) = Unit
        override fun reportDuckChatEntry(
            entryPoint: com.duckduckgo.duckchat.api.DuckChatEntryPoint,
            opensNewTab: Boolean,
            hasPrompt: Boolean,
            voice: Boolean,
        ) = Unit
        override fun getDuckChatUrl(
            query: String,
            autoPrompt: Boolean,
            sidebar: Boolean,
        ): String = nextUrl

        override fun getDuckChatSettingsUrl(): String = "https://duck.ai?settings=open"

        override fun isDuckChatUrl(uri: android.net.Uri): Boolean =
            uri.host == "duck.ai" || uri.host == "duckduckgo.com"
        override suspend fun wasOpenedBefore(): Boolean = false

        override suspend fun setInputScreenUserSetting(enabled: Boolean) = Unit
        override suspend fun isInputScreenEverEnabled(): Boolean = false

        override suspend fun isAskDuckAiSuggestionHighlightEnabled(): Boolean = false
        override suspend fun setCosmeticInputScreenUserSetting(enabled: Boolean) = Unit
        override fun observeInputScreenUserSettingEnabled(): Flow<Boolean> = emptyFlow()
        override fun observeCosmeticInputScreenUserSettingEnabled(): Flow<Boolean?> = emptyFlow()
        override fun observeAutomaticContextAttachmentUserSettingEnabled(): Flow<Boolean> = flowOf(true)
        override fun observeNativeChatInputEnabled(): Flow<Boolean> = nativeChatInputEnabled
        override fun observeNativeInputNavBarEnabled(): Flow<Boolean> = emptyFlow()
        override suspend fun isStandaloneMigrationCompleted(): Boolean = true
        override suspend fun setChatSuggestionsUserSetting(enabled: Boolean) = Unit
        override fun observeChatSuggestionsUserSettingEnabled(): Flow<Boolean> = flowOf(true)
        override fun openVoiceDuckChat(entryPoint: com.duckduckgo.duckchat.api.DuckChatEntryPoint) { }
        override fun isVoiceChatSessionActive(tabId: String): Boolean = false
        override val activeVoiceChatSessions: Flow<Set<String>> = flowOf(emptySet())
        override fun observeTriggerVoiceChatSessionEnd(): Flow<String> = emptyFlow()
        override fun endVoiceChatSession(tabId: String) { }
        override suspend fun isChatHistoryAvailable(): Boolean = false
        override suspend fun hasUserEnabledChatHistory(): Boolean = false
        override fun observeHasChatSuggestions(): Flow<Boolean> = emptyFlow()
        override suspend fun onAddressBarPickerDuckAiSelected() = Unit
        override fun openDuckChatImageGeneration(entryPoint: DuckChatEntryPoint) = Unit
    }

    private class FakeDuckChatContextualDataStore : DuckChatContextualDataStore {
        private val urls = mutableMapOf<String, String>()
        private val closeTimestamps = mutableMapOf<String, Long>()

        override suspend fun persistTabChatUrl(
            tabId: String,
            url: String,
            mode: BrowserMode,
        ) {
            urls[tabId] = url
        }

        override suspend fun getTabChatUrl(tabId: String): String? = urls[tabId]

        override suspend fun persistTabClosedTimestamp(
            tabId: String,
            timestampMs: Long,
            mode: BrowserMode,
        ) {
            closeTimestamps[tabId] = timestampMs
        }

        override suspend fun getTabClosedTimestamp(tabId: String): Long? = closeTimestamps[tabId]

        override suspend fun resetTabChat(tabId: String) {
            urls.remove(tabId)
        }

        override suspend fun clearTabState(tabIds: Collection<String>) {
            urls.keys.removeAll(tabIds)
            closeTimestamps.keys.removeAll(tabIds)
        }

        override suspend fun clearAll() {
            urls.clear()
            closeTimestamps.clear()
        }
    }

    private class FakeDuckChatContextualSessionTimeoutProvider : DuckChatContextualSessionTimeoutProvider {
        var timeoutMs: Long = 0L

        override fun sessionTimeoutMillis(): Long = timeoutMs
    }

    private class FakeDuckChatContextualTimeProvider : DuckChatContextualTimeProvider {
        var nowMs: Long = 0L

        override fun currentTimeMillis(): Long = nowMs
    }

    @Test
    fun `PDF entry handoff retains document when requested page metadata arrives during encoding`() = runTest {
        val pdf = """{"title":"document.pdf","url":"https://example.com/document.pdf","mimeType":"application/pdf","attachable":true}"""
        val prompt = NativeInputPrompt("Summarize this document", null, null, null, null, null)
        whenever(contextualEntryPromptStore.consume("tab-1"))
            .thenReturn(ContextualEntryPrompt("tab-1", prompt, serializedPageContext = pdf))
        (duckChat as FakeDuckChat).nextUrl = "https://duckduckgo.com/?ia=chat"
        val pending = kotlinx.coroutines.CompletableDeferred<PdfPageContextResolver.Result?>()
        whenever(pdfPageContextResolver.resolve("tab-1", pdf, true, PageContextTrigger.USER_REQUEST)).doSuspendableAnswer { pending.await() }
        testee.onSheetOpened("tab-1")
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

        testee.subscriptionEventDataFlow.test {
            testee.onWebAppReady()
            testee.onPageContextReceived("tab-1", pdf)
            assertEquals("submitAIChatPageContext", awaitItem().subscriptionName)
            pending.complete(pdfResult("JVBERi0="))
            val event = awaitItem()
            assertEquals("submitAIChatNativePrompt", event.subscriptionName)
            assertTrue(event.params.has("pageContext"))
            assertEquals("JVBERi0=", event.params.getJSONObject("pageContext").getString("data"))
        }
    }

    @Test
    fun `removing PDF during submission sends prompt without document`() = runTest {
        whenever(duckChatInternal.isAutomaticContextAttachmentEnabled()).thenReturn(true)
        val pdf = """{"title":"document.pdf","url":"https://example.com/document.pdf","mimeType":"application/pdf","attachable":true}"""
        val pending = kotlinx.coroutines.CompletableDeferred<PdfPageContextResolver.Result?>()
        whenever(pdfPageContextResolver.resolve("tab-1", pdf, true, PageContextTrigger.USER_REQUEST)).doSuspendableAnswer { pending.await() }
        testee.subscriptionEventDataFlow.test {
            testee.onPageContextReceived("tab-1", pdf)
            awaitItem()
            testee.onPromptSent("Explain this document")
            testee.removePageContext()
            pending.complete(pdfResult("JVBERi0="))
            val event = awaitItem()
            assertEquals("submitAIChatNativePrompt", event.subscriptionName)
            assertFalse(event.params.has("pageContext"))
            assertEquals("Explain this document", event.params.getJSONObject("query").getString("prompt"))
        }
    }

    @Test
    fun `closing sheet during PDF submission discards old prompt`() = runTest {
        whenever(duckChatInternal.isAutomaticContextAttachmentEnabled()).thenReturn(true)
        val pdf = """{"title":"document.pdf","url":"https://example.com/document.pdf","mimeType":"application/pdf","attachable":true}"""
        val pending = kotlinx.coroutines.CompletableDeferred<PdfPageContextResolver.Result?>()
        whenever(pdfPageContextResolver.resolve("tab-1", pdf, true, PageContextTrigger.USER_REQUEST)).doSuspendableAnswer { pending.await() }
        testee.subscriptionEventDataFlow.test {
            testee.onPageContextReceived("tab-1", pdf)
            awaitItem()
            testee.onPromptSent("Explain this document")
            testee.onSheetClosed()
            pending.complete(pdfResult("JVBERi0="))
            expectNoEvents()
        }
    }

    @Test
    fun `request tokens are invalidated by removal and reset but permit a later explicit attach`() = runTest {
        val beforeRemoval = testee.capturePageContextRequest()
        testee.removePageContext()
        assertFalse(testee.isPageContextRequestCurrent(beforeRemoval))
        val afterRemoval = testee.capturePageContextRequest()
        assertTrue(testee.isPageContextRequestCurrent(afterRemoval))
        testee.onContextualFireConfirmed()
        assertFalse(testee.isPageContextRequestCurrent(afterRemoval))
    }

    @Test
    fun `removing PDF during automatic attachment prevents sending bytes`() = runTest {
        whenever(duckChatInternal.isAutomaticContextAttachmentEnabled()).thenReturn(true)
        val pdf = """{"title":"document.pdf","url":"https://example.com/document.pdf","mimeType":"application/pdf","attachable":true}"""
        val pending = kotlinx.coroutines.CompletableDeferred<PdfPageContextResolver.Result?>()
        whenever(pdfPageContextResolver.resolve("tab-1", pdf, true, PageContextTrigger.AUTO)).doSuspendableAnswer { pending.await() }
        testee.subscriptionEventDataFlow.test {
            testee.onPageContextReceived("tab-1", pdf)
            testee.removePageContext()
            pending.complete(pdfResult("JVBERi0="))
            expectNoEvents()
        }
    }

    @Test
    fun `reset during automatic PDF attachment prevents sending old document`() = runTest {
        whenever(duckChatInternal.isAutomaticContextAttachmentEnabled()).thenReturn(true)
        val pdf = """{"title":"document.pdf","url":"https://example.com/document.pdf","mimeType":"application/pdf","attachable":true}"""
        val pending = kotlinx.coroutines.CompletableDeferred<PdfPageContextResolver.Result?>()
        whenever(pdfPageContextResolver.resolve("tab-1", pdf, true, PageContextTrigger.AUTO)).doSuspendableAnswer { pending.await() }
        testee.subscriptionEventDataFlow.test {
            testee.onPageContextReceived("tab-1", pdf)
            testee.onContextualFireConfirmed()
            assertEquals("submitNewChatAction", awaitItem().subscriptionName)
            pending.complete(pdfResult("JVBERi0="))
            expectNoEvents()
        }
    }
}
