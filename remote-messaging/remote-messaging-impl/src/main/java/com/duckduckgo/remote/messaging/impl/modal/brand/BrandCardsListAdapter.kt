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

package com.duckduckgo.remote.messaging.impl.modal.brand

import android.graphics.Typeface
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.duckduckgo.common.ui.view.gone
import com.duckduckgo.common.ui.view.show
import com.duckduckgo.remote.messaging.api.CardItem
import com.duckduckgo.remote.messaging.api.CardItemType
import com.duckduckgo.remote.messaging.impl.databinding.ViewBrandRemoteMessageFeaturedListItemBinding
import com.duckduckgo.remote.messaging.impl.databinding.ViewBrandRemoteMessageHeaderBinding
import com.duckduckgo.remote.messaging.impl.databinding.ViewBrandRemoteMessageListItemBinding
import com.duckduckgo.remote.messaging.impl.databinding.ViewBrandRemoteMessageSectionTitleItemBinding
import com.duckduckgo.remote.messaging.impl.mappers.drawable
import com.duckduckgo.remote.messaging.impl.modal.cardslist.CardItemClickListener
import com.duckduckgo.remote.messaging.impl.modal.cardslist.ImageLoadListener
import com.duckduckgo.remote.messaging.impl.modal.cardslist.ImageLoadSource
import com.duckduckgo.remote.messaging.impl.modal.cardslist.ModalListItem
import com.duckduckgo.remote.messaging.impl.modal.cardslist.createGlideListener
import com.duckduckgo.remote.messaging.impl.modal.cardslist.loadRemoteImage
import javax.inject.Inject

class BrandCardsListAdapter @Inject constructor() : ListAdapter<ModalListItem, BrandCardsListAdapter.ItemHolder>(DiffCallback()) {

    private lateinit var cardItemClickListener: CardItemClickListener
    var imageLoadListener: ImageLoadListener? = null

    fun setListener(listener: CardItemClickListener) {
        this.cardItemClickListener = listener
    }

