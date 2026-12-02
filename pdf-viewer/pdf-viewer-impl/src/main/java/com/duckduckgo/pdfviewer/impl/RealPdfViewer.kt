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

import android.content.Context
import android.net.Uri
import com.duckduckgo.app.di.ActivityContext
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.navigation.api.GlobalActivityStarter
import com.duckduckgo.pdfviewer.api.PdfViewer
import com.duckduckgo.pdfviewer.api.PdfViewerSource
import dev.zacsweers.metro.ContributesBinding
import javax.inject.Inject

@ContributesBinding(ActivityScope::class)
class RealPdfViewer @Inject constructor(
    @ActivityContext private val context: Context,
    private val appBuildConfig: AppBuildConfig,
    private val globalActivityStarter: GlobalActivityStarter,
) : PdfViewer {

    override fun launch(fileUri: Uri, fileName: String, source: PdfViewerSource): Boolean {
        // androidx.pdf renders only on Android 12+.
        if (appBuildConfig.sdkInt < 31) return false
        globalActivityStarter.start(context, PdfViewerActivityParams(fileUri.toString(), fileName, source))
        return true
    }
}

internal data class PdfViewerActivityParams(
    val cachedFileUri: String,
    val fileName: String,
    val source: PdfViewerSource,
) : GlobalActivityStarter.ActivityParams
