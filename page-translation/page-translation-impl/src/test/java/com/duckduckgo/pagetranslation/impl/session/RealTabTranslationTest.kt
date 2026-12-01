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
import com.duckduckgo.pagetranslation.impl.session.SessionState.Idle
import com.duckduckgo.pagetranslation.impl.session.SessionState.Translated
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify

class RealTabTranslationTest {
    private val sessionFactory = FakeTranslationSessionFactory()
    private val webView: WebView = mock()
    private val attachedWebView = AttachedWebView().also { it.attach(webView) }
    private val tabTranslation = RealTabTranslation(sessionFactory, attachedWebView)

    private val session: FakeTranslationSession
        get() = sessionFactory.sessions.last()

    @Test
    fun startASessionForTheDocument() {
        tabTranslation.startSession(TIME_ORIGIN, URL)

        assertEquals(listOf(TIME_ORIGIN), sessionFactory.sessions.map { it.timeOrigin })
    }

    @Test
    fun endThePreviousSessionWhenANewOneStarts() {
        tabTranslation.startSession(TIME_ORIGIN, URL)
        tabTranslation.translate(PAIR)

        tabTranslation.startSession(TIME_ORIGIN + 1, URL)

        assertEquals(listOf(true, false), sessionFactory.sessions.map { it.isEnded })
        assertEquals(Idle, tabTranslation.state.value)
    }

    @Test
    fun endTheSessionAndResetTheStateToIdle() {
        tabTranslation.startSession(TIME_ORIGIN, URL)
        tabTranslation.translate(PAIR)

        tabTranslation.endSession()

        assertTrue(session.isEnded)
        assertEquals(Idle, tabTranslation.state.value)
    }

    @Test
    fun translateTheCurrentDocument() {
        tabTranslation.startSession(TIME_ORIGIN, URL)
        tabTranslation.startSession(TIME_ORIGIN + 1, URL)

        tabTranslation.translate(PAIR)

        assertEquals(listOf(emptyList(), listOf(PAIR)), sessionFactory.sessions.map { it.translated })
        assertEquals(Translated, tabTranslation.state.value)
    }

    @Test
    fun doNothingWithoutASession() {
        tabTranslation.translate(PAIR)
        tabTranslation.startSession(TIME_ORIGIN, URL)

        assertEquals(emptyList<LanguagePair>(), session.translated)
        assertEquals(Idle, tabTranslation.state.value)
    }

    @Test
    fun tellTheSessionWhetherTheTabIsVisible() {
        tabTranslation.setVisible(true)
        tabTranslation.startSession(TIME_ORIGIN, URL)

        assertTrue(session.isVisible.value)
        tabTranslation.setVisible(false)
        assertFalse(session.isVisible.value)
    }

    @Test
    fun keepTheSessionWhenItsDocumentIsReportedAgain() {
        tabTranslation.startSession(TIME_ORIGIN, URL)
        tabTranslation.translate(PAIR)

        tabTranslation.startSession(TIME_ORIGIN, URL)

        assertEquals(1, sessionFactory.sessions.size)
        assertFalse(session.isEnded)
        assertEquals(Translated, tabTranslation.state.value)
    }

    @Test
    fun keepTheSessionWhenItsPageStartsWithoutTheFragmentItWasDetectedWith() {
        tabTranslation.startSession(TIME_ORIGIN, "$URL#section")

        tabTranslation.onNavigationStarted(URL)

        assertFalse(session.isEnded)
    }

    @Test
    fun endTheSessionWhenAnotherPageStarts() {
        tabTranslation.startSession(TIME_ORIGIN, URL)
        tabTranslation.translate(PAIR)

        tabTranslation.onNavigationStarted(OTHER_URL)

        assertTrue(session.isEnded)
        assertEquals(Idle, tabTranslation.state.value)
    }

    @Test
    fun keepTheSessionWhenItsOwnPageStartsLate() {
        tabTranslation.startSession(TIME_ORIGIN, URL)

        tabTranslation.onNavigationStarted(URL)

        assertFalse(session.isEnded)
    }

    @Test
    fun endTheSessionWhenItsPageLoadsAgainAfterTranslatingStarted() {
        tabTranslation.startSession(TIME_ORIGIN, URL)
        tabTranslation.translate(PAIR)

        tabTranslation.onNavigationStarted(URL)

        assertTrue(session.isEnded)
        assertEquals(Idle, tabTranslation.state.value)
    }

