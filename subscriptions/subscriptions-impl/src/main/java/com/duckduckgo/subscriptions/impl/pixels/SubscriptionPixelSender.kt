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

package com.duckduckgo.subscriptions.impl.pixels

import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Count
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.common.utils.extensions.toSanitizedLanguageTag
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.subscriptions.impl.SubscriptionsConstants.FUNNEL_ORIGIN_ALLOWLIST
import com.duckduckgo.subscriptions.impl.SubscriptionsConstants.ORIGIN_APP_SETTINGS
import com.duckduckgo.subscriptions.impl.SubscriptionsConstants.ORIGIN_QUERY_PARAM_KEY
import com.duckduckgo.subscriptions.impl.billing.PlayProductsUnavailableReason
import com.duckduckgo.subscriptions.impl.billing.PlayStoreInstaller
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.ACTIVATE_SUBSCRIPTION_ENTER_EMAIL_CLICK
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.ACTIVATE_SUBSCRIPTION_RESTORE_PURCHASE_CLICK
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.APP_SETTINGS_GET_SUBSCRIPTION_CLICK
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.APP_SETTINGS_IDTR_CLICK
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.APP_SETTINGS_PARTNER_BENEFITS_CLICK
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.APP_SETTINGS_RESTORE_PURCHASE_CLICK
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.AUTH_V2_INVALID_REFRESH_TOKEN_DETECTED
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.AUTH_V2_INVALID_REFRESH_TOKEN_RECOVERED
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.AUTH_V2_INVALID_REFRESH_TOKEN_SIGNED_OUT
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.AUTH_V2_MIGRATION_FAILURE_INVALID_TOKEN
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.AUTH_V2_MIGRATION_FAILURE_IO
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.AUTH_V2_MIGRATION_FAILURE_OTHER
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.AUTH_V2_MIGRATION_SUCCESS
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.AUTH_V2_TOKEN_STORE_ERROR
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.AUTH_V2_TOKEN_VALIDATION_ERROR
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.FREE_TRIAL_DUCK_AI_PAID_USED
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.FREE_TRIAL_START
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.FREE_TRIAL_VPN_ACTIVATION
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.OFFER_RESTORE_PURCHASE_CLICK
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.OFFER_SCREEN_SHOWN
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.OFFER_SUBSCRIBE_CLICK
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.ONBOARDING_ADD_DEVICE_CLICK
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.ONBOARDING_DUCK_AI_CLICK
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.ONBOARDING_IDTR_CLICK
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.ONBOARDING_PIR_CLICK
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.ONBOARDING_VPN_CLICK
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.PAYMENT_FIXED_SUCCESS
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.PAYWALL_NOT_SEEN_D0
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.PAYWALL_NOT_SEEN_D14
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.PAYWALL_NOT_SEEN_D3
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.PAYWALL_NOT_SEEN_D30
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.PAYWALL_NOT_SEEN_D7
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.PAYWALL_SHOWN_FIRST_TIME
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.PLAY_PRODUCTS_UNAVAILABLE
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.PURCHASE_FAILURE_ACCOUNT_CREATION
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.PURCHASE_FAILURE_BACKEND
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.PURCHASE_FAILURE_OTHER
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.PURCHASE_FAILURE_STORE
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.PURCHASE_SUCCESS
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.PURCHASE_SUCCESS_ORIGIN
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.RECOVER_SUBSCRIPTION_NO_ACTIVE_PURCHASE
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.RESTORE_AFTER_PURCHASE_ATTEMPT_SUCCESS
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.RESTORE_USING_EMAIL_SUCCESS
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.RESTORE_USING_STORE_FAILURE_OTHER
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.RESTORE_USING_STORE_FAILURE_SUBSCRIPTION_NOT_FOUND
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.RESTORE_USING_STORE_SUCCESS
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.SUBSCRIPTION_ACTIVATED
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.SUBSCRIPTION_ACTIVE
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.SUBSCRIPTION_ADD_EMAIL_SUCCESS
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.SUBSCRIPTION_CANCELLATION_CANCEL_CLICK
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.SUBSCRIPTION_CANCELLATION_FEATURE_INFO_FAILURE
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.SUBSCRIPTION_CANCELLATION_FLOW_LOAD_FAILURE
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.SUBSCRIPTION_CANCELLATION_PLAY_STORE_CANCELLED
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.SUBSCRIPTION_EXPIRATION_REMINDER_NOT_FIRED_INACTIVE_SUBSCRIPTION
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.SUBSCRIPTION_EXPIRATION_REMINDER_NOT_FIRED_PERMISSIONS_REJECTED
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.SUBSCRIPTION_EXPIRATION_REMINDER_SCHEDULED
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.SUBSCRIPTION_EXPIRATION_REMINDER_SCHEDULING_ERROR
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.SUBSCRIPTION_ONBOARDING_FAQ_CLICK
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.SUBSCRIPTION_PRICE_MONTHLY_CLICK
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.SUBSCRIPTION_PRICE_YEARLY_CLICK
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.SUBSCRIPTION_REDIRECT
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.SUBSCRIPTION_SETTINGS_CHANGE_PLAN_OR_BILLING_CLICK
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.SUBSCRIPTION_SETTINGS_REMOVE_FROM_DEVICE_CLICK
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.SUBSCRIPTION_SETTINGS_SHOWN
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.SUBSCRIPTION_SETTINGS_UNDO_CANCELLATION_CLICK
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.SUBSCRIPTION_SETTINGS_UNDO_CANCELLATION_SHOWN
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.SUBSCRIPTION_SETTINGS_WITHDRAWAL_CLICK
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.SUBSCRIPTION_SETTINGS_WITHDRAWAL_DIALOG_CONFIRM_CLICK
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.SUBSCRIPTION_SETTINGS_WITHDRAWAL_DIALOG_DISMISS
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.SUBSCRIPTION_SETTINGS_WITHDRAWAL_DIALOG_SHOWN
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.SUBSCRIPTION_SWITCH
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixel.SUBSCRIPTION_WEBVIEW_RENDER_PROCESS_CRASH
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixelParameter.ACTIVATION_DAY
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixelParameter.ACTIVATION_PLATFORM
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixelParameter.DAYS_SINCE_INSTALL
import dev.zacsweers.metro.ContributesBinding
import javax.inject.Inject

