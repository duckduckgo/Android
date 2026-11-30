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

import com.duckduckgo.common.utils.network.CookieSource
import com.duckduckgo.downloads.impl.di.DownloadsModule
import okhttp3.Cache
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import retrofit2.Retrofit
import java.net.InetAddress

class DownloadFileServiceTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val server = MockWebServer()
    private lateinit var cache: Cache
    private lateinit var apiClient: OkHttpClient
    private lateinit var service: DownloadFileService

    @Before
    fun setup() {
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        cache = Cache(temporaryFolder.newFolder("http-cache"), 1024L * 1024L)
        apiClient = OkHttpClient.Builder().cache(cache).build()
        val apiRetrofit = Retrofit.Builder().baseUrl(server.url("/")).client(apiClient).build()
        service = DownloadsModule().provideDownloadFileService(apiRetrofit, lazyOf(apiClient))
    }

    @After
    fun tearDown() {
        server.shutdown()
        cache.close()
    }

    @Test
    fun whenRequestingFileDetailsThenHeadSendsWildcardAcceptHeader() {
        val request = checkNotNull(service.getFileDetails(userAgent = "test-user-agent", urlString = "file.pdf")).request()

        assertEquals("HEAD", request.method)
        assertEquals(listOf("*/*"), request.headers.values("Accept"))
    }

    @Test
    fun whenDownloadingAFileThenGetSendsWildcardAcceptHeader() {
        val request = service.downloadFile(cookies = { null }, authorization = null, userAgent = "test-user-agent", urlString = "file.pdf").request()

        assertEquals("GET", request.method)
        assertEquals(listOf("*/*"), request.headers.values("Accept"))
    }

    @Test
    fun whenFileIsDownloadedThenTheResponseIsNotStoredInTheApiHttpCache() {
        server.enqueue(MockResponse().setBody("protected file"))

        download(server.url("/file.zip"), cookies = { null }, authorization = "Basic dXNlcjpwYXNz")

        assertEquals(0, cache.writeSuccessCount())
    }

    @Test
    fun whenTheSameResponseIsFetchedWithTheApiClientThenItsHttpCacheStoresIt() {
        server.enqueue(MockResponse().setBody("protected file"))

        apiClient.newCall(Request.Builder().url(server.url("/file.zip")).build()).execute().use { it.body!!.string() }

        assertEquals(1, cache.writeSuccessCount())
    }

    @Test
    fun whenDownloadRedirectsToAnotherHostThenThatRequestCarriesOnlyThatHostsCookiesAndNoCredentials() {
        val protectedUrl = server.url("/file.zip").newBuilder().host("localhost").build()
        val cdnUrl = server.url("/cdn/file.zip").newBuilder().host("127.0.0.1").build()
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", cdnUrl.toString()))
        server.enqueue(MockResponse().setBody("protected file"))
        val cookiesByHost = mapOf("localhost" to "session=abc123", "127.0.0.1" to "edge=1")

        download(protectedUrl, cookies = { url -> cookiesByHost[url.toHttpUrl().host] }, authorization = "Basic dXNlcjpwYXNz")

        val first = server.takeRequest()
        assertEquals("session=abc123", first.getHeader("Cookie"))
        assertEquals("Basic dXNlcjpwYXNz", first.getHeader("Authorization"))
        val redirected = server.takeRequest()
        assertEquals("/cdn/file.zip", redirected.path)
        assertEquals("edge=1", redirected.getHeader("Cookie"))
        assertNull(redirected.getHeader("Authorization"))
    }

    @Test
    fun whenDownloadRedirectsToAHostWithoutCookiesThenThatRequestCarriesNone() {
        val protectedUrl = server.url("/file.zip").newBuilder().host("localhost").build()
        val cdnUrl = server.url("/cdn/file.zip").newBuilder().host("127.0.0.1").build()
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", cdnUrl.toString()))
        server.enqueue(MockResponse().setBody("protected file"))

        download(protectedUrl, cookies = { url -> "session=abc123".takeIf { url.toHttpUrl().host == "localhost" } }, authorization = null)

        server.takeRequest()
        assertNull(server.takeRequest().getHeader("Cookie"))
    }

    @Test
    fun whenCookieValueIsNotAsciiThenItIsSentAsTheWebViewHoldsIt() {
        server.enqueue(MockResponse().setBody("file"))

        download(server.url("/file.zip"), cookies = { "pref=café" }, authorization = null)

        assertEquals("pref=café", server.takeRequest().getHeader("Cookie"))
    }

    private fun download(url: HttpUrl, cookies: CookieSource, authorization: String?) {
        service.downloadFile(cookies = cookies, authorization = authorization, userAgent = null, urlString = url.toString())
            .execute()
            .body()!!
            .use { it.string() }
    }
}
