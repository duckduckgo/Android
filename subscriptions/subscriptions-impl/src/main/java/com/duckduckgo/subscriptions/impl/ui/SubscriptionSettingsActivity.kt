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

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.duckduckgo.browser.api.ui.BrowserScreens.WebViewActivityWithParams
import com.duckduckgo.codegen.annotations.ContributeToActivityStarter
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.DuckDuckGoActivity
import com.duckduckgo.common.ui.view.button.ButtonType.DESTRUCTIVE
import com.duckduckgo.common.ui.view.button.ButtonType.GHOST_ALT
import com.duckduckgo.common.ui.view.dialog.TextAlertDialogBuilder
import com.duckduckgo.common.ui.view.getColorFromAttr
import com.duckduckgo.common.ui.view.gone
import com.duckduckgo.common.ui.view.listitem.TwoLineListItem
import com.duckduckgo.common.ui.view.show
import com.duckduckgo.common.ui.view.text.DaxTextView
import com.duckduckgo.common.ui.viewbinding.viewBinding
import com.duckduckgo.common.utils.edgetoedge.EdgeToEdgeHandler
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.navigation.api.GlobalActivityStarter
import com.duckduckgo.subscriptions.api.ActiveOfferType
import com.duckduckgo.subscriptions.api.SubscriptionFeedbackScreens.SubscriptionFeedbackScreenWithParams
import com.duckduckgo.subscriptions.api.SubscriptionScreens.SubscriptionOnboardingScreenWithEmptyParams
import com.duckduckgo.subscriptions.api.SubscriptionScreens.SubscriptionsSettingsScreenWithEmptyParams
import com.duckduckgo.subscriptions.api.SubscriptionStatus.AUTO_RENEWABLE
import com.duckduckgo.subscriptions.api.SubscriptionStatus.EXPIRED
import com.duckduckgo.subscriptions.api.SubscriptionStatus.INACTIVE
import com.duckduckgo.subscriptions.api.SubscriptionUnifiedFeedback.SubscriptionFeedbackSource.SUBSCRIPTION_SETTINGS
import com.duckduckgo.subscriptions.impl.R.*
import com.duckduckgo.subscriptions.impl.SubscriptionTier
import com.duckduckgo.subscriptions.impl.SubscriptionTier.PLUS
import com.duckduckgo.subscriptions.impl.SubscriptionTier.PRO
import com.duckduckgo.subscriptions.impl.SubscriptionTier.UNKNOWN
import com.duckduckgo.subscriptions.impl.SubscriptionsConstants.ADVANCED_SUBSCRIPTION
import com.duckduckgo.subscriptions.impl.SubscriptionsConstants.BASIC_SUBSCRIPTION
import com.duckduckgo.subscriptions.impl.SubscriptionsConstants.FAQS_URL
import com.duckduckgo.subscriptions.impl.databinding.ActivitySubscriptionSettingsBinding
import com.duckduckgo.subscriptions.impl.internal.SubscriptionsUrlProvider
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixelSender
import com.duckduckgo.subscriptions.impl.ui.ChangePlanActivity.Companion.ChangePlanScreenWithEmptyParams
import com.duckduckgo.subscriptions.impl.ui.SubscriptionSettingsViewModel.Command
import com.duckduckgo.subscriptions.impl.ui.SubscriptionSettingsViewModel.Command.DismissWithdrawalDialog
import com.duckduckgo.subscriptions.impl.ui.SubscriptionSettingsViewModel.Command.FinishSignOut
import com.duckduckgo.subscriptions.impl.ui.SubscriptionSettingsViewModel.Command.GoToActivationScreen
import com.duckduckgo.subscriptions.impl.ui.SubscriptionSettingsViewModel.Command.GoToEditEmailScreen
import com.duckduckgo.subscriptions.impl.ui.SubscriptionSettingsViewModel.Command.GoToPlayStoreSubscription
import com.duckduckgo.subscriptions.impl.ui.SubscriptionSettingsViewModel.Command.GoToPortal
import com.duckduckgo.subscriptions.impl.ui.SubscriptionSettingsViewModel.Command.GoToWithdrawalHelp
import com.duckduckgo.subscriptions.impl.ui.SubscriptionSettingsViewModel.Command.LaunchCancellationFlow
import com.duckduckgo.subscriptions.impl.ui.SubscriptionSettingsViewModel.Command.LaunchOnboarding
import com.duckduckgo.subscriptions.impl.ui.SubscriptionSettingsViewModel.Command.ShowWithdrawalDialog
import com.duckduckgo.subscriptions.impl.ui.SubscriptionSettingsViewModel.Command.ShowWithdrawalDialogError
import com.duckduckgo.subscriptions.impl.ui.SubscriptionSettingsViewModel.CompletedWithdrawalState
import com.duckduckgo.subscriptions.impl.ui.SubscriptionSettingsViewModel.OnboardingEntryPoint
import com.duckduckgo.subscriptions.impl.ui.SubscriptionSettingsViewModel.PendingPlayStoreReturn
import com.duckduckgo.subscriptions.impl.ui.SubscriptionSettingsViewModel.SubscriptionDuration.Monthly
import com.duckduckgo.subscriptions.impl.ui.SubscriptionSettingsViewModel.SubscriptionDuration.Yearly
import com.duckduckgo.subscriptions.impl.ui.SubscriptionSettingsViewModel.ViewState
import com.duckduckgo.subscriptions.impl.ui.SubscriptionsWebViewActivityWithParams.ToolbarConfig.CustomTitle
import com.duckduckgo.subscriptions.impl.withdrawal.SubscriptionWithdrawalDialog
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import javax.inject.Inject

