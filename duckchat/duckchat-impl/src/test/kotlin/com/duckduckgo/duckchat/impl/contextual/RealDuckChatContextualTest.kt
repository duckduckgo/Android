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

import android.view.View
import com.duckduckgo.app.browser.DuckDuckGoUrlDetector
import com.duckduckgo.app.tabs.BrowserNav
import com.duckduckgo.duckchat.impl.DuckChatInternal
import com.duckduckgo.duckchat.impl.models.AIChatAttachmentUsage
import com.duckduckgo.duckchat.impl.nativeinput.ChatStateStore
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelPageType
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixels
import com.duckduckgo.duckchat.impl.store.DuckChatContextualDataStore
import com.duckduckgo.duckchat.impl.ui.nativeinput.attachment.RealLimitsHandler
import com.duckduckgo.duckchat.impl.ui.nativeinput.textselection.RealTextSelectionRepository
import com.duckduckgo.navigation.api.GlobalActivityStarter
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever

class RealDuckChatContextualTest {

    private val duckChatInternal: DuckChatInternal = mock()
    private val browserNav: BrowserNav = mock()
    private val contextualDataStore: DuckChatContextualDataStore = mock()
    private val sessionTimeoutProvider: DuckChatContextualSessionTimeoutProvider = mock()
    private val timeProvider: DuckChatContextualTimeProvider = mock()
    private val duckChatPixels: DuckChatPixels = mock()
    private val duckDuckGoUrlDetector: DuckDuckGoUrlDetector = mock()
    private val contextualEntryPromptStore = RealContextualEntryPromptStore()
    private val globalActivityStarter: GlobalActivityStarter = mock()
    private val textSelectionRepository = RealTextSelectionRepository(lazy { duckChatPixels }, mock())
    private val pendingImages = RealContextualPendingImages()
    private val limitsHandler = RealLimitsHandler()
    private val anchor: View = mock()

    private val testee = RealDuckChatContextual(
        duckChatInternal,
        browserNav,
        RealContextualChatInProgress(contextualDataStore, sessionTimeoutProvider, timeProvider),
        duckChatPixels,
        duckDuckGoUrlDetector,
        contextualEntryPromptStore,
        globalActivityStarter,
        textSelectionRepository,
        pendingImages,
        limitsHandler,
    )

    @Before
    fun setup() {
        whenever(duckChatInternal.isDuckChatContextualModeEnabled()).thenReturn(true)
    }

    @Test
    fun whenContextualModeDisabledThenNothingIsShown() = runTest {
        whenever(duckChatInternal.isDuckChatContextualModeEnabled()).thenReturn(false)
        var askAboutPageCount = 0

        testee.launch("tabId", sourceUrl = null, anchor = anchor) { askAboutPageCount++ }

        assertEquals(0, askAboutPageCount)
        verifyNoInteractions(browserNav)
    }

    @Test
    fun whenAnchorNullThenAskAboutPageInvokedDirectly() = runTest {
        var askAboutPageCount = 0

        testee.launch("tabId", sourceUrl = null, anchor = null) { askAboutPageCount++ }

        assertEquals(1, askAboutPageCount)
        verifyNoInteractions(browserNav)
    }

    @Test
    fun whenNoPageAndChatsEntryDisabledThenChatSurfaceShownInsteadOfMenu() = runTest {
        whenever(duckChatInternal.isContextualMenuAllChatsEnabled()).thenReturn(false)
        var askAboutPageCount = 0

        testee.launch("tabId", sourceUrl = null, anchor = anchor) { askAboutPageCount++ }

        // A menu of just New Chat is worse than the caller's own fallback.
        assertEquals(1, askAboutPageCount)
    }

    @Test
    fun whenChatInProgressThenAskAboutPageInvokedWithoutShowingMenu() = runTest {
        whenever(contextualDataStore.getTabChatUrl("tabId")).thenReturn("https://duckduckgo.com/?chatId=123")
        whenever(contextualDataStore.getTabClosedTimestamp("tabId")).thenReturn(null)
        var askAboutPageCount = 0

        testee.launch("tabId", sourceUrl = null, anchor = anchor) { askAboutPageCount++ }

        assertEquals(1, askAboutPageCount)
    }

    @Test
    fun whenChatInProgressOnNewTabPageThenSkipReportedWithNtpPageType() = runTest {
        givenChatInProgress()

        testee.launch("tabId", sourceUrl = null, anchor = anchor) {}

        verify(duckChatPixels).reportContextualAddressBarMenuSkipped(DuckChatPixelPageType.NTP)
    }

    @Test
    fun whenChatInProgressOnSearchResultsThenSkipReportedWithSerpPageType() = runTest {
        givenChatInProgress()
        whenever(duckDuckGoUrlDetector.isDuckDuckGoQueryUrl(SERP_URL)).thenReturn(true)

        testee.launch("tabId", sourceUrl = SERP_URL, anchor = anchor) {}

        verify(duckChatPixels).reportContextualAddressBarMenuSkipped(DuckChatPixelPageType.SERP)
    }

    @Test
    fun whenChatInProgressOnWebsiteThenSkipReportedWithWebsitePageType() = runTest {
        givenChatInProgress()

        testee.launch("tabId", sourceUrl = "https://example.com", anchor = anchor) {}

        verify(duckChatPixels).reportContextualAddressBarMenuSkipped(DuckChatPixelPageType.WEBSITE)
    }

