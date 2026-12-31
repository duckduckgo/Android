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

import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.os.Bundle
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.duckduckgo.app.browser.databinding.ItemTabSwitcherInactiveTabsBannerBinding
import com.duckduckgo.app.browser.favicon.FaviconManager
import com.duckduckgo.app.browser.tabpreview.WebViewPreviewPersister
import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.app.tabs.model.TabSwitcherData.LayoutType.GRID
import com.duckduckgo.app.tabs.model.TabSwitcherData.LayoutType.LIST
import com.duckduckgo.app.tabs.ui.TabSwitcherAdapter.TabSwitcherViewHolder.Companion.DUCK_AI_GRID
import com.duckduckgo.app.tabs.ui.TabSwitcherAdapter.TabSwitcherViewHolder.Companion.DUCK_AI_LIST
import com.duckduckgo.app.tabs.ui.TabSwitcherAdapter.TabSwitcherViewHolder.Companion.GRID_TAB
import com.duckduckgo.app.tabs.ui.TabSwitcherAdapter.TabSwitcherViewHolder.Companion.INACTIVE_TABS_BANNER
import com.duckduckgo.app.tabs.ui.TabSwitcherAdapter.TabSwitcherViewHolder.Companion.LIST_TAB
import com.duckduckgo.app.tabs.ui.TabSwitcherAdapter.TabSwitcherViewHolder.Companion.RICH_DUCK_AI_GRID
import com.duckduckgo.app.tabs.ui.TabSwitcherAdapter.TabSwitcherViewHolder.Companion.SELECTABLE_DUCK_AI_GRID
import com.duckduckgo.app.tabs.ui.TabSwitcherAdapter.TabSwitcherViewHolder.Companion.SELECTABLE_DUCK_AI_LIST
import com.duckduckgo.app.tabs.ui.TabSwitcherAdapter.TabSwitcherViewHolder.Companion.SELECTABLE_RICH_DUCK_AI_GRID
import com.duckduckgo.app.tabs.ui.TabSwitcherAdapter.TabSwitcherViewHolder.InactiveTabsBannerViewHolder
import com.duckduckgo.app.tabs.ui.TabSwitcherItem.InactiveTabsBanner
import com.duckduckgo.app.tabs.ui.TabSwitcherItem.Tab.DuckAiTab
import com.duckduckgo.app.tabs.ui.TabSwitcherItem.Tab.NormalTab
import com.duckduckgo.app.tabs.ui.TabSwitcherItem.Tab.SelectableTab
import com.duckduckgo.browser.ui.tabs.card.TabCardDiffKeys.DIFF_KEY_TITLE
import com.duckduckgo.browser.ui.tabs.card.TabCardType
import com.duckduckgo.browser.ui.tabs.card.TabCardViewHolder
import com.duckduckgo.browser.ui.urldisplay.AddressDisplayFormatter
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.ui.view.text.DaxTextView
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.duckchat.api.tabswitcher.DuckAiTabGridItemKey
import com.duckduckgo.duckchat.api.tabswitcher.DuckAiTabGridItemRenderer
import com.duckduckgo.duckchat.api.tabswitcher.DuckAiTabGridItemState
import com.duckduckgo.duckchat.api.tabswitcher.DuckAiTabGridItemView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class TabSwitcherAdapterTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val itemClickListener: TabSwitcherListener = mock()
    private val webViewPreviewPersister: WebViewPreviewPersister = mock()
    private val lifecycleOwner: LifecycleOwner = mock()
    private val faviconManager: FaviconManager = mock()
    private val dispatchers: DispatcherProvider = mock()
    private val trackerCountAnimator: TrackerCountAnimator = mock()
    private val addressDisplayFormatter: AddressDisplayFormatter = mock()
    private val duckAiTabGridItemView: DuckAiTabGridItemView = mock()
    private val duckAiTabGridItemRenderer: DuckAiTabGridItemRenderer = mock()

    private lateinit var adapter: TabSwitcherAdapter

    @Before
    fun setup() {
        adapter = TabSwitcherAdapter(
            itemClickListener = itemClickListener,
            webViewPreviewPersister = webViewPreviewPersister,
            lifecycleOwner = lifecycleOwner,
            faviconManager = faviconManager,
            dispatchers = dispatchers,
            trackerCountAnimator = trackerCountAnimator,
            addressDisplayFormatter = addressDisplayFormatter,
            duckAiTabGridItemRenderer = duckAiTabGridItemRenderer,
        )
    }

    // --- DuckAiTab routing ---

    @Test
    fun `DuckAiTab in grid mode returns DUCK_AI_GRID`() {
        val entity = TabEntity("1", url = "https://duck.ai/chat", position = 0)
        adapter.updateData(listOf(DuckAiTab(entity, isActive = false)))
        adapter.onLayoutTypeChanged(GRID)
        assertEquals(DUCK_AI_GRID, adapter.getItemViewType(0))
    }

    @Test
    fun `DuckAiTab in list mode returns DUCK_AI_LIST`() {
        val entity = TabEntity("1", url = "https://duck.ai/chat", position = 0)
        adapter.updateData(listOf(DuckAiTab(entity, isActive = false)))
        adapter.onLayoutTypeChanged(LIST)
        assertEquals(DUCK_AI_LIST, adapter.getItemViewType(0))
    }

    // --- SelectableTab with duck.ai URL routing ---

    @Test
    fun `SelectableTab with duck ai flag in grid mode returns SELECTABLE_DUCK_AI_GRID`() {
        val entity = TabEntity("1", url = "https://duck.ai/chat", position = 0)
        adapter.updateData(listOf(SelectableTab(entity, isSelected = false, isDuckAi = true)))
        adapter.onLayoutTypeChanged(GRID)
        assertEquals(SELECTABLE_DUCK_AI_GRID, adapter.getItemViewType(0))
    }

    @Test
    fun `SelectableTab with duck ai flag in list mode returns SELECTABLE_DUCK_AI_LIST`() {
        val entity = TabEntity("1", url = "https://duck.ai/chat", position = 0)
        adapter.updateData(listOf(SelectableTab(entity, isSelected = false, isDuckAi = true)))
        adapter.onLayoutTypeChanged(LIST)
        assertEquals(SELECTABLE_DUCK_AI_LIST, adapter.getItemViewType(0))
    }

    @Test
    fun `SelectableTab without duck ai flag in grid mode returns GRID_TAB`() {
        val entity = TabEntity("1", url = "https://example.com", position = 0)
        adapter.updateData(listOf(SelectableTab(entity, isSelected = false, isDuckAi = false)))
        adapter.onLayoutTypeChanged(GRID)
        assertEquals(GRID_TAB, adapter.getItemViewType(0))
    }

    @Test
    fun `SelectableTab without duck ai flag in list mode returns LIST_TAB`() {
        val entity = TabEntity("1", url = "https://example.com", position = 0)
        adapter.updateData(listOf(SelectableTab(entity, isSelected = false, isDuckAi = false)))
        adapter.onLayoutTypeChanged(LIST)
        assertEquals(LIST_TAB, adapter.getItemViewType(0))
    }

    // --- Rich Duck.ai grid card routing ---

    @Test
    fun `DuckAiTab as rich card in grid mode returns RICH_DUCK_AI_GRID`() {
        val entity = TabEntity("1", url = "https://duck.ai/chat", position = 0)
        adapter.updateData(listOf(DuckAiTab(entity, isActive = false, isRichDuckAiCard = true)))
        adapter.onLayoutTypeChanged(GRID)
        assertEquals(RICH_DUCK_AI_GRID, adapter.getItemViewType(0))
    }

    @Test
    fun `DuckAiTab as rich card in list mode ignores rich card and returns DUCK_AI_LIST`() {
        val entity = TabEntity("1", url = "https://duck.ai/chat", position = 0)
        adapter.updateData(listOf(DuckAiTab(entity, isActive = false, isRichDuckAiCard = true)))
        adapter.onLayoutTypeChanged(LIST)
        assertEquals(DUCK_AI_LIST, adapter.getItemViewType(0))
    }

    @Test
    fun `SelectableTab with duck ai flag as rich card in grid mode returns SELECTABLE_RICH_DUCK_AI_GRID`() {
        val entity = TabEntity("1", url = "https://duck.ai/chat", position = 0)
        adapter.updateData(
            listOf(SelectableTab(entity, isSelected = false, isDuckAi = true, isRichDuckAiCard = true)),
        )
        adapter.onLayoutTypeChanged(GRID)
        assertEquals(SELECTABLE_RICH_DUCK_AI_GRID, adapter.getItemViewType(0))
    }

    @Test
    fun `SelectableTab with duck ai flag as rich card in list mode ignores rich card and returns SELECTABLE_DUCK_AI_LIST`() {
        val entity = TabEntity("1", url = "https://duck.ai/chat", position = 0)
        adapter.updateData(
            listOf(SelectableTab(entity, isSelected = false, isDuckAi = true, isRichDuckAiCard = true)),
        )
        adapter.onLayoutTypeChanged(LIST)
        assertEquals(SELECTABLE_DUCK_AI_LIST, adapter.getItemViewType(0))
    }

    @Test
    fun `rich card is bound with its tab key and the host title and screenshot`() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        whenever(duckAiTabGridItemView.view).thenReturn(FrameLayout(context))
        whenever(lifecycleOwner.lifecycle).thenReturn(LifecycleRegistry(lifecycleOwner))
        whenever(duckAiTabGridItemRenderer.create(any(), any())).thenReturn(duckAiTabGridItemView)
        whenever(webViewPreviewPersister.fullPathForFile("1", "preview.jpg")).thenReturn("/previews/1/preview.jpg")
        val entity = TabEntity("1", url = "https://duck.ai/?chatID=abc", position = 0, tabPreviewFile = "preview.jpg", viewed = false)
        adapter.updateData(listOf(DuckAiTab(entity, isActive = false, title = "Host title", isRichDuckAiCard = true)))
        adapter.onLayoutTypeChanged(GRID)

        val holder = adapter.onCreateViewHolder(FrameLayout(context), RICH_DUCK_AI_GRID)
        adapter.onBindViewHolder(holder, 0)

        verify(duckAiTabGridItemView).bind(
            key = eq(DuckAiTabGridItemKey(tabId = "1", url = "https://duck.ai/?chatID=abc")),
            state = eq(
                DuckAiTabGridItemState(
                    isUnread = true,
                    selection = DuckAiTabGridItemState.Selection.None,
                    title = "Host title",
                    screenshotPath = "/previews/1/preview.jpg",
                ),
            ),
            callbacks = any(),
        )
    }

    // --- NormalTab routing unchanged ---

    @Test
    fun `NormalTab in grid mode returns GRID_TAB`() {
        val entity = TabEntity("1", url = "https://example.com", position = 0)
        adapter.updateData(listOf(NormalTab(entity = entity, isActive = false)))
        adapter.onLayoutTypeChanged(GRID)
        assertEquals(GRID_TAB, adapter.getItemViewType(0))
    }

    @Test
    fun `NormalTab in list mode returns LIST_TAB`() {
        val entity = TabEntity("1", url = "https://example.com", position = 0)
        adapter.updateData(listOf(NormalTab(entity = entity, isActive = false)))
        adapter.onLayoutTypeChanged(LIST)
        assertEquals(LIST_TAB, adapter.getItemViewType(0))
    }

    // --- Title rendering on payload-based bind (regression: stale title kept after URL changed) ---

    @Test
    fun `payload with title change writes resolved tab title instead of leaving stale text`() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val entity = TabEntity(tabId = "1", url = "https://clicks.easyjet.com/redirect", title = null, position = 0)
        adapter.updateData(listOf(NormalTab(entity = entity, isActive = false, title = "clicks.easyjet.com")))
        adapter.onLayoutTypeChanged(LIST)

        val holder = listHolderWithStaleTitle(context, staleTitle = "How can we help? | Huel ES")

        val payload = Bundle().apply { putString(DIFF_KEY_TITLE, null) }

        adapter.onBindViewHolder(holder, 0, mutableListOf(payload))

        assertEquals("clicks.easyjet.com", holder.title.text.toString())
    }

    @Test
    fun `payload with non-null title still updates TextView`() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val entity = TabEntity(tabId = "1", url = "https://example.com", title = "Fresh Title", position = 0)
        adapter.updateData(listOf(NormalTab(entity = entity, isActive = false, title = "Fresh Title")))
        adapter.onLayoutTypeChanged(LIST)

        val holder = listHolderWithStaleTitle(context, staleTitle = "Old Title")

        val payload = Bundle().apply { putString(DIFF_KEY_TITLE, "Fresh Title") }

        adapter.onBindViewHolder(holder, 0, mutableListOf(payload))

        assertEquals("Fresh Title", holder.title.text.toString())
    }

    private fun listHolderWithStaleTitle(
        context: Context,
        staleTitle: String,
    ): TabCardViewHolder {
        val titleView = TextView(context).apply { text = staleTitle }
        return TabCardViewHolder(
            type = TabCardType.LIST,
            rootView = FrameLayout(context),
            favicon = ImageView(context),
            title = titleView,
            close = ImageView(context),
            tabUnread = ImageView(context),
            selectionIndicator = ImageView(context),
            url = TextView(context),
        )
    }

    @Test
    fun whenPreviewIsInMemoryThenCardShowsItWithoutLoadingTheFile() {
        val preview = Bitmap.createBitmap(480, 445, Bitmap.Config.ARGB_8888)
        var requested: Pair<Int, Int>? = null
        val holder = boundGridCard {
            adapter.showPreviewFromMemory("1") { width, height -> preview.also { requested = width to height } }
        }

        assertSame(preview, (holder.tabPreview!!.drawable as BitmapDrawable).bitmap)
        assertEquals(480 to 445, requested)
        verify(webViewPreviewPersister, never()).fullPathForFile(any(), any())
    }

    @Test
    fun whenPreviewSourceReleasedThenReboundCardKeepsTheFittedPreview() {
        val preview = Bitmap.createBitmap(480, 445, Bitmap.Config.ARGB_8888)
        var sourceCalls = 0
        val holder = boundGridCard {
            adapter.showPreviewFromMemory("1") { _, _ -> preview.also { sourceCalls++ } }
        }

        adapter.releasePreviewSource()
        adapter.onBindViewHolder(holder, 0)

        assertSame(preview, (holder.tabPreview!!.drawable as BitmapDrawable).bitmap)
        assertEquals(1, sourceCalls)
        verify(webViewPreviewPersister, never()).fullPathForFile(any(), any())
    }

    @Test
    fun whenPreviewSourceReleasedAndCardSizeChangesThenCardLoadsTheSavedFile() {
        val preview = Bitmap.createBitmap(480, 445, Bitmap.Config.ARGB_8888)
        val holder = boundGridCard { adapter.showPreviewFromMemory("1") { _, _ -> preview } }

        adapter.releasePreviewSource()
        holder.tabPreview!!.layout(0, 0, 300, 445)
        adapter.onBindViewHolder(holder, 0)
        adapter.onBindViewHolder(holder, 0)

        verify(webViewPreviewPersister).fullPathForFile(eq("1"), eq("preview.jpg"))
    }

    @Test
    fun whenPreviewHiddenThenReboundCardStaysHidden() {
        val holder = boundGridCard { adapter.setPreviewHidden("1", hidden = true) }
        assertEquals(0f, holder.tabPreview!!.alpha)

        adapter.onBindViewHolder(holder, 0)
        assertEquals(0f, holder.tabPreview!!.alpha)

        adapter.setPreviewHidden("1", hidden = false)
        adapter.onBindViewHolder(holder, 0)
        assertEquals(1f, holder.tabPreview!!.alpha)
    }

    @Test
    fun whenInactiveTabsBannerThenItHasItsOwnViewTypeInBothLayouts() {
        adapter.updateData(listOf(InactiveTabsBanner(setOf("1", "2"), days = 21)))

        adapter.onLayoutTypeChanged(GRID)
        assertEquals(INACTIVE_TABS_BANNER, adapter.getItemViewType(0))
        adapter.onLayoutTypeChanged(LIST)
        assertEquals(INACTIVE_TABS_BANNER, adapter.getItemViewType(0))
    }

    @Test
    fun whenInactiveTabsBannerTouchedThenItCanBeSwipedButNotDragged() {
        val touchHelper = TabTouchHelper(
            numberGridColumns = 2,
            touchSlop = 0,
            onTabSwiped = {},
            onInactiveTabsSwiped = {},
            onTabMoved = { _, _ -> },
            onTabDraggingStarted = {},
            onTabLongPressed = { false },
            onTabDragged = {},
            onTabDraggingFinished = {},
        )

        val banner = mock<InactiveTabsBannerViewHolder>()
        assertEquals(
            ItemTouchHelper.Callback.makeMovementFlags(0, ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT),
            touchHelper.getMovementFlags(mock(), banner),
        )
        assertNotEquals(0, touchHelper.getMovementFlags(mock(), mock<TabCardViewHolder>()))
        touchHelper.mode = TabSwitcherViewModel.ViewState.Mode.Selection()
        assertEquals(0, touchHelper.getMovementFlags(mock(), banner))
    }

    @Test
    fun whenInactiveTabsBannerLongPressedThenOnlyTheLongPressIsReportedWithTheBanner() {
        val banner = boundInactiveTabsBanner()
        val onLongClick = argumentCaptor<View.OnLongClickListener>()
        verify(banner).setOnLongClickListener(onLongClick.capture())

        val isHandled = onLongClick.firstValue.onLongClick(banner)

        assertTrue("Otherwise lifting the finger also counts as a tap", isHandled)
        verify(itemClickListener).onInactiveTabsBannerLongClicked(banner, InactiveTabsBanner(setOf("1", "2"), days = 21))
        verify(itemClickListener, never()).onInactiveTabsBannerClicked()
    }

    @Test
    fun whenInactiveTabsBannerTappedThenOnlyTheTapIsReported() {
        val banner = boundInactiveTabsBanner()
        val onClick = argumentCaptor<View.OnClickListener>()
        verify(banner).setOnClickListener(onClick.capture())

        onClick.firstValue.onClick(banner)

        verify(itemClickListener).onInactiveTabsBannerClicked()
        verify(itemClickListener, never()).onInactiveTabsBannerLongClicked(any(), any())
    }

    // The layout can't be inflated, because these tests run without the app's resources.
    private fun boundInactiveTabsBanner(): LinearLayout {
        val label: DaxTextView = mock()
        val content: View = mock { on { findViewById<View>(any()) } doReturn label }
        val resources: Resources = mock {
            on { getQuantityString(any(), any(), any()) } doReturn "2 Inactive Tabs"
            on { getString(any(), any()) } doReturn "Last used 21+ days ago"
        }
        val banner: LinearLayout = mock {
            on { childCount } doReturn 1
            on { getChildAt(0) } doReturn content
            on { this.resources } doReturn resources
        }
        adapter.updateData(listOf(InactiveTabsBanner(setOf("1", "2"), days = 21)))
        adapter.onBindViewHolder(InactiveTabsBannerViewHolder(ItemTabSwitcherInactiveTabsBannerBinding.bind(banner)), 0)
        return banner
    }

    private fun boundGridCard(before: () -> Unit): TabCardViewHolder {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        whenever(lifecycleOwner.lifecycle).thenReturn(LifecycleRegistry(lifecycleOwner))
        whenever(dispatchers.io()).thenReturn(coroutineRule.testDispatcher)
        whenever(webViewPreviewPersister.fullPathForFile(any(), any())).thenReturn("/missing/preview.jpg")
        val entity = TabEntity("1", url = "https://example.com", position = 0, tabPreviewFile = "preview.jpg")
        adapter.updateData(listOf(NormalTab(entity, isActive = true)))
        adapter.onLayoutTypeChanged(GRID)
        before()
        val card = FrameLayout(context)
        val close = ImageView(context).also { card.addView(it) }
        val holder = TabCardViewHolder(
            type = TabCardType.GRID,
            rootView = card,
            favicon = ImageView(context),
            title = TextView(context),
            close = close,
            tabUnread = ImageView(context),
            selectionIndicator = ImageView(context),
            tabPreview = ImageView(context).also { it.layout(0, 0, 480, 445) },
        )
        adapter.onBindViewHolder(holder, 0)
        return holder
    }
}
