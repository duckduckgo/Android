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
import com.duckduckgo.pagetranslation.impl.engine.BatchTranslation
import com.duckduckgo.pagetranslation.impl.engine.TranslationEngine
import com.duckduckgo.pagetranslation.impl.engine.TranslationUnit
import com.duckduckgo.pagetranslation.impl.language.LanguagePair
import com.duckduckgo.pagetranslation.impl.languagepack.LanguagePackDirectories
import com.duckduckgo.pagetranslation.impl.languagepack.LanguagePackDownloadState
import com.duckduckgo.pagetranslation.impl.languagepack.LanguagePackScheduler
import com.duckduckgo.pagetranslation.impl.messaging.PageTranslationMessaging
import com.duckduckgo.pagetranslation.impl.messaging.UnitTranslation
import com.duckduckgo.pagetranslation.impl.translate.LanguagePackDownloadPrompt
import dev.zacsweers.metro.ContributesBinding
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** Translates one document, one batch at a time. */
interface TranslationSession {
    /**
     * Translates the document into [pair] while the session is [SessionState.Idle], or asks to download its language pack first
     * when it isn't installed. Reports the share of units done as it goes. A viewport that fails with nothing written goes back
     * to Idle, so translating again retries it. Once part of the page is written, a failure ends the session as translated.
     */
    @MainThread
    fun translate(pair: LanguagePair)

    /**
     * Downloads the language pack for [pair], which the user agreed to, then translates as [translate] does. The download fills
     * the first 80% of the progress, and one that fails or is canceled goes back to [SessionState.Idle].
     */
    @MainThread
    fun downloadAndTranslate(pair: LanguagePair)

    /** Stops translating and drops the request in flight. A download keeps running, and results that arrive later are ignored. */
    @MainThread
    fun end()
}

interface TranslationSessionFactory {
    /**
     * Creates a session for the document whose `performance.timeOrigin` is [timeOrigin]. It reports its progress to
     * [onStateChanged] and, while [isVisible] is false, waits between batches.
     */
    fun create(
        timeOrigin: Double,
        isVisible: StateFlow<Boolean>,
        onStateChanged: (SessionState) -> Unit,
    ): TranslationSession
}

@ContributesBinding(FragmentScope::class)
class RealTranslationSessionFactory @Inject constructor(
    private val messaging: PageTranslationMessaging,
    private val engine: TranslationEngine,
    private val planner: TranslationBatchPlanner,
    private val directories: LanguagePackDirectories,
    private val scheduler: LanguagePackScheduler,
    // the prompt's sheet hands the confirmed download back to the tab translation, which creates sessions
    private val downloadPrompt: Lazy<LanguagePackDownloadPrompt>,
    @AppCoroutineScope appScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
) : TranslationSessionFactory {
    private val sessionScope = appScope + dispatchers.main()

    override fun create(
        timeOrigin: Double,
        isVisible: StateFlow<Boolean>,
        onStateChanged: (SessionState) -> Unit,
    ): TranslationSession = RealTranslationSession(
        timeOrigin = timeOrigin,
        messaging = messaging,
        engine = engine,
        planner = planner,
        directories = directories,
        scheduler = scheduler,
        downloadPrompt = downloadPrompt,
        isVisible = isVisible,
        onStateChanged = onStateChanged,
        scope = sessionScope,
        io = dispatchers.io(),
    )
}

/** Runs on [scope], which must be the main thread's, so that once [end] returns nothing it started can still write. */
class RealTranslationSession(
    private val timeOrigin: Double,
    private val messaging: PageTranslationMessaging,
    private val engine: TranslationEngine,
    private val planner: TranslationBatchPlanner,
    private val directories: LanguagePackDirectories,
    private val scheduler: LanguagePackScheduler,
    private val downloadPrompt: Lazy<LanguagePackDownloadPrompt>,
    private val isVisible: StateFlow<Boolean>,
    private val onStateChanged: (SessionState) -> Unit,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
) : TranslationSession {
    private var job: Job? = null
    private var state: SessionState = SessionState.Idle

    override fun translate(pair: LanguagePair) = start {
        if (isInstalled(pair)) translatePage(pair, from = 0f) else downloadPrompt.value.requestDownload(pair)
    }

    override fun downloadAndTranslate(pair: LanguagePair) = start {
        when {
            isInstalled(pair) -> translatePage(pair, from = 0f)
            download(pair) -> translatePage(pair, from = DOWNLOAD_SHARE)
            else -> report(SessionState.Idle)
        }
    }

    override fun end() {
        job?.cancel()
        messaging.cancel()
    }

    private fun start(block: suspend () -> Unit) {
        if (state != SessionState.Idle || job?.isActive == true) return

        job = scope.launch { block() }
    }

    private suspend fun isInstalled(pair: LanguagePair) = withContext(io) { pair in directories.getInstalledPairs() }

    private suspend fun download(pair: LanguagePair): Boolean {
        report(SessionState.Downloading(progress = 0f))
        scheduler.download(pair)

        // the flow can start with how an earlier download of the pair ended, before the new one shows up
        val end = scheduler.getDownloadStateFlow(pair)
            .dropWhile { it !is LanguagePackDownloadState.InProgress && it !is LanguagePackDownloadState.Interrupted }
            .onEach {
                if (it is LanguagePackDownloadState.InProgress && it.totalBytes > 0) {
                    report(SessionState.Downloading(progress = DOWNLOAD_SHARE * it.downloadedBytes / it.totalBytes))
                }
            }
            .firstOrNull { it.hasEnded() }
        return end is LanguagePackDownloadState.Downloaded
    }

    // a download that was canceled reads as Idle again
    private fun LanguagePackDownloadState.hasEnded() =
        this is LanguagePackDownloadState.Downloaded || this is LanguagePackDownloadState.Failed || this is LanguagePackDownloadState.Idle

    private suspend fun translatePage(pair: LanguagePair, from: Float) {
        report(SessionState.Translating(progress = from))
        isVisible.first { it }
        messaging.inject(timeOrigin)
        val batches = planner.plan(messaging.extract().orEmpty())
        val total = batches.sumOf { it.units.size }
        val (viewport, rest) = batches.partition { it.isViewport }
        fun progress(done: Int) = SessionState.Translating(progress = from + (1 - from) * done / total)

        var done = 0
        var written = 0
        for (batch in viewport) {
            val count = translateBatch(pair, batch)
            if (count == null) {
                report(if (written > 0) SessionState.Translated else SessionState.Idle)
                return
            }
            written += count
            done += batch.units.size
            report(progress(done))
        }
        if (written == 0) {
            report(SessionState.Idle)
            return
        }

        for (batch in rest) {
            translateBatch(pair, batch) ?: break
            done += batch.units.size
            report(progress(done))
        }
        report(SessionState.Translated)
    }

    private fun report(state: SessionState) {
        this.state = state
        onStateChanged(state)
    }

    private suspend fun translateBatch(pair: LanguagePair, batch: TranslationBatch): Int? {
        isVisible.first { it }
        val result = engine.translate(pair, batch.units.map { TranslationUnit(it.text, it.isHtml) }) { isVisible.value }
        if (result !is BatchTranslation.Translated) return null

        val updates = batch.units.zip(result.translations).mapNotNull { (unit, translation) ->
            translation?.let { UnitTranslation(unit.id, it, unit.isHtml) }
        }
        return messaging.apply(pair, updates)
    }

    private companion object {
        const val DOWNLOAD_SHARE = 0.8f
    }
}