@InjectWith(ActivityScope::class)
@ContributeToActivityStarter(SubscriptionsSettingsScreenWithEmptyParams::class, screenName = "ppro.settings")
class SubscriptionSettingsActivity : DuckDuckGoActivity() {

    @Inject
    lateinit var globalActivityStarter: GlobalActivityStarter

    @Inject
    lateinit var pixelSender: SubscriptionPixelSender

    @Inject
    lateinit var subscriptionsUrlProvider: SubscriptionsUrlProvider

    @Inject
    lateinit var edgeToEdgeHandler: EdgeToEdgeHandler

    private val viewModel: SubscriptionSettingsViewModel by bindViewModel()
    private val binding: ActivitySubscriptionSettingsBinding by viewBinding()
    private val withdrawalDialog = SubscriptionWithdrawalDialog(
        context = this,
        onConfirm = { viewModel.onWithdrawalConfirmed() },
        onDismissed = { viewModel.onWithdrawalDialogDismissed() },
        onHelpLinkClicked = { viewModel.onWithdrawalHelpLinkClicked() },
    )

    private val cancellationFlowLauncher = registerForActivityResult(StartActivityForResult()) { result ->
        viewModel.onCancellationFlowFinished(
            storeCancellationRequested = result.resultCode == SubscriptionsWebViewActivity.RESULT_STORE_CANCELLATION_REQUESTED,
        )
    }

    private val toolbar
        get() = binding.includeToolbar.toolbar

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableTransparentEdgeToEdge()

        setContentView(binding.root)
        setupToolbar(toolbar)

        val surfaceColor = getColorFromAttr(com.duckduckgo.mobile.android.R.attr.daxColorSurface)
        binding.includeToolbar.appBarLayout.setBackgroundColor(surfaceColor)
        toolbar.setBackgroundColor(surfaceColor)

        configureEdgeToEdgeInsets()

        savedInstanceState?.getBundle(KEY_PENDING_PLAY_STORE_RETURN)
            ?.let { PendingPlayStoreReturn.fromBundle(it) }
            ?.let { viewModel.onPendingPlayStoreReturnRestored(it) }

        lifecycle.addObserver(viewModel)

        viewModel.commands()
            .flowWithLifecycle(lifecycle, Lifecycle.State.STARTED)
            .onEach { processCommand(it) }
            .launchIn(lifecycleScope)

        viewModel.viewState.flowWithLifecycle(lifecycle, Lifecycle.State.STARTED)
            .filterIsInstance(ViewState.Ready::class)
            .onEach { renderView(it) }
            .launchIn(lifecycleScope)

        binding.manageEmail.setOnClickListener {
            viewModel.onEditEmailButtonClicked()
        }

        binding.addToDevice.setOnClickListener {
            viewModel.onAddToDeviceButtonClicked()
        }

        binding.faq.setClickListener {
            goToFaqs()
        }
        binding.sendFeedback.setOnClickListener {
            goToFeedback()
        }

        binding.learnMore.setOnClickListener {
            goToLearnMore()
        }

        binding.viewPlans.setClickListener {
            goToPurchasePage()
        }

