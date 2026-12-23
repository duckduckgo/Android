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

package com.duckduckgo.duckchat.impl.ui.nativeinput.tabattachment

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.browsermode.api.BrowserModeDataProvider
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.duckchat.api.DuckChat
import com.duckduckgo.duckchat.api.nativeinput.NativeInputState
import com.duckduckgo.duckchat.api.nativeinput.NativeInputState.InputContext
import com.duckduckgo.duckchat.api.nativeinput.NativeInputState.ToggleSelection
import com.duckduckgo.duckchat.api.nativeinput.NativeInputStateProvider
import com.duckduckgo.duckchat.impl.clienttools.CachedTabPages
import com.duckduckgo.duckchat.impl.clienttools.FakeTabPageContextRepository
import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelSurface
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixels
import com.duckduckgo.duckchat.impl.pixel.TabAttachmentSource
import com.duckduckgo.duckchat.impl.pixel.TabPickerSource
import com.duckduckgo.duckchat.impl.ui.nativeinput.tabattachment.TabSuggestionsViewModel.ViewState
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.time.LocalDateTime

@RunWith(AndroidJUnit4::class)
class TabSuggestionsViewModelTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val regularTabs: TabRepository = mock()
    private val fireTabs: TabRepository = mock()
    private val tabRepositoryProvider = object : BrowserModeDataProvider<TabRepository> {
        override fun forMode(mode: BrowserMode): TabRepository = if (mode == BrowserMode.FIRE) fireTabs else regularTabs
    }
    private val pageContexts = FakeTabPageContextRepository()
    private val duckChat: DuckChat = mock {
        on { isDuckChatUrl(any()) } doAnswer { it.getArgument<Uri>(0).host == "duck.ai" }
    }
    private val feature = FakeFeatureToggleFactory.create(DuckChatFeature::class.java).apply {
        chatTabAttachments().setRawStoredState(Toggle.State(enable = true))
    }
    private val attachments = RealTabAttachmentRepository(feature)
    private val openTabs = mutableListOf<TabEntity>()
    private val inputState = MutableStateFlow(NativeInputState.zero().copy(toggleSelection = ToggleSelection.DUCK_AI))
    private val nativeInputStateProvider: NativeInputStateProvider = mock { on { state } doReturn inputState }
    private val duckChatPixels: DuckChatPixels = mock()

    private val testee = TabSuggestionsViewModel(
        tabRepositoryProvider = tabRepositoryProvider,
        browserMode = BrowserMode.REGULAR,
        tabAttachmentRepository = attachments,
        tabAttachmentResolver = TabAttachmentResolver(CachedTabPages(lazy { tabRepositoryProvider }, pageContexts, duckChat), mock()),
        duckChatFeature = feature,
        dispatchers = coroutineRule.testDispatcherProvider,
        duckChatPixels = duckChatPixels,
        nativeInputStateProvider = nativeInputStateProvider,
    )

    @Test
    fun whenMentionIsTypedThenOpenTabsAreOfferedMostRecentFirst() = runTest {
        givenTab("old", "Old page", accessedMinutesAgo = 30)
        givenTab("new", "New page", accessedMinutesAgo = 1)

        val state = stateFor("ask @")

        assertEquals(TagQuery(atIndex = 4, query = ""), state.tag)
        assertEquals(listOf("new", "old"), state.ids())
        assertTrue(state.suggestions.all { it.enabled })
    }

    @Test
    fun whenTheInputSitsOnAnOfferedTabThenThatTabLeads() = runTest {
        givenTab(INPUT, "This page", accessedMinutesAgo = 30)
        givenTab("new", "New page", accessedMinutesAgo = 1)

        assertEquals(listOf(INPUT, "new"), stateFor("@").ids())
    }

    @Test
    fun whenMentionHasAQueryThenOnlyMatchingTabsAreOffered() = runTest {
        givenTab("ducks", "Duck facts", accessedMinutesAgo = 1)
        givenTab("news", "Daily news", accessedMinutesAgo = 2)

        assertEquals(listOf("ducks"), stateFor("@duck").ids())
    }

    @Test
    fun whenTheInputSitsOnADuckAiChatThenTheChatIsNotOffered() = runTest {
        givenTab(INPUT, "Duck.ai", accessedMinutesAgo = 1, url = "https://duck.ai/chat")
        givenTab("page", "Page", accessedMinutesAgo = 2)

        assertEquals(listOf("page"), stateFor("@").ids())
    }

    @Test
    fun whenATabHasNoUsablePageThenItIsNotOffered() = runTest {
        givenTab("page", "Page", accessedMinutesAgo = 1)
        givenTab("unloaded", "Unloaded", accessedMinutesAgo = 2, cached = false)

        assertEquals(listOf("page"), stateFor("@").ids())
    }

    @Test
    fun whenTheMostRecentTabsHaveNoUsablePageThenOlderOnesFillTheFiveRows() = runTest {
        (1..8).forEach { givenTab("unloaded$it", "Unloaded $it", accessedMinutesAgo = it, cached = false) }
        (1..7).forEach { givenTab("page$it", "Page $it", accessedMinutesAgo = 10 + it) }

        assertEquals(listOf("page1", "page2", "page3", "page4", "page5"), stateFor("@").ids())
    }

    @Test
    fun whenMentionHasAQueryThenTheTabsOwnTitleIsMatchedAndTheSavedPageIsShown() = runTest {
        givenTab("news", "Duck news", accessedMinutesAgo = 1)
        pageContexts.storePageContext("news", "https://example.com/news", pageContext("https://example.com/news", "Saved title").toString())

        val suggestion = stateFor("@duck").suggestions.single()

        assertEquals("Saved title", suggestion.tab.title)
    }

    @Test
    fun whenATabIsOpenInAnotherBrowserModeThenItIsNotOffered() = runTest {
        givenTab("page", "Page", accessedMinutesAgo = 1)
        whenever(fireTabs.getTabs()).thenReturn(listOf(TabEntity(tabId = "fire", url = "https://example.com/fire", title = "Fire")))
        pageContexts.storePageContext("fire", "https://example.com/fire", pageContext("https://example.com/fire", "Fire").toString())

        assertEquals(listOf("page"), stateFor("@").ids())
    }

    @Test
    fun whenATabIsAttachedThenItIsNoLongerOffered() = runTest {
        givenTab("a", "Page A", accessedMinutesAgo = 1)
        givenTab("b", "Page B", accessedMinutesAgo = 2)
        assertEquals(listOf("a", "b"), stateFor("@").ids())

        attachments.add(INPUT, TabAttachment(tabId = "a", title = "Page A", url = "https://example.com/a"))

        assertEquals(listOf("b"), testee.viewState.first { it.suggestions.size == 1 }.ids())
    }

    @Test
    fun whenTheLimitIsReachedThenTheRemainingTabsAreDisabled() = runTest {
        (1..4).forEach { givenTab("tab$it", "Page $it", accessedMinutesAgo = it) }
        (1..3).forEach { attachments.add(INPUT, TabAttachment(tabId = "tab$it", title = "Page $it", url = "https://example.com/tab$it")) }

        val state = stateFor("@")

        assertEquals(listOf("tab4"), state.ids())
        assertTrue(state.suggestions.none { it.enabled })
    }

    @Test
    fun whenTabAttachmentsAreDisabledThenNothingIsOffered() = runTest {
        feature.chatTabAttachments().setRawStoredState(Toggle.State(enable = false))
        givenTab("page", "Page", accessedMinutesAgo = 1)

        assertTrue(stateFor("@").suggestions.isEmpty())
    }

    @Test
    fun whenTheMentionEndsThenNothingIsOffered() = runTest {
        givenTab("page", "Page", accessedMinutesAgo = 1)
        assertEquals(listOf("page"), stateFor("@").ids())

        testee.onInputChanged(INPUT, "@ ", selectionStart = 2, selectionEnd = 2)

        assertEquals(ViewState(), testee.viewState.first { it.tag == null })
    }

    @Test
    fun whenTheInputLosesFocusThenNothingIsOffered() = runTest {
        givenTab("page", "Page", accessedMinutesAgo = 1)
        assertEquals(listOf("page"), stateFor("@").ids())

        testee.onInputChanged(INPUT, "@", selectionStart = -1, selectionEnd = -1)

        assertEquals(ViewState(), testee.viewState.first { it.tag == null })
    }

    @Test
    fun whenTheSearchToggleIsSelectedThenNothingIsOfferedUntilDuckAiIsSelectedAgain() = runTest {
        givenTab("page", "Page", accessedMinutesAgo = 1)
        assertEquals(listOf("page"), stateFor("@").ids())

        inputState.value = inputState.value.copy(toggleSelection = ToggleSelection.SEARCH)
        assertEquals(ViewState(), testee.viewState.first { it.tag == null })

        inputState.value = inputState.value.copy(toggleSelection = ToggleSelection.DUCK_AI)
        assertEquals(listOf("page"), testee.viewState.first { it.tag != null }.ids())
    }

    @Test
    fun whenTheChatStartsStreamingThenNothingIsOffered() = runTest {
        givenTab("page", "Page", accessedMinutesAgo = 1)
        assertEquals(listOf("page"), stateFor("@").ids())

        inputState.value = inputState.value.copy(isChatStreaming = true)

        assertEquals(ViewState(), testee.viewState.first { it.tag == null })
    }

    @Test
    fun whenASuggestionIsPickedThenItsTabIsAttachedAsAMentionAndTheMentionIsHandedBack() = runTest {
        givenTab("ducks", "Duck facts", accessedMinutesAgo = 1)
        val picked = stateFor("ask @du").suggestions.single().tab
        val attached = mutableListOf<Pair<TabAttachment, TabAttachmentSource>>()

        val mention = testee.onSuggestionPicked(picked) { tab, source -> attached.add(tab to source) }

        assertEquals(listOf(picked to TabAttachmentSource.MENTION), attached)
        assertEquals(TagQuery(atIndex = 4, query = "du"), mention)
    }

    @Test
    fun whenThePickedTabIsRefusedThenNoMentionIsHandedBack() = runTest {
        givenTab("ducks", "Duck facts", accessedMinutesAgo = 1)
        val picked = stateFor("@du").suggestions.single().tab

        assertNull(testee.onSuggestionPicked(picked) { _, _ -> false })
    }

    @Test
    fun whenTheTextMovedOnAfterTheRowsWereShownThenThePickCoversTheMentionAsTyped() = runTest {
        givenTab("ducks", "Duck facts", accessedMinutesAgo = 1)
        val picked = stateFor("@du").suggestions.single().tab
        testee.onInputChanged(INPUT, "@duck", selectionStart = 5, selectionEnd = 5)

        assertEquals(TagQuery(atIndex = 0, query = "duck"), testee.onSuggestionPicked(picked) { _, _ -> true })
    }

    @Test
    fun whenTheCaretLeftTheMentionThenAPickAttachesNothing() = runTest {
        givenTab("ducks", "Duck facts", accessedMinutesAgo = 1)
        val picked = stateFor("@du").suggestions.single().tab
        testee.onInputChanged(INPUT, "@du", selectionStart = -1, selectionEnd = -1)
        val attached = mutableListOf<TabAttachment>()

        assertNull(testee.onSuggestionPicked(picked) { tab, _ -> attached.add(tab) })
        assertTrue(attached.isEmpty())
    }

    @Test
    fun whenTheListOpensForAMentionThenShownFiresOnceHoweverManyCharactersFollow() = runTest {
        givenTab("ducks", "Duck facts", accessedMinutesAgo = 1)

        testee.viewState.test {
            type("@")
            type("@d")
            type("@du")
            cancelAndIgnoreRemainingEvents()
        }

        verify(duckChatPixels, times(1)).fireTabPickerShown(TabPickerSource.MENTION, DuckChatPixelSurface.ADDRESS_BAR)
        verify(duckChatPixels, never()).fireTabPickerCanceled(any(), any())
    }

    @Test
    fun whenAMentionMatchesNoTabThenNeitherPixelFires() = runTest {
        givenTab("ducks", "Duck facts", accessedMinutesAgo = 1)

        testee.viewState.test {
            type("@zebra")
            type("@zebra ")
            cancelAndIgnoreRemainingEvents()
        }

        verify(duckChatPixels, never()).fireTabPickerShown(any(), any())
        verify(duckChatPixels, never()).fireTabPickerCanceled(any(), any())
    }

    @Test
    fun whenTheOpenListClosesWithoutAPickThenCancelledFiresOnce() = runTest {
        givenTab("ducks", "Duck facts", accessedMinutesAgo = 1)

        testee.viewState.test {
            type("@du")
            type("@du and more text that matches no tab")
            type("something else")
            cancelAndIgnoreRemainingEvents()
        }

        verify(duckChatPixels, times(1)).fireTabPickerCanceled(TabPickerSource.MENTION, DuckChatPixelSurface.ADDRESS_BAR)
    }

    @Test
    fun whenTheListOpensAgainAfterItClosedThenShownFiresAgain() = runTest {
        givenTab("ducks", "Duck facts", accessedMinutesAgo = 1)

        testee.viewState.test {
            type("@du")
            type("")
            type("@")
            cancelAndIgnoreRemainingEvents()
        }

        verify(duckChatPixels, times(2)).fireTabPickerShown(TabPickerSource.MENTION, DuckChatPixelSurface.ADDRESS_BAR)
        verify(duckChatPixels, times(1)).fireTabPickerCanceled(TabPickerSource.MENTION, DuckChatPixelSurface.ADDRESS_BAR)
    }

    @Test
    fun whenATabIsPickedThenTheListClosingIsNotACancel() = runTest {
        givenTab("ducks", "Duck facts", accessedMinutesAgo = 1)
        givenTab("news", "Daily news", accessedMinutesAgo = 2)

        testee.viewState.test {
            val picked = type("@").suggestions.first().tab
            testee.onSuggestionPicked(picked) { tab, _ -> attachments.add(INPUT, tab) }
            type("")
            cancelAndIgnoreRemainingEvents()
        }

        verify(duckChatPixels, times(1)).fireTabPickerShown(any(), any())
        verify(duckChatPixels, never()).fireTabPickerCanceled(any(), any())
    }

    @Test
    fun whenTheOnlyTabOnOfferIsPickedThenTheListEmptyingIsNotACancel() = runTest {
        givenTab("ducks", "Duck facts", accessedMinutesAgo = 1)

        testee.viewState.test {
            val picked = type("@").suggestions.single().tab
            testee.onSuggestionPicked(picked) { tab, _ -> attachments.add(INPUT, tab) }
            type("")
            cancelAndIgnoreRemainingEvents()
        }

        verify(duckChatPixels, never()).fireTabPickerCanceled(any(), any())
    }

    @Test
    fun whenThePickedTabIsRefusedThenClosingTheListIsStillACancel() = runTest {
        givenTab("ducks", "Duck facts", accessedMinutesAgo = 1)

        testee.viewState.test {
            val picked = type("@").suggestions.single().tab
            testee.onSuggestionPicked(picked) { _, _ -> false }
            type("")
            cancelAndIgnoreRemainingEvents()
        }

        verify(duckChatPixels, times(1)).fireTabPickerCanceled(TabPickerSource.MENTION, DuckChatPixelSurface.ADDRESS_BAR)
    }

    @Test
    fun whenTheInputSitsOnADuckAiChatThenThePixelsCarryThatSurface() = runTest {
        inputState.value = inputState.value.copy(inputContext = InputContext.DUCK_AI)
        givenTab("ducks", "Duck facts", accessedMinutesAgo = 1)

        testee.viewState.test {
            type("@")
            type("")
            cancelAndIgnoreRemainingEvents()
        }

        verify(duckChatPixels).fireTabPickerShown(TabPickerSource.MENTION, DuckChatPixelSurface.DUCK_AI)
        verify(duckChatPixels).fireTabPickerCanceled(TabPickerSource.MENTION, DuckChatPixelSurface.DUCK_AI)
    }

    /** Types [text] with the caret at its end and waits for the state that answers it, as the view that stays subscribed sees it. */
    private suspend fun type(text: String): ViewState {
        testee.onInputChanged(INPUT, text, selectionStart = text.length, selectionEnd = text.length)
        val tag = TagDetector.detect(text, text.length)
        return testee.viewState.first { it.tag == tag }
    }

    private suspend fun stateFor(text: String): ViewState {
        testee.onInputChanged(INPUT, text, selectionStart = text.length, selectionEnd = text.length)
        return testee.viewState.first { it.tag != null }
    }

    private fun ViewState.ids() = suggestions.map { it.tab.tabId }

    private suspend fun givenTab(
        tabId: String,
        title: String,
        accessedMinutesAgo: Int,
        url: String = "https://example.com/$tabId",
        cached: Boolean = true,
    ) {
        val tab = TabEntity(tabId = tabId, url = url, title = title, lastAccessTime = NOW.minusMinutes(accessedMinutesAgo.toLong()))
        openTabs += tab
        whenever(regularTabs.getTabs()).thenReturn(openTabs.toList())
        whenever(regularTabs.getTab(tabId)).thenReturn(tab)
        if (cached) pageContexts.storePageContext(tabId, url, pageContext(url, title).toString())
    }

    private fun pageContext(
        url: String,
        title: String,
    ) = JSONObject()
        .put("title", title)
        .put("url", url)
        .put("content", "content")
        .put("attachable", true)

    private companion object {
        const val INPUT = "input-tab"
        val NOW: LocalDateTime = LocalDateTime.of(2026, 1, 1, 12, 0)
    }
}
