/*
 * Copyright (c) 2024 DuckDuckGo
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

package com.duckduckgo.app.browser.newtab

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.MarginLayoutParams
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.findViewTreeViewModelStoreOwner
import androidx.lifecycle.lifecycleScope
import com.duckduckgo.app.browser.HomeBackgroundLogo
import com.duckduckgo.app.browser.databinding.ViewNewTabBinding
import com.duckduckgo.app.browser.favicon.FaviconManager
import com.duckduckgo.app.browser.nativeinput.RealNativeInputAnimator
import com.duckduckgo.app.browser.nativeinput.ViewTreeInputCardPlacement
import com.duckduckgo.app.browser.newtab.NewTabPageViewModel.Command
import com.duckduckgo.app.browser.newtab.NewTabPageViewModel.Command.DismissMessage
import com.duckduckgo.app.browser.newtab.NewTabPageViewModel.Command.LaunchAddWidget
import com.duckduckgo.app.browser.newtab.NewTabPageViewModel.Command.LaunchAppTPOnboarding
import com.duckduckgo.app.browser.newtab.NewTabPageViewModel.Command.LaunchDefaultBrowser
import com.duckduckgo.app.browser.newtab.NewTabPageViewModel.Command.LaunchDefaultCredentialProvider
import com.duckduckgo.app.browser.newtab.NewTabPageViewModel.Command.LaunchPlayStore
import com.duckduckgo.app.browser.newtab.NewTabPageViewModel.Command.LaunchScreen
import com.duckduckgo.app.browser.newtab.NewTabPageViewModel.Command.SharePromoLinkRMF
import com.duckduckgo.app.browser.newtab.NewTabPageViewModel.Command.SubmitUrl
import com.duckduckgo.app.browser.newtab.NewTabPageViewModel.NewTabPageViewModelFactory
import com.duckduckgo.app.browser.newtab.NewTabPageViewModel.NewTabPageViewModelProviderFactory
import com.duckduckgo.app.browser.newtab.NewTabPageViewModel.ViewState
import com.duckduckgo.app.browser.remotemessage.asMessage
import com.duckduckgo.app.global.view.launchDefaultAppActivity
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.tabs.BrowserNav
import com.duckduckgo.app.widget.AddWidgetLauncher
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.browser.feature.toggles.AndroidBrowserConfigFeature
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.store.AppTheme
import com.duckduckgo.common.ui.view.gone
import com.duckduckgo.common.ui.view.show
import com.duckduckgo.common.ui.view.toPx
import com.duckduckgo.common.ui.viewbinding.viewBinding
import com.duckduckgo.common.utils.ConflatedJob
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.common.utils.plugins.PluginPoint
import com.duckduckgo.di.android.support.AndroidSupportInjection
import com.duckduckgo.di.scopes.ViewScope
import com.duckduckgo.duckchat.api.DuckChatInputModeState
import com.duckduckgo.duckchat.api.InputMode
import com.duckduckgo.duckchat.api.nativeinput.NativeInputState
import com.duckduckgo.mobile.android.app.tracking.ui.AppTrackingProtectionScreens.AppTrackerOnboardingActivityWithEmptyParamsParams
import com.duckduckgo.navigation.api.GlobalActivityStarter
import com.duckduckgo.navigation.api.GlobalActivityStarter.DeeplinkActivityParams
import com.duckduckgo.newtabpage.api.interactions.HatchInteractionsPlugin
import com.duckduckgo.nextsteps.api.NextSteps
import com.duckduckgo.remote.messaging.api.RemoteMessage
import com.duckduckgo.remote.messaging.api.SharePromoLinkIntentFactory
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import logcat.LogPriority.WARN
import logcat.asLog
import logcat.logcat
import javax.inject.Inject

@InjectWith(ViewScope::class)
class NewTabPageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0,
    private val showLogo: Boolean = true,
    private val onHasContent: ((Boolean) -> Unit)? = null,
) : CardAnchoredLinearLayout(context, attrs, defStyle) {

    @Inject
    lateinit var globalActivityStarter: GlobalActivityStarter

    @Inject
    lateinit var browserNav: BrowserNav

    @Inject
    lateinit var faviconManager: FaviconManager

    @Inject
    lateinit var pixel: Pixel

    @Inject
    lateinit var appTheme: AppTheme

    @Inject
    lateinit var dispatchers: DispatcherProvider

    @Inject
    lateinit var appBuildConfig: AppBuildConfig

    @Inject
    lateinit var addWidgetLauncher: AddWidgetLauncher

    @Inject
    lateinit var androidBrowserConfig: AndroidBrowserConfigFeature

    @Inject
    lateinit var inputModeState: DuckChatInputModeState

    @Inject
    lateinit var sharePromoLinkIntentFactory: SharePromoLinkIntentFactory

    @Inject
    lateinit var hatchInteractionsPlugins: PluginPoint<HatchInteractionsPlugin>

    @Inject
    lateinit var ntpEngagementTracker: NtpEngagementTracker

    @Inject
    lateinit var nextSteps: NextSteps

    private val binding: ViewNewTabBinding by viewBinding()

    private val homeBackgroundLogo by lazy { HomeBackgroundLogo(binding.ddgLogo) }

    @Inject
    lateinit var viewModelFactory: NewTabPageViewModelFactory

    private val viewModel: NewTabPageViewModel by lazy {
        val owner = findViewTreeViewModelStoreOwner()!!
        val tabNextStepsState = ViewModelProvider(owner)[TabNextStepsState::class.java]
        val providerFactory = NewTabPageViewModelProviderFactory(viewModelFactory, showDaxLogo = showLogo, tabNextStepsState)
        ViewModelProvider(owner = owner, factory = providerFactory)[NewTabPageViewModel::class.java]
    }

    private val conflatedStateJob = ConflatedJob()
    private val conflatedCommandJob = ConflatedJob()
    private val conflatedNativeInputJob = ConflatedJob()
    private val conflatedChatModeJob = ConflatedJob()
    private val conflatedCardPlacementJob = ConflatedJob()

    // Whether the next change to favouritesYieldToDuckAi comes from a card slide, so it fades in step with it.
    private var fadeNextFavouritesYield = false
    private var renderedFavouritesYield: Boolean? = null

    private var lastSelectedMode: InputMode? = null
    private var logoAnimator: ValueAnimator? = null
    private var nextStepsSectionJob: Job? = null

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN && ntpEngagementTracker.shouldReportEngagement()) {
            hatchInteractionsPlugins.getPlugins().forEach { it.onNtpEngaged() }
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onAttachedToWindow() {
        AndroidSupportInjection.inject(this)
        super.onAttachedToWindow()

        findViewTreeLifecycleOwner()?.lifecycle?.addObserver(viewModel)

        configureLogoAnimation()

        conflatedStateJob += viewModel.viewState
            .onEach { render(it) }
            .launchIn(findViewTreeLifecycleOwner()?.lifecycleScope!!)

        conflatedCommandJob += viewModel.commands()
            .onEach { processCommands(it) }
            .launchIn(findViewTreeLifecycleOwner()?.lifecycleScope!!)

        // Search-only drops the UTI chrome margin so the logo isn't left too low.
        conflatedNativeInputJob += inputModeState.inputModeCapability
            .map { capability -> capability != NativeInputState.InputMode.SEARCH_ONLY }
            .onEach { updateLogoMargin(it) }
            .launchIn(findViewTreeLifecycleOwner()?.lifecycleScope!!)

        conflatedChatModeJob += inputModeState.displayedMode
            .onEach { mode -> updateLogoForMode(mode) }
            .launchIn(findViewTreeLifecycleOwner()?.lifecycleScope!!)

        ViewTreeInputCardPlacement.find(this)?.let { placement ->
            conflatedCardPlacementJob += placement
                .onEach { change ->
                    fadeNextFavouritesYield = change.animate
                    viewModel.onFavouritesYieldToDuckAi(!change.placement.showsFavorites)
                    anchorToCard(change.placement.anchorsNewTabPageToCard, animate = change.animate)
                }
                .launchIn(findViewTreeLifecycleOwner()?.lifecycleScope!!)
        }

        disableViewStateSaving()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()

        findViewTreeLifecycleOwner()?.lifecycle?.removeObserver(viewModel)
        conflatedStateJob.cancel()
        conflatedCommandJob.cancel()
        conflatedNativeInputJob.cancel()
        conflatedChatModeJob.cancel()
        conflatedCardPlacementJob.cancel()
        renderedFavouritesYield = null
        nextStepsSectionJob?.cancel()
        nextStepsSectionJob = null
        logoAnimator?.cancel()
        logoAnimator = null
        lastSelectedMode = null
    }

    private fun configureLogoAnimation() {
        with(binding.ddgLogo) {
            setMinAndMaxFrame(0, LOGO_MAX_FRAME)
            setAnimation(
                if (appTheme.isLightModeEnabled()) {
                    com.duckduckgo.duckchat.impl.R.raw.duckduckgo_ai_transition_light
                } else {
                    com.duckduckgo.duckchat.impl.R.raw.duckduckgo_ai_transition_dark
                },
            )
        }
    }

    private fun updateLogoForMode(mode: InputMode) {
        val previous = lastSelectedMode
        if (previous == mode) return

        val targetProgress = if (mode == InputMode.DUCK_AI) 1f else 0f

        if (previous == null) {
            binding.ddgLogo.progress = targetProgress
        } else {
            logoAnimator?.cancel()
            logoAnimator = ValueAnimator.ofFloat(binding.ddgLogo.progress, targetProgress).apply {
                duration = LOGO_ANIMATION_DURATION_MS
                addUpdateListener { binding.ddgLogo.progress = it.animatedValue as Float }
                start()
            }
        }
        lastSelectedMode = mode
    }

    private companion object {
        private const val LOGO_ANIMATION_DURATION_MS = 350L
        private const val LOGO_MAX_FRAME = 15
    }

    /**
     * With the card at the bottom the sections next to the input stack upward from it, mirroring their top-down order:
     * Indonesia message, AppTP, the message, next steps. The logo floats above them unless a message shares its cell.
     */
    override fun sectionsBottomUp(): List<View> = listOfNotNull(
        binding.indonesiaNewTabSectionView,
        binding.appTrackingProtectionStateView,
        logoCell().takeIf { binding.messageCta.isVisible },
        binding.nextStepsContainer,
    )

    override fun floatingLogo(): FloatingLogo? =
        if (binding.messageCta.isVisible) null else FloatingLogo(cell = logoCell(), logo = binding.ddgLogo)

    // The favourites cell is only on screen while it fades out, so it stays put rather than claiming space in the stack.
    override fun pinnedToTop(): List<View> = listOf(binding.fireTabEmptyState.root, binding.focusedFavourites.parent as View)

    private fun logoCell(): View = binding.ddgLogo.parent as View

    private fun disableViewStateSaving() {
        findViewTreeLifecycleOwner()?.lifecycleScope?.launch {
            val disableViewStateSaving = withContext(dispatchers.io()) {
                androidBrowserConfig.reduceBrowserTabBundleSize().isEnabled()
            }
            if (disableViewStateSaving) {
                binding.messageCta.disableStateSaving()
            }
        }
    }

    private fun showNextStepsSection() {
        if (binding.nextStepsContainer.childCount == 0) {
            inflateNextStepsSection()
        } else {
            binding.nextStepsContainer.show()
        }
    }

    private fun hideNextStepsSection() {
        nextStepsSectionJob?.cancel()
        nextStepsSectionJob = null
        binding.nextStepsContainer.removeAllViews()
        binding.nextStepsContainer.gone()
    }

    private fun inflateNextStepsSection() {
        if (nextStepsSectionJob?.isActive == true) return
        nextStepsSectionJob = findViewTreeLifecycleOwner()?.lifecycleScope?.launch {
            val section = nextSteps.provideSectionView(context) ?: return@launch
            binding.nextStepsContainer.addView(section)
            binding.nextStepsContainer.show()
        }
    }

    private fun updateLogoMargin(nativeInputEnabled: Boolean) {
        val baseMargin = resources.getDimensionPixelSize(com.duckduckgo.mobile.android.R.dimen.homeTabDdgLogoTopMargin)
        val extraMargin = if (nativeInputEnabled) 48.toPx() else 0
        (binding.ddgLogo.layoutParams as? MarginLayoutParams)?.let {
            it.topMargin = baseMargin + extraMargin
            binding.ddgLogo.requestLayout()
        }
    }

    private fun render(viewState: ViewState) {
        logcat { "New Tab: render $viewState" }

        onHasContent?.invoke(viewState.hasContent)

        if (viewState.showFireTabEmptyState) {
            binding.fireTabEmptyState.root.show()
            binding.indonesiaNewTabSectionView.gone()
            binding.appTrackingProtectionStateView.gone()
            binding.ddgLogo.gone()
            binding.messageCta.gone()
            hideNextStepsSection()
            binding.focusedFavourites.gone()
            return
        }
        binding.fireTabEmptyState.root.gone()
        binding.indonesiaNewTabSectionView.show()
        binding.appTrackingProtectionStateView.show()

        val yieldChanged = renderedFavouritesYield != null && renderedFavouritesYield != viewState.favouritesYieldToDuckAi
        val fadeForCard = yieldChanged && fadeNextFavouritesYield
        renderedFavouritesYield = viewState.favouritesYieldToDuckAi

        if (viewState.shouldShowLogo) {
            if (fadeForCard) {
                val wasHidden = !binding.ddgLogo.isVisible
                homeBackgroundLogo.showLogo()
                if (wasHidden) binding.ddgLogo.alpha = 0f
                binding.ddgLogo.fadeIn()
            } else if (ViewFade.target(binding.ddgLogo) != 1f) {
                homeBackgroundLogo.showLogo()
            }
        } else if (fadeForCard && binding.ddgLogo.isVisible) {
            binding.ddgLogo.fadeOut { if (!viewModel.viewState.value.shouldShowLogo) homeBackgroundLogo.hideLogo() }
        } else if (ViewFade.target(binding.ddgLogo) != 0f) {
            homeBackgroundLogo.hideLogo()
        }
        if (viewState.showNextSteps) {
            binding.messageCta.gone()
            showNextStepsSection()
        } else if (viewState.message != null && viewState.onboardingComplete) {
            hideNextStepsSection()
            showRemoteMessage(viewState.message, viewState.messageImageFilePath, viewState.newMessage)
        } else {
            hideNextStepsSection()
            binding.messageCta.gone()
            if (viewState.lowPriorityMessage != null) {
                showLowPriorityMessage(viewState.lowPriorityMessage)
            }
        }

        when {
            fadeForCard && viewState.showFavourites -> binding.focusedFavourites.fadeIn()
            fadeForCard && binding.focusedFavourites.isVisible -> binding.focusedFavourites.fadeOut {
                if (!viewModel.viewState.value.showFavourites) binding.focusedFavourites.gone()
            }
            viewState.showFavourites -> binding.focusedFavourites.settle(visible = true)
            else -> binding.focusedFavourites.settle(visible = false)
        }
    }

    // Matched to the card slide, so the favourites and the Duck.ai logo trade places as the card moves.
    private fun View.fadeIn() {
        if (!isVisible) ViewFade.snap(this, 0f)
        show()
        ViewFade.fadeTo(this, alpha = 1f, durationMs = RealNativeInputAnimator.ANIMATION_DURATION_MS, interpolator = ViewFade.EASED)
    }

    private fun View.fadeOut(onHidden: () -> Unit) {
        ViewFade.fadeTo(this, alpha = 0f, durationMs = RealNativeInputAnimator.ANIMATION_DURATION_MS, interpolator = ViewFade.EASED) {
            onHidden()
            alpha = 1f
        }
    }

    private fun View.settle(visible: Boolean) {
        // A re-render mid-fade (new favourites, a message) lets a fade already heading there finish.
        if (ViewFade.target(this) == if (visible) 1f else 0f) return
        ViewFade.snap(this, 1f)
        if (visible) show() else gone()
    }

    private fun processCommands(command: Command) {
        when (command) {
            is DismissMessage -> {}
            is LaunchAppTPOnboarding -> launchAppTPOnboardingScreen()
            is LaunchDefaultBrowser -> launchDefaultBrowser()
            is LaunchPlayStore -> viewModel.openPlayStore(command.appPackage)
            is LaunchScreen -> launchScreen(command.screen, command.payload)
            is SharePromoLinkRMF -> launchSharePromoRMFPageChooser(command.url, command.shareTitle)
            is SubmitUrl -> submitUrl(command.url)
            is LaunchDefaultCredentialProvider -> launchDefaultCredentialProvider()
            is LaunchAddWidget -> addWidgetLauncher.launchAddWidget(context, command.widgetType)
        }
    }

    private fun launchDefaultBrowser() {
        context.launchDefaultAppActivity()
    }

    @SuppressLint("DenyListedApi")
    private fun launchDefaultCredentialProvider() {
        runCatching {
            val intent = if (appBuildConfig.sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                Intent(Settings.ACTION_CREDENTIAL_PROVIDER).apply {
                    data = android.net.Uri.parse("package:${context.packageName}")
                }
            } else {
                Intent(Settings.ACTION_SETTINGS)
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent, null)
        }.onFailure {
            logcat { "RMF: Error launching credential provider / system settings." }
        }
    }

    private fun launchAppTPOnboardingScreen() {
        globalActivityStarter.start(context, AppTrackerOnboardingActivityWithEmptyParamsParams)
    }

    private fun launchSharePromoRMFPageChooser(
        url: String,
        shareTitle: String,
    ) {
        val share = Intent().apply {
            action = Intent.ACTION_SEND
            putExtra(Intent.EXTRA_TEXT, url)
            putExtra(Intent.EXTRA_TITLE, shareTitle)
            type = "text/plain"
        }

        val pi = sharePromoLinkIntentFactory.pendingIntent(context)
        try {
            context.startActivity(Intent.createChooser(share, null, pi.intentSender))
        } catch (e: ActivityNotFoundException) {
            logcat(WARN) { "Activity not found: ${e.asLog()}" }
        }
    }

    private fun launchScreen(
        screen: String,
        payload: String,
    ) {
        context?.let {
            globalActivityStarter.start(it, DeeplinkActivityParams(screenName = screen, jsonArguments = payload), null)
        }
    }

    private fun submitUrl(url: String) {
        context.startActivity(browserNav.openInCurrentTab(context, url))
    }

    private fun showRemoteMessage(
        message: RemoteMessage,
        messageImageFilePath: String?,
        newMessage: Boolean,
    ) {
        val parentVisible = (this.parent as? View)?.isVisible ?: false
        val msg = message.asMessage(
            isLightModeEnabled = appTheme.isLightModeEnabled(),
            localImageFilePath = messageImageFilePath,
        )
        val shouldRender = parentVisible && (newMessage || binding.messageCta.isGone)

        if (msg != null && shouldRender) {
            binding.messageCta.onCloseButtonClicked {
                viewModel.onMessageCloseButtonClicked()
            }
            binding.messageCta.onPrimaryActionClicked {
                viewModel.onMessagePrimaryButtonClicked()
            }
            binding.messageCta.onSecondaryActionClicked {
                viewModel.onMessageSecondaryButtonClicked()
            }
            binding.messageCta.onPromoActionClicked {
                viewModel.onMessageActionButtonClicked()
            }
            binding.messageCta.onRemoteImageLoadFailed {
                viewModel.onRemoteImageLoadFailed()
            }
            binding.messageCta.onRemoteImageLoadSuccess {
                viewModel.onRemoteImageLoadSuccess()
            }
            binding.messageCta.setMessage(msg)

            binding.messageCta.show()
            viewModel.onMessageShown()
        }
    }

    private fun showLowPriorityMessage(message: LowPriorityMessage) {
        val parentVisible = (this.parent as? View)?.isVisible ?: false
        val shouldRender = parentVisible && binding.messageCta.isGone

        if (shouldRender) {
            binding.messageCta.setMessage(message.message)
            binding.messageCta.onCloseButtonClicked {
                findViewTreeLifecycleOwner()?.lifecycleScope?.launch {
                    message.onCloseButtonClicked()
                    removeLowPriorityMessage()
                }
            }
            binding.messageCta.onPrimaryActionClicked {
                findViewTreeLifecycleOwner()?.lifecycleScope?.launch {
                    message.onPrimaryButtonClicked()
                    viewModel.onLowPriorityMessagePrimaryButtonClicked()
                    removeLowPriorityMessage()
                }
            }
            binding.messageCta.onSecondaryActionClicked {
                findViewTreeLifecycleOwner()?.lifecycleScope?.launch {
                    message.onSecondaryButtonClicked()
                    removeLowPriorityMessage()
                }
            }
            binding.messageCta.show()
            message.onMessageShown()
        }
    }

    private fun removeLowPriorityMessage() {
        binding.messageCta.gone()
    }
}
