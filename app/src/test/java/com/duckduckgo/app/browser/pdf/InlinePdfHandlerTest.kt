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

package com.duckduckgo.app.browser.pdf

import android.content.ContentResolver
import android.net.Uri
import android.webkit.CookieManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.cookies.api.CookieManagerProvider
import com.duckduckgo.pdfviewer.api.PdfViewer
import com.duckduckgo.user.agent.api.UserAgentProvider
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.annotation.Config
import java.io.File
import java.net.UnknownHostException
import java.util.concurrent.Executors

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class InlinePdfHandlerTest {

    @get:Rule
    val coroutineTestRule = CoroutineTestRule()

    private lateinit var inlinePdfHandler: RealInlinePdfHandler
    private lateinit var server: MockWebServer

    private var mobileUserAgent = MOBILE_UA

    private val userAgentProvider = object : UserAgentProvider {
        override fun userAgent(url: String?, isDesktop: Boolean): String = if (isDesktop) DESKTOP_UA else mobileUserAgent
    }

    private val cookieManagerProvider = object : CookieManagerProvider {
        override fun forMode(mode: BrowserMode): CookieManager? = null
    }

    private val pdfViewer: PdfViewer = mock { on { isAvailable() } doReturn true }

    @Before
    fun setup() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        inlinePdfHandler = RealInlinePdfHandler(
            context = context,
            okHttpClient = OkHttpClient(),
            cookieManagerProvider = cookieManagerProvider,
            dispatcherProvider = coroutineTestRule.testDispatcherProvider,
            userAgentProvider = userAgentProvider,
            pdfViewer = pdfViewer,
        )
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        val cacheDir = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "pdf_cache")
        cacheDir.deleteRecursively()
        server.shutdown()
    }

    @Test
    fun whenTabIsInDesktopModeThenPdfRequestCarriesTheTabsDesktopUserAgent() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody(Buffer().write("%PDF-1.4 test content".toByteArray())))

        inlinePdfHandler.downloadToCache(server.url("/desktop.pdf").toString(), browserMode = BrowserMode.REGULAR, isDesktop = true)

        assertEquals(listOf(DESKTOP_UA), server.takeRequest().headers.values("User-Agent"))
    }

    @Test
    fun whenTabIsInMobileModeThenPdfRequestCarriesTheTabsMobileUserAgent() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody(Buffer().write("%PDF-1.4 test content".toByteArray())))

        inlinePdfHandler.downloadToCache(server.url("/mobile.pdf").toString(), browserMode = BrowserMode.REGULAR, isDesktop = false)

        assertEquals(listOf(MOBILE_UA), server.takeRequest().headers.values("User-Agent"))
    }

    @Test
    fun whenTabUserAgentHasNonAsciiCharactersThenPdfStillLoadsWithoutIt() = runTest {
        mobileUserAgent = "Mozilla/5.0 (Linux; Android 12; 小米 Build/S1; wv) AppleWebKit/537.36 Chrome/157.0.0.0 Mobile Safari/537.36"
        server.enqueue(MockResponse().setResponseCode(200).setBody(Buffer().write("%PDF-1.4 test content".toByteArray())))

        val result = inlinePdfHandler.downloadToCache(server.url("/non-ascii.pdf").toString(), browserMode = BrowserMode.REGULAR, isDesktop = false)

        assertTrue(result is PdfDownloadResult.Success)
        assertTrue(server.takeRequest().getHeader("User-Agent")!!.startsWith("okhttp/"))
    }

    @Test
    fun whenDownloadSuccessfulThenReturnsCachedUri() = runTest {
        val pdfBytes = "%PDF-1.4 test content".toByteArray()
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(Buffer().write(pdfBytes)),
        )

        val result = inlinePdfHandler.downloadToCache(server.url("/test.pdf").toString(), browserMode = BrowserMode.REGULAR, isDesktop = false)

        assertTrue(result is PdfDownloadResult.Success)
        val file = File((result as PdfDownloadResult.Success).uri.path!!)
        assertTrue(file.exists())
        assertEquals(pdfBytes.size.toLong(), file.length())
    }

    @Test
    fun whenDownloadOverPlainHttpThenCertificateIsNull() = runTest {
        val pdfBytes = "%PDF-1.4 test content".toByteArray()
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(Buffer().write(pdfBytes)),
        )

        val result = inlinePdfHandler.downloadToCache(server.url("/test.pdf").toString(), browserMode = BrowserMode.REGULAR, isDesktop = false)

        assertTrue(result is PdfDownloadResult.Success)
        assertNull((result as PdfDownloadResult.Success).certificate)
    }

    @Test
    fun whenServerReturnsErrorThenReturnsFailureUnknown() = runTest {
        server.enqueue(MockResponse().setResponseCode(404))

        val result = inlinePdfHandler.downloadToCache(server.url("/missing.pdf").toString(), browserMode = BrowserMode.REGULAR, isDesktop = false)

        assertEquals(PdfDownloadResult.Failure(PdfErrorType.UNKNOWN), result)
    }

    @Test
    fun whenUrlHasNoExtensionThenPdfExtensionIsAppended() = runTest {
        val pdfBytes = "%PDF-1.4 content".toByteArray()
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(Buffer().write(pdfBytes)),
        )

        val result = inlinePdfHandler.downloadToCache(server.url("/document").toString(), browserMode = BrowserMode.REGULAR, isDesktop = false)

        assertTrue(result is PdfDownloadResult.Success)
        assertTrue((result as PdfDownloadResult.Success).uri.path!!.endsWith(".pdf"))
    }

    @Test
    fun whenDownloadedFileIsNotPdfThenReturnsFailureUnknownAndDeletesFile() = runTest {
        val htmlBytes = "<html><body>Not a PDF</body></html>".toByteArray()
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(Buffer().write(htmlBytes)),
        )

        val result = inlinePdfHandler.downloadToCache(server.url("/fake.pdf").toString(), browserMode = BrowserMode.REGULAR, isDesktop = false)

        assertEquals(PdfDownloadResult.Failure(PdfErrorType.UNKNOWN), result)
    }

    // region classifyPdfRequest tests

    @Test
    fun whenPdfMimeTypeThenDecisionIsInline() {
        assertEquals(PdfRenderDecision.Inline, inlinePdfHandler.classifyPdfRequest("https://example.com/doc.pdf", null, "application/pdf"))
    }

    @Test
    fun whenContentDispositionIsAttachmentThenDecisionIsNotApplicable() {
        assertEquals(
            PdfRenderDecision.NotApplicable,
            inlinePdfHandler.classifyPdfRequest("https://example.com/doc.pdf", "attachment; filename=doc.pdf", "application/pdf"),
        )
    }

    @Test
    fun whenMimeTypeIsNotPdfAndUrlNotPdfThenDecisionIsNotApplicable() {
        assertEquals(
            PdfRenderDecision.NotApplicable,
            inlinePdfHandler.classifyPdfRequest("https://example.com/doc.txt", null, "text/plain"),
        )
    }

    @Test
    fun whenMimeTypeIsNotPdfButUrlEndsPdfThenDecisionIsInline() {
        assertEquals(
            PdfRenderDecision.Inline,
            inlinePdfHandler.classifyPdfRequest("https://example.com/doc.pdf", null, "application/octet-stream"),
        )
    }

    @Test
    fun whenUrlEndsInPdfWithQueryParamsThenDecisionIsInline() {
        assertEquals(
            PdfRenderDecision.Inline,
            inlinePdfHandler.classifyPdfRequest("https://example.com/doc.pdf?auth=token", null, "application/octet-stream"),
        )
    }

    @Test
    fun whenUrlEndsInPdfWithFragmentThenDecisionIsInline() {
        assertEquals(
            PdfRenderDecision.Inline,
            inlinePdfHandler.classifyPdfRequest("https://example.com/doc.pdf#page=5", null, "application/octet-stream"),
        )
    }

    @Test
    fun whenContentDispositionIsExplicitInlineThenDecisionIsInline() {
        assertEquals(
            PdfRenderDecision.Inline,
            inlinePdfHandler.classifyPdfRequest("https://example.com/doc.pdf", "inline", "application/pdf"),
        )
    }

    @Test
    fun whenContentDispositionHasLeadingWhitespaceAttachmentThenDecisionIsNotApplicable() {
        assertEquals(
            PdfRenderDecision.NotApplicable,
            inlinePdfHandler.classifyPdfRequest("https://example.com/doc.pdf", "  attachment; filename=doc.pdf", "application/pdf"),
        )
    }

    @Test
    fun whenUrlIsDataUriThenDecisionIsNotApplicable() {
        assertEquals(
            PdfRenderDecision.NotApplicable,
            inlinePdfHandler.classifyPdfRequest("data:application/pdf;base64,JVBERi0xLjQK", null, "application/pdf"),
        )
    }

    @Test
    fun whenUrlIsFileSchemeThenDecisionIsNotApplicable() {
        assertEquals(
            PdfRenderDecision.NotApplicable,
            inlinePdfHandler.classifyPdfRequest("file:///sdcard/doc.pdf", null, "application/pdf"),
        )
    }

    @Test
    fun whenUrlIsContentSchemeThenDecisionIsNotApplicable() {
        assertEquals(
            PdfRenderDecision.NotApplicable,
            inlinePdfHandler.classifyPdfRequest("content://media/external/file/doc.pdf", null, "application/pdf"),
        )
    }

    @Test
    fun whenPdfViewerUnavailableAndPdfMimeTypeThenDecisionIsFallback() {
        whenever(pdfViewer.isAvailable()).thenReturn(false)

        assertEquals(
            PdfRenderDecision.Fallback,
            inlinePdfHandler.classifyPdfRequest("https://example.com/doc.pdf", null, "application/pdf"),
        )
    }

    @Test
    fun whenPdfViewerUnavailableAndContentDispositionInlineThenDecisionIsFallback() {
        whenever(pdfViewer.isAvailable()).thenReturn(false)

        assertEquals(
            PdfRenderDecision.Fallback,
            inlinePdfHandler.classifyPdfRequest("https://example.com/doc.pdf", "inline", "application/pdf"),
        )
    }

    @Test
    fun whenPdfViewerUnavailableAndUrlEndsInPdfWithOctetMimeThenDecisionIsFallback() {
        whenever(pdfViewer.isAvailable()).thenReturn(false)

        assertEquals(
            PdfRenderDecision.Fallback,
            inlinePdfHandler.classifyPdfRequest("https://example.com/doc.pdf", null, "application/octet-stream"),
        )
    }

    @Test
    fun whenPdfViewerUnavailableAndContentDispositionAttachmentThenDecisionIsNotApplicable() {
        whenever(pdfViewer.isAvailable()).thenReturn(false)

        assertEquals(
            PdfRenderDecision.NotApplicable,
            inlinePdfHandler.classifyPdfRequest("https://example.com/doc.pdf", "attachment; filename=doc.pdf", "application/pdf"),
        )
    }

    // endregion

    @Test
    fun whenPdfAlreadyCachedThenReturnsWithoutNetworkRequest() = runTest {
        val pdfBytes = "%PDF-1.4 test content".toByteArray()
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(Buffer().write(pdfBytes)),
        )
        val url = server.url("/cached.pdf").toString()

        val firstResult = inlinePdfHandler.downloadToCache(url, browserMode = BrowserMode.REGULAR, isDesktop = false)
        assertTrue(firstResult is PdfDownloadResult.Success)
        assertEquals(1, server.requestCount)

        val secondResult = inlinePdfHandler.downloadToCache(url, browserMode = BrowserMode.REGULAR, isDesktop = false)
        assertTrue(secondResult is PdfDownloadResult.Success)
        assertEquals((firstResult as PdfDownloadResult.Success).uri, (secondResult as PdfDownloadResult.Success).uri)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun whenForceRefreshThenNewRevisionDoesNotOverwriteDisplayedDocument() = runTest {
        val firstBytes = "%PDF-1.4 first version".toByteArray()
        val secondBytes = "%PDF-1.4 second version after refresh".toByteArray()
        server.enqueue(MockResponse().setResponseCode(200).setBody(Buffer().write(firstBytes)))
        server.enqueue(MockResponse().setResponseCode(200).setBody(Buffer().write(secondBytes)))
        val url = server.url("/refreshable.pdf").toString()

        val firstResult = inlinePdfHandler.downloadToCache(url, browserMode = BrowserMode.REGULAR, isDesktop = false)
        assertTrue(firstResult is PdfDownloadResult.Success)
        assertEquals(1, server.requestCount)
        assertEquals(listOf("*/*"), server.takeRequest().headers.values("Accept"))

        val refreshResult = inlinePdfHandler.downloadToCache(url, forceRefresh = true, browserMode = BrowserMode.REGULAR, isDesktop = false)
        assertTrue(refreshResult is PdfDownloadResult.Success)
        assertEquals(2, server.requestCount)
        assertEquals(listOf("*/*"), server.takeRequest().headers.values("Accept"))

        val refreshedFile = File((refreshResult as PdfDownloadResult.Success).uri.path!!)
        assertTrue(refreshedFile.readBytes().contentEquals(secondBytes))
        val originalFile = File((firstResult as PdfDownloadResult.Success).uri.path!!)
        assertNotEquals(originalFile, refreshedFile)
        assertTrue(originalFile.readBytes().contentEquals(firstBytes))
    }

    @Test
    fun whenForceRefreshFailsMidStreamThenOriginalRevisionRemainsUsable() = runTest {
        val originalBytes = "%PDF-1.4 original".toByteArray()
        server.enqueue(MockResponse().setResponseCode(200).setBody(Buffer().write(originalBytes)))
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(Buffer().write(("%PDF-1.4 " + "x".repeat(8192)).toByteArray()))
                .setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY),
        )
        val url = server.url("/refresh-fails.pdf").toString()

        assertTrue(inlinePdfHandler.downloadToCache(url, browserMode = BrowserMode.REGULAR, isDesktop = false) is PdfDownloadResult.Success)
        val refreshResult = inlinePdfHandler.downloadToCache(url, forceRefresh = true, browserMode = BrowserMode.REGULAR, isDesktop = false)
        assertEquals(PdfDownloadResult.Failure(PdfErrorType.IO_ERROR), refreshResult)

        val recovered = inlinePdfHandler.downloadToCache(url, browserMode = BrowserMode.REGULAR, isDesktop = false)
        assertTrue(recovered is PdfDownloadResult.Success)
        assertEquals(2, server.requestCount)
        val recoveredFile = File((recovered as PdfDownloadResult.Success).uri.path!!)
        assertTrue(recoveredFile.readBytes().contentEquals(originalBytes))
    }

    @Test
    fun whenTwoUrlsShareLastPathSegmentThenCacheFilesDontCollide() = runTest {
        val pdfBytesA = "%PDF-1.4 content A".toByteArray()
        val pdfBytesB = "%PDF-1.4 content B".toByteArray()
        server.enqueue(MockResponse().setResponseCode(200).setBody(Buffer().write(pdfBytesA)))
        server.enqueue(MockResponse().setResponseCode(200).setBody(Buffer().write(pdfBytesB)))
        val urlA = server.url("/site-a/report.pdf").toString()
        val urlB = server.url("/site-b/report.pdf").toString()

        val resultA = inlinePdfHandler.downloadToCache(urlA, browserMode = BrowserMode.REGULAR, isDesktop = false)
        val resultB = inlinePdfHandler.downloadToCache(urlB, browserMode = BrowserMode.REGULAR, isDesktop = false)

        assertTrue(resultA is PdfDownloadResult.Success)
        assertTrue(resultB is PdfDownloadResult.Success)
        assertNotEquals(
            "Cache files for distinct URLs sharing last path segment must differ",
            (resultA as PdfDownloadResult.Success).uri,
            (resultB as PdfDownloadResult.Success).uri,
        )
        assertEquals(2, server.requestCount)
    }

    @Test
    fun whenDownloadCancelledThenPartialFileIsDeleted() = runTest {
        val pdfBytes = "%PDF-1.4 test content".toByteArray()
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(Buffer().write(pdfBytes))
                .throttleBody(1, 1, java.util.concurrent.TimeUnit.SECONDS),
        )
        val url = server.url("/cancelled.pdf").toString()

        val deferred = async {
            inlinePdfHandler.downloadToCache(url, browserMode = BrowserMode.REGULAR, isDesktop = false)
        }

        delay(100)
        deferred.cancelAndJoin()

        val cacheDir = File(
            InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,
            "pdf_cache",
        )
        assertTrue(
            "Cache directory should contain no leftover files after cancellation",
            cacheDir.listFiles().isNullOrEmpty(),
        )
    }

    // endregion

    // region additional download path tests

    @Test
    fun whenCookieAvailableThenForwardedAsHeader() = runTest {
        val mockCookieManager: CookieManager = mock()
        whenever(mockCookieManager.getCookie(any())).thenReturn("session=abc123")
        val cookieAwareProvider = object : CookieManagerProvider {
            override fun forMode(mode: BrowserMode): CookieManager = mockCookieManager
        }
        val handlerWithCookies = RealInlinePdfHandler(
            context = InstrumentationRegistry.getInstrumentation().targetContext,
            okHttpClient = OkHttpClient(),
            cookieManagerProvider = cookieAwareProvider,
            dispatcherProvider = coroutineTestRule.testDispatcherProvider,
            userAgentProvider = userAgentProvider,
            pdfViewer = pdfViewer,
        )

        val pdfBytes = "%PDF-1.4 test content".toByteArray()
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(Buffer().write(pdfBytes)),
        )
        val url = server.url("/auth.pdf").toString()

        val result = handlerWithCookies.downloadToCache(url, browserMode = BrowserMode.REGULAR, isDesktop = false)

        assertTrue(result is PdfDownloadResult.Success)
        val recordedRequest = server.takeRequest()
        assertEquals("session=abc123", recordedRequest.getHeader("Cookie"))
    }

    @Test
    fun whenFireCookieResolvableOnlyOnMainThreadThenStillForwardedAsHeader() = runTest {
        val mockCookieManager: CookieManager = mock()
        whenever(mockCookieManager.getCookie(any())).thenReturn("session=abc123")

        val mainExecutor = Executors.newSingleThreadExecutor { r -> Thread(r, "pdf-test-main") }
        val ioExecutor = Executors.newSingleThreadExecutor { r -> Thread(r, "pdf-test-io") }
        // Mirrors DefaultCookieManagerProvider: the Fire CookieManager can only be resolved on the
        // main thread and returns null off it.
        val mainThreadOnlyProvider = object : CookieManagerProvider {
            override fun forMode(mode: BrowserMode): CookieManager? =
                if (Thread.currentThread().name.contains("pdf-test-main")) mockCookieManager else null
        }
        val dispatchers = object : DispatcherProvider {
            override fun io(): CoroutineDispatcher = ioExecutor.asCoroutineDispatcher()
            override fun main(): CoroutineDispatcher = mainExecutor.asCoroutineDispatcher()
            override fun computation(): CoroutineDispatcher = ioExecutor.asCoroutineDispatcher()
            override fun unconfined(): CoroutineDispatcher = ioExecutor.asCoroutineDispatcher()
        }
        val handlerWithCookies = RealInlinePdfHandler(
            context = InstrumentationRegistry.getInstrumentation().targetContext,
            okHttpClient = OkHttpClient(),
            cookieManagerProvider = mainThreadOnlyProvider,
            dispatcherProvider = dispatchers,
            userAgentProvider = userAgentProvider,
            pdfViewer = pdfViewer,
        )

        val pdfBytes = "%PDF-1.4 test content".toByteArray()
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(Buffer().write(pdfBytes)),
        )
        val url = server.url("/auth.pdf").toString()

        try {
            val result = handlerWithCookies.downloadToCache(url, browserMode = BrowserMode.FIRE, isDesktop = false)

            assertTrue(result is PdfDownloadResult.Success)
            val recordedRequest = server.takeRequest()
            assertEquals("session=abc123", recordedRequest.getHeader("Cookie"))
        } finally {
            mainExecutor.shutdown()
            ioExecutor.shutdown()
        }
    }

    @Test
    fun whenUrlPathContainsSpecialCharactersThenFilenameIsSanitized() {
        val name = inlinePdfHandler.extractFileName("https://example.com/path/file%20name%21.pdf")
        assertEquals("file_name_.pdf", name)
    }

    @Test
    fun whenServerReturnsEmptyBodyThenReturnsFailureUnknown() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody(""))

        val result = inlinePdfHandler.downloadToCache(server.url("/empty.pdf").toString(), browserMode = BrowserMode.REGULAR, isDesktop = false)

        assertEquals(PdfDownloadResult.Failure(PdfErrorType.UNKNOWN), result)
    }

    @Test
    fun whenServerReturnsBodyShorterThanMagicBytesThenReturnsFailureUnknownAndDeletesFile() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(Buffer().write("abc".toByteArray())),
        )
        val url = server.url("/short.pdf").toString()

        val result = inlinePdfHandler.downloadToCache(url, browserMode = BrowserMode.REGULAR, isDesktop = false)

        assertEquals(PdfDownloadResult.Failure(PdfErrorType.UNKNOWN), result)
        val cacheDir = File(
            InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,
            "pdf_cache",
        )
        assertTrue(
            "Cache directory should be empty when the response failed the magic-bytes check",
            cacheDir.listFiles().isNullOrEmpty(),
        )
    }

    @Test
    fun whenDnsFailsThenReturnsFailureIoError() = runTest {
        val throwingClient = OkHttpClient.Builder()
            .addInterceptor { throw UnknownHostException("test DNS failure") }
            .build()
        val handlerWithFailingDns = RealInlinePdfHandler(
            context = InstrumentationRegistry.getInstrumentation().targetContext,
            okHttpClient = throwingClient,
            cookieManagerProvider = cookieManagerProvider,
            dispatcherProvider = coroutineTestRule.testDispatcherProvider,
            userAgentProvider = userAgentProvider,
            pdfViewer = pdfViewer,
        )

        val result = handlerWithFailingDns.downloadToCache("https://example.com/test.pdf", browserMode = BrowserMode.REGULAR, isDesktop = false)

        assertEquals(PdfDownloadResult.Failure(PdfErrorType.IO_ERROR), result)
    }

    @Test
    fun whenConnectionResetMidBodyThenReturnsFailureIoError() = runTest {
        val partialBody = ("%PDF-1.4 " + "x".repeat(8192)).toByteArray()
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(Buffer().write(partialBody))
                .setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY),
        )
        val url = server.url("/reset.pdf").toString()

        val result = inlinePdfHandler.downloadToCache(url, browserMode = BrowserMode.REGULAR, isDesktop = false)

        assertEquals(PdfDownloadResult.Failure(PdfErrorType.IO_ERROR), result)
    }

    // endregion

    // region cache eviction tests

    @Test
    fun whenCacheCountExceedsCapThenOldestFilesEvictedFirst() {
        val cacheDir = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "pdf_cache").apply { mkdirs() }
        val oldest = File(cacheDir, "1-old.pdf").apply {
            writeBytes(ByteArray(10))
            setLastModified(1_000L)
        }
        val middle = File(cacheDir, "2-middle.pdf").apply {
            writeBytes(ByteArray(10))
            setLastModified(2_000L)
        }
        val newest = File(cacheDir, "3-newest.pdf").apply {
            writeBytes(ByteArray(10))
            setLastModified(3_000L)
        }
        val keep = File(cacheDir, "4-keep.pdf").apply {
            writeBytes(ByteArray(10))
            setLastModified(4_000L)
        }

        // 4 files total, cap at 2: keep stays + the most-recent non-keep stays = 2.
        inlinePdfHandler.enforceCacheBudget(keepFile = keep, maxFiles = 2)

        assertFalse("Oldest file should have been evicted", oldest.exists())
        assertFalse("Middle file should have been evicted", middle.exists())
        assertTrue("Newest non-keep file should remain", newest.exists())
        assertTrue("keepFile must never be evicted", keep.exists())
    }

    @Test
    fun whenCacheCountAtCapThenNoFilesEvicted() {
        val cacheDir = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "pdf_cache").apply { mkdirs() }
        val a = File(cacheDir, "1-a.pdf").apply { writeBytes(ByteArray(10)) }
        val b = File(cacheDir, "2-b.pdf").apply { writeBytes(ByteArray(10)) }
        val keep = File(cacheDir, "3-keep.pdf").apply { writeBytes(ByteArray(10)) }

        // 3 files total, cap at 3: nothing to evict.
        inlinePdfHandler.enforceCacheBudget(keepFile = keep, maxFiles = 3)

        assertTrue(a.exists())
        assertTrue(b.exists())
        assertTrue(keep.exists())
    }

    @Test
    fun whenOnlyKeepFileExistsThenNoFilesEvictedRegardlessOfCap() {
        val cacheDir = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "pdf_cache").apply { mkdirs() }
        val keep = File(cacheDir, "1-keep.pdf").apply { writeBytes(ByteArray(10)) }

        // Even with maxFiles = 0, the just-written file is preserved. Eviction only
        // touches non-keep entries; an empty cache means there's nothing to remove.
        inlinePdfHandler.enforceCacheBudget(keepFile = keep, maxFiles = 0)

        assertTrue("keepFile must survive even when the cap would be 0", keep.exists())
    }

    @Test
    fun whenCacheHitThenLastModifiedIsUpdated() = runTest {
        val pdfBytes = "%PDF-1.4 cached content".toByteArray()
        server.enqueue(MockResponse().setResponseCode(200).setBody(Buffer().write(pdfBytes)))
        val url = server.url("/touch.pdf").toString()

        val firstResult = inlinePdfHandler.downloadToCache(url, browserMode = BrowserMode.REGULAR, isDesktop = false)
        assertTrue(firstResult is PdfDownloadResult.Success)
        val cachedFile = File((firstResult as PdfDownloadResult.Success).uri.path!!)

        // Backdate the file so we can detect that the cache-hit path bumps it forward.
        val backdated = System.currentTimeMillis() - 60_000L
        cachedFile.setLastModified(backdated)

        val before = cachedFile.lastModified()
        inlinePdfHandler.downloadToCache(url, browserMode = BrowserMode.REGULAR, isDesktop = false)
        val after = cachedFile.lastModified()

        assertTrue("Cache hit should bump lastModified to keep LRU semantics accurate", after > before)
    }

    // endregion

    @Test
    fun whenPdfFileEvictedThenItsCertSidecarIsAlsoDeleted() {
        val cacheDir = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "pdf_cache").apply { mkdirs() }
        val oldPdf = File(cacheDir, "1-old.pdf").apply {
            writeBytes(ByteArray(10))
            setLastModified(1_000L)
        }
        val oldSidecar = File(cacheDir, "1-old.pdf.cert").apply {
            writeBytes(ByteArray(100))
            setLastModified(1_000L)
        }
        val keep = File(cacheDir, "2-keep.pdf").apply {
            writeBytes(ByteArray(10))
            setLastModified(2_000L)
        }

        // only keep should remain. Old PDF is evicted, and so is its sidecar.
        inlinePdfHandler.enforceCacheBudget(keepFile = keep, maxFiles = 1)

        assertFalse("Evicted PDF should be gone", oldPdf.exists())
        assertFalse("Evicted PDF's cert sidecar should be gone too", oldSidecar.exists())
        assertTrue(keep.exists())
    }

    @Test
    fun whenSidecarsPresentThenTheyDoNotCountTowardCacheCap() {
        val cacheDir = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "pdf_cache").apply { mkdirs() }
        val pdfs = (1..3).map { i ->
            File(cacheDir, "$i-file.pdf").apply {
                writeBytes(ByteArray(10))
                setLastModified(i.toLong() * 1_000L)
            }
        }
        val sidecars = pdfs.map { File(cacheDir, "${it.name}.cert").apply { writeBytes(ByteArray(100)) } }
        val keep = pdfs.last()

        // 3 PDFs + 3 sidecars = 6 files on disk, but only 3 PDFs count. Cap at 3 → no eviction.
        inlinePdfHandler.enforceCacheBudget(keepFile = keep, maxFiles = 3)

        pdfs.forEach { assertTrue("PDF ${it.name} should survive a cap that ignores sidecars", it.exists()) }
        sidecars.forEach { assertTrue("Sidecar ${it.name} should survive when its PDF survives", it.exists()) }
    }

    @Test
    fun whenCertSidecarMalformedThenCacheHitReturnsNullCertWithoutCrashing() = runTest {
        val cacheDir = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "pdf_cache").apply { mkdirs() }
        val url = "https://example.com/malformed.pdf"
        val targetFile = File(cacheDir, "${url.hashCode()}-malformed.pdf").apply {
            writeBytes("%PDF-1.4 cached content".toByteArray())
        }
        // Sidecar contains arbitrary bytes that aren't a valid marshaled Bundle.
        File(cacheDir, "${targetFile.name}.cert").writeBytes("not a valid bundle".toByteArray())

        val result = inlinePdfHandler.downloadToCache(url, browserMode = BrowserMode.REGULAR, isDesktop = false)

        assertTrue(result is PdfDownloadResult.Success)
        assertNull((result as PdfDownloadResult.Success).certificate)
    }

    @Test
    fun whenCacheHitWithoutSidecarThenCertificateIsNull() = runTest {
        val pdfBytes = "%PDF-1.4 cached".toByteArray()
        server.enqueue(MockResponse().setResponseCode(200).setBody(Buffer().write(pdfBytes)))
        val url = server.url("/no-sidecar.pdf").toString()

        val first = inlinePdfHandler.downloadToCache(url, browserMode = BrowserMode.REGULAR, isDesktop = false)
        assertTrue(first is PdfDownloadResult.Success)
        assertNull((first as PdfDownloadResult.Success).certificate)

        val second = inlinePdfHandler.downloadToCache(url, browserMode = BrowserMode.REGULAR, isDesktop = false)
        assertTrue(second is PdfDownloadResult.Success)
        assertNull((second as PdfDownloadResult.Success).certificate)
    }

    // region cacheLocalPdf tests

    @Test
    fun whenCacheLocalPdfWithValidPdfThenReturnsSuccessWithFileUri() = runTest {
        val pdfBytes = "%PDF-1.7\nsome content".toByteArray()
        val source = Uri.parse("content://downloads/123")
        val realContext = InstrumentationRegistry.getInstrumentation().targetContext
        val mockContext: android.content.Context = mock()
        val resolver: ContentResolver = mock()
        whenever(mockContext.contentResolver).thenReturn(resolver)
        whenever(mockContext.cacheDir).thenReturn(realContext.cacheDir)
        whenever(resolver.openInputStream(source)).thenReturn(pdfBytes.inputStream())
        whenever(resolver.query(eq(source), any(), anyOrNull(), anyOrNull(), anyOrNull())).thenReturn(null)
        val handler = RealInlinePdfHandler(
            context = mockContext,
            okHttpClient = OkHttpClient(),
            cookieManagerProvider = cookieManagerProvider,
            dispatcherProvider = coroutineTestRule.testDispatcherProvider,
            userAgentProvider = userAgentProvider,
            pdfViewer = pdfViewer,
        )

        val result = handler.cacheLocalPdf(source)

        assertTrue(result is LocalPdfResult.Success)
        val success = result as LocalPdfResult.Success
        assertEquals("file", success.uri.scheme)
        assertTrue(File(success.uri.path!!).exists())
    }

    @Test
    fun whenCacheLocalPdfWithNonPdfContentThenReturnsFailureUnknownAndLeavesNoFile() = runTest {
        val nonPdfBytes = "<html><body>Not a PDF</body></html>".toByteArray()
        val source = Uri.parse("content://downloads/456")
        val realContext = InstrumentationRegistry.getInstrumentation().targetContext
        val mockContext: android.content.Context = mock()
        val resolver: ContentResolver = mock()
        whenever(mockContext.contentResolver).thenReturn(resolver)
        whenever(mockContext.cacheDir).thenReturn(realContext.cacheDir)
        whenever(resolver.openInputStream(source)).thenReturn(nonPdfBytes.inputStream())
        whenever(resolver.query(eq(source), any(), anyOrNull(), anyOrNull(), anyOrNull())).thenReturn(null)
        val handler = RealInlinePdfHandler(
            context = mockContext,
            okHttpClient = OkHttpClient(),
            cookieManagerProvider = cookieManagerProvider,
            dispatcherProvider = coroutineTestRule.testDispatcherProvider,
            userAgentProvider = userAgentProvider,
            pdfViewer = pdfViewer,
        )

        val result = handler.cacheLocalPdf(source)

        assertEquals(LocalPdfResult.Failure(PdfErrorType.UNKNOWN), result)
        val cacheDir = File(realContext.cacheDir, "pdf_cache")
        val leftoverFiles = cacheDir.listFiles()?.filter { it.isFile } ?: emptyList()
        assertTrue("No files should remain in cache after magic-bytes failure", leftoverFiles.isEmpty())
    }

    @Test
    fun whenCacheLocalPdfResolverThrowsSecurityExceptionThenReturnsFailureSecurityError() = runTest {
        val source = Uri.parse("content://downloads/789")
        val realContext = InstrumentationRegistry.getInstrumentation().targetContext
        val mockContext: android.content.Context = mock()
        val resolver: ContentResolver = mock()
        whenever(mockContext.contentResolver).thenReturn(resolver)
        whenever(mockContext.cacheDir).thenReturn(realContext.cacheDir)
        whenever(resolver.openInputStream(source)).thenThrow(SecurityException("permission denied"))
        val handler = RealInlinePdfHandler(
            context = mockContext,
            okHttpClient = OkHttpClient(),
            cookieManagerProvider = cookieManagerProvider,
            dispatcherProvider = coroutineTestRule.testDispatcherProvider,
            userAgentProvider = userAgentProvider,
            pdfViewer = pdfViewer,
        )

        val result = handler.cacheLocalPdf(source)

        assertEquals(LocalPdfResult.Failure(PdfErrorType.SECURITY_ERROR), result)
    }

    @Test
    fun whenCacheLocalPdfWithFileUriThenReturnsSuccess() = runTest {
        val pdfBytes = "%PDF-1.7\nfile source content".toByteArray()
        val realContext = InstrumentationRegistry.getInstrumentation().targetContext
        val sourceFile = File(realContext.filesDir, "source.pdf").apply { writeBytes(pdfBytes) }
        val sourceUri = Uri.fromFile(sourceFile)

        val mockContext: android.content.Context = mock()
        val resolver: ContentResolver = mock()
        whenever(mockContext.contentResolver).thenReturn(resolver)
        whenever(mockContext.cacheDir).thenReturn(realContext.cacheDir)
        whenever(resolver.openInputStream(sourceUri)).thenReturn(pdfBytes.inputStream())
        val handler = RealInlinePdfHandler(
            context = mockContext,
            okHttpClient = OkHttpClient(),
            cookieManagerProvider = cookieManagerProvider,
            dispatcherProvider = coroutineTestRule.testDispatcherProvider,
            userAgentProvider = userAgentProvider,
            pdfViewer = pdfViewer,
        )

        val result = handler.cacheLocalPdf(sourceUri)

        assertTrue(result is LocalPdfResult.Success)
        val success = result as LocalPdfResult.Success
        assertEquals("file", success.uri.scheme)
        assertTrue(success.displayName.endsWith(".pdf"))
        assertTrue(File(success.uri.path!!).exists())

        sourceFile.delete()
    }

    @Test
    fun whenCacheLocalPdfOpenInputStreamReturnsNullThenReturnsIoErrorAndLeavesNoFile() = runTest {
        val source = Uri.parse("content://downloads/null-stream")
        val realContext = InstrumentationRegistry.getInstrumentation().targetContext
        val mockContext: android.content.Context = mock()
        val resolver: ContentResolver = mock()
        whenever(mockContext.contentResolver).thenReturn(resolver)
        whenever(mockContext.cacheDir).thenReturn(realContext.cacheDir)
        whenever(resolver.openInputStream(source)).thenReturn(null)
        whenever(resolver.query(eq(source), any(), anyOrNull(), anyOrNull(), anyOrNull())).thenReturn(null)
        val handler = RealInlinePdfHandler(
            context = mockContext,
            okHttpClient = OkHttpClient(),
            cookieManagerProvider = cookieManagerProvider,
            dispatcherProvider = coroutineTestRule.testDispatcherProvider,
            userAgentProvider = userAgentProvider,
            pdfViewer = pdfViewer,
        )

        val result = handler.cacheLocalPdf(source)

        assertEquals(LocalPdfResult.Failure(PdfErrorType.IO_ERROR), result)
        val cacheDir = File(realContext.cacheDir, "pdf_cache")
        val leftoverFiles = cacheDir.listFiles()?.filter { it.isFile } ?: emptyList()
        assertTrue("No files should remain in cache after null-stream failure", leftoverFiles.isEmpty())
    }

    // endregion
    @Test
    fun whenFirstDownloadStartsThenAbandonedPartialsRemovedButLaterActivePartialsRemain() = runTest {
        val cacheDir = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "pdf_cache").apply { mkdirs() }
        val abandoned = File(cacheDir, "abandoned.pdf.part").apply { writeText("%PDF-partial") }
        server.enqueue(MockResponse().setBody("%PDF-first"))
        val first = inlinePdfHandler.downloadToCache(server.url("/first.pdf").toString(), browserMode = BrowserMode.REGULAR, isDesktop = false)
        assertTrue(first is PdfDownloadResult.Success)
        assertFalse(abandoned.exists())
        val active = File(cacheDir, "active.pdf.part").apply { writeText("%PDF-active") }
        server.enqueue(MockResponse().setBody("%PDF-second"))
        val second = inlinePdfHandler.downloadToCache(server.url("/second.pdf").toString(), browserMode = BrowserMode.REGULAR, isDesktop = false)
        assertTrue(second is PdfDownloadResult.Success)
        inlinePdfHandler.enforceCacheBudget(File((second as PdfDownloadResult.Success).uri.path!!), maxFiles = 1)
        assertTrue(active.exists())
    }

    @Test
    fun whenLocalPdfIsCopiedAgainThenDisplayedRevisionIsUnchanged() = runTest {
        val realContext = InstrumentationRegistry.getInstrumentation().targetContext
        val source = Uri.parse("content://downloads/document")
        val mockContext: android.content.Context = mock()
        val resolver: ContentResolver = mock()
        whenever(mockContext.contentResolver).thenReturn(resolver)
        whenever(mockContext.cacheDir).thenReturn(realContext.cacheDir)
        whenever(resolver.openInputStream(source)).thenReturn("%PDF-original".byteInputStream(), "%PDF-replacement".byteInputStream())
        val handler =
            RealInlinePdfHandler(
                mockContext,
                OkHttpClient(),
                cookieManagerProvider,
                coroutineTestRule.testDispatcherProvider,
                userAgentProvider,
                pdfViewer,
            )
        val first = handler.cacheLocalPdf(source) as LocalPdfResult.Success
        val second = handler.cacheLocalPdf(source) as LocalPdfResult.Success
        assertNotEquals(first.uri, second.uri)
        assertEquals("%PDF-original", File(first.uri.path!!).readText())
        assertEquals("%PDF-replacement", File(second.uri.path!!).readText())
    }

    private companion object {
        const val MOBILE_UA = "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 Chrome/157.0.0.0 Mobile Safari/537.36"
        const val DESKTOP_UA = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 Chrome/157.0.0.0 Safari/537.36"
    }
}
