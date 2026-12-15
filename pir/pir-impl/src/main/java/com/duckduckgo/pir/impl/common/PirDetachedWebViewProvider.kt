/*
 * Copyright (c) 2025 DuckDuckGo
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
import android.content.Context
import android.graphics.Bitmap
import android.os.Message
import android.view.View
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.net.toUri
import androidx.webkit.UserAgentMetadata
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.pir.impl.PirRemoteFeatures
import com.duckduckgo.pir.impl.R
import com.duckduckgo.pir.impl.common.PirJobConstants.DBP_INITIAL_URL
import dev.zacsweers.metro.ContributesBinding
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import logcat.LogPriority.WARN
import logcat.logcat
import javax.inject.Inject
import kotlin.math.roundToInt

interface PirDetachedWebViewProvider {
    /**
     * This method returns an instance of WebView created using the given [context] with every necessary
     * configuration setup for pir to run.
     *
     * @param context in which the webview should run - could be service/activity
     * @param profile the WebView profile that holds the WebView's cookies and web storage, when the device supports
     * multiple profiles. Otherwise the WebView uses the default profile.
     * @param scriptToLoad the JS script that is needed for PIR to run.
     * @param userAgent the user agent and client hints the WebView should use for the broker it runs.
     * @param onPageLoaded callback to receive whenever a url has finished loading.
     * @param onPageLoadFailed callback to receive whenever a url has failed to load.
     * @param onRendererGone callback to receive whenever the WebView's renderer process has died.
     */
    fun createInstance(
        context: Context,
        profile: PirWebViewProfile,
        scriptToLoad: String,
        userAgent: PirWebViewUserAgent,
        onPageLoaded: (String?) -> Unit,
        onPageLoadFailed: (String?) -> Unit,
        onRendererGone: (didCrash: Boolean) -> Unit,
    ): WebView

    /**
     * This method configures the [WebView] passed to be able to run pir scripts.
     *
     * @param webView in which PIR should run
     * @param scriptToLoad the JS script that is needed for PIR to run.
     * @param userAgent the user agent and client hints the WebView should use for the broker it runs.
     * @param onPageLoaded callback to receive whenever a url has finished loading.
     * @param onPageLoadFailed callback to receive whenever a url has failed to load.
     * @param onRendererGone callback to receive whenever the WebView's renderer process has died.
     */
    fun setupWebView(
        webView: WebView,
        scriptToLoad: String,
        userAgent: PirWebViewUserAgent,
        onPageLoaded: (String?) -> Unit,
        onPageLoadFailed: (String?) -> Unit,
        onRendererGone: (didCrash: Boolean) -> Unit,
    ): WebView
}

