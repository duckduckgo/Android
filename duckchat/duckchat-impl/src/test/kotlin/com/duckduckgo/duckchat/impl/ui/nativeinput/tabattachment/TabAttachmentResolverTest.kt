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

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.browsermode.api.BrowserModeDataProvider
import com.duckduckgo.duckchat.api.DuckChat
import com.duckduckgo.duckchat.impl.clienttools.CachedTabPages
import com.duckduckgo.duckchat.impl.clienttools.FakeTabPageContextRepository
import com.duckduckgo.duckchat.impl.helper.DuckChatJSHelper
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import java.time.LocalDateTime

@RunWith(AndroidJUnit4::class)
class TabAttachmentResolverTest {

    private val regularTabs: TabRepository = mock()
    private val fireTabs: TabRepository = mock()
    private val tabRepositoryProvider = object : BrowserModeDataProvider<TabRepository> {
        override fun forMode(mode: BrowserMode): TabRepository = if (mode == BrowserMode.FIRE) fireTabs else regularTabs
    }
    private val pageContexts = FakeTabPageContextRepository()
    private val duckChat: DuckChat = mock()

    // Stands in for the favicon the helper reads from disk, in the shape it puts it.
    private val duckChatJSHelper: DuckChatJSHelper = mock {
        onBlocking { enrichPageContextIfPossible(any(), any()) } doAnswer {
            JSONObject(it.getArgument<String>(1)).put("favicon", icons("data:image/png;base64,${it.getArgument<String>(0)}")).toString()
        }
    }

    private val testee = TabAttachmentResolver(CachedTabPages(lazy { tabRepositoryProvider }, pageContexts, duckChat), duckChatJSHelper)

    @Test
    fun whenTabsHaveUsablePagesThenEachPageIsReturnedWithItsTabIdAndFavicon() = runTest {
        givenTab("a", "https://example.com/a")
        givenTab("b", "https://example.com/b")
        givenPageContext("a", "https://example.com/a", pageContext("https://example.com/a", title = "Page A", content = "content a"))
        givenPageContext("b", "https://example.com/b", pageContext("https://example.com/b", title = "Page B", content = "content b"))

        val pages = testee.resolve(listOf(attachment("b"), attachment("a")), BrowserMode.REGULAR)

        assertEquals(
            listOf(
                """{"title":"Page B","favicon":[{"href":"data:image\/png;base64,b","rel":"icon"}],""" +
                    """"url":"https:\/\/example.com\/b","content":"content b",""" +
                    """"attachable":true,"mimeType":"text\/html","tabId":"b"}""",
                """{"title":"Page A","favicon":[{"href":"data:image\/png;base64,a","rel":"icon"}],""" +
                    """"url":"https:\/\/example.com\/a","content":"content a",""" +
                    """"attachable":true,"mimeType":"text\/html","tabId":"a"}""",
            ),
            pages.map { it.toString() },
        )
    }

    @Test
    fun whenPageCarriesFieldsIosDoesNotSendThenTheyAreLeftOut() = runTest {
        givenTab("a", "https://example.com/a")
        givenPageContext(
            "a",
            "https://example.com/a",
            pageContext("https://example.com/a")
                .put("truncated", true)
                .put("fullContentLength", 42)
                .put("mimeType", "application/pdf")
                .put("timestamp", 1234L)
                .put("metaDescription", "description")
                .put("headings", JSONArray().put("heading"))
                .put("links", JSONArray().put("https://example.com/link")),
        )

        val page = testee.resolve(listOf(attachment("a")), BrowserMode.REGULAR).single()

        assertEquals(
            listOf("title", "favicon", "url", "content", "truncated", "fullContentLength", "attachable", "mimeType", "tabId"),
            page.keys().asSequence().toList(),
        )
        assertEquals("application/pdf", page.getString("mimeType"))
    }

    @Test
    fun whenPageAddressCarriesUserInfoQueryOrFragmentThenTheyAreLeftOutOfTheUrl() = runTest {
        val address = "https://user:secret@example.com/a?token=1"
        givenTab("a", address)
        givenPageContext("a", address, pageContext("$address#section"))

        assertEquals("https://example.com/a", testee.resolve(listOf(attachment("a")), BrowserMode.REGULAR).single().getString("url"))
    }

    @Test
    fun whenNoFaviconIsOnDiskThenThePagesOwnIconsAreLeftOut() = runTest {
        whenever(duckChatJSHelper.enrichPageContextIfPossible(any(), any())).thenAnswer { it.getArgument<String>(1) }
        givenTab("a", "https://example.com/a")
        val pageIcons = icons("https://example.com/icon.png?session=1").put(JSONObject().put("href", "data:image/png;base64,page"))
        givenPageContext("a", "https://example.com/a", pageContext("https://example.com/a").put("favicon", pageIcons))

        assertEquals(0, testee.resolve(listOf(attachment("a")), BrowserMode.REGULAR).single().getJSONArray("favicon").length())
    }

