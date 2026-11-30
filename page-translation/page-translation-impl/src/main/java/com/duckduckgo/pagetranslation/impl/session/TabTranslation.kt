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
import com.duckduckgo.di.scopes.FragmentScope
import com.duckduckgo.pagetranslation.impl.language.LanguagePair
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

/** The translation of the document a tab shows. */
interface TabTranslation {
    /** The current document's translation, [SessionState.Idle] without one. */
    val state: StateFlow<SessionState>

    /** Starts a session for the document whose `performance.timeOrigin` is [timeOrigin], ending the previous one. */
    @MainThread
    fun startSession(timeOrigin: Double)

    /** Ends the current session, if any, and drops its results. */
    @MainThread
    fun endSession()

    /** While the tab is hidden, translation waits between batches. */
    @MainThread
    fun setVisible(isVisible: Boolean)

    /**
     * Translates the current document into [pair], or asks to download its language pack first when it isn't installed. Does
     * nothing without a session or while its session isn't [SessionState.Idle].
     */
    @MainThread
    fun translate(pair: LanguagePair)

    /** Downloads the language pack for [pair], which the user agreed to, then translates the current document. */
    @MainThread
    fun downloadAndTranslate(pair: LanguagePair)
}

@SingleIn(FragmentScope::class)
@ContributesBinding(FragmentScope::class)
class RealTabTranslation @Inject constructor(
    private val sessionFactory: TranslationSessionFactory,
) : TabTranslation {
    private val isVisible = MutableStateFlow(false)
    private val _state = MutableStateFlow<SessionState>(SessionState.Idle)
    override val state: StateFlow<SessionState> = _state

    private var session: TranslationSession? = null

    override fun startSession(timeOrigin: Double) {
        endSession()
        session = sessionFactory.create(timeOrigin, isVisible) { _state.value = it }
    }

    override fun endSession() {
        session?.end()
        session = null
        _state.value = SessionState.Idle
    }

    override fun setVisible(isVisible: Boolean) {
        this.isVisible.value = isVisible
    }

    override fun translate(pair: LanguagePair) {
        session?.translate(pair)
    }

    override fun downloadAndTranslate(pair: LanguagePair) {
        session?.downloadAndTranslate(pair)
    }
}
