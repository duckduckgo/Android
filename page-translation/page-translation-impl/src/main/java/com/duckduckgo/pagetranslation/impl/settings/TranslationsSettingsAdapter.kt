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

package com.duckduckgo.pagetranslation.impl.settings

import android.text.format.Formatter
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.duckduckgo.common.ui.view.listitem.DaxListItem
import com.duckduckgo.common.ui.view.listitem.OneLineListItem
import com.duckduckgo.pagetranslation.impl.R
import com.duckduckgo.pagetranslation.impl.language.LanguagePair
import com.duckduckgo.pagetranslation.impl.settings.TranslationsSettingsItem.Empty
import com.duckduckgo.pagetranslation.impl.settings.TranslationsSettingsItem.Header
import com.duckduckgo.pagetranslation.impl.settings.TranslationsSettingsItem.Pack
import com.duckduckgo.mobile.android.R as CommonR

class TranslationsSettingsAdapter(
    private val onAskToTranslateToggled: (Boolean) -> Unit,
    private val onPackOptionsClicked: (anchor: View, pair: LanguagePair) -> Unit,
) : ListAdapter<TranslationsSettingsItem, RecyclerView.ViewHolder>(DiffCallback) {

    override fun getItemViewType(position: Int): Int = when (val item = getItem(position)) {
        is Header -> TYPE_HEADER
        is Empty -> TYPE_EMPTY
        is Pack -> if (item.row.sizeBytes == null) TYPE_PACK_ONE_LINE else TYPE_PACK_TWO_LINE
    }

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_HEADER -> HeaderViewHolder(inflater.inflate(R.layout.item_translations_header, parent, false), onAskToTranslateToggled)
            TYPE_EMPTY -> object : RecyclerView.ViewHolder(inflater.inflate(R.layout.item_translations_empty, parent, false)) {}
            TYPE_PACK_ONE_LINE -> PackViewHolder(inflater.inflate(R.layout.item_language_pack_one_line, parent, false), onPackOptionsClicked)
            else -> PackViewHolder(inflater.inflate(R.layout.item_language_pack_two_line, parent, false), onPackOptionsClicked)
        }
    }

    override fun onBindViewHolder(
        holder: RecyclerView.ViewHolder,
        position: Int,
    ) {
        when (val item = getItem(position)) {
            is Header -> (holder as HeaderViewHolder).bind(item)
            is Pack -> (holder as PackViewHolder).bind(item)
            is Empty -> Unit
        }
    }

    private class HeaderViewHolder(
        view: View,
        private val onAskToTranslateToggled: (Boolean) -> Unit,
    ) : RecyclerView.ViewHolder(view) {
        private val toggle = view.findViewById<OneLineListItem>(R.id.askToTranslateSetting).apply { showSwitch() }

        fun bind(item: Header) {
            toggle.quietlySetIsChecked(item.askToTranslate) { _, isChecked -> onAskToTranslateToggled(isChecked) }
        }
    }

    private class PackViewHolder(
        view: View,
        private val onPackOptionsClicked: (anchor: View, pair: LanguagePair) -> Unit,
    ) : RecyclerView.ViewHolder(view) {
        private val row = view as DaxListItem

        fun bind(item: Pack) {
            val pack = item.row
            row.setPrimaryText(pack.title)
            pack.sizeBytes?.let { row.setSecondaryText(Formatter.formatShortFileSize(view.context, it)) }
            row.setTrailingIconResource(CommonR.drawable.ic_menu_vertical_24)
            row.setTrailingIconContentDescription(view.context.getString(R.string.pageTranslationSettingsPackOptions))
            row.setTrailingIconClickListener { anchor -> onPackOptionsClicked(anchor, pack.pair) }
        }

        private val view get() = itemView
    }

    private object DiffCallback : DiffUtil.ItemCallback<TranslationsSettingsItem>() {
        override fun areItemsTheSame(
            oldItem: TranslationsSettingsItem,
            newItem: TranslationsSettingsItem,
        ) = oldItem.sameIdentityAs(newItem)

        override fun areContentsTheSame(
            oldItem: TranslationsSettingsItem,
            newItem: TranslationsSettingsItem,
        ) = oldItem == newItem
    }

    private companion object {
        const val TYPE_HEADER = 0
        const val TYPE_EMPTY = 1
        const val TYPE_PACK_ONE_LINE = 2
        const val TYPE_PACK_TWO_LINE = 3
    }
}
