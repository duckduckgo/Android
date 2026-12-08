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

package com.duckduckgo.app.browser.nativeinput

import com.duckduckgo.app.browser.nativeinput.InputCardPlacement.ADDRESS_BAR
import com.duckduckgo.app.browser.nativeinput.InputCardPlacement.DUCK_AI_COMPOSER
import com.duckduckgo.duckchat.api.nativeinput.NativeInputState.InputMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InputCardPlacementTest {

    @Test
    fun onlyTheComposerPlacementKeepsTheNavBarWhileTyping() {
        assertTrue(DUCK_AI_COMPOSER.keepsNavBarWhileTyping)
        assertFalse(ADDRESS_BAR.keepsNavBarWhileTyping)
    }

    @Test
    fun whenCardAtTheComposerOnTheNtpThenTheNavBarHasTheChatActions() {
        assertEquals(InputNavBarActions.DUCK_AI, inputNavBarActions(DUCK_AI_COMPOSER, isNewTabPage = true))
    }

    @Test
    fun whenCardUnderTheAddressBarThenTheNavBarHasTheAddressBarActions() {
        assertEquals(InputNavBarActions.BROWSER, inputNavBarActions(ADDRESS_BAR, isNewTabPage = true))
        assertEquals(InputNavBarActions.BROWSER, inputNavBarActions(ADDRESS_BAR, isNewTabPage = false))
    }

    @Test
    fun whenCardAtTheComposerOverAPageThenTheNavBarKeepsTheAddressBarActions() {
        assertEquals(InputNavBarActions.BROWSER, inputNavBarActions(DUCK_AI_COMPOSER, isNewTabPage = false))
    }

    @Test
    fun chatActionsAreChatsAndTabsAndAddressBarActionsAreFireTabsAndMenu() {
        assertTrue(InputNavBarActions.DUCK_AI.showsChats)
        assertFalse(InputNavBarActions.DUCK_AI.showsFire)
        assertFalse(InputNavBarActions.DUCK_AI.showsMenu)
        assertFalse(InputNavBarActions.BROWSER.showsChats)
        assertTrue(InputNavBarActions.BROWSER.showsFire)
        assertTrue(InputNavBarActions.BROWSER.showsMenu)
    }

    @Test
    fun whenDuckAiPickedOnNtpUnderTopAddressBarThenCardSitsAtTheComposer() {
        assertEquals(DUCK_AI_COMPOSER, placement())
    }

    @Test
    fun whenSearchPickedThenCardStaysUnderTheAddressBar() {
        assertEquals(ADDRESS_BAR, placement(isDuckAiSelected = false))
    }

    @Test
    fun whenFlagOffThenCardStaysUnderTheAddressBar() {
        assertEquals(ADDRESS_BAR, placement(isFeatureEnabled = false))
    }

    @Test
    fun whenBottomOrSplitAddressBarThenCardDoesNotMove() {
        assertEquals(ADDRESS_BAR, placement(isTopAddressBar = false))
    }

    @Test
    fun whenNoNewTabPageIsBehindTheInputThenCardStaysUnderTheAddressBar() {
        // A Duck.ai chat page: its input is the chat composer, not the browser input over the New Tab Page.
        assertEquals(ADDRESS_BAR, placement(isOverNewTabPage = false))
    }

    @Test
    fun whenOnAPageUnderABottomOrSplitAddressBarThenTheCardDoesNotMove() {
        assertEquals(ADDRESS_BAR, placement(isTopAddressBar = false, isOverNewTabPage = true))
    }

    @Test
    fun whenSearchOnlyThenCardStaysUnderTheAddressBar() {
        assertEquals(ADDRESS_BAR, placement(inputMode = InputMode.SEARCH_ONLY))
    }

    @Test
    fun whenCardSitsAtTheComposerThenChatSuggestionsAreHidden() {
        assertFalse(DUCK_AI_COMPOSER.showsChatSuggestions)
        assertFalse(DUCK_AI_COMPOSER.showsFavorites)
        assertTrue(DUCK_AI_COMPOSER.anchorsNewTabPageToCard)
        assertTrue(DUCK_AI_COMPOSER.isBottom)
    }

    @Test
    fun whenCardSitsUnderTheAddressBarThenChatSuggestionsShow() {
        assertTrue(ADDRESS_BAR.showsChatSuggestions)
        assertTrue(ADDRESS_BAR.showsFavorites)
        assertFalse(ADDRESS_BAR.anchorsNewTabPageToCard)
        assertFalse(ADDRESS_BAR.isBottom)
    }

    private fun placement(
        isFeatureEnabled: Boolean = true,
        isTopAddressBar: Boolean = true,
        isOverNewTabPage: Boolean = true,
        inputMode: InputMode = InputMode.SEARCH_AND_DUCK_AI,
        isDuckAiSelected: Boolean = true,
    ) = inputCardPlacement(isFeatureEnabled, isTopAddressBar, isOverNewTabPage, inputMode, isDuckAiSelected)
}
