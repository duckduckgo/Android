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

import android.webkit.WebBackForwardList
import android.webkit.WebView
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.pagetranslation.api.TabContent
import com.duckduckgo.pagetranslation.impl.AttachedWebView
import com.duckduckgo.pagetranslation.impl.error.TranslationError
import com.duckduckgo.pagetranslation.impl.error.TranslationErrorPresenter
import com.duckduckgo.pagetranslation.impl.language.LanguagePair
import com.duckduckgo.pagetranslation.impl.menu.RealTabMenus
import com.duckduckgo.pagetranslation.impl.menu.RealTranslationMenuViewStateResolver
import com.duckduckgo.pagetranslation.impl.menu.TabMenu
import com.duckduckgo.pagetranslation.impl.menu.TranslationMenuViewState
import com.duckduckgo.pagetranslation.impl.offer.TranslationOffer
import com.duckduckgo.pagetranslation.impl.pixels.PageTranslationPixels
import com.duckduckgo.pagetranslation.impl.pixels.TranslationEntry
import com.duckduckgo.pagetranslation.impl.pixels.verifyCountAndDaily
import com.duckduckgo.pagetranslation.impl.session.SessionState.Idle
import com.duckduckgo.pagetranslation.impl.session.SessionState.Translated
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.clearInvocations
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
class RealTabTranslationTest {
    private val sessionFactory = FakeTranslationSessionFactory()
    private val webView: WebView = mock { on { url } doReturn URL }
    private val attachedWebView = AttachedWebView().also { it.attach(webView) }
    private val errors: TranslationErrorPresenter = mock()
    private val pixel: Pixel = mock()
    private val declinedSites = FakeDeclinedBannerSites()
    private val tabTranslation = newTabTranslation()

    private fun newTabTranslation() = RealTabTranslation(
        sessionFactory,
        attachedWebView,
        errors,
        PageTranslationPixels(pixel),
        declinedSites,
        BrowserMode.REGULAR,
    )
        .also { it.onWebViewAttached(TAB) }

    private val session: FakeTranslationSession
        get() = sessionFactory.sessions.last()

    private fun FakeTranslationSessionFactory.translatedPairs() = sessions.map { it.translated }

    @Test
    fun historyUrlChangeMakesThePageTranslatableAgainWithNoDotOrBanner() {
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        session.offer(BANNER_OFFER)
        tabTranslation.translate(PAIR)
        val oldSession = session
        val firstNotice = checkNotNull(tabTranslation.unseenTranslation.value)

        tabTranslation.onSameDocumentNavigation(URL)
        assertEquals(Translated, tabTranslation.state.value)

        tabTranslation.onSameDocumentNavigation(OTHER_URL)
        assertTrue(oldSession.isEnded)
        assertEquals(Idle, tabTranslation.state.value)
        assertEquals(BANNER_OFFER, tabTranslation.offer.value)
        assertNull(tabTranslation.bannerOffer.value)
        assertNull(tabTranslation.unseenTranslation.value)

        tabTranslation.translate(PAIR)
        tabTranslation.acknowledgeTranslation(firstNotice)
        assertEquals(Translated, tabTranslation.state.value)
        assertTrue(tabTranslation.unseenTranslation.value != null)
    }

    @Test
    fun aUrlThatReplacesTheHistoryEntryKeepsTranslatingThePage() {
        val loaded = historyAt(1)
        whenever(webView.copyBackForwardList()).thenReturn(loaded)
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        session.offer(BANNER_OFFER)
        session.stateOnTranslate = SessionState.Translating(progress = 0.1f)
        tabTranslation.translate(PAIR)
        val translating = session

        tabTranslation.onSameDocumentNavigation(OTHER_URL)

        assertFalse(translating.isEnded)
        assertEquals(translating, session)
        assertEquals(SessionState.Translating(progress = 0.1f), tabTranslation.state.value)
    }

    @Test
    fun aUrlThatReplacesTheEntryAPagePushedBeforeTranslatingKeepsTranslating() {
        val loaded = historyAt(1)
        val pushed = historyAt(2)
        whenever(webView.copyBackForwardList()).thenReturn(loaded)
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        session.offer(BANNER_OFFER)
        whenever(webView.copyBackForwardList()).thenReturn(pushed)
        tabTranslation.onSameDocumentNavigation(OTHER_URL)
        session.stateOnTranslate = SessionState.Translating(progress = 0.1f)
        tabTranslation.translate(PAIR)
        val translating = session

        tabTranslation.onSameDocumentNavigation("https://example.es/third")

        assertFalse(translating.isEnded)
        assertEquals(translating, session)
    }

