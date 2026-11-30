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

import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import android.webkit.CookieManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.cookies.api.CookieManagerProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import org.robolectric.annotation.GraphicsMode
import retrofit2.Response
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AskImageFetcherTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val service: AskImageService = mock()
    private val regularCookies: CookieManager = mock { on { getCookie(URL) } doReturn "mode=regular" }
    private val fireCookies: CookieManager = mock { on { getCookie(URL) } doReturn "mode=fire" }
    private val cookieManagerProvider: CookieManagerProvider = mock {
        on { forMode(BrowserMode.REGULAR) } doReturn regularCookies
        on { forMode(BrowserMode.FIRE) } doReturn fireCookies
    }

    private val testee = AskImageFetcher(context, service, cookieManagerProvider, coroutineRule.testDispatcherProvider)

    private val png = ByteArrayOutputStream().also {
        Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it)
    }.toByteArray()

    @Test
    fun whenNetworkImageFetchedThenItIsCopiedIntoTheAppCache() = runTest {
        givenResponse(Response.success(png.toResponseBody()))

        val image = testee.fetch(URL, BrowserMode.REGULAR)!!

        assertArrayEquals(png, image.readBytes())
        assertTrue(image.canonicalPath.startsWith(context.cacheDir.canonicalPath))
    }

    @Test
    fun whenNetworkImageFetchedThenTheBrowserModesCookiesAreSent() = runTest {
        givenResponse(Response.success(png.toResponseBody()))

        testee.fetch(URL, BrowserMode.FIRE)

        verify(service).getImage("mode=fire", URL)
    }

    @Test
    fun whenFireCookieManagerIsNotWarmedThenItIsResolvedAgain() = runTest {
        whenever(cookieManagerProvider.forMode(BrowserMode.FIRE)).thenReturn(null, fireCookies)
        givenResponse(Response.success(png.toResponseBody()))

        testee.fetch(URL, BrowserMode.FIRE)

        verify(service).getImage("mode=fire", URL)
    }

    @Test
    fun whenPageHasNoCookiesThenNoCookieHeaderIsSent() = runTest {
        whenever(regularCookies.getCookie(URL)).thenReturn(null)
        givenResponse(Response.success(png.toResponseBody()))

        testee.fetch(URL, BrowserMode.REGULAR)

        verify(service).getImage(null, URL)
    }

    @Test
    fun whenResponseIsNotSuccessfulThenNullAndNoFileIsKept() = runTest {
        givenResponse(Response.error(404, png.toResponseBody()))

        assertNull(testee.fetch(URL, BrowserMode.REGULAR))
        assertNoFileKept()
    }

    @Test
    fun whenRequestFailsThenNullAndNoFileIsKept() = runTest {
        whenever(service.getImage(anyOrNull(), any())).thenAnswer { throw IOException() }

        assertNull(testee.fetch(URL, BrowserMode.REGULAR))
        assertNoFileKept()
    }

    @Test
    fun whenResponseIsNotAnImageThenNullAndNoFileIsKept() = runTest {
        givenResponse(Response.success("<html></html>".toResponseBody()))

        assertNull(testee.fetch(URL, BrowserMode.REGULAR))
        assertNoFileKept()
    }

    @Test
    fun whenFetchIsCancelledThenTheCancellationIsRethrownAndNoFileIsKept() = runTest {
        whenever(service.getImage(anyOrNull(), any())).thenAnswer { throw CancellationException() }

        val result = runCatching { testee.fetch(URL, BrowserMode.REGULAR) }

        assertTrue(result.exceptionOrNull() is CancellationException)
        assertNoFileKept()
    }

    @Test
    fun whenDataUrlFetchedThenItIsDecodedWithoutANetworkRequest() = runTest {
        val image = testee.fetch("data:image/png;base64,${Base64.encodeToString(png, Base64.NO_WRAP)}", BrowserMode.REGULAR)!!

        assertArrayEquals(png, image.readBytes())
        verifyNoInteractions(service)
    }

    @Test
    fun whenDataUrlIsNotBase64ThenNullAndNoFileIsKept() = runTest {
        assertNull(testee.fetch("data:image/svg+xml,%3Csvg%3E%3C/svg%3E", BrowserMode.REGULAR))
        assertNoFileKept()
    }

    @Test
    fun whenDataUrlIsNotAnImageThenNullAndNoFileIsKept() = runTest {
        val notAnImage = Base64.encodeToString("hello".toByteArray(), Base64.NO_WRAP)

        assertNull(testee.fetch("data:text/plain;base64,$notAnImage", BrowserMode.REGULAR))
        assertNoFileKept()
    }

    @Test
    fun whenUrlIsNeitherNetworkNorDataThenNullWithoutANetworkRequest() = runTest {
        assertNull(testee.fetch("image.png", BrowserMode.REGULAR))
        assertNull(testee.fetch("file:///data/image.png", BrowserMode.REGULAR))

        verifyNoInteractions(service)
    }

    @Test
    fun whenAnotherFetchStartsThenTheEarlierImageIsDeleted() = runTest {
        givenResponse(Response.success(png.toResponseBody()))
        val earlier = testee.fetch(URL, BrowserMode.REGULAR)!!
        givenResponse(Response.error(404, png.toResponseBody()))

        testee.fetch(URL, BrowserMode.REGULAR)

        assertFalse(earlier.exists())
    }

    private suspend fun givenResponse(response: Response<ResponseBody>) {
        whenever(service.getImage(anyOrNull(), any())).thenReturn(response)
    }

    private fun assertNoFileKept() {
        val kept = context.cacheDir.walk().filter(File::isFile).toList()
        assertTrue("Expected no file, found $kept", kept.isEmpty())
    }

    private companion object {
        const val URL = "https://example.com/image.png"
    }
}
