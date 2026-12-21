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

package com.duckduckgo.pagetranslation.impl.session

import androidx.annotation.MainThread
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.FragmentScope
import com.duckduckgo.pagetranslation.api.TabContent
import com.duckduckgo.pagetranslation.impl.engine.BatchTranslation
import com.duckduckgo.pagetranslation.impl.engine.CacheScope
import com.duckduckgo.pagetranslation.impl.engine.EngineTemperature
import com.duckduckgo.pagetranslation.impl.engine.TranslationCache
import com.duckduckgo.pagetranslation.impl.engine.TranslationEngine
import com.duckduckgo.pagetranslation.impl.engine.TranslationUnit
import com.duckduckgo.pagetranslation.impl.error.Connectivity
import com.duckduckgo.pagetranslation.impl.error.TranslationError
import com.duckduckgo.pagetranslation.impl.error.toTranslationError
import com.duckduckgo.pagetranslation.impl.language.LanguagePair
import com.duckduckgo.pagetranslation.impl.languagepack.DownloadRequest
import com.duckduckgo.pagetranslation.impl.languagepack.LanguagePackDirectories
import com.duckduckgo.pagetranslation.impl.languagepack.LanguagePackDownloadState
import com.duckduckgo.pagetranslation.impl.languagepack.LanguagePackScheduler
import com.duckduckgo.pagetranslation.impl.messaging.PageReply
import com.duckduckgo.pagetranslation.impl.messaging.PageTranslationMessaging
import com.duckduckgo.pagetranslation.impl.messaging.UnitTranslation
import com.duckduckgo.pagetranslation.impl.offer.TranslationOffer
import com.duckduckgo.pagetranslation.impl.offer.TranslationOfferRules
import com.duckduckgo.pagetranslation.impl.pixels.PageTranslationPixels
import com.duckduckgo.pagetranslation.impl.pixels.TranslationEntry
import com.duckduckgo.pagetranslation.impl.translate.LanguagePackDownloadPrompt
import dev.zacsweers.metro.ContributesBinding
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.withContext
import javax.inject.Inject
import kotlin.time.TimeSource

/** Detects one document's language and translates it, one batch at a time. */
interface TranslationSession {
    /**
     * Detects the language of [text], a sample of the document's visible text, and reports what the document is offered while
     * the tab shows it as [content], with the banner left out when [isBannerSuppressed].
     */
    @MainThread
    fun detect(text: String, content: TabContent, isBannerSuppressed: Boolean)

    /**
     * Translates the document into [pair] while the session is [SessionState.Idle], reporting the share of units done as it goes.
     * When the language pack isn't installed, asks the user to download it first, unless the tab is hidden or the translation
     * starts from loading a translated page again, which is then reported to [onSkipped]. A declined,
     * failed or canceled download leaves the session Idle. Offline, or a download that
     * fails, is reported to the `onError` of [TranslationSessionFactory.create] instead of asking. A viewport that fails with
     * nothing written goes back to Idle, so translating again retries it. Once part of the page is written, a failure ends the
     * session as partly translated, and translating it into the same pair again continues from the batch that failed.
     */
    @MainThread
    fun translate(pair: LanguagePair, entry: TranslationEntry = TranslationEntry.Menu, onSkipped: () -> Unit = {})

    /**
     * Stops detecting and translating and drops the request in flight. A download keeps running, and results that arrive later
     * are ignored.
     */
    @MainThread
    fun end()
}

/**
 * The page couldn't be translated into [pair]: a batch failed, or nothing in the viewport was written. [hasAppliedUnits] when part
 * of the page was written before it.
 */
data class TranslationFailure(val pair: LanguagePair, val hasAppliedUnits: Boolean, val stage: TranslationFailureStage)

enum class TranslationFailureStage(val pixelValue: String) {
    Extract("extract"),
    Translate("translate"),
    Apply("apply"),
}