interface SubscriptionPixelSender {
    fun reportSubscriptionActive()
    fun reportOfferScreenShown(origin: String?)
    fun reportOfferSubscribeClick(origin: String?)
    fun reportPurchaseFailureOther(
        errorType: String,
        reason: String? = null,
    )

    fun reportPurchaseFailureStore(errorType: String)
    fun reportPurchaseFailureBackend()
    fun reportPurchaseFailureAccountCreation()
    fun reportPurchaseSuccess(isFreeTrial: Boolean)
    fun reportPurchaseSuccessOrigin(origin: String?, isFreeTrial: Boolean)
    fun reportPaymentFixedSuccess()
    fun reportSubscriptionSwitch()
    fun reportOfferRestorePurchaseClick()
    fun reportActivateSubscriptionEnterEmailClick()
    fun reportActivateSubscriptionRestorePurchaseClick()
    fun reportRestoreUsingEmailSuccess()
    fun reportRestoreUsingStoreSuccess()
    fun reportRestoreUsingStoreFailureSubscriptionNotFound()
    fun reportRestoreUsingStoreFailureOther()
    fun reportRecoverSubscriptionNoActivePurchase()
    fun reportRestoreAfterPurchaseAttemptSuccess()
    fun reportSubscriptionActivated()
    fun reportOnboardingAddDeviceClick()
    fun reportOnboardingVpnClick()
    fun reportOnboardingPirClick()
    fun reportOnboardingIdtrClick()
    fun reportOnboardingDuckAiClick()
    fun reportSubscriptionSettingsShown()
    fun reportAppSettingsIdtrClick()
    fun reportAppSettingsGetSubscriptionClick()
    fun reportAppSettingsRestorePurchaseClick()
    fun reportAppSettingsPartnerBenefitsClick()
    fun reportSubscriptionSettingsChangePlanOrBillingClick()
    fun reportSubscriptionSettingsRemoveFromDeviceClick()
    fun reportSubscriptionSettingsWithdrawalClick()
    fun reportSubscriptionSettingsWithdrawalDialogShown()
    fun reportSubscriptionSettingsWithdrawalDialogConfirmClick()
    fun reportSubscriptionSettingsWithdrawalDialogDismissed()
    fun reportSubscriptionSettingsUndoCancellationShown(isFreeTrial: Boolean)
    fun reportSubscriptionSettingsUndoCancellationClick(isFreeTrial: Boolean)
    fun reportCancellationFlowCancelClick()
    fun reportCancellationFlowPlayStoreCancelled(
        entry: CancellationEntry,
        isFreeTrial: Boolean,
        daysSincePurchase: DaysSincePurchaseBucket,
    )
    fun reportCancellationFlowLoadFailure(reason: CancellationFlowLoadFailureReason, errorCode: Int)
    fun reportCancellationFlowFeatureInfoFailure()
    fun reportMonthlyPriceClick()
    fun reportYearlyPriceClick()
    fun reportOnboardingFaqClick()
    fun reportAddEmailSuccess()
    fun reportSubscriptionRedirect()
    fun reportAuthV2InvalidRefreshTokenDetected()
    fun reportAuthV2InvalidRefreshTokenSignedOut()
    fun reportAuthV2InvalidRefreshTokenRecovered()
    fun reportAuthV2MigrationSuccess()
    fun reportAuthV2MigrationFailureIo()
    fun reportAuthV2MigrationFailureInvalidToken()
    fun reportAuthV2MigrationFailureOther()
    fun reportAuthV2TokenValidationError()
    fun reportAuthV2TokenStoreError()
    fun reportSubscriptionsWebViewRenderProcessCrash(isRepeated: Boolean)
    fun reportFreeTrialStart()
    fun reportFreeTrialVpnActivation(activationDay: String, platform: String)
    fun reportFreeTrialDuckAiPaidUsed(activationDay: String, platform: String)
    fun reportOnboardingStepShown(step: SubscriptionOnboardingStepPixels.Step, isFreeTrial: Boolean)
    fun reportOnboardingStepCompleted(step: SubscriptionOnboardingStepPixels.Step, isFreeTrial: Boolean)
    fun reportOnboardingStepSkipped(step: SubscriptionOnboardingStepPixels.Step, isFreeTrial: Boolean)
    fun reportPaywallNotSeen(dayBucket: String, returningUser: Boolean, privacyDashboardEverOpened: Boolean, subscriptionPromoShown: Boolean)
    fun reportExpirationReminderScheduled()
    fun reportExpirationReminderSchedulingError()
    fun reportExpirationReminderNotFiredInactiveSubscription()
    fun reportExpirationReminderNotFiredPermissionsRejected()
    fun reportPlayProductsUnavailable(installer: PlayStoreInstaller, reason: PlayProductsUnavailableReason)
}