    @Test
    fun whenTabNavigatedAfterItWasAttachedThenItsCurrentPageIsReturned() = runTest {
        givenTab("a", "https://example.com/new")
        givenPageContext("a", "https://example.com/new", pageContext("https://example.com/new", title = "New page"))

        val pages = testee.resolve(listOf(TabAttachment("a", "Old page", "https://example.com/old")), BrowserMode.REGULAR)

        assertEquals("New page", pages.single().getString("title"))
        assertEquals("https://example.com/new", pages.single().getString("url"))
    }

    @Test
    fun whenTabIsGoneThenItIsLeftOut() = runTest {
        givenTab("a", "https://example.com/a")
        givenPageContext("a", "https://example.com/a", pageContext("https://example.com/a"))
        givenPageContext("closed", "https://example.com/closed", pageContext("https://example.com/closed"))

        assertEquals(listOf("a"), resolvedTabIds("closed", "a"))
    }

    @Test
    fun whenTabWasClosedAndAwaitsUndoThenItIsLeftOut() = runTest {
        givenTab("a", "https://example.com/a")
        whenever(regularTabs.getTab("closed"))
            .thenReturn(TabEntity(tabId = "closed", url = "https://example.com/closed", position = 1, deletable = true))
        givenPageContext("a", "https://example.com/a", pageContext("https://example.com/a"))
        givenPageContext("closed", "https://example.com/closed", pageContext("https://example.com/closed"))

        assertEquals(listOf("a"), resolvedTabIds("closed", "a"))
        assertEquals(listOf("a"), testee.attachable(listOf("closed", "a"), BrowserMode.REGULAR).map { it.tabId })
    }

    @Test
    fun whenListingAttachableTabsThenOpenTabsWithUsablePagesComeMostRecentlyUsedFirst() = runTest {
        val start = LocalDateTime.of(2026, 1, 1, 0, 0)
        whenever(regularTabs.getTabs()).thenReturn(
            listOf(
                TabEntity(tabId = "old", url = "https://example.com/old", position = 0, lastAccessTime = start),
                TabEntity(tabId = "recent", url = "https://example.com/recent", position = 1, lastAccessTime = start.plusHours(2)),
                TabEntity(tabId = "no-page", url = "https://example.com/no-page", position = 2, lastAccessTime = start.plusHours(3)),
                TabEntity(tabId = "closed", url = "https://example.com/closed", position = 3, lastAccessTime = start.plusHours(4), deletable = true),
            ),
        )
        listOf("old", "recent", "no-page").forEach { givenTab(it, "https://example.com/$it") }
        listOf("old", "recent", "closed").forEach { givenPageContext(it, "https://example.com/$it", pageContext("https://example.com/$it")) }

        assertEquals(listOf("recent", "old"), testee.attachableTabs(BrowserMode.REGULAR).map { it.tabId })
    }

    @Test
    fun whenCachedPageIsForAnotherAddressThenTabIsLeftOut() = runTest {
        givenTab("a", "https://example.com/new")
        givenPageContext("a", "https://example.com/old", pageContext("https://example.com/old"))

        assertTrue(resolvedTabIds("a").isEmpty())
    }

    @Test
    fun whenCachedPageIsForAnotherQueryThenTabIsLeftOut() = runTest {
        givenTab("a", "https://example.com/search?q=new")
        givenPageContext("a", "https://example.com/search?q=old", pageContext("https://example.com/search?q=old"))

        assertTrue(resolvedTabIds("a").isEmpty())
    }

    @Test
    fun whenCachedPageIsForAnotherFragmentThenTabIsReturned() = runTest {
        givenTab("a", "https://example.com/a?q=1#section")
        givenPageContext("a", "https://example.com/a?q=1", pageContext("https://example.com/a?q=1"))

        assertEquals(listOf("a"), resolvedTabIds("a"))
    }

    @Test
    fun whenPageIsNotAttachableThenTabIsLeftOut() = runTest {
        givenTab("a", "https://example.com/a")
        givenPageContext("a", "https://example.com/a", pageContext("https://example.com/a", attachable = false))

        assertTrue(resolvedTabIds("a").isEmpty())
    }

    @Test
    fun whenCachedPageIsNotValidJsonThenTabIsLeftOut() = runTest {
        givenTab("a", "https://example.com/a")
        pageContexts.storePageContext("a", "https://example.com/a", "not-json")

        assertTrue(resolvedTabIds("a").isEmpty())
    }