@ContributesBinding(AppScope::class)
class RealPirDetachedWebViewProvider @Inject constructor(
    private val pirRequestInterceptor: PirRequestInterceptor,
    private val dispatcherProvider: DispatcherProvider,
    private val pirRemoteFeatures: PirRemoteFeatures,
) :
    PirDetachedWebViewProvider {
    @SuppressLint("SetJavaScriptEnabled")
    override fun createInstance(
        context: Context,
        profile: PirWebViewProfile,
        scriptToLoad: String,
        userAgent: PirWebViewUserAgent,
        onPageLoaded: (String?) -> Unit,
        onPageLoadFailed: (String?) -> Unit,
        onRendererGone: (didCrash: Boolean) -> Unit,
    ): WebView {
        val webView = WebView(context)
        if (pirRemoteFeatures.webViewProfiles().isEnabled() && WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            WebViewCompat.setProfile(webView, profile.profileName)
        }
        // A detached WebView is never measured, so pages would lay out at 0×0. Nothing triggers another layout pass
        // while it stays detached, so sizing it once is enough. The width is wide enough for desktop breakpoints, and the
        // height follows the screen's aspect ratio so the viewport stays consistent with what `screen` reports.
        if (pirRemoteFeatures.scanWebViewSize().isEnabled()) {
            webView.layOutAtScreenRatio(SCAN_WEBVIEW_WIDTH_CSS_PX)
        }
        return setupWebView(webView, scriptToLoad, userAgent, onPageLoaded, onPageLoadFailed, onRendererGone)
    }

    private fun WebView.layOutAtScreenRatio(widthCssPx: Int) {
        val metrics = resources.displayMetrics
        val widthPx = (widthCssPx * metrics.density).roundToInt()
        val heightPx = (widthPx.toLong() * metrics.heightPixels / metrics.widthPixels).toInt()
        measure(
            View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY),
        )
        layout(0, 0, widthPx, heightPx)
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun setupWebView(
        webView: WebView,
        scriptToLoad: String,
        userAgent: PirWebViewUserAgent,
        onPageLoaded: (String?) -> Unit,
        onPageLoadFailed: (String?) -> Unit,
        onRendererGone: (didCrash: Boolean) -> Unit,
    ): WebView {
        return webView.apply {
            webChromeClient = object : WebChromeClient() {
                override fun onCreateWindow(
                    view: WebView?,
                    isDialog: Boolean,
                    isUserGesture: Boolean,
                    message: Message,
                ): Boolean {
                    val transport = message.obj as WebView.WebViewTransport
                    transport.webView = this@apply
                    message.sendToTarget()
                    return true
                }
            }
            webViewClient = object : WebViewClient() {
                private var requestedUrl: String? = null
                private var receivedError: Boolean = false
                private var pageLoadReported: Boolean = false

                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): WebResourceResponse? {
                    request ?: return null
                    return pirRequestInterceptor.shouldInterceptRequest(request) {
                        runBlocking { withContext(dispatcherProvider.main()) { view?.url } }?.toUri()
                    }
                }

                @SuppressLint("RequiresFeature")
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): Boolean {
                    return false
                }

                override fun onPageStarted(
                    view: WebView?,
                    url: String?,
                    favicon: Bitmap?,
                ) {
                    super.onPageStarted(view, url, favicon)
                    logcat { "PIR-SCAN: __________________________" }
                    logcat { "PIR-SCAN: webview onPageStarted $url" }
                    requestedUrl = url
                    receivedError = false
                    pageLoadReported = false
                    view?.evaluateJavascript("javascript:$scriptToLoad", null)
                }

                override fun onPageFinished(
                    view: WebView?,
                    url: String?,
                ) {
                    // WebView can fire onPageFinished more than once for a single navigation.
                    // A duplicate that arrives while the engine is already awaiting its next
                    // requested load gets consumed as that load's completion, advancing the
                    // engine one navigation early, so report at most once per onPageStarted.
                    if (!receivedError && !pageLoadReported) {
                        pageLoadReported = true
                        logcat { "PIR-SCAN: webview onPageFinished receivedError $receivedError requestedUrl $requestedUrl for url $url" }
                        onPageLoaded(url)
                    }
                    super.onPageFinished(view, url)
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?,
                ) {
                    if (request?.isForMainFrame == true &&
                        requestedUrl == request.url.toString() &&
                        requestedUrl != DBP_INITIAL_URL
                    ) {
                        logcat {
                            """
                            PIR-SCAN: webview onReceivedError requestedUrl $requestedUrl for url ${request.url}
                            mainframe ${request.isForMainFrame}
                            """.trimIndent()
                        }
                        receivedError = true
                        onPageLoadFailed(requestedUrl)
                    }
                    super.onReceivedError(view, request, error)
                }

                override fun onRenderProcessGone(
                    view: WebView?,
                    detail: RenderProcessGoneDetail?,
                ): Boolean {
                    val didCrash = detail?.didCrash() == true
                    logcat { "PIR-SCAN: onRenderProcessGone didCrash=$didCrash - keeping :pir process alive" }
                    onRendererGone(didCrash)
                    // keep host process alive
                    return true
                }
            }
            applyClientHints(userAgent.clientHints)
            settings.apply {
                userAgentString = userAgent.userAgent
                javaScriptEnabled = true
                domStorageEnabled = true
                loadWithOverviewMode = true
                useWideViewPort = true
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                cacheMode = WebSettings.LOAD_NO_CACHE
            }
        }
    }

    /**
     * WebView keeps its metadata across loads, so a reused WebView would carry one broker's hints into the next.
     * The WebView's own metadata is remembered the first time hints are applied and restored, without device details,
     * for brokers without hints; a WebView that never had hints is left untouched, so it keeps sending only the
     * low-entropy hints.
     */
    @SuppressLint("RequiresFeature")
    private fun WebView.applyClientHints(clientHints: PirClientHints?) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) return
        val savedDefaultMetadata = getTag(R.id.pirDefaultUserAgentMetadata) as? UserAgentMetadata
        if (clientHints == null && savedDefaultMetadata == null) return

        runCatching {
            val defaultMetadata = savedDefaultMetadata
                ?: WebSettingsCompat.getUserAgentMetadata(settings).also { setTag(R.id.pirDefaultUserAgentMetadata, it) }
            val metadata = clientHints?.toUserAgentMetadata(
                defaultMetadata = defaultMetadata,
                supportsFormFactors = WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA_FORM_FACTORS),
            ) ?: defaultMetadata.withoutDeviceDetails()
            WebSettingsCompat.setUserAgentMetadata(settings, metadata)
        }.onFailure {
            logcat(WARN) { "PIR-SCAN: Failed to apply client hints $clientHints: $it" }
        }
    }

    private companion object {
        const val SCAN_WEBVIEW_WIDTH_CSS_PX = 1024
    }
}
