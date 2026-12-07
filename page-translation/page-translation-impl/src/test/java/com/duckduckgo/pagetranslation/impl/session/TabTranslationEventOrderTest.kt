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
import com.duckduckgo.pagetranslation.api.TabContent
import com.duckduckgo.pagetranslation.impl.AttachedWebView
import com.duckduckgo.pagetranslation.impl.error.TranslationError
import com.duckduckgo.pagetranslation.impl.language.LanguagePair
import com.duckduckgo.pagetranslation.impl.offer.TranslationOffer
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.mock
import kotlin.random.Random

/**
 * Replays random walks of navigations, loaded documents, late and repeated reports, Show Original, Retry and sessions ended by
 * the tab, with every navigation start delivered late but in order, and checks what must hold whatever the order. A failing seed
 * and its event log reproduce the case.
 */
class TabTranslationEventOrderTest {

    @Test
    fun keepTheInvariantsForAnyDeliveryOrder() {
        repeat(SEEDS) { seed -> Scenario(seed).run() }
    }

    private class Scenario(private val seed: Int) {
        private val random = Random(seed)
        private val factory = RecordingSessionFactory()
        private var currentUrl = url(0)
        private val webView: WebView = mock { on { url } doAnswer { currentUrl } }
        private val tabTranslation = RealTabTranslation(factory, AttachedWebView().also { it.attach(webView) }, mock())
        private val log = mutableListOf<String>()
        private val undeliveredStarts = ArrayDeque<Int>()
        private val reportedDocuments = mutableListOf<Int>()
        private var document = 0
        private var isLastNavigationLoaded = true
        private var liveDocument: Int? = null
        private var retry: Retry? = null

        fun run() {
            repeat(3 + random.nextInt(8)) {
                when (random.nextInt(8)) {
                    0, 1, 2 -> navigate(isReload = false)
                    3 -> deliverSomeStarts()
                    4 -> reportAnOldDocument()
                    5 -> if (retry == null) failAndRetry()
                    6 -> showOriginal()
                    7 -> endSession()
                }
            }
            while (undeliveredStarts.isNotEmpty()) deliverStart()

            val live = factory.sessions.filterNot { it.isEnded }.map { it.timeOrigin }
            check(live == listOfNotNull(liveDocument?.let(::timeOrigin))) { "live sessions are $live instead of document $liveDocument's" }
            check(factory.sessions.map { it.timeOrigin }.let { it.size == it.toSet().size }) { "a document got a second session" }
            retry?.let(::checkRetry)
            checkEndedSessionsAreIgnored()
        }

        private fun navigate(isReload: Boolean) {
            deliverSomeStarts()
            document++
            if (!isReload) currentUrl = url(document)
            log += if (isReload) "reload($document)" else "navigate($document)"
            undeliveredStarts.addLast(document)
            liveDocument = null

            // a navigation that never finishes loading, like a download, can't be told apart from the next document's late start
            if (!isLastNavigationLoaded) while (undeliveredStarts.isNotEmpty()) deliverStart()
            val loads = if (random.nextInt(4) == 0) 0 else 1 + random.nextInt(2)
            repeat(loads) { report(document) }
            isLastNavigationLoaded = loads > 0
            if (isLastNavigationLoaded) liveDocument = document
        }

        private fun reload() {
            // a page that's the result of a form doesn't navigate on reload
            if (random.nextInt(4) == 0) log += "reload without navigation" else navigate(isReload = true)
        }

        private fun failAndRetry() {
            val live = liveDocument ?: return
            if (random.nextBoolean()) deliverSomeStarts()
            val failedSession = factory.sessions.last { it.timeOrigin == timeOrigin(live) }
            tabTranslation.translate(PAIR)
            failedSession.fail(hasAppliedUnits = true)
            log += "retry($live)"
            tabTranslation.retry()
            liveDocument = null
            val sessionsBefore = factory.sessions.size
            val documentBefore = document
            reload()
            val reloaded = document.takeIf { it != documentBefore && isLastNavigationLoaded }
            retry = Retry(sessionsBefore, reloaded)
        }

        private fun showOriginal() {
            if (random.nextBoolean()) deliverSomeStarts()
            log += "showOriginal"
            tabTranslation.showOriginal()
            liveDocument = null
            reload()
        }

        private fun endSession() {
            log += "endSession"
            tabTranslation.endSession()
            liveDocument = null
        }

        private fun reportAnOldDocument() {
            if (reportedDocuments.isNotEmpty()) report(reportedDocuments.random(random))
        }

        private fun report(document: Int) {
            deliverSomeStarts()
            log += "loaded($document)"
            reportedDocuments += document
            tabTranslation.onDocumentLoaded(timeOrigin(document), text = "")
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
            val translations = factory.sessions.drop(retry.sessionsBefore).filter { PAIR in it.translated }.map { it.timeOrigin }
            val expected = listOfNotNull(retry.reloadedDocument?.let(::timeOrigin))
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

    /** The retry should translate [reloadedDocument] and nothing else, or nothing when the reload didn't load a document. */
    private class Retry(val sessionsBefore: Int, val reloadedDocument: Int?)

    private class RecordingSessionFactory : TranslationSessionFactory {
        val sessions = mutableListOf<RecordingSession>()

        override fun create(
            timeOrigin: Double,
            isVisible: StateFlow<Boolean>,
            onOffer: (TranslationOffer) -> Unit,
            onStateChanged: (SessionState) -> Unit,
            onFailed: (TranslationFailure) -> Unit,
            onError: (TranslationError, LanguagePair) -> Unit,
        ): TranslationSession = RecordingSession(timeOrigin, onStateChanged, onFailed).also { sessions += it }
    }

    private class RecordingSession(
        val timeOrigin: Double,
        private val onStateChanged: (SessionState) -> Unit,
        private val onFailed: (TranslationFailure) -> Unit,
    ) : TranslationSession {
        val translated = mutableListOf<LanguagePair>()
        var isEnded = false

        override fun detect(text: String, content: TabContent, isBannerSuppressed: Boolean) = Unit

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
        const val SEEDS = 5_000
        val PAIR = LanguagePair("es", "en")

        fun timeOrigin(document: Int) = 1_732_634_400_000.0 + document

        fun url(document: Int) = "https://example.es/$document"
    }
}