    @Test
    fun whenNoPageIsCachedThenTabIsLeftOut() = runTest {
        givenTab("a", "https://example.com/a")

        assertTrue(resolvedTabIds("a").isEmpty())
    }

    @Test
    fun whenTabIsNotAWebPageThenItIsLeftOut() = runTest {
        givenTab("new-tab", null)
        givenTab("chat", "https://duck.ai/")
        whenever(duckChat.isDuckChatUrl(any())).thenReturn(true)
        givenPageContext("chat", "https://duck.ai/", pageContext("https://duck.ai/"))

        assertTrue(resolvedTabIds("new-tab", "chat").isEmpty())
    }

    @Test
    fun whenTabBelongsToTheOtherBrowserModeThenItIsLeftOut() = runTest {
        whenever(fireTabs.getTab("fire")).thenReturn(TabEntity(tabId = "fire", url = "https://example.com/fire", position = 0))
        givenPageContext("fire", "https://example.com/fire", pageContext("https://example.com/fire"))

        assertTrue(testee.resolve(listOf(attachment("fire")), BrowserMode.REGULAR).isEmpty())
        assertEquals(listOf("fire"), testee.resolve(listOf(attachment("fire")), BrowserMode.FIRE).map { it.getString("tabId") })
    }

    @Test
    fun whenAskedWhichTabsAreAttachableThenOnlyThoseWithUsablePagesAreReturnedForTheirChips() = runTest {
        givenTab("a", "https://example.com/a?query=1")
        givenTab("untitled", "https://example.com/untitled")
        givenTab("stale", "https://example.com/new")
        givenPageContext("a", "https://example.com/a?query=1", pageContext("https://example.com/a?query=1", title = "Page A"))
        givenPageContext("untitled", "https://example.com/untitled", pageContext("https://example.com/untitled", title = ""))
        givenPageContext("stale", "https://example.com/old", pageContext("https://example.com/old"))

        val attachable = testee.attachable(listOf("a", "stale", "missing", "untitled"), BrowserMode.REGULAR)

        assertEquals(
            listOf(
                TabAttachment("a", "Page A", "https://example.com/a?query=1"),
                TabAttachment("untitled", "https://example.com/untitled", "https://example.com/untitled"),
            ),
            attachable,
        )
    }

    @Test
    fun whenEnoughAttachableTabsAreFoundThenThePagesOfTheRestAreNotRead() = runTest {
        val tabIds = (1..1000).map { "tab$it" }
        tabIds.take(20).forEach { givenTab(it, "https://example.com/$it") }
        tabIds.take(20).forEach { givenPageContext(it, "https://example.com/$it", pageContext("https://example.com/$it")) }

        val attachable = testee.firstAttachable(tabIds, count = 3, BrowserMode.REGULAR)

        assertEquals(listOf("tab1", "tab2", "tab3"), attachable.map { it.tabId })
        assertTrue(pageContexts.lookedUpTabIds.size < 20)
    }

    @Test
    fun whenTheFirstTabsHaveNoUsablePageThenLaterOnesFillTheCount() = runTest {
        val tabIds = (1..30).map { "tab$it" }
        tabIds.forEach { givenTab(it, "https://example.com/$it") }
        listOf("tab25", "tab27", "tab29", "tab30").forEach { givenPageContext(it, "https://example.com/$it", pageContext("https://example.com/$it")) }

        val attachable = testee.firstAttachable(tabIds, count = 3, BrowserMode.REGULAR)

        assertEquals(listOf("tab25", "tab27", "tab29"), attachable.map { it.tabId })
    }

    private suspend fun resolvedTabIds(vararg tabIds: String): List<String> =
        testee.resolve(tabIds.map { attachment(it) }, BrowserMode.REGULAR).map { it.getString("tabId") }

    private suspend fun givenTab(
        tabId: String,
        url: String?,
    ) {
        whenever(regularTabs.getTab(tabId)).thenReturn(TabEntity(tabId = tabId, url = url, title = "Tab title", position = 0))
    }

    private suspend fun givenPageContext(
        tabId: String,
        url: String,
        json: JSONObject,
    ) {
        pageContexts.storePageContext(tabId, url, json.toString())
    }

    private fun pageContext(
        url: String,
        title: String = "Title",
        content: String = "content",
        attachable: Boolean = true,
    ) = JSONObject()
        .put("title", title)
        .put("url", url)
        .put("content", content)
        .put("attachable", attachable)

    private fun attachment(tabId: String) = TabAttachment(tabId = tabId, title = "Title", url = "https://example.com/$tabId")

    private fun icons(href: String) = JSONArray().put(JSONObject().put("href", href).put("rel", "icon"))
}