        binding.viewAllPlansTop.setClickListener {
            goToPlansPage()
        }

        binding.upgradeToProContainer.setOnClickListener {
            goToUpgradeToProPage()
        }

        binding.privacyPolicy.setOnClickListener {
            goToPrivacyPolicy()
        }

        binding.onboardingProgressButton.setOnClickListener {
            viewModel.onContinueSetupClicked()
        }

        binding.withdraw.setClickListener {
            viewModel.onWithdrawClicked()
        }

        binding.keepSubscriptionButton.setOnClickListener {
            viewModel.onKeepSubscriptionClicked(this)
        }

        binding.cancelSubscription.setClickListener {
            viewModel.onCancelSubscriptionClicked()
        }
        binding.manageSubscription.setClickListener {
            pixelSender.reportSubscriptionSettingsChangePlanOrBillingClick()
            viewModel.onManagePlayStoreSubscriptionClicked()
        }

        if (savedInstanceState == null) {
            pixelSender.reportSubscriptionSettingsShown()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        viewModel.pendingPlayStoreReturn()?.let { outState.putBundle(KEY_PENDING_PLAY_STORE_RETURN, it.toBundle()) }
    }

    private fun configureEdgeToEdgeInsets() {
        edgeToEdgeHandler.applyHorizontalSystemBarInsets(binding.root)
        edgeToEdgeHandler.applyStatusBarInsets(binding.includeToolbar.appBarLayout, installScrim = false)
        edgeToEdgeHandler.applyNavigationBarInsets(binding.contentScrollView, drawBehindGestureNav = true)
    }

    private fun goToFeedback() {
        globalActivityStarter.start(
            this,
            SubscriptionFeedbackScreenWithParams(
                feedbackSource = SUBSCRIPTION_SETTINGS,
            ),
        )
    }

    override fun onDestroy() {
        super.onDestroy()
        lifecycle.removeObserver(viewModel)
    }

