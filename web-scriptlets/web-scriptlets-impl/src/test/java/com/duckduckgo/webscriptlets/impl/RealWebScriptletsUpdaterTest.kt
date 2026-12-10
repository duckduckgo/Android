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

package com.duckduckgo.webscriptlets.impl

import com.duckduckgo.adblocking.api.scriptlet.ScriptletDownloader
import com.duckduckgo.adblocking.api.scriptlet.ScriptletSignatureValidator
import com.duckduckgo.adblocking.api.scriptlet.ScriptletValidationResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.check
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.io.IOException

class RealWebScriptletsUpdaterTest {

    private val repository: WebScriptletsRepository = mock()
    private val downloader: ScriptletDownloader = mock()
    private val validator: ScriptletSignatureValidator = mock()

    private val updater = RealWebScriptletsUpdater(repository, downloader, validator)

    private val mainEntry = WebScriptletEntry(url = "https://cdn.example/main.js", signature = "main-sig")
    private val mainBytes = "main-bytes".toByteArray()
    private val bundle = WebScriptletsBundle(version = "2026.12.8", scriptlets = mapOf(MAIN_SCRIPTLET_FILE to mainEntry))

    @Test
    fun whenStoredVersionMatchesThenUpdateReturnsSuccessWithoutDownloading() = runTest {
        whenever(repository.getStoredVersion()).thenReturn("2026.12.8")

        assertEquals(WebScriptletsUpdateResult.Success, updater.update(bundle))
        verify(downloader, never()).download(any())
        verify(repository, never()).storeScriptlets(any(), any())
    }

    @Test
    fun whenScriptletIsValidThenItIsStored() = runTest {
        whenever(repository.getStoredVersion()).thenReturn(null)
        whenever(downloader.download(mainEntry.url)).thenReturn(Result.success(mainBytes))
        whenever(validator.validate(mainBytes, mainEntry.signature)).thenReturn(ScriptletValidationResult.Valid)

        assertEquals(WebScriptletsUpdateResult.Success, updater.update(bundle))
        verify(repository).storeScriptlets(
            eq("2026.12.8"),
            check { stored ->
                assertEquals(setOf(MAIN_SCRIPTLET_FILE), stored.keys)
                assertEquals(String(mainBytes), String(stored.getValue(MAIN_SCRIPTLET_FILE)))
            },
        )
    }

    @Test
    fun whenSignatureIsInvalidThenUpdateReturnsRetryAndDoesNotStore() = runTest {
        whenever(repository.getStoredVersion()).thenReturn("0.0.0")
        whenever(downloader.download(mainEntry.url)).thenReturn(Result.success(mainBytes))
        whenever(validator.validate(mainBytes, mainEntry.signature))
            .thenReturn(ScriptletValidationResult.Invalid.SignatureVerificationFailed)

        assertEquals(WebScriptletsUpdateResult.Retry, updater.update(bundle))
        verify(repository, never()).storeScriptlets(any(), any())
    }

    @Test
    fun whenDownloadFailsThenUpdateReturnsRetryAndDoesNotStore() = runTest {
        whenever(repository.getStoredVersion()).thenReturn("0.0.0")
        whenever(downloader.download(mainEntry.url)).thenReturn(Result.failure(IOException("boom")))

        assertEquals(WebScriptletsUpdateResult.Retry, updater.update(bundle))
        verify(validator, never()).validate(any(), any())
        verify(repository, never()).storeScriptlets(any(), any())
    }

    @Test
    fun whenStoringFailsThenUpdateReturnsRetry() = runTest {
        whenever(repository.getStoredVersion()).thenReturn("0.0.0")
        whenever(downloader.download(mainEntry.url)).thenReturn(Result.success(mainBytes))
        whenever(validator.validate(mainBytes, mainEntry.signature)).thenReturn(ScriptletValidationResult.Valid)
        whenever(repository.storeScriptlets(any(), any())).thenThrow(RuntimeException("db boom"))

        assertEquals(WebScriptletsUpdateResult.Retry, updater.update(bundle))
    }

    @Test
    fun whenScriptletsContainUnknownNamesThenOnlyTheMainFileIsDownloadedAndStored() = runTest {
        val unknownEntry = WebScriptletEntry(url = "https://cdn.example/other.js", signature = "other-sig")
        val isolatedEntry = WebScriptletEntry(url = "https://cdn.example/isolated.js", signature = "isolated-sig")
        val settings = bundle.copy(
            scriptlets = mapOf(
                MAIN_SCRIPTLET_FILE to mainEntry,
                "web-scriptlets/isolated/scriptlets.js" to isolatedEntry,
                "scriptlets/main/ublock-filters.js" to unknownEntry,
            ),
        )
        whenever(repository.getStoredVersion()).thenReturn("0.0.0")
        whenever(downloader.download(mainEntry.url)).thenReturn(Result.success(mainBytes))
        whenever(validator.validate(mainBytes, mainEntry.signature)).thenReturn(ScriptletValidationResult.Valid)

        assertEquals(WebScriptletsUpdateResult.Success, updater.update(settings))
        verify(downloader, never()).download(unknownEntry.url)
        verify(downloader, never()).download(isolatedEntry.url)
        verify(repository).storeScriptlets(eq("2026.12.8"), check { assertEquals(setOf(MAIN_SCRIPTLET_FILE), it.keys) })
    }

    @Test
    fun whenOnlyUnknownNamesArePresentThenVersionIsStoredWithNoScriptlets() = runTest {
        val unknownEntry = WebScriptletEntry(url = "https://cdn.example/other.js", signature = "other-sig")
        whenever(repository.getStoredVersion()).thenReturn("0.0.0")

        assertEquals(
            WebScriptletsUpdateResult.Success,
            updater.update(bundle.copy(scriptlets = mapOf("other.js" to unknownEntry))),
        )
        verify(downloader, never()).download(any())
        verify(repository).storeScriptlets(eq("2026.12.8"), eq(emptyMap()))
    }

    @Test
    fun whenScriptletIsEmptyThenItIsNotStored() = runTest {
        val emptyBytes = ByteArray(0)
        whenever(repository.getStoredVersion()).thenReturn("0.0.0")
        whenever(downloader.download(mainEntry.url)).thenReturn(Result.success(emptyBytes))
        whenever(validator.validate(emptyBytes, mainEntry.signature)).thenReturn(ScriptletValidationResult.Valid)

        assertEquals(WebScriptletsUpdateResult.Success, updater.update(bundle))
        verify(repository).storeScriptlets(eq("2026.12.8"), eq(emptyMap()))
    }
}
