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

package com.duckduckgo.duckchat.impl.ui.nativeinput.views

import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.core.view.children
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.utils.ViewViewModelFactory
import com.duckduckgo.common.utils.plugins.view_model.ViewModelFactoryPlugin
import com.duckduckgo.common.utils.plugins.view_model.ViewViewModelFactoryPluginPoint
import com.duckduckgo.di.android.AndroidInjector
import com.duckduckgo.di.android.HasInjector
import com.duckduckgo.duckchat.impl.R
import com.duckduckgo.duckchat.impl.nativeinput.NativeInputHost
import com.duckduckgo.duckchat.impl.pixel.TabAttachmentSource
import com.duckduckgo.duckchat.impl.ui.AttachmentViewModel
import com.duckduckgo.duckchat.impl.ui.nativeinput.tabattachment.TabAttachment
import com.duckduckgo.duckchat.impl.ui.nativeinput.tabattachment.TabSuggestion
import com.duckduckgo.duckchat.impl.ui.nativeinput.tabattachment.TabSuggestionsViewModel
import com.duckduckgo.duckchat.impl.ui.nativeinput.tabattachment.TabSuggestionsViewModel.ViewState
import com.duckduckgo.duckchat.impl.ui.nativeinput.tabattachment.TagQuery
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class TabSuggestionsViewTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val activityController = Robolectric.buildActivity(TabSuggestionsTestActivity::class.java).setup()
    private val activity = activityController.get()
    private val state = MutableStateFlow(ViewState())
    private val host: NativeInputHost = mock { on { tabId() } doReturn INPUT }
    private val attachmentViewModel: AttachmentViewModel = mock()

    // Stands in for the real pick: the mention is handed back only when the tab was attached.
    private val viewModel: TabSuggestionsViewModel = mock {
        on { viewState } doReturn state
        on { onSuggestionPicked(any(), any()) } doAnswer { pick ->
            val attach = pick.getArgument<(TabAttachment, TabAttachmentSource) -> Boolean>(1)
            MENTION.takeIf { attach(pick.getArgument(0), TabAttachmentSource.MENTION) }
        }
    }
    private val container = FrameLayout(activity)
    private lateinit var view: TabSuggestionsView

    @After
    fun tearDown() {
        if (::view.isInitialized) shadowOf(view).callOnDetachedFromWindow()
        activityController.pause().stop().destroy()
    }

    @Test
    fun whenThereIsNoMentionThenTheListIsHidden() {
        attach()

        assertFalse(isListShowing())
    }

    @Test
    fun whenTabsAreOfferedThenTheListShowsARowForEach() {
        attach()

        state.value = offering(suggestion("a", "Page A"), suggestion("b", "Page B"))

        assertTrue(isListShowing())
        assertEquals(listOf("Page A", "Page B"), rows().map { it.text(R.id.tabSuggestionRowTitle) })
        assertEquals(listOf("example.com", "example.com"), rows().map { it.text(R.id.tabSuggestionRowHost) })
        assertEquals(listOf("Page A", "Page B"), rows().map { it.contentDescription })
        assertTrue(rows().all { it.isEnabled })
    }

    @Test
    fun whenTheMentionEndsThenTheListHidesAgain() {
        attach()
        state.value = offering(suggestion("a", "Page A"))

        state.value = ViewState()

        assertFalse(isListShowing())
        assertTrue(rows().isEmpty())
    }

    @Test
    fun whenTheListShowsAndHidesThenTheHostIsTold() {
        attach()

        state.value = offering(suggestion("a", "Page A"))
        state.value = ViewState()

        inOrder(host) {
            verify(host).setTabSuggestionsShowing(true)
            verify(host).setTabSuggestionsShowing(false)
        }
    }

    @Test
    fun whenTheListWasNeverShownThenTheHostIsNotTold() {
        attach()

        state.value = ViewState(tag = TagQuery(atIndex = 0, query = "x"))

        verify(host, never()).setTabSuggestionsShowing(any())
    }

    @Test
    fun whenTheLimitIsReachedThenTheRowsAreDisabled() {
        attach()

        state.value = offering(suggestion("a", "Page A", enabled = false))

        assertTrue(isListShowing())
        assertFalse(rows().single().isEnabled)
    }

    @Test
    fun whenARowIsTappedThenItsTabIsAttachedAndTheMentionLeavesTheInput() {
        whenever(attachmentViewModel.attachTab(any(), any())).thenReturn(true)
        attach()
        state.value = offering(suggestion("a", "Page A"), suggestion("b", "Page B"))

        rows().last().performClick()

        verify(attachmentViewModel).attachTab(suggestion("b", "Page B").tab, TabAttachmentSource.MENTION)
        verify(host).removeInputText(4, 7)
    }

    @Test
    fun whenTheTappedTabIsRefusedThenTheInputKeepsItsText() {
        whenever(attachmentViewModel.attachTab(any(), any())).thenReturn(false)
        attach()
        state.value = offering(suggestion("a", "Page A"))

        rows().single().performClick()

        verify(host, never()).removeInputText(any(), any())
    }

    @Test
    fun whenADisabledRowIsTappedThenNothingIsAttached() {
        attach()
        state.value = offering(suggestion("a", "Page A", enabled = false))

        assertFalse(rows().single().performClick())

        verify(viewModel, never()).onSuggestionPicked(any(), any())
        verify(host, never()).removeInputText(any(), any())
    }

    @Test
    fun whenTheInputChangesThenTheMentionIsLookedUpForTheHostTab() {
        attach()

        inputListener().invoke("ask @du", 7, 7)

        verify(viewModel).onInputChanged(INPUT, "ask @du", 7, 7)
    }

    @Test
    fun whenTheHostIsTheContextualSheetThenNoTabIsOffered() {
        whenever(host.isContextualSurface()).thenReturn(true)
        attach()

        inputListener().invoke("@", 1, 1)
        state.value = offering(suggestion("a", "Page A"))

        verify(viewModel, never()).onInputChanged(any(), any(), any(), any())
        assertFalse(isListShowing())
    }

    @Test
    fun whenTheHostIsTheEditScreenThenNoTabIsOffered() {
        whenever(host.isEditSurface()).thenReturn(true)
        attach()

        inputListener().invoke("@", 1, 1)
        state.value = offering(suggestion("a", "Page A"))

        verify(viewModel, never()).onInputChanged(any(), any(), any(), any())
        assertFalse(isListShowing())
    }

    @Test
    fun whenTheHostHasNoTabYetThenTheInputIsIgnored() {
        whenever(host.tabId()).thenReturn(null)
        attach()

        inputListener().invoke("@", 1, 1)

        verify(viewModel, never()).onInputChanged(any(), any(), any(), any())
    }

    @Test
    fun whenDetachedThenTheHostStopsReportingTheInput() {
        attach()

        shadowOf(view).callOnDetachedFromWindow()

        verify(host).setInputChangedListener(null)
    }

    private fun attach() {
        val plugin: ViewModelFactoryPlugin = mock()
        whenever(plugin.create(TabSuggestionsViewModel::class.java)).thenReturn(viewModel)
        whenever(plugin.create(AttachmentViewModel::class.java)).thenReturn(attachmentViewModel)
        view = TabSuggestionsView(activity).apply {
            this.host = this@TabSuggestionsViewTest.host
            viewModelFactory = ViewViewModelFactory(ViewViewModelFactoryPluginPoint(setOf(plugin)))
            faviconManager = mock()
        }
        container.addView(view)
        // The list is a popup anchored to the input, so the view needs a real window to show it from.
        activity.setContentView(container)
    }

    private fun inputListener(): (String, Int, Int) -> Unit {
        val listener = argumentCaptor<(String, Int, Int) -> Unit>()
        verify(host).setInputChangedListener(listener.capture())
        return listener.firstValue
    }

    private fun shownList(): ViewGroup? =
        (shadowOf(activity.application).latestPopupWindow?.takeIf { it.isShowing }?.contentView as? ViewGroup)?.getChildAt(0) as? ViewGroup

    private fun isListShowing() = shownList() != null

    private fun rows(): List<View> = shownList()?.children?.filter { it.findViewById<View>(R.id.tabSuggestionRowTitle) != null }?.toList().orEmpty()

    private fun View.text(id: Int) = findViewById<TextView>(id).text.toString()

    private fun offering(vararg suggestions: TabSuggestion) = ViewState(tag = TagQuery(atIndex = 0, query = ""), suggestions = suggestions.toList())

    private fun suggestion(
        tabId: String,
        title: String,
        enabled: Boolean = true,
    ) = TabSuggestion(tab = TabAttachment(tabId = tabId, title = title, url = "https://example.com/$tabId"), enabled = enabled)

    class TabSuggestionsTestActivity : ComponentActivity(), HasInjector {
        override fun onCreate(savedInstanceState: android.os.Bundle?) {
            setTheme(com.duckduckgo.mobile.android.R.style.Theme_DuckDuckGo_Light)
            super.onCreate(savedInstanceState)
        }

        override fun injectorFactoryFor(key: Class<*>): AndroidInjector.Factory<*, *> =
            object : AndroidInjector.Factory<TabSuggestionsView, TabSuggestionsInjector> {
                override fun create(instance: TabSuggestionsView) = TabSuggestionsInjector()
            }
    }

    class TabSuggestionsInjector : AndroidInjector<TabSuggestionsView> {
        override fun inject(instance: TabSuggestionsView) = Unit
    }

    private companion object {
        const val INPUT = "input-tab"
        val MENTION = TagQuery(atIndex = 4, query = "pa")
    }
}
