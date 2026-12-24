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

import android.content.Context
import android.graphics.Bitmap
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import androidx.annotation.AttrRes
import androidx.core.view.isVisible
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.bumptech.glide.RequestManager
import com.bumptech.glide.load.Transformation
import com.bumptech.glide.load.engine.Resource
import com.bumptech.glide.load.resource.bitmap.RoundedCorners
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions
import com.duckduckgo.app.browser.favicon.FaviconManager
import com.duckduckgo.app.browser.tabpreview.WebViewPreviewPersister
import com.duckduckgo.browser.ui.R
import com.duckduckgo.browser.ui.tabs.card.TabCardDiffKeys.DIFF_KEY_PREVIEW
import com.duckduckgo.browser.ui.tabs.card.TabCardDiffKeys.DIFF_KEY_SELECTION
import com.duckduckgo.browser.ui.tabs.card.TabCardDiffKeys.DIFF_KEY_TITLE
import com.duckduckgo.browser.ui.tabs.card.TabCardDiffKeys.DIFF_KEY_URL
import com.duckduckgo.browser.ui.tabs.card.TabCardDiffKeys.DIFF_KEY_VIEWED
import com.duckduckgo.browser.ui.urldisplay.AddressDisplayFormatter
import com.duckduckgo.common.ui.view.gone
import com.duckduckgo.common.ui.view.hide
import com.duckduckgo.common.ui.view.show
import com.duckduckgo.common.utils.DispatcherProvider
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import logcat.LogPriority.ERROR
import logcat.LogPriority.VERBOSE
import logcat.logcat
import java.io.File
import java.security.MessageDigest
import com.duckduckgo.mobile.android.R as CommonR

/**
 * Draws a [TabCard] into a [TabCardViewHolder], loading its favicon and preview.
 *
 * @param drawPreview lets the screen draw a card's preview itself. When it returns true, the saved preview isn't loaded.
 */