    @Test
    fun goingBackToATranslatedPageThatReplacedItsUrlTranslatesItAgain() {
        val loaded = historyAt(1)
        whenever(webView.copyBackForwardList()).thenReturn(loaded)
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        session.offer(BANNER_OFFER)
        tabTranslation.translate(PAIR)
        whenever(webView.url).thenReturn(OTHER_URL)
        tabTranslation.onSameDocumentNavigation(OTHER_URL)
        whenever(webView.url).thenReturn("https://example.es/third")
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(SECOND, SAMPLE)
        whenever(webView.url).thenReturn(OTHER_URL)
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(THIRD, SAMPLE)

        session.offer(BANNER_OFFER)

        assertEquals(listOf(PAIR), session.translated)
    }

    @Test
    fun aUrlInANewHistoryEntryStartsANewPageEvenWhileTranslating() {
        val loaded = historyAt(1)
        whenever(webView.copyBackForwardList()).thenReturn(loaded)
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        session.offer(BANNER_OFFER)
        session.stateOnTranslate = SessionState.Translating(progress = 0.1f)
        tabTranslation.translate(PAIR)
        val translating = session

        val pushed = historyAt(2)
        whenever(webView.copyBackForwardList()).thenReturn(pushed)
        tabTranslation.onSameDocumentNavigation(OTHER_URL)

        assertTrue(translating.isEnded)
        assertEquals(Idle, tabTranslation.state.value)
        assertEquals(BANNER_OFFER, tabTranslation.offer.value)
    }

    private fun historyAt(index: Int): WebBackForwardList = mock { on { currentIndex } doReturn index }

    @Test
    fun openingAndClosingTheMenuClearsTheNoticeWithoutResettingTranslation() {
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        session.offer(BANNER_OFFER)
        tabTranslation.translate(PAIR)

        val menus = RealTabMenus(TestScope(UnconfinedTestDispatcher()))
        val menu = TabMenu(tabTranslation, menus, RealTranslationMenuViewStateResolver())
        menu.onAttached("tab")
        menu.onTabStateChanged(isVisible = true, TabContent.WebPage)
        val shown = menus.visibleViewState.value as TranslationMenuViewState.ShowOriginal
        assertTrue(shown.showDot)

        menus.acknowledgeTranslation(checkNotNull(shown.unseenTranslation))

        assertEquals(TranslationMenuViewState.ShowOriginal(), menus.visibleViewState.value)
        assertEquals(Translated, tabTranslation.state.value)
    }

    @Test
    fun aDeclinedBannerSuppressesTheSameSiteAcrossPagesButKeepsTheMenuOffer() {
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        session.offer(BANNER_OFFER)
        tabTranslation.onBannerDeclined(checkNotNull(tabTranslation.bannerOffer.value))

        whenever(webView.url).thenReturn("https://www.example.es/other")
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(SECOND, SAMPLE)
        session.offer(BANNER_OFFER)

        assertNull(tabTranslation.bannerOffer.value)
        assertEquals(BANNER_OFFER, tabTranslation.offer.value)

        whenever(webView.url).thenReturn("https://another.es/")
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(SECOND + 1, SAMPLE)
        session.offer(BANNER_OFFER)

        assertEquals(PAIR, tabTranslation.bannerOffer.value?.pair)
    }

    @Test
    fun afterATranslationTheNextPageAtTheSameSiteIsOfferedTheBannerAgain() {
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        session.offer(BANNER_OFFER)
        tabTranslation.onBannerDeclined(checkNotNull(tabTranslation.bannerOffer.value))
        tabTranslation.translate(PAIR)

        whenever(webView.url).thenReturn(OTHER_URL)
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(SECOND, SAMPLE)
        session.offer(BANNER_OFFER)

        assertEquals(PAIR, tabTranslation.bannerOffer.value?.pair)
    }

    @Test
    fun goingToAnotherSiteForgetsTheDeclinedSite() {
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        session.offer(BANNER_OFFER)
        tabTranslation.onBannerDeclined(checkNotNull(tabTranslation.bannerOffer.value))

        whenever(webView.url).thenReturn("https://another.es/")
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(SECOND, SAMPLE)
        whenever(webView.url).thenReturn(URL)
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(SECOND + 1, SAMPLE)
        session.offer(BANNER_OFFER)

        assertEquals(PAIR, tabTranslation.bannerOffer.value?.pair)
    }

