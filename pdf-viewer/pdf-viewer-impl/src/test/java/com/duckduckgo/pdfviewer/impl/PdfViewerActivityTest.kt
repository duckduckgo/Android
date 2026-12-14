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

import android.content.Intent
import android.os.Bundle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.browser.api.ui.BrowserScreens.BrowserScreenNoParams
import com.duckduckgo.navigation.api.GlobalActivityStarter
import com.duckduckgo.navigation.api.getActivityParams
import com.duckduckgo.pdfviewer.api.PdfViewerSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.CALLS_REAL_METHODS
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.doNothing
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class PdfViewerActivityTest {

    @Test
    fun `activity params round-trip through the intent`() {
        val uri = "file:///data/user/0/com.example/cache/pdf_cache/doc.pdf"
        val params = PdfViewerActivityParams(uri, "doc.pdf", PdfViewerSource.EXTERNAL_APP)
        val intent = intentWithParams(params)

        assertEquals(params, intent.getActivityParams(PdfViewerActivityParams::class.java))
    }

    @Test
    fun `activity params never print the file uri or the file name`() {
        val params = PdfViewerActivityParams("file:///data/user/0/com.example/cache/pdf_cache/secret.pdf", "secret.pdf", PdfViewerSource.IN_APP)

        assertFalse(params.toString().contains("secret"))
    }

    /**
     * Runs the real Up handling on a partial mock, since building the injected activity isn't practical here.
     */
    @Test
    fun `when the browser has no intent then up from an external open finishes without starting anything`() {
        val globalActivityStarter: GlobalActivityStarter = mock()
        val activity: PdfViewerActivity = mock(defaultAnswer = CALLS_REAL_METHODS)
        activity.globalActivityStarter = globalActivityStarter
        PdfViewerActivity::class.java.getDeclaredField("source").apply { isAccessible = true }.set(activity, PdfViewerSource.EXTERNAL_APP)
        doNothing().whenever(activity).finish()
        doNothing().whenever(activity).startActivities(any<Array<Intent>>(), anyOrNull<Bundle>())

        activity.onSupportNavigateUp()

        verify(globalActivityStarter).startIntent(activity, BrowserScreenNoParams)
        verify(activity).finish()
        verify(activity, never()).startActivities(any<Array<Intent>>(), anyOrNull<Bundle>())
    }

    @Test
    fun `when opened in app then up finishes without starting the browser`() {
        val globalActivityStarter: GlobalActivityStarter = mock()
        val activity: PdfViewerActivity = mock(defaultAnswer = CALLS_REAL_METHODS)
        activity.globalActivityStarter = globalActivityStarter
        PdfViewerActivity::class.java.getDeclaredField("source").apply { isAccessible = true }.set(activity, PdfViewerSource.IN_APP)
        doNothing().whenever(activity).finish()

        activity.onSupportNavigateUp()

        verify(globalActivityStarter, never()).startIntent(any(), any<GlobalActivityStarter.ActivityParams>())
        verify(activity).finish()
    }

    private fun intentWithParams(params: PdfViewerActivityParams): Intent =
        Intent().putExtra("ACTIVITY_SERIALIZABLE_PARAMETERS_ARG", params)
}
