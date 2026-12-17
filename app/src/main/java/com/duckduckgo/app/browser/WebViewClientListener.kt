/*
 * Copyright (c) 2017 DuckDuckGo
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

import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslCertificate
import android.os.Message
import android.view.View
import android.webkit.PermissionRequest
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import com.duckduckgo.app.browser.model.BasicAuthenticationRequest
import com.duckduckgo.app.global.model.Site
import com.duckduckgo.app.surrogates.SurrogateResponse
import com.duckduckgo.app.trackerdetection.model.TrackingEvent
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.malicioussiteprotection.api.MaliciousSiteProtection.Feed
import com.duckduckgo.site.permissions.api.SitePermissionsManager.SitePermissions

interface WebViewClientListener {
    fun onPageContentStart(url: String)

    fun pageRefreshed(refreshedUrl: String)

    /**
     * Called synchronously when a main-frame load starts, with the id identifying that load for
     * [com.duckduckgo.app.browser.pageload.PageLoadWideEvent]. A redirect hop starts a load of its own, so this fires
     * more than once per navigation. Progress reported from here until the next call belongs to [navigationId].
     */
    fun onMainFrameLoadStarted(navigationId: Long)

    fun onPageLoadTimeout()

    fun progressChanged(
        newProgress: Int,
        webViewNavigationState: WebViewNavigationState,
    )

    fun willOverrideUrl(newUrl: String)

    fun redirectTriggeredByGpc()

    fun onSitePermissionRequested(
        request: PermissionRequest,
        sitePermissionsAllowedToAsk: SitePermissions,
    )

    fun titleReceived(newTitle: String)

    fun trackerDetected(event: TrackingEvent)

    fun pageHasHttpResources(page: String)

    fun pageHasHttpResources(page: Uri)

    fun onCertificateReceived(certificate: SslCertificate?)

    fun sendEmailRequested(emailAddress: String)

    fun sendSmsRequested(telephoneNumber: String)

    fun dialTelephoneNumberRequested(telephoneNumber: String)

    fun goFullScreen(view: View)

    fun exitFullScreen()

    fun showFileChooser(
        filePathCallback: ValueCallback<Array<Uri>>,
        fileChooserParams: WebChromeClient.FileChooserParams,
    )

    fun handleAppLink(
        appLink: SpecialUrlDetector.UrlType.AppLink,
        isForMainFrame: Boolean,
        hasGesture: Boolean,
        sourceUrl: String? = null,
    ): Boolean

    fun handleNonHttpAppLink(
        nonHttpAppLink: SpecialUrlDetector.UrlType.NonHttpAppLink,
        hasGesture: Boolean,
    ): Boolean

    fun handleCloakedAmpLink(initialUrl: String)

    fun startProcessingTrackingLink()

    fun openMessageInNewTab(message: Message)

    fun openLinkInNewTab(uri: Uri)

    /**
     * Called for a main-frame duck.ai navigation. When the page is shown inside a custom tab, the
     * implementation opens the Duck Chat experience, closes the custom tab, and returns `true` so
     * the navigation is not loaded in the custom tab. Returns `false` otherwise (let navigation proceed).
     */
    fun handleDuckChatUrlInCustomTab(uri: Uri): Boolean

    fun recoverFromRenderProcessGone()

    fun requiresAuthentication(request: BasicAuthenticationRequest)

    fun closeCurrentTab()

    fun closeAndSelectSourceTab()

    fun closeAndReturnToSourceIfBlankTab()

    fun upgradedToHttps()

    fun surrogateDetected(surrogate: SurrogateResponse)

    suspend fun isDesktopSiteEnabled(url: String): Boolean

    fun isTabInForeground(): Boolean

    fun loginDetected()

    fun dosAttackDetected()

    fun iconReceived(
        url: String,
        icon: Bitmap,
    )

    fun iconReceived(
        visitedUrl: String,
        iconUrl: String,
    )

    fun prefetchFavicon(url: String)

    fun linkOpenedInNewTab(): Boolean

    fun isActiveTab(): Boolean

    fun onReceivedError(
        errorType: WebViewErrorResponse,
        url: String,
        errorCode: String,
    )

    fun onReceivedMaliciousSiteWarning(
        url: Uri,
        feed: Feed,
        exempted: Boolean,
        clientSideHit: Boolean,
        isMainframe: Boolean,
    )

    fun onReceivedMaliciousSiteSafe(
        url: Uri,
        isForMainFrame: Boolean,
    )

    fun recordErrorCode(
        error: String,
        url: String,
    )

    fun recordHttpErrorCode(
        statusCode: Int,
        url: String,
    )

    fun onSiteVisited(url: String, title: String?)

    fun getCurrentTabId(): String

    fun getSite(): Site?

    fun onReceivedSslError(
        handler: SslErrorHandler,
        errorResponse: SslErrorResponse,
    )

    fun onShouldOverride()

    /**
     * Called from shouldOverrideUrlLoading for main-frame navigations, after routing is decided.
     * [loadsInThisTab] is false when the navigation leaves this tab (external app, mailto/tel/sms, new tab, Duck.ai...).
     */
    fun onMainFrameNavigationDecided(loadsInThisTab: Boolean)

    /**
     * Called synchronously from onPageStarted, so unlike [pageStarted] it can't land after a newer shouldOverrideUrlLoading.
     */
    fun onMainFrameNavigationCommitted()

    /**
     * For navigations that never commit, e.g. HTTP 204.
     */
    fun onNavigationFinishedWithoutCommit()

    fun pageFinished(
        webView: WebView,
        webViewNavigationState: WebViewNavigationState,
        url: String?,
    )

    fun onPageCommitVisible(
        webViewNavigationState: WebViewNavigationState,
        url: String,
    )

    fun pageStarted(
        webViewNavigationState: WebViewNavigationState,
        activeExperiments: List<Toggle>,
    )

    /** Called when the URL changes via history.replaceState / history.pushState (no page reload). */
    fun onHistoryUrlChanged(url: String) {}
}