    @Test
    fun aBannerThatWasNotDeclinedDoesNotSuppressTheNextPageAtTheSameSite() {
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        session.offer(BANNER_OFFER)
        whenever(webView.url).thenReturn(OTHER_URL)

        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(SECOND, SAMPLE)
        session.offer(BANNER_OFFER)

        assertEquals(PAIR, tabTranslation.bannerOffer.value?.pair)
    }

    @Test
    fun whenOnlyTheFragmentChangesThenTheTranslatedPageStaysTranslated() {
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        session.offer(BANNER_OFFER)
        tabTranslation.translate(PAIR)

        tabTranslation.onSameDocumentNavigation(URL + "#section-2")

        assertEquals(1, sessionFactory.sessions.size)
        assertEquals(Translated, tabTranslation.state.value)
    }

    @Test
    fun whenThePageRewritesItsUrlBeforeTheOfferThenTheBannerIsStillOffered() {
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        tabTranslation.onSameDocumentNavigation(URL + "?ref=home")
        session.offer(BANNER_OFFER)

        assertEquals(PAIR, tabTranslation.bannerOffer.value?.pair)
    }

    @Test
    fun whenOnlyTheFragmentChangesBeforeTheBannerShowsThenTheOfferIsStillCurrent() {
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        session.offer(BANNER_OFFER)
        val offer = checkNotNull(tabTranslation.bannerOffer.value)

        whenever(webView.url).thenReturn("$URL#section")

        assertTrue(tabTranslation.isCurrentBannerOffer(offer))
    }

    @Test
    fun whenTheTabIsRecreatedThenADeclinedSiteIsNotOfferedTheBannerAgain() {
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        session.offer(BANNER_OFFER)
        tabTranslation.onBannerDeclined(checkNotNull(tabTranslation.bannerOffer.value))

        val recreated = newTabTranslation()
        recreated.onNavigationStarted()
        recreated.onDocumentLoaded(SECOND, SAMPLE)
        session.offer(BANNER_OFFER)

        assertEquals(BANNER_OFFER, recreated.offer.value)
        assertNull(recreated.bannerOffer.value)
    }

    @Test
    fun startASessionForTheDocument() {
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)