    private fun renderView(viewState: ViewState.Ready) {
        renderOnboardingEntryPoint(viewState.onboardingEntryPoint)
        binding.subscriptionSettingsProductName.setText(string.ddg_subscription)
        binding.activateOnOtherDevices.setText(string.activateOnOtherDevices)
        binding.faq.setPrimaryText(getString(string.privacyProFaq))
        binding.faq.setSecondaryText(getString(string.privacyProFaqSecondary))

        // Reset all tier-related views to default hidden state
        // This ensures proper state when transitioning between tiers or subscription states
        binding.tierName.isVisible = false
        binding.viewAllPlansTop.isVisible = false
        binding.upgradeToProContainer.isVisible = false
        binding.verticalTierDivider.isVisible = false
        binding.pendingDowngradeInfoPanel.gone()
        binding.undoCancellationContainer.isVisible = false
        binding.cancelSubscription.isVisible = false
        binding.manageSubscription.isVisible = false
        val changePlanTitle = if (viewState.isCancellationFlowAvailable) {
            string.subscriptionSettingManageSubscription
        } else {
            string.subscriptionSettingManagePaymentOrCancel
        }
        binding.changePlan.setPrimaryText(getString(changePlanTitle))
        binding.subscriptionActiveStatusIcon.setImageResource(drawable.ic_dot_green)
        binding.subscriptionActiveStatusIcon.contentDescription = getString(string.subscriptionActiveStatusIconContentDescription)

        if (renderCompletedWithdrawal(viewState.completedWithdrawal)) return

        if (viewState.status in listOf(INACTIVE, EXPIRED)) {
            binding.viewPlans.isVisible = true
            binding.changePlan.isVisible = false
            binding.subscriptionActiveStatusContainer.isVisible = false
            binding.subscriptionExpiredStatusContainer.isVisible = true
            binding.subscriptionExpiredStatusText.text = getString(string.subscriptionsExpiredData, viewState.date)
        } else {
            binding.viewPlans.isVisible = false
            binding.changePlan.isVisible = !viewState.showCancelSubscription
            binding.manageSubscription.isVisible = viewState.showCancelSubscription
            binding.cancelSubscription.isVisible = viewState.showCancelSubscription
            binding.subscriptionActiveStatusContainer.isVisible = true
            binding.subscriptionExpiredStatusContainer.isVisible = false

            if (viewState.isProTierEnabled) {
                val tier = viewState.subscriptionTier

                binding.tierName.isVisible = true
                binding.verticalTierDivider.isVisible = true
                binding.viewAllPlansTop.isVisible = true
                when (tier) {
                    PRO -> {
                        binding.tierName.text = getString(string.tierProName)
                        binding.tierName.setTypography(DaxTextView.Typography.Body2Bold)
                    }

                    PLUS -> {
                        binding.tierName.text = getString(string.tierPlusName)
                        binding.tierName.setTypography(DaxTextView.Typography.Body2)
                        binding.upgradeToProContainer.isVisible = true
                    }

                    UNKNOWN -> {
                        // In case of unknown tier, we hide the pill
                        binding.tierName.gone()
                    }
                }
            }

            // Free Trial active
            if (viewState.activeOffers.contains(ActiveOfferType.TRIAL)) {
                binding.subscriptionActiveStatusTextView.text = getString(string.subscriptionStatusFreeTrial)

                val subscriptionRenewalDetailsRes = when {
                    viewState.status == AUTO_RENEWABLE && viewState.duration == Monthly ->
                        getString(string.freeTrialMonthlyActiveSubscriptionsData, viewState.date)
                    viewState.status == AUTO_RENEWABLE && viewState.duration == Yearly ->
                        getString(string.freeTrialYearlyActiveSubscriptionsData, viewState.date)
                    else -> getString(string.freeTrialCancelledSubscriptionsData, viewState.date)
                }
                subscriptionDetailsItem(viewState).setSecondaryText(subscriptionRenewalDetailsRes)

                // Override with pending plan message if there's a deferred change
                showPendingPlanMessageIfPresent(viewState)
            } else { // Active status without a Free Trial
                binding.subscriptionActiveStatusTextView.text = getString(string.subscriptionStatusSubscribed)

                val status = when (viewState.status) {
                    AUTO_RENEWABLE -> getString(string.renews)
                    else -> getString(string.expires)
                }

                val subscriptionsDataStringResId = when (viewState.duration) {
                    Monthly -> string.subscriptionsDataMonthly
                    Yearly -> string.subscriptionsDataYearly
                }

                subscriptionDetailsItem(viewState).setSecondaryText(getString(subscriptionsDataStringResId, status, viewState.date))

                // Override with pending plan message if there's a deferred change
                showPendingPlanMessageIfPresent(viewState)
            }

            if (viewState.showUndoCancellation) {
                binding.subscriptionActiveStatusTextView.text = getString(string.subscriptionStatusExpiring)
                binding.subscriptionActiveStatusIcon.setImageResource(drawable.ic_dot_yellow)
                binding.subscriptionActiveStatusIcon.contentDescription = getString(string.subscriptionExpiringIconContentDescription)
                binding.undoCancellationExpiryText.text = getString(string.subscriptionWillExpireOn, viewState.date)
                binding.undoCancellationContainer.isVisible = true
            }

            when (viewState.platform.lowercase()) {
                "apple", "ios" ->
                    binding.changePlan.setClickListener {
                        pixelSender.reportSubscriptionSettingsChangePlanOrBillingClick()
                        globalActivityStarter.start(this, ChangePlanScreenWithEmptyParams)
                    }

                "stripe" -> {
                    binding.changePlan.setClickListener {
                        pixelSender.reportSubscriptionSettingsChangePlanOrBillingClick()
                        viewModel.goToStripe()
                    }
                }

                else -> {
                    binding.changePlan.setClickListener {
                        pixelSender.reportSubscriptionSettingsChangePlanOrBillingClick()
                        viewModel.onManagePlayStoreSubscriptionClicked()
                    }
                }
            }
        }

        val withdrawal = viewState.withdrawal
        binding.withdraw.isVisible = withdrawal != null
        if (withdrawal != null) {
            binding.withdraw.setSecondaryText(getString(string.subscriptionSettingWithdrawDeadline, withdrawal.deadline))
        }

        if (viewState.email == null) {
            binding.manageEmail.gone()
            binding.addToDevice.setSecondaryText(resources.getString(string.addToDeviceSecondaryTextWithoutEmail))
        } else {
            binding.manageEmail.show()
            binding.manageEmail.setSecondaryText(viewState.email)
            binding.addToDevice.setSecondaryText(resources.getString(string.addToDeviceSecondaryTextWithEmail))
        }

        if (viewState.showFeedback) {
            binding.sendFeedback.show()
        } else {
            binding.sendFeedback.gone()
        }

        binding.removeDevice.setClickListener {
            TextAlertDialogBuilder(this)
                .setTitle(string.removeFromDevice)
                .setMessage(string.removeFromDeviceDescription)
                .setPositiveButton(string.removeSubscription, DESTRUCTIVE)
                .setNegativeButton(string.cancel, GHOST_ALT)
                .addEventListener(
                    object : TextAlertDialogBuilder.EventListener() {
                        override fun onPositiveButtonClicked() {
                            viewModel.removeFromDevice()
                        }

                        override fun onNegativeButtonClicked() {
                            // NOOP
                        }
                    },
                )
                .show()
        }
    }

