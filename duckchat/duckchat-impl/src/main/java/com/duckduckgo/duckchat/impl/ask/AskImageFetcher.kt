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
import android.graphics.BitmapFactory
import android.util.Base64
import android.webkit.URLUtil
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.cookies.api.CookieManagerProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import logcat.LogPriority.WARN
import logcat.logcat
import java.io.File
import javax.inject.Inject

/** Copies a web image into the app's cache, so a new Duck.ai chat can attach it. */
class AskImageFetcher @Inject constructor(
    private val context: Context,
    private val service: AskImageService,
    private val cookieManagerProvider: CookieManagerProvider,
    private val dispatchers: DispatcherProvider,
) {

    /**
     * Returns the image at [url] (network or `data:` URL), requested with [browserMode]'s cookies. Returns null, keeping no file,
     * when it cannot be fetched or decoded as an image. Each call first deletes the image an earlier call left behind.
     */
    suspend fun fetch(url: String, browserMode: BrowserMode): File? = withContext(dispatchers.io()) {
        val directory = File(context.cacheDir, DIRECTORY_NAME)
        directory.deleteRecursively()
        directory.mkdirs()
        // A file of its own, so a fetch that is cancelled for a newer one cannot delete the newer one's image.
        val file = File.createTempFile(FILE_PREFIX, null, directory)
        val isImage = try {
            val isWritten = when {
                URLUtil.isDataUrl(url) -> decode(url, file)
                // Anything else would be resolved against the API's base URL.
                URLUtil.isNetworkUrl(url) -> download(url, browserMode, file)
                else -> false
            }
            // The copy never suspends, so a cancel that arrived during it only shows up here, in time to delete the file.
            ensureActive()
            isWritten && file.isImage()
        } catch (e: CancellationException) {
            file.delete()
            throw e
        } catch (e: Exception) {
            // The message can carry the image URL, so only the type is logged.
            logcat(WARN) { "Duck.ai: could not fetch the image to ask about: ${e.javaClass.simpleName}" }
            false
        }
        if (!isImage) file.delete()
        file.takeIf { isImage }
    }

    private suspend fun download(url: String, browserMode: BrowserMode, file: File): Boolean {
        val body = service.getImage(cookie(url, browserMode), url).body() ?: return false
        body.byteStream().use { input -> file.outputStream().use { input.copyTo(it) } }
        return true
    }

    private suspend fun cookie(url: String, browserMode: BrowserMode): String? {
        // Off the main thread the Fire cookie manager resolves to null until it is warmed, so that cold case asks again on main.
        val cookieManager = cookieManagerProvider.forMode(browserMode)
            ?: withContext(dispatchers.main()) { cookieManagerProvider.forMode(browserMode) }
        return cookieManager?.getCookie(url)
    }

    private fun decode(dataUrl: String, file: File): Boolean {
        file.writeBytes(Base64.decode(dataUrl.substringAfter(','), Base64.DEFAULT))
        return true
    }

    private fun File.isImage(): Boolean {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        return bounds.outWidth > 0 && bounds.outHeight > 0
    }

    private companion object {
        const val DIRECTORY_NAME = "duckai-ask"
        const val FILE_PREFIX = "image"
    }
}
