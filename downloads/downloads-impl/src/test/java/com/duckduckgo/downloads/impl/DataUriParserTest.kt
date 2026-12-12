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

import android.webkit.MimeTypeMap
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.downloads.impl.DataUriParser.ParseResult.Invalid
import com.duckduckgo.downloads.impl.DataUriParser.ParseResult.ParsedDataUri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import java.lang.management.ManagementFactory

@RunWith(AndroidJUnit4::class)
class DataUriParserTest {

    private lateinit var testee: DataUriParser

    @Before
    fun setup() {
        shadowOf(MimeTypeMap.getSingleton()).addExtensionMimeTypeMapping("jpg", "image/jpeg")
        shadowOf(MimeTypeMap.getSingleton()).addExtensionMimeTypeMapping("png", "image/png")
        shadowOf(MimeTypeMap.getSingleton()).addExtensionMimeTypeMapping("txt", "text/plain")
        testee = DataUriParser()
    }

    @Test
    fun whenMimeTypeProvidedAsImagePngThenPngSuffixGenerated() {
        val parsed = testee.generate("data:image/png;base64,AAAA") as ParsedDataUri
        assertEquals("png", parsed.filename.fileType)
    }

    @Test
    fun whenMimeTypeProvidedAsImageJpegThenJpgSuffixGenerated() {
        val parsed = testee.generate("data:image/jpeg;base64,AAAA") as ParsedDataUri
        assertEquals("jpg", parsed.filename.fileType)
    }

    @Test
    fun whenMimeTypeProvidedAsArbitraryImageTypeThenNoSuffixGenerated() {
        val parsed = testee.generate("data:image/foo;base64,AAAA") as ParsedDataUri
        assertEquals("", parsed.filename.fileType)
    }

    @Test
    fun whenMimeTypeNotProvidedThenNoSuffixAdded() {
        val parsed = testee.generate("data:,AAAA") as ParsedDataUri
        assertEquals("", parsed.filename.fileType)
    }

    @Test
    fun whenInvalidDataUriProvidedInvalidTypeTurned() {
        val parsed = testee.generate("AAAA")
        assertTrue(parsed === Invalid)
    }

    @Test
    fun whenInvalidDataUriContainingCommaIsProvidedTheInvalidTypeTurned() {
        val parsed = testee.generate("data:,")
        assertTrue(parsed === Invalid)
    }

    @Test
    fun whenKnownMimeTypeProvidedAsNonImageTypeThenSuffixStillGenerated() {
        val parsed = testee.generate("data:text/plain;base64,AAAA") as ParsedDataUri
        assertEquals("txt", parsed.filename.fileType)
    }

    @Test
    fun whenMimeTypeNotProvidedThenNoSuffixAddedInToString() {
        val filename = testee.generate("data:,AAAA") as ParsedDataUri
        assertFalse(filename.toString().contains("."))
    }

    @Test
    fun whenMimeTypeIsTextPlainAndDataIsBase64AndIsPngThenSuffixIsPng() {
        val parsed = testee.generate("data:text/plain;base64,iVBORw0KGgo") as ParsedDataUri
        assertEquals("png", parsed.filename.fileType)
    }

    @Test
    fun whenMimeTypeIsTextPlainAndDataIsBase64AndIsJfifThenSuffixIsJpg() {
        val parsed = testee.generate("data:text/plain;base64,/9j/4AAQSkZJRgABAQ") as ParsedDataUri
        assertEquals("jpg", parsed.filename.fileType)
    }

    @Test
    fun whenMimeTypeIsTextPlainAndDataIsBase64AndIsSvgThenSuffixIsSvg() {
        val parsed = testee.generate("data:text/plain;base64,PHN2ZyB2ZXJzaW9uPSIxLjIiIHhtbG5zPSJodHRwOi8vd3d3LnczLm9yZy") as ParsedDataUri
        assertEquals("svg", parsed.filename.fileType)
    }

    @Test
    fun whenMimeTypeIsTextPlainAndDataIsBase64AndIsGifThenSuffixIsGif() {
        val parsed = testee.generate("data:text/plain;base64,R0lGODlhAAXQAocAAP") as ParsedDataUri
        assertEquals("gif", parsed.filename.fileType)
    }

    @Test
    fun whenMimeTypeIsTextPlainAndDataIsBase64AndIsPdfThenSuffixIsPdf() {
        val parsed = testee.generate("data:text/plain;base64,JVBERi0xLjEKMSAwIG9iag") as ParsedDataUri
        assertEquals("pdf", parsed.filename.fileType)
    }

    @Test
    fun whenMimeTypeIsTextPlainAndDataIsBase64AndIsWebpThenSuffixIsWebp() {
        val parsed = testee.generate("data:text/plain;base64,UklGRs4IAABXRUJQVlA4WAo") as ParsedDataUri
        assertEquals("webp", parsed.filename.fileType)
    }

