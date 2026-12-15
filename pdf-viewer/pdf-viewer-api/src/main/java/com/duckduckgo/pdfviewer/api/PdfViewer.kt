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

import android.app.Activity
import android.net.Uri
import androidx.fragment.app.Fragment

/** DuckDuckGo's native PDF viewer, shown on its own screen ([launch]) or inside the caller's layout ([createFragment]). */
interface PdfViewer {

    /** Whether this device supports the viewer. Call [launch] and [createFragment] only when this is true. */
    fun isAvailable(): Boolean

    /**
     * Opens the PDF on the viewer's own screen. Does nothing if [isAvailable] is false.
     *
     * @param fileUri a URI DuckDuckGo can read while the viewer is open. Don't pass a URI from another app, copy the file first.
     * @param fileName the title shown on the screen.
     */
    fun launch(activity: Activity, fileUri: Uri, fileName: String, source: PdfViewerSource)

    /**
     * Creates a Fragment that renders the PDF inside the caller's layout.
     *
     * @param fileUri same rule as in [launch].
     * @throws IllegalStateException if [isAvailable] is false.
     */
    fun createFragment(fileUri: Uri): Fragment
}

/** Where a [PdfViewer.launch] comes from. Decides where Back and Up lead. */
enum class PdfViewerSource {
    /** Another app handed over the PDF. Back and Up open the browser. */
    EXTERNAL_APP,

    /** A DuckDuckGo screen opened the PDF. Back and Up return to it. */
    IN_APP,
}