interface TranslationSessionFactory {
    /**
     * Creates a session for the document whose `performance.timeOrigin` is [timeOrigin], whose translations are cached in
     * [cachePartition]. It reports what the document is offered
     * to [onOffer], its progress to [onStateChanged], a failed translation to [onFailed] and, while [isVisible] is false, waits
     * between batches. A translation into a pair that can't start because of the network or the device's storage is reported to
     * [onError] with that pair, on the main thread.
     */
    fun create(
        timeOrigin: Double,
        cachePartition: String,
        isVisible: StateFlow<Boolean>,
        onOffer: (TranslationOffer) -> Unit,
        onStateChanged: (SessionState) -> Unit,
        onFailed: (TranslationFailure) -> Unit,
        onError: (TranslationError, LanguagePair) -> Unit,
    ): TranslationSession
}

@ContributesBinding(FragmentScope::class)
class RealTranslationSessionFactory @Inject constructor(
    private val messaging: PageTranslationMessaging,
    private val engine: TranslationEngine,
    private val cache: TranslationCache,
    private val planner: TranslationBatchPlanner,
    private val directories: LanguagePackDirectories,
    private val scheduler: LanguagePackScheduler,
    private val downloadPrompt: LanguagePackDownloadPrompt,
    private val offerRules: TranslationOfferRules,
    private val connectivity: Connectivity,
    private val pixels: PageTranslationPixels,
    @AppCoroutineScope appScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
) : TranslationSessionFactory {
    private val sessionScope = appScope + dispatchers.main()

    override fun create(
        timeOrigin: Double,
        cachePartition: String,
        isVisible: StateFlow<Boolean>,
        onOffer: (TranslationOffer) -> Unit,
        onStateChanged: (SessionState) -> Unit,
        onFailed: (TranslationFailure) -> Unit,
        onError: (TranslationError, LanguagePair) -> Unit,
    ): TranslationSession = RealTranslationSession(
        timeOrigin = timeOrigin,
        cacheScope = { CacheScope(cachePartition, cache.generation) },
        messaging = messaging,
        engine = engine,
        planner = planner,
        directories = directories,
        scheduler = scheduler,
        downloadPrompt = downloadPrompt,
        offerRules = offerRules,
        connectivity = connectivity,
        pixels = pixels,
        isVisible = isVisible,
        onOffer = onOffer,
        onStateChanged = onStateChanged,
        onFailed = onFailed,
        onError = onError,
        scope = sessionScope,
        io = dispatchers.io(),
    )
}

