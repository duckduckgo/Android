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
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.di.scopes.FragmentScope
import com.duckduckgo.pagetranslation.api.TabContent
import com.duckduckgo.pagetranslation.impl.AttachedWebView
import com.duckduckgo.pagetranslation.impl.error.TranslationError
import com.duckduckgo.pagetranslation.impl.error.TranslationErrorPresenter
import com.duckduckgo.pagetranslation.impl.language.LanguagePair
import com.duckduckgo.pagetranslation.impl.offer.BannerOffer
import com.duckduckgo.pagetranslation.impl.offer.TranslationOffer
import com.duckduckgo.pagetranslation.impl.pixels.PageTranslationPixels
import com.duckduckgo.pagetranslation.impl.pixels.TranslationEntry
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import javax.inject.Inject

/** The translation of the document a tab shows. */
interface TabTranslation {
    /** The current document's translation, [SessionState.Idle] without one. */
    val state: StateFlow<SessionState>

    val unseenTranslation: StateFlow<Long?>

    /** The current document's translation started from loading again a page the tab translated, so the banner doesn't show it. */
    val isSilent: StateFlow<Boolean>

    @MainThread
    fun acknowledgeTranslation(id: Long)

    @MainThread
    fun isCurrentBannerOffer(offer: BannerOffer): Boolean

    /** The user let the banner of [offer] go by without translating, so the rest of its site gets no banner in this tab. */
    @MainThread
    fun onBannerDeclined(offer: BannerOffer)

    /**
     * The page changed its URL without loading a new document. A new history entry is a new page, which is translatable again
     * once the previous one was translated, while a URL that replaced the current entry keeps the page and its translation.
     */
    @MainThread
    fun onSameDocumentNavigation(url: String)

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
     * the [offer]. A document reloaded by [showOriginal] isn't offered the banner. A document that was already reported is
     * ignored, even after its session ended, so a page that may be translated is never extracted again. A document whose URL
     * this tab translated before is translated again into the same pair, without the banner.
     */
    @MainThread
    fun onDocumentLoaded(timeOrigin: Double, text: String)

    /**
     * The tab started a navigation. Each navigation reports exactly one, but it can arrive after its document was loaded, so one
     * still owed to a loaded document keeps the session and any other one ends it. History API navigations aren't reported.
     */
    @MainThread
    fun onNavigationStarted()

    /** The tab [tabId] attached a new WebView, whose navigations owe nothing to the previous one's. Ends the current session. */
    @MainThread
    fun onWebViewAttached(tabId: String)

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
    fun translate(pair: LanguagePair, entry: TranslationEntry = TranslationEntry.Menu)

    /**
     * Stops translating and reloads the page, because a translated page can't be restored in place. The session stays until the
     * reload's navigation starts, so a canceled reload leaves the page as it was.
     */
    @MainThread
    fun showOriginal()

