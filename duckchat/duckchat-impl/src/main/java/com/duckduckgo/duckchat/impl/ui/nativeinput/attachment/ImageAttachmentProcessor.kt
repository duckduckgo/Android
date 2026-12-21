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

package com.duckduckgo.duckchat.impl.ui.nativeinput.attachment

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Base64
import androidx.core.graphics.scale
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.util.UUID
import javax.inject.Inject
import kotlin.math.max

/** Turns an image into what a prompt sends: at most 512 px on its longest side, re-encoded in its own format. */
class ImageAttachmentProcessor @Inject constructor(
    private val context: Context,
    private val appBuildConfig: AppBuildConfig,
) {

    /** Returns null when [uri] cannot be read or decoded. */
    fun process(uri: Uri): ImageAttachment? {
        val bounds = readBounds { context.contentResolver.openInputStream(uri) }
        val format = resolveFormat(context.contentResolver.getType(uri) ?: bounds.outMimeType)
        return process(bounds, format) { context.contentResolver.openInputStream(uri) }
    }

    /** Returns null when [bytes] are not an image, or when it has more than [maxPixels] pixels. */
    fun process(bytes: ByteArray, maxPixels: Long): ImageAttachment? {
        val bounds = readBounds { ByteArrayInputStream(bytes) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        if (bounds.outWidth.toLong() * bounds.outHeight > maxPixels) return null
        return process(bounds, resolveFormat(bounds.outMimeType)) { ByteArrayInputStream(bytes) }
    }

    private fun process(bounds: BitmapFactory.Options, format: String, open: () -> InputStream?): ImageAttachment? {
        val original = decodeBitmap(sampleSize(bounds.outWidth, bounds.outHeight), open) ?: return null
        val resized = resizeIfNeeded(original, MAX_DIMENSION_PX)
        val compressFormat = getCompressFormat(format)
        val base64 = encodeBitmapToBase64(resized, compressFormat)
        if (resized !== original) original.recycle()
        return ImageAttachment(
            id = UUID.randomUUID().toString(),
            bitmap = resized,
            base64Data = base64,
            format = format,
        )
    }

    private fun readBounds(open: () -> InputStream?): BitmapFactory.Options {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { open()?.use { BitmapFactory.decodeStream(it, null, bounds) } }
        return bounds
    }

    // Decodes at the largest power-of-two reduction that still leaves at least MAX_DIMENSION_PX for the resize,
    // so a large photo never sits in memory at full resolution.
    private fun sampleSize(width: Int, height: Int): Int {
        var sampleSize = 1
        while (max(width, height) / (sampleSize * 2) >= MAX_DIMENSION_PX) sampleSize *= 2
        return sampleSize
    }

    @SuppressLint("NewApi")
    private fun getCompressFormat(format: String): Bitmap.CompressFormat = when (format) {
        "jpeg" -> Bitmap.CompressFormat.JPEG
        "webp" -> if (appBuildConfig.sdkInt >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
        else -> Bitmap.CompressFormat.PNG
    }

    private fun decodeBitmap(sampleSize: Int, open: () -> InputStream?): Bitmap? = runCatching {
        val bytes = open()?.use { it.readBytes() } ?: return null
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, _, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            if (sampleSize > 1) decoder.setTargetSampleSize(sampleSize)
        }
    }.getOrNull()

    private fun resizeIfNeeded(bitmap: Bitmap, maxDimension: Int): Bitmap {
        val maxSide = max(bitmap.width, bitmap.height)
        if (maxSide <= maxDimension) return bitmap
        val scale = maxDimension.toFloat() / maxSide
        val scaledWidth = (bitmap.width * scale).toInt().coerceAtLeast(1)
        val scaledHeight = (bitmap.height * scale).toInt().coerceAtLeast(1)
        return bitmap.scale(scaledWidth, scaledHeight)
    }

    // Encoding a photo as PNG makes it several times larger, so the image's own header decides when nothing else does.
    private fun resolveFormat(mimeType: String?): String = when {
        mimeType == null -> "png"
        mimeType.contains("jpeg") || mimeType.contains("jpg") -> "jpeg"
        mimeType.contains("webp") -> "webp"
        else -> "png"
    }

    private fun encodeBitmapToBase64(bitmap: Bitmap, format: Bitmap.CompressFormat): String {
        val stream = ByteArrayOutputStream()
        bitmap.compress(format, COMPRESSION_QUALITY, stream)
        return Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)
    }

    private companion object {
        const val MAX_DIMENSION_PX = 512
        const val COMPRESSION_QUALITY = 85
    }
}
