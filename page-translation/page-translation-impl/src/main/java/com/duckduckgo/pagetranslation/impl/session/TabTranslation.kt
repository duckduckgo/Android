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
import com.duckduckgo.pagetranslation.api.TabContent
import com.duckduckgo.pagetranslation.impl.AttachedWebView
import com.duckduckgo.pagetranslation.impl.error.TranslationError
import com.duckduckgo.pagetranslation.impl.error.TranslationErrorPresenter
import com.duckduckgo.pagetranslation.impl.language.LanguagePair
import com.duckduckgo.pagetranslation.impl.offer.BannerOffer
import com.duckduckgo.pagetranslation.impl.offer.TranslationOffer
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

/** The translation of the document a tab shows. */
interface TabTranslation {
    /** The current document's translation, [SessionState.Idle] without one. */
    val state: StateFlow<SessionState>

    /** What the current document is offered, [TranslationOffer.Undecided] until its language is detected. */
    val offer: StateFlow<TranslationOffer>

    /**
     * The banner offer for the current document, null when the document isn't offered the banner or once translating it was
     * requested.
     */
    val bannerOffer: StateFlow<BannerOffer?>

    /**
     * The tab's main frame finished loading the document whose `performance.timeOrigin` is [timeOrigin], and [text] is a sample of
     * its visible text. Report every document, whether or not translation is offered for it, because each one is paired with its
     * navigation's [onNavigationStarted]. Starts a session for it, ending the previous one, which detects its language to decide
     * the [offer]. A document reloaded by [showOriginal] or [retry] isn't offered the banner, and one reloaded by [retry] is
     * translated straight away. A document that was already reported is ignored, even after its session ended, so a page that may
     * be translated is never extracted again.
     */
    @MainThread
    fun onDocumentLoaded(timeOrigin: Double, text: String)

    /**
     * The tab started a navigation. Each navigation reports exactly one, but it can arrive after its document was loaded, so one
     * still owed to a loaded document keeps the session and any other one ends it. History API navigations aren't reported.
     */
    @MainThread
    fun onNavigationStarted()

    /** The tab attached a new WebView, whose navigations owe nothing to the previous one's. Ends the current session. */
    @MainThread
    fun onWebViewAttached()

    /** Ends the current session, if any, and drops its results. */
    @MainThread
    fun endSession()

    /**
     * While the tab is hidden, translation waits between batches. Only a web page can be translated, so content that replaces
     * it, such as an error page, a PDF or Duck.ai, ends the session, and a document loaded while the tab shows it isn't offered.
     */
    @MainThread
    fun onTabStateChanged(isVisible: Boolean, content: TabContent)

    /**
     * Translates the current document into [pair], downloading its language pack first if the user agrees. Does nothing without
     * a session or while its session isn't [SessionState.Idle].
     */
    @MainThread
    fun translate(pair: LanguagePair)

    /**
     * Stops translating and reloads the page, because a translated page can't be restored in place. The session stays until the
     * reload's navigation starts, so a canceled reload leaves the page as it was.
     */
    @MainThread
    fun showOriginal()

    /**
     * Translates again after a failure. Translates the page as it is when nothing was written, and otherwise reloads it and
     * translates the reloaded document once it's loaded at the same URL, because a page that's partly translated can't be
     * extracted again. Another navigation before then drops it.
     */
    @MainThread
    fun retry()
}