    override fun getItemViewType(position: Int): Int = viewTypeOf(getItem(position))

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): ItemHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            ITEM_TYPE_HEADER -> ItemHolder.Header(
                ViewBrandRemoteMessageHeaderBinding.inflate(inflater, parent, false),
                imageLoadListener,
            )
            ITEM_TYPE_SECTION_TITLE -> ItemHolder.SectionTitle(
                ViewBrandRemoteMessageSectionTitleItemBinding.inflate(inflater, parent, false),
            )
            ITEM_TYPE_FEATURED -> ItemHolder.Featured(
                ViewBrandRemoteMessageFeaturedListItemBinding.inflate(inflater, parent, false),
                cardItemClickListener,
                imageLoadListener,
            )
            else -> ItemHolder.ListRow(
                ViewBrandRemoteMessageListItemBinding.inflate(inflater, parent, false),
                cardItemClickListener,
                imageLoadListener,
            )
        }
    }

    override fun onBindViewHolder(
        holder: ItemHolder,
        position: Int,
    ) {
        when (holder) {
            is ItemHolder.Header -> holder.bind(getItem(position) as ModalListItem.Header)
            is ItemHolder.SectionTitle -> holder.bind((getItem(position) as ModalListItem.CardListItem).cardItem as CardItem.SectionTitle)
            is ItemHolder.Featured -> {
                val item = getItem(position) as ModalListItem.CardListItem
                holder.bind(item.cardItem as CardItem.ListItem, item.imageFilePath)
            }
            is ItemHolder.ListRow -> {
                val item = getItem(position) as ModalListItem.CardListItem
                holder.bind(item.cardItem as CardItem.ListItem, item.imageFilePath, showDivider = isListRow(position + 1))
            }
        }
    }

    // Item kinds never change for a given id, so a row rebound alone (e.g. after its image path changes) still reads the right neighbour.
    private fun isListRow(position: Int): Boolean =
        position < itemCount && viewTypeOf(getItem(position)) == ITEM_TYPE_LIST_ROW

    private fun viewTypeOf(item: ModalListItem): Int = when (item) {
        is ModalListItem.Header -> ITEM_TYPE_HEADER
        is ModalListItem.CardListItem -> when (item.cardItem.type) {
            CardItemType.TWO_LINE_LIST_ITEM,
            CardItemType.ONE_ACTION_ITEM,
            -> ITEM_TYPE_LIST_ROW
            CardItemType.LIST_SECTION_TITLE -> ITEM_TYPE_SECTION_TITLE
            CardItemType.FEATURED_TWO_LINE_SINGLE_ACTION_LIST_ITEM -> ITEM_TYPE_FEATURED
        }
    }

    sealed class ItemHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {

        class Header(
            private val binding: ViewBrandRemoteMessageHeaderBinding,
            private val imageLoadListener: ImageLoadListener?,
        ) : ItemHolder(binding.root) {

            fun bind(header: ModalListItem.Header) {
                binding.headerTitle.text = header.titleText

                if (!header.imageUrl.isNullOrEmpty()) {
                    loadRemoteImage(
                        imageView = binding.remoteImage,
                        imageUrl = header.imageUrl,
                        imageFilePath = header.imageFilePath,
                        placeholder = header.placeholder,
                        listener = createGlideListener(imageLoadListener, ImageLoadSource.Header),
                    )
                    binding.headerImage.gone()
                    binding.remoteImage.show()
                } else {
                    binding.headerImage.setImageResource(header.placeholder.drawable(true))
                    binding.remoteImage.gone()
                    binding.headerImage.show()
                }
            }
        }

        class ListRow(
            private val binding: ViewBrandRemoteMessageListItemBinding,
            private val listener: CardItemClickListener,
            private val imageLoadListener: ImageLoadListener?,
        ) : ItemHolder(binding.root) {

            fun bind(
                item: CardItem.ListItem,
                imageFilePath: String?,
                showDivider: Boolean,
            ) {
                binding.title.text = item.titleText
                binding.description.text = item.descriptionText
                loadRemoteImage(
                    binding.startImage,
                    item.imageUrl,
                    imageFilePath,
                    item.placeholder,
                    createGlideListener(imageLoadListener, ImageLoadSource.CardItem(item.id)),
                )
                if (item.primaryAction != null) {
                    binding.endImage.show()
                    binding.listItemContainer.isClickable = true
                    binding.listItemContainer.setOnClickListener {
                        listener.onItemClicked(item)
                    }
                } else {
                    binding.endImage.gone()
                    binding.listItemContainer.setOnClickListener(null)
                    binding.listItemContainer.isClickable = false
                }
                if (showDivider) binding.divider.show() else binding.divider.gone()
            }
        }

        class SectionTitle(
            private val binding: ViewBrandRemoteMessageSectionTitleItemBinding,
        ) : ItemHolder(binding.root) {

            init {
                binding.sectionTitle.typeface = Typeface.create("sans-serif", Typeface.BOLD)
                binding.sectionTitle.setAllCaps(true)
            }

            fun bind(item: CardItem.SectionTitle) {
                binding.sectionTitle.text = item.titleText
            }
        }

        class Featured(
            private val binding: ViewBrandRemoteMessageFeaturedListItemBinding,
            private val listener: CardItemClickListener,
            private val imageLoadListener: ImageLoadListener?,
        ) : ItemHolder(binding.root) {

            fun bind(
                item: CardItem.ListItem,
                imageFilePath: String?,
            ) {
                binding.title.text = item.titleText
                binding.description.text = item.descriptionText
                binding.action.text = item.primaryActionText
                loadRemoteImage(
                    binding.image,
                    item.imageUrl,
                    imageFilePath,
                    item.placeholder,
                    createGlideListener(imageLoadListener, ImageLoadSource.CardItem(item.id)),
                )
                if (item.primaryAction != null) {
                    binding.endImage.show()
                    binding.action.setOnClickListener {
                        listener.onItemClicked(item)
                    }
                } else {
                    binding.endImage.gone()
                    binding.action.setOnClickListener(null)
                    binding.action.isClickable = false
                }
            }
        }
    }

    private class DiffCallback : DiffUtil.ItemCallback<ModalListItem>() {
        override fun areItemsTheSame(
            oldItem: ModalListItem,
            newItem: ModalListItem,
        ): Boolean = oldItem.id == newItem.id

        @Suppress("DiffUtilEquals")
        override fun areContentsTheSame(
            oldItem: ModalListItem,
            newItem: ModalListItem,
        ): Boolean = oldItem == newItem
    }

    companion object {
        private const val ITEM_TYPE_HEADER = 0
        private const val ITEM_TYPE_FEATURED = 1
        private const val ITEM_TYPE_LIST_ROW = 2
        private const val ITEM_TYPE_SECTION_TITLE = 3
    }
}
