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

package com.duckduckgo.pagetranslation.impl.engine

import android.content.ComponentCallbacks2
import android.content.Context
import androidx.lifecycle.LifecycleOwner
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.pagetranslation.impl.language.LanguagePair
import com.duckduckgo.pagetranslation.impl.languagepack.LanguagePackDirectories
import com.duckduckgo.pagetranslation.impl.languagepack.LanguagePackScheduler
import com.duckduckgo.pagetranslation.impl.offer.Detection
import com.duckduckgo.pagetranslation.impl.pixels.PageTranslationPixelNames
import com.duckduckgo.pagetranslation.impl.pixels.PageTranslationPixels
import com.duckduckgo.pagetranslation.impl.pixels.verifyCountAndDaily
import com.duckduckgo.pagetranslation.impl.translatekit.TranslateKitLibrary
import com.duckduckgo.pagetranslation.impl.translatekit.Translator
import com.duckduckgo.translatekit.LanguageResult
import com.duckduckgo.translatekit.ModelSpec
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import java.io.File
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class RealTranslationEngineTest {
    @get:Rule
    val coroutineRule = CoroutineTestRule(StandardTestDispatcher())

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val library = FakeTranslateKitLibrary()
    private val scheduler: LanguagePackScheduler = mock()
    private val context: Context = mock()
    private val lifecycleOwner: LifecycleOwner = mock()
    private val directories = object : LanguagePackDirectories {
        override fun getStagingDirectory(pair: LanguagePair) = error("unused")
        override fun getPackDirectory(pair: LanguagePair): File = temporaryFolder.root.resolve(pair.key)
        override fun getOldDirectory(pair: LanguagePair) = error("unused")
        override fun getReplacedDirectory(pair: LanguagePair) = error("unused")
        override fun getInstalledPairs() = error("unused")
        override fun getPairsWithOldDirectory() = error("unused")
        override fun getPairsWithReplacedDirectory() = error("unused")
    }

    private val pixel: Pixel = mock()
    private val cache = RealTranslationCache()
    private val engine = RealTranslationEngine(
        context,
        library,
        directories,
        scheduler,
        coroutineRule.testScope,
        PageTranslationPixels(pixel),
        cache,
        coroutineRule.testDispatcherProvider,
    )

    @Test
    fun detectTheLanguageOfTheText() = runEngineTest {
        library.detection = LanguageResult(language = "es", isReliable = true, topLanguages = emptyList())

        assertEquals(Detection.Reliable("es"), call { engine.detectLanguage("hola", visible) })
        assertEquals(listOf("hola"), library.detectedTexts)
    }

    @Test
    fun detectNothingWhenNoLanguageIsFound() = runEngineTest {
        library.detection = LanguageResult(language = null, isReliable = false, topLanguages = emptyList())

        assertEquals(Detection.Unreliable, call { engine.detectLanguage("1234", visible) })
    }

    @Test
    fun detectNothingWhenTranslateKitFails() = runEngineTest {
        library.detectionException = IllegalStateException("translate-kit detectLanguage failed")

        assertNull(call { engine.detectLanguage("hola", visible) })
        pixel.verifyCountAndDaily("language_detection_failed", mapOf("error" to "IllegalStateException"))
    }

    @Test
    fun detectNothingWhenTranslateKitIsNotLoaded() = runEngineTest {
        library.isLibraryAvailable = false

        assertNull(call { engine.detectLanguage("hola", visible) })
        assertEquals(emptyList<String>(), library.detectedTexts)
    }

    @Test
    fun loadTheInstalledPackWithOneWorkerAndTranslateWithIt() = runEngineTest {
        install(ES_EN, sharedVocab = true)

        val result = call { engine.translate(ES_EN, listOf(plain("hola"), plain("adiós")), scope(), visible) }

        assertEquals(BatchTranslation.Translated(listOf("hola [es-en]", "adiós [es-en]"), EngineTemperature.Cold), result)
        val spec = library.loadedSpecs.single()
        val packDirectory = directories.getPackDirectory(ES_EN)
        assertEquals("es", spec.sourceLang)
        assertEquals("en", spec.targetLang)
        assertEquals(packDirectory.resolve("model.bin").path, spec.modelPath)
        assertEquals(listOf(packDirectory.resolve("vocab.spm").path), spec.vocabPaths)
        assertEquals(packDirectory.resolve("lexicalShortlist.bin").path, spec.shortlistPath)
        assertEquals(1, spec.numWorkers)
    }

    @Test
    fun loadTheModelInTheFormatItWasInstalledIn() = runEngineTest {
        install(ES_EN)
        directories.getPackDirectory(ES_EN).run { resolve("model.bin").renameTo(resolve("model.npz")) }

        call { engine.translate(ES_EN, listOf(plain("hola")), scope(), visible) }

        assertEquals(directories.getPackDirectory(ES_EN).resolve("model.npz").path, library.loadedSpecs.single().modelPath)
    }

    @Test
    fun loadSeparateSourceAndTargetVocabularies() = runEngineTest {
        install(ES_EN, sharedVocab = false)

        call { engine.translate(ES_EN, listOf(plain("hola")), scope(), visible) }

        val packDirectory = directories.getPackDirectory(ES_EN)
        assertEquals(
            listOf(packDirectory.resolve("srcVocab.spm").path, packDirectory.resolve("trgVocab.spm").path),
            library.loadedSpecs.single().vocabPaths,
        )
    }

    @Test
    fun keepTheLoadedModelForTheSamePair() = runEngineTest {
        install(ES_EN)

        val first = call { engine.translate(ES_EN, listOf(plain("hola")), scope(), visible) }
        val again = call { engine.translate(ES_EN, listOf(plain("hola")), scope(), visible) }

        assertEquals(BatchTranslation.Translated(listOf("hola [es-en]"), EngineTemperature.Cold), first)
        assertEquals(BatchTranslation.Translated(listOf("hola [es-en]"), EngineTemperature.Warm), again)
        verify(pixel).enqueueFire(PageTranslationPixelNames.MODEL_LOADED, mapOf("pair" to ES_EN.key, "duration_ms" to "0-250"))

        assertEquals(1, library.loadedSpecs.size)
        assertEquals(listOf(false), library.translators.map { it.isClosed })
    }

    @Test
    fun swapTheModelForAnotherPair() = runEngineTest {
        install(ES_EN)
        install(DE_EN)

        call { engine.translate(ES_EN, listOf(plain("hola")), scope(), visible) }
        val result = call { engine.translate(DE_EN, listOf(plain("hallo")), scope(), visible) }

        assertEquals(BatchTranslation.Translated(listOf("hallo [de-en]"), EngineTemperature.Cold), result)
        assertEquals(listOf(true, false), library.translators.map { it.isClosed })
    }

    @Test
    fun stopTranslatingWithAPackDeletedWhileItsModelIsLoaded() = runEngineTest {
        install(ES_EN)
        call { engine.translate(ES_EN, listOf(plain("hola")), scope(), visible) }
        directories.getPackDirectory(ES_EN).deleteRecursively()

        assertEquals(BatchTranslation.Failed, call { engine.translate(ES_EN, listOf(plain("adiós")), scope(), visible) })
        assertEquals(listOf(true), library.translators.map { it.isClosed })
    }

    @Test
    fun stopTranslatingWithALoadedModelOncePageTranslationIsOff() = runEngineTest {
        install(ES_EN)
        call { engine.translate(ES_EN, listOf(plain("hola")), scope(), visible) }
        library.isLibraryAvailable = false

        assertEquals(BatchTranslation.Failed, call { engine.translate(ES_EN, listOf(plain("adiós")), scope(), visible) })
        assertEquals(listOf(true), library.translators.map { it.isClosed })
    }

    @Test
    fun failWithoutAnInstalledPack() = runEngineTest {
        assertEquals(BatchTranslation.Failed, call { engine.translate(ES_EN, listOf(plain("hola")), scope(), visible) })
        assertEquals(emptyList<ModelSpec>(), library.loadedSpecs)
        verify(scheduler, never()).removeIfCorrupted(any())
    }

    @Test
    fun failWhenTranslateKitIsNotLoaded() = runEngineTest {
        install(ES_EN)
        library.isLibraryAvailable = false

        assertEquals(BatchTranslation.Failed, call { engine.translate(ES_EN, listOf(plain("hola")), scope(), visible) })
    }

    @Test
    fun failAndCheckThePackWhenItFailsToLoad() = runEngineTest {
        install(ES_EN)
        library.isLoadFailing = true

        assertEquals(BatchTranslation.Failed, call { engine.translate(ES_EN, listOf(plain("hola")), scope(), visible) })
        verify(scheduler).removeIfCorrupted(ES_EN)
    }

    @Test
    fun failWithoutCheckingThePackWhenLoadingItThrowsUnexpectedly() = runEngineTest {
        install(ES_EN)
        library.loadException = IllegalStateException("native loader crashed")

        assertEquals(BatchTranslation.Failed, call { engine.translate(ES_EN, listOf(plain("hola")), scope(), visible) })
        verify(scheduler, never()).removeIfCorrupted(ES_EN)
    }

    @Test
    fun loadAPackThatFailedToLoadOnlyOnce() = runEngineTest {
        install(ES_EN)
        library.isLoadFailing = true

        repeat(2) { assertEquals(BatchTranslation.Failed, call { engine.translate(ES_EN, listOf(plain("hola")), scope(), visible) }) }

        assertEquals(1, library.loadedSpecs.size)
        verify(scheduler, times(1)).removeIfCorrupted(ES_EN)
    }

    @Test
    fun loadAPackAgainOnceItWasReplaced() = runEngineTest {
        install(ES_EN)
        library.isLoadFailing = true
        call { engine.translate(ES_EN, listOf(plain("hola")), scope(), visible) }

        library.isLoadFailing = false
        val packDirectory = directories.getPackDirectory(ES_EN)
        packDirectory.setLastModified(packDirectory.lastModified() + 1000)

        assertEquals(
            BatchTranslation.Translated(listOf("hola [es-en]"), EngineTemperature.Cold),
            call {
                engine.translate(ES_EN, listOf(plain("hola")), scope(), visible)
            },
        )
    }

    @Test
    fun translateHtmlUnitsAsJsonTreesAndKeepTheUnitsOrder() = runEngineTest {
        install(ES_EN)

        val result = call { engine.translate(ES_EN, listOf(html("<b>uno</b>"), plain("dos"), html("<i>tres</i>")), scope(), visible) }

        assertEquals(BatchTranslation.Translated(listOf("tree(<b>uno</b>)", "dos [es-en]", "tree(<i>tres</i>)"), EngineTemperature.Cold), result)
    }

    @Test
    fun skipAUnitWhoseTranslatedHtmlIsMalformed() = runEngineTest {
        install(ES_EN)

        val result = call { engine.translate(ES_EN, listOf(html(MALFORMED_OUTPUT), html("<b>uno</b>")), scope(), visible) }

        assertEquals(BatchTranslation.Translated(listOf(null, "tree(<b>uno</b>)"), EngineTemperature.Cold), result)
    }

    @Test
    fun translateTheOtherUnitsWhenOneFailsTheBatch() = runEngineTest {
        install(ES_EN)

        val result = call { engine.translate(ES_EN, listOf(html("<b>uno</b>"), html(FAILING_INPUT), html("<i>dos</i>")), scope(), visible) }

        assertEquals(BatchTranslation.Translated(listOf("tree(<b>uno</b>)", null, "tree(<i>dos</i>)"), EngineTemperature.Cold), result)
    }

    @Test
    fun translateARepeatedTextOnlyOnce() = runEngineTest {
        install(ES_EN)
        call { engine.translate(ES_EN, listOf(plain("hola"), html("<b>hola</b>")), scope(), visible) }

        val result = call { engine.translate(ES_EN, listOf(plain("adiós"), plain("hola"), html("<b>hola</b>")), scope(), visible) }

        assertEquals(listOf("adiós [es-en]", "hola [es-en]", "tree(<b>hola</b>)"), (result as BatchTranslation.Translated).translations)
        assertEquals(listOf("hola", "<b>hola</b>", "adiós"), library.translatedInputs)
    }

    @Test
    fun translateIdenticalUnitsOfABatchOnce() = runEngineTest {
        install(ES_EN)

        val result = call { engine.translate(ES_EN, listOf(plain("hola"), plain("hola")), scope(), visible) }

        assertEquals(listOf("hola [es-en]", "hola [es-en]"), (result as BatchTranslation.Translated).translations)
        assertEquals(listOf("hola"), library.translatedInputs)
    }

    @Test
    fun translateAUnitThatFailedAgainNextTime() = runEngineTest {
        install(ES_EN)
        call { engine.translate(ES_EN, listOf(html(MALFORMED_OUTPUT)), scope(), visible) }

        call { engine.translate(ES_EN, listOf(html(MALFORMED_OUTPUT)), scope(), visible) }

        assertEquals(listOf(MALFORMED_OUTPUT, MALFORMED_OUTPUT), library.translatedInputs)
    }

    @Test
    fun translateAgainWithAReplacedPack() = runEngineTest {
        install(ES_EN)
        install(DE_EN)
        call { engine.translate(ES_EN, listOf(plain("hola")), scope(), visible) }
        call { engine.translate(DE_EN, listOf(plain("hallo")), scope(), visible) }
        call { engine.replacePack(ES_EN) { true } }

        call { engine.translate(ES_EN, listOf(plain("hola")), scope(), visible) }

        assertEquals(listOf("hola", "hallo", "hola"), library.translatedInputs)
    }

    @Test
    fun keepTheCachedTranslationsWhenAPackFailsToBeReplaced() = runEngineTest {
        install(ES_EN)
        install(DE_EN)
        call { engine.translate(ES_EN, listOf(plain("hola")), scope(), visible) }
        call { engine.translate(DE_EN, listOf(plain("hallo")), scope(), visible) }
        call { engine.replacePack(ES_EN) { false } }

        call { engine.translate(ES_EN, listOf(plain("hola")), scope(), visible) }

        assertEquals(listOf("hola", "hallo"), library.translatedInputs)
    }

    @Test
    fun translateAgainWithAPackDeletedAndDownloadedAgain() = runEngineTest {
        install(ES_EN)
        call { engine.translate(ES_EN, listOf(plain("hola")), scope(), visible) }
        directories.getPackDirectory(ES_EN).deleteRecursively()
        call { engine.translate(ES_EN, listOf(plain("hola")), scope(), visible) }
        install(ES_EN)
        directories.getPackDirectory(ES_EN).setLastModified(0)

        call { engine.translate(ES_EN, listOf(plain("hola")), scope(), visible) }

        assertEquals(listOf("hola", "hola"), library.translatedInputs)
    }

    @Test
    fun translateAgainWithAPackDownloadedAgainWhileItsTranslatorIsLoaded() = runEngineTest {
        install(ES_EN)
        call { engine.translate(ES_EN, listOf(plain("hola")), scope(), visible) }
        directories.getPackDirectory(ES_EN).deleteRecursively()
        install(ES_EN)
        directories.getPackDirectory(ES_EN).setLastModified(0)

        call { engine.translate(ES_EN, listOf(plain("hola")), scope(), visible) }

        assertEquals(listOf("hola", "hola"), library.translatedInputs)
    }

    @Test
    fun runTheVisibleTabsCallsFirst() = runEngineTest {
        install(ES_EN)

        val hiddenTabCall = async { engine.translate(ES_EN, listOf(plain("hidden")), scope(), hidden) }
        val visibleTabCall = async { engine.translate(ES_EN, listOf(plain("visible")), scope(), visible) }
        runCurrent()

        assertEquals(listOf("visible", "hidden"), library.translatedInputs)
        assertTrue(hiddenTabCall.isCompleted && visibleTabCall.isCompleted)
    }

    @Test
    fun unloadTheModelWhenIdle() = runEngineTest {
        install(ES_EN)
        call { engine.translate(ES_EN, listOf(plain("hola")), scope(), visible) }

        advanceTimeBy(59.seconds)
        runCurrent()
        assertEquals(listOf(false), library.translators.map { it.isClosed })

        advanceTimeBy(1.minutes)
        runCurrent()
        assertEquals(listOf(true), library.translators.map { it.isClosed })
    }

    @Test
    fun keepTheModelLoadedWhileCallsKeepComing() = runEngineTest {
        install(ES_EN)

        repeat(3) {
            call { engine.translate(ES_EN, listOf(plain("hola")), scope(), visible) }
            advanceTimeBy(50.seconds)
            runCurrent()
        }

        assertEquals(listOf(false), library.translators.map { it.isClosed })
    }

    @Test
    fun unloadTheModelInTheBackground() = runEngineTest {
        install(ES_EN)
        call { engine.translate(ES_EN, listOf(plain("hola")), scope(), visible) }

        engine.onStop(lifecycleOwner)
        runCurrent()

        assertEquals(listOf(true), library.translators.map { it.isClosed })
    }

    @Test
    fun unloadTheModelWhenTheSystemTrimsMemory() = runEngineTest {
        install(ES_EN)
        call { engine.translate(ES_EN, listOf(plain("hola")), scope(), visible) }
        val callbacks = argumentCaptor<ComponentCallbacks2>().also { verify(context).registerComponentCallbacks(it.capture()) }.firstValue

        callbacks.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
        runCurrent()

        assertEquals(listOf(true), library.translators.map { it.isClosed })
        verify(context).unregisterComponentCallbacks(callbacks)
    }

    @Test
    fun whenNoModelIsLoadedThenTheEngineDoesNotListenForMemoryPressure() = runEngineTest {
        install(ES_EN)
        call { engine.detectLanguage("hola", visible) }

        verify(context, never()).registerComponentCallbacks(any())
    }

    @Test
    fun reloadTheModelAfterItWasUnloaded() = runEngineTest {
        install(ES_EN)
        call { engine.translate(ES_EN, listOf(plain("hola")), scope(), visible) }
        engine.onStop(lifecycleOwner)
        runCurrent()

        val result = call { engine.translate(ES_EN, listOf(plain("adiós")), scope(), visible) }

        assertEquals(BatchTranslation.Translated(listOf("adiós [es-en]"), EngineTemperature.Cold), result)
        assertEquals(listOf(true, false), library.translators.map { it.isClosed })
    }

    @Test
    fun replaceAPackWhoseModelIsNotLoadedAtOnce() = runEngineTest {
        install(ES_EN)
        install(DE_EN)
        call { engine.translate(DE_EN, listOf(plain("hallo")), scope(), visible) }

        assertTrue(call { engine.replacePack(ES_EN) { true } })
    }

    @Test
    fun replaceAPackOnlyOnceItsModelIsUnloaded() = runEngineTest {
        install(ES_EN)
        call { engine.translate(ES_EN, listOf(plain("hola")), scope(), visible) }

        val replacement = async { engine.replacePack(ES_EN) { library.translators.all { it.isClosed } } }
        advanceTimeBy(59.seconds)
        runCurrent()
        assertFalse(replacement.isCompleted)

        advanceTimeBy(1.minutes)
        runCurrent()
        assertTrue(replacement.await())
    }

    private fun runEngineTest(block: suspend TestScope.() -> Unit) = coroutineRule.testScope.runTest { block() }

    private suspend fun <T> TestScope.call(block: suspend () -> T): T {
        val result = async { block() }
        runCurrent()
        return result.await()
    }

    private fun install(pair: LanguagePair, sharedVocab: Boolean = true) {
        val files = if (sharedVocab) {
            listOf(
                "model.bin",
                "vocab.spm",
                "lexicalShortlist.bin",
            )
        } else {
            listOf("model.bin", "srcVocab.spm", "trgVocab.spm", "lexicalShortlist.bin")
        }
        val directory = directories.getPackDirectory(pair).apply { mkdirs() }
        files.forEach { directory.resolve(it).writeText(it) }
    }

    private fun plain(text: String) = TranslationUnit(text, isHtml = false)

    private fun html(text: String) = TranslationUnit(text, isHtml = true)

    private class FakeTranslateKitLibrary : TranslateKitLibrary {
        var isLibraryAvailable = true
        var isLoadFailing = false
        var loadException: RuntimeException? = null
        var detection = LanguageResult(language = null, isReliable = false, topLanguages = emptyList())
        var detectionException: RuntimeException? = null
        val detectedTexts = mutableListOf<String>()
        val loadedSpecs = mutableListOf<ModelSpec>()
        val translators = mutableListOf<FakeTranslator>()
        val translatedInputs = mutableListOf<String>()

        override fun init() = isLibraryAvailable

        override fun decompressZstd(compressedFile: File, outputFile: File) = Unit

        override fun detectLanguage(text: String): LanguageResult {
            detectedTexts += text
            detectionException?.let { throw it }
            return detection
        }

        override fun loadTranslator(spec: ModelSpec): Translator {
            loadedSpecs += spec
            if (isLoadFailing) throw IllegalArgumentException("translate-kit loadModel failed")
            loadException?.let { throw it }
            return FakeTranslator("${spec.sourceLang}-${spec.targetLang}", translatedInputs).also { translators += it }
        }
    }

    private class FakeTranslator(private val pair: String, private val translatedInputs: MutableList<String>) : Translator {
        var isClosed = false

        override fun translate(inputs: List<String>, isHtml: Boolean): List<String> {
            check(!isClosed) { "TranslationModel has been closed" }
            if (FAILING_INPUT in inputs) throw IllegalArgumentException("malformed HTML")
            translatedInputs += inputs
            return inputs.map {
                when {
                    !isHtml -> "$it [$pair]"
                    it == MALFORMED_OUTPUT -> "null"
                    else -> "tree($it)"
                }
            }
        }

        override fun close() {
            isClosed = true
        }
    }

    private fun scope(partition: String = SITE) = CacheScope(partition, cache.generation)

    private companion object {
        const val SITE = "REGULAR:example.es"
        val ES_EN = LanguagePair("es", "en")
        val DE_EN = LanguagePair("de", "en")
        const val FAILING_INPUT = "<b>unclosed"
        const val MALFORMED_OUTPUT = "<i>malformed output</i>"

        val visible = { true }
        val hidden = { false }
    }
}
