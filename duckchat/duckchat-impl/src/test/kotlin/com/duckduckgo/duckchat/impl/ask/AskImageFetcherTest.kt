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

package com.duckduckgo.duckchat.impl.ask

import android.graphics.Bitmap
import android.util.Base64
import android.webkit.CookieManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.utils.DefaultDispatcherProvider
import com.duckduckgo.cookies.api.CookieManagerProvider
import com.duckduckgo.duckchat.impl.ui.nativeinput.attachment.ImageAttachmentProcessor
import com.duckduckgo.user.agent.api.UserAgentProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.EventListener
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import okio.BufferedSource
import okio.Timeout
import okio.buffer
import okio.source
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import org.robolectric.annotation.GraphicsMode
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response
import retrofit2.Retrofit
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AskImageFetcherTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val service: AskImageService = mock()
    private val regularCookies: CookieManager = mock { on { getCookie(URL) } doReturn "mode=regular" }
    private val fireCookies: CookieManager = mock { on { getCookie(URL) } doReturn "mode=fire" }
    private val cookieManagerProvider: CookieManagerProvider = mock {
        on { forMode(BrowserMode.REGULAR) } doReturn regularCookies
        on { forMode(BrowserMode.FIRE) } doReturn fireCookies
    }
    private val appBuildConfig: AppBuildConfig = mock { on { sdkInt } doReturn 34 }
    private val imageProcessor = ImageAttachmentProcessor(mock(), appBuildConfig)
    private val userAgentProvider: UserAgentProvider = mock { on { userAgent(any(), any()) } doReturn USER_AGENT }

    private val testee = AskImageFetcher(service, cookieManagerProvider, imageProcessor, coroutineRule.testDispatcherProvider, userAgentProvider)

    private val png = image(4, 4, Bitmap.CompressFormat.PNG)

    @Test
    fun whenNetworkImageFetchedThenItIsProcessedInItsOwnFormat() = runTest {
        givenResponse(URL, success(image(1024, 512, Bitmap.CompressFormat.JPEG)))

        val image = testee.fetch(URL, BrowserMode.REGULAR, isDesktop = false)!!

        assertEquals(512, image.bitmap.width)
        assertEquals(256, image.bitmap.height)
        assertEquals("jpeg", image.format)
    }

    @Test
    fun whenNetworkImageFetchedThenTheBrowserModesCookiesAreSent() = runTest {
        givenResponse(URL, success(png))

        testee.fetch(URL, BrowserMode.FIRE, isDesktop = false)

        verify(service).getImage("mode=fire", USER_AGENT, URL)
    }

    @Test
    fun whenFireCookieManagerIsNotWarmedThenItIsResolvedAgain() = runTest {
        whenever(cookieManagerProvider.forMode(BrowserMode.FIRE)).thenReturn(null, fireCookies)
        givenResponse(URL, success(png))

        testee.fetch(URL, BrowserMode.FIRE, isDesktop = false)

        verify(service).getImage("mode=fire", USER_AGENT, URL)
    }

    @Test
    fun whenPageHasNoCookiesThenNoCookieHeaderIsSent() = runTest {
        whenever(regularCookies.getCookie(URL)).thenReturn(null)
        givenResponse(URL, success(png))

        testee.fetch(URL, BrowserMode.REGULAR, isDesktop = false)

        verify(service).getImage(null, USER_AGENT, URL)
    }

    @Test
    fun whenRedirectedToAnotherSiteThenEachRequestCarriesOnlyItsOwnSitesCookies() = runTest {
        whenever(regularCookies.getCookie(OTHER_URL)).thenReturn("site=other")
        givenResponse(URL, redirect(OTHER_URL))
        givenResponse(OTHER_URL, success(png))

        val image = testee.fetch(URL, BrowserMode.REGULAR, isDesktop = false)

        verify(service).getImage("mode=regular", USER_AGENT, URL)
        verify(service).getImage("site=other", USER_AGENT, OTHER_URL)
        assertEquals("png", image!!.format)
    }

    @Test
    fun whenTabIsInDesktopModeThenEachRequestCarriesTheDesktopUserAgentForItsOwnUrl() = runTest {
        whenever(userAgentProvider.userAgent(URL, true)).thenReturn("desktop-first")
        whenever(userAgentProvider.userAgent(OTHER_URL, true)).thenReturn("desktop-other")
        givenResponse(URL, redirect(OTHER_URL))
        givenResponse(OTHER_URL, success(png))

        testee.fetch(URL, BrowserMode.REGULAR, isDesktop = true)

        verify(service).getImage("mode=regular", "desktop-first", URL)
        verify(service).getImage(null, "desktop-other", OTHER_URL)
    }

    @Test
    fun whenRedirectIsRelativeThenItIsResolvedAgainstTheRequestedUrl() = runTest {
        givenResponse(URL, redirect("/moved.png"))
        givenResponse("https://example.com/moved.png", success(png))

        assertEquals("png", testee.fetch(URL, BrowserMode.REGULAR, isDesktop = false)!!.format)
    }

    @Test
    fun whenRedirectLeavesHttpThenNullWithoutFollowingIt() = runTest {
        givenResponse(URL, redirect("file:///data/image.png"))

        assertNull(testee.fetch(URL, BrowserMode.REGULAR, isDesktop = false))
        verify(service, times(1)).getImage(anyOrNull(), anyOrNull(), any())
    }

    @Test
    fun whenRedirectsNeverEndThenNullAfterTheHopLimit() = runTest {
        givenResponse(URL, redirect(URL))

        assertNull(testee.fetch(URL, BrowserMode.REGULAR, isDesktop = false))
        verify(service, times(6)).getImage(anyOrNull(), anyOrNull(), any())
    }

    @Test
    fun whenResponseIsNotSuccessfulThenNull() = runTest {
        givenResponse(URL, Response.error(404, png.toResponseBody()))

        assertNull(testee.fetch(URL, BrowserMode.REGULAR, isDesktop = false))
    }

    @Test
    fun whenRequestFailsThenNull() = runTest {
        whenever(service.getImage(anyOrNull(), anyOrNull(), any())).thenReturn(FakeCall { it.onFailure(this, IOException()) })

        assertNull(testee.fetch(URL, BrowserMode.REGULAR, isDesktop = false))
    }

    @Test
    fun whenResponseIsNotAnImageThenNull() = runTest {
        givenResponse(URL, success("<html></html>".toByteArray()))

        assertNull(testee.fetch(URL, BrowserMode.REGULAR, isDesktop = false))
    }

    @Test
    fun whenResponseDeclaresMoreBytesThanTheCapThenNull() = runTest {
        givenResponse(URL, Response.success(body(contentLength = MAX_BYTES + 1L, stream = png.inputStream())))

        assertNull(testee.fetch(URL, BrowserMode.REGULAR, isDesktop = false))
    }

    @Test
    fun whenResponseStreamsMoreBytesThanTheCapThenNull() = runTest {
        givenResponse(URL, Response.success(body(contentLength = -1, stream = endless())))

        assertNull(testee.fetch(URL, BrowserMode.REGULAR, isDesktop = false))
    }

    @Test
    fun whenRequestOutlivesTheTimeoutThenNull() = runTest {
        whenever(service.getImage(anyOrNull(), anyOrNull(), any())).thenReturn(FakeCall { })

        assertNull(testee.fetch(URL, BrowserMode.REGULAR, isDesktop = false))
    }

    @Test
    fun whenFetchIsCancelledWhileTheServerStallsMidBodyThenTheFetchEndsAtOnce() = runBlocking {
        val server = MockWebServer()
        // One byte, then nothing for longer than the fetch is given to end: the read is blocked on the socket when it is cancelled.
        server.enqueue(MockResponse().setBody(Buffer().write(ByteArray(1024))).throttleBody(1, 3, TimeUnit.SECONDS))
        server.start()
        val bodyStarted = CountDownLatch(1)
        val client = OkHttpClient.Builder()
            .eventListener(
                object : EventListener() {
                    override fun responseBodyStart(call: okhttp3.Call) = bodyStarted.countDown()
                },
            )
            .build()
        val realService = AskImageServiceModule.provideAskImageService({ client }, Retrofit.Builder().baseUrl(server.url("/")).build())
        val dispatchers = DefaultDispatcherProvider()
        val fetcher = AskImageFetcher(realService, cookieManagerProvider, imageProcessor, dispatchers, userAgentProvider)

        try {
            val fetch = launch(dispatchers.io()) { fetcher.fetch(server.url("/image.png").toString(), BrowserMode.REGULAR, isDesktop = false) }
            assertTrue(bodyStarted.await(5, TimeUnit.SECONDS))
            // Gives the fetcher time to start its next read, which waits seconds for the next byte.
            Thread.sleep(300)
            fetch.cancel()

            assertNotNull(withTimeoutOrNull(1.seconds) { fetch.join() })
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun whenFetchIsCancelledThenTheCancellationIsRethrown() = runTest {
        whenever(service.getImage(anyOrNull(), anyOrNull(), any())).thenReturn(FakeCall { it.onFailure(this, CancellationException()) })

        val result = runCatching { testee.fetch(URL, BrowserMode.REGULAR, isDesktop = false) }

        assertTrue(result.exceptionOrNull() is CancellationException)
    }

    @Test
    fun whenDataUrlFetchedThenItIsDecodedWithoutANetworkRequest() = runTest {
        val image = testee.fetch("data:image/png;base64,${Base64.encodeToString(png, Base64.NO_WRAP)}", BrowserMode.REGULAR, isDesktop = false)!!

        assertEquals(4, image.bitmap.width)
        verifyNoInteractions(service)
    }

    @Test
    fun whenDataUrlIsNotBase64ThenNull() = runTest {
        assertNull(testee.fetch("data:image/svg+xml,%3Csvg%3E%3C/svg%3E", BrowserMode.REGULAR, isDesktop = false))
    }

    @Test
    fun whenDataUrlIsNotAnImageThenNull() = runTest {
        val notAnImage = Base64.encodeToString("hello".toByteArray(), Base64.NO_WRAP)

        assertNull(testee.fetch("data:text/plain;base64,$notAnImage", BrowserMode.REGULAR, isDesktop = false))
    }

    @Test
    fun whenUrlIsNeitherNetworkNorDataThenNullWithoutANetworkRequest() = runTest {
        assertNull(testee.fetch("image.png", BrowserMode.REGULAR, isDesktop = false))
        assertNull(testee.fetch("file:///data/image.png", BrowserMode.REGULAR, isDesktop = false))

        verifyNoInteractions(service)
    }

    private fun givenResponse(url: String, response: Response<ResponseBody>) {
        whenever(service.getImage(anyOrNull(), anyOrNull(), eq(url))).thenReturn(FakeCall { it.onResponse(this, response) })
    }

    private fun success(bytes: ByteArray): Response<ResponseBody> = Response.success(bytes.toResponseBody())

    private fun redirect(location: String): Response<ResponseBody> = Response.error(
        "".toResponseBody(),
        okhttp3.Response.Builder()
            .request(Request.Builder().url(URL).build())
            .protocol(Protocol.HTTP_1_1)
            .code(302)
            .message("Found")
            .header("Location", location)
            .build(),
    )

    private fun body(contentLength: Long, stream: InputStream) = object : ResponseBody() {
        override fun contentType(): MediaType? = null
        override fun contentLength(): Long = contentLength
        override fun source(): BufferedSource = stream.source().buffer()
    }

    private fun endless() = object : InputStream() {
        override fun read(): Int = 0
    }

    /** A call that answers with [onEnqueue], or never when it calls back nothing. */
    private class FakeCall(private val onEnqueue: FakeCall.(Callback<ResponseBody>) -> Unit) : Call<ResponseBody> {
        private var cancelled = false

        override fun enqueue(callback: Callback<ResponseBody>) = onEnqueue(callback)
        override fun execute(): Response<ResponseBody> = throw UnsupportedOperationException()
        override fun isExecuted() = true
        override fun cancel() {
            cancelled = true
        }
        override fun isCanceled() = cancelled
        override fun clone(): Call<ResponseBody> = FakeCall(onEnqueue)
        override fun request(): Request = Request.Builder().url(URL).build()
        override fun timeout(): Timeout = Timeout.NONE
    }

    private fun image(width: Int, height: Int, format: Bitmap.CompressFormat): ByteArray = ByteArrayOutputStream().also {
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).compress(format, 90, it)
    }.toByteArray()

    private companion object {
        const val URL = "https://example.com/image.png"
        const val OTHER_URL = "https://other.example/image.png"
        const val USER_AGENT = "Mozilla/5.0 Test"
        const val MAX_BYTES = 20 * 1024 * 1024
    }
}
