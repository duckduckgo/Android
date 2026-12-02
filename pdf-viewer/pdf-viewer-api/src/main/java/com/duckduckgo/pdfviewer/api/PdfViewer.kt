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
package com.duckduckgo.pdfviewer.api

import android.net.Uri

/**
 * Entry point to DuckDuckGo's native PDF viewer. Inject it at ActivityScope; the viewer is launched from the
 * injecting Activity.
 */
interface PdfViewer {
    /**
     * Opens the PDF at [fileUri] in the native viewer, showing [fileName] in the toolbar.
     *
     * [source] identifies where the open came from: it gates the external-open pixels (fired only for
     * [PdfViewerSource.EXTERNAL_INTENT]) and the back-navigation target (external opens land in the browser,
     * in-app opens return to the launching screen).
     *
     * @return true if the viewer was launched, false if it is not available on this device. On false, the
     * caller handles the file another way.
     */
    fun launch(fileUri: Uri, fileName: String, source: PdfViewerSource): Boolean
}

/** Where a [PdfViewer.launch] originated. */
enum class PdfViewerSource {
    /** Opened from another app via the system "Open with" handler. */
    EXTERNAL_INTENT,

    /** Opened in-app from the Downloads screen. */
    DOWNLOADS,
}