@SingleIn(FragmentScope::class)
@ContributesBinding(FragmentScope::class)
class RealTabTranslation @Inject constructor(
    private val sessionFactory: TranslationSessionFactory,
    private val attachedWebView: AttachedWebView,
    private val errors: TranslationErrorPresenter,
) : TabTranslation {
    private val isVisible = MutableStateFlow(false)
    private var content = TabContent.WebPage
    private val _state = MutableStateFlow<SessionState>(SessionState.Idle)
    override val state: StateFlow<SessionState> = _state
    private val _offer = MutableStateFlow<TranslationOffer>(TranslationOffer.Undecided)
    override val offer: StateFlow<TranslationOffer> = _offer
    private val _bannerOffer = MutableStateFlow<BannerOffer?>(null)
    override val bannerOffer: StateFlow<BannerOffer?> = _bannerOffer

    private var tabState: TabState = TabState.NoDocument

    // a navigation start carries no document, so starts and documents are paired by counting: a document that loaded before
    // its start expects that late start, which doesn't end its session, and any other start waits for the document it leads to
    private var expectedLateStarts = 0
    private var startsAwaitingDocument = 0

    // a timeOrigin is unique to its document, so reporting one again can only be a repeated or late report
    private val reportedTimeOrigins = mutableSetOf<Double>()

    private var documentCount = 0L

    override fun onDocumentLoaded(timeOrigin: Double, text: String) {
        if (!reportedTimeOrigins.add(timeOrigin)) return

        if (startsAwaitingDocument > 0) startsAwaitingDocument = 0 else expectedLateStarts++
        val reload = when (val current = tabState) {
            is TabState.Active -> current.pendingReload
            is TabState.Reloading -> current.reload
            TabState.NoDocument -> null
        }
        val isReloaded = reload?.url != null && reload.url == attachedWebView.webView?.url
        val active = createSession(timeOrigin)
        moveTo(active)
        active.session.detect(text, content, isBannerSuppressed = isReloaded)
        if (isReloaded) reload?.retryPair?.let(::translate)
    }

    override fun onNavigationStarted() {
        if (expectedLateStarts > 0) {
            expectedLateStarts--
            return
        }

        startsAwaitingDocument++
        val reload = (tabState as? TabState.Active)?.pendingReload
        moveTo(if (reload != null) TabState.Reloading(reload) else TabState.NoDocument)
    }

    override fun onWebViewAttached() {
        moveTo(TabState.NoDocument)
        expectedLateStarts = 0
        startsAwaitingDocument = 0
        reportedTimeOrigins.clear()
    }

    override fun endSession() {
        moveTo(TabState.NoDocument)
    }

    override fun onTabStateChanged(isVisible: Boolean, content: TabContent) {
        this.isVisible.value = isVisible
        this.content = content
        errors.onTabStateChanged(isVisible)
        if (content != TabContent.WebPage) endSession()
    }

    override fun translate(pair: LanguagePair) {
        val active = tabState as? TabState.Active ?: return
        active.failure = null
        active.isTranslationRequested = true
        publishOffer()
        active.session.translate(pair)
    }

    override fun showOriginal() {
        // a reload can be canceled, such as by the page's beforeunload prompt, so the session stays until a navigation starts
        val webView = attachedWebView.webView
        (tabState as? TabState.Active)?.let {
            it.stop()
            it.pendingReload = PendingReload(webView?.url, retryPair = null)
        }
        webView?.reload()
    }

    override fun retry() {
        val active = tabState as? TabState.Active ?: return
        val failure = active.failure ?: return
        if (!failure.hasAppliedUnits) return translate(failure.pair)

        val webView = attachedWebView.webView
        active.stop()
        active.pendingReload = PendingReload(webView?.url, retryPair = failure.pair)
        webView?.reload()
    }

    private fun createSession(timeOrigin: Double): TabState.Active {
        lateinit var active: TabState.Active
        val session = sessionFactory.create(
            timeOrigin = timeOrigin,
            isVisible = isVisible,
            onOffer = {
                if (tabState === active && !active.isStopped) {
                    active.offer = it
                    publishOffer()
                }
            },
            onStateChanged = { if (tabState === active && !active.isStopped) _state.value = it },
            onFailed = { if (tabState === active && !active.isStopped) showFailure(it, active) },
            onError = { error, pair -> if (tabState === active && !active.isStopped) showError(error, pair, active) },
        )
        active = TabState.Active(session, document = ++documentCount)
        return active
    }

    private fun showFailure(failure: TranslationFailure, raisedBy: TabState.Active) {
        raisedBy.failure = failure
        val error = if (failure.hasAppliedUnits) TranslationError.PARTLY_TRANSLATED else TranslationError.TRANSLATION_FAILED
        errors.show(error) { if (tabState === raisedBy && !raisedBy.isStopped) retry() }
    }

    // a retry acts on the document that raised the error, never on whichever one the tab shows by the time it's tapped
    private fun showError(error: TranslationError, pair: LanguagePair, raisedBy: TabState.Active) {
        val retry = {
            if (tabState === raisedBy && !raisedBy.isStopped) translate(pair)
        }
        errors.show(error, retry.takeIf { error == TranslationError.DOWNLOAD_FAILED })
    }

    private fun moveTo(next: TabState) {
        (tabState as? TabState.Active)?.session?.end()
        errors.dismiss()
        tabState = next
        _state.value = SessionState.Idle
        publishOffer()
    }

    private fun publishOffer() {
        val active = tabState as? TabState.Active
        _offer.value = active?.offer ?: TranslationOffer.Undecided
        _bannerOffer.value = active?.bannerOffer()
    }

    private sealed interface TabState {
        data object NoDocument : TabState

        /**
         * [document] identifies the page load to the banner. [pendingReload] is set once [showOriginal] or [retry] reloaded the
         * page, until the reload's navigation starts.
         */
        class Active(val session: TranslationSession, val document: Long) : TabState {
            var offer: TranslationOffer = TranslationOffer.Undecided
            var isTranslationRequested = false
            var failure: TranslationFailure? = null
            var pendingReload: PendingReload? = null

            fun bannerOffer(): BannerOffer? = (offer as? TranslationOffer.Translate)
                ?.takeIf { it.withBanner && !isTranslationRequested }
                ?.let { BannerOffer(it.pair, document) }

            /** The session stopped translating for a reload but stays the tab's until the reload's navigation starts. */
            var isStopped = false
                private set

            fun stop() {
                session.end()
                isStopped = true
            }
        }

        /** The [reload] started, and the reloaded document gets no banner and is translated for a retry once it's loaded. */
        class Reloading(val reload: PendingReload) : TabState
    }

    /** A reload of the page at [url], for Show Original, or for a retry that translates the reloaded document into [retryPair]. */
    private class PendingReload(val url: String?, val retryPair: LanguagePair?)
}
