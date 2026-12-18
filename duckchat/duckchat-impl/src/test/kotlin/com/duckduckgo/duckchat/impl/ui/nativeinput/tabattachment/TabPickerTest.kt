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
import org.junit.Test

class TabPickerTest {

    private val news = TabAttachment(tabId = "news", title = "Daily News", url = "https://news.example.com/today")
    private val ducks = TabAttachment(tabId = "ducks", title = "All about ducks", url = "https://birds.example.com/ducks")
    private val recipes = TabAttachment(tabId = "recipes", title = "Recipes", url = "https://food.example.com/news-letter")
    private val candidates = listOf(news, ducks, recipes)

    @Test
    fun whenQueryIsEmptyThenAllCandidatesAreListedInTheOrderGiven() {
        assertEquals(candidates, filterTabPickerCandidates(candidates, query = "", currentTabId = "recipes"))
    }

    @Test
    fun whenQueryMatchesThenTitleAndUrlMatchesComeBeforeUrlOnlyMatches() {
        val titleOnly = TabAttachment(tabId = "title-only", title = "News digest", url = "https://example.com/digest")

        assertEquals(
            listOf(news, titleOnly, recipes),
            filterTabPickerCandidates(listOf(recipes, titleOnly, news, ducks), query = "NEWS", currentTabId = null),
        )
    }

    @Test
    fun whenCurrentTabMatchesThenItLeads() {
        assertEquals(listOf(recipes, news), filterTabPickerCandidates(candidates, query = "news", currentTabId = "recipes"))
    }

    @Test
    fun whenNothingMatchesThenNoCandidatesAreListed() {
        assertEquals(emptyList<TabAttachment>(), filterTabPickerCandidates(candidates, query = "weather", currentTabId = null))
    }
}
