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

package com.duckduckgo.adblocking.impl

import com.duckduckgo.adblocking.impl.AdBlockingPixelNames.AD_BLOCKING_SCRIPTLETS_FETCH_ERROR_COUNT
import com.duckduckgo.adblocking.impl.AdBlockingPixelNames.AD_BLOCKING_SCRIPTLETS_FETCH_ERROR_DAILY
import com.duckduckgo.adblocking.impl.AdBlockingPixelNames.AD_BLOCKING_SCRIPTLETS_INSTALLED_COUNT
import com.duckduckgo.adblocking.impl.AdBlockingPixelNames.AD_BLOCKING_SCRIPTLETS_INSTALLED_DAILY
import com.duckduckgo.adblocking.impl.AdBlockingPixelNames.AD_BLOCKING_SCRIPTLETS_INSTALL_ERROR_COUNT
import com.duckduckgo.adblocking.impl.AdBlockingPixelNames.AD_BLOCKING_SCRIPTLETS_INSTALL_ERROR_DAILY
import com.duckduckgo.adblocking.impl.AdBlockingPixelNames.AD_BLOCKING_SCRIPTLETS_VALIDATION_ERROR_COUNT
import com.duckduckgo.adblocking.impl.AdBlockingPixelNames.AD_BLOCKING_SCRIPTLETS_VALIDATION_ERROR_DAILY
import com.duckduckgo.adblocking.impl.domain.RealScriptletUpdater
import com.duckduckgo.adblocking.impl.domain.ScriptletSignatureValidator
import com.duckduckgo.adblocking.impl.domain.ScriptletUpdateResult
import com.duckduckgo.adblocking.impl.domain.ScriptletValidationResult
import com.duckduckgo.adblocking.impl.remoteconfig.AdBlockingExtensionSettings
import com.duckduckgo.adblocking.impl.remoteconfig.ScriptletEntry
import com.duckduckgo.app.statistics.pixels.Pixel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.check
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever
import java.io.IOException

class RealScriptletUpdaterTest {

    private val repository: AdBlockingExtensionRepository = mock()
    private val downloader: ScriptletDownloader = mock()
    private val validator: ScriptletSignatureValidator = mock()
    private val pixel: Pixel = mock()

    private val updater = RealScriptletUpdater(repository, downloader, validator, pixel)

    private val isolatedPath = "scriptlets/isolated/ublock-filters.js"
    private val mainPath = "scriptlets/main/ublock-filters.js"
    private val isolatedEntry = ScriptletEntry(url = "https://cdn.example/isolated.js", signature = "iso-sig")
    private val mainEntry = ScriptletEntry(url = "https://cdn.example/main.js", signature = "main-sig")
    private val isolatedBytes = "isolated-bytes".toByteArray()
    private val mainBytes = "main-bytes".toByteArray()

    private val validSettings = AdBlockingExtensionSettings(
        version = "2026.3.9",
        scriptlets = mapOf(isolatedPath to isolatedEntry, mainPath to mainEntry),
    )

    @Test
    fun whenStoredVersionMatchesRemoteVersionThenUpdateReturnsSuccess() = runTest {
        whenever(repository.getStoredVersion()).thenReturn("2026.3.9")

        assertEquals(ScriptletUpdateResult.Success, updater.update(validSettings))
        verify(downloader, never()).download(any())
        verify(repository, never()).storeScriptlets(any(), any())
    }

    @Test
    fun whenSingleDownloadFailsThenUpdateReturnsRetryAndDoesNotPersist() = runTest {
        whenever(repository.getStoredVersion()).thenReturn("0.0.0")
        whenever(downloader.download(isolatedEntry.url)).thenReturn(kotlin.Result.success(isolatedBytes))
        whenever(downloader.download(mainEntry.url)).thenReturn(kotlin.Result.failure(IOException("boom")))
        whenever(validator.validate(isolatedBytes, isolatedEntry.signature)).thenReturn(ScriptletValidationResult.Valid)

        assertEquals(ScriptletUpdateResult.Retry, updater.update(validSettings))
        verify(repository, never()).storeScriptlets(any(), any())
        verify(pixel).enqueueFire(AD_BLOCKING_SCRIPTLETS_FETCH_ERROR_DAILY, type = Pixel.PixelType.Daily())
        verify(pixel).enqueueFire(AD_BLOCKING_SCRIPTLETS_FETCH_ERROR_COUNT)
    }

