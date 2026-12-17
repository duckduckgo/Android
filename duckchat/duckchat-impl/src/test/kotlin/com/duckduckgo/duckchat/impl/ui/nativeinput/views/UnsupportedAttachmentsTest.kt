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

import android.net.Uri
import com.duckduckgo.duckchat.impl.models.AIChatModel
import com.duckduckgo.duckchat.impl.ui.AttachmentViewModel.AttachmentState
import com.duckduckgo.duckchat.impl.ui.nativeinput.attachment.ImageAttachment
import com.duckduckgo.duckchat.impl.ui.nativeinput.attachment.PageContextAttachment
import com.duckduckgo.duckchat.impl.ui.nativeinput.attachment.PendingImageAttachment
import com.duckduckgo.duckchat.impl.ui.nativeinput.file.FileAttachment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.mockito.kotlin.mock

class UnsupportedAttachmentsTest {

    private val noFiles = model(supportsImages = false, fileTypes = emptyList())
    private val pdfAndImages = model(supportsImages = true, fileTypes = listOf(PDF))
    private val imagesOnly = model(supportsImages = true, fileTypes = emptyList())

    @Test
    fun whenNothingAttachedThenEveryModelIsSupported() {
        assertNull(AttachmentState().unsupportedBy(noFiles))
    }

    @Test
    fun whenPdfPageContextAndModelTakesNoFilesThenPdfIsUnsupported() {
        assertEquals(UnsupportedAttachments.PDF, pdfPageContext().unsupportedBy(noFiles))
    }

    @Test
    fun whenPdfPageContextAndModelTakesPdfThenSupported() {
        assertNull(pdfPageContext().unsupportedBy(pdfAndImages))
    }

    @Test
    fun whenWebPageContextThenSupportedByModelWithoutFiles() {
        val state = AttachmentState(pageContext = PageContextAttachment(title = "t", url = "https://example.com", tabId = "1"))

        assertNull(state.unsupportedBy(noFiles))
    }

    @Test
    fun whenOneImageAndModelTakesNoImagesThenImageIsUnsupported() {
        val state = AttachmentState(images = listOf(image()))

        assertEquals(UnsupportedAttachments.IMAGE, state.unsupportedBy(noFiles))
    }

    @Test
    fun whenLoadingImageAndModelTakesNoImagesThenImageIsUnsupported() {
        val state = AttachmentState(pendingImage = PendingImageAttachment("pending"))

        assertEquals(UnsupportedAttachments.IMAGE, state.unsupportedBy(noFiles))
    }

    @Test
    fun whenPdfFileAndImageAndOnlyPdfIsUnsupportedThenPdf() {
        val state = AttachmentState(images = listOf(image()), files = listOf(file(PDF)))

        assertEquals(UnsupportedAttachments.PDF, state.unsupportedBy(imagesOnly))
    }

    @Test
    fun whenSeveralAttachmentsAreUnsupportedThenSeveral() {
        val state = AttachmentState(images = listOf(image()), files = listOf(file(PDF)))

        assertEquals(UnsupportedAttachments.SEVERAL, state.unsupportedBy(noFiles))
    }

    @Test
    fun whenTwoPdfsAreUnsupportedThenSeveral() {
        val state = AttachmentState(files = listOf(file(PDF, id = "a"), file(PDF, id = "b")))

        assertEquals(UnsupportedAttachments.SEVERAL, state.unsupportedBy(noFiles))
    }

    @Test
    fun whenOneNonPdfFileIsUnsupportedThenSeveralCopy() {
        val state = AttachmentState(files = listOf(file("text/csv")))

        assertEquals(UnsupportedAttachments.SEVERAL, state.unsupportedBy(pdfAndImages))
    }

    @Test
    fun whenModelListsTypeWithDifferentCaseThenSupported() {
        val state = AttachmentState(files = listOf(file("Application/PDF")))

        assertNull(state.unsupportedBy(pdfAndImages))
    }

    @Test
    fun whenModelAcceptsWildcardTypeThenSupported() {
        val state = AttachmentState(files = listOf(file("text/csv")))

        assertNull(state.unsupportedBy(model(supportsImages = false, fileTypes = listOf("text/*"))))
    }

    private fun pdfPageContext() = AttachmentState(
        pageContext = PageContextAttachment(title = "doc.pdf", url = "https://example.com/doc.pdf", tabId = "1", mimeType = PDF),
    )

    private fun image() = ImageAttachment(id = "img", bitmap = mock(), base64Data = "data", format = "jpeg")

    private fun file(mimeType: String, id: String = "file") = FileAttachment(
        id = id,
        uri = mock<Uri>(),
        fileName = "f",
        mimeType = mimeType,
        sizeBytes = 1,
        base64Data = "data",
    )

    private fun model(supportsImages: Boolean, fileTypes: List<String>) = AIChatModel(
        id = "m",
        name = "m",
        displayName = "M",
        shortName = "M",
        accessTier = listOf("free"),
        isAccessible = true,
        supportsImageUpload = supportsImages,
        supportedFileTypes = fileTypes,
    )

    private companion object {
        const val PDF = "application/pdf"
    }
}
