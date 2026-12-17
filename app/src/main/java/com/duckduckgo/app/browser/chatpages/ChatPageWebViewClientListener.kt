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

package com.duckduckgo.app.browser.chatpages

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
import com.duckduckgo.app.browser.SpecialUrlDetector
import com.duckduckgo.app.browser.SslErrorResponse
import com.duckduckgo.app.browser.WebViewClientListener
import com.duckduckgo.app.browser.WebViewErrorResponse
import com.duckduckgo.app.browser.WebViewNavigationState
import com.duckduckgo.app.browser.model.BasicAuthenticationRequest
import com.duckduckgo.app.global.model.Site
import com.duckduckgo.app.surrogates.SurrogateResponse
import com.duckduckgo.app.trackerdetection.model.TrackingEvent
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.malicioussiteprotection.api.MaliciousSiteProtection.Feed
import com.duckduckgo.site.permissions.api.SitePermissionsManager.SitePermissions

/**
 * Lets a chat page reuse [com.duckduckgo.app.browser.BrowserWebViewClient], so its requests get the browser's protections,
 * without a tab behind it. Anything that needs a real tab (dialogs, sign-in, warnings) is declined or sent to one.
 */
class ChatPageWebViewClientListener(
    private val pageTabId: String,
    private val isShowing: () -> Boolean,
    private val onUrl: (String) -> Unit,
    private val onTitle: (String) -> Unit,
    private val onMaliciousSite: (Uri) -> Unit,
) : WebViewClientListener {

    override fun pageStarted(webViewNavigationState: WebViewNavigationState, activeExperiments: List<Toggle>) {
        webViewNavigationState.currentUrl?.let(onUrl)
    }

    override fun pageFinished(webView: WebView, webViewNavigationState: WebViewNavigationState, url: String?) {
        url?.let(onUrl)
        webView.title?.takeIf { it.isNotBlank() }?.let(onTitle)
    }

    override fun onPageCommitVisible(webViewNavigationState: WebViewNavigationState, url: String) = onUrl(url)

    override fun titleReceived(newTitle: String) = onTitle(newTitle)

    override fun onReceivedMaliciousSiteWarning(url: Uri, feed: Feed, exempted: Boolean, clientSideHit: Boolean, isMainframe: Boolean) {
        if (isMainframe && !exempted) onMaliciousSite(url)
    }

    // The real tab shows the certificate warning and the sign-in prompt; a page cannot, so it declines.
    override fun onReceivedSslError(handler: SslErrorHandler, errorResponse: SslErrorResponse) = handler.cancel()

    override fun requiresAuthentication(request: BasicAuthenticationRequest) = request.handler.cancel()

    override fun handleAppLink(appLink: SpecialUrlDetector.UrlType.AppLink, isForMainFrame: Boolean, hasGesture: Boolean): Boolean = false

    override fun handleNonHttpAppLink(nonHttpAppLink: SpecialUrlDetector.UrlType.NonHttpAppLink, hasGesture: Boolean): Boolean = true

    override fun handleDuckChatUrlInCustomTab(uri: Uri): Boolean = false

    override fun getCurrentTabId(): String = pageTabId

    override fun getSite(): Site? = null

    override fun isTabInForeground(): Boolean = isShowing()

    override fun isActiveTab(): Boolean = isShowing()

    override fun linkOpenedInNewTab(): Boolean = false

    override suspend fun isDesktopSiteEnabled(url: String): Boolean = false

    override fun onPageContentStart(url: String) = Unit
    override fun pageRefreshed(refreshedUrl: String) = Unit
    override fun onMainFrameLoadStarted(navigationId: Long) = Unit
    override fun onPageLoadTimeout() = Unit
    override fun progressChanged(newProgress: Int, webViewNavigationState: WebViewNavigationState) = Unit
    override fun willOverrideUrl(newUrl: String) = Unit
    override fun redirectTriggeredByGpc() = Unit
    override fun onSitePermissionRequested(request: PermissionRequest, sitePermissionsAllowedToAsk: SitePermissions) = request.deny()
    override fun trackerDetected(event: TrackingEvent) = Unit
    override fun pageHasHttpResources(page: String) = Unit
    override fun pageHasHttpResources(page: Uri) = Unit
    override fun onCertificateReceived(certificate: SslCertificate?) = Unit
    override fun sendEmailRequested(emailAddress: String) = Unit
    override fun sendSmsRequested(telephoneNumber: String) = Unit
    override fun dialTelephoneNumberRequested(telephoneNumber: String) = Unit
    override fun goFullScreen(view: View) = Unit
    override fun exitFullScreen() = Unit
    override fun showFileChooser(filePathCallback: ValueCallback<Array<Uri>>, fileChooserParams: WebChromeClient.FileChooserParams) =
        filePathCallback.onReceiveValue(null)
    override fun handleCloakedAmpLink(initialUrl: String) = Unit
    override fun startProcessingTrackingLink() = Unit
    override fun openMessageInNewTab(message: Message) = Unit
    override fun openLinkInNewTab(uri: Uri) = Unit
    override fun recoverFromRenderProcessGone() = Unit
    override fun closeCurrentTab() = Unit
    override fun closeAndSelectSourceTab() = Unit
    override fun closeAndReturnToSourceIfBlankTab() = Unit
    override fun upgradedToHttps() = Unit
    override fun surrogateDetected(surrogate: SurrogateResponse) = Unit
    override fun loginDetected() = Unit
    override fun dosAttackDetected() = Unit
    override fun iconReceived(url: String, icon: Bitmap) = Unit
    override fun iconReceived(visitedUrl: String, iconUrl: String) = Unit
    override fun prefetchFavicon(url: String) = Unit
    override fun onReceivedError(errorType: WebViewErrorResponse, url: String, errorCode: String) = Unit
    override fun onReceivedMaliciousSiteSafe(url: Uri, isForMainFrame: Boolean) = Unit
    override fun recordErrorCode(error: String, url: String) = Unit
    override fun recordHttpErrorCode(statusCode: Int, url: String) = Unit
    override fun onSiteVisited(url: String, title: String?) = Unit
    override fun onShouldOverride() = Unit
    override fun onMainFrameNavigationDecided(loadsInThisTab: Boolean) = Unit
    override fun onMainFrameNavigationCommitted() = Unit
    override fun onNavigationFinishedWithoutCommit() = Unit
}
