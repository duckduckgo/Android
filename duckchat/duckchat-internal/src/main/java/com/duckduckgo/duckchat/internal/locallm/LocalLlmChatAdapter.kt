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

package com.duckduckgo.duckchat.internal.locallm

import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.style.StyleSpan
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import androidx.viewbinding.ViewBinding
import com.duckduckgo.duckchat.internal.R
import com.duckduckgo.duckchat.internal.databinding.ItemLocalLlmAssistantMessageBinding
import com.duckduckgo.duckchat.internal.databinding.ItemLocalLlmUserMessageBinding
import com.duckduckgo.duckchat.internal.locallm.LocalLlmChatViewModel.Message

class LocalLlmChatAdapter(
    private val onCopy: (String) -> Unit,
) : ListAdapter<Message, LocalLlmChatAdapter.Holder>(DIFF) {

    class Holder(val binding: ViewBinding) : RecyclerView.ViewHolder(binding.root)

    override fun getItemViewType(position: Int): Int = if (getItem(position) is Message.User) USER else ASSISTANT

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val inflater = LayoutInflater.from(parent.context)
        return Holder(
            if (viewType == USER) {
                ItemLocalLlmUserMessageBinding.inflate(inflater, parent, false)
            } else {
                ItemLocalLlmAssistantMessageBinding.inflate(inflater, parent, false)
            },
        )
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        when (val message = getItem(position)) {
            is Message.User -> with(holder.binding as ItemLocalLlmUserMessageBinding) {
                text.text = message.text
                image.isVisible = message.image != null
                image.setImageBitmap(message.image)
                copy.setOnClickListener { onCopy(message.text) }
            }
            is Message.Assistant -> with(holder.binding as ItemLocalLlmAssistantMessageBinding) {
                header.text = message.model
                text.text = if (message.isGenerating && message.text.isEmpty()) {
                    root.context.getString(R.string.localLlmChatGenerating)
                } else {
                    renderMarkdown(message.text)
                }
                copy.isVisible = !message.isGenerating
                copy.setOnClickListener { onCopy(message.text) }
                metrics.isVisible = message.metrics.isNotEmpty()
                metrics.text = message.metrics
            }
        }
    }

    companion object {
        private const val USER = 0
        private const val ASSISTANT = 1
        private val BOLD = Regex("\\*\\*(.+?)\\*\\*")
        private val BULLET = Regex("^\\s*[-*] ", RegexOption.MULTILINE)
        private val HEADING = Regex("^#{1,6} ", RegexOption.MULTILINE)

        /** Just enough markdown for small-model output: headings, bullets and bold. */
        fun renderMarkdown(markdown: String): CharSequence {
            val plain = markdown.replace(HEADING, "").replace(BULLET, "• ")
            val out = SpannableStringBuilder()
            var last = 0
            BOLD.findAll(plain).forEach { match ->
                out.append(plain, last, match.range.first)
                val start = out.length
                out.append(match.groupValues[1])
                out.setSpan(StyleSpan(Typeface.BOLD), start, out.length, 0)
                last = match.range.last + 1
            }
            out.append(plain, last, plain.length)
            return out
        }

        private val DIFF = object : DiffUtil.ItemCallback<Message>() {
            override fun areItemsTheSame(oldItem: Message, newItem: Message) = oldItem.id == newItem.id
            override fun areContentsTheSame(oldItem: Message, newItem: Message) = oldItem == newItem
        }
    }
}
