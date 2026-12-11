/*
 * Copyright (c) 2018 DuckDuckGo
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

import android.webkit.MimeTypeMap
import com.duckduckgo.downloads.impl.DataUriParser.ParseResult.ParsedDataUri
import okio.ByteString.Companion.decodeBase64
import java.nio.charset.StandardCharsets
import java.util.*
import javax.inject.Inject

class DataUriParser @Inject constructor() {

    fun generateFilename(url: String, fileName: String? = null): GeneratedFilename? = parseHeader(url, fileName)?.filename

    fun generate(url: String, fileName: String? = null): ParseResult {
        val header = parseHeader(url, fileName) ?: return ParseResult.Invalid
        return ParsedDataUri(
            fileTypeGeneral = header.fileTypeGeneral,
            fileTypeSpecific = header.fileTypeSpecific,
            data = url.substring(header.dataStart),
            mimeType = header.mimeType,
            filename = header.filename,
        )
    }

    // Copies only the part before the comma and at most MAX_LENGTH_FOR_MIME_TYPE_DETECTION characters of the payload:
    // a data: URL can be many MB, and copying it is enough to throw OutOfMemoryError.
    private fun parseHeader(url: String, fileName: String?): Header? {
        val offset = url.indexOf(',')
        if (offset == -1 || offset == url.length - 1) {
            return null
        }

        val prefix = url.substring(0, offset)
        val result = MIME_TYPE_REGEX.find(prefix)
        if (result == null || result.groupValues.size < 5) {
            return null
        }

        val mimeType = result.groupValues[REGEX_GROUP_MIMETYPE]
        val dataStart = offset + 1
        val suffix = parseSuffix(mimeType, url, dataStart)
        val filename = fileName ?: UUID.randomUUID().toString()

        return Header(
            fileTypeGeneral = result.groupValues[REGEX_GROUP_FILE_TYPE_GENERAL],
            fileTypeSpecific = result.groupValues[REGEX_GROUP_FILE_TYPE_SPECIFIC],
            mimeType = mimeType,
            filename = GeneratedFilename(name = filename, fileType = suffix),
            dataStart = dataStart,
        )
    }

    private fun parseSuffix(mimeType: String, url: String, dataStart: Int): String {
        val baseMimeType = mimeType.substringBefore(';')

        // MimeTypeMap returns the wrong value for "jpeg" types on some OS versions.
        if (baseMimeType == "image/jpeg") return "jpg"

        if ((baseMimeType == "text/plain" || baseMimeType == "application/octet-stream") && url.contains("base64", ignoreCase = true)) {
            val dataPart = url.substring(dataStart, minOf(dataStart + MAX_LENGTH_FOR_MIME_TYPE_DETECTION, url.length))
            val suffix = determineSuffixFromUrlPart(dataPart)
            if (suffix != null) {
                return suffix
            }
        }

        return MimeTypeMap.getSingleton().getExtensionFromMimeType(baseMimeType) ?: ""
    }

    private fun determineSuffixFromUrlPart(dataPart: String): String? {
        val decodedDataPart = dataPart.decodeBase64()?.string(StandardCharsets.UTF_8) ?: ""
        return when {
            decodedDataPart.contains("PNG") -> "png"
            decodedDataPart.contains("JFIF") -> "jpg"
            decodedDataPart.startsWith("<svg", true) -> "svg"
            decodedDataPart.startsWith("GIF") -> "gif"
            decodedDataPart.startsWith("%PDF") -> "pdf"
            decodedDataPart.startsWith("RIFF") && decodedDataPart.contains("WEBP") -> "webp"
            decodedDataPart.startsWith("BM") -> "bmp"
            else -> null
        }
    }

    companion object {
        private val MIME_TYPE_REGEX = Regex("data:(((.+)/(.+))?;.*)?")

        private const val REGEX_GROUP_MIMETYPE = 2
        private const val REGEX_GROUP_FILE_TYPE_GENERAL = 3
        private const val REGEX_GROUP_FILE_TYPE_SPECIFIC = 4

        private const val MAX_LENGTH_FOR_MIME_TYPE_DETECTION = 20
    }

    private class Header(
        val fileTypeGeneral: String,
        val fileTypeSpecific: String,
        val mimeType: String,
        val filename: GeneratedFilename,
        val dataStart: Int,
    )

    sealed class ParseResult {

        data object Invalid : ParseResult()

        data class ParsedDataUri(
            val fileTypeGeneral: String,
            val fileTypeSpecific: String,
            val data: String,
            val mimeType: String,
            val filename: GeneratedFilename,
        ) : ParseResult()
    }

    data class GeneratedFilename(
        val name: String,
        val fileType: String = "",
    ) {

        override fun toString(): String {
            if (fileType.isBlank()) {
                return name
            }
            return "$name.$fileType"
        }
    }
}
