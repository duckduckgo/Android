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

import android.util.Base64
import android.webkit.URLUtil
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.common.utils.extensions.takeIfValidHeaderValue
import com.duckduckgo.cookies.api.CookieManagerProvider
import com.duckduckgo.duckchat.impl.ui.nativeinput.attachment.ImageAttachment
import com.duckduckgo.duckchat.impl.ui.nativeinput.attachment.ImageAttachmentProcessor
import com.duckduckgo.user.agent.api.UserAgentProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import logcat.LogPriority.WARN
import logcat.logcat
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.ResponseBody
import retrofit2.Call
import retrofit2.awaitResponse
import java.io.ByteArrayOutputStream
import java.io.InputStream
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

/** Downloads a web image in memory and processes it into what a new Duck.ai chat attaches. Nothing is written to disk. */
class AskImageFetcher @Inject constructor(
    private val service: AskImageService,
    private val cookieManagerProvider: CookieManagerProvider,
    private val imageProcessor: ImageAttachmentProcessor,
    private val dispatchers: DispatcherProvider,
    private val userAgentProvider: UserAgentProvider,
) {

    /** Returns the image at [url] (network or `data:` URL), or null when it can't be fetched. */
    suspend fun fetch(url: String, browserMode: BrowserMode, isDesktop: Boolean): ImageAttachment? = withContext(dispatchers.io()) {
        try {
            withTimeoutOrNull(TIMEOUT) {
                val bytes = when {
                    URLUtil.isDataUrl(url) -> decode(url)
                    // Anything else would be resolved against the API's base URL.
                    URLUtil.isNetworkUrl(url) -> download(url, browserMode, isDesktop)
                    else -> null
                }
                bytes?.let { imageProcessor.process(it, MAX_PIXELS) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The message can carry the image URL, so only the type is logged.
            logcat(WARN) { "Duck.ai: could not fetch the image to ask about: ${e.javaClass.simpleName}" }
            null
        }
    }

    // Each hop asks for its own URL's cookies, so a redirect to another site never carries the first site's cookies.
    private suspend fun download(url: String, browserMode: BrowserMode, isDesktop: Boolean): ByteArray? {
        var location = url
        repeat(MAX_REDIRECTS + 1) {
            val userAgent = userAgentProvider.userAgent(location, isDesktop).takeIfValidHeaderValue()
            val call = service.getImage(cookie(location, browserMode), userAgent, location)
            val response = call.awaitResponse()
            if (!response.raw().isRedirect) return response.body()?.use { it.readCapped(call) }
            response.errorBody()?.close()
            location = response.headers()[LOCATION]?.let { location.toHttpUrlOrNull()?.resolve(it) }?.toString() ?: return null
        }
        return null
    }

    private suspend fun ResponseBody.readCapped(call: Call<*>): ByteArray? = coroutineScope {
        if (contentLength() > MAX_BYTES) return@coroutineScope null
        // A read stuck on a slow server ignores the timeout; cancelling the call ends it.
        val cancelOnCancel = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                call.cancel()
            }
        }
        try {
            readUpToCap(byteStream())
        } finally {
            cancelOnCancel.cancel()
        }
    }

    private suspend fun readUpToCap(input: InputStream): ByteArray? {
        val bytes = ByteArrayOutputStream()
        val chunk = ByteArray(CHUNK_BYTES)
        input.use {
            while (true) {
                currentCoroutineContext().ensureActive()
                val read = input.read(chunk)
                if (read == -1) break
                if (bytes.size() + read > MAX_BYTES) return null
                bytes.write(chunk, 0, read)
            }
        }
        return bytes.toByteArray()
    }

    private suspend fun cookie(url: String, browserMode: BrowserMode): String? {
        // Off the main thread the Fire cookie manager resolves to null until it is warmed, so that cold case asks again on main.
        val cookieManager = cookieManagerProvider.forMode(browserMode)
            ?: withContext(dispatchers.main()) { cookieManagerProvider.forMode(browserMode) }
        return cookieManager?.getCookie(url)
    }

    private fun decode(dataUrl: String): ByteArray? {
        val encoded = dataUrl.substringAfter(',')
        // Every 4 characters decode to at most 3 bytes, so an image over the cap is refused before it is decoded.
        if (encoded.length / 4L * 3 > MAX_BYTES) return null
        return Base64.decode(encoded, Base64.DEFAULT).takeIf { it.size <= MAX_BYTES }
    }

    private companion object {
        val TIMEOUT = 30.seconds
        const val MAX_BYTES = 20 * 1024 * 1024
        const val MAX_PIXELS = 50_000_000L
        const val MAX_REDIRECTS = 5
        const val CHUNK_BYTES = 8 * 1024
        const val LOCATION = "Location"
    }
}