@ContributesBinding(AppScope::class)
class SubscriptionPixelSenderImpl @Inject constructor(
    private val pixelSender: Pixel,
    private val appBuildConfig: AppBuildConfig,
    private val paywallMetricsManager: PaywallMetricsManager,
) : SubscriptionPixelSender {

    override fun reportSubscriptionActive() =
        fire(
            SUBSCRIPTION_ACTIVE,
            mapOf(
                SubscriptionPixelParameter.OS_VERSION to appBuildConfig.sdkInt.toString(),
                Pixel.PixelParameter.PETAL to Pixel.PixelValues.PETAL_KANON,
            ),
        )

    override fun reportOfferScreenShown(origin: String?) {
        paywallMetricsManager.recordFirstPaywallSeen()?.let { dayBucket ->
            fire(PAYWALL_SHOWN_FIRST_TIME, mapOf(DAYS_SINCE_INSTALL to dayBucket))
        }
        // Subscription-funnel: carry the entry-point origin the offer was launched with so the
        // impression joins to the click/purchase for the same origin.
        fire(OFFER_SCREEN_SHOWN, funnelOriginParams(origin))
    }

    override fun reportOfferSubscribeClick(origin: String?) =
        fire(OFFER_SUBSCRIBE_CLICK, funnelOriginParams(origin))

    // The origin can be supplied by a web page via the `?origin=` URL param. Only attach it to the pixel
    // when it's one of the known funnel entry points; otherwise send no origin. The allowlist bounds the
    // value so a web page cannot inject a unique per-user identifier that would follow the user downstream.
    private fun funnelOriginParams(origin: String?): Map<String, String> =
        origin?.takeIf { it in FUNNEL_ORIGIN_ALLOWLIST }
            ?.let { mapOf(ORIGIN_QUERY_PARAM_KEY to it) } ?: emptyMap()

    override fun reportPurchaseFailureOther(
        errorType: String,
        reason: String?,
    ) =
        fire(
            PURCHASE_FAILURE_OTHER,
            mapOf(
                SubscriptionPixelParameter.ERROR_TYPE to errorType,
                SubscriptionPixelParameter.REASON to reason.orEmpty(),
            ),
        )

    override fun reportPurchaseFailureStore(errorType: String) =
        fire(PURCHASE_FAILURE_STORE, mapOf(SubscriptionPixelParameter.ERROR_TYPE to errorType))

    override fun reportPurchaseFailureBackend() =
        fire(PURCHASE_FAILURE_BACKEND)

    override fun reportPurchaseFailureAccountCreation() =
        fire(PURCHASE_FAILURE_ACCOUNT_CREATION)

    override fun reportPurchaseSuccess(isFreeTrial: Boolean) =
        fire(
            PURCHASE_SUCCESS,
            mapOf(
                SubscriptionPixelParameter.FREE_TRIAL to isFreeTrial.toString(),
                SubscriptionPixelParameter.OS_VERSION to appBuildConfig.sdkInt.toString(),
            ),
        )

    override fun reportPurchaseSuccessOrigin(origin: String?, isFreeTrial: Boolean) {
        val map = mutableMapOf(
            "locale" to appBuildConfig.deviceLocale.toSanitizedLanguageTag(),
            SubscriptionPixelParameter.FREE_TRIAL to isFreeTrial.toString(),
        )
        origin?.let {
            map.put(ORIGIN_QUERY_PARAM_KEY, origin)
        }
        fire(PURCHASE_SUCCESS_ORIGIN, map)
    }

    override fun reportPaymentFixedSuccess() =
        fire(PAYMENT_FIXED_SUCCESS)

    override fun reportSubscriptionSwitch() =
        fire(SUBSCRIPTION_SWITCH)

    override fun reportOfferRestorePurchaseClick() =
        fire(OFFER_RESTORE_PURCHASE_CLICK)

    override fun reportActivateSubscriptionEnterEmailClick() =
        fire(ACTIVATE_SUBSCRIPTION_ENTER_EMAIL_CLICK)

    override fun reportActivateSubscriptionRestorePurchaseClick() =
        fire(ACTIVATE_SUBSCRIPTION_RESTORE_PURCHASE_CLICK)

    override fun reportRestoreUsingEmailSuccess() =
        fire(RESTORE_USING_EMAIL_SUCCESS)

    override fun reportRestoreUsingStoreSuccess() =
        fire(RESTORE_USING_STORE_SUCCESS)

    override fun reportRestoreUsingStoreFailureSubscriptionNotFound() =
        fire(RESTORE_USING_STORE_FAILURE_SUBSCRIPTION_NOT_FOUND)

    override fun reportRestoreUsingStoreFailureOther() =
        fire(RESTORE_USING_STORE_FAILURE_OTHER)

    override fun reportRecoverSubscriptionNoActivePurchase() =
        fire(RECOVER_SUBSCRIPTION_NO_ACTIVE_PURCHASE)

    override fun reportRestoreAfterPurchaseAttemptSuccess() =
        fire(RESTORE_AFTER_PURCHASE_ATTEMPT_SUCCESS)

    override fun reportSubscriptionActivated() =
        fire(SUBSCRIPTION_ACTIVATED)

    override fun reportOnboardingAddDeviceClick() =
        fire(ONBOARDING_ADD_DEVICE_CLICK)

    override fun reportOnboardingVpnClick() =
        fire(ONBOARDING_VPN_CLICK)

    override fun reportOnboardingPirClick() =
        fire(ONBOARDING_PIR_CLICK)

    override fun reportOnboardingIdtrClick() =
        fire(ONBOARDING_IDTR_CLICK)

    override fun reportOnboardingDuckAiClick() =
        fire(ONBOARDING_DUCK_AI_CLICK)

    override fun reportSubscriptionSettingsShown() =
        fire(SUBSCRIPTION_SETTINGS_SHOWN)

    override fun reportAppSettingsIdtrClick() =
        fire(APP_SETTINGS_IDTR_CLICK)

    override fun reportAppSettingsGetSubscriptionClick() =
        fire(APP_SETTINGS_GET_SUBSCRIPTION_CLICK, mapOf(ORIGIN_QUERY_PARAM_KEY to ORIGIN_APP_SETTINGS))

    override fun reportAppSettingsRestorePurchaseClick() =
        fire(APP_SETTINGS_RESTORE_PURCHASE_CLICK)

    override fun reportAppSettingsPartnerBenefitsClick() =
        fire(APP_SETTINGS_PARTNER_BENEFITS_CLICK)

    override fun reportSubscriptionSettingsChangePlanOrBillingClick() =
        fire(SUBSCRIPTION_SETTINGS_CHANGE_PLAN_OR_BILLING_CLICK)

    override fun reportSubscriptionSettingsRemoveFromDeviceClick() =
        fire(SUBSCRIPTION_SETTINGS_REMOVE_FROM_DEVICE_CLICK)

    override fun reportSubscriptionSettingsWithdrawalClick() =
        fire(SUBSCRIPTION_SETTINGS_WITHDRAWAL_CLICK)

    override fun reportSubscriptionSettingsUndoCancellationShown(isFreeTrial: Boolean) =
        fire(SUBSCRIPTION_SETTINGS_UNDO_CANCELLATION_SHOWN, mapOf(SubscriptionPixelParameter.FREE_TRIAL to isFreeTrial.toString()))

    override fun reportSubscriptionSettingsUndoCancellationClick(isFreeTrial: Boolean) =
        fire(SUBSCRIPTION_SETTINGS_UNDO_CANCELLATION_CLICK, mapOf(SubscriptionPixelParameter.FREE_TRIAL to isFreeTrial.toString()))

    override fun reportCancellationFlowCancelClick() =
        fire(SUBSCRIPTION_CANCELLATION_CANCEL_CLICK)

    override fun reportCancellationFlowPlayStoreCancelled(
        entry: CancellationEntry,
        isFreeTrial: Boolean,
        daysSincePurchase: DaysSincePurchaseBucket,
    ) = fire(
        SUBSCRIPTION_CANCELLATION_PLAY_STORE_CANCELLED,
        mapOf(
            SubscriptionPixelParameter.ENTRY to entry.pixelValue,
            SubscriptionPixelParameter.FREE_TRIAL to isFreeTrial.toString(),
            SubscriptionPixelParameter.DAYS_SINCE_PURCHASE to daysSincePurchase.pixelValue,
        ),
    )

    override fun reportCancellationFlowLoadFailure(reason: CancellationFlowLoadFailureReason, errorCode: Int) =
        fire(
            SUBSCRIPTION_CANCELLATION_FLOW_LOAD_FAILURE,
            mapOf(
                SubscriptionPixelParameter.REASON to reason.pixelValue,
                SubscriptionPixelParameter.ERROR_CODE to errorCode.toString(),
            ),
        )

    override fun reportCancellationFlowFeatureInfoFailure() =
        fire(SUBSCRIPTION_CANCELLATION_FEATURE_INFO_FAILURE)

    override fun reportSubscriptionSettingsWithdrawalDialogShown() =
        fire(SUBSCRIPTION_SETTINGS_WITHDRAWAL_DIALOG_SHOWN)

    override fun reportSubscriptionSettingsWithdrawalDialogConfirmClick() =
        fire(SUBSCRIPTION_SETTINGS_WITHDRAWAL_DIALOG_CONFIRM_CLICK)

    override fun reportSubscriptionSettingsWithdrawalDialogDismissed() =
        fire(SUBSCRIPTION_SETTINGS_WITHDRAWAL_DIALOG_DISMISS)

    override fun reportMonthlyPriceClick() =
        fire(SUBSCRIPTION_PRICE_MONTHLY_CLICK)

    override fun reportYearlyPriceClick() =
        fire(SUBSCRIPTION_PRICE_YEARLY_CLICK)

    override fun reportOnboardingFaqClick() =
        fire(SUBSCRIPTION_ONBOARDING_FAQ_CLICK)

    override fun reportAddEmailSuccess() =
        fire(SUBSCRIPTION_ADD_EMAIL_SUCCESS)

    override fun reportSubscriptionRedirect() =
        fire(SUBSCRIPTION_REDIRECT)

    override fun reportAuthV2InvalidRefreshTokenDetected() {
        fire(AUTH_V2_INVALID_REFRESH_TOKEN_DETECTED)
    }

    override fun reportAuthV2InvalidRefreshTokenSignedOut() {
        fire(AUTH_V2_INVALID_REFRESH_TOKEN_SIGNED_OUT)
    }

    override fun reportAuthV2InvalidRefreshTokenRecovered() {
        fire(AUTH_V2_INVALID_REFRESH_TOKEN_RECOVERED)
    }

    override fun reportAuthV2MigrationSuccess() {
        fire(AUTH_V2_MIGRATION_SUCCESS)
    }

    override fun reportAuthV2MigrationFailureIo() {
        fire(AUTH_V2_MIGRATION_FAILURE_IO)
    }

    override fun reportAuthV2MigrationFailureInvalidToken() {
        fire(AUTH_V2_MIGRATION_FAILURE_INVALID_TOKEN)
    }

    override fun reportAuthV2MigrationFailureOther() {
        fire(AUTH_V2_MIGRATION_FAILURE_OTHER)
    }

    override fun reportAuthV2TokenValidationError() {
        fire(AUTH_V2_TOKEN_VALIDATION_ERROR)
    }

    override fun reportAuthV2TokenStoreError() {
        fire(AUTH_V2_TOKEN_STORE_ERROR)
    }

    override fun reportSubscriptionsWebViewRenderProcessCrash(isRepeated: Boolean) {
        fire(SUBSCRIPTION_WEBVIEW_RENDER_PROCESS_CRASH, mapOf("is_repeated" to isRepeated.toString()))
    }

    override fun reportFreeTrialStart() {
        fire(FREE_TRIAL_START)
    }

    override fun reportFreeTrialVpnActivation(activationDay: String, platform: String) {
        fire(FREE_TRIAL_VPN_ACTIVATION, mapOf(ACTIVATION_DAY to activationDay, ACTIVATION_PLATFORM to platform))
    }

    override fun reportFreeTrialDuckAiPaidUsed(activationDay: String, platform: String) {
        fire(FREE_TRIAL_DUCK_AI_PAID_USED, mapOf(ACTIVATION_DAY to activationDay, ACTIVATION_PLATFORM to platform))
    }

    override fun reportPaywallNotSeen(
        dayBucket: String,
        returningUser: Boolean,
        privacyDashboardEverOpened: Boolean,
        subscriptionPromoShown: Boolean,
    ) {
        val pixel = when (dayBucket) {
            "d0" -> PAYWALL_NOT_SEEN_D0
            "d3" -> PAYWALL_NOT_SEEN_D3
            "d7" -> PAYWALL_NOT_SEEN_D7
            "d14" -> PAYWALL_NOT_SEEN_D14
            "d30" -> PAYWALL_NOT_SEEN_D30
            else -> return
        }
        fire(
            pixel,
            mapOf(
                SubscriptionPixelParameter.RETURNING_USER to returningUser.toString(),
                SubscriptionPixelParameter.PRIVACY_DASHBOARD_EVER_OPENED to privacyDashboardEverOpened.toString(),
                SubscriptionPixelParameter.SUBSCRIPTION_PROMO_SHOWN to subscriptionPromoShown.toString(),
            ),
        )
    }

    override fun reportExpirationReminderScheduled() =
        fire(SUBSCRIPTION_EXPIRATION_REMINDER_SCHEDULED)

    override fun reportExpirationReminderSchedulingError() =
        fire(SUBSCRIPTION_EXPIRATION_REMINDER_SCHEDULING_ERROR)

    override fun reportExpirationReminderNotFiredInactiveSubscription() =
        fire(SUBSCRIPTION_EXPIRATION_REMINDER_NOT_FIRED_INACTIVE_SUBSCRIPTION)

    override fun reportExpirationReminderNotFiredPermissionsRejected() =
        fire(SUBSCRIPTION_EXPIRATION_REMINDER_NOT_FIRED_PERMISSIONS_REJECTED)

    override fun reportPlayProductsUnavailable(installer: PlayStoreInstaller, reason: PlayProductsUnavailableReason) =
        fire(
            PLAY_PRODUCTS_UNAVAILABLE,
            mapOf(
                SubscriptionPixelParameter.INSTALLER to installer.pixelValue,
                SubscriptionPixelParameter.REASON to reason.pixelValue,
            ),
        )

    override fun reportOnboardingStepShown(step: SubscriptionOnboardingStepPixels.Step, isFreeTrial: Boolean) =
        fireOnboardingStep(SubscriptionOnboardingStepPixels.Action.SHOWN, step, isFreeTrial)

    override fun reportOnboardingStepCompleted(step: SubscriptionOnboardingStepPixels.Step, isFreeTrial: Boolean) =
        fireOnboardingStep(SubscriptionOnboardingStepPixels.Action.COMPLETED, step, isFreeTrial)

    override fun reportOnboardingStepSkipped(step: SubscriptionOnboardingStepPixels.Step, isFreeTrial: Boolean) =
        fireOnboardingStep(SubscriptionOnboardingStepPixels.Action.SKIPPED, step, isFreeTrial)

    private fun fire(
        pixel: SubscriptionPixel,
        params: Map<String, String> = emptyMap(),
    ) {
        pixel.getPixelNames().forEach { (pixelType, pixelName) ->
            if (pixel.enqueue) {
                pixelSender.enqueueFire(pixelName = pixelName, type = pixelType, parameters = params)
            } else {
                pixelSender.fire(pixelName = pixelName, type = pixelType, parameters = params)
            }
        }
    }

    private fun fireOnboardingStep(
        action: SubscriptionOnboardingStepPixels.Action,
        step: SubscriptionOnboardingStepPixels.Step,
        isFreeTrial: Boolean,
    ) {
        val baseName = SubscriptionOnboardingStepPixels.baseName(action, step)
        pixelSender.fire(
            pixelName = "${baseName}_c",
            type = Count,
            parameters = mapOf(SubscriptionPixelParameter.FREE_TRIAL to isFreeTrial.toString()),
        )
    }
}
