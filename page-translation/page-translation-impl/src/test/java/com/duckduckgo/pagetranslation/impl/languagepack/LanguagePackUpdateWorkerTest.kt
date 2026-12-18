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

package com.duckduckgo.pagetranslation.impl.languagepack

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkInfo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.ListenableWorker.Result
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle.State
import com.duckduckgo.pagetranslation.impl.PageTranslationFeature
import com.duckduckgo.pagetranslation.impl.engine.CacheScope
import com.duckduckgo.pagetranslation.impl.engine.TranslationEngine
import com.duckduckgo.pagetranslation.impl.engine.TranslationUnit
import com.duckduckgo.pagetranslation.impl.language.LanguagePair
import com.duckduckgo.pagetranslation.impl.languagepack.LanguagePackDownloadWorker.Companion.PAIR_KEY
import com.duckduckgo.pagetranslation.impl.manifest.ModelsManifest
import com.duckduckgo.pagetranslation.impl.manifest.ModelsManifest.TranslationModel
import com.duckduckgo.pagetranslation.impl.manifest.ModelsManifestStore
import com.duckduckgo.pagetranslation.impl.pixels.PageTranslationPixels
import com.duckduckgo.pagetranslation.impl.pixels.verifyCountAndDaily
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.mock
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowNetworkInfo
import java.io.File

@RunWith(AndroidJUnit4::class)
class LanguagePackUpdateWorkerTest {
    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val feature = FakeFeatureToggleFactory.create(PageTranslationFeature::class.java)
    private val store: ModelsManifestStore = mock()
    private val pixel: Pixel = mock()
    private val fetcher: LanguagePackFetcher = mock()
    private val installer: LanguagePackInstaller = mock()
    private val directories = RealLanguagePackDirectories(context)
    private val packDirectory get() = directories.getPackDirectory(PAIR)

    private val engine = object : TranslationEngine {
        override suspend fun detectLanguage(text: String, isVisible: () -> Boolean) = error("unused")
        override suspend fun translate(pair: LanguagePair, units: List<TranslationUnit>, cacheScope: CacheScope, isVisible: () -> Boolean) =
            error("unused")
        override suspend fun replacePack(pair: LanguagePair, replace: () -> Boolean) = replace()
    }

    @Before
    fun setUp() = runTest {
        feature.self().setRawStoredState(State(enable = true))
        feature.translation().setRawStoredState(State(enable = true))
        useNetwork(ConnectivityManager.TYPE_WIFI)
        whenever(store.readManifest()).thenReturn(MANIFEST)
        whenever(installer.getInstalledVersion(any())).doSuspendableAnswer {
            (it.getArgument<File>(0).resolve(VERSION_FILE).takeIf(File::exists))?.readText()
        }
        whenever(fetcher.fetch(any(), any(), any(), any())).doSuspendableAnswer {
            it.getArgument<File>(2).apply { mkdirs() }.resolve(VERSION_FILE).writeText(NEW_MODEL.version)
            PackTransferResult.Success
        }
        whenever(installer.install(any(), any(), any(), any())).doSuspendableAnswer {
            if (it.getArgument<suspend () -> Boolean>(
                    3,
                ).invoke()
            ) {
                PackTransferResult.Success
            } else {
                PackTransferResult.Failed(PackTransferResult.Reason.Other)
            }
        }
        packDirectory.apply { mkdirs() }.resolve(VERSION_FILE).writeText("2.0")
    }

    @After
    fun tearDown() {
        context.filesDir.resolve("page-translation").deleteRecursively()
    }

    @Test
    fun replaceTheInstalledPackWithTheListedVersion() = runTest {
        assertEquals(Result.success(), createWorker().doWork())

        assertEquals(NEW_MODEL.version, packDirectory.resolve(VERSION_FILE).readText())
        assertFalse(directories.getStagingDirectory(PAIR).exists())
        assertFalse(directories.getReplacedDirectory(PAIR).exists())
    }