    /**
     * Translates again after a failure: the whole page when nothing was written, and otherwise the rest of it, from the batch
     * that failed.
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
    private val pixels: PageTranslationPixels,
    private val declinedSites: DeclinedBannerSites,
    private val browserMode: BrowserMode,
) : TabTranslation {
    private val isVisible = MutableStateFlow(false)
    private var content = TabContent.WebPage
    private val _state = MutableStateFlow<SessionState>(SessionState.Idle)
    override val state: StateFlow<SessionState> = _state
    private val _unseenTranslation = MutableStateFlow<Long?>(null)
    override val unseenTranslation: StateFlow<Long?> = _unseenTranslation
    private var translationCount = 0L
    private val _isSilent = MutableStateFlow(false)
    override val isSilent: StateFlow<Boolean> = _isSilent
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

    // WebView reloads a page the tab goes back to, so it is translated again from what the tab translated it into
    private val translatedUrls = mutableMapOf<String, LanguagePair>()
    private var tabId: String? = null

    override fun acknowledgeTranslation(id: Long) {
        _unseenTranslation.compareAndSet(id, null)
    }

    override fun isCurrentBannerOffer(offer: BannerOffer): Boolean =
        bannerOffer.value == offer && (tabState as? TabState.Active)?.url.withoutFragment() == attachedWebView.webView?.url.withoutFragment()

    override fun onBannerDeclined(offer: BannerOffer) {
        val active = tabState as? TabState.Active ?: return
        val tabId = tabId ?: return
        if (active.document == offer.document) declinedSites[tabId] = active.site
    }

    override fun onSameDocumentNavigation(url: String) {
        val active = tabState as? TabState.Active ?: return
        if (active.url == url) return
        val isFragmentOnly = active.url.withoutFragment() == url.withoutFragment()
        val previousUrl = active.url
        active.url = url
        // replaceState keeps the history entry, such as a redirect that can come long after the page loaded, so it's the same page
        val historyIndex = currentHistoryIndex()
        val isSamePage = active.historyIndex != null && active.historyIndex == historyIndex
        if (isFragmentOnly || !active.isTranslationRequested || active.isStopped || isSamePage) {
            active.historyIndex = historyIndex
            if (!isFragmentOnly && !isSamePage) active.restoredPair = null
            if (isSamePage && !isFragmentOnly && active.isTranslationRequested) moveTranslatedUrl(from = previousUrl, to = url)
            if (!isFragmentOnly) publishOffer()
            return
        }

        val replacement = createSession(active.timeOrigin, url)
        replacement.offer = active.offer
        replacement.isBannerSuppressed = true
        moveTo(replacement)
    }

    override fun onDocumentLoaded(timeOrigin: Double, text: String) {
        if (!reportedTimeOrigins.add(timeOrigin)) return

        if (startsAwaitingDocument > 0) startsAwaitingDocument = 0 else expectedLateStarts++
        val reload = when (val current = tabState) {
            is TabState.Active -> current.pendingReload
            is TabState.Reloading -> current.reload
            TabState.NoDocument -> null
        }
        val url = attachedWebView.webView?.url
        val isReloaded = reload?.url != null && reload.url == url
        val active = createSession(timeOrigin, url)
        if (reload == null) active.restoredPair = url.withoutFragment()?.let { translatedUrls[it] }
        tabId?.let { if (declinedSites[it] != active.site) declinedSites[it] = null }
        moveTo(active)
        active.session.detect(text, content, isBannerSuppressed = isReloaded)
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

    override fun onWebViewAttached(tabId: String) {
        this.tabId = tabId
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

    override fun translate(pair: LanguagePair, entry: TranslationEntry) {
        val active = tabState as? TabState.Active ?: return
        active.failure = null
        active.isTranslationRequested = true
        active.pair = pair
        val isRevisit = entry == TranslationEntry.Revisit
        _isSilent.value = isRevisit
        // translating automatically isn't the user accepting the banner, so a site they declined stays declined
        if (!isRevisit) tabId?.let { declinedSites[it] = null }
        publishOffer()
        active.session.translate(pair, entry) {
            if (tabState === active && !active.isStopped) {
                active.isTranslationRequested = false
                active.pair = null
                _isSilent.value = false
                publishOffer()
            }
        }
    }

    override fun showOriginal() {
        // a reload can be canceled, such as by the page's beforeunload prompt, so the session stays until a navigation starts
        val webView = attachedWebView.webView
        (tabState as? TabState.Active)?.let {
            translatedUrls.keys.removeAll(setOf(it.url.withoutFragment(), webView?.url.withoutFragment()))
            it.stop()
            it.pendingReload = PendingReload(webView?.url)
        }
        if (webView != null) {
            pixels.showOriginal()
            webView.reload()
        }
    }

    override fun retry() {
        val active = tabState as? TabState.Active ?: return
        val failure = active.failure ?: return
        translate(failure.pair, TranslationEntry.Retry)
    }

    private fun createSession(timeOrigin: Double, url: String?): TabState.Active {
        lateinit var active: TabState.Active
        val session = sessionFactory.create(
            timeOrigin = timeOrigin,
            cachePartition = "${browserMode.name}:${siteOf(url)}",
            isVisible = isVisible,
            onOffer = {
                if (tabState === active && !active.isStopped) {
                    active.offer = it
                    val restored = active.restoredPair
                    if (restored != null && (it as? TranslationOffer.Translate)?.pair == restored) {
                        translate(restored, TranslationEntry.Revisit)
                    } else {
                        publishOffer()
                    }
                }
            },
            onStateChanged = {
                if (tabState === active && !active.isStopped) {
                    if (_state.value != it) {
                        _unseenTranslation.value = when (it) {
                            SessionState.Translated, SessionState.PartlyTranslated -> ++translationCount
                            else -> null
                        }
                    }
                    _state.value = it
                    val pair = active.pair
                    // the WebView's URL can already be the next page's once a load starts, while active.url follows replaceState
                    val url = active.url.withoutFragment()
                    if (pair != null && url != null && it != SessionState.Idle && it !is SessionState.Downloading) {
                        translatedUrls[url] = pair
                    }
                }
            },
            onFailed = { if (tabState === active && !active.isStopped) showFailure(it, active) },
            onError = { error, pair -> if (tabState === active && !active.isStopped) showError(error, pair, active) },
        )
        active = TabState.Active(session, document = ++documentCount, timeOrigin, url, currentHistoryIndex())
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
            if (tabState === raisedBy && !raisedBy.isStopped) translate(pair, TranslationEntry.Retry)
        }
        errors.show(error, retry.takeIf { error == TranslationError.DOWNLOAD_FAILED })
    }

    private fun moveTo(next: TabState) {
        (tabState as? TabState.Active)?.session?.end()
        errors.dismiss()
        tabState = next
        _state.value = SessionState.Idle
        _unseenTranslation.value = null
        _isSilent.value = false
        publishOffer()
    }

    private fun publishOffer() {
        val active = tabState as? TabState.Active
        _offer.value = active?.offer ?: TranslationOffer.Undecided
        _bannerOffer.value = active?.takeUnless { isDeclined(it.site) }?.bannerOffer()
    }

    private fun isDeclined(site: String?): Boolean {
        val tabId = tabId ?: return false
        return site != null && declinedSites[tabId] == site
    }

    private fun moveTranslatedUrl(from: String?, to: String) {
        val pair = from.withoutFragment()?.let(translatedUrls::remove) ?: return
        translatedUrls[to.substringBefore('#')] = pair
    }

    private fun currentHistoryIndex(): Int? = attachedWebView.webView?.copyBackForwardList()?.currentIndex

    private fun String?.withoutFragment(): String? = this?.substringBefore('#')

    private sealed interface TabState {
        data object NoDocument : TabState

        /**
         * [document] identifies the page load to the banner. [pendingReload] is set once [showOriginal] reloaded the
         * page, until the reload's navigation starts.
         */
        class Active(
            val session: TranslationSession,
            val document: Long,
            val timeOrigin: Double,
            var url: String?,
            var historyIndex: Int?,
        ) : TabState {
            val site = siteOf(url)
            var isBannerSuppressed = false
            var offer: TranslationOffer = TranslationOffer.Undecided
            var isTranslationRequested = false
            var pair: LanguagePair? = null
            var restoredPair: LanguagePair? = null
            var failure: TranslationFailure? = null
            var pendingReload: PendingReload? = null

            fun bannerOffer(): BannerOffer? = (offer as? TranslationOffer.Translate)
                ?.takeIf { it.withBanner && !isTranslationRequested && !isBannerSuppressed }
                ?.let { BannerOffer(it.pair, document) }

            /** The session stopped translating for a reload but stays the tab's until the reload's navigation starts. */
            var isStopped = false
                private set

            fun stop() {
                session.end()
                isStopped = true
            }
        }

        /** The [reload] started, and the reloaded document gets no banner. */
        class Reloading(val reload: PendingReload) : TabState
    }

    /** A reload of the page at [url] for Show Original. */
    private class PendingReload(val url: String?)
}

private fun siteOf(url: String?): String? = url?.toHttpUrlOrNull()?.let { it.topPrivateDomain() ?: it.host }
