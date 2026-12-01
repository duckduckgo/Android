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
import com.duckduckgo.pagetranslation.impl.AttachedWebView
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

    /**
     * The tab's main frame finished loading the document whose `performance.timeOrigin` is [timeOrigin]. Report every document,
     * whether or not translation is offered for it, because each one is paired with its navigation's [onNavigationStarted]. Starts
     * a session for it, ending the previous one, and translates it straight away when a [retry] reloaded the page. A document that's
     * reported again keeps its session.
     */
    @MainThread
    fun onDocumentLoaded(timeOrigin: Double)

    /** Ends the current session, if any, and drops its results. */
    @MainThread
    fun endSession()

    /**
     * The tab started a navigation. Each navigation reports exactly one, but it can arrive after its document's session started,
     * so the first one owed to the current document's session keeps it and any other one ends it. History API navigations aren't reported.
     */
    @MainThread
    fun onNavigationStarted()

    /** While the tab is hidden, translation waits between batches. */
    @MainThread
    fun setVisible(isVisible: Boolean)

    /**
     * Translates the current document into [pair], downloading its language pack first if the user agrees. Does nothing without
     * a session or while its session isn't [SessionState.Idle].
     */
    @MainThread
    fun translate(pair: LanguagePair)

    /** Stops translating and reloads the page, because a translated page can't be restored in place. */
    @MainThread
    fun showOriginal()

    /**
     * Translates again after a failure. Translates the page as it is when nothing was written, and otherwise reloads it and
     * translates the reloaded document once its session starts, because a page that's partly translated can't be extracted again.
     * Another navigation before then drops it.
     */
    @MainThread
    fun retry()
}

@SingleIn(FragmentScope::class)
@ContributesBinding(FragmentScope::class)
class RealTabTranslation @Inject constructor(
    private val sessionFactory: TranslationSessionFactory,
    private val attachedWebView: AttachedWebView,
) : TabTranslation {
    private val isVisible = MutableStateFlow(false)
    private val _state = MutableStateFlow<SessionState>(SessionState.Idle)
    override val state: StateFlow<SessionState> = _state

    private var tabState: TabState = TabState.NoDocument(sawNavigationStart = false)

    override fun onDocumentLoaded(timeOrigin: Double) {
        val startsOwed = when (val current = tabState) {
            is TabState.Active -> if (current.timeOrigin == timeOrigin) return else current.startsOwed + 1
            is TabState.NoDocument -> if (current.sawNavigationStart) 0 else 1
            is TabState.ReloadingForRetry -> if (current.failedTimeOrigin == timeOrigin) return else if (current.sawReloadStart) 0 else 1
        }
        val retry = tabState as? TabState.ReloadingForRetry
        val active = createSession(timeOrigin, startsOwed)
        moveTo(active)
        retry?.let { translate(it.pair) }
    }

    override fun endSession() {
        moveTo(TabState.NoDocument(sawNavigationStart = false))
    }

    override fun onNavigationStarted() {
        when (val current = tabState) {
            is TabState.Active -> if (current.startsOwed > 0) current.startsOwed-- else moveTo(TabState.NoDocument(sawNavigationStart = true))
            is TabState.NoDocument -> current.sawNavigationStart = true
            is TabState.ReloadingForRetry ->
                if (current.sawReloadStart) moveTo(TabState.NoDocument(sawNavigationStart = true)) else current.sawReloadStart = true
        }
    }

    override fun setVisible(isVisible: Boolean) {
        this.isVisible.value = isVisible
    }

    override fun translate(pair: LanguagePair) {
        val active = tabState as? TabState.Active ?: return
        active.failure = null
        active.session.translate(pair)
    }

    override fun showOriginal() {
        endSession()
        attachedWebView.webView?.reload()
    }

    override fun retry() {
        val active = tabState as? TabState.Active ?: return
        val failure = active.failure ?: return
        if (!failure.hasAppliedUnits) return translate(failure.pair)

        moveTo(TabState.ReloadingForRetry(failure.pair, active.timeOrigin, sawReloadStart = false))
        attachedWebView.webView?.reload()
    }

    private fun createSession(timeOrigin: Double, startsOwed: Int): TabState.Active {
        lateinit var active: TabState.Active
        val session = sessionFactory.create(
            timeOrigin = timeOrigin,
            isVisible = isVisible,
            onStateChanged = { if (tabState === active) _state.value = it },
            onFailed = { if (tabState === active) active.failure = it },
        )
        active = TabState.Active(session, timeOrigin, startsOwed)
        return active
    }

    private fun moveTo(next: TabState) {
        (tabState as? TabState.Active)?.session?.end()
        tabState = next
        _state.value = SessionState.Idle
    }

    private sealed interface TabState {
        /** No session. [sawNavigationStart] when the next document's navigation start already arrived. */
        class NoDocument(var sawNavigationStart: Boolean) : TabState

        /** The session of the document whose `performance.timeOrigin` is [timeOrigin], still owed [startsOwed] navigation starts. */
        class Active(val session: TranslationSession, val timeOrigin: Double, var startsOwed: Int) : TabState {
            var failure: TranslationFailure? = null
        }

        /** [retry] reloaded the page and translates the reloaded document into [pair] once its session starts. */
        class ReloadingForRetry(val pair: LanguagePair, val failedTimeOrigin: Double, var sawReloadStart: Boolean) : TabState
    }
}
