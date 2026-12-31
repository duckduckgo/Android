/*
 * Copyright (c) 2018 DuckDuckGo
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

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.annotation.VisibleForTesting
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.doOnLayout
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.AsyncListDiffer
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.RecyclerView.Adapter
import androidx.recyclerview.widget.RecyclerView.ViewHolder
import com.bumptech.glide.Glide
import com.duckduckgo.app.browser.R
import com.duckduckgo.app.browser.databinding.ItemTabSwitcherAnimationInfoPanelBinding
import com.duckduckgo.app.browser.databinding.ItemTabSwitcherInactiveTabsBannerBinding
import com.duckduckgo.app.browser.favicon.FaviconManager
import com.duckduckgo.app.browser.tabpreview.WebViewPreviewPersister
import com.duckduckgo.app.browser.tabs.adapter.TabSwitcherItemDiffCallback
import com.duckduckgo.app.browser.tabs.adapter.TabSwitcherItemDiffCallback.Companion.DIFF_ALPHA
import com.duckduckgo.app.tabs.model.TabSwitcherData.LayoutType
import com.duckduckgo.app.tabs.model.TabSwitcherData.LayoutType.GRID
import com.duckduckgo.app.tabs.model.TabSwitcherData.LayoutType.LIST
import com.duckduckgo.app.tabs.model.isAboutBlank
import com.duckduckgo.app.tabs.ui.TabSwitcherAdapter.TabSwitcherViewHolder.Companion.DUCK_AI_GRID
import com.duckduckgo.app.tabs.ui.TabSwitcherAdapter.TabSwitcherViewHolder.Companion.DUCK_AI_LIST
import com.duckduckgo.app.tabs.ui.TabSwitcherAdapter.TabSwitcherViewHolder.Companion.GRID_TAB
import com.duckduckgo.app.tabs.ui.TabSwitcherAdapter.TabSwitcherViewHolder.Companion.INACTIVE_TABS_BANNER
import com.duckduckgo.app.tabs.ui.TabSwitcherAdapter.TabSwitcherViewHolder.Companion.LIST_TAB
import com.duckduckgo.app.tabs.ui.TabSwitcherAdapter.TabSwitcherViewHolder.Companion.RICH_DUCK_AI_GRID
import com.duckduckgo.app.tabs.ui.TabSwitcherAdapter.TabSwitcherViewHolder.Companion.SELECTABLE_DUCK_AI_GRID
import com.duckduckgo.app.tabs.ui.TabSwitcherAdapter.TabSwitcherViewHolder.Companion.SELECTABLE_DUCK_AI_LIST
import com.duckduckgo.app.tabs.ui.TabSwitcherAdapter.TabSwitcherViewHolder.Companion.SELECTABLE_RICH_DUCK_AI_GRID
import com.duckduckgo.app.tabs.ui.TabSwitcherAdapter.TabSwitcherViewHolder.Companion.TRACKER_ANIMATION_TILE_INFO_PANEL
import com.duckduckgo.app.tabs.ui.TabSwitcherItem.Tab
import com.duckduckgo.app.tabs.ui.TabSwitcherItem.Tab.DuckAiTab
import com.duckduckgo.app.tabs.ui.TabSwitcherItem.Tab.SelectableTab
import com.duckduckgo.app.tabs.ui.TabSwitcherItem.TrackersAnimationInfoPanel.Companion.ANIMATED_TILE_DEFAULT_ALPHA
import com.duckduckgo.app.tabs.ui.TabSwitcherItem.TrackersAnimationInfoPanel.Companion.ANIMATED_TILE_NO_REPLACE_ALPHA
import com.duckduckgo.browser.ui.tabs.card.TabCard
import com.duckduckgo.browser.ui.tabs.card.TabCardBinder
import com.duckduckgo.browser.ui.tabs.card.TabCardType
import com.duckduckgo.browser.ui.tabs.card.TabCardViewHolder
import com.duckduckgo.browser.ui.urldisplay.AddressDisplayFormatter
import com.duckduckgo.common.ui.isRebrandAreaEnabled
import com.duckduckgo.common.ui.view.alignToFirstLine
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.common.utils.swap
import com.duckduckgo.duckchat.api.tabswitcher.DuckAiTabGridItemCallbacks
import com.duckduckgo.duckchat.api.tabswitcher.DuckAiTabGridItemKey
import com.duckduckgo.duckchat.api.tabswitcher.DuckAiTabGridItemRenderer
import com.duckduckgo.duckchat.api.tabswitcher.DuckAiTabGridItemState
import com.duckduckgo.duckchat.api.tabswitcher.DuckAiTabGridItemState.Selection
import com.duckduckgo.duckchat.api.tabswitcher.DuckAiTabGridItemState.Selection.Selectable
import com.duckduckgo.duckchat.api.tabswitcher.DuckAiTabGridItemView
import com.duckduckgo.mobile.android.R as CommonR

class TabSwitcherAdapter(
    private val itemClickListener: TabSwitcherListener,
    private val webViewPreviewPersister: WebViewPreviewPersister,
    private val lifecycleOwner: LifecycleOwner,
    faviconManager: FaviconManager,
    dispatchers: DispatcherProvider,
    private val trackerCountAnimator: TrackerCountAnimator,
    addressDisplayFormatter: AddressDisplayFormatter,
    private val duckAiTabGridItemRenderer: DuckAiTabGridItemRenderer,
) : Adapter<ViewHolder>() {

    @Volatile
    private var isDragging: Boolean = false

    private val tabCardBinder = TabCardBinder(
        lifecycleOwner = lifecycleOwner,
        webViewPreviewPersister = webViewPreviewPersister,
        faviconManager = faviconManager,
        dispatchers = dispatchers,
        addressDisplayFormatter = addressDisplayFormatter,
        drawPreview = ::drawPreviewFromMemory,
    )

    var isFullUrlEnabled: Boolean by tabCardBinder::isFullUrlEnabled

    var crossfadeFirstPreview: Boolean by tabCardBinder::crossfadeFirstPreview

    private var layoutType: LayoutType = GRID
    private var onAnimationTileCloseClickListener: (() -> Unit)? = null

    private val differ = AsyncListDiffer(this, TabSwitcherItemDiffCallback(isDragging = { isDragging }))

    private var recyclerView: RecyclerView? = null
    private var previewInMemory: InMemoryPreview? = null
    private var hiddenPreviewTabId: String? = null

    init {
        setHasStableIds(true)
    }

    override fun getItemId(position: Int): Long {
        return differ.currentList[position].id.hashCode().toLong()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            GRID_TAB -> TabCardViewHolder.create(parent, TabCardType.GRID)
            LIST_TAB -> TabCardViewHolder.create(parent, TabCardType.LIST)
            DUCK_AI_GRID, SELECTABLE_DUCK_AI_GRID -> TabCardViewHolder.create(parent, TabCardType.DUCK_AI_GRID)
            DUCK_AI_LIST, SELECTABLE_DUCK_AI_LIST -> TabCardViewHolder.create(parent, TabCardType.DUCK_AI_LIST)
            RICH_DUCK_AI_GRID, SELECTABLE_RICH_DUCK_AI_GRID -> {
                TabSwitcherViewHolder.RichDuckAiGridViewHolder(duckAiTabGridItemRenderer.create(parent.context, lifecycleOwner.lifecycleScope))
            }
            TRACKER_ANIMATION_TILE_INFO_PANEL -> {
                val isRebrandEnabled = parent.context.isRebrandAreaEnabled(CommonR.attr.daxRebrandInfoPanels)
                val layout = if (isRebrandEnabled) {
                    R.layout.item_tab_switcher_animation_info_panel_rebrand
                } else {
                    R.layout.item_tab_switcher_animation_info_panel
                }
                val binding = ItemTabSwitcherAnimationInfoPanelBinding.bind(inflater.inflate(layout, parent, false))
                if (isRebrandEnabled) {
                    binding.infoPanelText.alignToFirstLine(binding.infoPanelAnimatedImage)
                }
                TabSwitcherViewHolder.TrackerAnimationInfoPanelViewHolder(binding)
            }
            INACTIVE_TABS_BANNER -> {
                TabSwitcherViewHolder.InactiveTabsBannerViewHolder(ItemTabSwitcherInactiveTabsBannerBinding.inflate(inflater, parent, false))
            }
            else -> throw IllegalArgumentException("Unknown viewType: $viewType")
        }
    }

    override fun getItemViewType(position: Int): Int =
        when (val item = differ.currentList[position]) {
            is DuckAiTab -> when {
                layoutType == GRID && item.isRichDuckAiCard -> RICH_DUCK_AI_GRID
                layoutType == GRID -> DUCK_AI_GRID
                else -> DUCK_AI_LIST
            }
            is SelectableTab -> when {
                item.isDuckAi && layoutType == GRID && item.isRichDuckAiCard -> SELECTABLE_RICH_DUCK_AI_GRID
                item.isDuckAi && layoutType == GRID -> SELECTABLE_DUCK_AI_GRID
                item.isDuckAi && layoutType == LIST -> SELECTABLE_DUCK_AI_LIST
                layoutType == GRID -> GRID_TAB
                else -> LIST_TAB
            }
            is Tab -> when (layoutType) {
                GRID -> GRID_TAB
                LIST -> LIST_TAB
            }
            is TabSwitcherItem.TrackersAnimationInfoPanel -> TRACKER_ANIMATION_TILE_INFO_PANEL
            is TabSwitcherItem.InactiveTabsBanner -> INACTIVE_TABS_BANNER
        }

    override fun getItemCount(): Int = differ.currentList.size

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        when (holder) {
            is TabCardViewHolder -> {
                bindTabCard(holder, differ.currentList[position] as Tab)
            }
            is TabSwitcherViewHolder.RichDuckAiGridViewHolder -> {
                bindRichDuckAiGridTab(holder, differ.currentList[position] as Tab)
            }
            is TabSwitcherViewHolder.TrackerAnimationInfoPanelViewHolder -> {
                val trackersAnimationInfoPanel = differ.currentList[position] as TabSwitcherItem.TrackersAnimationInfoPanel

                val stringRes = if (trackersAnimationInfoPanel.trackerCount == 1) {
                    R.string.trackerBlockedInTheLast7days
                } else {
                    R.string.trackersBlockedInTheLast7days
                }

                trackerCountAnimator.animateTrackersBlockedCountView(
                    context = holder.binding.root.context,
                    stringRes = stringRes,
                    totalTrackerCount = trackersAnimationInfoPanel.trackerCount,
                    trackerTextView = holder.binding.infoPanelText,
                )
                holder.binding.root.setOnClickListener {
                    onAnimationTileCloseClickListener?.invoke()
                }
            }
            is TabSwitcherViewHolder.InactiveTabsBannerViewHolder -> {
                val banner = differ.currentList[position] as TabSwitcherItem.InactiveTabsBanner
                holder.bind(banner)
                holder.itemView.setOnClickListener { itemClickListener.onInactiveTabsBannerClicked() }
                holder.itemView.setOnLongClickListener {
                    itemClickListener.onInactiveTabsBannerLongClicked(it, banner)
                    true
                }
            }
            else -> throw IllegalArgumentException("Unknown ViewHolder type: $holder")
        }
    }

    @VisibleForTesting
    fun createCloseClickListener(
        bindingAdapterPosition: () -> Int,
        tabSwitcherListener: TabSwitcherListener,
    ): View.OnClickListener {
        return View.OnClickListener {
            val position = bindingAdapterPosition()
            if (position != RecyclerView.NO_POSITION) {
                tabSwitcherListener.onTabDeleted(position = position, deletedBySwipe = false)
            }
        }
    }

    private fun bindTabCard(holder: TabCardViewHolder, tab: Tab) {
        tabCardBinder.bind(
            holder = holder,
            card = tab.toCard(holder.type),
            onClick = {
                if (!isDragging) {
                    itemClickListener.onTabSelected(tab.id)
                }
            },
            onClose = createCloseClickListener(
                bindingAdapterPosition = { holder.bindingAdapterPosition },
                tabSwitcherListener = itemClickListener,
            ),
        )
        if (holder.type == TabCardType.GRID) {
            holder.tabPreview?.alpha = if (tab.id == hiddenPreviewTabId) 0f else 1f
        }
    }

    private fun Tab.toCard(type: TabCardType) = TabCard(
        tabId = id,
        title = if (type == TabCardType.DUCK_AI_LIST) tabEntity.title.orEmpty() else title,
        url = tabEntity.url,
        previewFile = tabEntity.tabPreviewFile,
        viewed = tabEntity.viewed,
        isAboutBlank = tabEntity.isAboutBlank,
        selection = if (this is SelectableTab) TabCard.Selection.Selectable(isSelected) else TabCard.Selection.None,
    )

    private fun bindRichDuckAiGridTab(holder: TabSwitcherViewHolder.RichDuckAiGridViewHolder, tab: Tab) {
        holder.item.bind(
            key = DuckAiTabGridItemKey(tabId = tab.id, url = tab.tabEntity.url),
            state = DuckAiTabGridItemState(
                isUnread = !tab.tabEntity.viewed,
                selection = if (tab is SelectableTab) Selectable(tab.isSelected) else Selection.None,
                title = tab.title,
                screenshotPath = tab.tabEntity.tabPreviewFile?.let { webViewPreviewPersister.fullPathForFile(tab.id, it) },
            ),
            callbacks = object : DuckAiTabGridItemCallbacks {
                override fun onClick() {
                    if (!isDragging) {
                        itemClickListener.onTabSelected(tab.id)
                    }
                }

                override fun onClose() {
                    val position = holder.bindingAdapterPosition
                    if (position != RecyclerView.NO_POSITION) {
                        itemClickListener.onTabDeleted(position = position, deletedBySwipe = false)
                    }
                }
            },
        )
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int, payloads: MutableList<Any>) {
        if (payloads.isEmpty()) {
            onBindViewHolder(holder, position)
            return
        }

        when (holder) {
            is TabCardViewHolder -> {
                val card = (differ.currentList[position] as Tab).toCard(holder.type)
                payloads.forEach { tabCardBinder.update(holder, card, it as Bundle) }
            }
            is TabSwitcherViewHolder.RichDuckAiGridViewHolder -> bindRichDuckAiGridTab(holder, differ.currentList[position] as Tab)
            is TabSwitcherViewHolder.TrackerAnimationInfoPanelViewHolder, is TabSwitcherViewHolder.InactiveTabsBannerViewHolder -> {
                for (payload in payloads) {
                    val bundle = payload as Bundle
                    holder.itemView.alpha = bundle.getFloat(DIFF_ALPHA, ANIMATED_TILE_DEFAULT_ALPHA)
                }
            }
        }
    }

    private fun drawPreviewFromMemory(holder: TabCardViewHolder, card: TabCard): Boolean {
        val tabPreview = holder.tabPreview ?: return false
        val inMemory = previewInMemory?.takeIf { it.tabId == card.tabId && holder.type == TabCardType.GRID } ?: return false
        Glide.with(tabPreview.context).clear(tabPreview)
        tabPreview.doOnLayout { view ->
            if (previewInMemory !== inMemory) return@doOnLayout
            val fitted = inMemory.fittedTo(view.width, view.height)
            if (fitted == null) {
                dropPreviewFromMemory(inMemory.tabId)
                return@doOnLayout
            }
            tabPreview.setImageDrawable(fitted.toDrawable(tabPreview.resources))
        }
        return true
    }

    fun showPreviewFromMemory(
        tabId: String,
        preview: (width: Int, height: Int) -> Bitmap,
    ) {
        previewInMemory = InMemoryPreview(tabId, preview)
    }

    fun releasePreviewSource() {
        val preview = previewInMemory ?: return
        preview.source = null
        if (preview.fitted == null) dropPreviewFromMemory(preview.tabId)
    }

    private fun dropPreviewFromMemory(tabId: String) {
        previewInMemory = null
        val position = getAdapterPositionForTab(tabId).takeIf { it != RecyclerView.NO_POSITION } ?: return
        recyclerView?.post { notifyItemChanged(position) } ?: notifyItemChanged(position)
    }

    fun setPreviewHidden(
        tabId: String,
        hidden: Boolean,
    ) {
        hiddenPreviewTabId = if (hidden) tabId else hiddenPreviewTabId.takeIf { it != tabId }
        val holder = recyclerView?.findViewHolderForItemId(tabId.hashCode().toLong()) as? TabCardViewHolder
        holder?.takeIf { it.type == TabCardType.GRID }?.tabPreview?.alpha = if (hidden) 0f else 1f
    }

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        super.onAttachedToRecyclerView(recyclerView)
        this.recyclerView = recyclerView
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        super.onDetachedFromRecyclerView(recyclerView)
        this.recyclerView = null
    }

    private class InMemoryPreview(
        val tabId: String,
        var source: ((width: Int, height: Int) -> Bitmap)?,
    ) {
        var fitted: Bitmap? = null

        fun fittedTo(width: Int, height: Int): Bitmap? =
            fitted?.takeIf { it.width == width && it.height == height }
                ?: source?.invoke(width, height)?.also { fitted = it }
    }

    override fun onViewRecycled(holder: ViewHolder) {
        if (holder is TabCardViewHolder) {
            tabCardBinder.recycle(holder)
        }
    }

    private fun updateHeaderAlpha(alpha: Float) {
        differ.currentList.forEachIndexed { position, item ->
            if (item !is Tab) {
                notifyItemChanged(position, Bundle().apply { putFloat(DIFF_ALPHA, alpha) })
            }
        }
    }

    fun updateData(updatedList: List<TabSwitcherItem>, onDataUpdated: Runnable? = null) {
        differ.submitList(updatedList, onDataUpdated)
    }

    fun getTabSwitcherItem(position: Int): TabSwitcherItem? = differ.currentList.getOrNull(position)

    val inactiveTabsBannerPosition: Int
        get() = differ.currentList.indexOfFirst { it is TabSwitcherItem.InactiveTabsBanner }

    fun getAdapterPositionForTab(tabId: String?): Int = differ.currentList.indexOfFirst {
        it is Tab && it.tabEntity.tabId == tabId
    }

    fun onDraggingStarted() {
        isDragging = true
        updateHeaderAlpha(ANIMATED_TILE_NO_REPLACE_ALPHA)
    }

    fun onDraggingFinished() {
        isDragging = false
        updateHeaderAlpha(ANIMATED_TILE_DEFAULT_ALPHA)
    }

    fun onTabMoved(from: Int, to: Int) {
        updateData(differ.currentList.swap(from, to))
    }

    @SuppressLint("NotifyDataSetChanged")
    fun onLayoutTypeChanged(layoutType: LayoutType) {
        this.layoutType = layoutType
        notifyDataSetChanged()
    }

    fun setAnimationTileCloseClickListener(onClick: () -> Unit) {
        onAnimationTileCloseClickListener = onClick
    }

    sealed class TabSwitcherViewHolder(rootView: View) : ViewHolder(rootView) {

        companion object {
            const val GRID_TAB = 0
            const val LIST_TAB = 1
            const val TRACKER_ANIMATION_TILE_INFO_PANEL = 2
            const val DUCK_AI_GRID = 3
            const val DUCK_AI_LIST = 4
            const val SELECTABLE_DUCK_AI_GRID = 5
            const val SELECTABLE_DUCK_AI_LIST = 6
            const val RICH_DUCK_AI_GRID = 7
            const val SELECTABLE_RICH_DUCK_AI_GRID = 8
            const val INACTIVE_TABS_BANNER = 9
        }

        data class TrackerAnimationInfoPanelViewHolder(
            val binding: ItemTabSwitcherAnimationInfoPanelBinding,
        ) : TabSwitcherViewHolder(binding.root)

        class InactiveTabsBannerViewHolder(
            private val binding: ItemTabSwitcherInactiveTabsBannerBinding,
        ) : TabSwitcherViewHolder(binding.root) {
            var banner: TabSwitcherItem.InactiveTabsBanner? = null
                private set
            var swipeStartBanner: TabSwitcherItem.InactiveTabsBanner? = null

            fun bind(banner: TabSwitcherItem.InactiveTabsBanner) {
                this.banner = banner
                itemView.translationX = 0f
                itemView.alpha = 1f
                val resources = binding.root.resources
                binding.inactiveTabsTitle.text = resources.getQuantityString(R.plurals.inactiveTabsBannerTitle, banner.count, banner.count)
                binding.inactiveTabsSubtitle.text = resources.getString(R.string.inactiveTabsBannerSubtitle, banner.days)
            }
        }

        class RichDuckAiGridViewHolder(
            val item: DuckAiTabGridItemView,
        ) : TabSwitcherViewHolder(item.view)
    }
}
