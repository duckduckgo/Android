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

import android.webkit.WebView
import com.duckduckgo.pagetranslation.impl.AttachedWebView
import com.duckduckgo.pagetranslation.impl.language.LanguagePair
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.mock
import kotlin.random.Random

/**
 * Replays navigations whose starts arrive late, in any order a real tab can produce, and checks what must hold whatever the order.
 * A failing seed and its event log reproduce the case.
 */
class TabTranslationEventOrderTest {

    @Test
    fun keepOnlyTheLastDetectedDocumentsSession() {
        repeat(SEEDS) { seed -> Scenario(seed).run(withRetry = false) }
    }

    @Test
    fun useARetryOnceAndOnlyForTheReloadedDocument() {
        repeat(SEEDS) { seed -> Scenario(seed).run(withRetry = true) }
    }

    private class Scenario(private val seed: Int) {
        private val random = Random(seed)
        private val factory = RecordingSessionFactory()
        private val tabTranslation = RealTabTranslation(factory, AttachedWebView().also { it.attach(mock<WebView>()) })
        private val log = mutableListOf<String>()
        private val undeliveredStarts = ArrayDeque<Int>()
        private var document = 0

        fun run(withRetry: Boolean) {
            var isDetected = loadDocuments(count = 1 + random.nextInt(4), previousIsDetected = true)
            var retry: Retry? = null
            if (withRetry && isDetected) {
                retry = failAndRetry()
                isDetected = loadDocument(isRetryReload = true, previousIsDetected = true, failed = retry.failed)
                retry.isReloadDetected = isDetected
                if (random.nextBoolean()) isDetected = loadDocuments(count = 1, previousIsDetected = isDetected)
            }
            while (undeliveredStarts.isNotEmpty()) deliverStart()

            val live = factory.sessions.filterNot { it.isEnded }
            if (isDetected) {
                check(live.map { it.timeOrigin } == listOf(timeOrigin(document))) { "the last document's session isn't the only one alive" }
            } else {
                check(live.isEmpty()) { "a session outlived the last navigation" }
            }
            retry?.let(::checkRetry)
            checkEndedSessionsAreIgnored()
        }

        private fun loadDocuments(count: Int, previousIsDetected: Boolean): Boolean {
            var isDetected = previousIsDetected
            repeat(count) { isDetected = loadDocument(isRetryReload = false, previousIsDetected = isDetected, failed = null) }
            return isDetected
        }

        private fun loadDocument(isRetryReload: Boolean, previousIsDetected: Boolean, failed: Int?): Boolean {
            document++
            if (!isRetryReload) navigate(document) else undeliveredStarts.addLast(document).also { log += "reload($document)" }
            if (failed != null && random.nextBoolean()) detect(failed)
            // a start that no detection follows can't be told apart from the next document's, so it must arrive first
            if (!previousIsDetected) while (undeliveredStarts.isNotEmpty()) deliverStart()
            val detections = if (random.nextInt(4) == 0) 0 else 1 + random.nextInt(2)
            repeat(detections) { detect(document) }
            return detections > 0
        }

        private fun failAndRetry(): Retry {
            while (undeliveredStarts.isNotEmpty()) deliverStart()
            val failedSession = factory.sessions.last()
            tabTranslation.translate(PAIR)
            failedSession.fail(hasAppliedUnits = true)
            log += "retry"
            tabTranslation.retry()
            return Retry(failed = document, failedSession = failedSession, sessionsBefore = factory.sessions.size)
        }

        private fun navigate(document: Int) {
            deliverSomeStarts()
            log += "navigate($document)"
            undeliveredStarts.addLast(document)
        }

        private fun detect(document: Int) {
            deliverSomeStarts()
            log += "detect($document)"
            tabTranslation.startSession(timeOrigin(document))
            check(factory.sessions.count { !it.isEnded } <= 1) { "two sessions are alive" }
        }

        private fun deliverSomeStarts() {
            while (undeliveredStarts.isNotEmpty() && random.nextBoolean()) deliverStart()
        }

        private fun deliverStart() {
            log += "start(${undeliveredStarts.removeFirst()})"
            tabTranslation.onNavigationStarted()
        }

        private fun checkRetry(retry: Retry) {
            val retried = factory.sessions.drop(retry.sessionsBefore)
            check(retried.none { it.timeOrigin == timeOrigin(retry.failed) }) { "the failed document got a session again" }
            val translations = retried.filter { PAIR in it.translated }.map { it.timeOrigin }
            val expected = if (retry.isReloadDetected) listOf(timeOrigin(retry.failed + 1)) else emptyList()
            check(translations == expected) { "the retry translated $translations instead of $expected" }
        }

        private fun checkEndedSessionsAreIgnored() {
            val state = tabTranslation.state.value
            factory.sessions.filter { it.isEnded }.forEach { it.report(SessionState.Translated) }
            check(tabTranslation.state.value == state) { "an ended session changed the tab's state" }
        }

        private fun check(condition: Boolean, message: () -> String) {
            assertTrue("seed $seed: ${message()}\nevents: ${log.joinToString()}", condition)
        }
    }

    private class Retry(val failed: Int, val failedSession: RecordingSession, val sessionsBefore: Int) {
        var isReloadDetected = false
    }

    private class RecordingSessionFactory : TranslationSessionFactory {
        val sessions = mutableListOf<RecordingSession>()

        override fun create(
            timeOrigin: Double,
            isVisible: StateFlow<Boolean>,
            onStateChanged: (SessionState) -> Unit,
            onFailed: (TranslationFailure) -> Unit,
        ): TranslationSession = RecordingSession(timeOrigin, onStateChanged, onFailed).also { sessions += it }
    }

    private class RecordingSession(
        val timeOrigin: Double,
        private val onStateChanged: (SessionState) -> Unit,
        private val onFailed: (TranslationFailure) -> Unit,
    ) : TranslationSession {
        val translated = mutableListOf<LanguagePair>()
        var isEnded = false

        override fun translate(pair: LanguagePair) {
            translated += pair
            onStateChanged(SessionState.Translating(progress = 0f))
        }

        override fun end() {
            isEnded = true
        }

        fun report(state: SessionState) = onStateChanged(state)

        fun fail(hasAppliedUnits: Boolean) {
            onFailed(TranslationFailure(PAIR, hasAppliedUnits))
            onStateChanged(SessionState.Translated)
        }
    }

    private companion object {
        const val SEEDS = 2_000
        val PAIR = LanguagePair("es", "en")

        fun timeOrigin(document: Int) = 1_732_634_400_000.0 + document
    }
}
