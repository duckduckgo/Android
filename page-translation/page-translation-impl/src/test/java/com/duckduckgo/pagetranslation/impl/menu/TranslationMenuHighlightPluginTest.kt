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

package com.duckduckgo.pagetranslation.impl.menu

import com.duckduckgo.app.browser.menu.BrowserViewMode
import com.duckduckgo.pagetranslation.api.TabContent
import com.duckduckgo.pagetranslation.impl.language.LanguagePair
import com.duckduckgo.pagetranslation.impl.offer.TranslationOffer
import com.duckduckgo.pagetranslation.impl.session.SessionState
import com.duckduckgo.pagetranslation.impl.session.TabTranslation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock

class TranslationMenuHighlightPluginTest {

    private class FakeSource : TranslationMenuSource {
        override val menuOffer = MutableStateFlow(TranslationOffer.BannerAndMenuRow)
        override val pair = MutableStateFlow<LanguagePair?>(LanguagePair("es", "en"))
        override val state = MutableStateFlow<SessionState>(SessionState.Idle)
        override fun showOriginal() = Unit
    }

    private val tabMenus = RealTabMenus(TestScope(UnconfinedTestDispatcher()))
    private val testee = TranslationMenuHighlightPlugin(tabMenus)

    private fun attachedTab(tabId: String, state: SessionState = SessionState.Idle) = attachedTab(tabId, MutableStateFlow(state))

    private fun attachedTab(tabId: String, states: MutableStateFlow<SessionState>): TabMenu {
        val tabTranslation: TabTranslation = mock { on { state } doReturn states }
        val tab = TabMenu(FakeSource(), tabTranslation, tabMenus, RealTranslationMenuViewStateResolver())
        tab.onTabStateChanged(isVisible = false, TabContent.WebPage)
        tab.onAttached(tabId)
        return tab
    }

    private suspend fun highlighted(tabId: String, mode: BrowserViewMode = BrowserViewMode.Browser): Boolean {
        return testee.isHighlighted(tabId, mode).first()
    }

    @Test
    fun whenOnlyTabAIsTranslatedThenTabAHasTheDotAndTabBDoesNot() = runTest {
        attachedTab("A", SessionState.Translated)
        attachedTab("B")

        assertTrue(highlighted("A"))
        assertFalse(highlighted("B"))
    }

    @Test
    fun whenTabAIsTranslatedThenAnUnknownTabHasNoDot() = runTest {
        attachedTab("A", SessionState.Translated)

        assertFalse(highlighted("C"))
    }

    @Test
    fun whenTabAIsDetachedThenItLosesTheDot() = runTest {
        val tabA = attachedTab("A", SessionState.Translated)
        assertTrue(highlighted("A"))

        tabA.onDetached()

        assertFalse(highlighted("A"))
    }

    @Test
    fun whenOldTabDetachesAfterANewOneAttachedForTheSameIdThenTheNewOneKeepsTheDot() = runTest {
        val old = attachedTab("A", SessionState.Translated)
        attachedTab("A", SessionState.Translated)

        old.onDetached()

        assertTrue(highlighted("A"))
    }

    @Test
    fun whenCollectorStartsBeforeTheTabAttachesThenItSeesFalseThenTrue() = runTest {
        val states = mutableListOf<Boolean>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { testee.isHighlighted("A", BrowserViewMode.Browser).toList(states) }

        assertEquals(listOf(false), states.toList())
        attachedTab("A", SessionState.Translated)

        assertEquals(listOf(false, true), states.toList())
    }

    @Test
    fun whenOnlyTheTranslateRowIsShownThenNotHighlighted() = runTest {
        val states = MutableStateFlow<SessionState>(SessionState.Idle)
        attachedTab("A", states)

        listOf(
            SessionState.Idle,
            SessionState.Downloading(progress = 0f),
        ).forEach {
            states.value = it
            assertFalse(it.toString(), highlighted("A"))
        }
    }

    @Test
    fun whenInACustomTabThenNotHighlighted() = runTest {
        attachedTab("A", SessionState.Translated)

        assertFalse(highlighted("A", BrowserViewMode.CustomTab))
    }
}
