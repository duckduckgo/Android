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

package com.duckduckgo.duckchat.impl.ui.nativeinput.file

import android.content.Context
import android.text.format.Formatter
import android.util.AttributeSet
import android.view.LayoutInflater
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.core.view.isVisible
import com.duckduckgo.common.ui.view.getColorFromAttr
import com.duckduckgo.common.ui.view.text.DaxTextView
import com.duckduckgo.duckchat.impl.DuckChatConstants.PDF_MIME_TYPE
import com.duckduckgo.duckchat.impl.R
import com.duckduckgo.browser.ui.R as BrowserUiR
import com.duckduckgo.mobile.android.R as CommonR

class FileAttachmentsContainerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : LinearLayout(context, attrs, defStyleAttr) {

    private val attachments = mutableListOf<FileAttachment>()
    var onAttachmentRemoved: ((FileAttachment) -> Unit)? = null

    init {
        orientation = HORIZONTAL
        clipChildren = false
        clipToPadding = false
    }

    fun addAttachment(attachment: FileAttachment) {
        attachments.add(attachment)
        addFileItemView(attachment)
    }

    fun removeAttachment(attachment: FileAttachment) {
        val index = attachments.indexOfFirst { it.id == attachment.id }
        if (index >= 0) {
            attachments.removeAt(index)
            removeViewAt(index)
        }
    }

    fun getAttachments(): List<FileAttachment> = attachments.toList()

    /** Files in [atFaultFileIds] can't be sent and turn red; [oversizedFileIds] also show their size. */
    fun updateFilesAtFault(
        atFaultFileIds: Set<String>,
        oversizedFileIds: Set<String>,
    ) {
        attachments.forEachIndexed { index, attachment ->
            val itemView = getChildAt(index)
            val background = if (attachment.id in atFaultFileIds) {
                R.drawable.background_file_attachment_chip_error
            } else {
                R.drawable.background_image_attachment_chip
            }
            itemView.setBackgroundResource(background)
            itemView.findViewById<DaxTextView>(R.id.fileSize).apply {
                isVisible = attachment.id in oversizedFileIds
                setTextColor(context.getColorFromAttr(CommonR.attr.daxColorDestructive))
            }
        }
    }

    private fun addFileItemView(attachment: FileAttachment) {
        val itemView = LayoutInflater.from(context).inflate(R.layout.view_file_attachment_item, this, false)
        val fileNameText = itemView.findViewById<DaxTextView>(R.id.fileName)
        fileNameText.text = attachment.fileName
        if (attachment.mimeType == PDF_MIME_TYPE) {
            itemView.findViewById<ImageView>(R.id.fileIcon).setImageResource(BrowserUiR.drawable.ic_document_pdf_color_24)
        }
        itemView.findViewById<DaxTextView>(R.id.fileSize).text = Formatter.formatFileSize(context, attachment.sizeBytes)
        itemView.setOnClickListener {
            removeAttachment(attachment)
            onAttachmentRemoved?.invoke(attachment)
        }
        addView(itemView)
    }
}
