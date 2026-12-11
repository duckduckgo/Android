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

package com.duckduckgo.pir.impl.common

import android.annotation.SuppressLint
import android.net.Uri
import android.os.SystemClock
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.duckduckgo.common.utils.DefaultDispatcherProvider
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.pir.impl.PirRemoteFeatures
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@SuppressLint("RequiresFeature")
@RunWith(AndroidJUnit4::class)
class RealPirWebViewDataCleanerTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val coroutineScope = CoroutineScope(SupervisorJob())

    private val webViewProvider = RealPirDetachedWebViewProvider(
        pirRequestInterceptor = object : PirRequestInterceptor {
            override fun shouldInterceptRequest(
                request: WebResourceRequest,
                documentUrlProvider: () -> Uri?,
            ): WebResourceResponse? = null
        },
        dispatcherProvider = DefaultDispatcherProvider(),
        pirRemoteFeatures = FakeFeatureToggleFactory.create(PirRemoteFeatures::class.java),
    )
    private val testee = RealPirWebViewDataCleaner(coroutineScope, DefaultDispatcherProvider())

    private val webViews = mutableListOf<WebView>()

    @Before
    fun setUp() {
        assumeTrue(WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE))
    }

    @After
    fun tearDown() {
        onMain { webViews.forEach { it.destroy() } }
        coroutineScope.cancel()
    }

    @Test
    fun whenEmailConfirmationDataIsCleanedThenScanCookiesSurvive() {
        val scanCookies = cookieManagerOfRunWebView(PirWebViewProfile.SCAN)
        val emailConfirmationCookies = cookieManagerOfRunWebView(PirWebViewProfile.EMAIL_CONFIRMATION)
        val defaultCookies = CookieManager.getInstance()
        setBrokerCookie(scanCookies, "scan=1")
        setBrokerCookie(emailConfirmationCookies, "email=1")
        setBrokerCookie(defaultCookies, "default=1")

        testee.cleanWebViewData(PirWebViewProfile.EMAIL_CONFIRMATION)

        awaitNoBrokerCookie(emailConfirmationCookies)
        assertNull(defaultCookies.getCookie(BROKER_URL))
        assertEquals("scan=1", scanCookies.getCookie(BROKER_URL))
    }

    @Test
    fun whenScanDataIsCleanedThenEmailConfirmationCookiesSurvive() {
        val scanCookies = cookieManagerOfRunWebView(PirWebViewProfile.SCAN)
        val emailConfirmationCookies = cookieManagerOfRunWebView(PirWebViewProfile.EMAIL_CONFIRMATION)
        val defaultCookies = CookieManager.getInstance()
        setBrokerCookie(scanCookies, "scan=1")
        setBrokerCookie(emailConfirmationCookies, "email=1")
        setBrokerCookie(defaultCookies, "default=1")

        testee.cleanWebViewData(PirWebViewProfile.SCAN)

        awaitNoBrokerCookie(scanCookies)
        assertNull(defaultCookies.getCookie(BROKER_URL))
        assertEquals("email=1", emailConfirmationCookies.getCookie(BROKER_URL))
    }

    private fun cookieManagerOfRunWebView(profile: PirWebViewProfile): CookieManager = onMain {
        val webView = webViewProvider.createInstance(
            context = context,
            profile = profile,
            scriptToLoad = "",
            userAgent = PirWebViewUserAgent(userAgent = "test-user-agent"),
            onPageLoaded = {},
            onPageLoadFailed = {},
            onRendererGone = {},
        )
        webViews += webView
        val webViewProfile = WebViewCompat.getProfile(webView)
        assertEquals(profile.profileName, webViewProfile.name)
        webViewProfile.cookieManager
    }

    private fun setBrokerCookie(cookieManager: CookieManager, cookie: String) {
        cookieManager.setCookie(BROKER_URL, cookie)
        cookieManager.flush()
        assertEquals(cookie, cookieManager.getCookie(BROKER_URL))
    }

    private fun awaitNoBrokerCookie(cookieManager: CookieManager) {
        val deadline = SystemClock.uptimeMillis() + TIMEOUT_MS
        while (cookieManager.getCookie(BROKER_URL) != null && SystemClock.uptimeMillis() < deadline) {
            instrumentation.waitForIdleSync()
            SystemClock.sleep(POLL_INTERVAL_MS)
        }
        assertNull(cookieManager.getCookie(BROKER_URL))
    }

    private fun <T> onMain(block: () -> T): T {
        var result: Result<T>? = null
        instrumentation.runOnMainSync { result = runCatching(block) }
        return result!!.getOrThrow()
    }

    private companion object {
        const val BROKER_URL = "https://broker.example"
        const val TIMEOUT_MS = 5_000L
        const val POLL_INTERVAL_MS = 50L
    }
}
