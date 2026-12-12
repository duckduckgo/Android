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

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import androidx.core.net.toUri
import androidx.core.os.bundleOf
import androidx.pdf.viewer.fragment.PdfViewerFragmentV2
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.di.android.support.AndroidSupportInjection
import com.duckduckgo.di.scopes.FragmentScope
import javax.inject.Inject

/**
 * Renders the PDF passed to [newInstance] with a DDG-flavored Material3 theme overlay, and owns the render pixels.
 */
@SuppressLint("RestrictedApi")
@InjectWith(FragmentScope::class)
class DdgPdfViewerFragment : PdfViewerFragmentV2() {

    @Inject
    lateinit var pixel: Pixel

    // The library replays the last load result each time the fragment returns to STARTED, so each pixel is
    // reported at most once per viewer, across recreation.
    private var renderFailureReported = false
    private var externalRenderedReported = false

    override fun onAttach(context: Context) {
        AndroidSupportInjection.inject(this)
        super.onAttach(context)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            // On restore, the library's view model reloads the document from its own saved state.
            requireArguments().getString(ARG_FILE_URI)?.let { documentUri = it.toUri() }
        } else {
            renderFailureReported = savedInstanceState.getBoolean(KEY_RENDER_FAILURE_REPORTED)
            externalRenderedReported = savedInstanceState.getBoolean(KEY_EXTERNAL_RENDERED_REPORTED)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_RENDER_FAILURE_REPORTED, renderFailureReported)
        outState.putBoolean(KEY_EXTERNAL_RENDERED_REPORTED, externalRenderedReported)
    }

    override fun onGetLayoutInflater(savedInstanceState: Bundle?): LayoutInflater {
        val inflater = super.onGetLayoutInflater(savedInstanceState)
        val themedContext = ContextThemeWrapper(
            inflater.context,
            R.style.Widget_DuckDuckGo_PdfViewer,
        )
        return inflater.cloneInContext(themedContext)
    }

    override fun onLoadDocumentSuccess() {
        super.onLoadDocumentSuccess()
        if (requireArguments().getBoolean(ARG_EXTERNAL_OPEN) && !externalRenderedReported) {
            externalRenderedReported = true
            pixel.fire(PdfViewerPixelName.PDF_EXTERNAL_RENDERED)
        }
    }

    override fun onLoadDocumentError(throwable: Throwable) {
        super.onLoadDocumentError(throwable)
        if (!renderFailureReported) {
            renderFailureReported = true
            pixel.fire(PdfViewerPixelName.PDF_RENDER_FAILURE, parameters = mapOf("error_type" to "unknown"))
        }
    }

    companion object {
        private const val ARG_FILE_URI = "file_uri"
        private const val ARG_EXTERNAL_OPEN = "external_open"
        private const val KEY_RENDER_FAILURE_REPORTED = "render_failure_reported"
        private const val KEY_EXTERNAL_RENDERED_REPORTED = "external_rendered_reported"

        /**
         * @param externalOpen true when another app handed over the PDF, so a successful render counts as an external render.
         */
        fun newInstance(fileUri: Uri, externalOpen: Boolean): DdgPdfViewerFragment =
            DdgPdfViewerFragment().apply {
                arguments = bundleOf(
                    ARG_FILE_URI to fileUri.toString(),
                    ARG_EXTERNAL_OPEN to externalOpen,
                )
            }
    }
}