    @Test
    fun whenMimeTypeIsTextPlainAndDataIsBase64AndIsBpThenSuffixIsBmp() {
        val parsed = testee.generate("data:text/plain;base64,Qk1AwgEA") as ParsedDataUri
        assertEquals("bmp", parsed.filename.fileType)
    }

    @Test
    fun whenMimeTypeIsTextPlainAndDataIsBase64AndIsUnknownThenSuffixIsTxt() {
        val parsed = testee.generate("data:text/plain;base64,RUJQVlA4WAo") as ParsedDataUri
        assertEquals("txt", parsed.filename.fileType)
    }

    @Test
    fun whenMimeTypeIsImageJpegThenSuffixIsJpg() {
        val parsed = testee.generate("data:image/jpeg;base64,RUJQVlA4WAo") as ParsedDataUri
        assertEquals("jpg", parsed.filename.fileType)
    }

    @Test
    fun whenMimeTypeIsApplicationOctetStreamAndDataIsBase64AndIsPdfThenSuffixIsPdf() {
        val parsed = testee.generate("data:application/octet-stream;base64,JVBERi0xLjMKJeL") as ParsedDataUri
        assertEquals("pdf", parsed.filename.fileType)
    }

    @Test
    fun whenMimeTypeParametersArePresentThenStripParametersAndParseDataUri() {
        val parsed = testee.generate("data:text/plain;charset=utf-8;base64,77u/VGhpcyBjb252ZXJz") as ParsedDataUri
        assertEquals("txt", parsed.filename.fileType)
    }

    @Test
    fun whenFileNameProvidedThenParseDataUriWithProvidedFileName() {
        val parseResult = testee.generate("data:text/plain;base64,77u/VGhpcyBjb252ZXJz", fileName = "file_name") as ParsedDataUri
        assertEquals("file_name.txt", parseResult.filename.toString())
    }

    @Test
    fun whenDataUriIsLargeThenGenerateFilenameDetectsFileTypeFromStartOfPayload() {
        val url = "data:text/plain;base64,iVBORw0KGgo" + "A".repeat(20 * 1024 * 1024)
        assertEquals("large_file.png", testee.generateFilename(url, fileName = "large_file").toString())
    }

    @Test
    fun whenDataUriIsLargeThenGenerateFilenameDoesNotCopyThePayload() {
        val payloadBytes = 20L * 1024 * 1024
        val url = "data:text/plain;base64,iVBORw0KGgo" + "A".repeat(payloadBytes.toInt())
        testee.generateFilename("data:text/plain;base64,iVBORw0KGgo", fileName = "warm_up")

        val generateFilenameBytes = allocatedBytes { testee.generateFilename(url, fileName = "large_file") }
        val generateBytes = allocatedBytes { testee.generate(url, fileName = "large_file") }

        assertTrue("generate copies the payload: $generateBytes bytes", generateBytes >= payloadBytes)
        assertTrue("generateFilename allocated $generateFilenameBytes bytes", generateFilenameBytes < payloadBytes / 20)
    }

    private fun allocatedBytes(block: () -> Unit): Long {
        val threads = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
        val threadId = Thread.currentThread().id
        val before = threads.getThreadAllocatedBytes(threadId)
        block()
        return threads.getThreadAllocatedBytes(threadId) - before
    }

    @Test
    fun whenDataUriIsInvalidThenGenerateFilenameReturnsNull() {
        assertNull(testee.generateFilename("AAAA"))
        assertNull(testee.generateFilename("data:,"))
        assertNull(testee.generateFilename("data:image/png;base64,"))
    }

    @Test
    fun whenDataUriIsValidThenGenerateFilenameMatchesGenerate() {
        listOf(
            "data:image/png;base64,AAAA",
            "data:image/jpeg;base64,AAAA",
            "data:image/foo;base64,AAAA",
            "data:,AAAA",
            "data:text/plain;base64,AAAA",
            "data:text/plain;base64,iVBORw0KGgo",
            "data:text/plain;base64,R0lGODlhAAXQAocAAP",
            "data:text/plain;base64,RUJQVlA4WAo",
            "data:application/octet-stream;base64,JVBERi0xLjMKJeL",
            "data:text/plain;charset=utf-8;base64,77u/VGhpcyBjb252ZXJz",
            "data:text/plain;base64,iVBO",
        ).forEach { url ->
            val parsed = testee.generate(url, fileName = "name") as ParsedDataUri
            assertEquals(url, parsed.filename, testee.generateFilename(url, fileName = "name"))
        }
    }

    @Test
    fun whenDataUriIsValidThenGenerateReturnsPayloadAfterFirstComma() {
        val parsed = testee.generate("data:text/plain;base64,QUJD,REVG") as ParsedDataUri
        assertEquals("QUJD,REVG", parsed.data)
        assertEquals("text/plain", parsed.mimeType)
        assertEquals("text", parsed.fileTypeGeneral)
        assertEquals("plain", parsed.fileTypeSpecific)
    }
}
