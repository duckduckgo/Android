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

package com.duckduckgo.downloads.impl

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.WorkManager
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.downloads.api.DownloadFailReason
import com.duckduckgo.downloads.api.FileDownloader.PendingFileDownload
import kotlinx.coroutines.test.TestScope
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import java.io.File

@RunWith(AndroidJUnit4::class)
class AndroidFileDownloaderTest {

    private val callback: FileDownloadCallback = mock()
    private val workManager: WorkManager = mock()
    private val downloader = AndroidFileDownloader(
        dataUriDownloader = mock(),
        callback = callback,
        workManager = workManager,
        coroutineScope = TestScope(),
        dispatcherProvider = mock(),
    )

    @Test
    fun whenWorkerInputExceedsTheSizeLimitThenDownloadFails() {
        assertDownloadFailsWithContentDisposition("attachment; filename=\"" + "a".repeat(11_000) + ".pdf\"")
    }

    @Test
    fun whenWorkerInputContainsAnUnserializableFieldThenDownloadFails() {
        assertDownloadFailsWithContentDisposition("attachment; filename=\"" + "a".repeat(66_000) + ".pdf\"")
    }

    private fun assertDownloadFailsWithContentDisposition(contentDisposition: String) {
        val url = "https://example.com/file.pdf"
        val pending = PendingFileDownload(
            url = url,
            contentDisposition = contentDisposition,
            subfolder = "Download",
            directory = File("/storage/emulated/0/Download"),
            browserMode = BrowserMode.REGULAR,
        )

        downloader.enqueueDownload(pending)

        verify(callback).onError(url = url, reason = DownloadFailReason.Other)
        verifyNoInteractions(workManager)
    }
}
