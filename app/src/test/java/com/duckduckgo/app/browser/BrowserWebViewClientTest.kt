/*
 * Copyright (c) 2018 DuckDuckGo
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

package com.duckduckgo.app.browser

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.http.SslCertificate
import android.net.http.SslError
import android.webkit.CookieManager
import android.webkit.HttpAuthHandler
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebBackForwardList
import android.webkit.WebHistoryItem
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient.ERROR_CONNECT
import android.webkit.WebViewClient.ERROR_FAILED_SSL_HANDSHAKE
import android.webkit.WebViewClient.ERROR_HOST_LOOKUP
import android.webkit.WebViewClient.ERROR_UNKNOWN
import android.webkit.WebViewClient.ERROR_UNSUPPORTED_SCHEME
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.adblocking.api.duckplayer.DuckPlayer
import com.duckduckgo.adblocking.api.duckplayer.DuckPlayer.DuckPlayerOrigin.SERP_AUTO
import com.duckduckgo.adblocking.api.duckplayer.DuckPlayer.OpenDuckPlayerInNewTab
import com.duckduckgo.adblocking.api.duckplayer.DuckPlayer.OpenDuckPlayerInNewTab.Off
import com.duckduckgo.adblocking.api.duckplayer.DuckPlayer.OpenDuckPlayerInNewTab.On
import com.duckduckgo.adblocking.api.duckplayer.DuckPlayer.OpenDuckPlayerInNewTab.Unavailable
import com.duckduckgo.adclick.api.AdClickManager
import com.duckduckgo.anrs.api.CrashLogger
import com.duckduckgo.anrs.api.CrashLogger.Crash
import com.duckduckgo.app.browser.SpecialUrlDetector.UrlType.Web
import com.duckduckgo.app.browser.WebViewErrorResponse.BAD_URL
import com.duckduckgo.app.browser.WebViewErrorResponse.CONNECTION
import com.duckduckgo.app.browser.WebViewErrorResponse.CONNECTION_REFUSED
import com.duckduckgo.app.browser.WebViewErrorResponse.OMITTED
import com.duckduckgo.app.browser.WebViewErrorResponse.SSL_PROTOCOL_ERROR
import com.duckduckgo.app.browser.applinks.AppLinkFeature
import com.duckduckgo.app.browser.applinks.AppSchemeInterceptionFeature
import com.duckduckgo.app.browser.certificates.rootstore.TrustedCertificateStore
import com.duckduckgo.app.browser.cookies.ThirdPartyCookieManager
import com.duckduckgo.app.browser.httpauth.WebViewHttpAuthStore
import com.duckduckgo.app.browser.logindetection.DOMLoginDetector
import com.duckduckgo.app.browser.logindetection.WebNavigationEvent
import com.duckduckgo.app.browser.mediaplayback.MediaPlayback
import com.duckduckgo.app.browser.model.BasicAuthenticationRequest
import com.duckduckgo.app.browser.navigation.safeCopyBackForwardList
import com.duckduckgo.app.browser.pageload.NavigationPixel
import com.duckduckgo.app.browser.pageload.PageLoadFeature
import com.duckduckgo.app.browser.pageload.PageLoadTimeoutPixels
import com.duckduckgo.app.browser.pageload.PageLoadTimeoutWatchdog.Event
import com.duckduckgo.app.browser.pageload.PageLoadTimeoutWatchdog.Phase
import com.duckduckgo.app.browser.pageload.PageLoadTracer
import com.duckduckgo.app.browser.pageload.PageLoadWideEvent
import com.duckduckgo.app.browser.pageload.RealPageLoadTimeoutWatchdog
import com.duckduckgo.app.browser.pageloadpixel.PageLoadedHandler
import com.duckduckgo.app.browser.pageloadpixel.firstpaint.PagePaintedHandler
import com.duckduckgo.app.browser.print.PrintInjector
import com.duckduckgo.app.browser.trafficquality.AndroidFeaturesHeaderPlugin
import com.duckduckgo.app.browser.trafficquality.remote.AndroidFeaturesHeaderProvider
import com.duckduckgo.app.browser.uriloaded.UriLoadedManager
import com.duckduckgo.app.global.model.Site
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.autoconsent.api.Autoconsent
import com.duckduckgo.autofill.api.BrowserAutofill
import com.duckduckgo.autofill.api.InternalTestUserChecker
import com.duckduckgo.browser.api.JsInjectorPlugin
import com.duckduckgo.browser.api.WebViewVersionProvider
import com.duckduckgo.browser.feature.toggles.AndroidBrowserConfigFeature
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.utils.CurrentTimeProvider
import com.duckduckgo.common.utils.device.DeviceInfo
import com.duckduckgo.common.utils.plugins.PluginPoint
import com.duckduckgo.contentscopescripts.api.contentscopeExperiments.ContentScopeExperiments
import com.duckduckgo.cookies.api.CookieManagerProvider
import com.duckduckgo.duckchat.api.DuckChat
import com.duckduckgo.duckchat.api.DuckChatEntryPoint
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.feature.toggles.api.Toggle.State
import com.duckduckgo.privacy.config.api.AmpLinks
import com.duckduckgo.subscriptions.api.Subscriptions
import com.duckduckgo.user.agent.api.ClientBrandHintProvider
import junit.framework.TestCase.assertEquals
import junit.framework.TestCase.assertFalse
import junit.framework.TestCase.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentMatchers.anyString
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doNothing
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.eq
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.isNull
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.stub
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.math.BigInteger
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey

private val mockToggle: Toggle = mock()

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class BrowserWebViewClientTest {
    @get:Rule
    var coroutinesTestRule = CoroutineTestRule()

    private lateinit var testee: BrowserWebViewClient
    private lateinit var webView: TestWebView

    private val context: Context = RuntimeEnvironment.getApplication()
    private val requestRewriter: RequestRewriter = mock()
    private val specialUrlDetector: SpecialUrlDetector = mock()
    private val requestInterceptor: RequestInterceptor = mock()
    private val listener: WebViewClientListener = mock()
    private val cookieManagerProvider: CookieManagerProvider = mock()
    private val cookieManager: CookieManager = mock()
    private val loginDetector: DOMLoginDetector = mock()
    private val dosDetector: DosDetector = DosDetector()
    private val trustedCertificateStore: TrustedCertificateStore = mock()
    private val webViewHttpAuthStore: WebViewHttpAuthStore = mock()
    private val thirdPartyCookieManager: ThirdPartyCookieManager = mock()
    private val browserAutofillConfigurator: BrowserAutofill.Configurator = mock()
    private val webResourceRequest: WebResourceRequest = mock()
    private val webResourceError: WebResourceError = mock()
    private val ampLinks: AmpLinks = mock()
    private val printInjector: PrintInjector = mock()
    private val internalTestUserChecker: InternalTestUserChecker = mock()
    private val adClickManager: AdClickManager = mock()
    private val autoconsent: Autoconsent = mock()
    private val pixel: Pixel = mock()
    private val crashLogger: CrashLogger = mock()
    private val jsPlugins = FakePluginPoint()
    private val webViewVersionProvider: WebViewVersionProvider = mock()
    private val currentTimeProvider: CurrentTimeProvider = mock()
    private val deviceInfo: DeviceInfo = mock()
    private val pageLoadedHandler: PageLoadedHandler = mock()
    private val pagePaintedHandler: PagePaintedHandler = mock()
    private val mediaPlayback: MediaPlayback = mock()
    private val subscriptions: Subscriptions = mock()
    private val mockDuckPlayer: DuckPlayer = mock()
    private val mockDuckDuckGoUrlDetector: DuckDuckGoUrlDetector = mock()
    private val mockFeaturesHeaderProvider: AndroidFeaturesHeaderProvider = mock()
    private val openInNewTabFlow: MutableSharedFlow<OpenDuckPlayerInNewTab> = MutableSharedFlow()
    private val mockUriLoadedManager: UriLoadedManager = mock()
    private val mockAndroidBrowserConfigFeature: AndroidBrowserConfigFeature = mock()
    private val mockContentScopeExperiments: ContentScopeExperiments = mock()
    private val mockAndroidFeaturesHeaderPlugin =
        AndroidFeaturesHeaderPlugin(
            mockDuckDuckGoUrlDetector,
            mockAndroidBrowserConfigFeature,
            mockFeaturesHeaderProvider,
        )
    private val mockDuckChat: DuckChat = mock()
    private val pageLoadWideEvent: PageLoadWideEvent = mock()
    private val mockAppSchemeInterceptionFeature: AppSchemeInterceptionFeature = mock()
    private val mockPageLoadTimeoutPixels: PageLoadTimeoutPixels = mock()
    private val pageLoadTimeouts = MutableSharedFlow<Event>(extraBufferCapacity = 1)
    private val batchRequestSiteUpdatesToggle: Toggle = mock()
    private val fakePageLoadFeature = FakeFeatureToggleFactory.create(PageLoadFeature::class.java)
    private val pageLoadFeature = object : PageLoadFeature by fakePageLoadFeature {
        override fun batchRequestSiteUpdates(): Toggle = batchRequestSiteUpdatesToggle
    }
    private val mockPageLoadTimeoutWatchdog: RealPageLoadTimeoutWatchdog = mock()
    private val mockPageLoadTimeoutWatchdogFactory: RealPageLoadTimeoutWatchdog.Factory = mock()
    private val appSchemeInterceptionEnabledFlow = MutableStateFlow(true)
    private val mockForceWebViewRecompositeFeature: ForceWebViewRecompositeFeature = mock()
    private val forceRecompositeEnabledFlow = MutableStateFlow(true)
    private val mockAppLinkFeature: AppLinkFeature = mock()
    private val renderProcessGoneReporter: RenderProcessGoneReporter = mock()
    private val navigationPixel: NavigationPixel = mock()
    private val gesturedPostNavigationEnabledFlow = MutableStateFlow(true)

    @Before
    fun setup() =
        runTest {
            webView = TestWebView(context)
            webView.setViewTreeLifecycleOwner(startedLifecycleOwner())
            whenever(mockDuckPlayer.observeShouldOpenInNewTab()).thenReturn(openInNewTabFlow)
            whenever(mockContentScopeExperiments.getActiveExperiments()).thenReturn(listOf(mockToggle))
            val enabledToggle: Toggle = mock()
            whenever(enabledToggle.isEnabled()).thenReturn(true)
            whenever(enabledToggle.enabled()).thenReturn(appSchemeInterceptionEnabledFlow)
            whenever(mockAppSchemeInterceptionFeature.self()).thenReturn(enabledToggle)
            val forceRecompositeToggle: Toggle = mock()
            whenever(forceRecompositeToggle.isEnabled()).thenReturn(true)
            whenever(forceRecompositeToggle.enabled()).thenReturn(forceRecompositeEnabledFlow)
            whenever(mockForceWebViewRecompositeFeature.self()).thenReturn(forceRecompositeToggle)
            val gesturedPostToggle: Toggle = mock()
            whenever(gesturedPostToggle.isEnabled()).thenReturn(true)
            whenever(gesturedPostToggle.enabled()).thenReturn(gesturedPostNavigationEnabledFlow)
            whenever(mockAppLinkFeature.gesturedPostNavigation()).thenReturn(gesturedPostToggle)
            pageLoadFeature.pageLoadTimeoutWatchdog().setRawStoredState(State(enable = true))
            pageLoadFeature.pageLoadTimeoutError().setRawStoredState(State(enable = true))
            pageLoadFeature.connectionRefusedErrorPage().setRawStoredState(State(enable = true))
            whenever(mockPageLoadTimeoutWatchdog.events).thenReturn(pageLoadTimeouts)
            whenever(mockPageLoadTimeoutWatchdogFactory.create(any())).thenReturn(mockPageLoadTimeoutWatchdog)
            testee =
                BrowserWebViewClient(
                    webViewHttpAuthStore,
                    trustedCertificateStore,
                    requestRewriter,
                    specialUrlDetector,
                    requestInterceptor,
                    cookieManagerProvider,
                    loginDetector,
                    dosDetector,
                    thirdPartyCookieManager,
                    coroutinesTestRule.testScope,
                    coroutinesTestRule.testDispatcherProvider,
                    browserAutofillConfigurator,
                    ampLinks,
                    printInjector,
                    internalTestUserChecker,
                    adClickManager,
                    autoconsent,
                    pixel,
                    crashLogger,
                    jsPlugins,
                    currentTimeProvider,
                    pageLoadedHandler,
                    pageLoadWideEvent,
                    pagePaintedHandler,
                    mediaPlayback,
                    subscriptions,
                    mockDuckPlayer,
                    mockDuckDuckGoUrlDetector,
                    mockUriLoadedManager,
                    mockAndroidFeaturesHeaderPlugin,
                    mockDuckChat,
                    mockContentScopeExperiments,
                    mockAppSchemeInterceptionFeature,
                    mockForceWebViewRecompositeFeature,
                    object : PageLoadTracer {
                        override fun beginAsyncSection(name: String): Int = 0
                        override fun endAsyncSection(name: String, cookie: Int) = Unit
                    },
                    BrowserMode.REGULAR,
                    mockPageLoadTimeoutWatchdogFactory,
                    mockPageLoadTimeoutPixels,
                    pageLoadFeature,
                    mockAppLinkFeature,
                    renderProcessGoneReporter,
                    navigationPixel,
                )
            testee.webViewClientListener = listener
            whenever(webResourceRequest.url).thenReturn(Uri.EMPTY)
            whenever(cookieManagerProvider.forMode(BrowserMode.REGULAR)).thenReturn(cookieManager)
            whenever(currentTimeProvider.elapsedRealtime()).thenReturn(0)
            whenever(webViewVersionProvider.getMajorVersion()).thenReturn("1")
            whenever(deviceInfo.appVersion).thenReturn("1")
        }

    @Test
    fun whenOnPageStartedCalledThenNavigationPixelNotified() {
        testee.onPageStarted(webView, EXAMPLE_URL, null)
        verify(navigationPixel).onMainFrameNavigationStarted()
    }

    @Test
    fun whenOnPageStartedCalledForAboutBlankThenNavigationPixelNotNotified() {
        testee.onPageStarted(webView, "about:blank", null)
        verify(navigationPixel, never()).onMainFrameNavigationStarted()
    }

    @Test
    fun whenOnPageStartedCalledThenInterceptorCallOnPageStarted() {
        testee.onPageStarted(webView, EXAMPLE_URL, null)
        verify(requestInterceptor).onPageStarted(EXAMPLE_URL)
    }

    @Test
    fun whenOnPageStartedCalledThenListenerNotified() =
        runTest {
            testee.onPageStarted(webView, EXAMPLE_URL, null)
            verify(listener).pageStarted(any(), eq(listOf(mockToggle)))
        }

    @Test
    fun whenPageGetsItsTitleWhileExperimentsAreLoadingThenPageStartedReportsThatTitle() = runTest {
        val experiments = CompletableDeferred<List<Toggle>>()
        mockContentScopeExperiments.stub { onBlocking { getActiveExperiments() } doSuspendableAnswer { experiments.await() } }
        val untitled = historyWithTitle("")
        val titled = historyWithTitle("Example")
        val mockWebView = pageLoadMockWebView()
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(untitled)

        testee.onPageStarted(mockWebView, EXAMPLE_URL, null)
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(titled)
        experiments.complete(emptyList())
        coroutinesTestRule.testScope.testScheduler.advanceUntilIdle()

        val state = argumentCaptor<WebViewNavigationState>()
        verify(listener).pageStarted(state.capture(), any())
        assertEquals("Example", state.firstValue.title)
    }

    @Test
    fun whenHistoryBecomesEmptyWhileExperimentsAreLoadingThenPageStartedReportsOriginalHistory() = runTest {
        val experiments = CompletableDeferred<List<Toggle>>()
        mockContentScopeExperiments.stub { onBlocking { getActiveExperiments() } doSuspendableAnswer { experiments.await() } }
        val originalHistory = historyWithTitle("Example")
        val emptyHistory: WebBackForwardList = mock()
        whenever(emptyHistory.currentIndex).thenReturn(-1)
        val mockWebView = pageLoadMockWebView()
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(originalHistory)

        testee.onPageStarted(mockWebView, EXAMPLE_URL, null)
        verify(listener, never()).pageStarted(any(), any())
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(emptyHistory)
        experiments.complete(emptyList())
        coroutinesTestRule.testScope.testScheduler.advanceUntilIdle()

        val state = argumentCaptor<WebViewNavigationState>()
        verify(listener).pageStarted(state.capture(), any())
        assertEquals(EXAMPLE_URL, state.firstValue.currentUrl)
        assertEquals("Example", state.firstValue.title)
    }

    private fun historyWithTitle(pageTitle: String): WebBackForwardList {
        val item: WebHistoryItem = mock()
        whenever(item.title).thenReturn(pageTitle)
        whenever(item.url).thenReturn(EXAMPLE_URL)
        whenever(item.originalUrl).thenReturn(EXAMPLE_URL)
        val history: WebBackForwardList = mock()
        whenever(history.currentItem).thenReturn(item)
        whenever(history.size).thenReturn(1)
        whenever(history.getItemAtIndex(any())).thenReturn(item)
        return history
    }

    @Test
    fun whenOnPageStartedCalledWithSameUrlAsPreviousThenListenerNotifiedOfRefresh() {
        testee.onPageStarted(webView, EXAMPLE_URL, null)
        testee.onPageStarted(webView, EXAMPLE_URL, null)
        verify(listener).pageRefreshed(EXAMPLE_URL)
    }

    @Test
    fun whenOnPageStartedCalledWithDifferentUrlToPreviousThenListenerNotNotifiedOfRefresh() {
        testee.onPageStarted(webView, EXAMPLE_URL, null)
        testee.onPageStarted(webView, "foo.com", null)
        verify(listener, never()).pageRefreshed(any())
    }

    @Test
    fun whenOnPageCommitVisibleCalledThenListenerIsNotified() {
        val mockWebView: WebView = mock()
        whenever(mockWebView.url).thenReturn(EXAMPLE_URL)
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(TestBackForwardList())
        testee.onPageCommitVisible(mockWebView, EXAMPLE_URL)
        verify(listener).onPageCommitVisible(any(), any())
    }

    @Test
    fun whenOnPageCommitVisibleCalledWithDifferentUrlToPreviousThenListenerNotNotified() {
        val mockWebView: WebView = mock()
        whenever(mockWebView.url).thenReturn(EXAMPLE_URL)
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(TestBackForwardList())
        testee.onPageCommitVisible(mockWebView, EXAMPLE_URL)
        testee.onPageCommitVisible(mockWebView, "foo.com")
        verify(listener).onPageCommitVisible(any(), any())
    }

    @Test
    fun whenOnPageStartedCalledThenEventSentToLoginDetector() {
        testee.onPageStarted(webView, EXAMPLE_URL, null)
        verify(loginDetector).onEvent(WebNavigationEvent.OnPageStarted(webView))
    }

    @Test
    fun whenOnPageStartedCalledThenInjectJsCode() {
        assertEquals(0, jsPlugins.plugin.countStarted)
        testee.onPageStarted(webView, EXAMPLE_URL, null)
        assertEquals(1, jsPlugins.plugin.countStarted)
        assertEquals(0, jsPlugins.plugin.countFinished)
    }

    @Test
    fun whenOnPageStartedThenContentScopeDesktopModeComesFromCurrentSite() {
        // pageChanged stamps site.isDesktopMode per-domain before this runs, so the C-S-S flag is read from getSite().
        val site = mock<Site>()
        whenever(site.isDesktopMode).thenReturn(true)
        whenever(listener.getSite()).thenReturn(site)

        testee.onPageStarted(webView, EXAMPLE_URL, null)

        assertEquals(true, jsPlugins.plugin.lastDesktopMode)
    }

    @Test
    fun whenOnPageStartedCalledThenProcessUriForThirdPartyCookiesCalled() =
        runTest {
            testee.onPageStarted(webView, EXAMPLE_URL, null)
            verify(thirdPartyCookieManager).processUriForThirdPartyCookies(webView, EXAMPLE_URL.toUri(), BrowserMode.REGULAR)
        }

    @Test
    fun whenOnPageStartedCalledThenInjectAutoconsentCalled() {
        testee.onPageStarted(webView, EXAMPLE_URL, null)
        verify(autoconsent).injectAutoconsent(webView, EXAMPLE_URL)
    }

    @Test
    fun whenOnPageStartedCalledForUrlWithUserGestureNotRequiredForUrlThenMediaPlaybackRequiresUserGestureIsFalse() {
        whenever(mediaPlayback.doesMediaPlaybackRequireUserGestureForUrl(EXAMPLE_URL)).thenReturn(false)
        testee.onPageStarted(webView, EXAMPLE_URL, null)
        assertFalse(webView.settings.mediaPlaybackRequiresUserGesture)
    }

    @Test
    fun whenOnPageStartedCalledForUrlWithUserGestureRequiredForUrlThenMediaPlaybackRequiresUserGestureIsTrue() {
        whenever(mediaPlayback.doesMediaPlaybackRequireUserGestureForUrl(EXAMPLE_URL)).thenReturn(true)
        testee.onPageStarted(webView, EXAMPLE_URL, null)
        assertTrue(webView.settings.mediaPlaybackRequiresUserGesture)
    }

    @Test
    fun whenOnPageFinishedCalledThenListenerNotified() {
        testee.onPageFinished(webView, EXAMPLE_URL)
        verify(listener).pageFinished(eq(webView), any(), eq(EXAMPLE_URL))
    }

    @Test
    fun whenOnPageFinishedCalledThenInjectJsCode() {
        assertEquals(0, jsPlugins.plugin.countFinished)
        testee.onPageFinished(webView, EXAMPLE_URL)
        assertEquals(1, jsPlugins.plugin.countFinished)
        assertEquals(0, jsPlugins.plugin.countStarted)
    }

    @Test
    fun whenOnPageStartedThenReturnActiveExperiments() {
        val captor = argumentCaptor<List<Toggle>>()
        testee.onPageStarted(webView, EXAMPLE_URL, null)
        verify(listener).pageStarted(any(), captor.capture())
        assertTrue(captor.firstValue.contains(mockToggle))
    }

    @Test
    fun whenPageFinishedThenCallListenerMethod() =
        runTest {
            val webView = TestWebView(context)

            testee.onPageFinished(webView, "example.com")

            verify(listener).pageFinished(eq(webView), any(), eq("example.com"))
        }

    @Test
    fun whenOnReceivedHttpAuthRequestThenListenerNotified() {
        val mockHandler = mock<HttpAuthHandler>()
        val authenticationRequest = BasicAuthenticationRequest(mockHandler, "example.com", EXAMPLE_URL, EXAMPLE_URL)
        webView.webViewUrl = EXAMPLE_URL
        testee.onReceivedHttpAuthRequest(webView, mockHandler, "example.com", EXAMPLE_URL)
        verify(listener).requiresAuthentication(authenticationRequest)
    }

    @Test
    fun whenShouldInterceptRequestForPostThenEventSentToLoginDetector() {
        val webResourceRequest = mock<WebResourceRequest>()
        whenever(webResourceRequest.method).thenReturn("POST")
        testee.shouldInterceptRequest(webView, webResourceRequest)
        verify(loginDetector).onEvent(WebNavigationEvent.ShouldInterceptRequest(webView, webResourceRequest))
    }

    @Test
    fun whenShouldInterceptRequestForNonPostThenEventNotSentToLoginDetector() {
        val webResourceRequest = mock<WebResourceRequest>()
        whenever(webResourceRequest.method).thenReturn("GET")
        testee.shouldInterceptRequest(webView, webResourceRequest)
        verify(loginDetector, never()).onEvent(any())
    }

    @Test
    fun whenShouldInterceptRequestThenShouldInterceptWithUri() {
        TestScope().launch {
            val webResourceRequest = mock<WebResourceRequest>()
            testee.shouldInterceptRequest(webView, webResourceRequest)
            verify(requestInterceptor).shouldIntercept(any(), any(), any<Uri>(), any())
        }
    }

    @Test
    fun whenRenderProcessGoneDueToCrashThenReporterToldItCrashed() {
        val detail: RenderProcessGoneDetail = mock()
        whenever(detail.didCrash()).thenReturn(true)
        testee.onRenderProcessGone(webView, detail)
        verify(renderProcessGoneReporter).onRenderProcessGone(didCrash = true)
    }

    @Test
    fun whenRenderProcessGoneDueToNonCrashThenReporterToldItWasKilled() {
        val detail: RenderProcessGoneDetail = mock()
        whenever(detail.didCrash()).thenReturn(false)
        testee.onRenderProcessGone(webView, detail)
        verify(renderProcessGoneReporter).onRenderProcessGone(didCrash = false)
    }

    @Test
    fun whenRenderProcessGoneThenEmitEventIntoListener() {
        val detail: RenderProcessGoneDetail = mock()
        whenever(detail.didCrash()).thenReturn(true)
        testee.onRenderProcessGone(webView, detail)
        verify(listener, times(1)).recoverFromRenderProcessGone()
    }

    @Test
    fun whenRenderProcessCrashesDuringPageLoadThenManagerOnPageLoadFailedCalled() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        val tabId = "test-tab-crash"
        val url = "https://crash-example.com"
        val detail: RenderProcessGoneDetail = mock()
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(TestBackForwardList())
        whenever(mockWebView.settings).thenReturn(mock())
        whenever(mockWebView.url).thenReturn(url)
        whenever(detail.didCrash()).thenReturn(true)
        whenever(listener.getCurrentTabId()).thenReturn(tabId)
        whenever(listener.isTabInForeground()).thenReturn(true)

        testee.onPageStarted(mockWebView, url, null)
        testee.onRenderProcessGone(mockWebView, detail)

        val navigationId = startedNavigationId()
        val tabIdCaptor = argumentCaptor<String>()
        val navigationIdCaptor = argumentCaptor<Long>()
        val errorCaptor = argumentCaptor<String>()

        verify(pageLoadWideEvent).onPageLoadFinished(
            tabId = tabIdCaptor.capture(),
            navigationId = navigationIdCaptor.capture(),
            errorDescription = errorCaptor.capture(),
            isTabInForegroundOnFinish = any(),
            activeRequestsOnLoadStart = any(),
            concurrentRequestsOnFinish = any(),
        )

        assertEquals(tabId, tabIdCaptor.firstValue)
        assertEquals(navigationId, navigationIdCaptor.firstValue)
        assertEquals("ERROR_RENDERER_CRASHED", errorCaptor.firstValue)
    }

    @Test
    fun whenRenderProcessKilledDuringPageLoadThenManagerOnPageLoadFailedCalled() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        val tabId = "test-tab-killed"
        val url = "https://killed-example.com"
        val detail: RenderProcessGoneDetail = mock()
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(TestBackForwardList())
        whenever(mockWebView.settings).thenReturn(mock())
        whenever(mockWebView.url).thenReturn(url)
        whenever(detail.didCrash()).thenReturn(false)
        whenever(listener.getCurrentTabId()).thenReturn(tabId)
        whenever(listener.isTabInForeground()).thenReturn(true)

        testee.onPageStarted(mockWebView, url, null)
        testee.onRenderProcessGone(mockWebView, detail)

        val navigationId = startedNavigationId()
        val tabIdCaptor = argumentCaptor<String>()
        val navigationIdCaptor = argumentCaptor<Long>()
        val errorCaptor = argumentCaptor<String>()

        verify(pageLoadWideEvent).onPageLoadFinished(
            tabId = tabIdCaptor.capture(),
            navigationId = navigationIdCaptor.capture(),
            errorDescription = errorCaptor.capture(),
            isTabInForegroundOnFinish = any(),
            activeRequestsOnLoadStart = any(),
            concurrentRequestsOnFinish = any(),
        )

        assertEquals(tabId, tabIdCaptor.firstValue)
        assertEquals(navigationId, navigationIdCaptor.firstValue)
        assertEquals("ERROR_RENDERER_KILLED", errorCaptor.firstValue)
    }

    @Test
    fun whenRenderProcessGoneWithNoActivePageLoadThenManagerOnPageLoadFailedNotCalled() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        val detail: RenderProcessGoneDetail = mock()
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(TestBackForwardList())
        whenever(mockWebView.settings).thenReturn(mock())
        whenever(detail.didCrash()).thenReturn(true)

        // Don't call onPageStarted - this.start should be null
        testee.onRenderProcessGone(mockWebView, detail)

        verify(pageLoadWideEvent, never()).onPageLoadFinished(
            any(),
            any(),
            any(),
            any(),
            any(),
            any(),
        )
    }

    @Test
    fun whenOnPageFinishedCalledIfUrlIsNullThenDoNotCallPrefetchIcon() {
        testee.onPageFinished(webView, null)
        verify(listener, never()).prefetchFavicon(any())
    }

    @Test
    fun whenOnPageFinishedCalledThenFlushCookies() {
        testee.onPageFinished(webView, null)
        verify(cookieManager).flush()
    }

    @Test
    fun whenOnPageStartedCalledThenInjectEmailAutofillJsCalled() {
        testee.onPageStarted(webView, null, null)
        verify(browserAutofillConfigurator).configureAutofillForCurrentPage(webView, null, BrowserMode.REGULAR)
    }

    @Test
    fun whenShouldOverrideThrowsExceptionThenRecordException() {
        val exception = RuntimeException()
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenThrow(exception)
        testee.shouldOverrideUrlLoading(webView, webResourceRequest)
        verify(crashLogger).logCrash(Crash(shortName = "m_webview_should_override", t = exception))
    }

    @Test
    fun whenSubscriptionLinkDetectedThenLaunchSubscriptionAndReturnTrue() {
        val urlType = SpecialUrlDetector.UrlType.ShouldLaunchSubscriptionLink
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)
        assertTrue(testee.shouldOverrideUrlLoading(webView, webResourceRequest))
        verify(subscriptions).launchSubscription(any(), any())
    }

    @Test
    fun whenSubscriptionLinkDetectedThenCloseTabIfBlank() {
        val urlType = SpecialUrlDetector.UrlType.ShouldLaunchSubscriptionLink
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)
        testee.shouldOverrideUrlLoading(webView, webResourceRequest)
        verify(listener).closeAndReturnToSourceIfBlankTab()
    }

    @Test
    fun whenDuckChatLinkDetectedThenLaunchDuckChatAndReturnTrue() {
        val urlType = SpecialUrlDetector.UrlType.ShouldLaunchDuckChatLink
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)
        whenever(webResourceRequest.url).thenReturn("https://duckduckgo.com/?q=example&ia=chat&duckai=5".toUri())
        assertTrue(testee.shouldOverrideUrlLoading(webView, webResourceRequest))

        verify(mockDuckChat).openDuckChatWithPrefill("example", DuckChatEntryPoint.DIRECT_URL)
    }

    @Test
    fun whenDuckChatLinkDetectedWithoutQueryThenLaunchDuckChatWithoutQueryAndReturnTrue() {
        val urlType = SpecialUrlDetector.UrlType.ShouldLaunchDuckChatLink
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)
        whenever(webResourceRequest.url).thenReturn("https://duckduckgo.com/?ia=chat".toUri())
        assertTrue(testee.shouldOverrideUrlLoading(webView, webResourceRequest))
        verify(mockDuckChat).openDuckChat(DuckChatEntryPoint.DIRECT_URL)
    }

    @Test
    fun whenDuckChatLinkIsLaunchedFromSerpThenSourceIsSerp() {
        val serpWebView: WebView = mock()
        whenever(serpWebView.originalUrl).thenReturn("https://duckduckgo.com/?q=privacy")
        whenever(mockDuckDuckGoUrlDetector.isDuckDuckGoQueryUrl(any())).thenReturn(true)
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any()))
            .thenReturn(SpecialUrlDetector.UrlType.ShouldLaunchDuckChatLink)
        whenever(webResourceRequest.url).thenReturn("https://duck.ai/".toUri())

        testee.shouldOverrideUrlLoading(serpWebView, webResourceRequest)

        verify(mockDuckChat).openDuckChat(DuckChatEntryPoint.SERP)
    }

    @Test
    fun whenDuckChatLinkIsLaunchedFromDuckDuckGoHomepageThenSourceIsDdgHomepage() {
        val homepageWebView: WebView = mock()
        whenever(homepageWebView.originalUrl).thenReturn("https://duckduckgo.com/")
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any()))
            .thenReturn(SpecialUrlDetector.UrlType.ShouldLaunchDuckChatLink)
        whenever(webResourceRequest.url).thenReturn("https://duck.ai/".toUri())

        testee.shouldOverrideUrlLoading(homepageWebView, webResourceRequest)

        verify(mockDuckChat).openDuckChat(DuckChatEntryPoint.DDG_HOMEPAGE)
    }

    @Test
    fun whenDuckChatLinkIsLaunchedFromDuckDuckGoChatPageThenSourceIsDirectUrl() {
        val chatPage = "https://duckduckgo.com/?ia=chat"
        val chatWebView: WebView = mock()
        whenever(chatWebView.originalUrl).thenReturn(chatPage)
        whenever(mockDuckChat.isDuckChatUrl(chatPage.toUri())).thenReturn(true)
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any()))
            .thenReturn(SpecialUrlDetector.UrlType.ShouldLaunchDuckChatLink)
        whenever(webResourceRequest.url).thenReturn("https://duck.ai/".toUri())

        testee.shouldOverrideUrlLoading(chatWebView, webResourceRequest)

        verify(mockDuckChat).openDuckChat(DuckChatEntryPoint.DIRECT_URL)
    }

    @Test
    fun whenInPageDuckChatLinkNavigatesInPlaceThenDirectUrlEntryIsReported() {
        val pageWebView: WebView = mock()
        whenever(pageWebView.originalUrl).thenReturn("https://example.com/page")
        whenever(pageWebView.url).thenReturn("https://example.com/page")
        whenever(webResourceRequest.url).thenReturn("https://duck.ai/?q=prefill".toUri())
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        whenever(webResourceRequest.hasGesture()).thenReturn(true)
        whenever(mockDuckChat.isDuckChatUrl("https://duck.ai/?q=prefill".toUri())).thenReturn(true)
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any()))
            .thenReturn(SpecialUrlDetector.UrlType.Web("https://duck.ai/?q=prefill"))

        testee.shouldOverrideUrlLoading(pageWebView, webResourceRequest)

        verify(mockDuckChat).reportDuckChatEntry(DuckChatEntryPoint.DIRECT_URL, opensNewTab = false, hasPrompt = false)
    }

    @Test
    fun whenDuckChatNavigationRedirectsThenEntryIsReportedOnceForTheNavigation() {
        val homepageUrl = "https://duckduckgo.com/"
        val duckChatUrl = "https://duck.ai/?q=prompt&prompt=1"
        val homepageWebView: WebView = mock()
        whenever(homepageWebView.originalUrl).thenReturn(homepageUrl)
        whenever(homepageWebView.url).thenReturn(homepageUrl)
        whenever(webResourceRequest.url).thenReturn(duckChatUrl.toUri())
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        whenever(webResourceRequest.isRedirect).thenReturn(false, true)
        whenever(webResourceRequest.hasGesture()).thenReturn(true, false)
        whenever(mockDuckChat.isDuckChatUrl(duckChatUrl.toUri())).thenReturn(true)
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any()))
            .thenReturn(SpecialUrlDetector.UrlType.Web(duckChatUrl))

        testee.shouldOverrideUrlLoading(homepageWebView, webResourceRequest)
        testee.shouldOverrideUrlLoading(homepageWebView, webResourceRequest)

        verify(mockDuckChat, times(1)).reportDuckChatEntry(
            DuckChatEntryPoint.DDG_HOMEPAGE,
            opensNewTab = false,
            hasPrompt = true,
        )
    }

    @Test
    fun whenDuckChatIsEnteredAgainAfterRedirectThenEntryIsReportedForTheNewNavigation() {
        val homepageUrl = "https://duckduckgo.com/"
        val duckChatUrl = "https://duck.ai/?q=prompt&prompt=1"
        val homepageWebView: WebView = mock()
        whenever(homepageWebView.originalUrl).thenReturn(homepageUrl)
        whenever(homepageWebView.url).thenReturn(homepageUrl)
        whenever(webResourceRequest.url).thenReturn(duckChatUrl.toUri())
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        whenever(webResourceRequest.isRedirect).thenReturn(false, true, false)
        whenever(webResourceRequest.hasGesture()).thenReturn(true, false, true)
        whenever(mockDuckChat.isDuckChatUrl(duckChatUrl.toUri())).thenReturn(true)
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any()))
            .thenReturn(SpecialUrlDetector.UrlType.Web(duckChatUrl))

        testee.shouldOverrideUrlLoading(homepageWebView, webResourceRequest)
        testee.shouldOverrideUrlLoading(homepageWebView, webResourceRequest)
        testee.shouldOverrideUrlLoading(homepageWebView, webResourceRequest)

        verify(mockDuckChat, times(2)).reportDuckChatEntry(
            DuckChatEntryPoint.DDG_HOMEPAGE,
            opensNewTab = false,
            hasPrompt = true,
        )
    }

    @Test
    fun whenDuckChatLinkDetectedAndExceptionThrownThenDoNotLaunchDuckChatAndReturnFalse() {
        val urlType = SpecialUrlDetector.UrlType.ShouldLaunchDuckChatLink
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)
        val mockUri: Uri = mock()
        whenever(mockUri.getQueryParameter(anyString())).thenThrow(RuntimeException())
        whenever(webResourceRequest.url).thenReturn(mockUri)
        assertFalse(testee.shouldOverrideUrlLoading(webView, webResourceRequest))
        verifyNoInteractions(mockDuckChat)
    }

    @Test
    fun whenMainFrameDuckChatUrlAndListenerHandlesInCustomTabThenReturnTrueAndDoNotClassify() {
        val url = "https://duck.ai/?q=example".toUri()
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        whenever(webResourceRequest.url).thenReturn(url)
        whenever(mockDuckChat.isDuckChatUrl(url)).thenReturn(true)
        whenever(listener.handleDuckChatUrlInCustomTab(url)).thenReturn(true)

        assertTrue(testee.shouldOverrideUrlLoading(webView, webResourceRequest))

        verify(listener).handleDuckChatUrlInCustomTab(url)
        verifyNoInteractions(specialUrlDetector)
    }

    @Test
    fun whenMainFrameDuckChatUrlButListenerDoesNotHandleThenFallThroughToClassification() {
        val url = "https://duck.ai/?q=example".toUri()
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        whenever(webResourceRequest.url).thenReturn(url)
        whenever(mockDuckChat.isDuckChatUrl(url)).thenReturn(true)
        whenever(listener.handleDuckChatUrlInCustomTab(url)).thenReturn(false)
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any()))
            .thenReturn(SpecialUrlDetector.UrlType.Web(url.toString()))

        assertFalse(testee.shouldOverrideUrlLoading(webView, webResourceRequest))

        verify(listener).handleDuckChatUrlInCustomTab(url)
        verify(specialUrlDetector).determineType(initiatingUrl = any(), uri = any())
    }

    @Test
    fun whenSubFrameDuckChatUrlThenListenerNotConsultedForCustomTabRedirect() {
        val url = "https://duck.ai/?q=example".toUri()
        whenever(webResourceRequest.isForMainFrame).thenReturn(false)
        whenever(webResourceRequest.url).thenReturn(url)
        whenever(mockDuckChat.isDuckChatUrl(url)).thenReturn(true)
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any()))
            .thenReturn(SpecialUrlDetector.UrlType.Web(url.toString()))

        testee.shouldOverrideUrlLoading(webView, webResourceRequest)

        verify(listener, never()).handleDuckChatUrlInCustomTab(any())
    }

    @Test
    fun whenShouldOverrideWithShouldNavigateToDuckPlayerSetOriginToSerpAuto() =
        runTest {
            val urlType = SpecialUrlDetector.UrlType.ShouldLaunchDuckPlayerLink("duck://player/1234".toUri())
            whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)
            whenever(webResourceRequest.isForMainFrame).thenReturn(true)
            whenever(webResourceRequest.isRedirect).thenReturn(false)
            whenever(webResourceRequest.url).thenReturn("www.youtube.com/watch?v=1234".toUri())
            whenever(mockDuckDuckGoUrlDetector.isDuckDuckGoUrl(any())).thenReturn(true)
            val mockClientProvider: ClientBrandHintProvider = mock()
            whenever(mockClientProvider.shouldChangeBranding(any())).thenReturn(false)
            testee.clientProvider = mockClientProvider
            doNothing().whenever(listener).willOverrideUrl(any())
            val mockWebView = getImmediatelyInvokedMockWebView()
            whenever(mockWebView.url).thenReturn("www.duckduckgo.com")
            openInNewTabFlow.emit(Off)

            assertFalse(testee.shouldOverrideUrlLoading(mockWebView, webResourceRequest))
            verify(mockDuckPlayer).setDuckPlayerOrigin(SERP_AUTO)
        }

    @Test
    fun whenShouldOverrideWithShouldNavigateToDuckPlayerButNotMainFrameDoNothing() =
        runTest {
            val urlType = SpecialUrlDetector.UrlType.ShouldLaunchDuckPlayerLink("duck://player/1234".toUri())
            whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)
            whenever(webResourceRequest.isForMainFrame).thenReturn(false)
            whenever(webResourceRequest.isRedirect).thenReturn(false)
            whenever(webResourceRequest.url).thenReturn("www.youtube.com/watch?v=1234".toUri())
            whenever(mockDuckDuckGoUrlDetector.isDuckDuckGoUrl(any())).thenReturn(true)
            val mockClientProvider: ClientBrandHintProvider = mock()
            whenever(mockClientProvider.shouldChangeBranding(any())).thenReturn(false)
            testee.clientProvider = mockClientProvider
            doNothing().whenever(listener).willOverrideUrl(any())
            val mockWebView = getImmediatelyInvokedMockWebView()
            whenever(mockWebView.url).thenReturn("www.duckduckgo.com")
            openInNewTabFlow.emit(Off)

            assertFalse(testee.shouldOverrideUrlLoading(mockWebView, webResourceRequest))
        }

    @Test
    fun whenShouldOverrideWithWebThenDoNotAddQueryParam() =
        runTest {
            val urlType = Web("www.youtube.com/watch?v=1234")
            whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)
            whenever(webResourceRequest.isForMainFrame).thenReturn(true)
            whenever(webResourceRequest.isRedirect).thenReturn(false)
            whenever(webResourceRequest.url).thenReturn("www.youtube.com/watch?v=1234".toUri())
            whenever(mockDuckDuckGoUrlDetector.isDuckDuckGoUrl(any())).thenReturn(true)
            val mockClientProvider: ClientBrandHintProvider = mock()
            whenever(mockClientProvider.shouldChangeBranding(any())).thenReturn(false)
            testee.clientProvider = mockClientProvider
            doNothing().whenever(listener).willOverrideUrl(any())
            val mockWebView = getImmediatelyInvokedMockWebView()
            whenever(mockWebView.url).thenReturn("www.duckduckgo.com")
            openInNewTabFlow.emit(Off)

            assertFalse(testee.shouldOverrideUrlLoading(mockWebView, webResourceRequest))
        }

    @Test
    fun whenAppLinkHopHaltsNavigationAfterWebHopThenWillOverrideUrlOnlyCalledForWebHop() =
        runTest {
            val webUrl = "http://example.com/hop1"
            val appLinkUrl = "http://app.example.com/hop2"
            val appLink = SpecialUrlDetector.UrlType.AppLink(uriString = appLinkUrl)
            whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(Web(webUrl), appLink)
            whenever(webResourceRequest.isForMainFrame).thenReturn(true)
            whenever(webResourceRequest.isRedirect).thenReturn(false)
            whenever(webResourceRequest.url).thenReturn(webUrl.toUri())
            whenever(mockDuckDuckGoUrlDetector.isDuckDuckGoUrl(any())).thenReturn(false)
            val mockClientProvider: ClientBrandHintProvider = mock()
            whenever(mockClientProvider.shouldChangeBranding(any())).thenReturn(false)
            testee.clientProvider = mockClientProvider
            doNothing().whenever(listener).willOverrideUrl(any())
            whenever(listener.handleAppLink(any(), any(), any(), anyOrNull())).thenReturn(true)
            val mockWebView = getImmediatelyInvokedMockWebView()
            openInNewTabFlow.emit(Off)

            assertFalse(testee.shouldOverrideUrlLoading(mockWebView, webResourceRequest))
            whenever(webResourceRequest.isRedirect).thenReturn(true)
            whenever(webResourceRequest.url).thenReturn(appLinkUrl.toUri())
            assertTrue(testee.shouldOverrideUrlLoading(mockWebView, webResourceRequest))

            verify(listener, times(1)).willOverrideUrl(webUrl)
            verify(listener, never()).willOverrideUrl(appLinkUrl)
            inOrder(listener) {
                verify(listener).onMainFrameNavigationDecided(true)
                verify(listener).onMainFrameNavigationDecided(false)
            }
            verify(listener).handleAppLink(eq(appLink), eq(true), eq(false), anyOrNull())
            verify(listener, never()).openLinkInNewTab(any())
            verify(listener, never()).onPageLoadTimeout()
        }

    @Test
    fun whenOnPageStartedThenNavigationCommittedNotifiedBeforePageStarted() =
        runTest {
            testee.onPageStarted(webView, EXAMPLE_URL, null)

            inOrder(listener) {
                verify(listener).onMainFrameNavigationCommitted()
                verify(listener).pageStarted(any(), any())
            }
        }

    @Test
    fun whenOnPageStartedForAboutBlankThenNavigationCommittedNotified() {
        testee.onPageStarted(webView, "about:blank", null)

        verify(listener).onMainFrameNavigationCommitted()
    }

    @Test
    fun whenPageStartedThenPageLoadEventGetsTheBatchingValueFromOneRead() {
        val mockWebView = pageLoadMockWebView()
        whenever(batchRequestSiteUpdatesToggle.isEnabled()).thenReturn(true, false)

        testee.onPageStarted(mockWebView, EXAMPLE_URL, null)

        val navigationId = startedNavigationId()
        verify(pageLoadWideEvent).onPageStarted(TAB_ID, EXAMPLE_URL, navigationId, true)
        verify(batchRequestSiteUpdatesToggle, times(1)).isEnabled()
    }

    @Test
    fun whenPageStartedWithBatchingOffThenPageLoadEventIsToldItIsOff() {
        val mockWebView = pageLoadMockWebView()
        whenever(batchRequestSiteUpdatesToggle.isEnabled()).thenReturn(false, true)

        testee.onPageStarted(mockWebView, EXAMPLE_URL, null)

        val navigationId = startedNavigationId()
        verify(pageLoadWideEvent).onPageStarted(TAB_ID, EXAMPLE_URL, navigationId, false)
    }

    @Test
    fun whenLoadRedirectsThenEachCommitReadsBatchingAgainForItsPageLoadEvent() {
        val mockWebView = pageLoadMockWebView()
        whenever(batchRequestSiteUpdatesToggle.isEnabled()).thenReturn(true, false)

        testee.onPageStarted(mockWebView, EXAMPLE_URL, null)
        testee.onPageStarted(mockWebView, SECOND_URL, null)

        val navigationIds = startedNavigationIds(2)
        verify(pageLoadWideEvent).onPageStarted(TAB_ID, EXAMPLE_URL, navigationIds[0], true)
        verify(pageLoadWideEvent).onPageStarted(TAB_ID, SECOND_URL, navigationIds[1], false)
        verify(batchRequestSiteUpdatesToggle, times(2)).isEnabled()
    }

    @Test
    fun whenPageStartedWithoutHistoryThenPageLoadEventStillGetsTheBatchingValue() {
        val mockWebView = pageLoadMockWebView()
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(null)
        whenever(batchRequestSiteUpdatesToggle.isEnabled()).thenReturn(true, false)

        testee.onPageStarted(mockWebView, EXAMPLE_URL, null)

        val navigationId = startedNavigationId()
        verify(pageLoadWideEvent).onPageStarted(TAB_ID, EXAMPLE_URL, navigationId, true)
        verify(listener, never()).pageStarted(any(), any())
    }

    @Test
    fun whenPageStartedWithoutUrlThenPageLoadEventIsNotToldABatchingValue() {
        val mockWebView = pageLoadMockWebView()
        whenever(batchRequestSiteUpdatesToggle.isEnabled()).thenReturn(true, false)

        testee.onPageStarted(mockWebView, null, null)

        verify(pageLoadWideEvent, never()).onPageStarted(any(), any(), any(), any())
    }

    @Test
    fun whenPageStartedIsInterceptedAsAppSchemeThenPageLoadEventIsNotToldABatchingValue() {
        val intentUrl = "intent://open/#Intent;scheme=myapp;package=com.example;end"
        val urlType = SpecialUrlDetector.UrlType.NonHttpAppLink(intentUrl, Intent(), null)
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)
        whenever(listener.handleNonHttpAppLink(any(), any())).thenReturn(true)
        whenever(listener.getCurrentTabId()).thenReturn(TAB_ID)
        whenever(batchRequestSiteUpdatesToggle.isEnabled()).thenReturn(true)

        testee.onPageStarted(webView, intentUrl, null)

        verify(pageLoadWideEvent, never()).onPageStarted(any(), any(), any(), any())
    }

    @Test
    fun whenOnPageFinishedForUrlOtherThanCommittedPageThenNavigationFinishedWithoutCommitNotifiedEvenIfProgressNotComplete() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        whenever(mockWebView.url).thenReturn("https://outgoing.example.com/")
        whenever(mockWebView.progress).thenReturn(0)

        testee.onPageFinished(mockWebView, EXAMPLE_URL)

        verify(listener).onNavigationFinishedWithoutCommit()
    }

    @Test
    fun whenOnPageFinishedForUrlOtherThanCommittedPageWithCompleteProgressThenNavigationFinishedWithoutCommitNotified() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        whenever(mockWebView.url).thenReturn("https://outgoing.example.com/")
        whenever(mockWebView.progress).thenReturn(100)
        whenever(mockWebView.settings).thenReturn(mock())
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(TestBackForwardList())

        testee.onPageFinished(mockWebView, EXAMPLE_URL)

        verify(listener).onNavigationFinishedWithoutCommit()
    }

    @Test
    fun whenOnPageFinishedForCommittedPageThenNavigationFinishedWithoutCommitNotNotified() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        whenever(mockWebView.url).thenReturn(EXAMPLE_URL)
        whenever(mockWebView.progress).thenReturn(100)
        whenever(mockWebView.settings).thenReturn(mock())
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(TestBackForwardList())

        testee.onPageFinished(mockWebView, EXAMPLE_URL)

        verify(listener, never()).onNavigationFinishedWithoutCommit()
    }

    @Test
    fun whenOnPageFinishedForAboutBlankThenNavigationFinishedWithoutCommitNotNotified() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        whenever(mockWebView.url).thenReturn(EXAMPLE_URL)

        testee.onPageFinished(mockWebView, "about:blank")

        verify(listener, never()).onNavigationFinishedWithoutCommit()
    }

    @Test
    fun whenOnPageFinishedWithNoCommittedPageThenNavigationFinishedWithoutCommitNotified() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        whenever(mockWebView.url).thenReturn(null)

        testee.onPageFinished(mockWebView, EXAMPLE_URL)

        verify(listener).onNavigationFinishedWithoutCommit()
    }

    @Test
    fun whenOnPageFinishedWithNullUrlThenNavigationFinishedWithoutCommitNotNotified() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        whenever(mockWebView.url).thenReturn(EXAMPLE_URL)

        testee.onPageFinished(mockWebView, null)

        verify(listener, never()).onNavigationFinishedWithoutCommit()
    }

    @Test
    fun whenMainFrameWebUrlLoadsInTabThenNavigationDecidedAsLoadingInThisTab() {
        givenMainFrameRequestRoutedTo(Web(EXAMPLE_URL))

        assertFalse(testee.shouldOverrideUrlLoading(webView, webResourceRequest))

        verify(listener, times(1)).onMainFrameNavigationDecided(true)
        verify(listener, never()).onMainFrameNavigationDecided(false)
    }

    @Test
    fun whenMainFrameAppLinkHandledExternallyThenNavigationDecidedAsLeavingThisTab() {
        val appLink = SpecialUrlDetector.UrlType.AppLink(uriString = EXAMPLE_URL)
        givenMainFrameRequestRoutedTo(appLink)
        whenever(listener.handleAppLink(any(), any(), any(), anyOrNull())).thenReturn(true)

        assertTrue(testee.shouldOverrideUrlLoading(webView, webResourceRequest))

        verify(listener, times(1)).onMainFrameNavigationDecided(false)
        verify(listener, never()).onMainFrameNavigationDecided(true)
    }

    @Test
    fun whenMainFrameEmailLinkThenNavigationDecidedAsLeavingThisTab() {
        givenMainFrameRequestRoutedTo(SpecialUrlDetector.UrlType.Email("mailto:someone@example.com"))

        assertTrue(testee.shouldOverrideUrlLoading(webView, webResourceRequest))

        verify(listener, times(1)).onMainFrameNavigationDecided(false)
        verify(listener, never()).onMainFrameNavigationDecided(true)
    }

    @Test
    fun whenMainFrameNonHttpAppLinkHandledThenNavigationDecidedAsLeavingThisTab() {
        givenMainFrameRequestRoutedTo(SpecialUrlDetector.UrlType.NonHttpAppLink(EXAMPLE_URL, Intent(), EXAMPLE_URL))
        whenever(listener.handleNonHttpAppLink(any(), any())).thenReturn(true)

        assertTrue(testee.shouldOverrideUrlLoading(webView, webResourceRequest))

        verify(listener, times(1)).onMainFrameNavigationDecided(false)
        verify(listener, never()).onMainFrameNavigationDecided(true)
    }

    @Test
    fun whenMainFrameOpensInNewTabThenNavigationDecidedAsLeavingThisTab() =
        runTest {
            openInNewTabFlow.emit(On)
            givenMainFrameRequestRoutedTo(SpecialUrlDetector.UrlType.ShouldLaunchDuckPlayerLink(EXAMPLE_URL.toUri()))
            whenever(mockDuckPlayer.shouldOpenDuckPlayerInNewTab()).thenReturn(On)

            assertTrue(testee.shouldOverrideUrlLoading(webView, webResourceRequest))

            verify(listener).openLinkInNewTab(EXAMPLE_URL.toUri())
            verify(listener, times(1)).onMainFrameNavigationDecided(false)
            verify(listener, never()).onMainFrameNavigationDecided(true)
        }

    @Test
    fun whenSubFrameRequestThenNavigationNeverDecided() {
        givenMainFrameRequestRoutedTo(Web(EXAMPLE_URL))
        whenever(webResourceRequest.isForMainFrame).thenReturn(false)

        testee.shouldOverrideUrlLoading(webView, webResourceRequest)

        verify(listener, never()).onMainFrameNavigationDecided(any())
    }

    private fun givenMainFrameRequestRoutedTo(urlType: SpecialUrlDetector.UrlType) {
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)
        whenever(webResourceRequest.url).thenReturn(EXAMPLE_URL.toUri())
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        whenever(webResourceRequest.isRedirect).thenReturn(false)
        testee.clientProvider = mock()
    }

    @Test
    fun whenAppLinkDetectedAndIsHandledThenReturnTrue() {
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = EXAMPLE_URL)
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)
        whenever(webResourceRequest.isRedirect).thenReturn(false)
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        whenever(listener.handleAppLink(any(), any(), any(), anyOrNull())).thenReturn(true)
        assertTrue(testee.shouldOverrideUrlLoading(webView, webResourceRequest))
        verify(listener).handleAppLink(eq(urlType), eq(true), eq(false), anyOrNull())
    }

    @Test
    fun whenAppLinkDetectedAndIsNotHandledThenReturnFalse() {
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = EXAMPLE_URL)
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)
        whenever(webResourceRequest.isRedirect).thenReturn(false)
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        whenever(listener.handleAppLink(any(), any(), any(), anyOrNull())).thenReturn(false)
        assertFalse(testee.shouldOverrideUrlLoading(webView, webResourceRequest))
        verify(listener).handleAppLink(eq(urlType), eq(true), eq(false), anyOrNull())
    }

    @Test
    fun whenAppLinkDetectedAndListenerIsNullThenReturnFalse() {
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any()))
            .thenReturn(SpecialUrlDetector.UrlType.AppLink(uriString = EXAMPLE_URL))
        testee.webViewClientListener = null
        assertFalse(testee.shouldOverrideUrlLoading(webView, webResourceRequest))
        verify(listener, never()).handleAppLink(any(), any(), any(), anyOrNull())
    }

    @Test
    fun whenAppLinkDetectedThenHasGestureForwardedFromRequest() {
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = EXAMPLE_URL)
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)
        whenever(webResourceRequest.isRedirect).thenReturn(false)
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        whenever(webResourceRequest.hasGesture()).thenReturn(true)
        whenever(listener.handleAppLink(any(), any(), any(), anyOrNull())).thenReturn(true)
        testee.shouldOverrideUrlLoading(webView, webResourceRequest)
        verify(listener).handleAppLink(eq(urlType), eq(true), eq(true), anyOrNull())
    }

    @Test
    fun whenAppLinkReachedByRedirectThenUrlOfPageBeingLeftForwardedAsSourceUrl() {
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = "https://www.example.com/articles/1")
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)
        whenever(webResourceRequest.isRedirect).thenReturn(true)
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        whenever(listener.handleAppLink(any(), any(), any(), anyOrNull())).thenReturn(true)
        webView.webViewUrl = "https://www.example.com/client/mobile?payload=abc"
        testee.shouldOverrideUrlLoading(webView, webResourceRequest)
        verify(listener).handleAppLink(eq(urlType), eq(true), eq(false), eq("https://www.example.com/client/mobile?payload=abc"))
    }

    @Test
    fun whenAppLinkReachedByRedirectFromUserInitiatedNavigationThenHasGestureIsTrue() {
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = EXAMPLE_URL)
        whenever(listener.handleAppLink(any(), any(), any(), anyOrNull())).thenReturn(true)

        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any()))
            .thenReturn(SpecialUrlDetector.UrlType.Web(EXAMPLE_URL))
        val userInitiated = mock<WebResourceRequest>()
        whenever(userInitiated.url).thenReturn(EXAMPLE_URL.toUri())
        whenever(userInitiated.isForMainFrame).thenReturn(true)
        whenever(userInitiated.isRedirect).thenReturn(false)
        whenever(userInitiated.hasGesture()).thenReturn(true)
        testee.shouldOverrideUrlLoading(webView, userInitiated)

        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        whenever(webResourceRequest.isRedirect).thenReturn(true)
        whenever(webResourceRequest.hasGesture()).thenReturn(false)
        testee.shouldOverrideUrlLoading(webView, webResourceRequest)

        verify(listener).handleAppLink(eq(urlType), eq(true), eq(true), anyOrNull())
    }

    @Test
    fun whenPostWithGestureRedirectsToAppLinkThenHasGestureIsTrue() {
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = EXAMPLE_URL)
        whenever(listener.handleAppLink(any(), any(), any(), anyOrNull())).thenReturn(true)
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)

        interceptMainFramePost(hasGesture = true)

        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        whenever(webResourceRequest.isRedirect).thenReturn(true)
        whenever(webResourceRequest.hasGesture()).thenReturn(false)
        testee.shouldOverrideUrlLoading(webView, webResourceRequest)

        verify(listener).handleAppLink(eq(urlType), eq(true), eq(true), anyOrNull())
    }

    @Test
    fun whenPostWithoutGestureRedirectsToAppLinkThenHasGestureIsFalse() {
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = EXAMPLE_URL)
        whenever(listener.handleAppLink(any(), any(), any(), anyOrNull())).thenReturn(true)
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)

        interceptMainFramePost(hasGesture = false)

        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        whenever(webResourceRequest.isRedirect).thenReturn(true)
        whenever(webResourceRequest.hasGesture()).thenReturn(false)
        testee.shouldOverrideUrlLoading(webView, webResourceRequest)

        verify(listener).handleAppLink(eq(urlType), eq(true), eq(false), anyOrNull())
    }

    private fun interceptMainFramePost(
        hasGesture: Boolean,
        postUrl: String = EXAMPLE_URL,
    ) {
        val post = mock<WebResourceRequest>()
        whenever(post.url).thenReturn(postUrl.toUri())
        whenever(post.method).thenReturn("POST")
        whenever(post.isForMainFrame).thenReturn(true)
        whenever(post.isRedirect).thenReturn(false)
        whenever(post.hasGesture()).thenReturn(hasGesture)
        testee.shouldInterceptRequest(webView, post)
    }

    @Test
    fun whenGesturedPostResponseCommittedButPageStartedNotDeliveredThenScriptNavigationToAppLinkHasGestureIsTrue() {
        val urlType = stubAppLink()

        (webView as TestWebView).webViewUrl = FORM_PAGE_URL
        interceptMainFramePost(hasGesture = true, postUrl = POST_RESPONSE_URL)
        (webView as TestWebView).webViewUrl = POST_RESPONSE_URL
        overrideMainFrameNonRedirect()

        verify(listener).handleAppLink(eq(urlType), eq(true), eq(true), anyOrNull())
    }

    @Test
    fun whenSelfPostingFormScriptNavigatesToAppLinkBeforePageStartedThenHasGestureIsFalse() {
        val urlType = stubAppLink()

        (webView as TestWebView).webViewUrl = POST_RESPONSE_URL
        interceptMainFramePost(hasGesture = true, postUrl = POST_RESPONSE_URL)
        overrideMainFrameNonRedirect()

        verify(listener).handleAppLink(eq(urlType), eq(true), eq(false), anyOrNull())
    }

    @Test
    fun whenGesturedPostPendingAndWebViewStillOnFormPageThenScriptNavigationToAppLinkHasGestureIsFalse() {
        val urlType = stubAppLink()

        (webView as TestWebView).webViewUrl = FORM_PAGE_URL
        interceptMainFramePost(hasGesture = true, postUrl = POST_RESPONSE_URL)
        overrideMainFrameNonRedirect()

        verify(listener).handleAppLink(eq(urlType), eq(true), eq(false), anyOrNull())
    }

    private fun stubAppLink(): SpecialUrlDetector.UrlType.AppLink {
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = EXAMPLE_URL)
        whenever(listener.handleAppLink(any(), any(), any(), anyOrNull())).thenReturn(true)
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)
        return urlType
    }

    @Test
    fun whenGesturedPostResponsePageImmediatelyScriptNavigatesToAppLinkThenHasGestureIsTrue() {
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = EXAMPLE_URL)
        whenever(listener.handleAppLink(any(), any(), any(), anyOrNull())).thenReturn(true)
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)

        interceptMainFramePost(hasGesture = true)
        (webView as TestWebView).originalUrlOverride = EXAMPLE_URL
        testee.onPageStarted(webView, EXAMPLE_URL, null)

        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        whenever(webResourceRequest.isRedirect).thenReturn(false)
        whenever(webResourceRequest.hasGesture()).thenReturn(false)
        testee.shouldOverrideUrlLoading(webView, webResourceRequest)
        testee.onPageFinished(webView, EXAMPLE_URL)

        verify(listener).handleAppLink(eq(urlType), eq(true), eq(true), anyOrNull())
    }

    @Test
    fun whenPageLoadedWithoutGestureScriptNavigatesToAppLinkThenHasGestureIsFalse() {
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = EXAMPLE_URL)
        whenever(listener.handleAppLink(any(), any(), any(), anyOrNull())).thenReturn(true)
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)

        (webView as TestWebView).originalUrlOverride = POST_RESPONSE_URL
        testee.onPageStarted(webView, POST_RESPONSE_URL, null)

        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        whenever(webResourceRequest.isRedirect).thenReturn(false)
        whenever(webResourceRequest.hasGesture()).thenReturn(false)
        testee.shouldOverrideUrlLoading(webView, webResourceRequest)
        testee.onPageFinished(webView, POST_RESPONSE_URL)

        verify(listener).handleAppLink(eq(urlType), eq(true), eq(false), anyOrNull())
    }

    @Test
    fun whenPostWithGestureRedirectsThroughIntermediatePageToAppLinkThenHasGestureIsTrue() {
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = EXAMPLE_URL)
        whenever(listener.handleAppLink(any(), any(), any(), anyOrNull())).thenReturn(true)
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any()))
            .thenReturn(SpecialUrlDetector.UrlType.Web(POST_RESPONSE_URL))
        interceptMainFramePost(hasGesture = true)

        overrideMainFrameRedirect()

        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)
        overrideMainFrameRedirect()

        verify(listener).handleAppLink(eq(urlType), eq(true), eq(true), anyOrNull())
    }

    @Test
    fun whenMultiStepLoginPostsWithGestureThenSecondPostRedirectsToAppLinkThenHasGestureIsTrue() {
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = EXAMPLE_URL)
        whenever(listener.handleAppLink(any(), any(), any(), anyOrNull())).thenReturn(true)
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any()))
            .thenReturn(SpecialUrlDetector.UrlType.Web(POST_RESPONSE_URL))
        interceptMainFramePost(hasGesture = true)
        overrideMainFrameRedirect()
        loadLandingPage()

        interceptMainFramePost(hasGesture = true)
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)
        overrideMainFrameRedirect()

        verify(listener).handleAppLink(eq(urlType), eq(true), eq(true), anyOrNull())
    }

    @Test
    fun whenGesturedPostLandsOnPageThatAutoSubmitsSecondPostWithoutGestureThenAppLinkHasGestureIsFalse() {
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = EXAMPLE_URL)
        whenever(listener.handleAppLink(any(), any(), any(), anyOrNull())).thenReturn(true)
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any()))
            .thenReturn(SpecialUrlDetector.UrlType.Web(POST_RESPONSE_URL))
        interceptMainFramePost(hasGesture = true)
        overrideMainFrameRedirect()
        loadLandingPage()

        interceptMainFramePost(hasGesture = false)
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)
        overrideMainFrameRedirect()

        verify(listener).handleAppLink(eq(urlType), eq(true), eq(false), anyOrNull())
    }

    @Test
    fun whenGesturedPostNavigationToggleDisabledThenPostRedirectToAppLinkHasGestureIsFalse() = runTest {
        gesturedPostNavigationEnabledFlow.emit(false)
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = EXAMPLE_URL)
        whenever(listener.handleAppLink(any(), any(), any(), anyOrNull())).thenReturn(true)
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)

        interceptMainFramePost(hasGesture = true)
        overrideMainFrameRedirect()

        verify(listener).handleAppLink(eq(urlType), eq(true), eq(false), anyOrNull())
    }

    @Test
    fun whenSecondAppLinkOverrideFollowsGesturedPostHandoffThenHasGestureIsFalse() {
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = EXAMPLE_URL)
        whenever(listener.handleAppLink(any(), any(), any(), anyOrNull())).thenReturn(true)
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)

        interceptMainFramePost(hasGesture = true)
        overrideMainFrameRedirect()
        whenever(webResourceRequest.isRedirect).thenReturn(false)
        testee.shouldOverrideUrlLoading(webView, webResourceRequest)

        val inOrder = inOrder(listener)
        inOrder.verify(listener).handleAppLink(eq(urlType), eq(true), eq(true), anyOrNull())
        inOrder.verify(listener).handleAppLink(eq(urlType), eq(true), eq(false), anyOrNull())
    }

    @Test
    fun whenGesturedPostIsFollowedByNonRedirectWebNavigationThenLaterRedirectToAppLinkHasGestureIsFalse() {
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = EXAMPLE_URL)
        whenever(listener.handleAppLink(any(), any(), any(), anyOrNull())).thenReturn(true)
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any()))
            .thenReturn(SpecialUrlDetector.UrlType.Web(POST_RESPONSE_URL))
        interceptMainFramePost(hasGesture = true)

        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        whenever(webResourceRequest.isRedirect).thenReturn(false)
        whenever(webResourceRequest.hasGesture()).thenReturn(false)
        testee.shouldOverrideUrlLoading(webView, webResourceRequest)

        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)
        overrideMainFrameRedirect()

        verify(listener).handleAppLink(eq(urlType), eq(true), eq(false), anyOrNull())
    }

    @Test
    fun whenGesturedPostNeverStartsResponseThenScriptNavigationToAppLinkHasGestureIsFalse() {
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = EXAMPLE_URL)
        whenever(listener.handleAppLink(any(), any(), any(), anyOrNull())).thenReturn(true)
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)

        interceptMainFramePost(hasGesture = true)
        overrideMainFrameNonRedirect()

        verify(listener).handleAppLink(eq(urlType), eq(true), eq(false), anyOrNull())
    }

    @Test
    fun whenGesturedPostIsFollowedByTypedUrlInterceptThenRedirectToAppLinkHasGestureIsFalse() {
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = EXAMPLE_URL)
        whenever(listener.handleAppLink(any(), any(), any(), anyOrNull())).thenReturn(true)
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)

        interceptMainFramePost(hasGesture = true)
        interceptMainFrameGet(TYPED_URL)
        overrideMainFrameRedirect()

        verify(listener).handleAppLink(eq(urlType), eq(true), eq(false), anyOrNull())
    }

    @Test
    fun whenGesturedPostIsFollowedByPageStartedForOtherUrlThenNonRedirectAppLinkHasGestureIsFalse() {
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = EXAMPLE_URL)
        whenever(listener.handleAppLink(any(), any(), any(), anyOrNull())).thenReturn(true)
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)

        interceptMainFramePost(hasGesture = true)
        testee.onPageStarted(webView, TYPED_URL, null)
        overrideMainFrameNonRedirect()

        verify(listener).handleAppLink(eq(urlType), eq(true), eq(false), anyOrNull())
    }

    @Test
    fun whenFormPageFinishesLateBeforeGesturedPostResponseStartsThenRedirectToAppLinkHasGestureIsTrue() {
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = EXAMPLE_URL)
        whenever(listener.handleAppLink(any(), any(), any(), anyOrNull())).thenReturn(true)
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)

        interceptMainFramePost(hasGesture = true)
        testee.onPageFinished(webView, FORM_PAGE_URL)
        overrideMainFrameRedirect()

        verify(listener).handleAppLink(eq(urlType), eq(true), eq(true), anyOrNull())
    }

    @Test
    fun whenPrefetchInterceptFollowsGesturedPostThenRedirectToAppLinkHasGestureIsTrue() {
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = EXAMPLE_URL)
        whenever(listener.handleAppLink(any(), any(), any(), anyOrNull())).thenReturn(true)
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)

        interceptMainFramePost(hasGesture = true)
        interceptMainFrameGet(TYPED_URL, headers = mapOf("Sec-Purpose" to "prefetch"))
        overrideMainFrameRedirect()

        verify(listener).handleAppLink(eq(urlType), eq(true), eq(true), anyOrNull())
    }

    @Test
    fun whenGesturedPostResponseUrlDiffersOnlyByFragmentThenScriptNavigationToAppLinkHasGestureIsTrue() {
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = EXAMPLE_URL)
        whenever(listener.handleAppLink(any(), any(), any(), anyOrNull())).thenReturn(true)
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)

        interceptMainFramePost(hasGesture = true)
        testee.onPageStarted(webView, "$EXAMPLE_URL#section", null)
        overrideMainFrameNonRedirect()

        verify(listener).handleAppLink(eq(urlType), eq(true), eq(true), anyOrNull())
    }

    @Test
    fun whenGesturedPostRedirectsToLandingThatScriptNavigatesToAppLinkBeforePageStartedThenHasGestureIsTrue() {
        verifyScriptNavigationAfterRedirectHopBeforePageStarted(POST_RESPONSE_URL, expectedGesture = true)
    }

    @Test
    fun whenGesturedPostRedirectsToLandingWithFragmentThatScriptNavigatesToAppLinkBeforePageStartedThenHasGestureIsTrue() {
        verifyScriptNavigationAfterRedirectHopBeforePageStarted("$POST_RESPONSE_URL#done", expectedGesture = true)
    }

    @Test
    fun whenGesturedPostResponseIsPendingThenScriptNavigationFromFormPageToAppLinkHasGestureIsFalse() {
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = EXAMPLE_URL)
        whenever(listener.handleAppLink(any(), any(), any(), anyOrNull())).thenReturn(true)
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)

        interceptMainFramePost(hasGesture = true)
        overrideMainFrameNonRedirect()

        verify(listener).handleAppLink(eq(urlType), eq(true), eq(false), anyOrNull())
    }

    @Test
    fun whenGesturedPostRedirectLandingFinishedThenLaterScriptNavigationToAppLinkHasGestureIsFalse() {
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = EXAMPLE_URL)
        whenever(listener.handleAppLink(any(), any(), any(), anyOrNull())).thenReturn(true)
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any()))
            .thenReturn(SpecialUrlDetector.UrlType.Web(POST_RESPONSE_URL), urlType)

        interceptMainFramePost(hasGesture = true)
        overrideMainFrameRedirect()
        loadLandingPage()
        overrideMainFrameNonRedirect()

        verify(listener).handleAppLink(eq(urlType), eq(true), eq(false), anyOrNull())
    }

    @Test
    fun whenGesturedPostRedirectsAndPageStartsOnDifferentUrlThenScriptNavigationToAppLinkHasGestureIsFalse() {
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = EXAMPLE_URL)
        whenever(listener.handleAppLink(any(), any(), any(), anyOrNull())).thenReturn(true)
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any()))
            .thenReturn(SpecialUrlDetector.UrlType.Web(POST_RESPONSE_URL), urlType)

        interceptMainFramePost(hasGesture = true)
        overrideMainFrameRedirect()
        testee.onPageStarted(webView, "https://other.example.com/", null)
        overrideMainFrameNonRedirect()

        verify(listener).handleAppLink(eq(urlType), eq(true), eq(false), anyOrNull())
    }

    private fun verifyScriptNavigationAfterRedirectHopBeforePageStarted(
        redirectTarget: String,
        expectedGesture: Boolean,
    ) {
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = EXAMPLE_URL)
        whenever(listener.handleAppLink(any(), any(), any(), anyOrNull())).thenReturn(true)
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any()))
            .thenReturn(SpecialUrlDetector.UrlType.Web(redirectTarget), urlType)

        interceptMainFramePost(hasGesture = true)
        overrideMainFrameRedirect(redirectTarget)
        overrideMainFrameNonRedirect()

        verify(listener).handleAppLink(eq(urlType), eq(true), eq(expectedGesture), anyOrNull())
    }

    @Test
    fun whenGesturedPostRedirectsToNonHttpAppLinkThenLaterScriptNavigationToAppLinkHasGestureIsFalse() {
        val nonHttp = SpecialUrlDetector.UrlType.NonHttpAppLink("example://callback", Intent(), null)
        val appLink = SpecialUrlDetector.UrlType.AppLink(uriString = EXAMPLE_URL)
        whenever(listener.handleNonHttpAppLink(any(), any())).thenReturn(true)
        whenever(listener.handleAppLink(any(), any(), any(), anyOrNull())).thenReturn(true)
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(nonHttp)
        interceptMainFramePost(hasGesture = true)
        overrideMainFrameRedirect()

        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(appLink)
        overrideMainFrameNonRedirect()

        verify(listener).handleNonHttpAppLink(eq(nonHttp), any())
        verify(listener).handleAppLink(eq(appLink), eq(true), eq(false), anyOrNull())
    }

    @Test
    fun whenGesturedPostRedirectsToNonHttpAppLinkThenLaterRedirectToAppLinkHasGestureIsFalse() {
        val nonHttp = SpecialUrlDetector.UrlType.NonHttpAppLink("example://callback", Intent(), null)
        val appLink = SpecialUrlDetector.UrlType.AppLink(uriString = EXAMPLE_URL)
        whenever(listener.handleNonHttpAppLink(any(), any())).thenReturn(true)
        whenever(listener.handleAppLink(any(), any(), any(), anyOrNull())).thenReturn(true)
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(nonHttp)
        interceptMainFramePost(hasGesture = true)
        overrideMainFrameRedirect()

        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(appLink)
        overrideMainFrameRedirect()

        verify(listener).handleNonHttpAppLink(eq(nonHttp), any())
        verify(listener).handleAppLink(eq(appLink), eq(true), eq(false), anyOrNull())
    }

    @Test
    fun whenRedirectToNonHttpAppLinkHasNoGestureThenHandleNonHttpAppLinkIsStillCalled() {
        val nonHttp = SpecialUrlDetector.UrlType.NonHttpAppLink("example://callback", Intent(), null)
        whenever(listener.handleNonHttpAppLink(any(), any())).thenReturn(true)
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(nonHttp)

        interceptMainFramePost(hasGesture = false)
        overrideMainFrameRedirect()

        verify(listener).handleNonHttpAppLink(nonHttp, hasGesture = false)
    }

    @Test
    fun whenGesturedPostRedirectsToNonHttpAppLinkThenHandleNonHttpAppLinkReceivesGesture() {
        val nonHttp = SpecialUrlDetector.UrlType.NonHttpAppLink("example://callback", Intent(), null)
        whenever(listener.handleNonHttpAppLink(any(), any())).thenReturn(true)
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(nonHttp)

        interceptMainFramePost(hasGesture = true)
        overrideMainFrameRedirect()

        verify(listener).handleNonHttpAppLink(nonHttp, hasGesture = true)
    }

    private fun interceptMainFrameGet(
        url: String,
        headers: Map<String, String> = emptyMap(),
    ) {
        val get = mock<WebResourceRequest>()
        whenever(get.url).thenReturn(url.toUri())
        whenever(get.method).thenReturn("GET")
        whenever(get.isForMainFrame).thenReturn(true)
        whenever(get.isRedirect).thenReturn(false)
        whenever(get.hasGesture()).thenReturn(false)
        whenever(get.requestHeaders).thenReturn(headers)
        testee.shouldInterceptRequest(webView, get)
    }

    private fun overrideMainFrameNonRedirect() {
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        whenever(webResourceRequest.isRedirect).thenReturn(false)
        whenever(webResourceRequest.hasGesture()).thenReturn(false)
        testee.shouldOverrideUrlLoading(webView, webResourceRequest)
    }

    private fun overrideMainFrameRedirect(target: String = POST_RESPONSE_URL) {
        whenever(webResourceRequest.url).thenReturn(target.toUri())
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        whenever(webResourceRequest.isRedirect).thenReturn(true)
        whenever(webResourceRequest.hasGesture()).thenReturn(false)
        testee.shouldOverrideUrlLoading(webView, webResourceRequest)
    }

    private fun loadLandingPage() {
        (webView as TestWebView).originalUrlOverride = POST_RESPONSE_URL
        testee.onPageStarted(webView, POST_RESPONSE_URL, null)
        testee.onPageFinished(webView, POST_RESPONSE_URL)
    }

    @Test
    fun whenAppLinkReachedByRedirectAndNoPrecedingNavigationThenHasGestureIsFalse() {
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = EXAMPLE_URL)
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)
        whenever(listener.handleAppLink(any(), any(), any(), anyOrNull())).thenReturn(true)

        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        whenever(webResourceRequest.isRedirect).thenReturn(true)
        whenever(webResourceRequest.hasGesture()).thenReturn(false)
        testee.shouldOverrideUrlLoading(webView, webResourceRequest)

        verify(listener).handleAppLink(eq(urlType), eq(true), eq(false), anyOrNull())
    }

    @Test
    fun whenUserInitiatedNavigationIsFollowedByFreshScriptNavigationThenGestureIsNotCarriedOver() {
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = EXAMPLE_URL)
        whenever(listener.handleAppLink(any(), any(), any(), anyOrNull())).thenReturn(true)

        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any()))
            .thenReturn(SpecialUrlDetector.UrlType.Web(EXAMPLE_URL))
        val userInitiated = mock<WebResourceRequest>()
        whenever(userInitiated.url).thenReturn(EXAMPLE_URL.toUri())
        whenever(userInitiated.isForMainFrame).thenReturn(true)
        whenever(userInitiated.isRedirect).thenReturn(false)
        whenever(userInitiated.hasGesture()).thenReturn(true)
        testee.shouldOverrideUrlLoading(webView, userInitiated)

        val scriptInitiated = mock<WebResourceRequest>()
        whenever(scriptInitiated.url).thenReturn(EXAMPLE_URL.toUri())
        whenever(scriptInitiated.isForMainFrame).thenReturn(true)
        whenever(scriptInitiated.isRedirect).thenReturn(false)
        whenever(scriptInitiated.hasGesture()).thenReturn(false)
        testee.shouldOverrideUrlLoading(webView, scriptInitiated)

        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        whenever(webResourceRequest.isRedirect).thenReturn(true)
        whenever(webResourceRequest.hasGesture()).thenReturn(false)
        testee.shouldOverrideUrlLoading(webView, webResourceRequest)

        verify(listener).handleAppLink(eq(urlType), eq(true), eq(false), anyOrNull())
    }

    @Test
    fun whenRedirectFollowsANavigationDispatchedOutsideShouldOverrideThenStaleGestureIsNotReused() {
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = DDG_URL)
        whenever(listener.handleAppLink(any(), any(), any(), anyOrNull())).thenReturn(true)

        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any()))
            .thenReturn(SpecialUrlDetector.UrlType.Web(EXAMPLE_URL))
        val userInitiated = mock<WebResourceRequest>()
        whenever(userInitiated.url).thenReturn(EXAMPLE_URL.toUri())
        whenever(userInitiated.isForMainFrame).thenReturn(true)
        whenever(userInitiated.isRedirect).thenReturn(false)
        whenever(userInitiated.hasGesture()).thenReturn(true)
        testee.shouldOverrideUrlLoading(webView, userInitiated)

        // Simulates loadUrl() (omnibar, restore, rewrite): originalUrl advances though shouldOverride is never called for it.
        (webView as TestWebView).originalUrlOverride = DDG_URL

        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)
        whenever(webResourceRequest.url).thenReturn(DDG_URL.toUri())
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        whenever(webResourceRequest.isRedirect).thenReturn(true)
        whenever(webResourceRequest.hasGesture()).thenReturn(false)
        testee.shouldOverrideUrlLoading(webView, webResourceRequest)

        verify(listener).handleAppLink(eq(urlType), eq(true), eq(false), anyOrNull())
    }

    @Test
    fun whenGestureCarriesAcrossMultipleRedirectHopsInSameChainThenHasGestureStaysTrue() {
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = EXAMPLE_URL)
        whenever(listener.handleAppLink(any(), any(), any(), anyOrNull())).thenReturn(true)

        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any()))
            .thenReturn(SpecialUrlDetector.UrlType.Web(EXAMPLE_URL))
        val userInitiated = mock<WebResourceRequest>()
        whenever(userInitiated.url).thenReturn(EXAMPLE_URL.toUri())
        whenever(userInitiated.isForMainFrame).thenReturn(true)
        whenever(userInitiated.isRedirect).thenReturn(false)
        whenever(userInitiated.hasGesture()).thenReturn(true)
        testee.shouldOverrideUrlLoading(webView, userInitiated)

        val firstRedirectHop = mock<WebResourceRequest>()
        whenever(firstRedirectHop.url).thenReturn(EXAMPLE_URL.toUri())
        whenever(firstRedirectHop.isForMainFrame).thenReturn(true)
        whenever(firstRedirectHop.isRedirect).thenReturn(true)
        whenever(firstRedirectHop.hasGesture()).thenReturn(false)
        testee.shouldOverrideUrlLoading(webView, firstRedirectHop)

        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        whenever(webResourceRequest.isRedirect).thenReturn(true)
        whenever(webResourceRequest.hasGesture()).thenReturn(false)
        testee.shouldOverrideUrlLoading(webView, webResourceRequest)

        verify(listener).handleAppLink(eq(urlType), eq(true), eq(true), anyOrNull())
    }

    @Test
    fun whenNonHttpAppLinkDetectedAndIsHandledThenReturnTrue() {
        val urlType = SpecialUrlDetector.UrlType.NonHttpAppLink(EXAMPLE_URL, Intent(), EXAMPLE_URL)
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)
        whenever(webResourceRequest.isRedirect).thenReturn(false)
        whenever(listener.handleNonHttpAppLink(any(), any())).thenReturn(true)
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        assertTrue(testee.shouldOverrideUrlLoading(webView, webResourceRequest))
        verify(listener).handleNonHttpAppLink(urlType, hasGesture = false)
    }

    @Test
    fun whenNonHttpAppLinkDetectedWithUserGestureThenHandleNonHttpAppLinkReceivesGesture() {
        val urlType = SpecialUrlDetector.UrlType.NonHttpAppLink(EXAMPLE_URL, Intent(), EXAMPLE_URL)
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)
        whenever(webResourceRequest.isRedirect).thenReturn(false)
        whenever(webResourceRequest.hasGesture()).thenReturn(true)
        whenever(listener.handleNonHttpAppLink(any(), any())).thenReturn(true)
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)

        testee.shouldOverrideUrlLoading(webView, webResourceRequest)

        verify(listener).handleNonHttpAppLink(urlType, hasGesture = true)
    }

    @Test
    fun whenShouldLaunchDuckPlayerThenOpenInNewTabAndReturnTrue() =
        runTest {
            openInNewTabFlow.emit(On)
            val urlType = SpecialUrlDetector.UrlType.ShouldLaunchDuckPlayerLink(EXAMPLE_URL.toUri())
            whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)
            whenever(webResourceRequest.url).thenReturn(EXAMPLE_URL.toUri())
            whenever(webResourceRequest.isForMainFrame).thenReturn(true)
            whenever(mockDuckPlayer.shouldOpenDuckPlayerInNewTab()).thenReturn(On)
            testee.clientProvider = mock()

            assertTrue(testee.shouldOverrideUrlLoading(webView, webResourceRequest))
            verify(listener).onShouldOverride()
            verify(listener).openLinkInNewTab(EXAMPLE_URL.toUri())
        }

    @Test
    fun whenShouldLaunchDuckPlayerInNewTabButSameUrlThenDoNothing() =
        runTest {
            openInNewTabFlow.emit(On)
            val urlType = SpecialUrlDetector.UrlType.ShouldLaunchDuckPlayerLink(EXAMPLE_URL.toUri())
            whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)
            whenever(webResourceRequest.url).thenReturn(EXAMPLE_URL.toUri())
            whenever(webResourceRequest.isForMainFrame).thenReturn(true)
            whenever(mockDuckPlayer.shouldOpenDuckPlayerInNewTab()).thenReturn(On)
            testee.clientProvider = mock()
            (webView as TestWebView).webViewUrl = EXAMPLE_URL

            assertFalse(testee.shouldOverrideUrlLoading(webView, webResourceRequest))
            verify(listener, never()).openLinkInNewTab(EXAMPLE_URL.toUri())
        }

    @Test
    fun whenShouldLaunchDuckPlayerButNotMainframeThenDoNothing() =
        runTest {
            openInNewTabFlow.emit(On)
            val urlType = SpecialUrlDetector.UrlType.ShouldLaunchDuckPlayerLink(EXAMPLE_URL.toUri())
            whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)
            whenever(webResourceRequest.url).thenReturn(EXAMPLE_URL.toUri())
            whenever(webResourceRequest.isForMainFrame).thenReturn(false)
            whenever(mockDuckPlayer.shouldOpenDuckPlayerInNewTab()).thenReturn(On)

            assertFalse(testee.shouldOverrideUrlLoading(webView, webResourceRequest))
            verify(listener).onShouldOverride()
            verify(listener, never()).openLinkInNewTab(EXAMPLE_URL.toUri())
        }

    @Test
    fun whenShouldLaunchDuckPlayerButNotOpenInNewTabThenReturnFalse() =
        runTest {
            openInNewTabFlow.emit(Off)
            val urlType = SpecialUrlDetector.UrlType.ShouldLaunchDuckPlayerLink(EXAMPLE_URL.toUri())
            whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)
            whenever(webResourceRequest.url).thenReturn(EXAMPLE_URL.toUri())

            assertFalse(testee.shouldOverrideUrlLoading(webView, webResourceRequest))
            verify(listener).onShouldOverride()
            verify(listener, never()).openLinkInNewTab(EXAMPLE_URL.toUri())
        }

    @Test
    fun whenShouldLaunchDuckPlayerButOpenInNewTabUnavailableThenReturnFalse() =
        runTest {
            openInNewTabFlow.emit(Unavailable)
            val urlType = SpecialUrlDetector.UrlType.ShouldLaunchDuckPlayerLink(EXAMPLE_URL.toUri())
            whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)
            whenever(webResourceRequest.url).thenReturn(EXAMPLE_URL.toUri())

            assertFalse(testee.shouldOverrideUrlLoading(webView, webResourceRequest))
            verify(listener).onShouldOverride()
            verify(listener, never()).openLinkInNewTab(EXAMPLE_URL.toUri())
        }

    @Test
    fun whenShouldOverrideWithShouldNavigateToDuckPlayerFromSerpAndOpenInNewTabThenSetOriginToSerpAuto() =
        runTest {
            val urlType = SpecialUrlDetector.UrlType.ShouldLaunchDuckPlayerLink("duck://player/1234".toUri())
            whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)
            whenever(webResourceRequest.isForMainFrame).thenReturn(true)
            whenever(webResourceRequest.isRedirect).thenReturn(false)
            whenever(webResourceRequest.url).thenReturn("www.youtube.com/watch?v=1234".toUri())
            whenever(mockDuckDuckGoUrlDetector.isDuckDuckGoUrl(any())).thenReturn(true)
            val mockClientProvider: ClientBrandHintProvider = mock()
            whenever(mockClientProvider.shouldChangeBranding(any())).thenReturn(false)
            whenever(mockDuckPlayer.shouldOpenDuckPlayerInNewTab()).thenReturn(On)
            testee.clientProvider = mockClientProvider
            doNothing().whenever(listener).willOverrideUrl(any())
            val mockWebView = getImmediatelyInvokedMockWebView()
            whenever(mockWebView.url).thenReturn("www.duckduckgo.com")
            openInNewTabFlow.emit(Off)

            assertFalse(testee.shouldOverrideUrlLoading(mockWebView, webResourceRequest))
            verify(mockDuckPlayer).setDuckPlayerOrigin(SERP_AUTO)
        }

    @Test
    fun whenNonHttpAppLinkDetectedAndIsNotForMainframeThenOnlyReturnTrue() {
        val urlType = SpecialUrlDetector.UrlType.NonHttpAppLink(EXAMPLE_URL, Intent(), EXAMPLE_URL)
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)
        whenever(webResourceRequest.isRedirect).thenReturn(false)
        whenever(listener.handleNonHttpAppLink(any(), any())).thenReturn(true)
        whenever(webResourceRequest.isForMainFrame).thenReturn(false)
        assertTrue(testee.shouldOverrideUrlLoading(webView, webResourceRequest))
    }

    @Test
    fun whenNonHttpAppLinkDetectedAndIsNotHandledThenReturnFalse() {
        val urlType = SpecialUrlDetector.UrlType.NonHttpAppLink(EXAMPLE_URL, Intent(), EXAMPLE_URL)
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)
        whenever(webResourceRequest.isRedirect).thenReturn(false)
        whenever(listener.handleNonHttpAppLink(any(), any())).thenReturn(false)
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        assertFalse(testee.shouldOverrideUrlLoading(webView, webResourceRequest))
        verify(listener).handleNonHttpAppLink(eq(urlType), any())
    }

    @Test
    fun whenNonHttpAppLinkDetectedAndListenerIsNullThenReturnTrue() {
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(
            SpecialUrlDetector.UrlType.NonHttpAppLink(
                EXAMPLE_URL,
                Intent(),
                EXAMPLE_URL,
            ),
        )
        testee.webViewClientListener = null
        assertTrue(testee.shouldOverrideUrlLoading(webView, webResourceRequest))
        verify(listener, never()).handleNonHttpAppLink(any(), any())
    }

    @Test
    fun whenAmpLinkDetectedAndIsForMainFrameThenReturnTrueAndLoadExtractedUrl() {
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any()))
            .thenReturn(SpecialUrlDetector.UrlType.ExtractedAmpLink(EXAMPLE_URL))
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        val mockWebView = getImmediatelyInvokedMockWebView()
        assertTrue(testee.shouldOverrideUrlLoading(mockWebView, webResourceRequest))
        verify(mockWebView).loadUrl(EXAMPLE_URL)
        verify(listener).startProcessingTrackingLink()
    }

    @Test
    fun whenAmpLinkDetectedAndIsNotForMainFrameThenReturnFalse() {
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any()))
            .thenReturn(SpecialUrlDetector.UrlType.ExtractedAmpLink(EXAMPLE_URL))
        whenever(webResourceRequest.isForMainFrame).thenReturn(false)
        val mockWebView = mock<WebView>()
        assertFalse(testee.shouldOverrideUrlLoading(mockWebView, webResourceRequest))
        verify(mockWebView, never()).loadUrl(EXAMPLE_URL)
        verify(listener, never()).startProcessingTrackingLink()
    }

    @Test
    fun whenAmpLinkDetectedAndIsForMainFrameAndIsOpenedInNewTabThenReturnTrueAndLoadExtractedUrl() {
        whenever(listener.linkOpenedInNewTab()).thenReturn(true)
        whenAmpLinkDetectedAndIsForMainFrameThenReturnTrueAndLoadExtractedUrl()
    }

    @Test
    fun whenCloakedAmpLinkDetectedAndIsForMainFrameThenHandleCloakedAmpLink() {
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any()))
            .thenReturn(SpecialUrlDetector.UrlType.CloakedAmpLink(EXAMPLE_URL))
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        assertTrue(testee.shouldOverrideUrlLoading(webView, webResourceRequest))
        verify(listener).handleCloakedAmpLink(EXAMPLE_URL)
    }

    @Test
    fun whenCloakedAmpLinkDetectedAndIsNotForMainFrameThenReturnFalse() {
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any()))
            .thenReturn(SpecialUrlDetector.UrlType.CloakedAmpLink(EXAMPLE_URL))
        whenever(webResourceRequest.isForMainFrame).thenReturn(false)
        assertFalse(testee.shouldOverrideUrlLoading(webView, webResourceRequest))
        verify(listener, never()).handleCloakedAmpLink(any())
    }

    @Test
    fun whenTrackingParametersDetectedAndIsForMainFrameThenReturnTrueAndLoadCleanedUrl() {
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any()))
            .thenReturn(SpecialUrlDetector.UrlType.TrackingParameterLink(EXAMPLE_URL))
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        val mockWebView = getImmediatelyInvokedMockWebView()
        assertTrue(testee.shouldOverrideUrlLoading(mockWebView, webResourceRequest))
        verify(mockWebView).loadUrl(EXAMPLE_URL)
        verify(listener).startProcessingTrackingLink()
    }

    @Test
    fun whenTrackingParametersDetectedAndIsForMainFrameAndIsOpenedInNewTabThenReturnTrueAndLoadCleanedUrl() {
        whenever(listener.linkOpenedInNewTab()).thenReturn(true)
        whenTrackingParametersDetectedAndIsForMainFrameThenReturnTrueAndLoadCleanedUrl()
    }

    @Test
    fun whenTrackingParametersDetectedAndIsNotForMainFrameThenReturnFalse() {
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any()))
            .thenReturn(SpecialUrlDetector.UrlType.TrackingParameterLink(EXAMPLE_URL))
        whenever(webResourceRequest.isForMainFrame).thenReturn(false)
        val mockWebView = mock<WebView>()
        assertFalse(testee.shouldOverrideUrlLoading(mockWebView, webResourceRequest))
        verify(mockWebView, never()).loadUrl(EXAMPLE_URL)
        verify(listener, never()).startProcessingTrackingLink()
    }

    @Test
    fun whenTrackingParametersDetectedAndIsForMainFrameAndIsAppLinkAndAppLinkIsHandledThenReturnTrueAndLoadCleanedUrl() {
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any()))
            .thenReturn(SpecialUrlDetector.UrlType.TrackingParameterLink(EXAMPLE_URL))
        val appLink = SpecialUrlDetector.UrlType.AppLink(uriString = EXAMPLE_URL)
        whenever(specialUrlDetector.processUrl(anyString(), anyString())).thenReturn(appLink)
        whenever(listener.handleAppLink(any(), any(), any(), anyOrNull())).thenReturn(true)
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        val mockWebView = getImmediatelyInvokedMockWebView()
        assertTrue(testee.shouldOverrideUrlLoading(mockWebView, webResourceRequest))
        verify(mockWebView).loadUrl(EXAMPLE_URL)
        verify(listener).startProcessingTrackingLink()
        verify(listener).handleAppLink(eq(appLink), eq(true), eq(false), anyOrNull())
    }

    @Test
    fun whenTrackingParametersDetectedAndIsForMainFrameAndIsAppLinkAndAppLinkIsHandledAndIsOpenedInNewTabThenReturnTrueAndLoadCleanedUrl() {
        whenever(listener.linkOpenedInNewTab()).thenReturn(true)
        whenTrackingParametersDetectedAndIsForMainFrameAndIsAppLinkAndAppLinkIsHandledThenReturnTrueAndLoadCleanedUrl()
    }

    @Test
    fun whenTrackingParametersDetectedAndIsForMainFrameAndIsAppLinkAndAppLinkIsNotHandledThenReturnFalseAndLoadCleanedUrl() {
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any()))
            .thenReturn(SpecialUrlDetector.UrlType.TrackingParameterLink(EXAMPLE_URL))
        val appLink = SpecialUrlDetector.UrlType.AppLink(uriString = EXAMPLE_URL)
        whenever(specialUrlDetector.processUrl(anyString(), anyString())).thenReturn(appLink)
        whenever(listener.handleAppLink(any(), any(), any(), anyOrNull())).thenReturn(false)
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        val mockWebView = getImmediatelyInvokedMockWebView()
        assertFalse(testee.shouldOverrideUrlLoading(mockWebView, webResourceRequest))
        verify(mockWebView).loadUrl(EXAMPLE_URL)
        verify(listener).startProcessingTrackingLink()
        verify(listener).handleAppLink(eq(appLink), eq(true), eq(false), anyOrNull())
    }

    @Test
    fun whenTrackingParametersStrippedFromAppLinkThenUrlOfPageBeingLeftForwardedAsSourceUrl() {
        val pageBeingLeft = "https://login.idp.test/authorize?client_id=app"
        val cleanedUrl = "https://app.example.com/oauth/callback?code=1"
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any()))
            .thenReturn(SpecialUrlDetector.UrlType.TrackingParameterLink(cleanedUrl))
        val appLink = SpecialUrlDetector.UrlType.AppLink(uriString = cleanedUrl)
        whenever(specialUrlDetector.processUrl(anyString(), anyString())).thenReturn(appLink)
        whenever(listener.handleAppLink(any(), any(), any(), anyOrNull())).thenReturn(true)
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        val mockWebView = getImmediatelyInvokedMockWebView()
        var currentUrl = pageBeingLeft
        whenever(mockWebView.url).thenAnswer { currentUrl }
        doAnswer { currentUrl = it.getArgument(0) }.whenever(mockWebView).loadUrl(anyString())

        testee.shouldOverrideUrlLoading(mockWebView, webResourceRequest)

        verify(listener).handleAppLink(eq(appLink), eq(true), eq(false), eq(pageBeingLeft))
    }

    @Test
    fun whenTrackingParamsDetectedAndIsForMainFrameAndIsAppLinkAndAppLinkIsNotHandledAndIsOpenedInNewTabThenReturnFalseAndLoadCleanedUrl() {
        whenever(listener.linkOpenedInNewTab()).thenReturn(true)
        whenTrackingParametersDetectedAndIsForMainFrameAndIsAppLinkAndAppLinkIsNotHandledThenReturnFalseAndLoadCleanedUrl()
    }

    @Test
    fun whenTrackingParametersDetectedAndIsForMainFrameAndIsExtractedAmpLinkThenReturnTrueAndLoadExtractedUrl() {
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any()))
            .thenReturn(SpecialUrlDetector.UrlType.TrackingParameterLink(EXAMPLE_URL))
        val ampLink = SpecialUrlDetector.UrlType.ExtractedAmpLink(extractedUrl = EXAMPLE_URL)
        whenever(specialUrlDetector.processUrl(anyString(), anyString())).thenReturn(ampLink)
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        val mockWebView = getImmediatelyInvokedMockWebView()
        assertTrue(testee.shouldOverrideUrlLoading(mockWebView, webResourceRequest))
        verify(mockWebView).loadUrl(EXAMPLE_URL)
        verify(listener).startProcessingTrackingLink()
    }

    @Test
    fun whenTrackingParametersDetectedAndIsForMainFrameAndIsExtractedAmpLinkAndIsOpenedInNewTabThenReturnTrueAndLoadExtractedUrl() {
        whenever(listener.linkOpenedInNewTab()).thenReturn(true)
        whenTrackingParametersDetectedAndIsForMainFrameAndIsExtractedAmpLinkThenReturnTrueAndLoadExtractedUrl()
    }

    @Test
    fun whenTrackingParametersDetectedAndIsForMainFrameAndIsAppLinkAndListenerIsNullThenReturnFalse() {
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any()))
            .thenReturn(SpecialUrlDetector.UrlType.TrackingParameterLink(EXAMPLE_URL))
        val appLink = SpecialUrlDetector.UrlType.AppLink(uriString = EXAMPLE_URL)
        whenever(specialUrlDetector.processUrl(anyString(), anyString())).thenReturn(appLink)
        testee.webViewClientListener = null
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        val mockWebView = mock<WebView>()
        assertFalse(testee.shouldOverrideUrlLoading(mockWebView, webResourceRequest))
    }

    @Test
    fun whenOnPageFinishedThenCallVerifyVerificationCompleted() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        whenever(mockWebView.progress).thenReturn(100)
        whenever(mockWebView.settings).thenReturn(mock())
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(TestBackForwardList())
        testee.onPageFinished(mockWebView, EXAMPLE_URL)
        verify(internalTestUserChecker).verifyVerificationCompleted(EXAMPLE_URL)
    }

    @Test
    fun whenOnReceivedHttpErrorThenCallVerifyVerificationErrorReceived() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        whenever(mockWebView.url).thenReturn(EXAMPLE_URL)
        testee.onReceivedHttpError(mockWebView, null, null)

        verify(internalTestUserChecker).verifyVerificationErrorReceived(EXAMPLE_URL)
    }

    private fun getImmediatelyInvokedMockWebView(): WebView {
        val mockWebView = mock<WebView>()
        whenever(mockWebView.originalUrl).thenReturn(EXAMPLE_URL)
        whenever(mockWebView.url).thenReturn(EXAMPLE_URL)
        whenever(mockWebView.post(any())).thenAnswer { invocation ->
            invocation.getArgument(0, Runnable::class.java).run()
            null
        }
        return mockWebView
    }

    @Test
    fun whenOnReceivedErrorAndErrorResponseIsBadUrlAndIsForMainFrameThenShowBadUrlError() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        whenever(webResourceError.errorCode).thenReturn(ERROR_HOST_LOOKUP)
        whenever(webResourceError.description).thenReturn("net::ERR_NAME_NOT_RESOLVED")
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)

        testee.onReceivedError(mockWebView, webResourceRequest, webResourceError)

        verify(testee.webViewClientListener)!!.onReceivedError(eq(BAD_URL), eq(""), anyString())
    }

    @Test
    fun whenOnReceivedErrorAndErrorResponseIsConnectionAndIsForMainFrameThenShowConnectionError() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        whenever(webResourceError.errorCode).thenReturn(ERROR_HOST_LOOKUP)
        whenever(webResourceError.description).thenReturn("net::ERR_INTERNET_DISCONNECTED")
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)

        testee.onReceivedError(mockWebView, webResourceRequest, webResourceError)

        verify(testee.webViewClientListener)!!.onReceivedError(eq(CONNECTION), eq(""), anyString())
    }

    @Test
    fun whenOnReceivedErrorAndConnectionRefusedAndIsForMainFrameThenShowConnectionRefusedError() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        whenever(webResourceError.errorCode).thenReturn(ERROR_CONNECT)
        whenever(webResourceError.description).thenReturn("net::ERR_CONNECTION_REFUSED")
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)

        testee.onReceivedError(mockWebView, webResourceRequest, webResourceError)

        verify(testee.webViewClientListener)!!.onReceivedError(eq(CONNECTION_REFUSED), eq(""), anyString())
    }

    @Test
    fun whenOnReceivedErrorAndConnectionRefusedAndFlagDisabledThenDoNotShowConnectionRefusedError() {
        pageLoadFeature.connectionRefusedErrorPage().setRawStoredState(State(enable = false))
        val mockWebView = getImmediatelyInvokedMockWebView()
        whenever(webResourceError.errorCode).thenReturn(ERROR_CONNECT)
        whenever(webResourceError.description).thenReturn("net::ERR_CONNECTION_REFUSED")
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)

        testee.onReceivedError(mockWebView, webResourceRequest, webResourceError)

        verify(testee.webViewClientListener, times(1))!!.onReceivedError(eq(OMITTED), anyString(), anyString())
    }

    @Test
    fun whenOnReceivedErrorAndErrorCodeIsConnectButNotRefusedThenDoNotShowConnectionRefusedError() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        whenever(webResourceError.errorCode).thenReturn(ERROR_CONNECT)
        whenever(webResourceError.description).thenReturn("net::ERR_CONNECTION_RESET")
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)

        testee.onReceivedError(mockWebView, webResourceRequest, webResourceError)

        verify(testee.webViewClientListener, times(1))!!.onReceivedError(eq(OMITTED), anyString(), anyString())
    }

    @Test
    fun whenOnReceivedErrorAndErrorDescriptionDoesNotMatchThenDoNotShowBrowserError() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        whenever(webResourceError.errorCode).thenReturn(ERROR_HOST_LOOKUP)
        whenever(webResourceError.description).thenReturn("not matching")
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)

        testee.onReceivedError(mockWebView, webResourceRequest, webResourceError)

        verify(testee.webViewClientListener, times(1))!!.onReceivedError(eq(OMITTED), anyString(), anyString())
    }

    @Test
    fun whenOnReceivedErrorAndErrorCodeIsNotHostLookupThenDoNotShowBrowserError() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        whenever(webResourceError.errorCode).thenReturn(ERROR_UNKNOWN)
        whenever(webResourceError.description).thenReturn("some error")
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)

        testee.onReceivedError(mockWebView, webResourceRequest, webResourceError)

        verify(testee.webViewClientListener, times(1))!!.onReceivedError(eq(OMITTED), anyString(), anyString())
    }

    @Test
    fun whenOnReceivedErrorAndIsNotForMainFrameThenDoNotShowBrowserError() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        whenever(webResourceError.errorCode).thenReturn(ERROR_HOST_LOOKUP)
        whenever(webResourceError.description).thenReturn("net::ERR_NAME_NOT_RESOLVED")
        whenever(webResourceRequest.isForMainFrame).thenReturn(false)

        testee.onReceivedError(mockWebView, webResourceRequest, webResourceError)

        verify(testee.webViewClientListener, times(0))!!.onReceivedError(any(), anyString(), anyString())
    }

    @Test
    fun whenOnReceivedErrorAndErrorCodeIsFailedSslHandshakeErrorAndIsForMainFrameThenShowBrowserError() {
        val requestUrl = "https://192.168.0.1"
        val mockWebView = getImmediatelyInvokedMockWebView()
        whenever(webResourceError.errorCode).thenReturn(ERROR_FAILED_SSL_HANDSHAKE)
        whenever(webResourceError.description).thenReturn("net::ERR_SSL_PROTOCOL_ERROR")
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        whenever(webResourceRequest.url).thenReturn(requestUrl.toUri())

        testee.onReceivedError(mockWebView, webResourceRequest, webResourceError)

        verify(testee.webViewClientListener)!!.onReceivedError(eq(SSL_PROTOCOL_ERROR), eq(requestUrl), anyString())
    }

    @Test
    fun whenOnReceivedErrorWithNonOmittedErrorThenPageLoadMonitorOnPageLoadFailedIsCalled() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        val requestUrl = "https://example.com"
        val tabId = "test-tab-456"
        whenever(webResourceError.errorCode).thenReturn(ERROR_HOST_LOOKUP)
        whenever(webResourceError.description).thenReturn("net::ERR_NAME_NOT_RESOLVED")
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        whenever(webResourceRequest.url).thenReturn(requestUrl.toUri())
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(TestBackForwardList())
        whenever(mockWebView.settings).thenReturn(mock())
        whenever(listener.getCurrentTabId()).thenReturn(tabId)
        whenever(listener.isTabInForeground()).thenReturn(true)

        testee.onPageStarted(mockWebView, requestUrl, null)
        testee.onReceivedError(mockWebView, webResourceRequest, webResourceError)

        val navigationId = startedNavigationId()
        verify(pageLoadWideEvent).onPageLoadFinished(
            tabId = eq(tabId),
            navigationId = eq(navigationId),
            errorDescription = any(),
            isTabInForegroundOnFinish = eq(true),
            activeRequestsOnLoadStart = any(),
            concurrentRequestsOnFinish = any(),
        )
    }

    @Test
    fun whenErrorArrivesWithNoLoadInFlightThenNothingIsReported() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        val requestUrl = "https://example.com"
        val tabId = "test-tab-789"
        whenever(webResourceError.errorCode).thenReturn(ERROR_UNKNOWN)
        whenever(webResourceError.description).thenReturn("some transient error")
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        whenever(webResourceRequest.url).thenReturn(requestUrl.toUri())
        whenever(listener.getCurrentTabId()).thenReturn(tabId)
        whenever(listener.isTabInForeground()).thenReturn(true)

        testee.onReceivedError(mockWebView, webResourceRequest, webResourceError)

        verify(pageLoadWideEvent, never()).onPageLoadFinished(
            tabId = any(),
            navigationId = any(),
            errorDescription = anyOrNull(),
            isTabInForegroundOnFinish = any(),
            activeRequestsOnLoadStart = any(),
            concurrentRequestsOnFinish = any(),
        )
    }

    @Test
    fun whenMainFrameErrorHasNoErrorScreenThenTheLoadIsStillReportedAsFailed() {
        val mockWebView = pageLoadMockWebView()
        whenever(webResourceError.errorCode).thenReturn(ERROR_UNKNOWN)
        whenever(webResourceError.description).thenReturn("some transient error")
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        whenever(webResourceRequest.url).thenReturn(EXAMPLE_URL.toUri())
        whenever(listener.isTabInForeground()).thenReturn(true)

        testee.onPageStarted(mockWebView, EXAMPLE_URL, null)
        testee.onReceivedError(mockWebView, webResourceRequest, webResourceError)

        // ERROR_UNKNOWN parses to OMITTED, so the user is shown no error screen. The load still failed, and measuring
        // only the errors that get a screen is what left the rest to be swept as Unknown.
        val navigationId = startedNavigationId()
        verify(pageLoadWideEvent).onPageLoadFinished(
            tabId = eq(TAB_ID),
            navigationId = eq(navigationId),
            errorDescription = eq("ERROR_UNKNOWN"),
            isTabInForegroundOnFinish = any(),
            activeRequestsOnLoadStart = any(),
            concurrentRequestsOnFinish = any(),
        )
    }

    @Test
    fun whenMainFrameErrorIsForAUrlTheLoadNeverStartedThenTheLoadIsNotFailed() {
        val mockWebView = pageLoadMockWebView()
        whenever(mockWebView.progress).thenReturn(100)
        whenever(webResourceError.errorCode).thenReturn(ERROR_UNKNOWN)
        whenever(webResourceError.description).thenReturn("some transient error")
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        // A main frame error carries the url of the request that failed, which is not always the page being measured -
        // a page navigating the main frame somewhere it cannot go reports against that url instead.
        whenever(webResourceRequest.url).thenReturn("https://other.example.org/elsewhere".toUri())
        whenever(listener.isTabInForeground()).thenReturn(true)

        testee.onPageStarted(mockWebView, EXAMPLE_URL, null)
        testee.onReceivedError(mockWebView, webResourceRequest, webResourceError)

        verify(pageLoadWideEvent, never()).onPageLoadFinished(
            tabId = any(),
            navigationId = any(),
            errorDescription = anyOrNull(),
            isTabInForegroundOnFinish = any(),
            activeRequestsOnLoadStart = any(),
            concurrentRequestsOnFinish = any(),
        )

        // And the page's own finish still reports, which failing it would have suppressed.
        testee.onPageFinished(mockWebView, EXAMPLE_URL)
        val navigationId = startedNavigationId()
        verify(pageLoadWideEvent).onPageLoadFinished(
            tabId = eq(TAB_ID),
            navigationId = eq(navigationId),
            errorDescription = isNull(),
            isTabInForegroundOnFinish = any(),
            activeRequestsOnLoadStart = any(),
            concurrentRequestsOnFinish = any(),
        )
    }

    @Test
    fun whenMainFrameErrorHasNoErrorScreenThenTheCycleStillCompletes() {
        val mockWebView = pageLoadMockWebView()
        whenever(mockWebView.progress).thenReturn(100)
        whenever(webResourceError.errorCode).thenReturn(ERROR_UNKNOWN)
        whenever(webResourceError.description).thenReturn("some transient error")
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        whenever(webResourceRequest.url).thenReturn(EXAMPLE_URL.toUri())
        whenever(listener.isTabInForeground()).thenReturn(true)

        testee.onPageStarted(mockWebView, EXAMPLE_URL, null)
        testee.onReceivedError(mockWebView, webResourceRequest, webResourceError)
        testee.onPageFinished(mockWebView, EXAMPLE_URL)

        // Ending the measured load must not end the cycle: an aborted navigation is followed by the one that replaced
        // it, and the page load pixel and the history entry still belong to that cycle.
        verify(pageLoadedHandler).onPageLoaded(any(), anyOrNull(), any(), any(), any(), any(), any())
    }

    @Test
    fun whenRewriteRequestWithCustomQueryParamsAndNotOpenedInNewTabThenLoadRewrittenUrl() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        val urlType = SpecialUrlDetector.UrlType.Web(EXAMPLE_URL)
        val rewrittenUrl = "https://rewritten-example.com"
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)
        whenever(requestRewriter.shouldRewriteRequest(any())).thenReturn(true)
        whenever(requestRewriter.rewriteRequestWithCustomQueryParams(any())).thenReturn(rewrittenUrl.toUri())
        whenever(listener.linkOpenedInNewTab()).thenReturn(false)

        assertTrue(testee.shouldOverrideUrlLoading(mockWebView, webResourceRequest))

        verify(listener).linkOpenedInNewTab()
        verify(mockWebView, times(0)).post(any())
        verify(mockWebView).loadUrl(rewrittenUrl)
    }

    @Test
    fun whenRewriteRequestWithCustomQueryParamsAndOpenedInNewTabThenLoadRewrittenUrlInPost() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        val urlType = SpecialUrlDetector.UrlType.Web(EXAMPLE_URL)
        val rewrittenUrl = "https://rewritten-example.com"
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)
        whenever(requestRewriter.shouldRewriteRequest(any())).thenReturn(true)
        whenever(requestRewriter.rewriteRequestWithCustomQueryParams(any())).thenReturn(rewrittenUrl.toUri())
        whenever(listener.linkOpenedInNewTab()).thenReturn(true)

        assertTrue(testee.shouldOverrideUrlLoading(mockWebView, webResourceRequest))

        verify(listener).linkOpenedInNewTab()
        verify(mockWebView).post(any())
        verify(mockWebView).loadUrl(rewrittenUrl)
    }

    @Test
    fun whenPageFinishesBeforeStartingThenPixelIsNotFired() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        testee.onPageFinished(mockWebView, EXAMPLE_URL)
        verify(pageLoadedHandler, never()).onPageLoaded(
            any(),
            any(),
            any(),
            any(),
            any(),
            any(),
            any(),
        )
    }

    @Test
    fun whenPageFinishesThenPixelIsAddedWithTotalPageLoadTime() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        whenever(mockWebView.progress).thenReturn(100)
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(TestBackForwardList())
        whenever(mockWebView.settings).thenReturn(mock())
        testee.onPageStarted(mockWebView, EXAMPLE_URL, null)
        whenever(currentTimeProvider.elapsedRealtime()).thenReturn(10)
        testee.onPageFinished(mockWebView, EXAMPLE_URL)
        val startArgumentCaptor = argumentCaptor<Long>()
        val endArgumentCaptor = argumentCaptor<Long>()
        verify(pageLoadedHandler).onPageLoaded(
            any(),
            eq(null),
            startArgumentCaptor.capture(),
            endArgumentCaptor.capture(),
            any(),
            any(),
            any(),
        )
        assertEquals(0L, startArgumentCaptor.firstValue)
        assertEquals(10L, endArgumentCaptor.firstValue)
    }

    @Test
    fun whenPageFinishesAfterStartingAndPageAboutBlankThenPixelIsNotAdded() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        whenever(mockWebView.progress).thenReturn(100)
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(TestBackForwardList())
        whenever(mockWebView.settings).thenReturn(mock())
        testee.onPageStarted(mockWebView, "about:blank", null)
        testee.onPageFinished(mockWebView, "about:blank")
        verify(pageLoadedHandler, never()).onPageLoaded(any(), any(), any(), any(), any(), any(), any())
    }

    @Test
    fun whenPageFinishesAfterStartingAndProgressIsNot100ThenPixelIsNotAdded() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        whenever(mockWebView.settings).thenReturn(mock())
        testee.onPageStarted(mockWebView, EXAMPLE_URL, null)
        testee.onPageFinished(mockWebView, EXAMPLE_URL)
        verify(pageLoadedHandler, never()).onPageLoaded(any(), any(), any(), any(), any(), any(), any())
    }

    @Test
    fun whenPageFinishesThenSiteVisitedIsCalled() {
        runTest {
            val mockWebView = getImmediatelyInvokedMockWebView()
            whenever(mockWebView.progress).thenReturn(100)
            whenever(mockWebView.safeCopyBackForwardList()).thenReturn(TestBackForwardList())
            whenever(mockWebView.settings).thenReturn(mock())
            whenever(mockDuckPlayer.isYoutubeWatchUrl(any())).thenReturn(false)
            testee.onPageStarted(mockWebView, EXAMPLE_URL, null)
            whenever(currentTimeProvider.elapsedRealtime()).thenReturn(10)
            testee.onPageFinished(mockWebView, EXAMPLE_URL)
            verify(listener).onSiteVisited(eq(EXAMPLE_URL), eq(null))
        }
    }

    @Test
    fun whenPageFinishesAndCommitVisibleNeverFiredAndTabInForegroundThenWebViewRecomposited() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        whenever(mockWebView.progress).thenReturn(100)
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(TestBackForwardList())
        whenever(mockWebView.settings).thenReturn(mock())
        whenever(mockWebView.isShown).thenReturn(true)
        whenever(listener.isTabInForeground()).thenReturn(true)
        testee.onPageStarted(mockWebView, EXAMPLE_URL, null)
        testee.onPageFinished(mockWebView, EXAMPLE_URL)
        verify(mockWebView).onPause()
        verify(mockWebView).onResume()
        verify(pixel).fire(WebViewPixelName.WEB_VIEW_FORCED_RECOMPOSITE, type = Pixel.PixelType.Daily())
    }

    @Test
    fun whenPageFinishesMultipleTimesAndCommitVisibleNeverFiredThenWebViewRecompositedOnlyOnce() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        whenever(mockWebView.progress).thenReturn(100)
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(TestBackForwardList())
        whenever(mockWebView.settings).thenReturn(mock())
        whenever(mockWebView.isShown).thenReturn(true)
        whenever(listener.isTabInForeground()).thenReturn(true)
        testee.onPageStarted(mockWebView, EXAMPLE_URL, null)
        testee.onPageFinished(mockWebView, EXAMPLE_URL)
        testee.onPageFinished(mockWebView, EXAMPLE_URL)
        verify(mockWebView, times(1)).onPause()
        verify(mockWebView, times(1)).onResume()
        verify(pixel, times(1)).fire(WebViewPixelName.WEB_VIEW_FORCED_RECOMPOSITE, type = Pixel.PixelType.Daily())
    }

    @Test
    fun whenPageFinishesAndCommitVisibleNeverFiredButWebViewNotShownThenWebViewNotRecomposited() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        whenever(mockWebView.progress).thenReturn(100)
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(TestBackForwardList())
        whenever(mockWebView.settings).thenReturn(mock())
        whenever(mockWebView.isShown).thenReturn(false)
        whenever(listener.isTabInForeground()).thenReturn(true)
        testee.onPageStarted(mockWebView, EXAMPLE_URL, null)
        testee.onPageFinished(mockWebView, EXAMPLE_URL)
        verify(mockWebView, never()).onPause()
        verify(mockWebView, never()).onResume()
        verify(pixel, never()).fire(eq(WebViewPixelName.WEB_VIEW_FORCED_RECOMPOSITE), any(), any(), any())
    }

    @Test
    fun whenPageFinishesAndCommitVisibleFiredThenWebViewNotRecomposited() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        whenever(mockWebView.progress).thenReturn(100)
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(TestBackForwardList())
        whenever(mockWebView.settings).thenReturn(mock())
        whenever(listener.isTabInForeground()).thenReturn(true)
        testee.onPageStarted(mockWebView, EXAMPLE_URL, null)
        testee.onPageCommitVisible(mockWebView, EXAMPLE_URL)
        testee.onPageFinished(mockWebView, EXAMPLE_URL)
        verify(mockWebView, never()).onPause()
        verify(mockWebView, never()).onResume()
        verify(pixel, never()).fire(eq(WebViewPixelName.WEB_VIEW_FORCED_RECOMPOSITE), any(), any(), any())
    }

    @Test
    fun whenPageFinishesAndCommitVisibleNeverFiredButTabNotInForegroundThenWebViewNotRecomposited() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        whenever(mockWebView.progress).thenReturn(100)
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(TestBackForwardList())
        whenever(mockWebView.settings).thenReturn(mock())
        whenever(listener.isTabInForeground()).thenReturn(false)
        testee.onPageStarted(mockWebView, EXAMPLE_URL, null)
        testee.onPageFinished(mockWebView, EXAMPLE_URL)
        verify(mockWebView, never()).onPause()
        verify(mockWebView, never()).onResume()
        verify(pixel, never()).fire(eq(WebViewPixelName.WEB_VIEW_FORCED_RECOMPOSITE), any(), any(), any())
    }

    @Test
    fun whenPageFinishesAndCommitVisibleNeverFiredButFeatureDisabledThenWebViewNotRecomposited() =
        runTest {
            forceRecompositeEnabledFlow.emit(false)
            val mockWebView = getImmediatelyInvokedMockWebView()
            whenever(mockWebView.progress).thenReturn(100)
            whenever(mockWebView.safeCopyBackForwardList()).thenReturn(TestBackForwardList())
            whenever(mockWebView.settings).thenReturn(mock())
            whenever(listener.isTabInForeground()).thenReturn(true)
            testee.onPageStarted(mockWebView, EXAMPLE_URL, null)
            testee.onPageFinished(mockWebView, EXAMPLE_URL)
            verify(mockWebView, never()).onPause()
            verify(mockWebView, never()).onResume()
            verify(pixel, never()).fire(eq(WebViewPixelName.WEB_VIEW_FORCED_RECOMPOSITE), any(), any(), any())
        }

    @Test
    fun whenPageStartedMoreThanOnceThenStartTimeIsNotUpdated() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        whenever(mockWebView.progress).thenReturn(100)
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(TestBackForwardList())
        whenever(mockWebView.settings).thenReturn(mock())
        testee.onPageStarted(mockWebView, EXAMPLE_URL, null)
        whenever(currentTimeProvider.elapsedRealtime()).thenReturn(5)
        testee.onPageStarted(mockWebView, EXAMPLE_URL, null)
        whenever(currentTimeProvider.elapsedRealtime()).thenReturn(10)
        testee.onPageFinished(mockWebView, EXAMPLE_URL)

        val startArgumentCaptor = argumentCaptor<Long>()
        val endArgumentCaptor = argumentCaptor<Long>()
        verify(pageLoadedHandler).onPageLoaded(
            any(),
            eq(null),
            startArgumentCaptor.capture(),
            endArgumentCaptor.capture(),
            any(),
            any(),
            any(),
        )
        assertEquals(0L, startArgumentCaptor.firstValue)
        assertEquals(10L, endArgumentCaptor.firstValue)
    }

    @Test
    fun whenPageLoadErrorThenDiscardStartTime() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        whenever(mockWebView.progress).thenReturn(100)
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(TestBackForwardList())
        whenever(mockWebView.settings).thenReturn(mock())
        testee.onPageStarted(mockWebView, EXAMPLE_URL, null)
        whenever(webResourceError.description).thenReturn("net::ERR_NAME_NOT_RESOLVED")
        whenever(webResourceError.errorCode).thenReturn(ERROR_HOST_LOOKUP)
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        testee.onReceivedError(mockWebView, webResourceRequest, webResourceError)
        whenever(currentTimeProvider.elapsedRealtime()).thenReturn(5)
        testee.onPageStarted(mockWebView, EXAMPLE_URL, null)
        whenever(currentTimeProvider.elapsedRealtime()).thenReturn(10)
        testee.onPageFinished(mockWebView, EXAMPLE_URL)
        val startArgumentCaptor = argumentCaptor<Long>()
        val endArgumentCaptor = argumentCaptor<Long>()
        verify(pageLoadedHandler).onPageLoaded(
            any(),
            eq(null),
            startArgumentCaptor.capture(),
            endArgumentCaptor.capture(),
            any(),
            any(),
            any(),
        )
        assertEquals(5L, startArgumentCaptor.firstValue)
        assertEquals(10L, endArgumentCaptor.firstValue)
    }

    @Test
    fun whenPageStartedThenManagerOnPageStartedCalled() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        val tabId = "test-tab-123"
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(TestBackForwardList())
        whenever(mockWebView.settings).thenReturn(mock())
        whenever(listener.getCurrentTabId()).thenReturn(tabId)
        testee.onPageStarted(mockWebView, EXAMPLE_URL, null)
        verify(pageLoadWideEvent).onPageStarted(eq(tabId), eq(EXAMPLE_URL), any(), any())
    }

    @Test
    fun whenPageStartedThenJsInjectionCompleteRecordedOnlyAfterEveryPluginRan() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        val tabId = "test-tab-123"
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(TestBackForwardList())
        whenever(mockWebView.settings).thenReturn(mock())
        whenever(listener.getCurrentTabId()).thenReturn(tabId)
        var pluginsStartedWhenRecorded = -1
        doAnswer { pluginsStartedWhenRecorded = jsPlugins.plugin.countStarted }
            .whenever(pageLoadWideEvent).onJsInjectionComplete(any(), any())

        testee.onPageStarted(mockWebView, EXAMPLE_URL, null)

        assertEquals(1, pluginsStartedWhenRecorded)
        val navigationId = argumentCaptor<Long>()
        verify(pageLoadWideEvent).onPageStarted(eq(tabId), eq(EXAMPLE_URL), navigationId.capture(), any())
        inOrder(pageLoadWideEvent, listener).apply {
            verify(pageLoadWideEvent).onContentScopeExperimentsResolved(tabId, navigationId.firstValue)
            verify(listener).pageStarted(any(), any())
            verify(pageLoadWideEvent).onJsInjectionComplete(tabId, navigationId.firstValue)
        }
    }

    @Test
    fun whenPageStartedAgainMidLoadThenEachPageStartReportsItsOwnMeasurements() {
        val mockWebView = pageLoadMockWebView()

        testee.onPageStarted(mockWebView, EXAMPLE_URL, null)
        testee.onPageStarted(mockWebView, SECOND_URL, null)

        val navigationIds = startedNavigationIds(2)
        verify(pageLoadWideEvent).onContentScopeExperimentsResolved(TAB_ID, navigationIds[0])
        verify(pageLoadWideEvent).onJsInjectionComplete(TAB_ID, navigationIds[0])
        verify(pageLoadWideEvent).onContentScopeExperimentsResolved(TAB_ID, navigationIds[1])
        verify(pageLoadWideEvent).onJsInjectionComplete(TAB_ID, navigationIds[1])
    }

    @Test
    fun whenPageStartedTwiceForSeparateLoadsThenEachReportsItsOwnNavigationId() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        val tabId = "test-tab-123"
        whenever(mockWebView.progress).thenReturn(100)
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(TestBackForwardList())
        whenever(mockWebView.settings).thenReturn(mock())
        whenever(listener.getCurrentTabId()).thenReturn(tabId)
        whenever(listener.isTabInForeground()).thenReturn(true)

        testee.onPageStarted(mockWebView, EXAMPLE_URL, null)
        testee.onPageFinished(mockWebView, EXAMPLE_URL)
        testee.onPageStarted(mockWebView, EXAMPLE_URL, null)

        val navigationIds = argumentCaptor<Long>()
        verify(pageLoadWideEvent, times(2)).onPageStarted(eq(tabId), eq(EXAMPLE_URL), navigationIds.capture(), any())
        assertNotEquals(navigationIds.firstValue, navigationIds.secondValue)
        verify(pageLoadWideEvent).onJsInjectionComplete(tabId, navigationIds.firstValue)
        verify(pageLoadWideEvent).onJsInjectionComplete(tabId, navigationIds.secondValue)
    }

    @Test
    fun whenPageStartedWithoutTabIdThenJsInjectionCompleteNotRecorded() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(TestBackForwardList())
        whenever(mockWebView.settings).thenReturn(mock())
        whenever(listener.getCurrentTabId()).thenReturn(null)

        testee.onPageStarted(mockWebView, EXAMPLE_URL, null)

        verify(pageLoadWideEvent, never()).onContentScopeExperimentsResolved(any(), any())
        verify(pageLoadWideEvent, never()).onJsInjectionComplete(any(), any())
    }

    @Test
    fun whenPageStartedWithAboutBlankThenManagerNotCalled() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        val tabId = "test-tab-123"
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(TestBackForwardList())
        whenever(mockWebView.settings).thenReturn(mock())
        whenever(listener.getCurrentTabId()).thenReturn(tabId)
        testee.onPageStarted(mockWebView, "about:blank", null)
        verify(pageLoadWideEvent, never()).onPageStarted(any(), any(), any(), any())
    }

    @Test
    fun whenPageStartedWithoutTabIdThenManagerNotCalled() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(TestBackForwardList())
        whenever(mockWebView.settings).thenReturn(mock())
        whenever(listener.getCurrentTabId()).thenReturn(null)
        testee.onPageStarted(mockWebView, EXAMPLE_URL, null)
        verify(pageLoadWideEvent, never()).onPageStarted(any(), any(), any(), any())
    }

    @Test
    fun whenPageVisibleThenManagerOnPageVisibleCalled() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        val tabId = "test-tab-456"
        val progress = 42
        whenever(mockWebView.url).thenReturn(EXAMPLE_URL)
        whenever(mockWebView.progress).thenReturn(progress)
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(TestBackForwardList())
        whenever(mockWebView.settings).thenReturn(mock())
        whenever(listener.getCurrentTabId()).thenReturn(tabId)

        testee.onPageStarted(mockWebView, EXAMPLE_URL, null)
        testee.onPageCommitVisible(mockWebView, EXAMPLE_URL)

        val navigationId = startedNavigationId()
        verify(pageLoadWideEvent).onPageVisible(tabId, navigationId, progress)
    }

    @Test
    fun whenPageVisibleBeforeAnyPageStartedThenManagerNotCalled() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        whenever(mockWebView.url).thenReturn(EXAMPLE_URL)
        whenever(mockWebView.progress).thenReturn(42)
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(TestBackForwardList())
        whenever(listener.getCurrentTabId()).thenReturn("test-tab-456")

        testee.onPageCommitVisible(mockWebView, EXAMPLE_URL)

        verify(pageLoadWideEvent, never()).onPageVisible(any(), any(), any())
    }

    @Test
    fun whenPageStartedWhileLoadInFlightThenReplacementGetsItsOwnLoad() {
        val mockWebView = pageLoadMockWebView()

        testee.onPageStarted(mockWebView, EXAMPLE_URL, null)
        testee.onPageStarted(mockWebView, SECOND_URL, null)

        val navigationIds = startedNavigationIds(2)
        verify(pageLoadWideEvent).onPageStarted(TAB_ID, EXAMPLE_URL, navigationIds[0], false)
        verify(pageLoadWideEvent).onPageStarted(TAB_ID, SECOND_URL, navigationIds[1], false)
        assertNotEquals(navigationIds[0], navigationIds[1])
    }

    @Test
    fun whenLoadInFlightIsReplacedThenFinishIsReportedAgainstTheReplacement() {
        val mockWebView = pageLoadMockWebView()
        whenever(mockWebView.progress).thenReturn(100)
        whenever(listener.isTabInForeground()).thenReturn(true)

        testee.onPageStarted(mockWebView, EXAMPLE_URL, null)
        testee.onPageStarted(mockWebView, SECOND_URL, null)
        testee.onPageFinished(mockWebView, SECOND_URL)

        // Reporting the interrupted load's id here is what stretched its duration across both pages.
        val replacementNavigationId = startedNavigationIds(2).last()
        verify(pageLoadWideEvent).onPageLoadFinished(
            tabId = eq(TAB_ID),
            navigationId = eq(replacementNavigationId),
            errorDescription = isNull(),
            isTabInForegroundOnFinish = any(),
            activeRequestsOnLoadStart = any(),
            concurrentRequestsOnFinish = any(),
        )
    }

    @Test
    fun whenAFailureForAnotherUrlEndsTheCycleThenTheLoadCanStillReportItsFinish() {
        val mockWebView = pageLoadMockWebView()
        whenever(mockWebView.progress).thenReturn(100)
        // BAD_URL, so this error gets an error screen and takes the cycle down with it.
        whenever(webResourceError.errorCode).thenReturn(ERROR_HOST_LOOKUP)
        whenever(webResourceError.description).thenReturn("net::ERR_NAME_NOT_RESOLVED")
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        whenever(webResourceRequest.url).thenReturn("https://other.example.org/elsewhere".toUri())
        whenever(listener.isTabInForeground()).thenReturn(true)

        testee.onPageStarted(mockWebView, EXAMPLE_URL, null)
        testee.onReceivedError(mockWebView, webResourceRequest, webResourceError)
        testee.onPageFinished(mockWebView, EXAMPLE_URL)

        // The measured load outlives the cycle: tying it to `start` left this flow with nothing able to end it, and it
        // was swept as Unknown five minutes later.
        val navigationId = startedNavigationId()
        verify(pageLoadWideEvent).onPageLoadFinished(
            tabId = eq(TAB_ID),
            navigationId = eq(navigationId),
            errorDescription = isNull(),
            isTabInForegroundOnFinish = any(),
            activeRequestsOnLoadStart = any(),
            concurrentRequestsOnFinish = any(),
        )
    }

    @Test
    fun whenErrorArrivesForAnAlreadyReplacedLoadThenTheReplacementIsNotClosedWithIt() {
        val mockWebView = pageLoadMockWebView()
        whenever(webResourceError.errorCode).thenReturn(ERROR_HOST_LOOKUP)
        whenever(webResourceError.description).thenReturn("net::ERR_NAME_NOT_RESOLVED")
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        whenever(webResourceRequest.url).thenReturn(EXAMPLE_URL.toUri())
        whenever(listener.isTabInForeground()).thenReturn(true)

        testee.onPageStarted(mockWebView, EXAMPLE_URL, null)
        testee.onPageStarted(mockWebView, SECOND_URL, null)
        testee.onReceivedError(mockWebView, webResourceRequest, webResourceError)

        verify(pageLoadWideEvent, never()).onPageLoadFinished(
            tabId = any(),
            navigationId = any(),
            errorDescription = anyOrNull(),
            isTabInForegroundOnFinish = any(),
            activeRequestsOnLoadStart = any(),
            concurrentRequestsOnFinish = any(),
        )
    }

    private fun pageLoadMockWebView(): WebView {
        val mockWebView = getImmediatelyInvokedMockWebView()
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(TestBackForwardList())
        whenever(mockWebView.settings).thenReturn(mock())
        whenever(listener.getCurrentTabId()).thenReturn(TAB_ID)
        return mockWebView
    }

    /**
     * The id [BrowserWebViewClient] assigned to the load it is timing. Read back from the listener rather than asserted
     * as a literal, because the counter behind it is static and keeps counting across tests.
     */
    private fun startedNavigationId(): Long = startedNavigationIds(1).single()

    private fun startedNavigationIds(count: Int): List<Long> {
        val captor = argumentCaptor<Long>()
        verify(listener, times(count)).onMainFrameLoadStarted(captor.capture())
        return captor.allValues
    }

    @Test
    fun whenPageFinishedSuccessfullyThenManagerOnPageLoadFinishedCalled() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        val tabId = "test-tab-789"
        whenever(mockWebView.progress).thenReturn(100)
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(TestBackForwardList())
        whenever(mockWebView.settings).thenReturn(mock())
        whenever(listener.getCurrentTabId()).thenReturn(tabId)
        whenever(listener.isTabInForeground()).thenReturn(true)

        testee.onPageStarted(mockWebView, EXAMPLE_URL, null)
        testee.onPageFinished(mockWebView, EXAMPLE_URL)

        val navigationId = startedNavigationId()
        val tabIdCaptor = argumentCaptor<String>()
        val navigationIdCaptor = argumentCaptor<Long>()
        val foregroundCaptor = argumentCaptor<Boolean>()

        verify(pageLoadWideEvent).onPageLoadFinished(
            tabId = tabIdCaptor.capture(),
            navigationId = navigationIdCaptor.capture(),
            errorDescription = isNull(),
            isTabInForegroundOnFinish = foregroundCaptor.capture(),
            activeRequestsOnLoadStart = any(),
            concurrentRequestsOnFinish = any(),
        )

        assertEquals(tabId, tabIdCaptor.firstValue)
        assertEquals(navigationId, navigationIdCaptor.firstValue)
        assertEquals(true, foregroundCaptor.firstValue)
    }

    @Test
    fun whenPageFinishedInBackgroundThenCorrectMetadataPassed() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        val tabId = "test-tab-bg"
        whenever(mockWebView.progress).thenReturn(100)
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(TestBackForwardList())
        whenever(mockWebView.settings).thenReturn(mock())
        whenever(listener.getCurrentTabId()).thenReturn(tabId)
        whenever(listener.isTabInForeground()).thenReturn(false)

        testee.onPageStarted(mockWebView, EXAMPLE_URL, null)
        testee.onPageFinished(mockWebView, EXAMPLE_URL)

        val foregroundCaptor = argumentCaptor<Boolean>()
        verify(pageLoadWideEvent).onPageLoadFinished(
            tabId = any(),
            navigationId = any(),
            errorDescription = isNull(),
            isTabInForegroundOnFinish = foregroundCaptor.capture(),
            activeRequestsOnLoadStart = any(),
            concurrentRequestsOnFinish = any(),
        )

        assertEquals(false, foregroundCaptor.firstValue)
    }

    @Test
    fun whenPageFinishedBeforeStartingThenManagerNotCalled() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        val tabId = "test-tab-early"
        whenever(listener.getCurrentTabId()).thenReturn(tabId)
        testee.onPageFinished(mockWebView, EXAMPLE_URL)
        verify(pageLoadWideEvent, never()).onPageLoadFinished(
            tabId = any(),
            navigationId = any(),
            errorDescription = anyOrNull(),
            isTabInForegroundOnFinish = any(),
            activeRequestsOnLoadStart = any(),
            concurrentRequestsOnFinish = any(),
        )
    }

    @Test
    fun whenPageFinishedWithAboutBlankThenManagerNotCalled() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        val tabId = "test-tab-blank"
        whenever(mockWebView.progress).thenReturn(100)
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(TestBackForwardList())
        whenever(mockWebView.settings).thenReturn(mock())
        whenever(listener.getCurrentTabId()).thenReturn(tabId)

        testee.onPageStarted(mockWebView, "about:blank", null)
        testee.onPageFinished(mockWebView, "about:blank")

        verify(pageLoadWideEvent, never()).onPageLoadFinished(
            tabId = any(),
            navigationId = any(),
            errorDescription = anyOrNull(),
            isTabInForegroundOnFinish = any(),
            activeRequestsOnLoadStart = any(),
            concurrentRequestsOnFinish = any(),
        )
    }

    @Test
    fun whenPageFinishedWithProgressLessThan100ThenManagerNotCalled() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        val tabId = "test-tab-incomplete"
        whenever(mockWebView.progress).thenReturn(75)
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(TestBackForwardList())
        whenever(mockWebView.settings).thenReturn(mock())
        whenever(listener.getCurrentTabId()).thenReturn(tabId)

        testee.onPageStarted(mockWebView, EXAMPLE_URL, null)
        testee.onPageFinished(mockWebView, EXAMPLE_URL)

        verify(pageLoadWideEvent, never()).onPageLoadFinished(
            tabId = any(),
            navigationId = any(),
            errorDescription = anyOrNull(),
            isTabInForegroundOnFinish = any(),
            activeRequestsOnLoadStart = any(),
            concurrentRequestsOnFinish = any(),
        )
    }

    @Test
    fun whenPageErrorOccursForMainFrameThenManagerOnPageLoadFinishedCalledWithError() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        val tabId = "test-tab-error"
        val errorUrl = "https://error-example.com"
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(TestBackForwardList())
        whenever(mockWebView.settings).thenReturn(mock())
        whenever(listener.getCurrentTabId()).thenReturn(tabId)
        whenever(listener.isTabInForeground()).thenReturn(true)
        whenever(webResourceError.description).thenReturn("net::ERR_NAME_NOT_RESOLVED")
        whenever(webResourceError.errorCode).thenReturn(ERROR_HOST_LOOKUP)
        whenever(webResourceRequest.url).thenReturn(Uri.parse(errorUrl))
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)

        testee.onPageStarted(mockWebView, errorUrl, null)
        testee.onReceivedError(mockWebView, webResourceRequest, webResourceError)

        val navigationId = startedNavigationId()
        val tabIdCaptor = argumentCaptor<String>()
        val navigationIdCaptor = argumentCaptor<Long>()
        val errorCaptor = argumentCaptor<String>()

        verify(pageLoadWideEvent).onPageLoadFinished(
            tabId = tabIdCaptor.capture(),
            navigationId = navigationIdCaptor.capture(),
            errorDescription = errorCaptor.capture(),
            isTabInForegroundOnFinish = any(),
            activeRequestsOnLoadStart = any(),
            concurrentRequestsOnFinish = any(),
        )

        assertEquals(tabId, tabIdCaptor.firstValue)
        assertEquals(navigationId, navigationIdCaptor.firstValue)
        assertEquals("ERROR_HOST_LOOKUP", errorCaptor.firstValue)
    }

    @Test
    fun whenPageErrorOccursForSubFrameThenManagerNotCalled() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        val tabId = "test-tab-subframe"
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(TestBackForwardList())
        whenever(mockWebView.settings).thenReturn(mock())
        whenever(listener.getCurrentTabId()).thenReturn(tabId)
        whenever(webResourceError.description).thenReturn("net::ERR_FAILED")
        whenever(webResourceError.errorCode).thenReturn(-1)
        whenever(webResourceRequest.url).thenReturn(Uri.parse(EXAMPLE_URL))
        whenever(webResourceRequest.isForMainFrame).thenReturn(false)

        testee.onPageStarted(mockWebView, EXAMPLE_URL, null)
        testee.onReceivedError(mockWebView, webResourceRequest, webResourceError)

        verify(pageLoadWideEvent, never()).onPageLoadFinished(
            tabId = any(),
            navigationId = any(),
            errorDescription = anyOrNull(),
            isTabInForegroundOnFinish = any(),
            activeRequestsOnLoadStart = any(),
            concurrentRequestsOnFinish = any(),
        )
    }

    @Test
    fun whenOnPageFinishedCalledBeforeCompletionThenJsCodeNotInjected() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        whenever(mockWebView.progress).thenReturn(10)
        whenever(mockWebView.settings).thenReturn(mock())

        assertEquals(0, jsPlugins.plugin.countFinished)
        testee.onPageFinished(mockWebView, EXAMPLE_URL)
        assertEquals(0, jsPlugins.plugin.countFinished)
        assertEquals(0, jsPlugins.plugin.countStarted)
    }

    @Test
    fun whenOnPageFinishedCalledBeforeCompleteThenVerifyVerificationCompletedNotCalled() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        whenever(mockWebView.progress).thenReturn(10)
        whenever(mockWebView.settings).thenReturn(mock())
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(TestBackForwardList())

        testee.onPageFinished(mockWebView, EXAMPLE_URL)
        verifyNoInteractions(internalTestUserChecker)
    }

    @Test
    fun whenOnPageFinishedCalledBeforeCompleteThenOnPageFinishedNotInvoked() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        whenever(mockWebView.progress).thenReturn(10)
        whenever(mockWebView.settings).thenReturn(mock())
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(TestBackForwardList())

        testee.onPageFinished(mockWebView, EXAMPLE_URL)
        verifyNoInteractions(listener)
    }

    @Test
    fun whenOnPageFinishedCalledThenWatchdogIsToldTheMainFrameFinished() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        whenever(mockWebView.progress).thenReturn(10)
        whenever(mockWebView.settings).thenReturn(mock())
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(TestBackForwardList())

        testee.onPageFinished(mockWebView, EXAMPLE_URL)

        verify(mockPageLoadTimeoutWatchdog).onFinished(EXAMPLE_URL)
    }

    @Test
    fun whenUserInitiatedLoadThenWatchdogIsTold() {
        testee.onUserInitiatedLoad()

        verify(mockPageLoadTimeoutWatchdog).onUserInitiatedLoad()
    }

    @Test
    fun whenTabBackgroundedThenWatchdogIsBackgrounded() {
        testee.onTabBackgrounded()

        verify(mockPageLoadTimeoutWatchdog).onBackgrounded()
    }

    @Test
    fun whenDownloadStartedThenWatchdogIsNotifiedOfDownload() {
        testee.onDownloadStarted()

        verify(mockPageLoadTimeoutWatchdog).onDownloadStarted()
        verify(mockPageLoadTimeoutWatchdog, never()).onNavigatedAway()
    }

    @Test
    fun whenTabForegroundedThenWatchdogIsForegrounded() {
        testee.onTabForegrounded()

        verify(mockPageLoadTimeoutWatchdog).onForegrounded()
    }

    @Test
    fun whenOnPageStartedCalledThenWatchdogIsToldTheNavigationCommitted() {
        testee.onPageStarted(webView, EXAMPLE_URL, null)

        verify(mockPageLoadTimeoutWatchdog).onCommitted(EXAMPLE_URL)
    }

    @Test
    fun whenOnPageCommitVisibleCalledThenWatchdogIsToldContentIsVisible() {
        testee.onPageCommitVisible(webView, EXAMPLE_URL)

        verify(mockPageLoadTimeoutWatchdog).onFirstContentVisible(EXAMPLE_URL)
    }

    private fun verifyWatchdogNotTold() {
        verify(mockPageLoadTimeoutWatchdog, never()).onMainFrameRequest(any())
        verify(mockPageLoadTimeoutWatchdog, never()).onRedirect(any())
        verify(mockPageLoadTimeoutWatchdog, never()).onNavigationCancelled(any())
        verify(mockPageLoadTimeoutWatchdog, never()).onCommitted(any())
        verify(mockPageLoadTimeoutWatchdog, never()).onFirstContentVisible(any())
        verify(mockPageLoadTimeoutWatchdog, never()).onFinished(any())
    }

    @Test
    fun whenOnPageStartedCalledWithoutUrlThenWatchdogIsNotTold() {
        testee.onPageStarted(webView, null, null)

        verify(mockPageLoadTimeoutWatchdog, never()).onCommitted(any())
    }

    @Test
    fun whenOnPageFinishedCalledWithoutUrlThenWatchdogIsNotTold() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        whenever(mockWebView.progress).thenReturn(10)
        whenever(mockWebView.settings).thenReturn(mock())
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(TestBackForwardList())

        testee.onPageFinished(mockWebView, null)

        verify(mockPageLoadTimeoutWatchdog, never()).onFinished(any())
    }

    @Test
    fun whenMainFrameNavigationIsNotOverriddenThenWatchdogIsNotTold() {
        whenever(webResourceRequest.url).thenReturn(EXAMPLE_URL.toUri())
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        whenever(webResourceRequest.isRedirect).thenReturn(false)
        whenever(specialUrlDetector.determineType(initiatingUrl = anyOrNull(), uri = any()))
            .thenReturn(SpecialUrlDetector.UrlType.Web(EXAMPLE_URL))

        assertFalse(testee.shouldOverrideUrlLoading(webView, webResourceRequest))

        verifyWatchdogNotTold()
    }

    @Test
    fun whenMainFrameNavigationIsOverriddenThenWatchdogIsNotTold() {
        whenever(webResourceRequest.url).thenReturn(EXAMPLE_URL.toUri())
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        whenever(webResourceRequest.isRedirect).thenReturn(false)
        whenever(specialUrlDetector.determineType(initiatingUrl = anyOrNull(), uri = any()))
            .thenReturn(SpecialUrlDetector.UrlType.Telephone("123"))

        assertTrue(testee.shouldOverrideUrlLoading(webView, webResourceRequest))

        verifyWatchdogNotTold()
    }

    @Test
    fun whenMainFrameRedirectIsNotOverriddenThenWatchdogIsToldItIsARedirectAndNotCancelled() {
        whenever(webResourceRequest.url).thenReturn(EXAMPLE_URL.toUri())
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        whenever(webResourceRequest.isRedirect).thenReturn(true)
        whenever(specialUrlDetector.determineType(initiatingUrl = anyOrNull(), uri = any()))
            .thenReturn(SpecialUrlDetector.UrlType.Web(EXAMPLE_URL))

        assertFalse(testee.shouldOverrideUrlLoading(webView, webResourceRequest))

        verify(mockPageLoadTimeoutWatchdog).onRedirect(EXAMPLE_URL)
        verify(mockPageLoadTimeoutWatchdog, never()).onNavigationCancelled(any())
    }

    @Test
    fun whenMainFrameRedirectIsOverriddenThenWatchdogIsToldItWasCancelled() {
        whenever(webResourceRequest.url).thenReturn(EXAMPLE_URL.toUri())
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        whenever(webResourceRequest.isRedirect).thenReturn(true)
        whenever(specialUrlDetector.determineType(initiatingUrl = anyOrNull(), uri = any()))
            .thenReturn(SpecialUrlDetector.UrlType.Telephone("123"))

        assertTrue(testee.shouldOverrideUrlLoading(webView, webResourceRequest))

        verify(mockPageLoadTimeoutWatchdog).onRedirect(EXAMPLE_URL)
        verify(mockPageLoadTimeoutWatchdog).onNavigationCancelled(EXAMPLE_URL)
    }

    @Test
    fun whenSubFrameNavigationThenWatchdogIsNotToldAnything() {
        whenever(webResourceRequest.url).thenReturn(EXAMPLE_URL.toUri())
        whenever(webResourceRequest.isForMainFrame).thenReturn(false)
        whenever(webResourceRequest.isRedirect).thenReturn(true)
        whenever(specialUrlDetector.determineType(initiatingUrl = anyOrNull(), uri = any()))
            .thenReturn(SpecialUrlDetector.UrlType.Web(EXAMPLE_URL))

        testee.shouldOverrideUrlLoading(webView, webResourceRequest)

        verifyWatchdogNotTold()
    }

    @Test
    fun whenDoUpdateVisitedHistoryCalledThenWatchdogIsNotTold() {
        testee.doUpdateVisitedHistory(webView, EXAMPLE_URL, false)

        verifyWatchdogNotTold()
    }

    @Test
    fun whenMainFrameErrorReceivedThenWatchdogIsDisarmed() {
        whenever(webResourceError.errorCode).thenReturn(ERROR_UNKNOWN)
        whenever(webResourceError.description).thenReturn("net::ERR_UNKNOWN")
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)

        testee.onReceivedError(webView, webResourceRequest, webResourceError)

        verify(mockPageLoadTimeoutWatchdog).onEngineError()
    }

    @Test
    fun whenSubFrameErrorReceivedThenWatchdogIsNotDisarmed() {
        whenever(webResourceError.errorCode).thenReturn(ERROR_UNKNOWN)
        whenever(webResourceError.description).thenReturn("net::ERR_UNKNOWN")
        whenever(webResourceRequest.isForMainFrame).thenReturn(false)

        testee.onReceivedError(webView, webResourceRequest, webResourceError)

        verify(mockPageLoadTimeoutWatchdog, never()).onEngineError()
    }

    @Test
    fun whenMainFrameHttpErrorReceivedThenWatchdogIsDisarmed() {
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        whenever(webResourceRequest.url).thenReturn(EXAMPLE_URL.toUri())

        testee.onReceivedHttpError(webView, webResourceRequest, WebResourceResponse("text/html", "UTF-8", 500, "error", emptyMap(), null))

        verify(mockPageLoadTimeoutWatchdog).onEngineError()
    }

    @Test
    fun whenSubFrameHttpErrorReceivedThenWatchdogIsNotDisarmed() {
        whenever(webResourceRequest.isForMainFrame).thenReturn(false)

        testee.onReceivedHttpError(webView, webResourceRequest, WebResourceResponse("text/html", "UTF-8", 500, "error", emptyMap(), null))

        verify(mockPageLoadTimeoutWatchdog, never()).onEngineError()
    }

    @Test
    fun whenRenderProcessGoneThenWatchdogIsDisarmed() {
        testee.onRenderProcessGone(webView, mock())

        verify(mockPageLoadTimeoutWatchdog).onEngineError()
    }

    @Test
    fun whenUntrustedSslErrorReceivedThenWatchdogIsDisarmed() {
        val sslError = SslError(SslError.SSL_EXPIRED, aRSASslCertificate(), EXAMPLE_URL)

        testee.onReceivedSslError(webView, aHandler(), sslError)

        verify(mockPageLoadTimeoutWatchdog).onEngineError()
    }

    @Test
    fun whenMainFrameRequestIsInterceptedThenWatchdogIsToldTheRequestedUrl() {
        whenever(webResourceRequest.method).thenReturn("GET")
        whenever(webResourceRequest.url).thenReturn(EXAMPLE_URL.toUri())
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)

        testee.shouldInterceptRequest(webView, webResourceRequest)

        verify(mockPageLoadTimeoutWatchdog).onMainFrameRequest(EXAMPLE_URL)
    }

    @Test
    fun whenMainFrameRequestIsSecPurposePrefetchThenWatchdogIsNotTold() {
        assertSpeculativeMainFrameRequestIsIgnored("Sec-Purpose" to "prefetch")
    }

    @Test
    fun whenMainFrameRequestIsSecPurposePrefetchPrerenderThenWatchdogIsNotTold() {
        assertSpeculativeMainFrameRequestIsIgnored("sec-purpose" to "Prefetch;prerender")
    }

    @Test
    fun whenMainFrameRequestIsLegacyPurposePrefetchThenWatchdogIsNotTold() {
        assertSpeculativeMainFrameRequestIsIgnored("Purpose" to "prefetch")
    }

    @Test
    fun whenMainFrameRequestHasUnrelatedHeadersThenWatchdogIsToldTheRequestedUrl() {
        whenever(webResourceRequest.method).thenReturn("GET")
        whenever(webResourceRequest.url).thenReturn(EXAMPLE_URL.toUri())
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        whenever(webResourceRequest.requestHeaders).thenReturn(mapOf("Accept" to "text/html"))

        testee.shouldInterceptRequest(webView, webResourceRequest)

        verify(mockPageLoadTimeoutWatchdog).onMainFrameRequest(EXAMPLE_URL)
    }

    @Test
    fun whenMainFrameRequestHasGestureThenWatchdogIsMarkedUserInitiatedBeforeTheRequest() {
        whenever(webResourceRequest.method).thenReturn("GET")
        whenever(webResourceRequest.url).thenReturn(EXAMPLE_URL.toUri())
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        whenever(webResourceRequest.hasGesture()).thenReturn(true)

        testee.shouldInterceptRequest(webView, webResourceRequest)

        val inOrder = inOrder(mockPageLoadTimeoutWatchdog)
        inOrder.verify(mockPageLoadTimeoutWatchdog).onUserInitiatedLoad()
        inOrder.verify(mockPageLoadTimeoutWatchdog).onMainFrameRequest(EXAMPLE_URL)
    }

    @Test
    fun whenMainFrameRequestHasNoGestureThenWatchdogIsNotMarkedUserInitiated() {
        whenever(webResourceRequest.method).thenReturn("GET")
        whenever(webResourceRequest.url).thenReturn(EXAMPLE_URL.toUri())
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        whenever(webResourceRequest.hasGesture()).thenReturn(false)

        testee.shouldInterceptRequest(webView, webResourceRequest)

        verify(mockPageLoadTimeoutWatchdog, never()).onUserInitiatedLoad()
        verify(mockPageLoadTimeoutWatchdog).onMainFrameRequest(EXAMPLE_URL)
    }

    @Test
    fun whenSpeculativeMainFrameRequestHasGestureThenWatchdogIsNotMarkedUserInitiated() {
        whenever(webResourceRequest.method).thenReturn("GET")
        whenever(webResourceRequest.url).thenReturn(EXAMPLE_URL.toUri())
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        whenever(webResourceRequest.hasGesture()).thenReturn(true)
        whenever(webResourceRequest.requestHeaders).thenReturn(mapOf("Sec-Purpose" to "prefetch"))

        testee.shouldInterceptRequest(webView, webResourceRequest)

        verify(mockPageLoadTimeoutWatchdog, never()).onUserInitiatedLoad()
    }

    private fun assertSpeculativeMainFrameRequestIsIgnored(header: Pair<String, String>) {
        whenever(webResourceRequest.method).thenReturn("GET")
        whenever(webResourceRequest.url).thenReturn(EXAMPLE_URL.toUri())
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        whenever(webResourceRequest.requestHeaders).thenReturn(mapOf(header))

        testee.shouldInterceptRequest(webView, webResourceRequest)

        verify(mockPageLoadTimeoutWatchdog, never()).onMainFrameRequest(any())
    }

    @Test
    fun whenSubFrameRequestIsInterceptedThenWatchdogIsNotTold() {
        whenever(webResourceRequest.method).thenReturn("GET")
        whenever(webResourceRequest.url).thenReturn(EXAMPLE_URL.toUri())
        whenever(webResourceRequest.isForMainFrame).thenReturn(false)

        testee.shouldInterceptRequest(webView, webResourceRequest)

        verify(mockPageLoadTimeoutWatchdog, never()).onMainFrameRequest(any())
    }

    @Test
    fun whenPageLoadTimesOutThenListenerIsNotified() {
        pageLoadTimeouts.tryEmit(Event.TimedOut(Phase.NOT_COMMITTED))

        verify(listener).onPageLoadTimeout()
    }

    @Test
    fun whenPageLoadTimesOutThenShownPixelFiredWithPhase() {
        pageLoadTimeouts.tryEmit(Event.TimedOut(Phase.COMMITTED_NO_CONTENT))

        verify(mockPageLoadTimeoutPixels).fireTimeoutShown(Phase.COMMITTED_NO_CONTENT)
    }

    @Test
    fun whenTimedOutPageRecoversThenRecoveredPixelFiredAndListenerNotNotified() {
        pageLoadTimeouts.tryEmit(Event.Recovered(12_000))

        verify(mockPageLoadTimeoutPixels).fireTimeoutRecovered(12_000)
        verify(mockPageLoadTimeoutPixels, never()).fireTimeoutShown(any())
        verify(listener, never()).onPageLoadTimeout()
    }

    @Test
    fun whenWatchdogToggleOffThenMainFrameRequestDoesNotFeedWatchdog() {
        pageLoadFeature.pageLoadTimeoutWatchdog().setRawStoredState(State(enable = false))
        whenever(webResourceRequest.method).thenReturn("GET")
        whenever(webResourceRequest.url).thenReturn(EXAMPLE_URL.toUri())
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)

        testee.shouldInterceptRequest(webView, webResourceRequest)

        verify(mockPageLoadTimeoutWatchdog, never()).onMainFrameRequest(any())
    }

    @Test
    fun whenWatchdogToggleOffThenCommitDoesNotFeedWatchdog() {
        pageLoadFeature.pageLoadTimeoutWatchdog().setRawStoredState(State(enable = false))

        testee.onPageStarted(webView, EXAMPLE_URL, null)

        verify(mockPageLoadTimeoutWatchdog, never()).onCommitted(any())
    }

    @Test
    fun whenWatchdogToggleOffThenNothingArmsTheWatchdogAndNoTimeoutIsReported() {
        pageLoadFeature.pageLoadTimeoutWatchdog().setRawStoredState(State(enable = false))
        whenever(webResourceRequest.method).thenReturn("GET")
        whenever(webResourceRequest.url).thenReturn(EXAMPLE_URL.toUri())
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)

        testee.shouldInterceptRequest(webView, webResourceRequest)
        testee.onPageStarted(webView, EXAMPLE_URL, null)

        verify(mockPageLoadTimeoutWatchdog, never()).onMainFrameRequest(any())
        verify(mockPageLoadTimeoutWatchdog, never()).onCommitted(any())
        verifyNoInteractions(mockPageLoadTimeoutPixels)
        verify(listener, never()).onPageLoadTimeout()
    }

    @Test
    fun whenErrorToggleOffThenTimeoutFiresShownPixelButDoesNotNotifyListener() {
        pageLoadFeature.pageLoadTimeoutError().setRawStoredState(State(enable = false))

        pageLoadTimeouts.tryEmit(Event.TimedOut(Phase.NOT_COMMITTED))

        verify(mockPageLoadTimeoutPixels).fireTimeoutShown(Phase.NOT_COMMITTED)
        verify(listener, never()).onPageLoadTimeout()
    }

    @Test
    fun whenErrorToggleOffThenRecoveredStillFiresRecoveredPixel() {
        pageLoadFeature.pageLoadTimeoutError().setRawStoredState(State(enable = false))

        pageLoadTimeouts.tryEmit(Event.Recovered(12_000))

        verify(mockPageLoadTimeoutPixels).fireTimeoutRecovered(12_000)
        verify(listener, never()).onPageLoadTimeout()
    }

    @Test
    fun whenClientIsDestroyedThenWatchdogIsDisarmedAndTimeoutsAreNoLongerReported() {
        testee.destroy()
        pageLoadTimeouts.tryEmit(Event.TimedOut(Phase.NOT_COMMITTED))

        verify(mockPageLoadTimeoutWatchdog).onNavigatedAway()
        verify(listener, never()).onPageLoadTimeout()
    }

    @Test
    fun whenOnPageFinishedCalledThenPrintInjectorInjected() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        whenever(mockWebView.progress).thenReturn(100)
        whenever(mockWebView.settings).thenReturn(mock())
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(TestBackForwardList())

        testee.onPageFinished(mockWebView, EXAMPLE_URL)
        verify(printInjector).injectPrint(mockWebView)
    }

    @Test
    fun whenOnPageFinishedBeforeCompleteThenPrintInjectorNotInjected() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        whenever(mockWebView.progress).thenReturn(10)
        whenever(mockWebView.settings).thenReturn(mock())
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(TestBackForwardList())

        testee.onPageFinished(mockWebView, EXAMPLE_URL)
        verifyNoInteractions(printInjector)
    }

    @Test
    fun whenSSLErrorReceivedForMainURLThenListenerCalled() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        whenever(mockWebView.url).thenReturn(EXAMPLE_URL)

        val handler = aHandler()
        val sslError = SslError(SslError.SSL_EXPIRED, aRSASslCertificate(), EXAMPLE_URL)

        testee.onReceivedSslError(mockWebView, handler, sslError)

        verify(listener).onReceivedSslError(any(), any())
    }

    @Test
    fun whenNonSERPPageLoadsThenFireUriLoadedPixel() {
        val mockWebView = getImmediatelyInvokedMockWebView()

        whenever(mockWebView.settings).thenReturn(mock())
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(TestBackForwardList())
        whenever(mockWebView.progress).thenReturn(100)

        testee.onPageStarted(mockWebView, EXAMPLE_URL, null)
        testee.onPageFinished(mockWebView, EXAMPLE_URL)

        verify(mockUriLoadedManager).sendUriLoadedPixels()
        verify(mockUriLoadedManager).sendSurfaceUsagePixels(false)
    }

    @Test
    fun whenDDGNonSERPPageLoadsThenFireUriLoadedPixel() {
        val mockWebView = getImmediatelyInvokedMockWebView()

        whenever(mockWebView.settings).thenReturn(mock())
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(TestBackForwardList())
        whenever(mockWebView.progress).thenReturn(100)

        testee.onPageStarted(mockWebView, DDG_URL, null)
        testee.onPageFinished(mockWebView, DDG_URL)

        verify(mockUriLoadedManager).sendUriLoadedPixels()
        verify(mockUriLoadedManager).sendSurfaceUsagePixels(false)
    }

    @Test
    fun whenSERPPageLoadsThenFireUriLoadedPixel() {
        val mockWebView = getImmediatelyInvokedMockWebView()

        whenever(mockWebView.settings).thenReturn(mock())
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(TestBackForwardList())
        whenever(mockWebView.progress).thenReturn(100)

        whenever(mockDuckDuckGoUrlDetector.isDuckDuckGoQueryUrl(EXAMPLE_SERP_URL)).thenReturn(true)

        testee.onPageStarted(mockWebView, EXAMPLE_SERP_URL, null)
        testee.onPageFinished(mockWebView, EXAMPLE_SERP_URL)

        verify(mockUriLoadedManager).sendUriLoadedPixels()
        verify(mockUriLoadedManager).sendSurfaceUsagePixels(true)
    }

    @Test
    fun whenDuckAiPageLoadsThenSurfaceUsagePixelsAreNotFired() {
        val mockWebView = getImmediatelyInvokedMockWebView()

        whenever(mockWebView.settings).thenReturn(mock())
        whenever(mockWebView.safeCopyBackForwardList()).thenReturn(TestBackForwardList())
        whenever(mockWebView.progress).thenReturn(100)
        whenever(mockDuckChat.isDuckChatUrl(DUCK_AI_URL.toUri())).thenReturn(true)

        testee.onPageStarted(mockWebView, DUCK_AI_URL, null)
        testee.onPageFinished(mockWebView, DUCK_AI_URL)

        verify(mockUriLoadedManager).sendUriLoadedPixels()
        verify(mockUriLoadedManager, never()).sendSurfaceUsagePixels(any())
    }

    @Test
    fun whenOnPageStartedWithIntentUrlThenShouldOverrideDelegatesHandling() {
        val intentUrl = "intent://open/#Intent;scheme=myapp;package=com.example;end"
        val urlType = SpecialUrlDetector.UrlType.NonHttpAppLink(intentUrl, Intent(), null)
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)
        whenever(listener.handleNonHttpAppLink(any(), any())).thenReturn(true)

        testee.onPageStarted(webView, intentUrl, null)

        verify(listener).handleNonHttpAppLink(eq(urlType), any())
        // Should not proceed to normal page loading
        verify(requestInterceptor, never()).onPageStarted(any())
    }

    @Test
    fun whenAppSchemeInterceptionFeatureDisabledThenAppSchemeUrlNotIntercepted() = runTest {
        appSchemeInterceptionEnabledFlow.emit(false)

        val intentUrl = "intent://open/#Intent;scheme=myapp;package=com.example;end"
        testee.onPageStarted(webView, intentUrl, null)

        // Should not attempt to handle the app-scheme URL
        verify(specialUrlDetector, never()).determineType(initiatingUrl = any(), uri = any())
    }

    @Test
    fun whenOnPageStartedWithHttpUrlThenProceedsNormally() {
        testee.onPageStarted(webView, EXAMPLE_URL, null)

        // Should proceed to normal page loading, not intercepted
        verify(requestInterceptor).onPageStarted(EXAMPLE_URL)
    }

    @Test
    fun whenOnPageStartedWithTelUrlThenHandledViaShouldOverride() {
        val telUrl = "tel:+1234567890"
        val urlType = SpecialUrlDetector.UrlType.Telephone("+1234567890")
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)

        testee.onPageStarted(webView, telUrl, null)

        verify(listener).dialTelephoneNumberRequested("+1234567890")
        verify(requestInterceptor, never()).onPageStarted(any())
    }

    @Test
    fun whenOnReceivedErrorWithUnsupportedSchemeForMainFrameThenDelegatesToShouldOverride() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        val intentUrl = "intent://open/#Intent;scheme=myapp;package=com.example;end"
        val urlType = SpecialUrlDetector.UrlType.NonHttpAppLink(intentUrl, Intent(), null)

        whenever(webResourceError.errorCode).thenReturn(ERROR_UNSUPPORTED_SCHEME)
        whenever(webResourceError.description).thenReturn("net::ERR_UNKNOWN_URL_SCHEME")
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        whenever(webResourceRequest.url).thenReturn(intentUrl.toUri())
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)
        whenever(listener.handleNonHttpAppLink(any(), any())).thenReturn(true)

        testee.onReceivedError(mockWebView, webResourceRequest, webResourceError)

        verify(listener).handleNonHttpAppLink(eq(urlType), any())
    }

    @Test
    fun whenOnPageStartedAndOnReceivedErrorBothFireForSameUrlThenHandledOnlyOnce() {
        val intentUrl = "intent://open/#Intent;scheme=myapp;package=com.example;end"
        val urlType = SpecialUrlDetector.UrlType.NonHttpAppLink(intentUrl, Intent(), null)
        whenever(specialUrlDetector.determineType(initiatingUrl = any(), uri = any())).thenReturn(urlType)
        whenever(listener.handleNonHttpAppLink(any(), any())).thenReturn(true)

        // First: onPageStarted intercepts the URL
        testee.onPageStarted(webView, intentUrl, null)

        // Second: onReceivedError fires for the same URL
        val mockWebView = getImmediatelyInvokedMockWebView()
        whenever(webResourceError.errorCode).thenReturn(ERROR_UNSUPPORTED_SCHEME)
        whenever(webResourceError.description).thenReturn("net::ERR_UNKNOWN_URL_SCHEME")
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        whenever(webResourceRequest.url).thenReturn(intentUrl.toUri())

        testee.onReceivedError(mockWebView, webResourceRequest, webResourceError)

        // handleNonHttpAppLink should only be called once despite both callbacks firing
        verify(listener, times(1)).handleNonHttpAppLink(eq(urlType), any())
    }

    @Test
    fun whenOnReceivedErrorWithUnsupportedSchemeNotMainFrameThenDoesNotIntercept() {
        val mockWebView = getImmediatelyInvokedMockWebView()
        val intentUrl = "intent://open/#Intent;scheme=myapp;end"

        whenever(webResourceError.errorCode).thenReturn(ERROR_UNSUPPORTED_SCHEME)
        whenever(webResourceError.description).thenReturn("net::ERR_UNKNOWN_URL_SCHEME")
        whenever(webResourceRequest.isForMainFrame).thenReturn(false)
        whenever(webResourceRequest.url).thenReturn(intentUrl.toUri())

        testee.onReceivedError(mockWebView, webResourceRequest, webResourceError)

        verify(specialUrlDetector, never()).determineType(initiatingUrl = any(), uri = any())
    }

    @Test
    fun whenOnReceivedErrorWithNonUnsupportedSchemeErrorThenDoesNotIntercept() {
        val mockWebView = getImmediatelyInvokedMockWebView()

        whenever(webResourceError.errorCode).thenReturn(ERROR_HOST_LOOKUP)
        whenever(webResourceError.description).thenReturn("net::ERR_NAME_NOT_RESOLVED")
        whenever(webResourceRequest.isForMainFrame).thenReturn(true)
        whenever(webResourceRequest.url).thenReturn("intent://open".toUri())

        testee.onReceivedError(mockWebView, webResourceRequest, webResourceError)

        // Should not try to handle via shouldOverride for non-unsupported-scheme errors
        verify(listener, never()).handleNonHttpAppLink(any(), any())
    }

    private class TestWebView(
        context: Context,
    ) : WebView(context) {
        var webViewUrl: String? = null
        var originalUrlOverride: String? = EXAMPLE_URL

        override fun getUrl(): String? = webViewUrl

        override fun getOriginalUrl(): String? = originalUrlOverride

        override fun getProgress(): Int = 100
    }

    private fun startedLifecycleOwner(): LifecycleOwner = object : LifecycleOwner {
        override val lifecycle: Lifecycle = LifecycleRegistry(this).apply {
            currentState = Lifecycle.State.STARTED
        }
    }

    private class FakePluginPoint : PluginPoint<JsInjectorPlugin> {
        val plugin = FakeJsInjectorPlugin()

        override fun getPlugins(): Collection<JsInjectorPlugin> = listOf(plugin)
    }

    private class FakeJsInjectorPlugin : JsInjectorPlugin {
        var countFinished = 0
        var countStarted = 0
        var lastDesktopMode: Boolean? = null

        override fun onPageStarted(
            webView: WebView,
            url: String?,
            isDesktopMode: Boolean?,
            activeExperiments: List<Toggle>,
        ) {
            countStarted++
            lastDesktopMode = isDesktopMode
        }

        override fun onPageFinished(
            webView: WebView,
            url: String?,
            site: Site?,
        ) {
            countFinished++
        }
    }

    fun aHandler(): SslErrorHandler {
        val handler =
            mock<SslErrorHandler>().apply {
            }
        return handler
    }

    private fun aRSASslCertificate(): SslCertificate {
        val certificate =
            mock<X509Certificate>().apply {
                val key =
                    mock<RSAPublicKey>().apply {
                        whenever(this.algorithm).thenReturn("rsa")
                        whenever(this.modulus).thenReturn(BigInteger("1"))
                    }
                whenever(this.publicKey).thenReturn(key)
            }
        return mock<SslCertificate>().apply {
            whenever(x509Certificate).thenReturn(certificate)
        }
    }

    @Test
    fun whenDoUpdateVisitedHistoryOnDuckChatUrlAndUrlDiffersFromOriginalUrlThenNotifyListener() {
        val mockWebView = mock<WebView>()
        val duckChatUrl = "https://duck.ai/chat-1"
        whenever(mockWebView.originalUrl).thenReturn("https://duck.ai")
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(true)

        testee.doUpdateVisitedHistory(mockWebView, duckChatUrl, false)

        verify(listener).onHistoryUrlChanged(duckChatUrl)
    }

    @Test
    fun whenDoUpdateVisitedHistoryOnDuckChatUrlAndUrlMatchesOriginalUrlThenDoNotNotifyListener() {
        val mockWebView = mock<WebView>()
        val duckChatUrl = "https://duck.ai"
        whenever(mockWebView.originalUrl).thenReturn(duckChatUrl)
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(true)

        testee.doUpdateVisitedHistory(mockWebView, duckChatUrl, false)

        verify(listener, never()).onHistoryUrlChanged(any())
    }

    @Test
    fun whenDoUpdateVisitedHistoryOnNonDuckChatUrlThenDoNotNotifyListener() {
        val mockWebView = mock<WebView>()
        whenever(mockWebView.originalUrl).thenReturn(EXAMPLE_URL)
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(false)

        testee.doUpdateVisitedHistory(mockWebView, EXAMPLE_URL, false)

        verify(listener, never()).onHistoryUrlChanged(any())
    }

    companion object {
        const val EXAMPLE_URL = "https://example.com"
        const val SECOND_URL = "https://www.example.com"
        const val TAB_ID = "test-tab-page-load"
        const val DDG_URL = "https://duckduckgo.com"
        const val POST_RESPONSE_URL = "https://example.com/landing"
        const val FORM_PAGE_URL = "https://example.com/form"
        const val TYPED_URL = "https://typed.example.org/"
        const val EXAMPLE_SERP_URL = "https://duckduckgo.com/?q=test"
        const val DUCK_AI_URL = "https://duck.ai/?q=test"
    }
}
