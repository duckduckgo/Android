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

package com.duckduckgo.browser.ui.tabs.card

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.ContextThemeWrapper
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.duckduckgo.app.browser.favicon.FaviconManager
import com.duckduckgo.app.browser.tabpreview.WebViewPreviewPersister
import com.duckduckgo.browser.ui.tabs.card.TabCard.Selection.Selectable
import com.duckduckgo.browser.ui.tabs.card.TabCardType.DUCK_AI_GRID
import com.duckduckgo.browser.ui.tabs.card.TabCardType.DUCK_AI_LIST
import com.duckduckgo.browser.ui.tabs.card.TabCardType.GRID
import com.duckduckgo.browser.ui.tabs.card.TabCardType.LIST
import com.duckduckgo.browser.ui.urldisplay.AddressDisplayFormatter
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.utils.DispatcherProvider
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.Shadows.shadowOf
import java.io.File
import com.duckduckgo.mobile.android.R as CommonR

@RunWith(AndroidJUnit4::class)
class TabCardBinderTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val context = ContextThemeWrapper(
        InstrumentationRegistry.getInstrumentation().targetContext,
        CommonR.style.Theme_DuckDuckGo_Light,
    )
    private val lifecycleOwner = object : LifecycleOwner {
        override val lifecycle = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
    }
    private val persister: WebViewPreviewPersister = mock {
        on { fullPathForFile(any(), any()) }.thenReturn("/missing/preview.jpg")
    }
    private val faviconManager: FaviconManager = mock()
    private val formatter: AddressDisplayFormatter = mock {
        on { getShortUrl(URL) }.thenReturn("example.com")
    }
    private var screenDrawsPreview = false
    private val screenPreview = ColorDrawable(Color.RED)
    private var ioDispatcher: CoroutineDispatcher = coroutineRule.testDispatcher
    private val binder = TabCardBinder(
        lifecycleOwner = lifecycleOwner,
        webViewPreviewPersister = persister,
        faviconManager = faviconManager,
        dispatchers = object : DispatcherProvider by coroutineRule.testDispatcherProvider {
            override fun io() = ioDispatcher
        },
        addressDisplayFormatter = formatter,
        drawPreview = { holder, _ ->
            if (screenDrawsPreview) holder.tabPreview?.setImageDrawable(screenPreview)
            screenDrawsPreview
        },
    )

    @Test
    fun `when a grid card is bound then it shows its title, favicon and preview`() = runTest {
        val holder = bind(card(), GRID)

        assertEquals("Title", holder.title.text())
        verifyFaviconLoaded(times = 1)
        verify(persister).fullPathForFile("1", "preview.jpg")
    }

    @Test
    fun `when the screen draws the preview then the saved one is not loaded`() {
        screenDrawsPreview = true

        bind(card(), GRID)

        verify(persister, never()).fullPathForFile(any(), any())
    }

    @Test
    fun `when a list card is bound then it shows the full or short address`() {
        binder.isFullUrlEnabled = true
        assertEquals(URL, bind(card(), LIST).url.text())

        binder.isFullUrlEnabled = false
        assertEquals("example.com", bind(card(), LIST).url.text())
        verify(persister, never()).fullPathForFile(any(), any())
    }

    @Test
    fun `when a tab has no address then the list card hides it and loads no favicon`() = runTest {
        val holder = bind(card(url = null), LIST)

        assertEquals(View.GONE, holder.url?.visibility)
        verify(faviconManager, never()).loadToViewFromLocalWithPlaceholder(any(), anyOrNull(), any(), anyOrNull())
    }

    @Test
    fun `when a tab is about blank then its preview is loaded and a site favicon is not`() = runTest {
        bind(card(isAboutBlank = true), GRID)

        verifyFaviconLoaded(times = 0)
        verify(persister).fullPathForFile("1", "preview.jpg")
    }

    @Test
    fun `when only the shown title reads about blank then the site favicon is loaded`() = runTest {
        bind(card(title = "about:blank"), GRID)

        verifyFaviconLoaded(times = 1)
    }

    @Test
    fun `when a card is recycled then its unfinished favicon load is cancelled`() = runTest {
        var cancelled = false
        whenever(faviconManager.loadToViewFromLocalWithPlaceholder(any(), any(), any(), anyOrNull())).doSuspendableAnswer {
            try {
                awaitCancellation()
            } finally {
                cancelled = true
            }
        }
        val holder = bind(card(), GRID)

        binder.recycle(holder)

        assertTrue(cancelled)
    }

    @Test
    fun `when a Duck_ai list card is bound then the chat title is under the Duck_ai label`() = runTest {
        val holder = bind(card(title = "Chat title"), DUCK_AI_LIST)

        assertEquals("Duck.ai", holder.title.text())
        assertEquals("Chat title", holder.url.text())
        assertEquals(CommonR.drawable.ic_duck_ai_color_24, holder.favicon.image())
        verifyFaviconLoaded(times = 0)
    }

    @Test
    fun `when a Duck_ai list card has no chat title then the line under the label stays visible`() {
        val holder = bind(card(title = ""), DUCK_AI_LIST)

        assertEquals("", holder.url.text())
        assertEquals(View.VISIBLE, holder.url?.visibility)
    }

    @Test
    fun `when a Duck_ai grid card is bound then it shows its title, the Duck_ai icon and the preview`() {
        val holder = bind(card(), DUCK_AI_GRID)

        assertEquals("Title", holder.title.text())
        assertEquals(CommonR.drawable.ic_duck_ai_color_24, holder.favicon.image())
        verify(persister).fullPathForFile("1", "preview.jpg")
    }

    @Test
    fun `when a tab is unread then every card shows the indicator`() {
        TabCardType.entries.forEach { type ->
            assertEquals(View.VISIBLE, bind(card(viewed = false), type).tabUnread.visibility)
            assertEquals(View.INVISIBLE, bind(card(viewed = true), type).tabUnread.visibility)
        }
    }

    @Test
    fun `when a card can be selected then it shows its state instead of close`() {
        TabCardType.entries.forEach { type ->
            val selected = bind(card(selection = Selectable(isSelected = true)), type)
            assertEquals(CommonR.drawable.ic_check_circle_accent_24, selected.selectionIndicator.image())
            assertEquals("Tab selected indicator", selected.selectionIndicator.contentDescription)
            assertEquals(View.VISIBLE, selected.selectionIndicator.visibility)
            assertEquals(View.GONE, selected.close.visibility)

            val unselected = bind(card(selection = Selectable(isSelected = false)), type)
            assertEquals(CommonR.drawable.ic_shape_circle_24, unselected.selectionIndicator.image())
            assertEquals("Tab not selected indicator", unselected.selectionIndicator.contentDescription)
        }
    }

    @Test
    fun `when a card can't be selected then it shows close`() {
        TabCardType.entries.forEach { type ->
            val holder = bind(card(), type)
            assertEquals(View.INVISIBLE, holder.selectionIndicator.visibility)
            assertEquals(View.VISIBLE, holder.close.visibility)
            assertTrue(holder.close.isClickable)
        }
    }

    @Test
    fun `when a card, its selection indicator or close is tapped then its listener is called`() {
        var clicks = 0
        var closes = 0
        val holder = TabCardViewHolder.create(FrameLayout(context), GRID)
        binder.bind(holder, card(), onClick = { clicks++ }, onClose = { closes++ })

        holder.rootView.performClick()
        holder.selectionIndicator.performClick()
        holder.close.performClick()

        assertEquals(2, clicks)
        assertEquals(1, closes)
    }

    @Test
    fun `when the address changes then only website cards reload the favicon`() = runTest {
        TabCardType.entries.forEach { type ->
            update(card(url = "https://old.com"), card(), type, TabCardDiffKeys.DIFF_KEY_URL)
        }

        verifyFaviconLoaded(times = 2)
    }

    @Test
    fun `when only the title changed then the address is left alone`() {
        val holder = update(card(url = "https://old.com", title = "Old"), card(title = "New"), LIST, TabCardDiffKeys.DIFF_KEY_TITLE)

        assertEquals("New", holder.title.text())
        assertEquals("https://old.com", holder.url.text())
    }

    @Test
    fun `when the preview changes then only grid cards load it`() {
        TabCardType.entries.forEach { type ->
            update(card(previewFile = "old.jpg"), card(previewFile = "new.jpg"), type, TabCardDiffKeys.DIFF_KEY_PREVIEW)
        }

        verify(persister, times(2)).fullPathForFile("1", "new.jpg")
    }

    @Test
    fun `when the screen draws the preview then a saved one still loading does not replace it`() {
        val savedPreview = File.createTempFile("preview", ".jpg")
        whenever(persister.fullPathForFile(any(), any())).thenReturn(savedPreview.path)
        ioDispatcher = StandardTestDispatcher(coroutineRule.testDispatcher.scheduler)
        val holder = bind(card(), GRID)

        screenDrawsPreview = true
        binder.update(holder, card(), Bundle().apply { putBoolean(TabCardDiffKeys.DIFF_KEY_PREVIEW, true) })
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

        assertSame(screenPreview, holder.tabPreview?.drawable)
    }

    @Test
    fun `when the address changes then the unfinished load of the old favicon is cancelled`() = runTest {
        var cancelled = false
        whenever(faviconManager.loadToViewFromLocalWithPlaceholder(any(), eq("https://old.com"), any(), anyOrNull())).doSuspendableAnswer {
            try {
                awaitCancellation()
            } finally {
                cancelled = true
            }
        }

        update(card(url = "https://old.com"), card(), LIST, TabCardDiffKeys.DIFF_KEY_URL)

        assertTrue(cancelled)
    }

    private fun bind(
        card: TabCard,
        type: TabCardType,
    ) = TabCardViewHolder.create(FrameLayout(context), type).also { binder.bind(it, card, onClick = {}, onClose = {}) }

    private fun update(
        old: TabCard,
        new: TabCard,
        type: TabCardType,
        key: String,
    ) = bind(old, type).also { binder.update(it, new, Bundle().apply { putBoolean(key, true) }) }

    private suspend fun verifyFaviconLoaded(times: Int) {
        verify(faviconManager, times(times)).loadToViewFromLocalWithPlaceholder(eq("1"), eq(URL), any(), anyOrNull())
    }

    private fun card(
        title: String = "Title",
        url: String? = URL,
        previewFile: String? = "preview.jpg",
        viewed: Boolean = true,
        isAboutBlank: Boolean = false,
        selection: TabCard.Selection = TabCard.Selection.None,
    ) = TabCard("1", title, url, previewFile, viewed, isAboutBlank, selection)

    private fun TextView?.text() = this?.text.toString()
    private fun ImageView.image() = shadowOf(drawable).createdFromResId

    private companion object {
        const val URL = "https://example.com/page"
    }
}
