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

import com.duckduckgo.pagetranslation.api.TabContent
import com.duckduckgo.pagetranslation.impl.language.LanguagePair
import com.duckduckgo.pagetranslation.impl.offer.TranslationOffer
import com.duckduckgo.pagetranslation.impl.session.SessionState
import com.duckduckgo.pagetranslation.impl.session.TabTranslation
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Test
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify

@OptIn(ExperimentalCoroutinesApi::class)
class VisibleTabHolderTest {

    private val pair = LanguagePair("es", "en")
    private val holder = RealVisibleTabHolder(TestScope(UnconfinedTestDispatcher()))

    private class FakeSource : TranslationMenuSource {
        override val menuOffer = MutableStateFlow(TranslationOffer.BannerAndMenuRow)
        override val pair = MutableStateFlow<LanguagePair?>(LanguagePair("es", "en"))
        override val state = MutableStateFlow<SessionState>(SessionState.Idle)
        var showOriginalCalls = 0
        override fun showOriginal() {
            showOriginalCalls++
        }
    }

    private val source = FakeSource()
    private lateinit var tabTranslation: TabTranslation

    private fun createTab(state: SessionState = SessionState.Idle) = createTab(MutableStateFlow(state))

    private fun createTab(states: MutableStateFlow<SessionState>): TabMenu {
        tabTranslation = mock { on { state } doReturn states }
        return TabMenu(source, tabTranslation, holder, RealTranslationMenuViewStateResolver())
    }

    private val translate = TranslationMenuViewState.Translate("en", enabled = true)

    @Test
    fun whenNoTabIsVisibleThenHidden() {
        assertEquals(TranslationMenuViewState.Hidden, holder.viewState.value)
    }

    @Test
    fun whenTabBecomesVisibleThenItsRowIsExposed() {
        createTab().onTabStateChanged(isVisible = true, TabContent.WebPage)

        assertEquals(translate, holder.viewState.value)
    }

    @Test
    fun whenVisibleTabsSessionChangesThenRowFollows() {
        val states = MutableStateFlow<SessionState>(SessionState.Idle)
        createTab(states).onTabStateChanged(isVisible = true, TabContent.WebPage)

        states.value = SessionState.Translated

        assertEquals(TranslationMenuViewState.ShowOriginal, holder.viewState.value)
    }

    @Test
    fun whenTabHidesThenHidden() {
        val tab = createTab()
        tab.onTabStateChanged(isVisible = true, TabContent.WebPage)
        tab.onTabStateChanged(isVisible = false, TabContent.WebPage)

        assertEquals(TranslationMenuViewState.Hidden, holder.viewState.value)
    }

    @Test
    fun whenNewTabShowsBeforeOldTabHidesThenOldHideDoesNotClearIt() {
        val old = createTab(SessionState.Translated)
        val new = createTab()
        old.onTabStateChanged(isVisible = true, TabContent.WebPage)

        new.onTabStateChanged(isVisible = true, TabContent.WebPage)
        old.onTabStateChanged(isVisible = false, TabContent.WebPage)

        assertEquals(translate, holder.viewState.value)
    }

    @Test
    fun whenOldTabHidesBeforeNewTabShowsThenNewTabIsExposed() {
        val old = createTab(SessionState.Translated)
        val new = createTab()
        old.onTabStateChanged(isVisible = true, TabContent.WebPage)

        old.onTabStateChanged(isVisible = false, TabContent.WebPage)
        new.onTabStateChanged(isVisible = true, TabContent.WebPage)

        assertEquals(translate, holder.viewState.value)
    }

    @Test
    fun whenVisibleTabShowsAPdfThenHidden() {
        val tab = createTab()
        tab.onTabStateChanged(isVisible = true, TabContent.WebPage)

        tab.onTabStateChanged(isVisible = true, TabContent.Pdf)

        assertEquals(TranslationMenuViewState.Hidden, holder.viewState.value)
    }

    @Test
    fun whenDetachedThenHiddenAndAttachingAgainRestoresAVisibleTab() {
        val tab = createTab()
        tab.onTabStateChanged(isVisible = true, TabContent.WebPage)

        tab.onDetached()
        assertEquals(TranslationMenuViewState.Hidden, holder.viewState.value)

        tab.onAttached()
        assertEquals(translate, holder.viewState.value)
    }

    @Test
    fun whenAttachedWhileHiddenThenStaysHidden() {
        val tab = createTab()
        tab.onTabStateChanged(isVisible = false, TabContent.WebPage)

        tab.onAttached()

        assertEquals(TranslationMenuViewState.Hidden, holder.viewState.value)
    }

    @Test
    fun whenRowTappedOnEnabledTranslateThenTranslatesThePair() {
        createTab().onTabStateChanged(isVisible = true, TabContent.WebPage)

        holder.onRowTapped()

        verify(tabTranslation).translate(pair)
    }

    @Test
    fun whenRowTappedWhileDownloadingThenNothingHappens() {
        createTab(SessionState.Downloading(progress = 0f)).onTabStateChanged(isVisible = true, TabContent.WebPage)

        holder.onRowTapped()

        verify(tabTranslation, never()).translate(pair)
    }

    @Test
    fun whenRowTappedOnShowOriginalThenShowsOriginal() {
        createTab(SessionState.Translated).onTabStateChanged(isVisible = true, TabContent.WebPage)

        holder.onRowTapped()

        assertEquals(1, source.showOriginalCalls)
    }
}
