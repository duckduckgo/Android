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

import com.duckduckgo.app.statistics.pixels.Pixel.PixelType
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Count
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Daily
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Unique
import com.duckduckgo.common.utils.plugins.pixel.PixelParamRemovalPlugin.PixelParameter
import com.duckduckgo.common.utils.plugins.pixel.PixelParamRemovalPlugin.PixelParameter.APP_VERSION
import com.duckduckgo.common.utils.plugins.pixel.PixelParamRemovalPlugin.PixelParameter.ATB

enum class SubscriptionPixel(
    val baseName: String,
    private val types: Set<PixelType>,
    private val withSuffix: Boolean = true,
    val includedParameters: Set<PixelParameter> = emptySet(),
    val enqueue: Boolean = false,
) {
    SUBSCRIPTION_ACTIVE(
        baseName = "m_privacy-pro_app_subscription_active",
        type = Daily(),
        includedParameters = setOf(APP_VERSION),
    ),
    OFFER_SCREEN_SHOWN(
        baseName = "m_privacy-pro_offer_screen_impression",
        type = Count,
        includedParameters = setOf(ATB, APP_VERSION),
    ),
    OFFER_SUBSCRIBE_CLICK(
        baseName = "m_privacy-pro_terms-conditions_subscribe_click",
        types = setOf(Count, Daily()),
        includedParameters = setOf(ATB, APP_VERSION),
    ),
    PURCHASE_FAILURE_OTHER(
        baseName = "m_privacy-pro_app_subscription-purchase_failure_other",
        types = setOf(Count, Daily()),
        includedParameters = setOf(ATB, APP_VERSION),
    ),
    PURCHASE_FAILURE_STORE(
        baseName = "m_privacy-pro_app_subscription-purchase_failure_store",
        types = setOf(Count, Daily()),
        includedParameters = setOf(ATB, APP_VERSION),
    ),
    PURCHASE_FAILURE_BACKEND(
        baseName = "m_privacy-pro_app_subscription-purchase_failure_backend",
        types = setOf(Count, Daily()),
        includedParameters = setOf(ATB, APP_VERSION),
    ),
    PURCHASE_FAILURE_ACCOUNT_CREATION(
        baseName = "m_privacy-pro_app_subscription-purchase_failure_account-creation",
        types = setOf(Count, Daily()),
        includedParameters = setOf(ATB, APP_VERSION),
    ),
    PURCHASE_SUCCESS(
        baseName = "m_privacy-pro_app_subscription-purchase_success",
        types = setOf(Count, Daily()),
        includedParameters = setOf(ATB, APP_VERSION),
    ),
    PURCHASE_SUCCESS_ORIGIN(
        baseName = "m_subscribe",
        type = Count,
        withSuffix = false,
        includedParameters = setOf(APP_VERSION),
    ),
    SUBSCRIPTION_SWITCH(
        baseName = "subscription_switch",
        type = Count,
        withSuffix = false,
        includedParameters = setOf(APP_VERSION),
    ),
    OFFER_RESTORE_PURCHASE_CLICK(
        baseName = "m_privacy-pro_offer_restore-purchase_click",
        type = Count,
        includedParameters = setOf(ATB, APP_VERSION),
    ),
    ACTIVATE_SUBSCRIPTION_ENTER_EMAIL_CLICK(
        baseName = "m_privacy-pro_activate-subscription_enter-email_click",
        types = setOf(Count, Daily()),
        includedParameters = setOf(ATB, APP_VERSION),
    ),
    ACTIVATE_SUBSCRIPTION_RESTORE_PURCHASE_CLICK(
        baseName = "m_privacy-pro_activate-subscription_restore-purchase_click",
        types = setOf(Count, Daily()),
        includedParameters = setOf(ATB, APP_VERSION),
    ),
    RESTORE_USING_EMAIL_SUCCESS(
        baseName = "m_privacy-pro_app_subscription-restore-using-email_success",
        types = setOf(Count, Daily()),
        includedParameters = setOf(ATB, APP_VERSION),
    ),
    RESTORE_USING_STORE_SUCCESS(
        baseName = "m_privacy-pro_app_subscription-restore-using-store_success",
        types = setOf(Count, Daily()),
        includedParameters = setOf(ATB, APP_VERSION),
    ),
    RESTORE_USING_STORE_FAILURE_SUBSCRIPTION_NOT_FOUND(
        baseName = "m_privacy-pro_app_subscription-restore-using-store_failure_not-found",
        types = setOf(Count, Daily()),
        includedParameters = setOf(ATB, APP_VERSION),
    ),
    RESTORE_USING_STORE_FAILURE_OTHER(
        baseName = "m_privacy-pro_app_subscription-restore-using-store_failure_other",
        types = setOf(Count, Daily()),
        includedParameters = setOf(ATB, APP_VERSION),
    ),
    RECOVER_SUBSCRIPTION_NO_ACTIVE_PURCHASE(
        baseName = "m_privacy-pro_app_recover-subscription_no-active-purchase",
        types = setOf(Count, Daily()),
        includedParameters = setOf(APP_VERSION),
    ),
    RESTORE_AFTER_PURCHASE_ATTEMPT_SUCCESS(
        baseName = "m_privacy-pro_app_subscription-restore-after-purchase-attempt_success",
        type = Count,
        includedParameters = setOf(ATB, APP_VERSION),
    ),
    SUBSCRIPTION_ACTIVATED(
        baseName = "m_privacy-pro_app_subscription_activated",
        type = Unique(),
        includedParameters = setOf(ATB, APP_VERSION),
    ),
    ONBOARDING_ADD_DEVICE_CLICK(
        baseName = "m_privacy-pro_welcome_add-device_click",
        type = Unique(),
        includedParameters = setOf(ATB, APP_VERSION),
    ),
    ONBOARDING_VPN_CLICK(
        baseName = "m_privacy-pro_welcome_vpn_click",
        type = Unique(),
        includedParameters = setOf(ATB, APP_VERSION),
    ),
    ONBOARDING_PIR_CLICK(
        baseName = "m_privacy-pro_welcome_personal-information-removal_click",
        type = Unique(),
        includedParameters = setOf(ATB, APP_VERSION),
    ),
    ONBOARDING_IDTR_CLICK(
        baseName = "m_privacy-pro_welcome_identity-theft-restoration_click",
        type = Unique(),
        includedParameters = setOf(ATB, APP_VERSION),
    ),
    ONBOARDING_DUCK_AI_CLICK(
        baseName = "m_privacy-pro_welcome_paid-ai-chat_click",
        type = Unique(),
        includedParameters = setOf(ATB, APP_VERSION),
    ),
    SUBSCRIPTION_SETTINGS_SHOWN(
        baseName = "m_privacy-pro_settings_screen_impression",
        type = Count,
        includedParameters = setOf(ATB, APP_VERSION),
    ),
    APP_SETTINGS_IDTR_CLICK(
        baseName = "m_privacy-pro_app-settings_identity-theft-restoration_click",
        type = Count,
        includedParameters = setOf(ATB, APP_VERSION),
    ),
    APP_SETTINGS_GET_SUBSCRIPTION_CLICK(
        baseName = "m_privacy-pro_app-settings_get_click",
        type = Count,
        includedParameters = setOf(APP_VERSION),
    ),
    APP_SETTINGS_RESTORE_PURCHASE_CLICK(
        baseName = "m_privacy-pro_app-settings_restore-purchase_click",
        type = Count,
        includedParameters = setOf(ATB, APP_VERSION),
    ),
    APP_SETTINGS_PARTNER_BENEFITS_CLICK(
        baseName = "m_privacy-pro_app-settings_partner-benefits_click",
        type = Count,
        includedParameters = setOf(APP_VERSION),
    ),
    SUBSCRIPTION_SETTINGS_CHANGE_PLAN_OR_BILLING_CLICK(
        baseName = "m_privacy-pro_settings_change-plan-or-billing_click",
        type = Count,
        includedParameters = setOf(ATB, APP_VERSION),
    ),
    SUBSCRIPTION_SETTINGS_REMOVE_FROM_DEVICE_CLICK(
        baseName = "m_privacy-pro_settings_remove-from-device_click",
        type = Count,
        includedParameters = setOf(ATB, APP_VERSION),
    ),
    SUBSCRIPTION_SETTINGS_WITHDRAWAL_CLICK(
        baseName = "subscription_settings_withdrawal_click",
        type = Count,
        includedParameters = setOf(APP_VERSION),
    ),
    SUBSCRIPTION_SETTINGS_WITHDRAWAL_DIALOG_SHOWN(
        baseName = "subscription_settings_withdrawal_dialog_shown",
        type = Count,
        includedParameters = setOf(APP_VERSION),
    ),
    SUBSCRIPTION_SETTINGS_WITHDRAWAL_DIALOG_CONFIRM_CLICK(
        baseName = "subscription_settings_withdrawal_dialog_confirm_click",
        type = Count,
        includedParameters = setOf(APP_VERSION),
    ),
    SUBSCRIPTION_SETTINGS_WITHDRAWAL_DIALOG_DISMISS(
        baseName = "subscription_settings_withdrawal_dialog_dismissed",
        type = Count,
        includedParameters = setOf(APP_VERSION),
    ),
    SUBSCRIPTION_SETTINGS_UNDO_CANCELLATION_SHOWN(
        baseName = "subscription_settings_undo_cancellation_shown",
        types = setOf(Count, Daily()),
        includedParameters = setOf(APP_VERSION),
    ),
    SUBSCRIPTION_SETTINGS_UNDO_CANCELLATION_CLICK(
        baseName = "subscription_settings_undo_cancellation_click",
        types = setOf(Count, Daily()),
        includedParameters = setOf(APP_VERSION),
    ),
    SUBSCRIPTION_CANCELLATION_CANCEL_CLICK(
        baseName = "subscription_cancellation_cancel_click",
        types = setOf(Count, Daily()),
        includedParameters = setOf(APP_VERSION),
    ),
    SUBSCRIPTION_CANCELLATION_PLAY_STORE_CANCELLED(
        baseName = "subscription_cancellation_play_store_cancelled",
        types = setOf(Count, Daily()),
        includedParameters = setOf(APP_VERSION),
    ),
    SUBSCRIPTION_CANCELLATION_FLOW_LOAD_FAILURE(
        baseName = "subscription_cancellation_flow_load_failure",
        types = setOf(Count, Daily()),
        includedParameters = setOf(APP_VERSION),
        enqueue = true,
    ),
    SUBSCRIPTION_CANCELLATION_FEATURE_INFO_FAILURE(
        baseName = "subscription_cancellation_feature-info_failure",
        types = setOf(Count, Daily()),
        includedParameters = setOf(APP_VERSION),
    ),
    SUBSCRIPTION_PRICE_MONTHLY_CLICK(
        baseName = "m_privacy-pro_offer_monthly-price_click",
        type = Count,
        includedParameters = setOf(ATB, APP_VERSION),
    ),
    SUBSCRIPTION_PRICE_YEARLY_CLICK(
        baseName = "m_privacy-pro_offer_yearly-price_click",
        type = Count,
        includedParameters = setOf(ATB, APP_VERSION),
    ),
    SUBSCRIPTION_ONBOARDING_FAQ_CLICK(
        baseName = "m_privacy-pro_welcome_faq_click",
        type = Unique(),
        includedParameters = setOf(ATB, APP_VERSION),
    ),
    SUBSCRIPTION_ADD_EMAIL_SUCCESS(
        baseName = "m_privacy-pro_app_add-email_success",
        type = Unique(),
        includedParameters = setOf(ATB, APP_VERSION),
    ),
    SUBSCRIPTION_REDIRECT(
        baseName = "m_privacy-pro_app_redirect",
        type = Count,
        includedParameters = setOf(ATB, APP_VERSION),
    ),
    AUTH_V2_INVALID_REFRESH_TOKEN_DETECTED(
        baseName = "m_privacy-pro_auth_invalid_refresh_token_detected",
        types = setOf(Count, Daily()),
        includedParameters = setOf(APP_VERSION),
    ),
    AUTH_V2_INVALID_REFRESH_TOKEN_SIGNED_OUT(
        baseName = "m_privacy-pro_auth_invalid_refresh_token_signed_out",
        types = setOf(Count, Daily()),
        includedParameters = setOf(APP_VERSION),
    ),
    AUTH_V2_INVALID_REFRESH_TOKEN_RECOVERED(
        baseName = "m_privacy-pro_auth_invalid_refresh_token_recovered",
        types = setOf(Count, Daily()),
        includedParameters = setOf(APP_VERSION),
    ),
    AUTH_V2_MIGRATION_SUCCESS(
        baseName = "m_privacy-pro_auth_v2_migration_success",
        types = setOf(Count, Daily()),
        includedParameters = setOf(APP_VERSION),
    ),
    AUTH_V2_MIGRATION_FAILURE_IO(
        baseName = "m_privacy-pro_auth_v2_migration_failure_io",
        types = setOf(Count, Daily()),
        includedParameters = setOf(APP_VERSION),
    ),
    AUTH_V2_MIGRATION_FAILURE_INVALID_TOKEN(
        baseName = "m_privacy-pro_auth_v2_migration_failure_invalid_token",
        types = setOf(Count, Daily()),
        includedParameters = setOf(APP_VERSION),
    ),
    AUTH_V2_MIGRATION_FAILURE_OTHER(
        baseName = "m_privacy-pro_auth_v2_migration_failure_other",
        types = setOf(Count, Daily()),
        includedParameters = setOf(APP_VERSION),
    ),
    AUTH_V2_TOKEN_VALIDATION_ERROR(
        baseName = "m_privacy-pro_auth_v2_token_validation_error",
        types = setOf(Count, Daily()),
        includedParameters = setOf(APP_VERSION),
    ),
    AUTH_V2_TOKEN_STORE_ERROR(
        baseName = "m_privacy-pro_auth_v2_token_store_error",
        types = setOf(Count, Daily()),
        includedParameters = setOf(APP_VERSION),
    ),
    SUBSCRIPTION_WEBVIEW_RENDER_PROCESS_CRASH(
        baseName = "subscription_webview_render_process_crash",
        types = setOf(Count, Daily()),
        includedParameters = setOf(APP_VERSION),
    ),
    FREE_TRIAL_START(
        baseName = "subscription_free_trial_start",
        type = Unique(),
        includedParameters = setOf(APP_VERSION),
    ),
    FREE_TRIAL_VPN_ACTIVATION(
        baseName = "subscription_free_trial_vpn_activation",
        type = Unique(),
        includedParameters = setOf(APP_VERSION),
        enqueue = true,
    ),
    FREE_TRIAL_DUCK_AI_PAID_USED(
        baseName = "subscription_free_trial_duck_ai_paid_used",
        type = Unique(),
        includedParameters = setOf(APP_VERSION),
        enqueue = true,
    ),

    PAYWALL_SHOWN_FIRST_TIME(
        baseName = "m_subscription_paywall_impression",
        type = Unique(),
        includedParameters = setOf(APP_VERSION),
    ),

    PAYWALL_NOT_SEEN_D0(
        baseName = "m_subscription_paywall_not_seen_d0",
        type = Unique(),
        includedParameters = setOf(APP_VERSION),
        enqueue = true,
    ),
    PAYWALL_NOT_SEEN_D3(
        baseName = "m_subscription_paywall_not_seen_d3",
        type = Unique(),
        includedParameters = setOf(APP_VERSION),
        enqueue = true,
    ),
    PAYWALL_NOT_SEEN_D7(
        baseName = "m_subscription_paywall_not_seen_d7",
        type = Unique(),
        includedParameters = setOf(APP_VERSION),
        enqueue = true,
    ),
    PAYWALL_NOT_SEEN_D14(
        baseName = "m_subscription_paywall_not_seen_d14",
        type = Unique(),
        includedParameters = setOf(APP_VERSION),
        enqueue = true,
    ),
    PAYWALL_NOT_SEEN_D30(
        baseName = "m_subscription_paywall_not_seen_d30",
        type = Unique(),
        includedParameters = setOf(APP_VERSION),
        enqueue = true,
    ),

    SUBSCRIPTION_EXPIRATION_REMINDER_SCHEDULED(
        baseName = "m_subscription_expiration_reminder_scheduled",
        type = Count,
        withSuffix = false,
        includedParameters = setOf(APP_VERSION),
    ),
    SUBSCRIPTION_EXPIRATION_REMINDER_SCHEDULING_ERROR(
        baseName = "m_subscription_expiration_reminder_scheduling_error",
        type = Count,
        withSuffix = false,
        includedParameters = setOf(APP_VERSION),
    ),
    SUBSCRIPTION_EXPIRATION_REMINDER_NOT_FIRED_INACTIVE_SUBSCRIPTION(
        baseName = "m_subscription_expiration_reminder_not_fired_inactive_subscription",
        type = Count,
        withSuffix = false,
        includedParameters = setOf(APP_VERSION),
    ),
    SUBSCRIPTION_EXPIRATION_REMINDER_NOT_FIRED_PERMISSIONS_REJECTED(
        baseName = "m_subscription_expiration_reminder_not_fired_permissions_rejected",
        type = Count,
        withSuffix = false,
        includedParameters = setOf(APP_VERSION),
    ),
    PLAY_PRODUCTS_UNAVAILABLE(
        baseName = "m_subscription_play_products_unavailable",
        type = Daily(),
        includedParameters = setOf(APP_VERSION),
    ),
    ;

    constructor(
        baseName: String,
        type: PixelType,
        withSuffix: Boolean = true,
        includedParameters: Set<PixelParameter> = emptySet(),
        enqueue: Boolean = false,
    ) : this(baseName, setOf(type), withSuffix, includedParameters, enqueue)

    fun getPixelNames(): Map<PixelType, String> =
        types.associateWith { type -> if (withSuffix) "${baseName}_${type.pixelNameSuffix}" else baseName }
}

object SubscriptionPixelParameter {
    const val ERROR_TYPE = "errorType"
    const val REASON = "reason"
    const val OS_VERSION = "os_version"
    const val ACTIVATION_DAY = "activation_day"
    const val ACTIVATION_PLATFORM = "activation_platform"
    const val DAYS_SINCE_INSTALL = "days_since_install"
    const val RETURNING_USER = "returning_user"
    const val PRIVACY_DASHBOARD_EVER_OPENED = "privacy_dashboard_opened"
    const val SUBSCRIPTION_PROMO_SHOWN = "subscription_promo_shown"
    const val FREE_TRIAL = "free_trial"
    const val ENTRY = "entry"
    const val DAYS_SINCE_PURCHASE = "days_since_purchase"
    const val ERROR_CODE = "error_code"
    const val INSTALLER = "installer"
}

internal val PixelType.pixelNameSuffix: String
    get() = when (this) {
        is Count -> "c"
        is Daily -> "d"
        is Unique -> "u"
    }

internal enum class SubscriptionFailureErrorType {
    INVALID_PRODUCT_ID,
    PURCHASE_EXCEPTION,
}