    private fun renderCompletedWithdrawal(completedWithdrawal: CompletedWithdrawalState?): Boolean {
        val withdrawn = completedWithdrawal != null
        binding.settingsSections.isVisible = !withdrawn
        binding.completedWithdrawal.isVisible = withdrawn
        binding.subscriptionNotSubscribedStatusContainer.isVisible = withdrawn
        if (completedWithdrawal == null) return false

        binding.subscriptionActiveStatusContainer.isVisible = false
        binding.subscriptionExpiredStatusContainer.isVisible = false
        binding.completedWithdrawal.setPrimaryText(getString(string.subscriptionWithdrawnTitle, completedWithdrawal.date))
        val refundText = completedWithdrawal.refundAmount
            ?.let { getString(string.subscriptionWithdrawnRefund, it) }
            ?: getString(string.subscriptionWithdrawnRefundWithoutAmount)
        binding.completedWithdrawal.setSecondaryText(refundText)
        return true
    }

    private fun renderOnboardingEntryPoint(card: OnboardingEntryPoint?) {
        binding.onboardingProgressCard.isVisible = card != null
        if (card == null) return
        binding.onboardingProgressTitle.text = getString(string.subscriptionOnboardingSettingsCardTitle, card.percentage)
        val inProgress = card.percentage < 100
        binding.onboardingProgressDescription.isVisible = inProgress
        binding.onboardingProgressButton.isVisible = inProgress
        binding.onboardingProgressHeader.gravity = if (inProgress) Gravity.TOP else Gravity.CENTER_VERTICAL
    }

    private fun processCommand(command: Command) {
        when (command) {
            is FinishSignOut -> {
                Toast.makeText(this, string.subscriptionRemoved, Toast.LENGTH_SHORT).show()
                finish()
            }

            GoToActivationScreen -> goToActivation()
            GoToEditEmailScreen -> goToEditEmail()

            is GoToPortal -> {
                globalActivityStarter.start(
                    this,
                    SubscriptionsWebViewActivityWithParams(
                        url = command.url,
                        toolbarConfig = CustomTitle(getString(string.changePlanTitle)),
                    ),
                )
            }

            LaunchOnboarding -> globalActivityStarter.start(this, SubscriptionOnboardingScreenWithEmptyParams)
            is ShowWithdrawalDialog -> withdrawalDialog.show(getString(command.tierNameResId), command.refundAmount)
            DismissWithdrawalDialog -> withdrawalDialog.dismiss()
            is GoToPlayStoreSubscription -> goToPlayStoreSubscription(command.tier)
            ShowWithdrawalDialogError -> withdrawalDialog.showError()
            GoToWithdrawalHelp -> goToWithdrawalHelp()
            LaunchCancellationFlow -> launchCancellationFlow()
        }
    }

    private fun launchCancellationFlow() {
        val intent = globalActivityStarter.startIntent(this, SubscriptionCancellationFlowScreen)
        if (intent == null) {
            viewModel.onCancellationFlowFinished(storeCancellationRequested = true)
            return
        }
        cancellationFlowLauncher.launch(intent)
    }

    private fun goToPlayStoreSubscription(tier: SubscriptionTier) {
        val productSKU = if (tier == PRO) {
            ADVANCED_SUBSCRIPTION
        } else {
            BASIC_SUBSCRIPTION
        }
        val url = String.format(URL, productSKU, applicationContext.packageName)
        val intent = Intent(Intent.ACTION_VIEW)
        intent.setData(Uri.parse(url))
        startActivity(intent)
    }

    private fun goToWithdrawalHelp() {
        globalActivityStarter.start(
            this,
            SubscriptionsWebViewActivityWithParams(
                url = WITHDRAWAL_HELP_URL,
                toolbarConfig = CustomTitle(""), // empty toolbar
            ),
        )
    }

