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

package com.duckduckgo.browser.ui.autocomplete

import android.app.Application
import android.view.ContextThemeWrapper
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.app.browser.omnibar.OmnibarType
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteSuggestion
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteSuggestion.AutoCompleteDuckAIPrompt
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteSuggestion.AutoCompleteSearchSuggestion
import com.duckduckgo.browser.ui.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import com.duckduckgo.mobile.android.R as MobileR

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class BrowserAutoCompleteSuggestionsAdapterTest {

    private lateinit var parent: FrameLayout
    private val adapter = BrowserAutoCompleteSuggestionsAdapter(
        immediateSearchClickListener = {},
        editableSearchClickListener = {},
        autoCompleteDeleteClickListener = {},
        omnibarType = OmnibarType.SINGLE_TOP,
    )

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        context.setTheme(MobileR.style.Theme_DuckDuckGo_Light)
        parent = FrameLayout(context)
    }

    @Test
    fun whenHighlightDisabledThenRowLeadsWithQueryAndChatIcon() {
        adapter.updateData(QUERY, suggestionsWithDuckAi(rowCount = 4))

        val row = renderDuckAiRow()

        assertEquals(QUERY, row.title)
        assertEquals(ASK_DUCK_AI, row.message)
        assertEquals(MobileR.drawable.ic_ai_chat_24, row.indicatorResId)
        assertFalse(row.messageIsPrimaryColour)
        assertFalse(row.fullColourLogo.isVisible)
    }

    @Test
    fun whenHighlightEnabledWithFiveRowsThenRowLeadsWithAskDuckAiAndOneColourLogo() {
        adapter.setAskDuckAiHighlightEnabled(true)
        adapter.updateData(QUERY, suggestionsWithDuckAi(rowCount = 5))

        val row = renderDuckAiRow()

        assertEquals(ASK_DUCK_AI, row.title)
        assertEquals(QUERY, row.message)
        assertEquals(MobileR.drawable.ic_duck_ai_menu_logo_24, row.indicatorResId)
        assertTrue(row.messageIsPrimaryColour)
        assertEquals(0f, row.fullColourLogo.alpha)
    }

    @Test
    fun whenHighlightEnabledInDarkThemeThenOneColourLogoIsOnDarkVariant() {
        parent = FrameLayout(ContextThemeWrapper(parent.context, MobileR.style.Theme_DuckDuckGo_Dark))
        adapter.setAskDuckAiHighlightEnabled(true)
        adapter.updateData(QUERY, suggestionsWithDuckAi(rowCount = 5))

        val row = renderDuckAiRow()

        assertEquals(R.drawable.ic_duck_ai_on_dark_24, row.indicatorResId)
        assertEquals(0f, row.fullColourLogo.alpha)
    }

    @Test
    fun whenHighlightEnabledWithFourRowsThenFullColourLogoIsShown() {
        adapter.setAskDuckAiHighlightEnabled(true)
        adapter.updateData(QUERY, suggestionsWithDuckAi(rowCount = 4))

        val row = renderDuckAiRow()

        assertEquals(ASK_DUCK_AI, row.title)
        assertTrue(row.fullColourLogo.isVisible)
        assertEquals(1f, row.fullColourLogo.alpha)
    }

    @Test
    fun whenRowsDropFromSixToFourThenFullColourLogoFadesIn() {
        adapter.setAskDuckAiHighlightEnabled(true)
        adapter.updateData(QUERY, suggestionsWithDuckAi(rowCount = 6))
        val holder = adapter.onCreateViewHolder(parent, BrowserAutoCompleteSuggestionsAdapter.Type.DUCK_AI_PROMPT_TYPE)
        adapter.onBindViewHolder(holder, duckAiPosition())
        val row = DuckAiRow(holder.itemView)
        assertEquals(0f, row.fullColourLogo.alpha)

        adapter.updateData(QUERY, suggestionsWithDuckAi(rowCount = 4))
        adapter.onViewRecycled(holder)
        adapter.onBindViewHolder(holder, duckAiPosition())

        assertTrue(row.fullColourLogo.isVisible)
        assertTrue(row.fullColourLogo.alpha < 1f)
        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(450))
        assertEquals(1f, row.fullColourLogo.alpha)
    }

    @Test
    fun whenRecycledRowIsReusedForFewerRowsThenFullColourLogoSnapsIn() {
        adapter.setAskDuckAiHighlightEnabled(true)
        adapter.updateData(QUERY, suggestionsWithDuckAi(rowCount = 6))
        val holder = adapter.onCreateViewHolder(parent, BrowserAutoCompleteSuggestionsAdapter.Type.DUCK_AI_PROMPT_TYPE)
        adapter.onBindViewHolder(holder, duckAiPosition())
        adapter.updateData("", emptyList())
        adapter.onViewRecycled(holder)

        adapter.updateData(QUERY, suggestionsWithDuckAi(rowCount = 4))
        adapter.onBindViewHolder(holder, duckAiPosition())

        assertEquals(1f, DuckAiRow(holder.itemView).fullColourLogo.alpha)
    }

    @Test
    fun whenRecycledRowIsReusedForMoreRowsThenOneColourLogoSnapsIn() {
        adapter.setAskDuckAiHighlightEnabled(true)
        adapter.updateData(QUERY, suggestionsWithDuckAi(rowCount = 4))
        val holder = adapter.onCreateViewHolder(parent, BrowserAutoCompleteSuggestionsAdapter.Type.DUCK_AI_PROMPT_TYPE)
        adapter.onBindViewHolder(holder, duckAiPosition())
        adapter.updateData("", emptyList())
        adapter.onViewRecycled(holder)

        adapter.updateData(QUERY, suggestionsWithDuckAi(rowCount = 6))
        adapter.onBindViewHolder(holder, duckAiPosition())

        assertEquals(0f, DuckAiRow(holder.itemView).fullColourLogo.alpha)
    }

    @Test
    fun whenRowIsRecycledMidFadeThenFadeStops() {
        adapter.setAskDuckAiHighlightEnabled(true)
        adapter.updateData(QUERY, suggestionsWithDuckAi(rowCount = 6))
        val holder = adapter.onCreateViewHolder(parent, BrowserAutoCompleteSuggestionsAdapter.Type.DUCK_AI_PROMPT_TYPE)
        adapter.onBindViewHolder(holder, duckAiPosition())
        adapter.updateData(QUERY, suggestionsWithDuckAi(rowCount = 4))
        adapter.onBindViewHolder(holder, duckAiPosition())
        val logo = DuckAiRow(holder.itemView).fullColourLogo
        val alphaAtRecycle = logo.alpha

        adapter.onViewRecycled(holder)
        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(450))

        assertEquals(alphaAtRecycle, logo.alpha)
    }

    @Test
    fun whenHighlightTurnedOffThenReusedRowReturnsToQueryFirst() {
        adapter.setAskDuckAiHighlightEnabled(true)
        adapter.updateData(QUERY, suggestionsWithDuckAi(rowCount = 4))
        val holder = adapter.onCreateViewHolder(parent, BrowserAutoCompleteSuggestionsAdapter.Type.DUCK_AI_PROMPT_TYPE)
        adapter.onBindViewHolder(holder, duckAiPosition())

        adapter.setAskDuckAiHighlightEnabled(false)
        adapter.onBindViewHolder(holder, duckAiPosition())

        val row = DuckAiRow(holder.itemView)
        assertEquals(QUERY, row.title)
        assertEquals(ASK_DUCK_AI, row.message)
        assertEquals(MobileR.drawable.ic_ai_chat_24, row.indicatorResId)
        assertFalse(row.messageIsPrimaryColour)
        assertFalse(row.fullColourLogo.isVisible)
    }

    @Test
    fun whenRowScrollsIntoViewAfterRowsGrowThenOneColourLogoSnapsIn() {
        adapter.setAskDuckAiHighlightEnabled(true)
        adapter.updateData(QUERY, suggestionsWithDuckAi(rowCount = 4))
        adapter.updateData(QUERY, suggestionsWithDuckAi(rowCount = 6))

        val row = renderDuckAiRow()

        assertEquals(0f, row.fullColourLogo.alpha)
    }

    private fun renderDuckAiRow(): DuckAiRow {
        val holder = adapter.onCreateViewHolder(parent, BrowserAutoCompleteSuggestionsAdapter.Type.DUCK_AI_PROMPT_TYPE)
        adapter.onBindViewHolder(holder, duckAiPosition())
        return DuckAiRow(holder.itemView)
    }

    private fun duckAiPosition(): Int =
        (0 until adapter.itemCount).first { adapter.getItemViewType(it) == BrowserAutoCompleteSuggestionsAdapter.Type.DUCK_AI_PROMPT_TYPE }

    private fun suggestionsWithDuckAi(rowCount: Int): List<AutoCompleteSuggestion> =
        List(rowCount - 1) { AutoCompleteSearchSuggestion("$QUERY $it", isUrl = false, isAllowedInTopHits = false) } +
            AutoCompleteDuckAIPrompt(QUERY)

    private class DuckAiRow(view: View) {
        val title: String = view.findViewById<TextView>(R.id.title).text.toString()
        val message: String = view.findViewById<TextView>(R.id.message).text.toString()
        val messageIsPrimaryColour: Boolean =
            view.findViewById<TextView>(R.id.message).currentTextColor == view.findViewById<TextView>(R.id.title).currentTextColor
        val indicatorResId: Int = shadowOf(view.findViewById<ImageView>(R.id.duckAIIndicator).drawable).createdFromResId
        val fullColourLogo: ImageView = view.findViewById(R.id.duckAILogoFullColour)
    }

    private companion object {
        const val QUERY = "best pizza"
        const val ASK_DUCK_AI = "Ask Duck.ai"
    }
}
