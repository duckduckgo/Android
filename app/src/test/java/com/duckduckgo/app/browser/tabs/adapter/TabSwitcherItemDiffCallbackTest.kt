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

package com.duckduckgo.app.browser.tabs.adapter

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.app.tabs.ui.TabSwitcherItem.InactiveTabsBanner
import com.duckduckgo.app.tabs.ui.TabSwitcherItem.Tab.DuckAiTab
import com.duckduckgo.app.tabs.ui.TabSwitcherItem.Tab.NormalTab
import com.duckduckgo.browser.ui.tabs.card.TabCardDiffKeys.DIFF_KEY_TITLE
import com.duckduckgo.browser.ui.tabs.card.TabCardDiffKeys.DIFF_KEY_URL
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TabSwitcherItemDiffCallbackTest {

    private val callback = TabSwitcherItemDiffCallback(isDragging = { false })

    @Test
    fun `when title transitions from non-null to null then payload contains DIFF_KEY_TITLE with null value`() {
        // Reproduces the bug precondition: pageChanged() persists (newUrl, null) before titleReceived()
        // fires, so the differ sees a tab whose title goes from "Some Title" to null.
        val oldTab = NormalTab(
            entity = TabEntity(tabId = "1", url = "https://huel.com/help", title = "How can we help? | Huel ES", position = 0),
            isActive = false,
        )
        val newTab = NormalTab(
            entity = TabEntity(tabId = "1", url = "https://clicks.easyjet.com/redirect", title = null, position = 0),
            isActive = false,
        )

        val bundle = callback.getChangePayload(oldTab, newTab)

        assertTrue("payload should mark title as changed", bundle!!.containsKey(DIFF_KEY_TITLE))
        assertNull("payload's title value is null - this is what caused the original bug", bundle.getString(DIFF_KEY_TITLE))
        assertTrue("payload should also mark url as changed", bundle.containsKey(DIFF_KEY_URL))
    }

    @Test
    fun `when only title changes to non-null then payload contains DIFF_KEY_TITLE with new value`() {
        val oldTab = NormalTab(
            entity = TabEntity(tabId = "1", url = "https://huel.com", title = "Old Title", position = 0),
            isActive = false,
        )
        val newTab = NormalTab(
            entity = TabEntity(tabId = "1", url = "https://huel.com", title = "New Title", position = 0),
            isActive = false,
        )

        val bundle = callback.getChangePayload(oldTab, newTab)

        assertTrue(bundle!!.containsKey(DIFF_KEY_TITLE))
        assertFalse(bundle.containsKey(DIFF_KEY_URL))
    }

    @Test
    fun `when rich duck ai card is unchanged then contents are the same`() {
        assertTrue(callback.areContentsTheSame(duckAiTab(isRichDuckAiCard = true), duckAiTab(isRichDuckAiCard = true)))
    }

    @Test
    fun `when rich duck ai card turns on then no payload so the view type can change`() {
        assertFalse(callback.areContentsTheSame(duckAiTab(isRichDuckAiCard = false), duckAiTab(isRichDuckAiCard = true)))
        assertNull(callback.getChangePayload(duckAiTab(isRichDuckAiCard = false), duckAiTab(isRichDuckAiCard = true)))
    }

    @Test
    fun `when rich duck ai card turns off then no payload so the view type can change`() {
        assertNull(callback.getChangePayload(duckAiTab(isRichDuckAiCard = true), duckAiTab(isRichDuckAiCard = false)))
    }

    @Test
    fun `when inactive tabs banner is unchanged then contents are the same`() {
        val banner = InactiveTabsBanner(setOf("1", "2"), days = 21)
        assertTrue(callback.areContentsTheSame(banner, banner.copy()))
    }

    @Test
    fun `when different tabs become inactive without changing count then the banner is fully rebound`() {
        val old = InactiveTabsBanner(setOf("1", "2"), days = 21)
        val new = InactiveTabsBanner(setOf("2", "3"), days = 21)

        assertTrue(callback.areItemsTheSame(old, new))
        assertFalse(callback.areContentsTheSame(old, new))
        assertNull(callback.getChangePayload(old, new))
    }

    private fun duckAiTab(isRichDuckAiCard: Boolean) = DuckAiTab(
        entity = TabEntity(tabId = "1", url = "https://duck.ai/chat", position = 0),
        isActive = false,
        isRichDuckAiCard = isRichDuckAiCard,
    )
}