    @Test
    fun whenValidationFailsForAnyScriptletThenUpdateReturnsRetryAndDoesNotPersist() = runTest {
        whenever(repository.getStoredVersion()).thenReturn("0.0.0")
        whenever(downloader.download(isolatedEntry.url)).thenReturn(kotlin.Result.success(isolatedBytes))
        whenever(downloader.download(mainEntry.url)).thenReturn(kotlin.Result.success(mainBytes))
        whenever(validator.validate(isolatedBytes, isolatedEntry.signature)).thenReturn(ScriptletValidationResult.Valid)
        whenever(validator.validate(mainBytes, mainEntry.signature))
            .thenReturn(ScriptletValidationResult.Invalid.SignatureVerificationFailed)

        assertEquals(ScriptletUpdateResult.Retry, updater.update(validSettings))
        verify(repository, never()).storeScriptlets(any(), any())
        verify(pixel).enqueueFire(
            AD_BLOCKING_SCRIPTLETS_VALIDATION_ERROR_DAILY,
            parameters = mapOf("reason" to "SignatureVerificationFailed"),
            type = Pixel.PixelType.Daily(),
        )
        verify(pixel).enqueueFire(
            AD_BLOCKING_SCRIPTLETS_VALIDATION_ERROR_COUNT,
            parameters = mapOf("reason" to "SignatureVerificationFailed"),
        )
    }

    @Test
    fun whenMultipleDownloadsFailThenFetchErrorPixelsFiredOnlyOnce() = runTest {
        whenever(repository.getStoredVersion()).thenReturn("0.0.0")
        whenever(downloader.download(isolatedEntry.url)).thenReturn(kotlin.Result.failure(IOException("boom1")))
        whenever(downloader.download(mainEntry.url)).thenReturn(kotlin.Result.failure(IOException("boom2")))

        assertEquals(ScriptletUpdateResult.Retry, updater.update(validSettings))
        verify(pixel, times(1)).enqueueFire(AD_BLOCKING_SCRIPTLETS_FETCH_ERROR_DAILY, type = Pixel.PixelType.Daily())
        verify(pixel, times(1)).enqueueFire(AD_BLOCKING_SCRIPTLETS_FETCH_ERROR_COUNT)
        verifyNoMoreInteractions(pixel)
    }

    @Test
    fun whenMultipleValidationsFailThenValidationErrorPixelsFiredOnlyOnce() = runTest {
        whenever(repository.getStoredVersion()).thenReturn("0.0.0")
        whenever(downloader.download(isolatedEntry.url)).thenReturn(kotlin.Result.success(isolatedBytes))
        whenever(downloader.download(mainEntry.url)).thenReturn(kotlin.Result.success(mainBytes))
        whenever(validator.validate(isolatedBytes, isolatedEntry.signature))
            .thenReturn(ScriptletValidationResult.Invalid.SignatureVerificationFailed)
        whenever(validator.validate(mainBytes, mainEntry.signature))
            .thenReturn(ScriptletValidationResult.Invalid.SignatureVerificationFailed)

        assertEquals(ScriptletUpdateResult.Retry, updater.update(validSettings))
        verify(pixel, times(1)).enqueueFire(
            AD_BLOCKING_SCRIPTLETS_VALIDATION_ERROR_DAILY,
            parameters = mapOf("reason" to "SignatureVerificationFailed"),
            type = Pixel.PixelType.Daily(),
        )
        verify(pixel, times(1)).enqueueFire(
            AD_BLOCKING_SCRIPTLETS_VALIDATION_ERROR_COUNT,
            parameters = mapOf("reason" to "SignatureVerificationFailed"),
        )
        verifyNoMoreInteractions(pixel)
    }