class TabCardBinder(
    private val lifecycleOwner: LifecycleOwner,
    private val webViewPreviewPersister: WebViewPreviewPersister,
    private val faviconManager: FaviconManager,
    private val dispatchers: DispatcherProvider,
    private val addressDisplayFormatter: AddressDisplayFormatter,
    private val drawPreview: (TabCardViewHolder, TabCard) -> Boolean = { _, _ -> false },
) {

    @Volatile
    var isFullUrlEnabled: Boolean = true

    var crossfadeFirstPreview: Boolean = true

    fun bind(
        holder: TabCardViewHolder,
        card: TabCard,
        onClick: View.OnClickListener,
        onClose: View.OnClickListener,
    ) {
        holder.cancelLoadJobs()
        if (holder.type == TabCardType.DUCK_AI_LIST) {
            holder.title.setText(R.string.duck_ai_tab_label)
        }
        bindTitle(holder, card)
        bindUrl(holder, card)
        updateUnreadIndicator(holder, card)
        loadFavicon(holder, card, Glide.with(holder.rootView.context))
        loadPreview(holder, card, Glide.with(holder.rootView.context))
        bindSelection(holder, card)
        holder.rootView.setOnClickListener(onClick)
        holder.selectionIndicator.setOnClickListener(onClick)
        holder.close.setOnClickListener(onClose)
    }

    /**
     * Updates only what changed.
     *
     * @param payload has a key from [TabCardDiffKeys] for each change.
     */
    fun update(
        holder: TabCardViewHolder,
        card: TabCard,
        payload: Bundle,
    ) {
        logcat(VERBOSE) { "${payload.keySet()} changed - Need an update for ${card.tabId}" }

        if (payload.containsKey(DIFF_KEY_PREVIEW)) {
            loadPreview(holder, card, Glide.with(holder.rootView))
        }
        if (payload.containsKey(DIFF_KEY_URL)) {
            bindUrl(holder, card)
            loadFavicon(holder, card, Glide.with(holder.rootView))
        }
        if (payload.containsKey(DIFF_KEY_TITLE)) {
            bindTitle(holder, card)
        }
        if (payload.containsKey(DIFF_KEY_SELECTION)) {
            bindSelection(holder, card)
        }
        if (payload.containsKey(DIFF_KEY_VIEWED)) {
            updateUnreadIndicator(holder, card)
        }
    }

    fun recycle(holder: TabCardViewHolder) {
        holder.cancelLoadJobs()
        val glide = Glide.with(holder.rootView.context.applicationContext)
        holder.tabPreview?.let { glide.clear(it) }
        if (!holder.type.isDuckAi) {
            glide.clear(holder.favicon)
        }
    }

    private fun bindTitle(
        holder: TabCardViewHolder,
        card: TabCard,
    ) {
        val view = if (holder.type == TabCardType.DUCK_AI_LIST) holder.url else holder.title
        view?.text = card.title
    }

    private fun bindUrl(
        holder: TabCardViewHolder,
        card: TabCard,
    ) {
        if (holder.type != TabCardType.LIST) return
        val url = card.url.orEmpty()
        holder.url?.text = if (url.isEmpty() || isFullUrlEnabled) url else addressDisplayFormatter.getShortUrl(url)
        holder.url?.isVisible = url.isNotEmpty()
    }

    private fun updateUnreadIndicator(
        holder: TabCardViewHolder,
        card: TabCard,
    ) {
        holder.tabUnread.visibility = if (card.viewed) View.INVISIBLE else View.VISIBLE
    }

    private fun bindSelection(
        holder: TabCardViewHolder,
        card: TabCard,
    ) {
        when (val selection = card.selection) {
            is TabCard.Selection.Selectable -> {
                val resources = holder.rootView.resources
                if (selection.isSelected) {
                    holder.selectionIndicator.setImageResource(CommonR.drawable.ic_check_circle_accent_24)
                    holder.selectionIndicator.contentDescription = resources.getString(R.string.tabSelectedIndicator)
                } else {
                    holder.selectionIndicator.setImageResource(CommonR.drawable.ic_shape_circle_24)
                    holder.selectionIndicator.contentDescription = resources.getString(R.string.tabNotSelectedIndicator)
                }
                holder.selectionIndicator.show()
                holder.close.isClickable = false
                holder.close.gone()
            }
            TabCard.Selection.None -> {
                holder.selectionIndicator.hide()
                holder.close.isClickable = true
                holder.close.show()
            }
        }
    }

    private fun loadFavicon(
        holder: TabCardViewHolder,
        card: TabCard,
        glide: RequestManager,
    ) {
        val view = holder.favicon
        val url = card.url
        when {
            holder.type.isDuckAi -> view.setImageResource(CommonR.drawable.ic_duck_ai_color_24)
            card.isAboutBlank -> {
                glide.clear(view)
                glide.load(CommonR.drawable.ic_globe_24).into(view)
            }
            url.isNullOrBlank() -> {
                glide.clear(view)
                glide.load(CommonR.drawable.ic_dax_icon).into(view)
            }
            else -> holder.trackJob(
                lifecycleOwner.lifecycleScope.launch {
                    faviconManager.loadToViewFromLocalWithPlaceholder(card.tabId, url, view)
                },
            )
        }
    }

    private fun loadPreview(
        holder: TabCardViewHolder,
        card: TabCard,
        glide: RequestManager,
    ) {
        val tabPreview = holder.tabPreview ?: return
        if (drawPreview(holder, card)) return

        val previewFile = card.previewFile
        if (card.url.isNullOrBlank() && !card.isAboutBlank) {
            val placeholder = tabPreview.resolveThemedDrawableAttr(CommonR.attr.daxDrawableTabPlaceholderPreview)
            glide.load(placeholder)
                .into(tabPreview)
        } else if (previewFile != null) {
            holder.trackJob(
                lifecycleOwner.lifecycleScope.launch {
                    val cachedWebViewPreview = withContext(dispatchers.io()) {
                        File(webViewPreviewPersister.fullPathForFile(card.tabId, previewFile)).takeIf { it.exists() }
                    }

                    if (cachedWebViewPreview == null) {
                        glide.clear(tabPreview)
                        return@launch
                    }

                    val transition = if (!crossfadeFirstPreview && tabPreview.drawable == null) {
                        DrawableTransitionOptions()
                    } else {
                        DrawableTransitionOptions.withCrossFade()
                    }
                    try {
                        glide.load(cachedWebViewPreview)
                            .transition(transition).transform(
                                fitAndClipBottom(),
                                RoundedCorners(tabPreview.context.resources.getDimensionPixelSize(CommonR.dimen.smallShapeCornerRadius)),
                            )
                            .into(tabPreview)
                    } catch (e: Exception) {
                        logcat(ERROR) { "Error loading tab preview for ${card.tabId}: ${e.message}" }
                        glide.load(CommonR.drawable.ic_dax_icon_72).into(tabPreview)
                    }
                },
            )
        } else {
            glide.clear(tabPreview)
        }
    }

    private fun fitAndClipBottom() = object : Transformation<Bitmap> {
        override fun transform(
            context: Context,
            resource: Resource<Bitmap>,
            outWidth: Int,
            outHeight: Int,
        ): Resource<Bitmap> {
            resource.get().height = context.resources.getDimension(CommonR.dimen.gridItemPreviewHeight).toInt()
            return resource
        }

        override fun updateDiskCacheKey(messageDigest: MessageDigest) {
        }
    }

    private fun View.resolveThemedDrawableAttr(@AttrRes attr: Int): Int {
        val typedValue = TypedValue()
        context.theme.resolveAttribute(attr, typedValue, true)
        return typedValue.resourceId
    }
}
