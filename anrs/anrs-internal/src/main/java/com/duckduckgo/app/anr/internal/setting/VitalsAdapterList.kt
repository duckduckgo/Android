/*
 * Copyright (c) 2024 DuckDuckGo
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

package com.duckduckgo.app.anr.internal.setting

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView.Adapter
import androidx.recyclerview.widget.RecyclerView.ViewHolder
import com.duckduckgo.app.anr.internal.databinding.ItemVitalsBinding

internal class VitalsAdapterList : Adapter<VitalsAdapterList.ItemViewHolder>() {

    private var listItems = emptyList<VitalsItem>()

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): ItemViewHolder {
        return ItemViewHolder(ItemVitalsBinding.inflate(LayoutInflater.from(parent.context), parent, false))
    }

    override fun getItemCount(): Int {
        return listItems.size
    }

    override fun onBindViewHolder(
        holder: ItemViewHolder,
        position: Int,
    ) {
        val item = listItems[position]
        holder.binding.vitalsTitle.text = item.title
        holder.binding.vitalsTracePreview.text = item.stackTrace.take(500)
    }

    fun setItems(items: List<VitalsItem>) {
        listItems = items
        notifyDataSetChanged()
    }

    fun historyText(): String {
        return listItems.joinToString(separator = "\n\n") { "${it.title}\n${it.stackTrace}" }
    }

    class ItemViewHolder(val binding: ItemVitalsBinding) : ViewHolder(binding.root)

    data class VitalsItem(
        val timestamp: String,
        val title: String,
        val stackTrace: String,
    )
}