    @Test
    fun whenAllScriptletsValidThenUpdateReturnsSuccessAndStoresAllScriptlets() = runTest {
        whenever(repository.getStoredVersion()).thenReturn("0.0.0")
        whenever(downloader.download(isolatedEntry.url)).thenReturn(kotlin.Result.success(isolatedBytes))
        whenever(downloader.download(mainEntry.url)).thenReturn(kotlin.Result.success(mainBytes))
        whenever(validator.validate(isolatedBytes, isolatedEntry.signature)).thenReturn(ScriptletValidationResult.Valid)
        whenever(validator.validate(mainBytes, mainEntry.signature)).thenReturn(ScriptletValidationResult.Valid)

        assertEquals(ScriptletUpdateResult.Success, updater.update(validSettings))
        verify(repository).storeScriptlets(
            eq("2026.3.9"),
            check { stored ->
                assertEquals(setOf(isolatedPath, mainPath), stored.keys)
                assertEquals(String(isolatedBytes), String(stored.getValue(isolatedPath)))
                assertEquals(String(mainBytes), String(stored.getValue(mainPath)))
            },
        )
        verify(pixel).enqueueFire(
            AD_BLOCKING_SCRIPTLETS_INSTALLED_DAILY,
            parameters = mapOf("version" to "2026.3.9"),
            type = Pixel.PixelType.Daily(),
        )
        verify(pixel).enqueueFire(
            AD_BLOCKING_SCRIPTLETS_INSTALLED_COUNT,
            parameters = mapOf("version" to "2026.3.9"),
        )
    }

    @Test
    fun whenStoredVersionIsNullThenSuccessfulUpdateFiresInstalledPixel() = runTest {
        whenever(repository.getStoredVersion()).thenReturn(null)
        whenever(downloader.download(isolatedEntry.url)).thenReturn(kotlin.Result.success(isolatedBytes))
        whenever(downloader.download(mainEntry.url)).thenReturn(kotlin.Result.success(mainBytes))
        whenever(validator.validate(isolatedBytes, isolatedEntry.signature)).thenReturn(ScriptletValidationResult.Valid)
        whenever(validator.validate(mainBytes, mainEntry.signature)).thenReturn(ScriptletValidationResult.Valid)

        assertEquals(ScriptletUpdateResult.Success, updater.update(validSettings))
        verify(repository).storeScriptlets(eq("2026.3.9"), any())
        verify(pixel).enqueueFire(
            AD_BLOCKING_SCRIPTLETS_INSTALLED_DAILY,
            parameters = mapOf("version" to "2026.3.9"),
            type = Pixel.PixelType.Daily(),
        )
        verify(pixel).enqueueFire(
            AD_BLOCKING_SCRIPTLETS_INSTALLED_COUNT,
            parameters = mapOf("version" to "2026.3.9"),
        )
    }

    @Test
    fun whenStoringScriptletsFailsThenUpdateReturnsRetryAndFiresInstallError() = runTest {
        whenever(repository.getStoredVersion()).thenReturn("0.0.0")
        whenever(downloader.download(isolatedEntry.url)).thenReturn(kotlin.Result.success(isolatedBytes))
        whenever(downloader.download(mainEntry.url)).thenReturn(kotlin.Result.success(mainBytes))
        whenever(validator.validate(isolatedBytes, isolatedEntry.signature)).thenReturn(ScriptletValidationResult.Valid)
        whenever(validator.validate(mainBytes, mainEntry.signature)).thenReturn(ScriptletValidationResult.Valid)
        whenever(repository.storeScriptlets(any(), any())).thenThrow(RuntimeException("db boom"))

        assertEquals(ScriptletUpdateResult.Retry, updater.update(validSettings))
        verify(pixel).enqueueFire(AD_BLOCKING_SCRIPTLETS_INSTALL_ERROR_DAILY, type = Pixel.PixelType.Daily())
        verify(pixel).enqueueFire(AD_BLOCKING_SCRIPTLETS_INSTALL_ERROR_COUNT)
        verify(pixel, never()).enqueueFire(AD_BLOCKING_SCRIPTLETS_INSTALLED_DAILY, type = Pixel.PixelType.Daily())
    }

