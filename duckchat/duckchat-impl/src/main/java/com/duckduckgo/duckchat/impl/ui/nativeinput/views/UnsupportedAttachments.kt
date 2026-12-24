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

import androidx.annotation.StringRes
import com.duckduckgo.duckchat.impl.DuckChatConstants.PDF_MIME_TYPE
import com.duckduckgo.duckchat.impl.R
import com.duckduckgo.duckchat.impl.models.AIChatModel
import com.duckduckgo.duckchat.impl.ui.AttachmentViewModel.AttachmentState

enum class UnsupportedAttachments(@StringRes val reasonRes: Int) {
    PDF(R.string.duckAiModelPickerPdfNotSupported),
    IMAGE(R.string.duckAiModelPickerImageNotSupported),
    SEVERAL(R.string.duckAiModelPickerAttachmentsNotSupported),
}

internal fun AttachmentState.unsupportedBy(model: AIChatModel): UnsupportedAttachments? {
    val imageCount = images.size + if (pendingImage != null) 1 else 0
    val unsupportedImages = if (model.supportsImageUpload) 0 else imageCount
    val fileTypes = files.map { it.mimeType } + listOfNotNull(pageContext?.mimeType?.takeIf { it.isNotEmpty() })
    val unsupportedFiles = fileTypes.filterNot { model.acceptsFileType(it) }
    return when (unsupportedImages + unsupportedFiles.size) {
        0 -> null
        1 -> when {
            unsupportedImages == 1 -> UnsupportedAttachments.IMAGE
            unsupportedFiles.single().equals(PDF_MIME_TYPE, ignoreCase = true) -> UnsupportedAttachments.PDF
            else -> UnsupportedAttachments.SEVERAL
        }
        else -> UnsupportedAttachments.SEVERAL
    }
}

private fun AIChatModel.acceptsFileType(mimeType: String): Boolean = supportedFileTypes.any { accepted ->
    accepted.equals(mimeType, ignoreCase = true) ||
        (accepted.endsWith("/*") && mimeType.startsWith(accepted.removeSuffix("*"), ignoreCase = true))
}
