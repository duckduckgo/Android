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

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TabSuggestionsTest {

    private val news = TabAttachment(tabId = "news", title = "Daily News", url = "https://news.example.com")
    private val recipes = TabAttachment(tabId = "recipes", title = "Recipes", url = "https://cooking.example.com/duck")
    private val duck = TabAttachment(tabId = "duck", title = "Duck facts", url = "https://birds.example.com")
    private val maps = TabAttachment(tabId = "maps", title = "Maps", url = "https://maps.example.com")

    @Test
    fun `when query is empty then keeps the order given`() {
        val result = suggest(candidates = listOf(news, recipes, duck))

        assertEquals(listOf("news", "recipes", "duck"), result.ids())
    }

    @Test
    fun `when query is empty then the current tab leads`() {
        val result = suggest(candidates = listOf(news, recipes, duck), currentTabId = "duck")

        assertEquals(listOf("duck", "news", "recipes"), result.ids())
    }

    @Test
    fun `when a tab is attached then it is left out`() {
        val result = suggest(candidates = listOf(news, recipes, duck), attachedTabIds = setOf("recipes"))

        assertEquals(listOf("news", "duck"), result.ids())
    }

    @Test
    fun `when query matches then title matches come before url matches`() {
        val result = suggest(candidates = listOf(news, recipes, duck, maps), query = "duck")

        assertEquals(listOf("duck", "recipes"), result.ids())
    }

    @Test
    fun `when query differs in case then it still matches`() {
        val result = suggest(candidates = listOf(news, maps), query = "NEWS")

        assertEquals(listOf("news"), result.ids())
    }

    @Test
    fun `when several tabs match the same way then they keep the order given`() {
        val result = suggest(candidates = listOf(maps, news, duck), query = "example")

        assertEquals(listOf("maps", "news", "duck"), result.ids())
    }

    @Test
    fun `when the current tab matches by url then it leads the title matches`() {
        val result = suggest(candidates = listOf(news, recipes, duck), currentTabId = "recipes", query = "duck")

        assertEquals(listOf("recipes", "duck"), result.ids())
    }

    @Test
    fun `when the current tab does not match then it is left out`() {
        val result = suggest(candidates = listOf(news, recipes, duck), currentTabId = "news", query = "duck")

        assertEquals(listOf("duck", "recipes"), result.ids())
    }

    @Test
    fun `when nothing matches then returns no rows`() {
        val result = suggest(candidates = listOf(news, maps), query = "zebra")

        assertTrue(result.isEmpty())
    }

    @Test
    fun `when there are more tabs than rows then keeps the first five`() {
        val tabs = (1..8).map { TabAttachment(tabId = "tab$it", title = "Tab $it", url = "https://example.com/$it") }

        val result = suggest(candidates = tabs)

        assertEquals(listOf("tab1", "tab2", "tab3", "tab4", "tab5"), result.ids())
    }

    @Test
    fun `when the current tab is past the fifth row then it still leads`() {
        val tabs = (1..8).map { TabAttachment(tabId = "tab$it", title = "Tab $it", url = "https://example.com/$it") }

        val result = suggest(candidates = tabs, currentTabId = "tab7")

        assertEquals(listOf("tab7", "tab1", "tab2", "tab3", "tab4"), result.ids())
    }

    @Test
    fun `when fewer tabs are attached than the limit then rows are enabled`() {
        val result = suggest(candidates = listOf(news, recipes, duck), attachedTabIds = setOf("recipes"), limit = 2)

        assertTrue(result.all { it.enabled })
    }

    @Test
    fun `when the limit is reached then rows are listed but disabled`() {
        val result = suggest(candidates = listOf(news, recipes, duck), attachedTabIds = setOf("recipes", "maps"), limit = 2)

        assertEquals(listOf("news", "duck"), result.ids())
        assertTrue(result.none { it.enabled })
    }

    private fun suggest(
        candidates: List<TabAttachment>,
        currentTabId: String? = null,
        attachedTabIds: Set<String> = emptySet(),
        query: String = "",
        limit: Int = 3,
    ) = tabSuggestions(candidates, currentTabId, attachedTabIds, query, limit)

    private fun List<TabSuggestion>.ids() = map { it.tab.tabId }
}
