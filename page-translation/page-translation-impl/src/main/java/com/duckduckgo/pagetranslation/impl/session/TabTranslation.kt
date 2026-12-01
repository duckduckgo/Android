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
     * Starts a session for the document at [url] whose `performance.timeOrigin` is [timeOrigin], ending the previous one. Translates
     * it straight away when a [retry] reloaded that page. Does nothing for the document the current session already belongs to,
     * because the page can report it more than once.
     */
    @MainThread
    fun startSession(timeOrigin: Double, url: String)

    /** Ends the current session, if any, and drops its results. */
    @MainThread
    fun endSession()

    /**
     * The tab started navigating to [url]. Ends the session when [url] isn't its document's, or when it is but translating
     * already started, such as on a reload, and drops a [retry] waiting for another page. A late report of the session's own
     * navigation, before anything was translated, keeps it. History API navigations aren't reported.
     */
    @MainThread
    fun onNavigationStarted(url: String?)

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
     * Translates again after a batch failed. Translates the page as it is when nothing was written, and otherwise reloads it
     * and translates the reloaded page once its session starts, because a page that's partly translated can't be extracted again.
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

    private var session: TranslationSession? = null
    private var document: Document? = null
    private var failure: TranslationFailure? = null
    private var retryAfterReload: PendingRetry? = null

    override fun startSession(timeOrigin: Double, url: String) {
        if (session != null && document?.timeOrigin == timeOrigin) return

        val retry = retryAfterReload?.takeIf { it.url.removeFragment() == url.removeFragment() }
        endSession()
        session = sessionFactory.create(
            timeOrigin = timeOrigin,
            isVisible = isVisible,
            onStateChanged = { _state.value = it },
            onFailed = { failure = it },
        )
        document = Document(timeOrigin, url)
        retry?.let { translate(it.pair) }
    }

    override fun endSession() {
        session?.end()
        session = null
        document = null
        failure = null
        retryAfterReload = null
        _state.value = SessionState.Idle
    }

    override fun onNavigationStarted(url: String?) {
        val page = url?.removeFragment()
        if (retryAfterReload?.url?.removeFragment() != page) retryAfterReload = null

        // a late start comes right after its document is detected, so it can't follow a tap on Translate
        val isNewDocument = document?.url?.removeFragment() != page || _state.value != SessionState.Idle
        if (session != null && isNewDocument) endSession()
    }

    override fun setVisible(isVisible: Boolean) {
        this.isVisible.value = isVisible
    }

    override fun translate(pair: LanguagePair) {
        failure = null
        session?.translate(pair)
    }

    override fun showOriginal() {
        endSession()
        attachedWebView.webView?.reload()
    }

    override fun retry() {
        val failure = failure ?: return
        if (!failure.hasAppliedUnits) {
            translate(failure.pair)
            return
        }

        val url = document?.url ?: return
        endSession()
        retryAfterReload = PendingRetry(url, failure.pair)
        attachedWebView.webView?.reload()
    }

    private fun String.removeFragment() = substringBefore('#')

    private class Document(val timeOrigin: Double, val url: String)

    private class PendingRetry(val url: String, val pair: LanguagePair)
}
