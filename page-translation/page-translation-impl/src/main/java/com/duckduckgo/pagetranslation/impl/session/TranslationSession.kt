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
import com.duckduckgo.pagetranslation.impl.messaging.PageTranslationMessaging
import com.duckduckgo.pagetranslation.impl.messaging.UnitTranslation
import dev.zacsweers.metro.ContributesBinding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import javax.inject.Inject

/** Translates one document, one batch at a time. */
interface TranslationSession {
    /**
     * Translates the document into [pair] while the session is [SessionState.Idle], reporting the share of units done as it goes.
     * A viewport that fails with nothing written goes back to Idle, so translating again retries it. Once part of the page is
     * written, a failure ends the session as translated.
     */
    @MainThread
    fun translate(pair: LanguagePair)

    /** Stops translating and drops the request in flight. Results that arrive later are ignored. */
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
    @AppCoroutineScope appScope: CoroutineScope,
    dispatchers: DispatcherProvider,
) : TranslationSessionFactory {
    private val sessionScope = appScope + dispatchers.main()

    override fun create(
        timeOrigin: Double,
        isVisible: StateFlow<Boolean>,
        onStateChanged: (SessionState) -> Unit,
    ): TranslationSession = RealTranslationSession(timeOrigin, messaging, engine, planner, isVisible, onStateChanged, sessionScope)
}

/** Runs on [scope], which must be the main thread's, so that once [end] returns nothing it started can still write. */
class RealTranslationSession(
    private val timeOrigin: Double,
    private val messaging: PageTranslationMessaging,
    private val engine: TranslationEngine,
    private val planner: TranslationBatchPlanner,
    private val isVisible: StateFlow<Boolean>,
    private val onStateChanged: (SessionState) -> Unit,
    private val scope: CoroutineScope,
) : TranslationSession {
    private var job: Job? = null
    private var state: SessionState = SessionState.Idle

    override fun translate(pair: LanguagePair) {
        if (state != SessionState.Idle) return

        report(SessionState.Translating(progress = 0f))
        job = scope.launch { translatePage(pair) }
    }

    override fun end() {
        job?.cancel()
        messaging.cancel()
    }

    private suspend fun translatePage(pair: LanguagePair) {
        messaging.inject(timeOrigin)
        val batches = planner.plan(messaging.extract().orEmpty())
        val total = batches.sumOf { it.units.size }
        val (viewport, rest) = batches.partition { it.isViewport }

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
            report(SessionState.Translating(progress = done.toFloat() / total))
        }
        if (written == 0) {
            report(SessionState.Idle)
            return
        }

        for (batch in rest) {
            translateBatch(pair, batch) ?: break
            done += batch.units.size
            report(SessionState.Translating(progress = done.toFloat() / total))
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
}