    @Test
    fun whenSettingsHasNoScriptletsThenUpdateReturnsSuccessAndStoresEmptyMap() = runTest {
        whenever(repository.getStoredVersion()).thenReturn("0.0.0")

        assertEquals(ScriptletUpdateResult.Success, updater.update(validSettings.copy(scriptlets = emptyMap())))
        verify(downloader, never()).download(any())
        verify(repository).storeScriptlets(eq("2026.3.9"), eq(emptyMap()))
    }

    @Test
    fun whenScriptletContentIsEmptyThenItIsNotStored() = runTest {
        val emptyBytes = ByteArray(0)
        whenever(repository.getStoredVersion()).thenReturn("0.0.0")
        whenever(downloader.download(isolatedEntry.url)).thenReturn(kotlin.Result.success(emptyBytes))
        whenever(downloader.download(mainEntry.url)).thenReturn(kotlin.Result.success(mainBytes))
        whenever(validator.validate(emptyBytes, isolatedEntry.signature)).thenReturn(ScriptletValidationResult.Valid)
        whenever(validator.validate(mainBytes, mainEntry.signature)).thenReturn(ScriptletValidationResult.Valid)

        assertEquals(ScriptletUpdateResult.Success, updater.update(validSettings))
        verify(repository).storeScriptlets(
            eq("2026.3.9"),
            check { stored ->
                assertEquals(setOf(mainPath), stored.keys)
                assertEquals(String(mainBytes), String(stored.getValue(mainPath)))
            },
        )
    }

    @Test
    fun whenScriptletsContainNamesNotInAllowlistThenOnlyAllowlistedEntriesAreDownloadedAndStored() = runTest {
        val rulesPath = "rules/youtube.json"
        val rulesEntry = ScriptletEntry(url = "https://cdn.example/rules.json", signature = "rules-sig")
        val unknownJsPath = "scriptlets/other/something.js"
        val unknownJsEntry = ScriptletEntry(url = "https://cdn.example/other.js", signature = "other-sig")
        val settings = validSettings.copy(
            scriptlets = mapOf(
                isolatedPath to isolatedEntry,
                rulesPath to rulesEntry,
                unknownJsPath to unknownJsEntry,
                mainPath to mainEntry,
            ),
        )
        whenever(repository.getStoredVersion()).thenReturn("0.0.0")
        whenever(downloader.download(isolatedEntry.url)).thenReturn(kotlin.Result.success(isolatedBytes))
        whenever(downloader.download(mainEntry.url)).thenReturn(kotlin.Result.success(mainBytes))
        whenever(validator.validate(isolatedBytes, isolatedEntry.signature)).thenReturn(ScriptletValidationResult.Valid)
        whenever(validator.validate(mainBytes, mainEntry.signature)).thenReturn(ScriptletValidationResult.Valid)

        assertEquals(ScriptletUpdateResult.Success, updater.update(settings))
        verify(downloader, never()).download(rulesEntry.url)
        verify(downloader, never()).download(unknownJsEntry.url)
        verify(repository).storeScriptlets(
            eq("2026.3.9"),
            check { stored ->
                assertEquals(setOf(isolatedPath, mainPath), stored.keys)
            },
        )
    }

    @Test
    fun whenOneDownloadFailsThenUpdateShortCircuitsAndCancelsInFlightDownloads() = runTest {
        whenever(repository.getStoredVersion()).thenReturn("0.0.0")
        val isolatedDownloadStarted = CompletableDeferred<Unit>()
        val shortCircuitingDownloader = object : ScriptletDownloader {
            override suspend fun download(url: String): kotlin.Result<ByteArray> = when (url) {
                isolatedEntry.url -> {
                    isolatedDownloadStarted.complete(Unit)
                    awaitCancellation()
                }
                mainEntry.url -> kotlin.Result.failure(IOException("boom"))
                else -> error("unexpected url: $url")
            }
        }
        val shortCircuitingUpdater = RealScriptletUpdater(repository, shortCircuitingDownloader, validator, pixel)

        assertEquals(ScriptletUpdateResult.Retry, shortCircuitingUpdater.update(validSettings))
        assertTrue("isolated download should have started in parallel", isolatedDownloadStarted.isCompleted)
        verify(validator, never()).validate(any(), any())
        verify(repository, never()).storeScriptlets(any(), any())
    }

