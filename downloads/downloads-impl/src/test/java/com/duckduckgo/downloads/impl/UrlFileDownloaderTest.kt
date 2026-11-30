/*
 * Copyright (c) 2022 DuckDuckGo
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

import android.annotation.SuppressLint
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.utils.network.CookieSource
import com.duckduckgo.common.utils.network.SavedBasicAuthAuthenticator
import com.duckduckgo.downloads.api.DownloadFailReason
import com.duckduckgo.downloads.api.FileDownloader
import com.duckduckgo.downloads.api.model.DownloadItem
import com.duckduckgo.downloads.impl.feature.FileDownloadFeature
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle
import kotlinx.coroutines.test.runTest
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.ArgumentMatchers.anyString
import org.mockito.kotlin.*
import retrofit2.Call
import retrofit2.Response
import java.io.File
import java.io.IOException

@SuppressLint("DenyListedApi")
class UrlFileDownloaderTest {
    @get:Rule
    @Suppress("unused")
    val coroutineRule = CoroutineTestRule()

    private val downloadFileService: DownloadFileService = mock()
    private val call: Call<ResponseBody> = mock()
    private lateinit var realFileDownloadManager: RealUrlFileDownloadCallManager

    private lateinit var urlFileDownloader: UrlFileDownloader

    private val fileDownloadFeature = FakeFeatureToggleFactory.create(FileDownloadFeature::class.java)

    private var credentialsByTypedOnOrigin: Map<Pair<String, String>, Pair<String, String>> = emptyMap()
    private val savedBasicAuthAuthenticator = SavedBasicAuthAuthenticator { url, realm ->
        credentialsByTypedOnOrigin["${url.scheme}://${url.host}:${url.port}" to realm]
    }

    @Before
    fun setup() {
        realFileDownloadManager = RealUrlFileDownloadCallManager()
        whenever(downloadFileService.downloadFile(anyOrNull(), anyOrNull(), anyOrNull(), anyString())).thenReturn(call)

        urlFileDownloader = UrlFileDownloader(
            downloadFileService,
            realFileDownloadManager,
            FakeCookieManagerWrapper(),
            fileDownloadFeature = fileDownloadFeature,
            savedBasicAuthAuthenticator = savedBasicAuthAuthenticator,
        )
    }

    @Test
    fun whenDownloadFileSuccessfulThenCallOnStartInProgressAndSuccessCallbacks() = runTest {
        val pendingFileDownload = buildPendingDownload("https://example.com/file.txt")
        val filename = "file.txt"
        val downloadCallback = mock<DownloadCallback>()

        whenever(call.execute()).thenReturn(Response.success("success".toResponseBody()))

        urlFileDownloader.downloadFile(pendingFileDownload, filename, downloadCallback)

        verify(downloadCallback).onStart(any())
        verify(downloadCallback).onProgress(any(), eq(filename), eq(100))
        verify(downloadCallback).onSuccess(any(), eq("success".length.toLong()), eq(File(pendingFileDownload.directory, filename)), anyOrNull())
    }

    @Test
    fun whenDownloadFileFailedAsCancelledThenCallOnCancelCallback() = runTest {
        val pendingFileDownload = buildPendingDownload("https://example.com/file.txt")
        val filename = "file.txt"
        val downloadCallback = mock<DownloadCallback>()

        whenever(call.isCanceled).thenReturn(true)
        whenever(call.execute()).thenReturn(Response.success("success".toResponseBody()))
        // this is hacky, but it is to throw while writing file, which will cause response success but on error path
        whenever(downloadCallback.onProgress(any(), any(), any())).thenThrow(IllegalStateException("hacky throw"))

        urlFileDownloader.downloadFile(pendingFileDownload, filename, downloadCallback)

        verify(downloadCallback).onStart(any())
        verify(downloadCallback).onProgress(any(), any(), any())
        verify(downloadCallback, never()).onSuccess(any(), any(), any(), anyOrNull())
        verify(downloadCallback, never()).onError(any(), any(), any())

        verify(downloadCallback).onCancel(any())
    }

    @Test
    fun whenDownloadFileFailedAsWriteErrorThenCallOnCancelCallback() = runTest {
        val pendingFileDownload = buildPendingDownload("https://example.com/file.txt")
        val filename = "file.txt"
        val downloadCallback = mock<DownloadCallback>()

        whenever(call.isCanceled).thenReturn(false)
        whenever(call.execute()).thenReturn(Response.success("success".toResponseBody()))
        // this is hacky, but it is to throw while writing file, which will cause response success but on error path
        whenever(downloadCallback.onProgress(any(), any(), any())).thenThrow(IllegalStateException("hacky throw"))

        urlFileDownloader.downloadFile(pendingFileDownload, filename, downloadCallback)

        verify(downloadCallback).onStart(any())
        verify(downloadCallback).onProgress(any(), any(), any())
        verify(downloadCallback, never()).onSuccess(any(), any(), any(), anyOrNull())
        verify(downloadCallback, never()).onCancel(any())

        verify(downloadCallback).onError(any(), any(), eq(DownloadFailReason.Other))
    }

    @Test
    fun whenDownloadFileFailedAsErrorThenCallOnErrorCallback() = runTest {
        val pendingFileDownload = buildPendingDownload("https://example.com/file.txt")
        val filename = "file.txt"
        val downloadCallback = mock<DownloadCallback>()

        whenever(call.execute()).thenReturn(Response.error(400, "error".toResponseBody()))

        urlFileDownloader.downloadFile(pendingFileDownload, filename, downloadCallback)

        verify(downloadCallback).onStart(any())
        verify(downloadCallback, never()).onProgress(any(), any(), any())
        verify(downloadCallback, never()).onSuccess(any(), any(), any(), anyOrNull())
        verify(downloadCallback, never()).onCancel(any())

        verify(downloadCallback).onError(any(), any(), any())
    }

    @Test
    fun whenDownloadFileSucceedsAsCancelledThenCallOnCancelCallback() = runTest {
        val pendingFileDownload = buildPendingDownload("https://example.com/file.txt")
        val filename = "file.txt"
        val downloadCallback = mock<DownloadCallback>()

        whenever(call.isCanceled).thenReturn(true)
        whenever(call.execute()).thenReturn(Response.success("success".toResponseBody()))
        // this is hacky, but it is to throw while writing file, which will cause response success but on error path
        whenever(downloadCallback.onProgress(any(), any(), any())).thenThrow(IllegalStateException("hacky throw"))

        urlFileDownloader.downloadFile(pendingFileDownload, filename, downloadCallback)

        verify(downloadCallback).onStart(any())
        verify(downloadCallback).onProgress(any(), any(), any())
        verify(downloadCallback, never()).onSuccess(any(), any(), any(), anyOrNull())

        verify(downloadCallback).onCancel(any())
        verify(downloadCallback, never()).onError(any(), any(), any())
    }

    @Test
    fun whenDownloadFileSucceedsAsFailedToWriteThenCallOnErrorCallback() = runTest {
        val pendingFileDownload = buildPendingDownload("https://example.com/file.txt")
        val filename = "file.txt"
        val downloadCallback = mock<DownloadCallback>()

        whenever(call.isCanceled).thenReturn(false)
        whenever(call.execute()).thenReturn(Response.success("success".toResponseBody()))
        // this is hacky, but it is to throw while writing file, which will cause response success but on error path
        whenever(downloadCallback.onProgress(any(), any(), any())).thenThrow(IllegalStateException("hacky throw"))

        urlFileDownloader.downloadFile(pendingFileDownload, filename, downloadCallback)

        verify(downloadCallback).onStart(any())
        verify(downloadCallback).onProgress(any(), any(), any())
        verify(downloadCallback, never()).onSuccess(any(), any(), any(), anyOrNull())

        verify(downloadCallback, never()).onCancel(any())
        verify(downloadCallback, never()).onError(eq(pendingFileDownload.url), any(), eq(DownloadFailReason.ConnectionRefused))
    }

    @Test
    fun whenFeatureFlagEnabledThenCookieHeaderOmittedForEmptyCookies() = runTest {
        fileDownloadFeature.omitEmptyCookieHeader().setRawStoredState(Toggle.State(enable = true))

        val pendingFileDownload = buildPendingDownload("https://example.com/file.txt")
        urlFileDownloader.downloadFile(pendingFileDownload, "file.txt", mock<DownloadCallback>())

        val cookies = argumentCaptor<CookieSource>()
        verify(downloadFileService).downloadFile(cookies = cookies.capture(), authorization = anyOrNull(), userAgent = anyOrNull(), urlString = any())
        assertEquals(null, cookies.firstValue.cookieHeader("https://example.com/file.txt"))
    }

    @Test
    fun whenFeatureFlagDisabledThenCookieHeaderEmptyStringForEmptyCookies() = runTest {
        fileDownloadFeature.omitEmptyCookieHeader().setRawStoredState(Toggle.State(enable = false))

        val pendingFileDownload = buildPendingDownload("https://example.com/file.txt")
        urlFileDownloader.downloadFile(pendingFileDownload, "file.txt", mock<DownloadCallback>())

        val cookies = argumentCaptor<CookieSource>()
        verify(downloadFileService).downloadFile(cookies = cookies.capture(), authorization = anyOrNull(), userAgent = anyOrNull(), urlString = any())
        assertEquals("", cookies.firstValue.cookieHeader("https://example.com/file.txt"))
    }

    @Test
    fun whenFeatureFlagEnabledAndCookieNotNullThenCookieHeaderIncluded() = runTest {
        fileDownloadFeature.omitEmptyCookieHeader().setRawStoredState(Toggle.State(enable = true))

        val urlFileDownloader = UrlFileDownloader(
            downloadFileService,
            realFileDownloadManager,
            FakeCookieManagerWrapper("session=abc123; token=xyz"),
            fileDownloadFeature = fileDownloadFeature,
            savedBasicAuthAuthenticator = savedBasicAuthAuthenticator,
        )

        val pendingFileDownload = buildPendingDownload("https://example.com/file.txt")
        urlFileDownloader.downloadFile(pendingFileDownload, "file.txt", mock<DownloadCallback>())

        val cookies = argumentCaptor<CookieSource>()
        verify(downloadFileService).downloadFile(cookies = cookies.capture(), authorization = anyOrNull(), userAgent = anyOrNull(), urlString = any())
        assertEquals("session=abc123; token=xyz", cookies.firstValue.cookieHeader("https://example.com/file.txt"))
    }

    @Test
    fun whenFeatureFlagDisabledAndCookieNotNullThenCookieHeaderIncluded() = runTest {
        fileDownloadFeature.omitEmptyCookieHeader().setRawStoredState(Toggle.State(enable = false))

        val urlFileDownloader = UrlFileDownloader(
            downloadFileService,
            realFileDownloadManager,
            FakeCookieManagerWrapper("session=abc123; token=xyz"),
            fileDownloadFeature = fileDownloadFeature,
            savedBasicAuthAuthenticator = savedBasicAuthAuthenticator,
        )

        val pendingFileDownload = buildPendingDownload("https://example.com/file.txt")
        urlFileDownloader.downloadFile(pendingFileDownload, "file.txt", mock<DownloadCallback>())

        val cookies = argumentCaptor<CookieSource>()
        verify(downloadFileService).downloadFile(cookies = cookies.capture(), authorization = anyOrNull(), userAgent = anyOrNull(), urlString = any())
        assertEquals("session=abc123; token=xyz", cookies.firstValue.cookieHeader("https://example.com/file.txt"))
    }

    @Test
    fun whenPendingDownloadHasUserAgentThenDownloadRequestUsesIt() = runTest {
        val browserUserAgent = "Mozilla/5.0 (Linux; Android 10; K) Chrome/157.0.0.0 Mobile Safari/537.36"

        val pendingFileDownload = buildPendingDownload("https://example.com/file.txt", userAgent = browserUserAgent)
        urlFileDownloader.downloadFile(pendingFileDownload, "file.txt", mock<DownloadCallback>())

        verify(
            downloadFileService,
        ).downloadFile(cookies = anyOrNull(), authorization = anyOrNull(), userAgent = eq(browserUserAgent), urlString = any())
    }

    @Test
    fun whenPendingDownloadUserAgentHasNonAsciiCharactersThenDownloadRequestKeepsTheDefaultUserAgent() = runTest {
        val nonAsciiUserAgent = "Mozilla/5.0 (Linux; Android 12; 小米 Build/S1; wv) AppleWebKit/537.36 Chrome/157.0.0.0 Mobile Safari/537.36"

        val pendingFileDownload = buildPendingDownload("https://example.com/file.txt", userAgent = nonAsciiUserAgent)
        urlFileDownloader.downloadFile(pendingFileDownload, "file.txt", mock<DownloadCallback>())

        verify(downloadFileService).downloadFile(cookies = anyOrNull(), authorization = anyOrNull(), userAgent = eq(null), urlString = any())
    }

    @Test
    fun whenARequestOfTheDownloadGoesToAnotherUrlThenItsCookiesAreLookedUpForThatUrl() = runTest {
        fileDownloadFeature.omitEmptyCookieHeader().setRawStoredState(Toggle.State(enable = true))
        val cookiesByUrl = mapOf("https://example.com/file.txt" to "session=abc123", "https://cdn.example.net/file.txt" to "edge=1")
        val urlFileDownloader = UrlFileDownloader(
            downloadFileService,
            realFileDownloadManager,
            object : CookieManagerWrapper {
                override fun getCookie(url: String, browserMode: BrowserMode): String? = cookiesByUrl[url]
            },
            fileDownloadFeature = fileDownloadFeature,
            savedBasicAuthAuthenticator = savedBasicAuthAuthenticator,
        )

        urlFileDownloader.downloadFile(buildPendingDownload("https://example.com/file.txt"), "file.txt", mock<DownloadCallback>())

        val cookies = argumentCaptor<CookieSource>()
        verify(downloadFileService).downloadFile(cookies = cookies.capture(), authorization = anyOrNull(), userAgent = anyOrNull(), urlString = any())
        assertEquals("edge=1", cookies.firstValue.cookieHeader("https://cdn.example.net/file.txt"))
        assertEquals(null, cookies.firstValue.cookieHeader("https://other.example.org/file.txt"))
    }

    @Test
    fun whenServerAsksForBasicAuthAndCredentialsAreSavedThenRetriesWithThemAndSucceeds() = runTest {
        credentialsByTypedOnOrigin = mapOf(("https://example.com:443" to "files") to ("user" to "pass"))
        val pendingFileDownload = buildPendingDownload("https://example.com/file.txt")
        val filename = "file.txt"
        val downloadCallback = mock<DownloadCallback>()
        val authorizedCall: Call<ResponseBody> = mock()
        whenever(call.execute()).thenReturn(unauthorized("https://example.com/file.txt"))
        whenever(downloadFileService.downloadFile(anyOrNull(), eq("Basic dXNlcjpwYXNz"), anyOrNull(), eq("https://example.com/file.txt")))
            .thenReturn(authorizedCall)
        whenever(authorizedCall.execute()).thenReturn(Response.success("success".toResponseBody()))

        urlFileDownloader.downloadFile(pendingFileDownload, filename, downloadCallback)

        verify(downloadCallback).onSuccess(any(), eq("success".length.toLong()), eq(File(pendingFileDownload.directory, filename)), anyOrNull())
        verify(downloadCallback, never()).onError(any(), any(), any())
    }

    @Test
    fun whenServerAsksForBasicAuthThenTheRetryKeepsThePendingDownloadsUserAgent() = runTest {
        val browserUserAgent = "Mozilla/5.0 (Linux; Android 10; K) Chrome/157.0.0.0 Mobile Safari/537.36"
        credentialsByTypedOnOrigin = mapOf(("https://example.com:443" to "files") to ("user" to "pass"))
        val pendingFileDownload = buildPendingDownload("https://example.com/file.txt", userAgent = browserUserAgent)
        val authorizedCall: Call<ResponseBody> = mock()
        whenever(call.execute()).thenReturn(unauthorized("https://example.com/file.txt"))
        whenever(downloadFileService.downloadFile(anyOrNull(), eq("Basic dXNlcjpwYXNz"), anyOrNull(), anyString())).thenReturn(authorizedCall)
        whenever(authorizedCall.execute()).thenReturn(Response.success("success".toResponseBody()))

        urlFileDownloader.downloadFile(pendingFileDownload, "file.txt", mock<DownloadCallback>())

        verify(downloadFileService).downloadFile(anyOrNull(), eq("Basic dXNlcjpwYXNz"), eq(browserUserAgent), eq("https://example.com/file.txt"))
    }

    @Test
    fun whenServerAsksForBasicAuthAndNoCredentialsAreSavedThenFailsWithoutRetrying() = runTest {
        val pendingFileDownload = buildPendingDownload("https://example.com/file.txt")
        val downloadCallback = mock<DownloadCallback>()
        whenever(call.execute()).thenReturn(unauthorized("https://example.com/file.txt"))

        urlFileDownloader.downloadFile(pendingFileDownload, "file.txt", downloadCallback)

        verify(downloadCallback).onError(eq("https://example.com/file.txt"), any(), eq(DownloadFailReason.ConnectionRefused))
        verify(downloadFileService, times(1)).downloadFile(anyOrNull(), anyOrNull(), anyOrNull(), anyString())
    }

    @Test
    fun whenServerAsksForBasicAuthAfterRedirectWithinTheOriginThenOnlyTheChallengingUrlIsRetriedWithCredentials() = runTest {
        credentialsByTypedOnOrigin = mapOf(("https://example.com:443" to "files") to ("user" to "pass"))
        val pendingFileDownload = buildPendingDownload("https://example.com/file.txt")
        val filename = "file.txt"
        val downloadCallback = mock<DownloadCallback>()
        val authorizedCall: Call<ResponseBody> = mock()
        whenever(call.execute()).thenReturn(unauthorized("https://example.com/files/file.txt", redirectedFrom = "https://example.com/file.txt"))
        whenever(downloadFileService.downloadFile(anyOrNull(), eq("Basic dXNlcjpwYXNz"), anyOrNull(), eq("https://example.com/files/file.txt")))
            .thenReturn(authorizedCall)
        whenever(authorizedCall.execute()).thenReturn(Response.success("success".toResponseBody()))

        urlFileDownloader.downloadFile(pendingFileDownload, filename, downloadCallback)

        verify(downloadFileService, never()).downloadFile(anyOrNull(), eq("Basic dXNlcjpwYXNz"), anyOrNull(), eq("https://example.com/file.txt"))
        verify(downloadCallback).onSuccess(any(), eq("success".length.toLong()), eq(File(pendingFileDownload.directory, filename)), anyOrNull())
    }

    @Test
    fun whenPlainHttpAsksForBasicAuthForCredentialsTypedOnHttpsThenFailsWithoutSendingThem() = runTest {
        credentialsByTypedOnOrigin = mapOf(("https://example.com:443" to "files") to ("user" to "pass"))
        val pendingFileDownload = buildPendingDownload("http://example.com/file.txt")
        val downloadCallback = mock<DownloadCallback>()
        whenever(call.execute()).thenReturn(unauthorized("http://example.com/file.txt"))

        urlFileDownloader.downloadFile(pendingFileDownload, "file.txt", downloadCallback)

        verify(downloadFileService, never()).downloadFile(anyOrNull(), eq("Basic dXNlcjpwYXNz"), anyOrNull(), anyString())
        verify(downloadCallback).onError(eq("http://example.com/file.txt"), any(), eq(DownloadFailReason.ConnectionRefused))
    }

    @Test
    fun whenServerAsksForBasicAuthAfterRedirectToAnotherHostThenFailsWithoutSendingCredentials() = runTest {
        credentialsByTypedOnOrigin = mapOf(("https://example.com:443" to "files") to ("user" to "pass"))
        val pendingFileDownload = buildPendingDownload("https://example.com/file.txt")
        val downloadCallback = mock<DownloadCallback>()
        whenever(call.execute()).thenReturn(unauthorized("https://files.example.com/file.txt", redirectedFrom = "https://example.com/file.txt"))

        urlFileDownloader.downloadFile(pendingFileDownload, "file.txt", downloadCallback)

        verify(downloadFileService, never()).downloadFile(anyOrNull(), eq("Basic dXNlcjpwYXNz"), anyOrNull(), anyString())
        verify(downloadCallback).onError(eq("https://example.com/file.txt"), any(), eq(DownloadFailReason.ConnectionRefused))
    }

    @Test
    fun whenAuthorizedRetryIsCancelledThenCallOnCancelCallback() = runTest {
        credentialsByTypedOnOrigin = mapOf(("https://example.com:443" to "files") to ("user" to "pass"))
        val pendingFileDownload = buildPendingDownload("https://example.com/file.txt")
        val downloadCallback = mock<DownloadCallback>()
        val authorizedCall: Call<ResponseBody> = mock()
        whenever(call.execute()).thenReturn(unauthorized("https://example.com/file.txt"))
        whenever(downloadFileService.downloadFile(anyOrNull(), eq("Basic dXNlcjpwYXNz"), anyOrNull(), anyString())).thenReturn(authorizedCall)
        whenever(authorizedCall.execute()).thenReturn(Response.success("success".toResponseBody()))
        whenever(authorizedCall.isCanceled).thenReturn(true)
        whenever(downloadCallback.onProgress(any(), any(), any())).thenThrow(IllegalStateException("hacky throw"))

        urlFileDownloader.downloadFile(pendingFileDownload, "file.txt", downloadCallback)

        verify(downloadCallback).onCancel(any())
        verify(downloadCallback, never()).onError(any(), any(), any())
    }

    @Test
    fun whenDownloadIsRemovedThenAuthorizedRetryIsCancelled() = runTest {
        credentialsByTypedOnOrigin = mapOf(("https://example.com:443" to "files") to ("user" to "pass"))
        val pendingFileDownload = buildPendingDownload("https://example.com/file.txt")
        val downloadCallback = mock<DownloadCallback>()
        val authorizedCall: Call<ResponseBody> = mock()
        whenever(call.execute()).thenReturn(unauthorized("https://example.com/file.txt"))
        whenever(downloadFileService.downloadFile(anyOrNull(), eq("Basic dXNlcjpwYXNz"), anyOrNull(), anyString())).thenReturn(authorizedCall)
        whenever(authorizedCall.execute()).thenReturn(Response.success("success".toResponseBody()))

        urlFileDownloader.downloadFile(pendingFileDownload, "file.txt", downloadCallback)
        val downloadItem = argumentCaptor<DownloadItem>()
        verify(downloadCallback).onStart(downloadItem.capture())
        realFileDownloadManager.remove(downloadItem.firstValue.downloadId)

        verify(authorizedCall).cancel()
    }

    @Test
    fun whenDownloadIsCancelledAfterTheChallengeThenTheAuthorizedRetryDoesNotDownload() = runTest {
        credentialsByTypedOnOrigin = mapOf(("https://example.com:443" to "files") to ("user" to "pass"))
        val pendingFileDownload = buildPendingDownload("https://example.com/file.txt")
        val downloadCallback = mock<DownloadCallback>()
        val callManager = TrackingCallManager(realFileDownloadManager)
        val urlFileDownloader = UrlFileDownloader(
            downloadFileService,
            callManager,
            FakeCookieManagerWrapper(),
            fileDownloadFeature = fileDownloadFeature,
            savedBasicAuthAuthenticator = savedBasicAuthAuthenticator,
        )
        var downloadId: Long? = null
        doAnswer { downloadId = it.getArgument<DownloadItem>(0).downloadId }.whenever(downloadCallback).onStart(any())
        val challengedCall = cancellableCall {
            // The user cancels in the app once the 401 is already in hand, before the retry starts.
            callManager.remove(downloadId!!)
            unauthorized("https://example.com/file.txt")
        }
        val authorizedCall = cancellableCall { Response.success("success".toResponseBody()) }
        whenever(downloadFileService.downloadFile(anyOrNull(), isNull(), anyOrNull(), anyString())).thenReturn(challengedCall)
        whenever(downloadFileService.downloadFile(anyOrNull(), eq("Basic dXNlcjpwYXNz"), anyOrNull(), anyString())).thenReturn(authorizedCall)

        urlFileDownloader.downloadFile(pendingFileDownload, "file.txt", downloadCallback)

        verify(downloadCallback).onCancel(any())
        verify(downloadCallback, never()).onSuccess(any(), any(), any(), anyOrNull())
        assertTrue(callManager.registered.isEmpty())
    }

    private class TrackingCallManager(private val delegate: UrlFileDownloadCallManager) : UrlFileDownloadCallManager {
        val registered = mutableSetOf<Long>()

        override fun add(downloadId: Long, call: Call<ResponseBody>) {
            registered += downloadId
            delegate.add(downloadId, call)
        }

        override fun remove(downloadId: Long) {
            registered -= downloadId
            delegate.remove(downloadId)
        }
    }

    private fun cancellableCall(onExecute: () -> Response<ResponseBody>): Call<ResponseBody> {
        var canceled = false
        return mock {
            on { cancel() } doAnswer { canceled = true }
            on { isCanceled } doAnswer { canceled }
            on { execute() } doAnswer { if (canceled) throw IOException("Canceled") else onExecute() }
        }
    }

    private fun unauthorized(challengingUrl: String, redirectedFrom: String? = null): Response<ResponseBody> {
        return Response.error(
            "unauthorized".toResponseBody(),
            okhttp3.Response.Builder()
                .request(Request.Builder().url(challengingUrl).build())
                .protocol(Protocol.HTTP_1_1)
                .code(401)
                .message("Unauthorized")
                .header("WWW-Authenticate", "Basic realm=\"files\"")
                .apply { redirectedFrom?.let { priorResponse(redirect(from = it, to = challengingUrl)) } }
                .build(),
        )
    }

    private fun redirect(from: String, to: String): okhttp3.Response {
        return okhttp3.Response.Builder()
            .request(Request.Builder().url(from).build())
            .protocol(Protocol.HTTP_1_1)
            .code(302)
            .message("Found")
            .header("Location", to)
            .build()
    }

    private fun buildPendingDownload(
        url: String,
        contentDisposition: String? = null,
        mimeType: String? = null,
        userAgent: String? = null,
    ): FileDownloader.PendingFileDownload {
        return FileDownloader.PendingFileDownload(
            url = url,
            contentDisposition = contentDisposition,
            mimeType = mimeType,
            subfolder = "folder",
            directory = File("directory"),
            browserMode = BrowserMode.REGULAR,
            userAgent = userAgent,
        )
    }

    private class FakeCookieManagerWrapper(private val cookie: String? = null) : CookieManagerWrapper {
        override fun getCookie(url: String, browserMode: BrowserMode): String? {
            return cookie
        }
    }
}