    @Test
    fun whenChatInProgressAndLaunchedFromTextSelectionThenSkipNotReported() = runTest {
        givenChatInProgress()
        var askAboutPageCount = 0

        testee.launch("tabId", sourceUrl = "https://example.com", anchor = anchor, textSelection = "selected") { askAboutPageCount++ }

        assertEquals(1, askAboutPageCount)
        verify(duckChatPixels, never()).reportContextualAddressBarMenuSkipped(any())
    }

    @Test
    fun whenImageWaitsAndChatInProgressThenChatOpensWithoutReportingASkip() = runTest {
        givenChatInProgress()
        pendingImages.put("tabId", "token")
        var askAboutPageCount = 0

        testee.launch("tabId", sourceUrl = "https://example.com", anchor = anchor) { askAboutPageCount++ }

        assertEquals(1, askAboutPageCount)
        verify(duckChatPixels, never()).reportContextualAddressBarMenuSkipped(any())
    }

    @Test
    fun whenImageWaitsAndNoChatInProgressThenEntryOpensInsteadOfTheMenu() = runTest {
        pendingImages.put("tabId", "token")
        var askAboutPageCount = 0

        testee.launch("tabId", sourceUrl = "https://example.com", anchor = anchor) { askAboutPageCount++ }

        // A mocked anchor has no fragment to host the entry dialog, so the entry falls back to opening the sheet.
        assertEquals(1, askAboutPageCount)
        verify(duckChatPixels, never()).reportContextualAddressBarMenuShown(any())
    }

    @Test
    fun whenImageStartsANewChatThenEntryOpensWithoutReopeningTheStoredChat() = runTest {
        givenChatInProgress()
        pendingImages.put("tabId", "token", startsNewChat = true)
        var askAboutPageCount = 0

        testee.launch("tabId", sourceUrl = "https://example.com", anchor = anchor) { askAboutPageCount++ }

        // A mocked anchor has no fragment to host the entry dialog, so the entry falls back to opening the sheet.
        assertEquals(1, askAboutPageCount)
        verify(contextualDataStore, never()).getTabChatUrl(any())
        verify(duckChatPixels, never()).reportContextualAddressBarMenuShown(any())
    }

    @Test
    fun whenImageWaitsForAnotherTabThenTheMenuPathIsTaken() = runTest {
        pendingImages.put("otherTabId", "token")
        var askAboutPageCount = 0

        testee.launch("tabId", sourceUrl = "https://example.com", anchor = anchor) { askAboutPageCount++ }

        assertEquals(0, askAboutPageCount)
    }

    @Test
    fun whenStoredChatSessionExpiredThenTreatedAsNoChatInProgress() = runTest {
        whenever(duckChatInternal.isContextualMenuAllChatsEnabled()).thenReturn(true)
        whenever(contextualDataStore.getTabChatUrl("tabId")).thenReturn("https://duckduckgo.com/?chatId=123")
        whenever(contextualDataStore.getTabClosedTimestamp("tabId")).thenReturn(0L)
        whenever(sessionTimeoutProvider.sessionTimeoutMillis()).thenReturn(1L)
        whenever(timeProvider.currentTimeMillis()).thenReturn(1_000L)
        var askAboutPageCount = 0

        testee.launch("tabId", sourceUrl = null, anchor = anchor) { askAboutPageCount++ }

        // Session expired: the menu path is taken instead of opening the chat directly.
        assertEquals(0, askAboutPageCount)
        verify(duckChatPixels, never()).reportContextualAddressBarMenuSkipped(any())
    }

    @Test
    fun whenSheetSessionExpiredThenOldChatAttachmentUsageNoLongerCounts() = runTest {
        whenever(duckChatInternal.isContextualMenuAllChatsEnabled()).thenReturn(false)
        whenever(contextualDataStore.getTabChatUrl("tabId")).thenReturn("https://duckduckgo.com/?chatId=123")
        whenever(contextualDataStore.getTabClosedTimestamp("tabId")).thenReturn(0L)
        whenever(sessionTimeoutProvider.sessionTimeoutMillis()).thenReturn(1_000L)
        whenever(timeProvider.currentTimeMillis()).thenReturn(5_000L)
        val used = AIChatAttachmentUsage(imagesUsed = 5)
        limitsHandler.setUsage("tabId", used)
        limitsHandler.setUsage(ChatStateStore.contextualKey("tabId"), used)

        testee.launch("tabId", sourceUrl = null, anchor = anchor) {}

        assertEquals(AIChatAttachmentUsage(), limitsHandler.usageFor(ChatStateStore.contextualKey("tabId")).value)
        assertEquals(used, limitsHandler.usageFor("tabId").value)
    }

    @Test
    fun whenChatInProgressThenItsAttachmentUsageKeepsCounting() = runTest {
        givenChatInProgress()
        val used = AIChatAttachmentUsage(imagesUsed = 5)
        limitsHandler.setUsage(ChatStateStore.contextualKey("tabId"), used)

        testee.launch("tabId", sourceUrl = null, anchor = anchor) {}

        assertEquals(used, limitsHandler.usageFor(ChatStateStore.contextualKey("tabId")).value)
    }

    private suspend fun givenChatInProgress() {
        whenever(contextualDataStore.getTabChatUrl("tabId")).thenReturn("https://duckduckgo.com/?chatId=123")
        whenever(contextualDataStore.getTabClosedTimestamp("tabId")).thenReturn(null)
    }

    private companion object {
        const val SERP_URL = "https://duckduckgo.com/?q=ducks"
    }
}
