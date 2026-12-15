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
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.navigation.api.GlobalActivityStarter
import com.duckduckgo.pdfviewer.api.PdfViewerSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class RealPdfViewerTest {

    private val activity: Activity = mock()
    private val appBuildConfig: AppBuildConfig = mock()
    private val globalActivityStarter: GlobalActivityStarter = mock()
    private val fileUri = Uri.parse("content://com.example.provider/files/doc.pdf")

    private val testee = RealPdfViewer(appBuildConfig, globalActivityStarter)

    @Test
    fun `when below Android 12 then the viewer is not available`() {
        whenever(appBuildConfig.sdkInt).thenReturn(30)

        assertFalse(testee.isAvailable())
    }

    @Test
    fun `when on Android 12 then the viewer is available`() {
        whenever(appBuildConfig.sdkInt).thenReturn(31)

        assertTrue(testee.isAvailable())
    }

    @Test
    fun `when launched below Android 12 then does not start the viewer`() {
        whenever(appBuildConfig.sdkInt).thenReturn(30)

        testee.launch(activity, fileUri, "doc.pdf", PdfViewerSource.IN_APP)

        verify(globalActivityStarter, never()).start(any(), any<GlobalActivityStarter.ActivityParams>(), anyOrNull())
    }

    @Test
    fun `when launched on Android 12 or later then starts the viewer from the given activity`() {
        whenever(appBuildConfig.sdkInt).thenReturn(31)

        testee.launch(activity, fileUri, "doc.pdf", PdfViewerSource.IN_APP)

        verify(globalActivityStarter).start(
            activity,
            PdfViewerActivityParams(fileUri.toString(), "doc.pdf", PdfViewerSource.IN_APP),
        )
    }

    @Test
    fun `when below Android 12 then creating the fragment throws`() {
        whenever(appBuildConfig.sdkInt).thenReturn(30)

        assertThrows(IllegalStateException::class.java) { testee.createFragment(fileUri) }
    }

    @Test
    fun `when on Android 12 then creating the fragment returns the viewer`() {
        whenever(appBuildConfig.sdkInt).thenReturn(31)

        assertTrue(testee.createFragment(fileUri) is DdgPdfViewerFragment)
    }

    @Test
    fun `when on Android 12 then the fragment renders the given file as an in-app open`() {
        whenever(appBuildConfig.sdkInt).thenReturn(31)

        val arguments = testee.createFragment(fileUri).requireArguments()

        assertEquals(fileUri.toString(), arguments.getString("file_uri"))
        assertFalse(arguments.getBoolean("external_open"))
    }
}
