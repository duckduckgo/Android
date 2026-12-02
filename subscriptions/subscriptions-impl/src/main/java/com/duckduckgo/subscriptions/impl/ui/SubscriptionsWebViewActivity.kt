/*
 * Copyright (c) 2023 DuckDuckGo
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

package com.duckduckgo.subscriptions.impl.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Message
import android.provider.Settings
import android.view.MenuItem
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.annotation.AnyThread
import androidx.appcompat.widget.Toolbar
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.duckduckgo.app.browser.SpecialUrlDetector
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.browser.api.ui.BrowserScreens.SettingsScreenNoParams
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.codegen.annotations.ContributeToActivityStarter
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.DuckDuckGoActivity
import com.duckduckgo.common.ui.view.dialog.TextAlertDialogBuilder
import com.duckduckgo.common.ui.view.hide
import com.duckduckgo.common.ui.view.makeSnackbarWithNoBottomInset
import com.duckduckgo.common.ui.view.show
import com.duckduckgo.common.ui.viewbinding.viewBinding
import com.duckduckgo.common.utils.ConflatedJob
import com.duckduckgo.common.utils.edgetoedge.EdgeToEdgeHandler
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.downloads.api.DOWNLOAD_SNACKBAR_DELAY
import com.duckduckgo.downloads.api.DOWNLOAD_SNACKBAR_LENGTH
import com.duckduckgo.downloads.api.DownloadCommand
import com.duckduckgo.downloads.api.DownloadConfirmation
import com.duckduckgo.downloads.api.DownloadConfirmationDialogListener
import com.duckduckgo.downloads.api.DownloadStateListener
import com.duckduckgo.downloads.api.DownloadsFileActions
import com.duckduckgo.downloads.api.FileDownloader
import com.duckduckgo.downloads.api.FileDownloader.PendingFileDownload
import com.duckduckgo.duckchat.api.DuckChat
import com.duckduckgo.duckchat.api.DuckChatEntryPoint
import com.duckduckgo.js.messaging.api.JsCallbackData
import com.duckduckgo.js.messaging.api.JsMessageCallback
import com.duckduckgo.js.messaging.api.JsMessaging
import com.duckduckgo.js.messaging.api.SubscriptionEventData
import com.duckduckgo.mobile.android.R
import com.duckduckgo.navigation.api.GlobalActivityStarter
import com.duckduckgo.navigation.api.GlobalActivityStarter.ActivityParams
import com.duckduckgo.navigation.api.getActivityParams
import com.duckduckgo.pir.api.PirScreens.PirDashboardWebViewScreen
import com.duckduckgo.pir.api.PirScreens.PirDesktopScreen
import com.duckduckgo.subscriptions.api.SubscriptionOnboardingFeature
import com.duckduckgo.subscriptions.api.SubscriptionScreens.RestoreSubscriptionScreenWithParams
import com.duckduckgo.subscriptions.api.SubscriptionScreens.SubscriptionOnboardingFeatureInfoScreen
import com.duckduckgo.subscriptions.api.SubscriptionScreens.SubscriptionOnboardingScreenWithEmptyParams
import com.duckduckgo.subscriptions.api.SubscriptionScreens.SubscriptionPurchase
import com.duckduckgo.subscriptions.api.SubscriptionScreens.SubscriptionUpgrade
import com.duckduckgo.subscriptions.api.Subscriptions
import com.duckduckgo.subscriptions.impl.PurchaseExperiments
import com.duckduckgo.subscriptions.impl.R.plurals
import com.duckduckgo.subscriptions.impl.R.string
import com.duckduckgo.subscriptions.impl.SubscriptionsConstants.FEATURE_PAGE_QUERY_PARAM_KEY
import com.duckduckgo.subscriptions.impl.SubscriptionsConstants.ITR_URL
import com.duckduckgo.subscriptions.impl.SubscriptionsFeature
import com.duckduckgo.subscriptions.impl.appendFunnelOriginParam
import com.duckduckgo.subscriptions.impl.databinding.ActivitySubscriptionsWebviewBinding
import com.duckduckgo.subscriptions.impl.internal.SubscriptionsUrlProvider
import com.duckduckgo.subscriptions.impl.pixels.CancellationFlowLoadFailureReason
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixelSender
import com.duckduckgo.subscriptions.impl.ui.SubscriptionWebViewViewModel.Command
import com.duckduckgo.subscriptions.impl.ui.SubscriptionWebViewViewModel.Command.BackToSettings
import com.duckduckgo.subscriptions.impl.ui.SubscriptionWebViewViewModel.Command.BackToSettingsActivateSuccess
import com.duckduckgo.subscriptions.impl.ui.SubscriptionWebViewViewModel.Command.ComputeUserSettings
import com.duckduckgo.subscriptions.impl.ui.SubscriptionWebViewViewModel.Command.GoToDuckAI
import com.duckduckgo.subscriptions.impl.ui.SubscriptionWebViewViewModel.Command.GoToITR
import com.duckduckgo.subscriptions.impl.ui.SubscriptionWebViewViewModel.Command.GoToNetP
import com.duckduckgo.subscriptions.impl.ui.SubscriptionWebViewViewModel.Command.GoToPIR
import com.duckduckgo.subscriptions.impl.ui.SubscriptionWebViewViewModel.Command.GoToPIRDashboard
import com.duckduckgo.subscriptions.impl.ui.SubscriptionWebViewViewModel.Command.OpenNotificationSettings
import com.duckduckgo.subscriptions.impl.ui.SubscriptionWebViewViewModel.Command.Reload
import com.duckduckgo.subscriptions.impl.ui.SubscriptionWebViewViewModel.Command.RequestNotificationsPermission
import com.duckduckgo.subscriptions.impl.ui.SubscriptionWebViewViewModel.Command.RequestStoreCancellation
import com.duckduckgo.subscriptions.impl.ui.SubscriptionWebViewViewModel.Command.RestoreSubscription
import com.duckduckgo.subscriptions.impl.ui.SubscriptionWebViewViewModel.Command.SendJsEvent
import com.duckduckgo.subscriptions.impl.ui.SubscriptionWebViewViewModel.Command.SendResponseToJs
import com.duckduckgo.subscriptions.impl.ui.SubscriptionWebViewViewModel.Command.ShowFeatureInfo
import com.duckduckgo.subscriptions.impl.ui.SubscriptionWebViewViewModel.Command.ShowNotificationsDeniedDialog
import com.duckduckgo.subscriptions.impl.ui.SubscriptionWebViewViewModel.Command.SubscriptionChangeSelected
import com.duckduckgo.subscriptions.impl.ui.SubscriptionWebViewViewModel.Command.SubscriptionSelected
import com.duckduckgo.subscriptions.impl.ui.SubscriptionWebViewViewModel.PurchaseStateView
import com.duckduckgo.subscriptions.impl.ui.SubscriptionsWebViewActivityWithParams.ToolbarConfig
import com.duckduckgo.subscriptions.impl.ui.SubscriptionsWebViewActivityWithParams.ToolbarConfig.CustomTitle
import com.duckduckgo.subscriptions.impl.ui.SubscriptionsWebViewActivityWithParams.ToolbarConfig.DaxSubscription
import com.duckduckgo.subscriptions.impl.wideevents.SubscriptionRestoreWideEvent
import com.duckduckgo.user.agent.api.UserAgentProvider
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.flow.cancellable
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.launch
import logcat.logcat
import org.json.JSONObject
import java.io.File
import java.io.Serializable
import javax.inject.Inject
import javax.inject.Named

data class SubscriptionsWebViewActivityWithParams(
    val url: String,
    val toolbarConfig: ToolbarConfig = DaxSubscription,
    val origin: String? = null,
    val launchPixel: String? = null,
) : ActivityParams {

    sealed class ToolbarConfig : Serializable {
        data object DaxSubscription : ToolbarConfig() {
            private fun readResolve(): Any = DaxSubscription
        }

        data class CustomTitle(val title: String) : ToolbarConfig()
    }
}

data object SubscriptionCancellationFlowScreen : ActivityParams

@InjectWith(
    scope = ActivityScope::class,
)
@ContributeToActivityStarter(SubscriptionPurchase::class, screenName = "subscriptions.purchase")
@ContributeToActivityStarter(SubscriptionUpgrade::class, screenName = "subscriptions.upgrade")
@ContributeToActivityStarter(SubscriptionsWebViewActivityWithParams::class)
@ContributeToActivityStarter(SubscriptionCancellationFlowScreen::class)
class SubscriptionsWebViewActivity : DuckDuckGoActivity(), DownloadConfirmationDialogListener {

    @Inject
    @Named("Subscriptions")
    lateinit var subscriptionJsMessaging: JsMessaging

    @Inject
    @Named("Itr")
    lateinit var itrJsMessaging: JsMessaging

    @Inject
    lateinit var userAgent: UserAgentProvider

    @Inject
    lateinit var globalActivityStarter: GlobalActivityStarter

    @Inject
    lateinit var specialUrlDetector: SpecialUrlDetector

    @Inject
    lateinit var appBuildConfig: AppBuildConfig

    @Inject
    lateinit var downloadConfirmation: DownloadConfirmation

    @Inject
    lateinit var fileDownloader: FileDownloader

    @Inject
    lateinit var downloadCallback: DownloadStateListener

    @Inject
    lateinit var downloadsFileActions: DownloadsFileActions

    @Inject
    lateinit var pixelSender: SubscriptionPixelSender

    @Inject
    lateinit var pixel: Pixel

    @Inject
    lateinit var duckChat: DuckChat

    @Inject
    lateinit var subscriptions: Subscriptions

    @Inject
    lateinit var subscriptionsUrlProvider: SubscriptionsUrlProvider

    @Inject
    lateinit var subscriptionsFeature: SubscriptionsFeature

    @Inject
    lateinit var subscriptionRestoreWideEvent: SubscriptionRestoreWideEvent

    @Inject
    lateinit var edgeToEdgeHandler: EdgeToEdgeHandler

    private val viewModel: SubscriptionWebViewViewModel by bindViewModel()

    private val binding: ActivitySubscriptionsWebviewBinding by viewBinding()

    private lateinit var params: SubscriptionsWebViewActivityWithParams
    private var isCancellationFlow = false
    private var cancellationFlowLoadFailed = false

    // Used to represent a file to download, but may first require permission
    private var pendingFileDownload: PendingFileDownload? = null
    private var pendingNotificationsPermissionRequestId: String? = null
    private val downloadMessagesJob = ConflatedJob()

    private val notificationsPermissionLauncher = registerForActivityResult(RequestPermission()) { granted ->
        pendingNotificationsPermissionRequestId?.let { id ->
            viewModel.onNotificationsPermissionResult(id, granted)
        }
        pendingNotificationsPermissionRequestId = null
    }
    private var isShowingFeatureInfo = false
    private val featureInfoLauncher = registerForActivityResult(StartActivityForResult()) {
        isShowingFeatureInfo = false
    }

    private val toolbar
        get() = binding.includeToolbar.toolbar

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        params = convertIntoSubscriptionWebViewActivityParams(intent).also {
            logcat { "Subscription Flow: entering with params $it" }
        }

        enableTransparentEdgeToEdge()

        if (savedInstanceState == null) {
            params.launchPixel?.let { pixel.fire(it) }
        }

        setContentView(binding.root)
        setupInternalToolbar(toolbar)

        configureEdgeToEdgeInsets()

        binding.webview.let {
            subscriptionJsMessaging.register(
                it,
                object : JsMessageCallback() {
                    override fun process(
                        featureName: String,
                        method: String,
                        id: String?,
                        data: JSONObject?,
                    ) {
                        viewModel.processJsCallbackMessage(featureName, method, id, data)
                    }
                },
            )
            itrJsMessaging.register(it, null)
            it.webChromeClient = object : WebChromeClient() {

                override fun onCreateWindow(
                    view: WebView?,
                    isDialog: Boolean,
                    isUserGesture: Boolean,
                    message: Message,
                ): Boolean {
                    val transport = message.obj as WebView.WebViewTransport
                    transport.webView = it
                    message.sendToTarget()
                    return true
                }

                override fun onProgressChanged(
                    view: WebView?,
                    newProgress: Int,
                ) {
                    if (newProgress == 100) {
                        if (canGoBack()) {
                            toolbar.setNavigationIcon(R.drawable.ic_arrow_left_24)
                        } else {
                            toolbar.setNavigationIcon(R.drawable.ic_close_24)
                        }
                    }
                    super.onProgressChanged(view, newProgress)
                }
            }
            it.webViewClient = SubscriptionsWebViewClient(
                specialUrlDetector = specialUrlDetector,
                context = this,
                onRenderProcessCrash = ::recoverFromRenderProcessCrash,
                subscriptionRestoreWideEvent = subscriptionRestoreWideEvent,
                onMainFrameLoadError = if (isCancellationFlow) ::onCancellationFlowLoadError else null,
            )
            it.settings.apply {
                userAgentString = CUSTOM_UA
                javaScriptEnabled = true
                domStorageEnabled = true
                loadWithOverviewMode = true
                useWideViewPort = true
                builtInZoomControls = true
                displayZoomControls = false
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                setSupportMultipleWindows(false)
                setSupportZoom(true)
            }
            it.setDownloadListener { url, _, contentDisposition, mimeType, _ ->
                requestFileDownload(url, contentDisposition, mimeType, true)
            }
        }

        viewModel.start()

        viewModel.commands()
            .flowWithLifecycle(lifecycle, Lifecycle.State.STARTED)
            .onEach { processCommand(it) }
            .launchIn(lifecycleScope)

        viewModel.initialUrl
            .flowWithLifecycle(lifecycle, Lifecycle.State.STARTED)
            .filterNotNull()
            .take(1)
            .onEach { loadUrl(it) }
            .launchIn(lifecycleScope)

        viewModel.resolveInitialUrl(params.url)

        viewModel.currentPurchaseViewState.flowWithLifecycle(lifecycle, Lifecycle.State.STARTED).distinctUntilChanged().onEach {
            renderPurchaseState(it.purchaseState)
        }.launchIn(lifecycleScope)

        // Seed the launch origin so the subscribe-CTA click keeps it across process death
        viewModel.setLaunchOrigin(params.origin)
        if (savedInstanceState == null && isOfferPageUrl(params.url, params.origin)) {
            viewModel.paywallShown()
        }
    }

    /**
     * True when [url] is a subscription offer page, used to gate the offer-screen impression: the standard
     * purchase offer ([Subscriptions.isSubscriptionUrl]), or the Plus→Pro upgrade offer (`/plans`) when
     * opened from a funnel. The upgrade case requires a non-null [origin].
     */
    private fun isOfferPageUrl(url: String, origin: String?): Boolean = runCatching {
        val uri = url.toUri()
        val upgradeUri = subscriptionsUrlProvider.upgradeToProUrl.toUri()
        subscriptions.isSubscriptionUrl(uri) ||
            (origin != null && uri.host == upgradeUri.host && uri.path == upgradeUri.path)
    }.getOrDefault(false)

    private fun recoverFromRenderProcessCrash(): Boolean {
        if (!subscriptionsFeature.handleSubscriptionsWebViewRenderProcessCrash().isEnabled()) return false

        val isRepeatedCrash = intent.getBooleanExtra(ACTIVITY_LAUNCHED_AFTER_WEBVIEW_RENDER_PROCESS_CRASH, false)
        pixelSender.reportSubscriptionsWebViewRenderProcessCrash(isRepeatedCrash)
        if (isCancellationFlow) {
            recoverCancellationFlowFromRenderProcessCrash(isRepeatedCrash)
            return true
        }
        if (!isRepeatedCrash) {
            startActivity(intent.putExtra(ACTIVITY_LAUNCHED_AFTER_WEBVIEW_RENDER_PROCESS_CRASH, true))
        }
        finish()
        return true
    }

    private fun recoverCancellationFlowFromRenderProcessCrash(isRepeatedCrash: Boolean) {
        if (isRepeatedCrash) {
            finishRequestingStoreCancellation()
            return
        }
        startActivity(
            Intent(intent)
                .putExtra(ACTIVITY_LAUNCHED_AFTER_WEBVIEW_RENDER_PROCESS_CRASH, true)
                .addFlags(Intent.FLAG_ACTIVITY_FORWARD_RESULT),
        )
        finish()
    }

    override fun continueDownload(pendingFileDownload: PendingFileDownload) {
        fileDownloader.enqueueDownload(pendingFileDownload)
    }

    override fun cancelDownload() {
        // NOOP
    }

    private fun convertIntoSubscriptionWebViewActivityParams(intent: Intent): SubscriptionsWebViewActivityWithParams {
        intent.getActivityParams(SubscriptionPurchase::class.java)?.let { subscriptionPurchaseActivityParams ->
            return SubscriptionsWebViewActivityWithParams(
                url = subscriptionsUrlProvider.buyUrl,
                origin = subscriptionPurchaseActivityParams.origin,
            ).let { webViewActivityWithParams ->
                if (subscriptionPurchaseActivityParams.featurePage.isNullOrBlank().not()) {
                    val urlWithParams = runCatching {
                        subscriptionsUrlProvider.buyUrl.toUri()
                            .buildUpon()
                            .appendQueryParameter(FEATURE_PAGE_QUERY_PARAM_KEY, subscriptionPurchaseActivityParams.featurePage)
                            .build()
                            .toString()
                    }.getOrDefault(subscriptionsUrlProvider.buyUrl)
                    webViewActivityWithParams.copy(
                        url = urlWithParams,
                    )
                } else {
                    webViewActivityWithParams
                }
            }.appendFunnelOriginToUrl()
        }

        intent.getActivityParams(SubscriptionCancellationFlowScreen::class.java)?.let {
            isCancellationFlow = true
            return SubscriptionsWebViewActivityWithParams(
                url = subscriptionsUrlProvider.cancelUrl,
                toolbarConfig = CustomTitle(getString(string.subscriptionSettingCancelSubscription)),
                origin = CANCELLATION_FLOW_ORIGIN,
            )
        }

        intent.getActivityParams(SubscriptionUpgrade::class.java)?.let { params ->
            return SubscriptionsWebViewActivityWithParams(
                url = subscriptionsUrlProvider.upgradeToProUrl,
                origin = params.origin,
            ).appendFunnelOriginToUrl()
        }

        return (
            intent.getActivityParams(SubscriptionsWebViewActivityWithParams::class.java)
                ?: SubscriptionsWebViewActivityWithParams(subscriptionsUrlProvider.buyUrl)
            ).appendFunnelOriginToUrl()
    }

    private fun SubscriptionsWebViewActivityWithParams.appendFunnelOriginToUrl(): SubscriptionsWebViewActivityWithParams =
        copy(url = url.appendFunnelOriginParam(origin))

    private fun launchDownloadMessagesJob() {
        downloadMessagesJob += lifecycleScope.launch {
            downloadCallback.commands().cancellable().collect {
                processFileDownloadedCommand(it)
            }
        }
    }

    private fun processFileDownloadedCommand(command: DownloadCommand) {
        when (command) {
            is DownloadCommand.ShowDownloadStartedMessage -> downloadStarted(command)
            is DownloadCommand.ShowDownloadFailedMessage -> downloadFailed(command)
            is DownloadCommand.ShowDownloadSuccessMessage -> downloadSucceeded(command)
        }
    }

    @SuppressLint("WrongConstant")
    private fun downloadStarted(command: DownloadCommand.ShowDownloadStartedMessage) {
        binding.root.makeSnackbarWithNoBottomInset(getString(command.messageId, command.fileName), DOWNLOAD_SNACKBAR_LENGTH)?.show()
    }

    private fun downloadFailed(command: DownloadCommand.ShowDownloadFailedMessage) {
        val downloadFailedSnackbar = binding.root.makeSnackbarWithNoBottomInset(getString(command.messageId), Snackbar.LENGTH_LONG)
        binding.root.postDelayed({ downloadFailedSnackbar?.show() }, DOWNLOAD_SNACKBAR_DELAY)
    }

    private fun downloadSucceeded(command: DownloadCommand.ShowDownloadSuccessMessage) {
        val downloadSucceededSnackbar = binding.root.makeSnackbarWithNoBottomInset(
            getString(command.messageId, command.fileName),
            Snackbar.LENGTH_LONG,
        )
            .apply {
                this.setAction(string.downloadsDownloadFinishedActionName) {
                    val result = downloadsFileActions.openFile(context, File(command.filePath))
                    if (!result) {
                        view.makeSnackbarWithNoBottomInset(getString(string.downloadsCannotOpenFileErrorMessage), Snackbar.LENGTH_LONG).show()
                    }
                }
            }
        binding.root.postDelayed({ downloadSucceededSnackbar.show() }, DOWNLOAD_SNACKBAR_DELAY)
    }

    private fun requestFileDownload(
        url: String,
        contentDisposition: String?,
        mimeType: String,
        requestUserConfirmation: Boolean,
    ) {
        pendingFileDownload = PendingFileDownload(
            url = url,
            contentDisposition = contentDisposition,
            mimeType = mimeType,
            subfolder = Environment.DIRECTORY_DOWNLOADS,
            // The subscription web flow runs in the default profile, so its downloads use the Regular cookie jar.
            browserMode = BrowserMode.REGULAR,
            userAgent = binding.webview.settings.userAgentString,
        )

        if (hasWriteStoragePermission()) {
            downloadFile(requestUserConfirmation && !URLUtil.isDataUrl(url))
        } else {
            requestWriteStoragePermission()
        }
    }

    @AnyThread
    private fun downloadFile(requestUserConfirmation: Boolean) {
        val pendingDownload = pendingFileDownload ?: return

        pendingFileDownload = null

        if (requestUserConfirmation) {
            requestDownloadConfirmation(pendingDownload)
        }
    }

    private fun requestDownloadConfirmation(pendingDownload: PendingFileDownload) {
        val downloadConfirmationFragment = downloadConfirmation.instance(pendingDownload)
        showDialogHidingPrevious(downloadConfirmationFragment, DOWNLOAD_CONFIRMATION_TAG)
    }

    private fun showDialogHidingPrevious(
        dialog: DialogFragment,
        tag: String,
    ) {
        // want to ensure lifecycle is at least resumed before attempting to show dialog
        lifecycleScope.launchWhenResumed {
            hideDialogWithTag(tag)
            dialog.show(supportFragmentManager, tag)
        }
    }

    private fun hideDialogWithTag(tag: String) {
        supportFragmentManager.findFragmentByTag(tag)?.let {
            supportFragmentManager.beginTransaction().remove(it).commitNow()
        }
    }

    private fun minSdk30(): Boolean {
        return appBuildConfig.sdkInt >= Build.VERSION_CODES.R
    }

    @Suppress("NewApi") // we use appBuildConfig
    private fun hasWriteStoragePermission(): Boolean {
        return minSdk30() ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestWriteStoragePermission() {
        requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), PERMISSION_REQUEST_WRITE_EXTERNAL_STORAGE)
    }

    private fun configureEdgeToEdgeInsets() {
        edgeToEdgeHandler.applyHorizontalSystemBarInsets(binding.root)
        edgeToEdgeHandler.applyStatusBarInsets(binding.includeToolbar.appBarLayout)
        edgeToEdgeHandler.applyNavigationBarInsets(binding.webViewContainer, drawBehindGestureNav = true)
    }

    private fun setupInternalToolbar(toolbar: Toolbar) {
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        toolbar.setNavigationIcon(
            when (params.toolbarConfig) {
                is CustomTitle -> R.drawable.ic_arrow_left_24
                DaxSubscription -> R.drawable.ic_close_24
            },
        )

        updateToolbarTitle(params.toolbarConfig)
    }

    private fun updateToolbarTitle(config: ToolbarConfig) {
        when (config) {
            is CustomTitle -> {
                supportActionBar?.setDisplayShowTitleEnabled(true)
                binding.includeToolbar.logoToolbar.hide()
                binding.includeToolbar.titleToolbar.hide()
                title = config.title
            }
            DaxSubscription -> {
                supportActionBar?.setDisplayShowTitleEnabled(false)
                binding.includeToolbar.logoToolbar.show()
                binding.includeToolbar.titleToolbar.show()
                title = null
                binding.includeToolbar.titleToolbar.text = getString(string.ddg_subscription)
                toolbar.setNavigationOnClickListener { onBackPressed() }
            }
        }
    }

    private fun processCommand(command: Command) {
        when (command) {
            is BackToSettings, BackToSettingsActivateSuccess -> if (isCancellationFlow) finish() else finishToSettings()
            is SendJsEvent -> sendJsEvent(command.event)
            is SendResponseToJs -> sendResponseToJs(command.data)
            is SubscriptionSelected -> selectSubscription(command.id, command.offerId, command.experiments)
            is SubscriptionChangeSelected -> changeSubscriptionPlan(command.planId, command.offerId, command.replacementMode, command.change)
            is RestoreSubscription -> restoreSubscription()
            is GoToITR -> goToITR()
            is GoToPIR -> goToPIR()
            is GoToPIRDashboard -> goToPIRDashboard()
            is GoToNetP -> goToNetP(command.activityParams)
            is GoToDuckAI -> goToDuckAI()
            is ComputeUserSettings -> computeUserSettings(command.id)
            is RequestNotificationsPermission -> launchNotificationsPermission(command.id)
            is ShowNotificationsDeniedDialog -> showNotificationsDeniedDialog(command.id, command.days)
            is OpenNotificationSettings -> openNotificationSettings()
            Reload -> binding.webview.reload()
            is ShowFeatureInfo -> showFeatureInfo(command.feature)
            RequestStoreCancellation -> if (isCancellationFlow) finishRequestingStoreCancellation()
        }
    }

    private fun loadUrl(url: String) {
        logcat {
            "SubscriptionsWebViewActivity: Loading subscriptions webview with URL: $url"
        }
        binding.webview.loadUrl(url)
    }

    private fun finishRequestingStoreCancellation() {
        if (isFinishing) return
        setResult(RESULT_STORE_CANCELLATION_REQUESTED)
        finish()
    }

    private fun onCancellationFlowLoadError(reason: CancellationFlowLoadFailureReason, errorCode: Int) {
        if (cancellationFlowLoadFailed || isFinishing) return
        cancellationFlowLoadFailed = true
        pixelSender.reportCancellationFlowLoadFailure(reason, errorCode)
        TextAlertDialogBuilder(this)
            .setTitle(string.subscriptionCancellationFlowErrorTitle)
            .setMessage(string.subscriptionCancellationFlowErrorMessage)
            .setPositiveButton(string.ok)
            .addEventListener(
                object : TextAlertDialogBuilder.EventListener() {
                    override fun onDialogDismissed() {
                        finishRequestingStoreCancellation()
                    }
                },
            )
            .show()
    }

    private fun showFeatureInfo(feature: SubscriptionOnboardingFeature) {
        if (isShowingFeatureInfo) return
        val intent = globalActivityStarter.startIntent(this, SubscriptionOnboardingFeatureInfoScreen(feature)) ?: return
        isShowingFeatureInfo = true
        featureInfoLauncher.launch(intent)
    }

    private fun goToPIRDashboard() {
        globalActivityStarter.start(this, PirDashboardWebViewScreen)
    }

    private fun sendJsEvent(event: SubscriptionEventData) {
        subscriptionJsMessaging.sendSubscriptionEvent(event)
    }

    private fun goToITR() {
        globalActivityStarter.start(
            this,
            SubscriptionsWebViewActivityWithParams(
                url = ITR_URL,
            ),
        )
    }

    private fun goToPIR() {
        globalActivityStarter.start(this, PirDesktopScreen)
    }

    private fun goToNetP(params: ActivityParams) {
        globalActivityStarter.start(this, params)
    }

    private fun goToDuckAI() {
        duckChat.openDuckChat(DuckChatEntryPoint.PAID_SETTINGS)
    }

    private fun computeUserSettings(id: String) {
        val isAtLeastApi33 = Build.VERSION.SDK_INT >= 33
        viewModel.onUserSettingsComputed(
            id = id,
            notificationsEnabled = NotificationManagerCompat.from(this).areNotificationsEnabled(),
            isAtLeastApi33 = isAtLeastApi33,
            runtimePermissionGranted = isAtLeastApi33 &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PERMISSION_GRANTED,
            shouldShowRationale = isAtLeastApi33 &&
                ActivityCompat.shouldShowRequestPermissionRationale(this, Manifest.permission.POST_NOTIFICATIONS),
        )
    }

    private fun launchNotificationsPermission(id: String) {
        pendingNotificationsPermissionRequestId = id
        if (Build.VERSION.SDK_INT >= 33) {
            notificationsPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            val granted = NotificationManagerCompat.from(this).areNotificationsEnabled()
            viewModel.onNotificationsPermissionResult(id, granted)
            pendingNotificationsPermissionRequestId = null
        }
    }

    private fun showNotificationsDeniedDialog(id: String, days: Int) {
        TextAlertDialogBuilder(this)
            .setTitle(string.subscriptionNotificationsDeniedDialogTitle)
            .setMessage(resources.getQuantityString(plurals.subscriptionNotificationsDeniedDialogMessage, days, days))
            .setPositiveButton(string.subscriptionNotificationsDeniedDialogOpenSettings)
            .setNegativeButton(string.subscriptionNotificationsDeniedDialogNotNow)
            .setCancellable(true)
            .addEventListener(
                object : TextAlertDialogBuilder.EventListener() {
                    override fun onPositiveButtonClicked() {
                        viewModel.onNotificationsDeniedDialogOpenSettings(id)
                    }

                    override fun onNegativeButtonClicked() {
                        viewModel.onNotificationsDeniedDialogNotNow(id)
                    }

                    override fun onDialogCancelled() {
                        viewModel.onNotificationsDeniedDialogNotNow(id)
                    }
                },
            )
            .show()
    }

    private fun openNotificationSettings() {
        val settingsIntent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        startActivity(settingsIntent)
    }

    private fun renderPurchaseState(purchaseState: PurchaseStateView) {
        when (purchaseState) {
            is PurchaseStateView.InProgress, PurchaseStateView.Inactive -> {
                // NO OP
            }
            is PurchaseStateView.Waiting -> {
                onPurchaseSuccess(subscriptionEventData = null, launchOnboarding = false)
            }
            is PurchaseStateView.Success -> {
                onPurchaseSuccess(purchaseState.subscriptionEventData, purchaseState.launchOnboarding)
            }
            is PurchaseStateView.Recovered -> {
                onPurchaseRecovered()
            }
            is PurchaseStateView.Failure -> {
                onPurchaseFailure()
            }
        }
    }

    private fun onPurchaseRecovered() {
        TextAlertDialogBuilder(this)
            .setTitle(getString(string.purchaseCompletedTitle))
            .setMessage(getString(string.purchaseRecoveredText))
            .setPositiveButton(string.ok)
            .addEventListener(
                object : TextAlertDialogBuilder.EventListener() {
                    override fun onPositiveButtonClicked() {
                        finishToSettings()
                    }
                },
            )
            .show()
    }

    private fun onPurchaseSuccess(
        subscriptionEventData: SubscriptionEventData?,
        launchOnboarding: Boolean,
    ) {
        TextAlertDialogBuilder(this)
            .setTitle(getString(string.purchaseCompletedTitle))
            .setMessage(getString(string.purchaseCompletedText))
            .setPositiveButton(string.ok)
            .addEventListener(
                object : TextAlertDialogBuilder.EventListener() {
                    override fun onPositiveButtonClicked() {
                        when {
                            launchOnboarding -> {
                                globalActivityStarter.start(this@SubscriptionsWebViewActivity, SubscriptionOnboardingScreenWithEmptyParams)
                                finish()
                            }
                            subscriptionEventData != null -> {
                                subscriptionJsMessaging.sendSubscriptionEvent(subscriptionEventData)
                            }
                            else -> {
                                finishToSettings()
                            }
                        }
                    }
                },
            )
            .show()
    }

    private fun onPurchaseFailure() {
        TextAlertDialogBuilder(this)
            .setTitle(getString(string.purchaseErrorTitle))
            .setMessage(getString(string.purchaseError))
            .setPositiveButton(string.backToSettings)
            .addEventListener(
                object : TextAlertDialogBuilder.EventListener() {
                    override fun onPositiveButtonClicked() {
                        finish()
                    }
                },
            )
            .show()
    }

    private fun selectSubscription(
        id: String,
        offerId: String?,
        experiments: PurchaseExperiments,
    ) {
        viewModel.purchaseSubscription(this, id, offerId, experiments, params.origin)
    }

    private fun changeSubscriptionPlan(
        planId: String,
        offerId: String?,
        replacementMode: com.duckduckgo.subscriptions.impl.billing.SubscriptionReplacementMode,
        change: String?,
    ) {
        viewModel.switchSubscriptionPlan(
            activity = this,
            planId = planId,
            offerId = offerId,
            replacementMode = replacementMode,
            origin = params.origin,
            change = change,
        )
    }

    private fun sendResponseToJs(data: JsCallbackData) {
        subscriptionJsMessaging.onResponse(data)
    }

    private fun finishToSettings() {
        if (params.url == subscriptionsUrlProvider.activateUrl) {
            setResult(RESULT_OK)
        } else {
            globalActivityStarter.startIntent(this, SettingsScreenNoParams)?.let { intent ->
                intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                startActivity(intent)
            }
        }
        finish()
    }

    private fun hasCompletedPurchaseFlow(): Boolean =
        when (viewModel.currentPurchaseViewState.value.purchaseState) {
            is PurchaseStateView.Success, PurchaseStateView.Waiting, PurchaseStateView.Recovered -> true
            else -> false
        }

    private val startForResultRestore = registerForActivityResult(StartActivityForResult()) { result: ActivityResult ->
        if (result.resultCode == RESULT_OK) {
            viewModel.onSubscriptionRestored()
        }
    }

    private fun restoreSubscription() {
        startForResultRestore.launch(globalActivityStarter.startIntent(this, RestoreSubscriptionScreenWithParams(isOriginWeb = true))!!)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            android.R.id.home -> {
                if (isCancellationFlow) onBackPressed() else super.onBackPressed()
                return true
            }
        }
        return super.onOptionsItemSelected(item)
    }

    private fun canGoBack(): Boolean {
        if (binding.webview.canGoBack()) {
            binding.webview.url?.let { url ->
                val uri = url.toUri()
                if (!uri.isHierarchical) return true
                return uri.getQueryParameter("preventBackNavigation") != "true"
            }
            return false
        } else {
            return false
        }
    }

    override fun onBackPressed() {
        if (canGoBack()) {
            binding.webview.goBack()
        } else if (hasCompletedPurchaseFlow()) {
            finishToSettings()
        } else {
            super.onBackPressed()
        }
    }

    override fun onResume() {
        launchDownloadMessagesJob()
        super.onResume()
        viewModel.onResume { NotificationManagerCompat.from(this).areNotificationsEnabled() }
    }

    override fun onDestroy() {
        downloadMessagesJob.cancel()
        destroyWebView()
        super.onDestroy()
    }

    private fun destroyWebView() {
        binding.webview.stopLoading()
        binding.webview.removeJavascriptInterface(subscriptionJsMessaging.context)
        binding.webview.removeJavascriptInterface(itrJsMessaging.context)
        binding.webViewContainer.removeView(binding.webview)
        binding.webview.destroy()
    }

    companion object {
        private const val DOWNLOAD_CONFIRMATION_TAG = "DOWNLOAD_CONFIRMATION_TAG"
        private const val PERMISSION_REQUEST_WRITE_EXTERNAL_STORAGE = 200
        private const val CUSTOM_UA =
            "Mozilla/5.0 (Linux; Android 12) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/124.0.0.0 Mobile DuckDuckGo/5 Safari/537.36"
        const val RESULT_STORE_CANCELLATION_REQUESTED = RESULT_FIRST_USER + 1

        // Attributes plan changes started from the cancellation flow in the plan change wide event
        private const val CANCELLATION_FLOW_ORIGIN = "funnel_appsettings_android_cancellationflow"
        private const val ACTIVITY_LAUNCHED_AFTER_WEBVIEW_RENDER_PROCESS_CRASH = "activity_launched_after_webview_render_process_crash"
    }
}
