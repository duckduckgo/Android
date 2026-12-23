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

import android.content.Context
import android.net.Uri
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.duckduckgo.app.browser.favicon.FaviconManager
import com.duckduckgo.duckchat.impl.R
import com.duckduckgo.duckchat.impl.databinding.ItemTabPickerRowBinding
import com.duckduckgo.duckchat.impl.databinding.ViewTabPickerSheetBinding
import com.duckduckgo.duckchat.impl.ui.nativeinput.tabattachment.TabAttachment
import com.duckduckgo.duckchat.impl.ui.nativeinput.tabattachment.TabPickerContent
import com.duckduckgo.duckchat.impl.ui.nativeinput.tabattachment.filterTabPickerCandidates
import com.google.android.material.bottomsheet.BottomSheetDialog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import com.duckduckgo.mobile.android.R as CommonR

/**
 * Shows the tab picker for [content]. [onConfirm] gets the ids of the tabs ticked when the user confirms, and [onCancel] runs when
 * the picker closes without a confirm.
 */
fun showTabPickerSheet(
    context: Context,
    content: TabPickerContent,
    faviconManager: FaviconManager,
    onConfirm: (Set<String>) -> Unit,
    onCancel: () -> Unit,
) {
    TabPickerSheet(context, content, faviconManager, onConfirm, onCancel).show()
}

private class TabPickerSheet(
    context: Context,
    private val content: TabPickerContent,
    faviconManager: FaviconManager,
    private val onConfirm: (Set<String>) -> Unit,
    private val onCancel: () -> Unit,
) {
    private val dialog = BottomSheetDialog(context, CommonR.style.Widget_DuckDuckGo_BottomSheetDialog_EdgeToEdge)
    private val binding = ViewTabPickerSheetBinding.inflate(LayoutInflater.from(dialog.context))
    private val adapter = TabPickerAdapter(faviconManager, dialog.lifecycleScope, ::onRowClicked)
    private val selectedTabIds = content.attachedTabIds.toMutableSet()
    private var query = ""
    private var confirmed = false

    fun show() {
        binding.tabPickerPrompt.text = binding.root.resources.getQuantityString(R.plurals.duckAiTabPickerPrompt, content.limit, content.limit)
        binding.tabPickerList.layoutManager = LinearLayoutManager(dialog.context)
        binding.tabPickerList.adapter = adapter
        // The default change animation fades rows back to full opacity, which would undo the dimming of rows past the limit.
        binding.tabPickerList.itemAnimator = null
        binding.tabPickerSearch.doOnTextChanged { text, _, _, _ ->
            query = text?.toString().orEmpty()
            render()
        }
        binding.tabPickerClose.setOnClickListener { dialog.dismiss() }
        binding.tabPickerConfirm.setOnClickListener {
            confirmed = true
            onConfirm(selectedTabIds.toSet())
            dialog.dismiss()
        }
        dialog.setOnDismissListener { if (!confirmed) onCancel() }
        binding.root.padBottomForKeyboard()
        render()
        dialog.showExpanded(binding.root)
        dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)?.let { sheet ->
            sheet.layoutParams.height = ViewGroup.LayoutParams.MATCH_PARENT
            sheet.requestLayout()
        }
    }

    private fun onRowClicked(tab: TabAttachment) {
        if (!selectedTabIds.remove(tab.tabId) && selectedTabIds.size < content.limit) selectedTabIds.add(tab.tabId)
        render()
    }

    private fun render() {
        val atLimit = selectedTabIds.size >= content.limit
        val rows = filterTabPickerCandidates(content.candidates, query, content.currentTabId).map { tab ->
            val selected = tab.tabId in selectedTabIds
            TabPickerRow(tab = tab, selected = selected, enabled = selected || !atLimit)
        }
        adapter.submitList(rows)
        binding.tabPickerNoMatches.isVisible = rows.isEmpty()
        binding.tabPickerCount.text = binding.root.context.getString(R.string.duckAiTabPickerSelectionCount, selectedTabIds.size, content.limit)
    }
}

private data class TabPickerRow(
    val tab: TabAttachment,
    val selected: Boolean,
    val enabled: Boolean,
)

private class TabPickerAdapter(
    private val faviconManager: FaviconManager,
    private val scope: CoroutineScope,
    private val onRowClicked: (TabAttachment) -> Unit,
) : ListAdapter<TabPickerRow, TabPickerAdapter.RowHolder>(DIFF) {

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): RowHolder = RowHolder(ItemTabPickerRowBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(
        holder: RowHolder,
        position: Int,
    ) {
        holder.bind(getItem(position))
    }

    inner class RowHolder(private val binding: ItemTabPickerRowBinding) : RecyclerView.ViewHolder(binding.root) {
        private var faviconTabId: String? = null
        private var faviconJob: Job? = null

        fun bind(row: TabPickerRow) {
            binding.tabPickerRowTitle.text = row.tab.title
            binding.tabPickerRowHost.text = Uri.parse(row.tab.url).host ?: row.tab.url
            binding.tabPickerRowCheck.setImageResource(
                if (row.selected) CommonR.drawable.ic_check_circle_accent_24 else CommonR.drawable.ic_shape_circle_24,
            )
            binding.root.isSelected = row.selected
            binding.root.isEnabled = row.enabled
            binding.root.alpha = if (row.enabled) 1f else DISABLED_ALPHA
            binding.root.setOnClickListener { onRowClicked(row.tab) }
            if (faviconTabId != row.tab.tabId) {
                faviconTabId = row.tab.tabId
                faviconJob?.cancel()
                binding.tabPickerRowFavicon.setImageDrawable(null)
                faviconJob = scope.launch {
                    faviconManager.loadToViewFromLocalWithRetry(tabId = row.tab.tabId, url = row.tab.url, view = binding.tabPickerRowFavicon)
                }
            }
        }
    }

    private companion object {
        const val DISABLED_ALPHA = 0.4f

        val DIFF = object : DiffUtil.ItemCallback<TabPickerRow>() {
            override fun areItemsTheSame(
                oldItem: TabPickerRow,
                newItem: TabPickerRow,
            ): Boolean = oldItem.tab.tabId == newItem.tab.tabId

            override fun areContentsTheSame(
                oldItem: TabPickerRow,
                newItem: TabPickerRow,
            ): Boolean = oldItem == newItem
        }
    }
}
