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
package com.duckduckgo.pdfviewer.impl

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.app.statistics.pixels.Pixel
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify

@RunWith(AndroidJUnit4::class)
class DdgPdfViewerFragmentTest {

    private val pixel: Pixel = mock()
    private val fileUri = Uri.parse("content://com.example.provider/files/doc.pdf")

    @Test
    fun `when the document fails to load repeatedly then the render failure fires once`() {
        val fragment = viewer(externalOpen = false)

        fragment.onLoadDocumentError(RuntimeException())
        fragment.onLoadDocumentError(RuntimeException())

        verify(pixel, times(1)).fire(PdfViewerPixelName.PDF_RENDER_FAILURE, mapOf("error_type" to "unknown"))
    }

    @Test
    fun `when an external open renders repeatedly then the external rendered pixel fires once`() {
        val fragment = viewer(externalOpen = true)

        fragment.onLoadDocumentSuccess()
        fragment.onLoadDocumentSuccess()

        verify(pixel, times(1)).fire(PdfViewerPixelName.PDF_EXTERNAL_RENDERED)
    }

    @Test
    fun `when an in-app open renders then no external rendered pixel fires`() {
        val fragment = viewer(externalOpen = false)

        fragment.onLoadDocumentSuccess()

        verify(pixel, never()).fire(any<Pixel.PixelName>(), any(), any(), any())
    }

    private fun viewer(externalOpen: Boolean): DdgPdfViewerFragment =
        DdgPdfViewerFragment.newInstance(fileUri, externalOpen).also { it.pixel = pixel }
}