    @Test
    fun whenExtensionManifestReferencesScriptletsThenTheyAreDownloadedAndStoredWithIt() = runTest {
        val settings = extensionManifestSettings()
        whenever(repository.getStoredVersion()).thenReturn("0.0.0")
        givenValidDownloads(
            settings,
            extensionManifest = extensionManifestJson(
                """{"group": "allUsers", "js": ["scriptlets/main/site-fix.js", "scriptlets/isolated/site-fix.js"], "matches": ["<all_urls>"]}""",
            ),
        )

        assertEquals(ScriptletUpdateResult.Success, updater.update(settings))
        verify(repository).storeScriptlets(
            eq("2026.3.9"),
            check { stored ->
                assertEquals(
                    setOf(EXTENSION_MANIFEST_NAME, isolatedPath, mainPath, "scriptlets/main/site-fix.js", "scriptlets/isolated/site-fix.js"),
                    stored.keys,
                )
            },
        )
    }

    @Test
    fun whenScriptletIsNotReferencedByExtensionManifestThenItIsNotDownloaded() = runTest {
        val settings = extensionManifestSettings()
        whenever(repository.getStoredVersion()).thenReturn("0.0.0")
        givenValidDownloads(
            settings,
            extensionManifest = extensionManifestJson(
                """{"group": "allUsers", "js": ["scriptlets/main/site-fix.js"], "matches": ["<all_urls>"]}""",
                """{"group": "someoneElse", "js": ["scriptlets/main/unknown-group.js"], "matches": ["<all_urls>"]}""",
            ),
        )

        assertEquals(ScriptletUpdateResult.Success, updater.update(settings))
        verify(downloader, never()).download(urlFor("scriptlets/main/unreferenced.js"))
        verify(downloader, never()).download(urlFor("scriptlets/main/unknown-group.js"))
        verify(repository).storeScriptlets(
            eq("2026.3.9"),
            check { stored -> assertEquals(setOf(EXTENSION_MANIFEST_NAME, isolatedPath, mainPath, "scriptlets/main/site-fix.js"), stored.keys) },
        )
    }

    @Test
    fun whenExtensionManifestIsMissingThenReferencedNamesAreNotDownloaded() = runTest {
        val settings = extensionManifestSettings().let { it.copy(scriptlets = it.scriptlets - EXTENSION_MANIFEST_NAME) }
        whenever(repository.getStoredVersion()).thenReturn("0.0.0")
        givenValidDownloads(settings, extensionManifest = "")

        assertEquals(ScriptletUpdateResult.Success, updater.update(settings))
        verify(downloader, never()).download(urlFor("scriptlets/main/site-fix.js"))
        verify(repository).storeScriptlets(eq("2026.3.9"), check { stored -> assertEquals(setOf(isolatedPath, mainPath), stored.keys) })
    }

    @Test
    fun whenExtensionManifestIsEmptyThenItIsNotStoredAndNothingElseIsDownloaded() = runTest {
        val settings = extensionManifestSettings()
        whenever(repository.getStoredVersion()).thenReturn("0.0.0")
        givenValidDownloads(settings, extensionManifest = "")

        assertEquals(ScriptletUpdateResult.Success, updater.update(settings))
        verify(downloader, never()).download(urlFor("scriptlets/main/site-fix.js"))
        verify(repository).storeScriptlets(eq("2026.3.9"), check { stored -> assertEquals(setOf(isolatedPath, mainPath), stored.keys) })
    }

    @Test
    fun whenExtensionManifestCannotBeParsedThenItIsNotStored() = runTest {
        val settings = extensionManifestSettings()
        whenever(repository.getStoredVersion()).thenReturn("0.0.0")
        givenValidDownloads(settings, extensionManifest = "not json")

        assertEquals(ScriptletUpdateResult.Success, updater.update(settings))
        verify(repository).storeScriptlets(eq("2026.3.9"), check { stored -> assertEquals(setOf(isolatedPath, mainPath), stored.keys) })
    }