    @Test
    fun restoreThePackAnInterruptedSwapLeftReplacedAndUpdateIt() = runTest {
        packDirectory.renameTo(directories.getReplacedDirectory(PAIR))

        assertEquals(Result.success(), createWorker().doWork())

        assertEquals(NEW_MODEL.version, packDirectory.resolve(VERSION_FILE).readText())
        assertFalse(directories.getReplacedDirectory(PAIR).exists())
    }

    @Test
    fun restoreThePackAnInterruptedSwapLeftReplacedWhilePageTranslationIsOff() = runTest {
        packDirectory.renameTo(directories.getReplacedDirectory(PAIR))
        feature.self().setRawStoredState(State(enable = false))

        assertEquals(Result.success(), createWorker().doWork())

        assertEquals("2.0", packDirectory.resolve(VERSION_FILE).readText())
        assertFalse(directories.getReplacedDirectory(PAIR).exists())
    }

    @Test
    fun removeTheReplacedPackAnInterruptedSwapLeftAfterTheNewPackMovedIntoPlace() = runTest {
        packDirectory.resolve(VERSION_FILE).writeText(NEW_MODEL.version)
        directories.getReplacedDirectory(PAIR).apply { mkdirs() }.resolve(VERSION_FILE).writeText("2.0")

        assertEquals(Result.success(), createWorker().doWork())

        assertEquals(NEW_MODEL.version, packDirectory.resolve(VERSION_FILE).readText())
        assertFalse(directories.getReplacedDirectory(PAIR).exists())
        verifyNoInteractions(fetcher)
    }

    @Test
    fun keepTheInstalledPackWhenTheNewPackCannotBeMovedIntoPlace() = runTest {
        // no staging directory to rename into place
        whenever(fetcher.fetch(any(), any(), any(), any())).thenReturn(PackTransferResult.Success)

        assertEquals(Result.retry(), createWorker().doWork())

        assertEquals("2.0", packDirectory.resolve(VERSION_FILE).readText())
        assertFalse(directories.getReplacedDirectory(PAIR).exists())
    }

    @Test
    fun skipTheUpdateOnAMeteredNetwork() = runTest {
        useNetwork(ConnectivityManager.TYPE_MOBILE)

        assertEquals(Result.success(), createWorker().doWork())

        assertEquals("2.0", packDirectory.resolve(VERSION_FILE).readText())
        verifyNoInteractions(fetcher)
    }

    @Test
    fun replaceTheInstalledPackWithARolledBackVersion() = runTest {
        packDirectory.resolve(VERSION_FILE).writeText("5.0")

        createWorker().doWork()

        assertEquals(NEW_MODEL.version, packDirectory.resolve(VERSION_FILE).readText())
    }

    @Test
    fun doNothingWhenTheInstalledPackIsTheListedVersion() = runTest {
        packDirectory.resolve(VERSION_FILE).writeText(NEW_MODEL.version)

        assertEquals(Result.success(), createWorker().doWork())

        verifyNoInteractions(fetcher)
    }

    @Test
    fun keepAPackDeletedAfterTheUpdateWasQueuedUninstalled() = runTest {
        packDirectory.renameTo(directories.getOldDirectory(PAIR))

        assertEquals(Result.success(), createWorker().doWork())

        assertFalse(packDirectory.exists())
        assertEquals("2.0", directories.getOldDirectory(PAIR).resolve(VERSION_FILE).readText())
        verifyNoInteractions(fetcher)
    }

    @Test
    fun doNothingWhenTheManifestNoLongerListsThePair() = runTest {
        whenever(store.readManifest()).thenReturn(MANIFEST.copy(models = emptyMap()))

        assertEquals(Result.success(), createWorker().doWork())

        verifyNoInteractions(fetcher)
    }

