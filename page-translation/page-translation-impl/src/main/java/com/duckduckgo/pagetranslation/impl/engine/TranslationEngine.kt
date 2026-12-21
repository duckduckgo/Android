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
import android.content.res.Configuration
import androidx.lifecycle.LifecycleOwner
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.lifecycle.MainProcessLifecycleObserver
import com.duckduckgo.common.utils.ConflatedJob
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.pagetranslation.impl.language.LanguagePair
import com.duckduckgo.pagetranslation.impl.languagepack.LanguagePackDirectories
import com.duckduckgo.pagetranslation.impl.languagepack.LanguagePackScheduler
import com.duckduckgo.pagetranslation.impl.manifest.ModelsManifest.Companion.LEXICAL_SHORTLIST_FILE
import com.duckduckgo.pagetranslation.impl.manifest.ModelsManifest.Companion.MODEL_FILE
import com.duckduckgo.pagetranslation.impl.manifest.ModelsManifest.Companion.SOURCE_VOCAB_FILE
import com.duckduckgo.pagetranslation.impl.manifest.ModelsManifest.Companion.TARGET_VOCAB_FILE
import com.duckduckgo.pagetranslation.impl.manifest.ModelsManifest.Companion.VOCAB_FILE
import com.duckduckgo.pagetranslation.impl.offer.Detection
import com.duckduckgo.pagetranslation.impl.pixels.PageTranslationPixels
import com.duckduckgo.pagetranslation.impl.translatekit.TranslateKitLibrary
import com.duckduckgo.pagetranslation.impl.translatekit.Translator
import com.duckduckgo.translatekit.ModelSpec
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import logcat.LogPriority.ERROR
import logcat.asLog
import logcat.logcat
import java.io.File
import javax.inject.Inject
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeSource

/** One piece of a page's text, as the C-S-S bundle's extract returns it. */
data class TranslationUnit(val text: String, val isHtml: Boolean)

sealed interface BatchTranslation {
    /**
     * One entry per unit, in the units' order: the translated text of a plain unit, translate-kit's JSON tree of an HTML unit,
     * or null for a unit that couldn't be translated.
     */
    data class Translated(val translations: List<String?>, val temperature: EngineTemperature) : BatchTranslation

    /** Page translation is off, translate-kit isn't loaded, or the pair's language pack isn't installed or failed to load. */
    data object Failed : BatchTranslation
}

enum class EngineTemperature(val pixelValue: String) {
    Cold("cold"),
    Warm("warm"),
}

/**
 * Runs every translate-kit call for all tabs, one at a time. Whenever a call finishes, the next one is the oldest pending call
 * whose `isVisible` returns true, or the oldest pending call if none does. `isVisible` is read off the main thread while other
 * callers wait, so it must be cheap and must not throw.
 *
 * A caller that's canceled while its call waits drops it. A call that's already running finishes and its result is dropped.
 */
interface TranslationEngine {
    /** Returns null when page translation is off, translate-kit isn't loaded, or detection throws. */
    suspend fun detectLanguage(text: String, isVisible: () -> Boolean): Detection?

    /**
     * Translates [units] with [pair]'s installed language pack, replacing another pair's loaded translator, reusing and keeping
     * translations in the cache's [cacheScope].
     */
    suspend fun translate(pair: LanguagePair, units: List<TranslationUnit>, cacheScope: CacheScope, isVisible: () -> Boolean): BatchTranslation