    private fun goToFaqs() {
        globalActivityStarter.start(
            this,
            SubscriptionsWebViewActivityWithParams(
                url = FAQS_URL,
                toolbarConfig = CustomTitle(""), // empty toolbar
            ),
        )
    }

    private fun goToLearnMore() {
        globalActivityStarter.start(
            context = this,
            params = SubscriptionsWebViewActivityWithParams(
                url = LEARN_MORE_URL,
                toolbarConfig = CustomTitle(""), // empty toolbar
            ),
        )
    }

    private fun goToPurchasePage() {
        globalActivityStarter.start(
            context = this,
            params = SubscriptionsWebViewActivityWithParams(
                url = subscriptionsUrlProvider.buyUrl,
                origin = PURCHASE_VIEW_PLANS_ORIGIN,
            ),
        )
    }

    private fun goToPlansPage() {
        globalActivityStarter.start(
            context = this,
            params = SubscriptionsWebViewActivityWithParams(
                url = subscriptionsUrlProvider.plansUrl,
            ),
        )
    }

    private fun goToUpgradeToProPage() {
        globalActivityStarter.start(
            context = this,
            params = SubscriptionsWebViewActivityWithParams(
                url = subscriptionsUrlProvider.upgradeToProUrl,
            ),
        )
    }

    private fun goToEditEmail() {
        globalActivityStarter.start(
            this,
            SubscriptionsWebViewActivityWithParams(
                url = subscriptionsUrlProvider.manageUrl,
                toolbarConfig = CustomTitle(getString(string.manageEmail)),
            ),
        )
    }

    private fun goToActivation() {
        globalActivityStarter.start(
            this,
            SubscriptionsWebViewActivityWithParams(
                url = subscriptionsUrlProvider.activateUrl,
            ),
        )
    }

    private fun goToPrivacyPolicy() {
        globalActivityStarter.start(
            this,
            WebViewActivityWithParams(
                url = PRIVACY_POLICY_URL,
                screenTitle = getString(string.privacyPolicyAndTermsOfService),
            ),
        )
    }

    private fun subscriptionDetailsItem(viewState: ViewState.Ready): TwoLineListItem =
        if (viewState.showCancelSubscription) binding.cancelSubscription else binding.changePlan

    private fun showPendingPlanMessageIfPresent(viewState: ViewState.Ready) {
        if (viewState.pendingPlanDisplayNameResId != null && viewState.pendingEffectiveDate != null) {
            val changeTypeString = if (viewState.isPendingDowngrade == true) {
                string.subscriptionPendingPlanChangeDowngrade
            } else {
                string.subscriptionPendingPlanChangeUpgrade
            }
            val pendingPlanDisplayName = getString(viewState.pendingPlanDisplayNameResId)
            subscriptionDetailsItem(viewState).setSecondaryText(
                getString(changeTypeString, pendingPlanDisplayName, viewState.pendingEffectiveDate),
            )
            if (viewState.isPendingDowngrade == true &&
                viewState.pendingTierNameResId != null &&
                viewState.pendingEffectiveDateShort != null
            ) {
                binding.pendingDowngradeInfoPanel.show()
                binding.pendingDowngradeInfoPanel.setText(
                    getString(
                        string.subscriptionPendingPlanChangeDowngradePanel,
                        getString(viewState.pendingTierNameResId),
                        viewState.pendingEffectiveDateShort,
                    ),
                )
            } else {
                binding.pendingDowngradeInfoPanel.gone()
            }
        } else {
            binding.pendingDowngradeInfoPanel.gone()
        }
    }

    companion object {
        const val URL = "https://play.google.com/store/account/subscriptions?sku=%s&package=%s"

        // const val MANAGE_URL = "https://duckduckgo.com/subscriptions/manage"
        const val LEARN_MORE_URL = "https://duckduckgo.com/duckduckgo-help-pages/privacy-pro/adding-email"
        const val PRIVACY_POLICY_URL = "https://duckduckgo.com/pro/privacy-terms"

        private const val WITHDRAWAL_HELP_URL = "https://duckduckgo.com/duckduckgo-help-pages/privacy-pro/cancel-or-change-subscription"
        private const val PURCHASE_VIEW_PLANS_ORIGIN = "funnel_subscriptionsettings_android__viewplans"
        private const val KEY_PENDING_PLAY_STORE_RETURN = "pendingPlayStoreReturn"
    }
}