    @Test
    fun doNothingWhenTranslationIsOff() = runTest {
        feature.translation().setRawStoredState(State(enable = false))

        assertEquals(Result.success(), createWorker().doWork())

        verifyNoInteractions(fetcher)
    }

    @Test
    fun doNothingWhenPageTranslationIsOff() = runTest {
        feature.self().setRawStoredState(State(enable = false))

        assertEquals(Result.success(), createWorker().doWork())

        verifyNoInteractions(fetcher)
    }

    @Test
    fun keepTheInstalledPackAndRetryWhenTheDownloadFails() = runTest {
        whenever(fetcher.fetch(any(), any(), any(), any())).thenReturn(PackTransferResult.Failed(PackTransferResult.Reason.Other))

        assertEquals(Result.retry(), createWorker().doWork())

        assertEquals("2.0", packDirectory.resolve(VERSION_FILE).readText())
    }

    @Test
    fun keepTheInstalledPackAndRetryWhenTheInstallFails() = runTest {
        whenever(installer.install(any(), any(), any(), any())).thenReturn(PackTransferResult.Failed(PackTransferResult.Reason.Other))

        assertEquals(Result.retry(), createWorker().doWork())

        assertEquals("2.0", packDirectory.resolve(VERSION_FILE).readText())
    }

    @Test
    fun keepTheInstalledPackAndRetryWhenTheUpdateThrows() = runTest {
        whenever(fetcher.fetch(any(), any(), any(), any())).thenThrow(IllegalStateException())

        assertEquals(Result.retry(), createWorker().doWork())

        assertEquals("2.0", packDirectory.resolve(VERSION_FILE).readText())
    }

    @Test
    fun giveUpWithoutFailingTheChainAfterTheLastAttempt() = runTest {
        val exception = IllegalStateException("private", IllegalArgumentException("private"))
        whenever(fetcher.fetch(any(), any(), any(), any())).thenReturn(PackTransferResult.Failed(PackTransferResult.Reason.Hash, exception))

        assertEquals(Result.retry(), createWorker(runAttemptCount = 1).doWork())
        verifyNoInteractions(pixel)

        assertEquals(Result.success(), createWorker(runAttemptCount = 2).doWork())
        assertEquals("2.0", packDirectory.resolve(VERSION_FILE).readText())
        pixel.verifyCountAndDaily(
            "model_update_failed",
            mapOf("pair" to PAIR.key, "reason" to "hash", "error" to "IllegalStateException", "cause" to "IllegalArgumentException"),
        )
    }

    private fun useNetwork(type: Int) {
        shadowOf(context.getSystemService(ConnectivityManager::class.java)).setActiveNetworkInfo(
            ShadowNetworkInfo.newInstance(NetworkInfo.DetailedState.CONNECTED, type, 0, true, NetworkInfo.State.CONNECTED),
        )
    }

    private fun createWorker(runAttemptCount: Int = 0) = TestListenableWorkerBuilder<LanguagePackUpdateWorker>(context)
        .setInputData(workDataOf(PAIR_KEY to PAIR.key))
        .setRunAttemptCount(runAttemptCount)
        .build()
        .also {
            it.feature = feature
            it.store = store
            it.fetcher = lazyOf(fetcher)
            it.installer = lazyOf(installer)
            it.engine = lazyOf(engine)
            it.directories = directories
            it.pixels = PageTranslationPixels(pixel)
            it.dispatchers = coroutineRule.testDispatcherProvider
        }

    private companion object {
        val PAIR = LanguagePair("fr", "en")
        const val VERSION_FILE = "version"

        val NEW_MODEL = TranslationModel(
            sourceLanguage = "fr",
            targetLanguage = "en",
            version = "3.0",
            architecture = "base-memory",
            totalBytes = 11,
            files = emptyMap(),
        )

        val MANIFEST = ModelsManifest(schemaVersion = 1, baseUrl = "https://models.test/", models = mapOf(PAIR.key to NEW_MODEL))
    }
}
