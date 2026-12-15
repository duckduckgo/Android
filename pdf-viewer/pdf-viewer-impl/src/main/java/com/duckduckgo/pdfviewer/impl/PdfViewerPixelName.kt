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

import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.common.utils.plugins.pixel.PixelParamRemovalPlugin
import com.duckduckgo.common.utils.plugins.pixel.PixelParamRemovalPlugin.PixelParameter
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import javax.inject.Inject

internal enum class PdfViewerPixelName(override val pixelName: String) : Pixel.PixelName {
    PDF_RENDER_FAILURE("m_pdf_render_failure"),
    PDF_EXTERNAL_OPENED("m_pdf_external_opened"),
    PDF_EXTERNAL_OPENED_DAILY("m_pdf_external_opened_daily"),
    PDF_EXTERNAL_OPENED_UNIQUE("m_pdf_external_opened_unique"),
    PDF_EXTERNAL_RENDERED("m_pdf_external_rendered"),
}

@ContributesIntoSet(AppScope::class)
class PdfViewerPixelParamRemovalPlugin @Inject constructor() : PixelParamRemovalPlugin {
    override fun names(): List<Pair<String, Set<PixelParameter>>> {
        return PdfViewerPixelName.entries.map { it.pixelName to PixelParameter.removeAtb() }
    }
}
