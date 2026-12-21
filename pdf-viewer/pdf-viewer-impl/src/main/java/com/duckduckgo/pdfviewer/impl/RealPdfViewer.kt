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

import android.app.Activity
import android.net.Uri
import androidx.fragment.app.Fragment
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.navigation.api.GlobalActivityStarter
import com.duckduckgo.pdfviewer.api.PdfViewer
import com.duckduckgo.pdfviewer.api.PdfViewerSource
import dev.zacsweers.metro.ContributesBinding
import logcat.LogPriority.WARN
import logcat.logcat
import javax.inject.Inject

@ContributesBinding(AppScope::class)
class RealPdfViewer @Inject constructor(
    private val appBuildConfig: AppBuildConfig,
    private val globalActivityStarter: GlobalActivityStarter,
) : PdfViewer {

    // androidx.pdf declares minSdk 31.
    override fun isAvailable(): Boolean = appBuildConfig.sdkInt >= 31

    override fun launch(activity: Activity, fileUri: Uri, fileName: String, source: PdfViewerSource) {
        if (!isAvailable()) {
            logcat(WARN) { "PdfViewer.launch called while the viewer is unavailable, nothing opened" }
            return
        }
        globalActivityStarter.start(activity, PdfViewerActivityParams(fileUri.toString(), fileName, source))
    }

    override fun createFragment(fileUri: Uri): Fragment {
        check(isAvailable()) { "PdfViewer.isAvailable() is false on this device" }
        return DdgPdfViewerFragment.newInstance(fileUri, externalOpen = false)
    }
}

internal data class PdfViewerActivityParams(
    val cachedFileUri: String,
    val fileName: String,
    val source: PdfViewerSource,
) : GlobalActivityStarter.ActivityParams {
    // GlobalActivityStarter logs the params it starts; keep the file location and name out of logs.
    override fun toString(): String = "PdfViewerActivityParams(source=$source)"
}