    @Test
    fun whenReferencedScriptletIsEmptyThenItIsNotStored() = runTest {
        val settings = extensionManifestSettings()
        whenever(repository.getStoredVersion()).thenReturn("0.0.0")
        givenValidDownloads(
            settings,
            extensionManifest = extensionManifestJson(
                """{"group": "allUsers", "js": ["scriptlets/main/site-fix.js"], "matches": ["<all_urls>"]}""",
            ),
            overrides = mapOf("scriptlets/main/site-fix.js" to ByteArray(0)),
        )

        assertEquals(ScriptletUpdateResult.Success, updater.update(settings))
        verify(repository).storeScriptlets(
            eq("2026.3.9"),
            check { stored -> assertEquals(setOf(EXTENSION_MANIFEST_NAME, isolatedPath, mainPath), stored.keys) },
        )
    }

    @Test
    fun whenExtensionManifestFailsValidationThenNothingIsDownloadedOrStored() = runTest {
        val settings = extensionManifestSettings()
        whenever(repository.getStoredVersion()).thenReturn("0.0.0")
        givenValidDownloads(
            settings,
            extensionManifest = extensionManifestJson(
                """{"group": "allUsers", "js": ["scriptlets/main/site-fix.js"], "matches": ["<all_urls>"]}""",
            ),
        )
        whenever(validator.validate(any(), eq("sig-$EXTENSION_MANIFEST_NAME")))
            .thenReturn(ScriptletValidationResult.Invalid.SignatureVerificationFailed)

        assertEquals(ScriptletUpdateResult.Retry, updater.update(settings))
        verify(downloader, never()).download(urlFor("scriptlets/main/site-fix.js"))
        verify(repository, never()).storeScriptlets(any(), any())
    }

    @Test
    fun whenReferencedScriptletFailsToDownloadThenNothingIsStored() = runTest {
        val settings = extensionManifestSettings()
        whenever(repository.getStoredVersion()).thenReturn("0.0.0")
        givenValidDownloads(
            settings,
            extensionManifest = extensionManifestJson(
                """{"group": "allUsers", "js": ["scriptlets/main/site-fix.js"], "matches": ["<all_urls>"]}""",
            ),
        )
        whenever(downloader.download(urlFor("scriptlets/main/site-fix.js"))).thenReturn(kotlin.Result.failure(IOException("boom")))

        assertEquals(ScriptletUpdateResult.Retry, updater.update(settings))
        verify(repository, never()).storeScriptlets(any(), any())
        verify(pixel).enqueueFire(AD_BLOCKING_SCRIPTLETS_FETCH_ERROR_COUNT)
    }

    private fun urlFor(name: String) = "https://cdn.example/$name"

    private fun extensionManifestJson(vararg entries: String) = """{"content_scripts": [${entries.joinToString()}]}"""

    private fun extensionManifestSettings(): AdBlockingExtensionSettings {
        val names = listOf(
            EXTENSION_MANIFEST_NAME,
            isolatedPath,
            mainPath,
            "scriptlets/main/site-fix.js",
            "scriptlets/isolated/site-fix.js",
            "scriptlets/main/unreferenced.js",
            "scriptlets/main/unknown-group.js",
        )
        return validSettings.copy(scriptlets = names.associateWith { ScriptletEntry(url = urlFor(it), signature = "sig-$it") })
    }

    private suspend fun givenValidDownloads(
        settings: AdBlockingExtensionSettings,
        extensionManifest: String,
        overrides: Map<String, ByteArray> = emptyMap(),
    ) {
        settings.scriptlets.forEach { (name, entry) ->
            val bytes = overrides[name] ?: if (name == EXTENSION_MANIFEST_NAME) extensionManifest.toByteArray() else "content of $name".toByteArray()
            whenever(downloader.download(entry.url)).thenReturn(kotlin.Result.success(bytes))
            whenever(validator.validate(bytes, entry.signature)).thenReturn(ScriptletValidationResult.Valid)
        }
    }
}
