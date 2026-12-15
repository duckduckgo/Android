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
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.core.view.isVisible
import com.duckduckgo.duckchat.impl.R
import com.duckduckgo.duckchat.impl.ui.nativeinput.attachment.ImageAttachment
import com.duckduckgo.duckchat.impl.ui.nativeinput.attachment.PendingImageAttachment

class ImageAttachmentsContainerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : LinearLayout(context, attrs, defStyleAttr) {

    private val attachments = mutableListOf<ImageAttachment>()
    private var pendingView: View? = null
    var onAttachmentRemoved: ((id: String) -> Unit)? = null
    var onPendingRemoved: (() -> Unit)? = null

    init {
        orientation = HORIZONTAL
        clipChildren = false
        clipToPadding = false
    }

    fun addAttachment(attachment: ImageAttachment) {
        attachments.add(attachment)
        addThumbnailView(attachment)
    }

    fun removeAttachmentById(id: String) {
        if (attachments.removeIf { it.id == id }) {
            findViewWithTag<View>(id)?.let { removeView(it) }
        }
    }

    fun getAttachmentIds(): List<String> = attachments.map { it.id }

    fun showPending(pending: PendingImageAttachment?) {
        if (pendingView?.tag == pending?.id) return
        pendingView?.let(::removeView)
        pendingView = pending?.let(::addPendingView)
    }

    private fun addPendingView(pending: PendingImageAttachment): View {
        val pendingView = inflateThumbnail(pending.id)
        pendingView.findViewById<View>(R.id.thumbnailLoading).isVisible = true
        pendingView.contentDescription = context.getString(R.string.duckChatImageAttachmentLoadingContentDescription)
        pendingView.setOnClickListener { onPendingRemoved?.invoke() }
        addView(pendingView)
        return pendingView
    }

    private fun addThumbnailView(attachment: ImageAttachment) {
        val thumbnailView = inflateThumbnail(attachment.id)
        val image = thumbnailView.findViewById<ImageView>(R.id.thumbnailImage)
        image.setImageBitmap(attachment.bitmap)
        thumbnailView.setOnClickListener {
            val id = attachment.id
            removeAttachmentById(id)
            onAttachmentRemoved?.invoke(id)
        }
        addView(thumbnailView)
    }

    private fun inflateThumbnail(id: String): View =
        LayoutInflater.from(context).inflate(R.layout.view_image_attachment_thumbnail, this, false).apply { tag = id }
}
