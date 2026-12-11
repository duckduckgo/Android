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
import androidx.webkit.Profile
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.duckduckgo.common.utils.DefaultDispatcherProvider
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle.State
import com.duckduckgo.pir.impl.PirRemoteFeatures
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

@SuppressLint("RequiresFeature")
@RunWith(AndroidJUnit4::class)
class RealPirWebViewDataCleanerTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val coroutineScope = CoroutineScope(SupervisorJob())
    private val pirRemoteFeatures = FakeFeatureToggleFactory.create(PirRemoteFeatures::class.java)

    private val webViewProvider = RealPirDetachedWebViewProvider(
        pirRequestInterceptor = object : PirRequestInterceptor {
            override fun shouldInterceptRequest(
                request: WebResourceRequest,
                documentUrlProvider: () -> Uri?,
            ): WebResourceResponse? = null
        },
        dispatcherProvider = DefaultDispatcherProvider(),
        pirRemoteFeatures = pirRemoteFeatures,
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
    fun whenWebViewProfilesEnabledThenRunWebViewIsInItsRunTypeProfile() {
        // OPT_OUT is checked by the profile creation test, which needs it not to exist yet.
        listOf(PirWebViewProfile.SCAN, PirWebViewProfile.EMAIL_CONFIRMATION).forEach { profile ->
            assertEquals(profile.profileName, profileNameOf(createRunWebView(profile)))
        }
    }

    @Test
    fun whenNoRunHasUsedTheProfileThenCleaningDoesNotCreateIt() {
        val profile = PirWebViewProfile.OPT_OUT
        // A profile left on disk by an earlier run of this test can only be deleted before this process loads it.
        onMain { ProfileStore.getInstance().deleteProfile(profile.profileName) }
        assertFalse(profile.profileName in allProfileNames())

        testee.cleanWebViewData(profile)
        awaitProfileCleanup()

        assertFalse(profile.profileName in allProfileNames())
        assertEquals(profile.profileName, profileNameOf(createRunWebView(profile)))
        assertTrue(profile.profileName in allProfileNames())
    }

    @Test
    fun whenWebViewProfilesDisabledThenRunWebViewStaysInDefaultProfile() {
        pirRemoteFeatures.webViewProfiles().setRawStoredState(State(enable = false))

        PirWebViewProfile.entries.forEach { profile ->
            assertEquals(Profile.DEFAULT_PROFILE_NAME, profileNameOf(createRunWebView(profile)))
        }
    }

    @Test
    fun whenEmailConfirmationDataIsCleanedThenScanLocalStorageSurvives() {
        val scanPage = BrokerPage(PirWebViewProfile.SCAN)
        val emailConfirmationPage = BrokerPage(PirWebViewProfile.EMAIL_CONFIRMATION)
        scanPage.load()
        emailConfirmationPage.load()
        assertEquals("\"scan\"", scanPage.evaluate("localStorage.setItem('k', 'scan'); localStorage.getItem('k')"))
        assertEquals(
            "\"email\"",
            emailConfirmationPage.evaluate("localStorage.setItem('k', 'email'); localStorage.getItem('k')"),
        )

        testee.cleanWebViewData(PirWebViewProfile.EMAIL_CONFIRMATION)

        awaitNoLocalStorageValue(emailConfirmationPage)
        scanPage.load()
        assertEquals("\"scan\"", scanPage.evaluate(READ_LOCAL_STORAGE))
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

    private fun cookieManagerOfRunWebView(profile: PirWebViewProfile): CookieManager {
        val webView = createRunWebView(profile)
        return onMain {
            val webViewProfile = WebViewCompat.getProfile(webView)
            assertEquals(profile.profileName, webViewProfile.name)
            webViewProfile.cookieManager
        }
    }

    private fun createRunWebView(
        profile: PirWebViewProfile,
        onPageLoaded: (String?) -> Unit = {},
    ): WebView = onMain {
        webViewProvider.createInstance(
            context = context,
            profile = profile,
            scriptToLoad = "",
            userAgent = PirWebViewUserAgent(userAgent = "test-user-agent"),
            onPageLoaded = onPageLoaded,
            onPageLoadFailed = {},
            onRendererGone = {},
        ).also { webViews += it }
    }

    private fun profileNameOf(webView: WebView): String = onMain { WebViewCompat.getProfile(webView).name }

    private fun allProfileNames(): List<String> = onMain { ProfileStore.getInstance().allProfileNames }

    private fun awaitProfileCleanup() {
        runBlocking { coroutineScope.coroutineContext.job.children.toList().joinAll() }
    }

    private fun awaitNoLocalStorageValue(page: BrokerPage) {
        val deadline = SystemClock.uptimeMillis() + TIMEOUT_MS
        var value: String?
        do {
            page.load()
            value = page.evaluate(READ_LOCAL_STORAGE)
        } while (value != "null" && SystemClock.uptimeMillis() < deadline)
        assertEquals("null", value)
    }

    private inner class BrokerPage(profile: PirWebViewProfile) {
        private val loadedUrls = LinkedBlockingQueue<String>()
        private val webView = createRunWebView(profile) { url -> loadedUrls.put(url.orEmpty()) }

        fun load() {
            loadedUrls.clear()
            onMain { webView.loadDataWithBaseURL(BROKER_URL_WITH_PATH, "<html></html>", "text/html", "utf-8", null) }
            val loadedUrl = loadedUrls.poll(TIMEOUT_MS, TimeUnit.MILLISECONDS)
            assertNotNull("Broker page did not load", loadedUrl)
        }

        fun evaluate(script: String): String {
            val latch = CountDownLatch(1)
            var result: String? = null
            onMain {
                webView.evaluateJavascript(script) {
                    result = it
                    latch.countDown()
                }
            }
            assertTrue("Script did not return", latch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS))
            return result!!
        }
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
        const val BROKER_URL_WITH_PATH = "https://broker.example/"
        const val READ_LOCAL_STORAGE = "localStorage.getItem('k')"
        const val TIMEOUT_MS = 5_000L
        const val POLL_INTERVAL_MS = 50L
    }
}