    /**
     * Waits until no translator of [pair] is loaded, then runs [replace] while none can be loaded, so a pack is never replaced
     * under a translator that's using it. Returns what [replace] returns.
     */
    suspend fun replacePack(pair: LanguagePair, replace: () -> Boolean): Boolean
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class, binding = binding<TranslationEngine>())
@ContributesIntoSet(AppScope::class, binding = binding<MainProcessLifecycleObserver>())
class RealTranslationEngine @Inject constructor(
    private val context: Context,
    private val library: TranslateKitLibrary,
    private val directories: LanguagePackDirectories,
    private val scheduler: LanguagePackScheduler,
    @AppCoroutineScope private val appScope: CoroutineScope,
    private val pixels: PageTranslationPixels,
    private val cache: TranslationCache,
    dispatchers: DispatcherProvider,
) : TranslationEngine, MainProcessLifecycleObserver {
    // translate-kit's calls block, and a translator must not be closed while it translates
    private val engineDispatcher = dispatchers.io().limitedParallelism(1)

    private val callQueue = TranslationPriorityQueue(appScope, engineDispatcher)
    private val idleUnloadJob = ConflatedJob()

    // only touched on engineDispatcher
    private var loadedTranslator: LoadedTranslator? = null
        set(value) {
            if ((field == null) != (value == null)) {
                if (value == null) context.unregisterComponentCallbacks(memoryCallbacks) else context.registerComponentCallbacks(memoryCallbacks)
            }
            field = value
            loadedPair.value = value?.pair
        }
    private val loadedPair = MutableStateFlow<LanguagePair?>(null)

    // only touched on engineDispatcher; a pack that failed to load fails again until it's replaced, and each failure checks it again
    private var failedPackVersion: PackVersion? = null
    private val cachedPackVersions = mutableMapOf<LanguagePair, PackVersion>()

    // registered only while a translator is loaded, so no translation code runs on the main thread under memory pressure otherwise
    private val memoryCallbacks = object : ComponentCallbacks2 {
        override fun onTrimMemory(level: Int) = unloadTranslatorSoon()

        override fun onConfigurationChanged(newConfig: Configuration) = Unit

        @Deprecated("Deprecated in Java")
        override fun onLowMemory() = unloadTranslatorSoon()
    }

    override fun onStop(owner: LifecycleOwner) = unloadTranslatorSoon()

    override suspend fun detectLanguage(text: String, isVisible: () -> Boolean): Detection? = runCall(isVisible) {
        if (!library.init()) return@runCall null

        // runs on every page load with the page's own text, so a failure must only cost that page its offer
        val result = try {
            library.detectLanguage(text)
        } catch (e: RuntimeException) {
            pixels.languageDetectionFailed(e)
            logcat(ERROR) { "Page translation language detection failed: ${e.javaClass.simpleName}" }
            return@runCall null
        }
        val language = result.language
        if (language != null && result.isReliable) Detection.Reliable(language) else Detection.Unreliable
    }

    override suspend fun translate(
        pair: LanguagePair,
        units: List<TranslationUnit>,
        cacheScope: CacheScope,
        isVisible: () -> Boolean,
    ): BatchTranslation {
        return runCall(isVisible) {
            val previous = loadedTranslator
            val translator = getTranslator(pair) ?: return@runCall BatchTranslation.Failed
            val temperature = if (previous === loadedTranslator) EngineTemperature.Warm else EngineTemperature.Cold

            val cached = units.map { cache.get(pair, it, cacheScope) }
            val misses = units.filterIndexed { i, _ -> cached[i] == null }.distinct()
            val translated = misses.zip(translateUnits(translator, misses)).toMap()
            translated.forEach { (unit, translation) -> translation?.let { cache.put(pair, unit, it, cacheScope) } }

            BatchTranslation.Translated(units.mapIndexed { i, unit -> cached[i] ?: translated[unit] }, temperature)
        }
    }

    override suspend fun replacePack(pair: LanguagePair, replace: () -> Boolean): Boolean {
        while (true) {
            loadedPair.first { it != pair }
            // a call can load the pair's translator again before this runs on the engine's thread
            withContext(engineDispatcher) {
                if (loadedTranslator?.pair == pair) null else replace().also { if (it) cache.clear(pair) }
            }?.let { return it }
        }
    }

    private suspend fun <T> runCall(isVisible: () -> Boolean, block: () -> T): T = callQueue.run(isVisible) {
        idleUnloadJob.cancel()
        try {
            block()
        } finally {
            idleUnloadJob += appScope.launch(engineDispatcher) {
                delay(IDLE_TIMEOUT)
                unloadTranslator()
            }
        }
    }

    private fun getTranslator(pair: LanguagePair): Translator? {
        val packDirectory = directories.getPackDirectory(pair)

        // a loaded translator must stop translating once page translation is turned off or its pack is deleted or installed again
        val canTranslate = library.init() && packDirectory.exists()
        val packVersion = PackVersion(pair, packDirectory.lastModified())
        loadedTranslator?.takeIf { canTranslate && it.pair == pair && cachedPackVersions[pair] == packVersion }?.let { return it.translator }

        unloadTranslator()
        if (!canTranslate) return null

        if (packVersion == failedPackVersion) return null

        return try {
            val spec = createModelSpec(pair, packDirectory)
            val start = TimeSource.Monotonic.markNow()
            val translator = library.loadTranslator(spec)
            loadedTranslator = LoadedTranslator(pair, translator)
            // a pack can be deleted and downloaded again without being replaced, so its old translations are dropped here
            if (cachedPackVersions.put(pair, packVersion) != packVersion) cache.clear(pair)
            pixels.modelLoaded(pair, start.elapsedNow())
            translator
        } catch (e: IllegalArgumentException) {
            logcat(ERROR) { "Page translation language pack failed to load: ${e.asLog()}" }
            failedPackVersion = packVersion
            scheduler.removeIfCorrupted(pair)
            null
        } catch (e: RuntimeException) {
            logcat(ERROR) { "Page translation language pack couldn't be loaded: ${e.asLog()}" }
            null
        }
    }

    private fun createModelSpec(pair: LanguagePair, packDirectory: File): ModelSpec {
        // an installed file is named after its manifest key, with the extension that tells translate-kit its format
        val files = packDirectory.listFiles().orEmpty().associateBy { it.nameWithoutExtension }
        fun path(key: String) = (files[key] ?: packDirectory.resolve(key)).path

        return ModelSpec(
            sourceLang = pair.source,
            targetLang = pair.target,
            modelPath = path(MODEL_FILE),
            vocabPaths = if (VOCAB_FILE in files) {
                listOf(path(VOCAB_FILE))
            } else {
                listOf(path(SOURCE_VOCAB_FILE), path(TARGET_VOCAB_FILE))
            },
            shortlistPath = path(LEXICAL_SHORTLIST_FILE),
            numWorkers = 1,
        )
    }

    private fun translateUnits(translator: Translator, units: List<TranslationUnit>): List<String?> {
        val translations = arrayOfNulls<String>(units.size)
        units.indices.groupBy { units[it].isHtml }.forEach { (isHtml, indices) ->
            translateAll(
                translator,
                indices.map { units[it].text },
                isHtml,
            ).forEachIndexed { i, translation -> translations[indices[i]] = translation }
        }

        return translations.asList()
    }

    // one malformed input fails translate-kit's whole batch, so a failed batch is translated again one input at a time
    private fun translateAll(translator: Translator, texts: List<String>, isHtml: Boolean): List<String?> = try {
        translator.translate(texts, isHtml).map { if (isHtml && it == MALFORMED_HTML_TREE) null else it }
    } catch (e: RuntimeException) {
        if (texts.size == 1) {
            logcat(ERROR) { "Page translation unit failed to translate: ${e.asLog()}" }
            listOf(null)
        } else {
            texts.map { translateAll(translator, listOf(it), isHtml).single() }
        }
    }

    private fun unloadTranslatorSoon() {
        if (loadedPair.value == null) return

        appScope.launch(engineDispatcher) {
            idleUnloadJob.cancel()
            unloadTranslator()
        }
    }

    private fun unloadTranslator() {
        loadedTranslator?.translator?.close()
        loadedTranslator = null
    }

    private class LoadedTranslator(val pair: LanguagePair, val translator: Translator)

    private data class PackVersion(val pair: LanguagePair, val lastModified: Long)

    private companion object {
        val IDLE_TIMEOUT = 1.minutes
        const val MALFORMED_HTML_TREE = "null"
    }
}