        assertEquals(listOf(FIRST), sessionFactory.sessions.map { it.timeOrigin })
    }

    @Test
    fun endThePreviousSessionWhenAnotherDocumentsSessionStarts() {
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        tabTranslation.translate(PAIR)

        tabTranslation.onDocumentLoaded(SECOND, SAMPLE)

        assertEquals(listOf(true, false), sessionFactory.sessions.map { it.isEnded })
        assertEquals(Idle, tabTranslation.state.value)
    }

    @Test
    fun keepTheSessionWhenItsDocumentIsReportedAgain() {
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        tabTranslation.translate(PAIR)

        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)

        assertEquals(1, sessionFactory.sessions.size)
        assertEquals(Translated, tabTranslation.state.value)
    }

    @Test
    fun endTheSessionAndResetTheStateToIdle() {
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        tabTranslation.translate(PAIR)

        tabTranslation.endSession()

        assertTrue(session.isEnded)
        assertEquals(Idle, tabTranslation.state.value)
    }

    @Test
    fun translateTheCurrentDocument() {
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        tabTranslation.onDocumentLoaded(SECOND, SAMPLE)

        tabTranslation.translate(PAIR)

        assertEquals(listOf(emptyList(), listOf(PAIR)), sessionFactory.translatedPairs())
        assertEquals(Translated, tabTranslation.state.value)
    }

    @Test
    fun doNothingWithoutASession() {
        tabTranslation.translate(PAIR)
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)

        assertEquals(emptyList<LanguagePair>(), session.translated)
        assertEquals(Idle, tabTranslation.state.value)
    }

    @Test
    fun tellTheSessionWhetherTheTabIsVisible() {
        tabTranslation.onTabStateChanged(isVisible = true, TabContent.WebPage)
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)

        assertTrue(session.isVisible.value)
        tabTranslation.onTabStateChanged(isVisible = false, TabContent.WebPage)
        assertFalse(session.isVisible.value)
    }

    @Test
    fun endTheSessionOnTheNavigationAfterItsOwn() {
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        tabTranslation.translate(PAIR)

        tabTranslation.onNavigationStarted()

        assertTrue(session.isEnded)
        assertEquals(Idle, tabTranslation.state.value)
    }

    @Test
    fun keepTheSessionWhenItsOwnNavigationStartArrivesLateEvenAfterTranslating() {
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        tabTranslation.translate(PAIR)

        tabTranslation.onNavigationStarted()

        assertFalse(session.isEnded)
        assertEquals(Translated, tabTranslation.state.value)

        tabTranslation.onNavigationStarted()

        assertTrue(session.isEnded)
    }

    @Test
    fun keepTheNewestSessionWhenTwoDocumentsStartBeforeEitherNavigationStartArrives() {
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        tabTranslation.onDocumentLoaded(SECOND, SAMPLE)

        repeat(2) { tabTranslation.onNavigationStarted() }

        assertFalse(session.isEnded)

        tabTranslation.onNavigationStarted()

        assertTrue(session.isEnded)
    }

    @Test
    fun endTheSessionOnAReloadAfterAFailureThatWroteNothing() {
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        session.fail(PAIR, hasAppliedUnits = false)

        tabTranslation.onNavigationStarted()

        assertTrue(session.isEnded)
    }

    @Test
    fun stopTranslatingAndReloadOnShowOriginalThenGoIdleWhenTheReloadStarts() {
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        tabTranslation.translate(PAIR)

        tabTranslation.showOriginal()

        assertTrue(session.isEnded)
        verify(webView).reload()
        pixel.verifyCountAndDaily("show_original")

        tabTranslation.onNavigationStarted()

        assertEquals(Idle, tabTranslation.state.value)
    }

    @Test
    fun keepTheTranslatedStateWhenTheShowOriginalReloadIsCanceled() {
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        tabTranslation.translate(PAIR)

        tabTranslation.showOriginal()

        assertEquals(Translated, tabTranslation.state.value)
    }

    @Test
    fun dropACanceledRetryOnShowOriginal() {
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        session.fail(PAIR, hasAppliedUnits = true)
        tabTranslation.retry()

        tabTranslation.showOriginal()
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(SECOND, SAMPLE)

        assertEquals(emptyList<LanguagePair>(), session.translated)
    }

    @Test
    fun retryOnThePageAsItIsWhenNothingWasWritten() {
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        session.fail(PAIR, hasAppliedUnits = false)

        tabTranslation.retry()

        assertEquals(listOf(PAIR), session.translated)
        verify(webView, never()).reload()
    }

    @Test
    fun ignoreAnEndedDocumentReportedAgainBeforeTheNextNavigation() {
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        tabTranslation.translate(PAIR)
        tabTranslation.endSession()

        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        tabTranslation.translate(PAIR)

        assertEquals(1, sessionFactory.sessions.size)
    }

    @Test
    fun ignoreTheOriginalDocumentReportedAgainAfterShowOriginal() {
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        tabTranslation.translate(PAIR)
        tabTranslation.showOriginal()

        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(SECOND, SAMPLE)
        tabTranslation.onNavigationStarted()

        assertEquals(listOf(FIRST, SECOND), sessionFactory.sessions.map { it.timeOrigin })
        assertTrue(session.isEnded)
    }

    @Test
    fun keepTheReloadedDocumentsSessionWhenShowOriginalCameBeforeTheOriginalsStart() {
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        tabTranslation.translate(PAIR)
        tabTranslation.showOriginal()

        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(SECOND, SAMPLE)
        tabTranslation.onNavigationStarted()

        assertFalse(session.isEnded)
    }

    @Test
    fun doNothingOnRetryWithoutAFailure() {
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)

        tabTranslation.retry()

        assertEquals(emptyList<LanguagePair>(), session.translated)
        verify(webView, never()).reload()
    }

    @Test
    fun ignoreWhatAnEndedSessionReports() {
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        val ended = session
        tabTranslation.onDocumentLoaded(SECOND, SAMPLE)

        ended.fail(PAIR, hasAppliedUnits = true)
        tabTranslation.retry()

        assertEquals(Idle, tabTranslation.state.value)
        verify(webView, never()).reload()
    }

    @Test
    fun detectTheLanguageOfTheLoadedDocument() {
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)

        assertEquals(SAMPLE to false, session.detected)
        assertEquals(TabContent.WebPage, session.detectedContent)
    }

    @Test
    fun detectADocumentLoadedWhileTheTabShowsOtherContentAsThatContent() {
        tabTranslation.onTabStateChanged(isVisible = true, TabContent.Other)
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)

        assertEquals(TabContent.Other, session.detectedContent)
    }

    @Test
    fun dropTheOfferWhenTheTabStopsShowingAWebPage() {
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        session.offer(BANNER_OFFER)

        tabTranslation.onTabStateChanged(isVisible = true, TabContent.Pdf)

        assertEquals(TranslationOffer.Undecided, tabTranslation.offer.value)
        assertNull(tabTranslation.bannerOffer.value)
    }

    @Test
    fun offerWhatTheSessionDecidedWithTheBannerForItsDocument() {
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)

        session.offer(BANNER_OFFER)

        assertEquals(BANNER_OFFER, tabTranslation.offer.value)
        assertEquals(1L, tabTranslation.bannerOffer.value?.document)
        assertEquals(PAIR, tabTranslation.bannerOffer.value?.pair)
    }

    @Test
    fun offerTheMenuRowOnlyWithoutTheBanner() {
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)

        session.offer(TranslationOffer.Translate(PAIR, withBanner = false))

        assertEquals(null, tabTranslation.bannerOffer.value)
    }

    @Test
    fun withdrawTheBannerButKeepTheOfferOnceTranslatingIsRequested() {
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        session.offer(BANNER_OFFER)

        tabTranslation.translate(PAIR)

        assertEquals(BANNER_OFFER, tabTranslation.offer.value)
        assertEquals(null, tabTranslation.bannerOffer.value)
    }

    @Test
    fun clearTheOfferWhenAnotherNavigationStarts() {
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        session.offer(BANNER_OFFER)

        tabTranslation.onNavigationStarted()

        assertEquals(TranslationOffer.Undecided, tabTranslation.offer.value)
        assertEquals(null, tabTranslation.bannerOffer.value)
    }

    @Test
    fun giveEachDocumentItsOwnBannerOffer() {
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(SECOND, SAMPLE)

        session.offer(BANNER_OFFER)

        assertEquals(2L, tabTranslation.bannerOffer.value?.document)
        assertEquals(PAIR, tabTranslation.bannerOffer.value?.pair)
    }

    @Test
    fun dropAnOfferFromAnEndedSession() {
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        val first = session
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(SECOND, SAMPLE)

        first.offer(BANNER_OFFER)

        assertEquals(TranslationOffer.Undecided, tabTranslation.offer.value)
    }

    @Test
    fun suppressTheBannerOnTheDocumentReloadedByShowOriginal() {
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        tabTranslation.translate(PAIR)
        tabTranslation.showOriginal()

        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(SECOND, SAMPLE)

        assertEquals(SAMPLE to true, session.detected)
        assertEquals(emptyList<LanguagePair>(), session.translated)
    }

    @Test
    fun offerTheBannerWhenTheShowOriginalReloadLeadsToAnotherUrl() {
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        tabTranslation.translate(PAIR)
        tabTranslation.showOriginal()

        whenever(webView.url).thenReturn(OTHER_URL)
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(SECOND, SAMPLE)

        assertEquals(SAMPLE to false, session.detected)
    }

    @Test
    fun showADownloadFailureWithARetryThatTranslatesAgain() {
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        tabTranslation.translate(PAIR)
        session.translated.clear()

        session.raise(TranslationError.DOWNLOAD_FAILED)

        retryShownFor(TranslationError.DOWNLOAD_FAILED).invoke()
        assertEquals(listOf(PAIR), session.translated)
    }

    @Test
    fun offerARetryWhenTranslatingFailsWithNothingWritten() {
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        session.fail(PAIR, hasAppliedUnits = false)

        retryShownFor(TranslationError.TRANSLATION_FAILED).invoke()

        assertEquals(listOf(PAIR), session.translated)
    }

    @Test
    fun continueAPartlyTranslatedPageInItsSessionWithoutReloading() {
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        session.fail(PAIR, hasAppliedUnits = true)

        retryShownFor(TranslationError.PARTLY_TRANSLATED).invoke()

        assertEquals(listOf(listOf(PAIR)), sessionFactory.translatedPairs())
        verify(webView, never()).reload()
    }

    @Test
    fun doNotRetryAFailureOfADocumentThatIsGone() {
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        session.fail(PAIR, hasAppliedUnits = false)
        val retry = retryShownFor(TranslationError.TRANSLATION_FAILED)

        tabTranslation.onDocumentLoaded(SECOND, SAMPLE)
        retry()

        assertEquals(emptyList<List<LanguagePair>>(), sessionFactory.translatedPairs().filter { it.isNotEmpty() })
    }

    @Test
    fun showOtherErrorsWithoutARetry() {
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        tabTranslation.translate(PAIR)

        session.raise(TranslationError.OFFLINE)
        session.raise(TranslationError.NOT_ENOUGH_STORAGE)

        verify(errors).show(TranslationError.OFFLINE, null)
        verify(errors).show(TranslationError.NOT_ENOUGH_STORAGE, null)
    }

    @Test
    fun retryOnlyTheDocumentThatRaisedTheError() {
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        tabTranslation.translate(PAIR)
        val firstDocument = session
        firstDocument.raise(TranslationError.DOWNLOAD_FAILED)
        val retry = retryShownFor(TranslationError.DOWNLOAD_FAILED)
        firstDocument.translated.clear()

        tabTranslation.onDocumentLoaded(SECOND, SAMPLE)
        retry()

        assertEquals(emptyList<LanguagePair>(), firstDocument.translated)
        assertEquals(emptyList<LanguagePair>(), session.translated)
    }

    @Test
    fun doNotRetryOnceTheSessionEnded() {
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        tabTranslation.translate(PAIR)
        session.raise(TranslationError.DOWNLOAD_FAILED)
        val retry = retryShownFor(TranslationError.DOWNLOAD_FAILED)
        session.translated.clear()

        tabTranslation.endSession()
        retry()

        assertEquals(emptyList<LanguagePair>(), session.translated)
    }

    @Test
    fun ignoreAnErrorOfASessionThatEnded() {
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        val first = session
        tabTranslation.onDocumentLoaded(SECOND, SAMPLE)

        first.raise(TranslationError.OFFLINE)

        verify(errors, never()).show(any(), any())
    }

    @Test
    fun dropTheErrorWhenTheDocumentChanges() {
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        clearInvocations(errors)

        tabTranslation.onDocumentLoaded(SECOND, SAMPLE)

        verify(errors).dismiss()
    }

    @Test
    fun passTheTabsVisibilityToTheErrorPresenter() {
        tabTranslation.onTabStateChanged(isVisible = false, TabContent.WebPage)
        tabTranslation.onTabStateChanged(isVisible = true, TabContent.WebPage)

        inOrder(errors) {
            verify(errors).onTabStateChanged(false)
            verify(errors).onTabStateChanged(true)
        }
    }

    @Test
    fun goingBackToATranslatedPageTranslatesItAgainWithoutTheBanner() {
        translateFirstPageThenGoBackToIt()

        session.offer(BANNER_OFFER)

        assertEquals(listOf(PAIR), session.translated)
        assertNull(tabTranslation.bannerOffer.value)
        assertEquals(Translated, tabTranslation.state.value)
        assertTrue(tabTranslation.isSilent.value)

        tabTranslation.endSession()
        assertFalse(tabTranslation.isSilent.value)
    }

    @Test
    fun goingBackToAPageLeftWhileItWasTranslatingTranslatesItAgain() {
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        session.offer(BANNER_OFFER)
        session.stateOnTranslate = SessionState.Translating(progress = 0.1f)
        tabTranslation.translate(PAIR)
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(SECOND, SAMPLE)
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(THIRD, SAMPLE)

        session.offer(BANNER_OFFER)

        assertEquals(listOf(PAIR), session.translated)
    }

    @Test
    fun goingBackToAPageThatReplacedItsUrlTranslatesItAgain() {
        val first = historyAt(1)
        whenever(webView.copyBackForwardList()).thenReturn(first)
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        session.offer(BANNER_OFFER)
        tabTranslation.translate(PAIR)
        whenever(webView.url).thenReturn(OTHER_URL)
        tabTranslation.onSameDocumentNavigation(OTHER_URL)
        whenever(webView.url).thenReturn("https://example.es/third")
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(SECOND, SAMPLE)
        whenever(webView.url).thenReturn(OTHER_URL)
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(THIRD, SAMPLE)

        session.offer(BANNER_OFFER)

        assertEquals(listOf(PAIR), session.translated)
    }

    @Test
    fun goingBackToAPageShownInTheOriginalOffersItAgain() {
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        session.offer(BANNER_OFFER)
        tabTranslation.translate(PAIR)
        tabTranslation.showOriginal()
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(SECOND, SAMPLE)
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(THIRD, SAMPLE)

        session.offer(BANNER_OFFER)

        assertTrue(session.translated.isEmpty())
        assertEquals(BANNER_OFFER, tabTranslation.offer.value)
    }

    @Test
    fun reloadingATranslatedPageTranslatesItAgainSilently() {
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        session.offer(BANNER_OFFER)
        tabTranslation.translate(PAIR)
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(SECOND, SAMPLE)

        session.offer(BANNER_OFFER)

        assertEquals(listOf(PAIR), session.translated)
        assertTrue(tabTranslation.isSilent.value)
    }

    @Test
    fun aPageTranslatedIntoAnotherTargetIsOfferedInsteadOfTranslatedAgain() {
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        session.offer(BANNER_OFFER)
        tabTranslation.translate(PAIR)
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(SECOND, SAMPLE)

        session.offer(TranslationOffer.Translate(LanguagePair("es", "fr"), withBanner = true))

        assertTrue(session.translated.isEmpty())
        assertEquals(LanguagePair("es", "fr"), tabTranslation.bannerOffer.value?.pair)
    }

    @Test
    fun aPageLoadedWhileTheTranslationIsStillOnTheSameHistoryEntryIsNotRememberedAsTranslated() {
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        session.offer(BANNER_OFFER)
        whenever(webView.url).thenReturn(OTHER_URL)
        tabTranslation.translate(PAIR)
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(SECOND, SAMPLE)

        session.offer(BANNER_OFFER)

        assertTrue(session.translated.isEmpty())
    }

    @Test
    fun translatingAPageAgainAutomaticallyKeepsTheSiteDeclined() {
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        session.offer(BANNER_OFFER)
        tabTranslation.translate(PAIR)
        whenever(webView.url).thenReturn(OTHER_URL)
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(SECOND, SAMPLE)
        session.offer(BANNER_OFFER)
        tabTranslation.onBannerDeclined(checkNotNull(tabTranslation.bannerOffer.value))
        whenever(webView.url).thenReturn(URL)
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(THIRD, SAMPLE)
        session.offer(BANNER_OFFER)

        whenever(webView.url).thenReturn(OTHER_URL)
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(THIRD + 1, SAMPLE)
        session.offer(BANNER_OFFER)

        assertNull(tabTranslation.bannerOffer.value)
    }

    @Test
    fun aPageThatCanNotBeTranslatedAgainAutomaticallyIsOfferedTheBanner() {
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        session.offer(BANNER_OFFER)
        tabTranslation.translate(PAIR)
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(SECOND, SAMPLE)
        session.skipsRevisit = true

        session.offer(BANNER_OFFER)

        assertEquals(PAIR, tabTranslation.bannerOffer.value?.pair)
        assertFalse(tabTranslation.isSilent.value)
    }

    @Test
    fun aPageTheTabTranslatedIsNotRememberedUnderTheUrlOfTheNextHistoryEntry() {
        val first = historyAt(1)
        val second = historyAt(2)
        whenever(webView.copyBackForwardList()).thenReturn(first)
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        session.offer(BANNER_OFFER)
        whenever(webView.url).thenReturn(OTHER_URL)
        whenever(webView.copyBackForwardList()).thenReturn(second)
        tabTranslation.translate(PAIR)
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(SECOND, SAMPLE)

        session.offer(BANNER_OFFER)

        assertTrue(session.translated.isEmpty())
    }

    @Test
    fun aReloadedPageThatPushesAnotherUrlBeforeItsLanguageIsDetectedOffersIt() {
        val first = historyAt(1)
        val second = historyAt(2)
        whenever(webView.copyBackForwardList()).thenReturn(first)
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        session.offer(BANNER_OFFER)
        tabTranslation.translate(PAIR)
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(SECOND, SAMPLE)
        whenever(webView.copyBackForwardList()).thenReturn(second)
        tabTranslation.onSameDocumentNavigation(OTHER_URL)

        session.offer(BANNER_OFFER)

        assertTrue(session.translated.isEmpty())
    }

    @Test
    fun anUntranslatedPageReplacingItsUrlKeepsTheRememberedPageWhereItWas() {
        val first = historyAt(1)
        whenever(webView.copyBackForwardList()).thenReturn(first)
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        session.offer(BANNER_OFFER)
        tabTranslation.translate(PAIR)
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(SECOND, SAMPLE)
        session.offer(TranslationOffer.Translate(LanguagePair("de", "en"), withBanner = true))
        whenever(webView.url).thenReturn(OTHER_URL)
        tabTranslation.onSameDocumentNavigation(OTHER_URL)
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(THIRD, SAMPLE)

        session.offer(BANNER_OFFER)

        assertTrue(session.translated.isEmpty())
    }

    @Test
    fun showOriginalRedirectedToAnotherTranslatedPageShowsItInTheOriginal() {
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        session.offer(BANNER_OFFER)
        tabTranslation.translate(PAIR)
        whenever(webView.url).thenReturn(OTHER_URL)
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(SECOND, SAMPLE)
        session.offer(BANNER_OFFER)
        tabTranslation.translate(PAIR)
        tabTranslation.showOriginal()
        whenever(webView.url).thenReturn(URL)
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(THIRD, SAMPLE)

        session.offer(BANNER_OFFER)

        assertTrue(session.translated.isEmpty())
    }

    @Test
    fun openingAnotherPageAfterTranslatingOffersIt() {
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        session.offer(BANNER_OFFER)
        tabTranslation.translate(PAIR)
        whenever(webView.url).thenReturn(OTHER_URL)
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(SECOND, SAMPLE)

        session.offer(BANNER_OFFER)

        assertTrue(session.translated.isEmpty())
        assertTrue(tabTranslation.bannerOffer.value != null)
    }

    @Test
    fun goingBackToATranslatedPageNowInAnotherLanguageOffersIt() {
        translateFirstPageThenGoBackToIt()

        session.offer(TranslationOffer.Translate(LanguagePair("de", "en"), withBanner = true))

        assertTrue(session.translated.isEmpty())
    }

    private fun translateFirstPageThenGoBackToIt() {
        tabTranslation.onDocumentLoaded(FIRST, SAMPLE)
        session.offer(BANNER_OFFER)
        tabTranslation.translate(PAIR)
        whenever(webView.url).thenReturn(OTHER_URL)
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(SECOND, SAMPLE)
        whenever(webView.url).thenReturn("$URL#top")
        tabTranslation.onNavigationStarted()
        tabTranslation.onDocumentLoaded(THIRD, SAMPLE)
    }

    private fun retryShownFor(error: TranslationError): () -> Unit {
        val retry = argumentCaptor<() -> Unit>()
        verify(errors).show(eq(error), retry.capture())
        return retry.lastValue
    }

    private class FakeTranslationSessionFactory : TranslationSessionFactory {
        val sessions = mutableListOf<FakeTranslationSession>()

        override fun create(
            timeOrigin: Double,
            cachePartition: String,
            isVisible: StateFlow<Boolean>,
            onOffer: (TranslationOffer) -> Unit,
            onStateChanged: (SessionState) -> Unit,
            onFailed: (TranslationFailure) -> Unit,
            onError: (TranslationError, LanguagePair) -> Unit,
        ): TranslationSession =
            FakeTranslationSession(timeOrigin, isVisible, onOffer, onStateChanged, onFailed, onError).also { sessions += it }
    }

    private class FakeTranslationSession(
        val timeOrigin: Double,
        val isVisible: StateFlow<Boolean>,
        private val onOffer: (TranslationOffer) -> Unit,
        private val onStateChanged: (SessionState) -> Unit,
        private val onFailed: (TranslationFailure) -> Unit,
        private val onError: (TranslationError, LanguagePair) -> Unit,
    ) : TranslationSession {
        val translated = mutableListOf<LanguagePair>()
        var isEnded = false
        var detected: Pair<String, Boolean>? = null

        var detectedContent: TabContent? = null

        override fun detect(text: String, content: TabContent, isBannerSuppressed: Boolean) {
            detectedContent = content
            detected = text to isBannerSuppressed
        }

        fun offer(offer: TranslationOffer) = onOffer(offer)

        var stateOnTranslate: SessionState = Translated
        var skipsRevisit = false

        override fun translate(pair: LanguagePair, entry: TranslationEntry, onSkipped: () -> Unit) {
            if (skipsRevisit && entry == TranslationEntry.Revisit) return onSkipped()
            translated += pair
            onStateChanged(stateOnTranslate)
        }

        override fun end() {
            isEnded = true
        }

        fun raise(error: TranslationError) = onError(error, PAIR)

        fun fail(pair: LanguagePair, hasAppliedUnits: Boolean) {
            onFailed(TranslationFailure(pair, hasAppliedUnits, TranslationFailureStage.Translate))
            onStateChanged(if (hasAppliedUnits) SessionState.PartlyTranslated else Idle)
        }
    }

    private companion object {
        val PAIR = LanguagePair("es", "en")
        const val FIRST = 1732634400123.456
        const val SECOND = 1732634460123.456
        const val THIRD = 1732634520123.456
        const val URL = "https://example.es/"
        const val TAB = "tab"
        const val SAMPLE = "Hola, mundo"
        val BANNER_OFFER = TranslationOffer.Translate(PAIR, withBanner = true)
        const val OTHER_URL = "https://example.es/other"
    }
}

private class FakeDeclinedBannerSites : DeclinedBannerSites {
    private val sites = mutableMapOf<String, String>()

    override fun get(tabId: String) = sites[tabId]

    override fun set(tabId: String, site: String?) {
        if (site == null) sites.remove(tabId) else sites[tabId] = site
    }
}
