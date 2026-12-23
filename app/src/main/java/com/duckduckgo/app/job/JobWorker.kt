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

package com.duckduckgo.app.job

/**
 * Closed set of values the orphaned-job pixel may report for the worker behind a job.
 * Keyed by worker class name because WorkManager tags every request with it; the class name itself is never sent.
 * Renaming a worker class would break its scheduled work, so these names are stable.
 */
internal enum class JobWorker(val pixelValue: String, val className: String?) {
    AD_CLICK_DAILY_REPORTING("ad_click_daily_reporting", "com.duckduckgo.adclick.impl.pixels.AdClickDailyReportingWorker"),
    AD_CLICK_DATA_REMOVAL("ad_click_data_removal", "com.duckduckgo.adclick.impl.DataRemovalAdClickWorker"),
    APP_CONFIGURATION("app_configuration", "com.duckduckgo.app.global.job.AppConfigurationWorker"),
    APP_TRACKER_LIST_UPDATE("app_tracker_list_update", "com.duckduckgo.mobile.android.vpn.blocklist.AppTrackerListUpdateWorker"),
    BROKEN_SITE_REPORT_CLEANUP("broken_site_report_cleanup", "com.duckduckgo.brokensite.impl.CleanupBrokenSiteLastSentReportWorker"),
    CLEAR_DATA_NOTIFICATION("clear_data_notification", "com.duckduckgo.app.notification.ClearDataNotificationWorker"),
    CLEAR_DATA_NOTIFICATION_LEGACY("clear_data_notification_legacy", "com.duckduckgo.app.notification.ShowClearDataNotification"),
    COMPLETED_WIDE_EVENTS("completed_wide_events", "com.duckduckgo.app.statistics.wideevents.CompletedWideEventsWorker"),
    CPU_MONITOR("cpu_monitor", "com.duckduckgo.mobile.android.vpn.health.CPUMonitorWorker"),
    DATA_CLEARING("data_clearing", "com.duckduckgo.app.fire.DataClearingWorker"),
    DEFAULT_BROWSER_CHANGED_SURVEY("default_browser_changed_survey", "com.duckduckgo.app.browser.defaultbrowsing.DefaultBrowserChangedSurveyWorker"),
    DELETE_MEDIA_CAPTURE("delete_media_capture", "com.duckduckgo.app.browser.filechooser.capture.postprocess.DeleteMediaCaptureWorker"),
    DELETE_MEDIA_CAPTURE_DUCK_CHAT(
        "delete_media_capture_duck_chat",
        "com.duckduckgo.duckchat.impl.ui.filechooser.capture.postprocess.DeleteMediaCaptureWorker",
    ),
    DEVICE_SHIELD_DAILY_NOTIFICATION(
        "device_shield_daily_notification",
        "com.duckduckgo.mobile.android.vpn.ui.notification.DeviceShieldDailyNotificationWorker",
    ),
    DEVICE_SHIELD_STATUS_REPORTING("device_shield_status_reporting", "com.duckduckgo.mobile.android.vpn.pixels.DeviceShieldStatusReportingWorker"),
    DEVICE_SHIELD_WEEKLY_NOTIFICATION(
        "device_shield_weekly_notification",
        "com.duckduckgo.mobile.android.vpn.ui.notification.DeviceShieldWeeklyNotificationWorker",
    ),
    ENQUEUED_PIXEL("enqueued_pixel", "com.duckduckgo.app.pixels.RealEnqueuedPixelWorker"),
    FILE_DOWNLOAD("file_download", "com.duckduckgo.downloads.impl.FileDownloadWorker"),
    FINGERPRINT_PROTECTION_SEED("fingerprint_protection_seed", "com.duckduckgo.fingerprintprotection.impl.FingerprintProtectionSeedWorker"),
    FIRST_PARTY_COOKIES_MODIFIER("first_party_cookies_modifier", "com.duckduckgo.cookies.impl.features.firstparty.FirstPartyCookiesModifierWorker"),
    HISTORY_DELETION("history_deletion", "com.duckduckgo.history.impl.scheduleddeletion.RealHistoryDeletionWorker"),
    HTTP_ERROR_DAILY_REPORTING("http_error_daily_reporting", "com.duckduckgo.app.browser.httperrors.HttpErrorDailyReportingWorker"),
    LANGUAGE_PACK_DOWNLOAD("language_pack_download", "com.duckduckgo.pagetranslation.impl.languagepack.LanguagePackDownloadWorker"),
    LANGUAGE_PACK_FILE("language_pack_file", "com.duckduckgo.pagetranslation.impl.languagepack.LanguagePackFileWorker"),
    LANGUAGE_PACK_UPDATE("language_pack_update", "com.duckduckgo.pagetranslation.impl.languagepack.LanguagePackUpdateWorker"),
    MALICIOUS_SITE_FILTERS_UPDATE(
        "malicious_site_filters_update",
        "com.duckduckgo.malicioussiteprotection.impl.MaliciousSiteProtectionFiltersUpdateWorker",
    ),
    MALICIOUS_SITE_HASH_PREFIXES_UPDATE(
        "malicious_site_hash_prefixes_update",
        "com.duckduckgo.malicioussiteprotection.impl.MaliciousSiteProtectionHashPrefixesUpdateWorker",
    ),
    MODELS_MANIFEST("models_manifest", "com.duckduckgo.pagetranslation.impl.manifest.ModelsManifestWorker"),
    NETP_STATUS_REPORTING("netp_status_reporting", "com.duckduckgo.networkprotection.impl.pixels.NetworkProtectionStatusReportingWorker"),
    NETP_SUBSCRIPTION_CHECK("netp_subscription_check", "com.duckduckgo.networkprotection.impl.subscription.NetpSubscriptionCheckWorker"),
    OFFLINE_PIXEL("offline_pixel", "com.duckduckgo.app.statistics.api.OfflinePixelWorker"),
    PAYWALL_NOT_SEEN("paywall_not_seen", "com.duckduckgo.subscriptions.impl.pixels.PaywallNotSeenWorker"),
    PIR_BACKGROUND_SCAN_STATS("pir_background_scan_stats", "com.duckduckgo.pir.impl.pixels.PirBackgroundScanStatsWorker"),
    PIR_CUSTOM_STATS("pir_custom_stats", "com.duckduckgo.pir.impl.pixels.PirCustomStatsWorker"),
    PIR_EMAIL_CONFIRMATION("pir_email_confirmation", "com.duckduckgo.pir.impl.email.PirEmailConfirmationRemoteWorker"),
    PIR_SCHEDULED_SCAN("pir_scheduled_scan", "com.duckduckgo.pir.impl.scan.PirScheduledScanRemoteWorker"),
    PRIVACY_CONFIG_DOWNLOAD("privacy_config_download", "com.duckduckgo.privacy.config.impl.workers.PrivacyConfigDownloadWorker"),
    PRIVACY_NOTIFICATION("privacy_notification", "com.duckduckgo.app.notification.PrivacyNotificationWorker"),
    REMOTE_MESSAGING_CONFIG_DOWNLOAD("remote_messaging_config_download", "com.duckduckgo.remote.messaging.impl.RemoteMessagingConfigDownloadWorker"),
    SCHEDULABLE_ERROR_NOTIFICATION("schedulable_error_notification", "com.duckduckgo.sync.impl.error.SchedulableErrorNotificationWorker"),
    SCRIPTLET_DOWNLOAD("scriptlet_download", "com.duckduckgo.adblocking.impl.ScriptletDownloadWorker"),
    SEGMENT_SKIP_DATASET("segment_skip_dataset", "com.duckduckgo.adblocking.impl.segmentskip.SegmentSkipDatasetWorker"),
    SUBSCRIPTION_EXPIRATION_REMINDER(
        "subscription_expiration_reminder",
        "com.duckduckgo.subscriptions.impl.notification.SubscriptionExpirationReminderWorker",
    ),
    SUBSCRIPTIONS_CHECK("subscriptions_check", "com.duckduckgo.subscriptions.impl.SubscriptionsCheckWorker"),
    SURVEY_AVAILABLE_NOTIFICATION("survey_available_notification", "com.duckduckgo.app.survey.notification.SurveyAvailableNotificationWorker"),
    SYNC_BACKGROUND("sync_background", "com.duckduckgo.sync.impl.triggers.SyncBackgroundWorker"),
    SYNC_DAILY_REPORTING("sync_daily_reporting", "com.duckduckgo.sync.impl.pixels.SyncDailyReportingWorker"),
    TOKEN_REFRESH("token_refresh", "com.duckduckgo.subscriptions.impl.auth.TokenRefreshWorker"),
    TRACKERS_DB_CLEANER("trackers_db_cleaner", "com.duckduckgo.app.privacy.cleanup.TrackersDbCleanerWorker"),
    VPN_FEATURE_REMOVER("vpn_feature_remover", "com.duckduckgo.mobile.android.vpn.feature.removal.VpnFeatureRemoverWorker"),
    VPN_HEARTBEAT_MONITOR("vpn_heartbeat_monitor", "com.duckduckgo.mobile.android.vpn.heartbeat.VpnServiceHeartbeatMonitorWorker"),
    VPN_REMINDER_NOTIFICATION("vpn_reminder_notification", "com.duckduckgo.mobile.android.vpn.service.VpnReminderNotificationWorker"),
    VPN_REMINDER_NOTIFICATION_SUBSCRIPTIONS(
        "vpn_reminder_notification_subscriptions",
        "com.duckduckgo.subscriptions.impl.notification.VpnReminderNotificationWorker",
    ),
    YOUTUBE_SHORTCUT_NOTIFICATION("youtube_shortcut_notification", "com.duckduckgo.app.notification.YouTubeShortcutNotificationWorker"),
    OTHER("other", null),
    UNKNOWN("unknown", null),
    ;

    companion object {
        private val byClassName = entries.mapNotNull { worker -> worker.className?.let { it to worker } }.toMap()

        fun fromTags(tags: Set<String>): JobWorker = tags.firstNotNullOfOrNull { byClassName[it] } ?: OTHER
    }
}
