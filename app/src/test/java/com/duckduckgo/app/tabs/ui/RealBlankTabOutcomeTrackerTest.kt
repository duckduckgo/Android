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
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.verifyNoMoreInteractions

class RealBlankTabOutcomeTrackerTest {

    private val pixel: Pixel = mock()
    private val testee = RealBlankTabOutcomeTracker(pixel)

    @Test
    fun whenSearchSubmittedAfterBlankTabSelectedThenSearchOutcomeSent() {
        testee.onBlankTabSelected("regular")

        testee.onSearchSubmitted()

        verifyOutcome(browserMode = "regular", outcome = "search")
    }

    @Test
    fun whenUrlSubmittedAfterBlankTabSelectedThenUrlOutcomeSent() {
        testee.onBlankTabSelected("regular")

        testee.onUrlSubmitted()

        verifyOutcome(browserMode = "regular", outcome = "url")
    }

    @Test
    fun whenAiPromptSubmittedAfterBlankTabSelectedThenDuckAiOutcomeSent() {
        testee.onBlankTabSelected("fire")

        testee.onAiPromptSubmitted(source = "native_input")

        verifyOutcome(browserMode = "fire", outcome = "duck_ai")
    }

    @Test
    fun whenChatSelectedAfterBlankTabSelectedThenDuckAiOutcomeSent() {
        testee.onBlankTabSelected("regular")

        testee.onChatSelected()

        verifyOutcome(browserMode = "regular", outcome = "duck_ai")
    }

    @Test
    fun whenFavoriteSelectedAfterBlankTabSelectedThenFavoriteOutcomeSent() {
        testee.onBlankTabSelected("regular")

        testee.onFavoriteSelected()

        verifyOutcome(browserMode = "regular", outcome = "favorite")
    }

    @Test
    fun whenTabSwitcherOpenedAfterBlankTabSelectedThenLeftOutcomeSent() {
        testee.onBlankTabSelected("regular")

        testee.onTabSwitcherSelected()

        verifyOutcome(browserMode = "regular", outcome = "left")
    }

    @Test
    fun whenBackPressedAfterBlankTabSelectedThenLeftOutcomeSent() {
        testee.onBlankTabSelected("regular")

        testee.onBackPressed()

        verifyOutcome(browserMode = "regular", outcome = "left")
    }

    @Test
    fun whenAppClosedAfterBlankTabSelectedThenLeftOutcomeSent() {
        testee.onBlankTabSelected("regular")

        testee.onClose()

        verifyOutcome(browserMode = "regular", outcome = "left")
    }

    @Test
    fun whenOutcomeAlreadySentThenLaterInteractionsSendNothing() {
        testee.onBlankTabSelected("regular")
        testee.onSearchSubmitted()

        testee.onUrlSubmitted()
        testee.onClose()

        verifyOutcome(browserMode = "regular", outcome = "search")
        verifyNoMoreInteractions(pixel)
    }

    @Test
    fun whenNoBlankTabSelectedThenInteractionsSendNothing() {
        testee.onSearchSubmitted()
        testee.onClose()

        verifyNoInteractions(pixel)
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
}