    @Test
    fun endTheSessionAndReloadOnShowOriginal() {
        tabTranslation.startSession(TIME_ORIGIN, URL)
        tabTranslation.translate(PAIR)

        tabTranslation.showOriginal()

        assertTrue(session.isEnded)
        assertEquals(Idle, tabTranslation.state.value)
        verify(webView).reload()
    }

    @Test
    fun retryOnThePageAsItIsWhenTheViewportFailedWithNothingWritten() {
        tabTranslation.startSession(TIME_ORIGIN, URL)
        session.fail(PAIR, hasAppliedUnits = false)

        tabTranslation.retry()

        assertEquals(listOf(PAIR), session.translated)
        verify(webView, never()).reload()
    }

    @Test
    fun reloadAndTranslateTheReloadedPageWhenTheViewportFailedAfterWritingSomeUnits() {
        tabTranslation.startSession(TIME_ORIGIN, URL)
        session.fail(PAIR, hasAppliedUnits = true)

        tabTranslation.retry()
        verify(webView).reload()
        tabTranslation.onNavigationStarted(URL)
        tabTranslation.startSession(TIME_ORIGIN + 1, URL)

        assertEquals(listOf(emptyList(), listOf(PAIR)), sessionFactory.sessions.map { it.translated })
    }

    @Test
    fun dropTheRetryWhenAnotherPageLoadsBeforeTheReloadedOne() {
        tabTranslation.startSession(TIME_ORIGIN, URL)
        session.fail(PAIR, hasAppliedUnits = true)
        tabTranslation.retry()

        tabTranslation.onNavigationStarted(OTHER_URL)
        tabTranslation.startSession(TIME_ORIGIN + 1, OTHER_URL)
        tabTranslation.startSession(TIME_ORIGIN + 2, URL)

        assertEquals(listOf(emptyList<LanguagePair>(), emptyList(), emptyList()), sessionFactory.sessions.map { it.translated })
    }

    @Test
    fun dropTheRetryWhenAnotherPageStartsWithoutASession() {
        tabTranslation.startSession(TIME_ORIGIN, URL)
        session.fail(PAIR, hasAppliedUnits = true)
        tabTranslation.retry()

        tabTranslation.onNavigationStarted(OTHER_URL)
        tabTranslation.onNavigationStarted(URL)
        tabTranslation.startSession(TIME_ORIGIN + 1, URL)

        assertEquals(emptyList<LanguagePair>(), session.translated)
    }

    @Test
    fun doNothingOnRetryWithoutAFailure() {
        tabTranslation.startSession(TIME_ORIGIN, URL)

        tabTranslation.retry()

        assertEquals(emptyList<LanguagePair>(), session.translated)
        verify(webView, never()).reload()
    }

    private class FakeTranslationSessionFactory : TranslationSessionFactory {
        val sessions = mutableListOf<FakeTranslationSession>()

        override fun create(
            timeOrigin: Double,
            isVisible: StateFlow<Boolean>,
            onStateChanged: (SessionState) -> Unit,
            onFailed: (TranslationFailure) -> Unit,
        ): TranslationSession = FakeTranslationSession(timeOrigin, isVisible, onStateChanged, onFailed).also { sessions += it }
    }

    private class FakeTranslationSession(
        val timeOrigin: Double,
        val isVisible: StateFlow<Boolean>,
        private val onStateChanged: (SessionState) -> Unit,
        private val onFailed: (TranslationFailure) -> Unit,
    ) : TranslationSession {
        val translated = mutableListOf<LanguagePair>()
        var isEnded = false

        override fun translate(pair: LanguagePair) {
            translated += pair
            onStateChanged(Translated)
        }

        override fun end() {
            isEnded = true
        }

        fun fail(pair: LanguagePair, hasAppliedUnits: Boolean) {
            onFailed(TranslationFailure(pair, hasAppliedUnits))
            onStateChanged(if (hasAppliedUnits) Translated else Idle)
        }
    }

    private companion object {
        val PAIR = LanguagePair("es", "en")
        const val TIME_ORIGIN = 1732634400123.456
        const val URL = "https://example.es/"
        const val OTHER_URL = "https://example.es/other"
    }
}
