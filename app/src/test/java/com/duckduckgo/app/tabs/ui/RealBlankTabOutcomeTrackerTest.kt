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

package com.duckduckgo.app.tabs.ui

import com.duckduckgo.app.pixels.AppPixelName
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.browsermode.api.BrowserModeDataProvider
import com.duckduckgo.browsermode.api.BrowserModeStateHolder
import com.duckduckgo.common.test.CoroutineTestRule
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.verifyNoMoreInteractions

class RealBlankTabOutcomeTrackerTest {

    @get:Rule val coroutineRule = CoroutineTestRule()

    private val pixel: Pixel = mock()
    private val regularSelectedTab = MutableStateFlow<TabEntity?>(TabEntity(WEB_TAB))
    private val fireSelectedTab = MutableStateFlow<TabEntity?>(TabEntity(WEB_TAB))
    private val modeFlow = MutableStateFlow(BrowserMode.REGULAR)
    private val regularRepository: TabRepository = mock { on { flowSelectedTab } doReturn regularSelectedTab }
    private val fireRepository: TabRepository = mock { on { flowSelectedTab } doReturn fireSelectedTab }
    private val tabRepositoryProvider: BrowserModeDataProvider<TabRepository> = mock {
        on { forMode(BrowserMode.REGULAR) } doReturn regularRepository
        on { forMode(BrowserMode.FIRE) } doReturn fireRepository
    }
    private val browserModeStateHolder: BrowserModeStateHolder = mock { on { currentMode } doReturn modeFlow }
    private val testee = RealBlankTabOutcomeTracker(pixel, tabRepositoryProvider, browserModeStateHolder, coroutineRule.testScope)

    @Test
    fun whenSearchSubmittedOnTappedBlankTabThenSearchOutcomeSent() {
        tapBlankTab()

        testee.onSearchSubmitted()

        verifyOutcome(browserMode = "regular", outcome = "search")
    }

    @Test
    fun whenUrlSubmittedOnTappedBlankTabThenUrlOutcomeSent() {
        tapBlankTab()

        testee.onUrlSubmitted()

        verifyOutcome(browserMode = "regular", outcome = "url")
    }

    @Test
    fun whenAiPromptSubmittedOnTappedFireBlankTabThenDuckAiOutcomeSent() {
        modeFlow.value = BrowserMode.FIRE
        tapBlankTab(BrowserMode.FIRE, fireSelectedTab)

        testee.onAiPromptSubmitted(source = "native_input")

        verifyOutcome(browserMode = "fire", outcome = "duck_ai")
    }

    @Test
    fun whenChatSelectedOnTappedBlankTabThenDuckAiOutcomeSent() {
        tapBlankTab()

        testee.onChatSelected()

        verifyOutcome(browserMode = "regular", outcome = "duck_ai")
    }

    @Test
    fun whenFavoriteSelectedOnTappedBlankTabThenFavoriteOutcomeSent() {
        tapBlankTab()

        testee.onFavoriteSelected()

        verifyOutcome(browserMode = "regular", outcome = "favorite")
    }

    @Test
    fun whenTabSwitcherOpenedFromTappedBlankTabThenLeftOutcomeSent() {
        tapBlankTab()

        testee.onTabSwitcherSelected()

        verifyOutcome(browserMode = "regular", outcome = "left")
    }

    @Test
    fun whenAppClosedOnTappedBlankTabThenLeftOutcomeSent() {
        tapBlankTab()

        testee.onClose()

        verifyOutcome(browserMode = "regular", outcome = "left")
    }

    @Test
    fun whenAnotherTabGetsSelectedThenLeftOutcomeSentAndLaterPromptIgnored() {
        tapBlankTab()

        regularSelectedTab.value = TabEntity(WEB_TAB)
        testee.onAiPromptSubmitted(source = null)

        verifyOutcome(browserMode = "regular", outcome = "left")
        verifyNoMoreInteractions(pixel)
    }

    @Test
    fun whenBrowserModeSwitchesThenLeftOutcomeSent() {
        tapBlankTab()

        modeFlow.value = BrowserMode.FIRE

        verifyOutcome(browserMode = "regular", outcome = "left")
    }

    @Test
    fun whenBackPressedOnTappedBlankTabThenNothingSent() {
        tapBlankTab()

        testee.onBackPressed()

        verifyNoInteractions(pixel)
    }

    @Test
    fun whenTappedTabNotYetSelectedThenNoLeftOutcomeUntilItIs() {
        testee.onBlankTabSelected(BLANK_TAB, BrowserMode.REGULAR)
        verifyNoInteractions(pixel)

        regularSelectedTab.value = TabEntity(BLANK_TAB)
        testee.onSearchSubmitted()

        verifyOutcome(browserMode = "regular", outcome = "search")
    }

    @Test
    fun whenOutcomeAlreadySentThenLaterInteractionsSendNothing() {
        tapBlankTab()

        testee.onSearchSubmitted()
        testee.onAiPromptSubmitted(source = null)
        regularSelectedTab.value = TabEntity(WEB_TAB)

        verifyOutcome(browserMode = "regular", outcome = "search")
        verifyNoMoreInteractions(pixel)
    }

    @Test
    fun whenNoBlankTabSelectedThenInteractionsSendNothing() {
        testee.onSearchSubmitted()
        testee.onClose()

        verifyNoInteractions(pixel)
    }

    private fun tapBlankTab(mode: BrowserMode = BrowserMode.REGULAR, selectedTab: MutableStateFlow<TabEntity?> = regularSelectedTab) {
        testee.onBlankTabSelected(BLANK_TAB, mode)
        selectedTab.value = TabEntity(BLANK_TAB)
    }

    private fun verifyOutcome(browserMode: String, outcome: String) {
        verify(pixel).fire(
            AppPixelName.TAB_MANAGER_BLANK_TAB_OUTCOME,
            mapOf(
                Pixel.PixelParameter.BROWSER_MODE to browserMode,
                "outcome" to outcome,
            ),
        )
    }

    private companion object {
        const val BLANK_TAB = "blank"
        const val WEB_TAB = "web"
    }
}