/** Runs on [scope], which must be the main thread's, so that once [end] returns nothing it started can still write. */
class RealTranslationSession(
    private val timeOrigin: Double,
    private val cacheScope: () -> CacheScope,
    private val messaging: PageTranslationMessaging,
    private val engine: TranslationEngine,
    private val planner: TranslationBatchPlanner,
    private val directories: LanguagePackDirectories,
    private val scheduler: LanguagePackScheduler,
    private val downloadPrompt: LanguagePackDownloadPrompt,
    private val offerRules: TranslationOfferRules,
    private val connectivity: Connectivity,
    private val pixels: PageTranslationPixels,
    private val isVisible: StateFlow<Boolean>,
    private val onOffer: (TranslationOffer) -> Unit,
    private val onStateChanged: (SessionState) -> Unit,
    private val onFailed: (TranslationFailure) -> Unit,
    private val onError: (TranslationError, LanguagePair) -> Unit,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    private val timeSource: TimeSource = TimeSource.Monotonic,
) : TranslationSession {
    private var detectionJob: Job? = null
    private var job: Job? = null
    private var state: SessionState = SessionState.Idle

    // what's left of a run that failed after writing, so translating again continues it without extracting a translated page
    private var unfinished: PageQueue? = null

    override fun detect(text: String, content: TabContent, isBannerSuppressed: Boolean) {
        detectionJob?.cancel()
        detectionJob = scope.launch {
            val detection = engine.detectLanguage(text) { isVisible.value }
            onOffer(offerRules.decide(content, detection, isBannerSuppressed))
        }
    }

    override fun translate(pair: LanguagePair, entry: TranslationEntry, onSkipped: () -> Unit) {
        val canContinue = state == SessionState.PartlyTranslated && unfinished?.pair == pair
        if ((state != SessionState.Idle && !canContinue) || job?.isActive == true) return

        // read before the page's text, so a clear from now on keeps all of it out of the cache
        val cacheScope = cacheScope()
        job = scope.launch {
            if (isInstalled(pair)) {
                pixels.translateStarted(pair, entry, downloaded = false)
                translatePage(pair, cacheScope)
                return@launch
            }

            // a hidden tab's fragment is still resumed, so its sheet would open over the tab the user switched to, and going back
            // to a page doesn't ask to download a pack the user deleted
            if (entry == TranslationEntry.Revisit) {
                onSkipped()
                return@launch
            }
            if (!isVisible.value) return@launch
            if (!connectivity.isOnline()) {
                pixels.downloadFailedOffline(pair)
                onError(TranslationError.OFFLINE, pair)
                return@launch
            }
            if (!downloadPrompt.confirmDownload(pair)) return@launch

            pixels.translateStarted(pair, entry, downloaded = true)
            val downloaded = download(pair)
            if (downloaded) {
                translatePage(pair, cacheScope)
            } else {
                reportState(if (unfinished != null) SessionState.PartlyTranslated else SessionState.Idle)
            }
        }
    }

    override fun end() {
        detectionJob?.cancel()
        job?.cancel()
        messaging.cancel()
    }

    private suspend fun isInstalled(pair: LanguagePair) = withContext(io) { pair in directories.getInstalledPairs() }

    private suspend fun download(pair: LanguagePair): Boolean {
        reportState(SessionState.Downloading(progress = 0f))

        // the download outlives the session, so ending the session must not stop it from being queued
        val request = withContext(NonCancellable) { scheduler.download(pair) }
        currentCoroutineContext().ensureActive()
        val downloadId = when (request) {
            is DownloadRequest.Queued -> request.id
            DownloadRequest.Unavailable -> return false
            is DownloadRequest.Failed -> {
                pixels.downloadFailedToQueue(pair, request.exception)
                onError(TranslationError.DOWNLOAD_FAILED, pair)
                return false
            }
        }

        val end = scheduler.getDownloadStateFlow(downloadId)
            .onEach {
                if (it is LanguagePackDownloadState.InProgress && it.totalBytes > 0) {
                    reportState(SessionState.Downloading(progress = it.downloadedBytes.toFloat() / it.totalBytes))
                }
            }
            .firstOrNull { it.hasEnded() }
        if (end is LanguagePackDownloadState.Failed) onError(end.toTranslationError(), pair)
        return end is LanguagePackDownloadState.Downloaded
    }

    // a download that was canceled reads as Idle again
    private fun LanguagePackDownloadState.hasEnded() =
        this is LanguagePackDownloadState.Downloaded || this is LanguagePackDownloadState.Failed || this is LanguagePackDownloadState.Idle

    private suspend fun translatePage(pair: LanguagePair, cacheScope: CacheScope) {
        val packReady = timeSource.markNow()
        var temperature: EngineTemperature? = null
        val queue = unfinished ?: extract(pair, cacheScope) ?: return
        unfinished = null
        if (queue.total == 0) {
            reportState(SessionState.Idle)
            return
        }

        fun reportProgress() = reportState(SessionState.Translating(progress = queue.done.toFloat() / queue.total))

        reportProgress()
        while (true) {
            if (queue.next == queue.viewportSize && !queue.hasAppliedUnits) {
                return fail(pair, TranslationFailureStage.Apply, hasAppliedUnits = false)
            }
            val batch = queue.batches.getOrNull(queue.next) ?: break

            when (val outcome = translateBatch(pair, batch, queue.cacheScope)) {
                is BatchOutcome.Applied -> {
                    queue.written += outcome.count
                    if (temperature == null) temperature = outcome.temperature
                }
                is BatchOutcome.Failed -> return fail(pair, outcome.stage, hasAppliedUnits = queue.hasAppliedUnits, queue)
                BatchOutcome.Unanswered -> {
                    // a page that answers late has most likely written it, and writing an HTML unit twice isn't proven safe
                    queue.hasUnconfirmedWrites = true
                    queue.advance(batch)
                    return fail(pair, TranslationFailureStage.Apply, hasAppliedUnits = true, queue)
                }
            }
            queue.advance(batch)
            currentCoroutineContext().ensureActive()
            if (queue.next == queue.viewportSize && queue.written > 0) {
                temperature?.let { pixels.viewportTranslated(pair, packReady.elapsedNow(), it, queue.total) }
            }
            reportProgress()
        }
        currentCoroutineContext().ensureActive()
        reportState(SessionState.Translated)
        if (queue.written > 0) {
            temperature?.let { pixels.pageTranslated(pair, packReady.elapsedNow(), it, queue.total, queue.written) }
            pixels.translated()
        }
    }

    private suspend fun extract(pair: LanguagePair, scope: CacheScope): PageQueue? {
        reportState(SessionState.Translating(progress = 0f))
        isVisible.first { it }
        messaging.inject(timeOrigin)
        val reply = messaging.extract()
        if (reply !is PageReply.Replied) {
            fail(pair, TranslationFailureStage.Extract, hasAppliedUnits = false)
            return null
        }
        val units = reply.value
        val (viewport, rest) = withContext(io) { planner.plan(units) }.partition { it.isViewport }
        return PageQueue(pair, viewport + rest, viewportSize = viewport.size, scope)
    }

    private fun fail(pair: LanguagePair, stage: TranslationFailureStage, hasAppliedUnits: Boolean, queue: PageQueue? = null) {
        if (hasAppliedUnits) unfinished = queue
        val partial = (queue?.written ?: 0) > 0
        pixels.translationFailed(pair, stage, partial = partial)
        if (partial) pixels.translated()
        onFailed(TranslationFailure(pair, hasAppliedUnits, stage))
        reportState(if (hasAppliedUnits) SessionState.PartlyTranslated else SessionState.Idle)
    }

    private fun reportState(state: SessionState) {
        this.state = state
        onStateChanged(state)
    }

    private suspend fun translateBatch(pair: LanguagePair, batch: TranslationBatch, cacheScope: CacheScope): BatchOutcome {
        isVisible.first { it }
        val result = engine.translate(pair, batch.units.map { TranslationUnit(it.text, it.isHtml) }, cacheScope) { isVisible.value }
        if (result !is BatchTranslation.Translated) return BatchOutcome.Failed(TranslationFailureStage.Translate)

        val updates = batch.units.zip(result.translations).mapNotNull { (unit, translation) ->
            translation?.let { UnitTranslation(unit.id, it, unit.isHtml) }
        }
        return when (val reply = messaging.apply(pair, updates)) {
            is PageReply.Replied -> BatchOutcome.Applied(reply.value.coerceIn(0, updates.size), result.temperature)
            PageReply.Unanswered -> BatchOutcome.Unanswered
            PageReply.NotSent -> BatchOutcome.Failed(TranslationFailureStage.Apply)
        }
    }

    /** The page's batches, viewport first, and how far translating them got. */
    private class PageQueue(val pair: LanguagePair, val batches: List<TranslationBatch>, val viewportSize: Int, val cacheScope: CacheScope) {
        val total = batches.sumOf { it.units.size }
        var next = 0
        var done = 0
        var written = 0
        var hasUnconfirmedWrites = false
        val hasAppliedUnits get() = written > 0 || hasUnconfirmedWrites

        fun advance(batch: TranslationBatch) {
            next++
            done += batch.units.size
        }
    }

    private sealed interface BatchOutcome {
        data class Applied(val count: Int, val temperature: EngineTemperature) : BatchOutcome

        data class Failed(val stage: TranslationFailureStage) : BatchOutcome

        /** The page got the result but didn't confirm it, so it may have written some units. */
        data object Unanswered : BatchOutcome
    }
}
