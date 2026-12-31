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
package com.duckduckgo.inactivetabs.impl.ui

import android.text.method.LinkMovementMethod
import android.text.style.ForegroundColorSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.text.buildSpannedString
import androidx.core.text.inSpans
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.duckduckgo.browser.ui.tabs.card.TabCardBinder
import com.duckduckgo.browser.ui.tabs.card.TabCardType
import com.duckduckgo.browser.ui.tabs.card.TabCardViewHolder
import com.duckduckgo.common.ui.spans.DuckDuckGoClickableSpan
import com.duckduckgo.common.ui.view.getColorFromAttr
import com.duckduckgo.inactivetabs.impl.R
import com.duckduckgo.inactivetabs.impl.databinding.ItemInactiveTabsExplainerBinding
import com.duckduckgo.mobile.android.R as CommonR

/** Shows nothing until [days] is set. */
class InactiveTabsExplainerAdapter(
    private val onChangeInSettingsClicked: () -> Unit,
) : RecyclerView.Adapter<InactiveTabsExplainerAdapter.ExplainerViewHolder>() {

    var days: Int? = null
        set(value) {
            if (field == value) return
            val isInserted = field == null
            field = value
            if (isInserted) notifyItemInserted(0) else notifyItemChanged(0)
        }

    override fun getItemCount(): Int = if (days == null) 0 else 1

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ) = ExplainerViewHolder(ItemInactiveTabsExplainerBinding.inflate(LayoutInflater.from(parent.context), parent, false)).apply {
        binding.root.movementMethod = LinkMovementMethod.getInstance()
    }

    override fun onBindViewHolder(
        holder: ExplainerViewHolder,
        position: Int,
    ) {
        val explainer = holder.binding.root
        val context = explainer.context
        val link = object : DuckDuckGoClickableSpan() {
            override fun onClick(widget: View) = onChangeInSettingsClicked()
        }
        explainer.text = buildSpannedString {
            append(context.getString(R.string.inactiveTabsExplainer, days))
            append(" ")
            inSpans(link, ForegroundColorSpan(context.getColorFromAttr(CommonR.attr.daxColorAccentBlue))) {
                append(context.getString(R.string.inactiveTabsChangeInSettings))
            }
        }
    }

    class ExplainerViewHolder(val binding: ItemInactiveTabsExplainerBinding) : RecyclerView.ViewHolder(binding.root)
}

class InactiveTabCardsAdapter(
    private val binder: TabCardBinder,
    private val onTabSelected: (tabId: String) -> Unit,
    private val onTabCloseClicked: (tabId: String) -> Unit,
) : ListAdapter<InactiveTabCard, TabCardViewHolder>(DiffCallback) {

    override fun getItemViewType(position: Int): Int = getItem(position).type.ordinal

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): TabCardViewHolder = TabCardViewHolder.create(parent, TabCardType.entries[viewType]).apply {
        // Without a listener, lifting the finger after a long press counts as a tap and opens the tab.
        itemView.isHapticFeedbackEnabled = false
        itemView.setOnLongClickListener { true }
        ViewCompat.setAccessibilityDelegate(itemView, HideLongPress)
    }

    override fun onBindViewHolder(
        holder: TabCardViewHolder,
        position: Int,
    ) {
        val card = getItem(position).card
        binder.bind(
            holder = holder,
            card = card,
            onClick = { onTabSelected(card.tabId) },
            onClose = { onTabCloseClicked(card.tabId) },
        )
    }

    override fun onViewRecycled(holder: TabCardViewHolder) = binder.recycle(holder)

    /** Screen readers would otherwise offer a long press that does nothing. */
    private object HideLongPress : AccessibilityDelegateCompat() {
        override fun onInitializeAccessibilityNodeInfo(
            host: View,
            info: AccessibilityNodeInfoCompat,
        ) {
            super.onInitializeAccessibilityNodeInfo(host, info)
            info.isLongClickable = false
            info.removeAction(AccessibilityActionCompat.ACTION_LONG_CLICK)
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<InactiveTabCard>() {
        override fun areItemsTheSame(
            oldItem: InactiveTabCard,
            newItem: InactiveTabCard,
        ) = oldItem.type == newItem.type && oldItem.card.tabId == newItem.card.tabId

        override fun areContentsTheSame(
            oldItem: InactiveTabCard,
            newItem: InactiveTabCard,
        ) = oldItem == newItem
    }
}
