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

package com.duckduckgo.app.tabs.inactive

import android.text.Spanned
import android.text.method.LinkMovementMethod
import android.text.style.ForegroundColorSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.text.buildSpannedString
import androidx.core.text.inSpans
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.duckduckgo.app.browser.R
import com.duckduckgo.app.browser.databinding.ItemInactiveTabsHeaderBinding
import com.duckduckgo.app.tabs.inactive.InactiveTabsViewModel.Prompt
import com.duckduckgo.common.ui.spans.DuckDuckGoClickableSpan
import com.duckduckgo.common.ui.view.getColorFromAttr
import com.duckduckgo.mobile.android.R as CommonR

/** The explainer and the auto-close prompt, which scroll away with the tabs. */
class InactiveTabsHeaderAdapter(
    private val onSettingsClicked: () -> Unit,
    private val onPromptDismissed: () -> Unit,
    private val onPromptAccepted: () -> Unit,
) : RecyclerView.Adapter<InactiveTabsHeaderAdapter.HeaderViewHolder>() {

    private data class Header(val thresholdDays: Int, val prompt: Prompt?)

    private var header: Header? = null

    fun update(thresholdDays: Int, prompt: Prompt?) {
        val previous = header
        val updated = Header(thresholdDays, prompt)
        if (previous == updated) return
        header = updated
        if (previous == null) notifyItemInserted(0) else notifyItemChanged(0)
    }

    override fun getItemCount(): Int = if (header == null) 0 else 1

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): HeaderViewHolder {
        val binding = ItemInactiveTabsHeaderBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        binding.inactiveTabsExplainer.movementMethod = LinkMovementMethod.getInstance()
        binding.autoClosePromptDismiss.setOnClickListener { onPromptDismissed() }
        binding.autoClosePromptTurnOn.setOnClickListener { onPromptAccepted() }
        return HeaderViewHolder(binding)
    }

    override fun onBindViewHolder(holder: HeaderViewHolder, position: Int) {
        val header = header ?: return
        holder.binding.inactiveTabsExplainer.text = holder.binding.explainer(header.thresholdDays)
        holder.binding.bindPrompt(header.prompt)
    }

    private fun ItemInactiveTabsHeaderBinding.explainer(thresholdDays: Int): Spanned = with(root.context) {
        buildSpannedString {
            append(getString(R.string.inactiveTabsViewExplainer, thresholdDays))
            append(" ")
            val link = object : DuckDuckGoClickableSpan() {
                override fun onClick(widget: View) = onSettingsClicked()
            }
            inSpans(link, ForegroundColorSpan(getColorFromAttr(CommonR.attr.daxColorAccentBlue))) {
                append(getString(R.string.inactiveTabsViewSettingsLink))
            }
        }
    }

    private fun ItemInactiveTabsHeaderBinding.bindPrompt(prompt: Prompt?) {
        autoClosePrompt.isVisible = prompt != null
        when (prompt) {
            Prompt.Card -> {
                autoClosePromptTitle.setText(R.string.inactiveTabsAutoCloseCardTitle)
                autoClosePromptMessage.setText(R.string.inactiveTabsAutoCloseCardMessage)
            }
            is Prompt.Reminder -> {
                autoClosePromptTitle.text =
                    root.resources.getQuantityString(R.plurals.inactiveTabsAutoCloseReminderTitle, prompt.tabCount, prompt.tabCount)
                autoClosePromptMessage.setText(R.string.inactiveTabsAutoCloseReminderMessage)
            }
            null -> Unit
        }
    }

    class HeaderViewHolder(val binding: ItemInactiveTabsHeaderBinding) : RecyclerView.ViewHolder(binding.root)
}
