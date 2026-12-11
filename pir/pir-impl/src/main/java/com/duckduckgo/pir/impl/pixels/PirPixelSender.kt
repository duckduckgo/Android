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

package com.duckduckgo.pir.impl.pixels

import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.networkprotection.api.NetworkProtectionState
import com.duckduckgo.pir.impl.PirRemoteFeatures
import com.duckduckgo.pir.impl.brokers.BrokerJsonUpdateFailureReason
import com.duckduckgo.pir.impl.common.PirGatedActionDelayProvider
import com.duckduckgo.pir.impl.models.RemovedProfileWithIdentifierFound.ChangedField
import com.duckduckgo.pir.impl.models.scheduling.JobRecord.OptOutJobRecord.OptOutJobStatus
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_APP_SETTINGS_CLICK
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_BG_STATS
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_BROKER_ACTION_FAILED
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_BROKER_CUSTOM_STATS_14DAY_CONFIRMED_OPTOUT
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_BROKER_CUSTOM_STATS_14DAY_UNCONFIRMED_OPTOUT
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_BROKER_CUSTOM_STATS_21DAY_CONFIRMED_OPTOUT
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_BROKER_CUSTOM_STATS_21DAY_UNCONFIRMED_OPTOUT
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_BROKER_CUSTOM_STATS_42DAY_CONFIRMED_OPTOUT
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_BROKER_CUSTOM_STATS_42DAY_UNCONFIRMED_OPTOUT
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_BROKER_CUSTOM_STATS_7DAY_CONFIRMED_OPTOUT
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_BROKER_CUSTOM_STATS_7DAY_UNCONFIRMED_OPTOUT
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_BROKER_CUSTOM_STATS_OPTOUT_PROFILE_REAPPEARED
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_BROKER_CUSTOM_STATS_OPTOUT_REMOVED_IDENTIFIER_FOUND
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_BROKER_CUSTOM_STATS_OPTOUT_SUBMIT_SUCCESSRATE
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_BUNDLE_BROKER_JSON_FAILURE
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_BUNDLE_BROKER_JSON_LOADED
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_CAN_RUN_PIR
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_CPU_USAGE
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_DASHBOARD_OPENED
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_DOWNLOAD_BROKER_JSON_FAILURE
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_DOWNLOAD_MAINCONFIG_BE_FAILURE
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_DOWNLOAD_MAINCONFIG_FAILURE
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_EMAIL_CONFIRMATION_ATTEMPT_FAILED
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_EMAIL_CONFIRMATION_ATTEMPT_START
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_EMAIL_CONFIRMATION_ATTEMPT_SUCCESS
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_EMAIL_CONFIRMATION_JOB_SUCCESS
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_EMAIL_CONFIRMATION_LINK_BE_ERROR
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_EMAIL_CONFIRMATION_LINK_RECEIVED
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_EMAIL_CONFIRMATION_MAX_RETRIES_EXCEEDED
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_EMAIL_CONFIRMATION_RUN_COMPLETED
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_EMAIL_CONFIRMATION_RUN_STARTED
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_ENGAGEMENT_DAU
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_ENGAGEMENT_MAU
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_ENGAGEMENT_WAU
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_FIRST_SCAN_STARTED
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_FOREGROUND_RUN_COMPLETED
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_FOREGROUND_RUN_LOW_MEMORY
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_FOREGROUND_RUN_STARTED
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_FOREGROUND_RUN_START_FAILED
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_FREEMIUM_MAINTENANCE_SCAN_SKIPPED
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_FREEMIUM_NOTIFICATION_OPENED_FIRST_SCAN_COMPLETE
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_FREEMIUM_NOTIFICATION_SENT_FIRST_SCAN_COMPLETE
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_FREEMIUM_SETTINGS_ENTRY_POINT_CLICKED
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_FREEMIUM_SETTINGS_ENTRY_POINT_IMPRESSION
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_FREEMIUM_UPSELL
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_INITIAL_SCAN_DURATION
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_INITIAL_SCAN_INCOMPLETE
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_INTERACTION_DAU
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_INTERACTION_MAU
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_INTERACTION_WAU
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_INTERNAL_SECURE_STORAGE_UNAVAILABLE
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_MANUAL_RESET
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_NOTIFICATION_PERMISSION_GRANTED
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_NOTIFICATION_PERMISSION_PROMPT_ACCEPTED
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_NOTIFICATION_PERMISSION_PROMPT_DISMISSED
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_NOTIFICATION_PERMISSION_PROMPT_SHOWN
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_NOTIFICATION_SENT_FIRST_SCAN_COMPLETE
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_OPTOUT_INVALID_EVENT
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_OPTOUT_STAGE_CAPTCHA_PARSE
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_OPTOUT_STAGE_CAPTCHA_SEND
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_OPTOUT_STAGE_CAPTCHA_SOLVE
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_OPTOUT_STAGE_CONDITION_FOUND
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_OPTOUT_STAGE_CONDITION_NOT_FOUND
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_OPTOUT_STAGE_EMAIL_GENERATE
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_OPTOUT_STAGE_EMAIL_GET_DATA
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_OPTOUT_STAGE_FILLFORM
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_OPTOUT_STAGE_FINISH
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_OPTOUT_STAGE_PENDING_EMAIL_CONFIRMATION
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_OPTOUT_STAGE_START
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_OPTOUT_STAGE_SUBMIT
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_OPTOUT_STAGE_VALIDATE
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_OPTOUT_SUBMIT_FAILURE
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_OPTOUT_SUBMIT_SUCCESS
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_SCAN_INVALID_EVENT
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_SCAN_RENDERER_GONE
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_SCAN_STAGE
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_SCAN_STAGE_EMAIL_GET_DATA
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_SCAN_STAGE_RESULT_ERROR
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_SCAN_STAGE_RESULT_MATCHES
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_SCAN_STAGE_RESULT_NO_MATCH
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_SCAN_STARTED
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_SCHEDULED_RUN_COMPLETED
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_SCHEDULED_RUN_SCHEDULED
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_SCHEDULED_RUN_STARTED
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_UPDATE_BROKER_FAILURE
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_UPDATE_BROKER_SUCCESS
import com.duckduckgo.pir.impl.pixels.PirPixel.PIR_WEEKLY_CHILD_ORPHANED_OPTOUTS
import com.duckduckgo.pir.impl.scheduling.PirExecutionType
import dev.zacsweers.metro.ContributesBinding
import logcat.logcat
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds

/**
 * Refer to personal_information_removal.json5 for definition of pixels in this class.
 */
interface PirPixelSender {
    /**
     * Emits a pixel to signal that a manually initiated scan has started.
     *
     * @param isPowerSavingEnabled - whether the device is currently in power saving mode
     * @param profileQueryCount - the number of profile queries used in the scan
     * @param brokerCount - the number of active brokers at the start of the scan
     * @param executionType - which manual flow triggered the scan (onboarding or profile edit)
     * @param notificationsPermissionGranted - whether notifications are enabled for the app
     * @param isFreeScan - whether the run is a free scan: scan-only mode for a user without a PIR subscription
     */
    suspend fun reportManualScanStarted(
        isPowerSavingEnabled: Boolean,
        profileQueryCount: Int,
        brokerCount: Int,
        executionType: PirExecutionType,
        notificationsPermissionGranted: Boolean,
        isFreeScan: Boolean,
    )

    /**
     * Emits a pixel to signal that a manually initiated scan has been completed.
     *
     * @param totalTimeInMillis - how long it took for the scan to complete
     * @param batteryOptimizationsEnabled - whether battery optimizations are enabled for the app
     * @param totalScanJobs - the number of scan jobs executed during the run
     * @param totalOptOutJobs - the number of opt-out jobs executed during the run
     * @param profileQueryCount - the number of profile queries used in the scan
     * @param brokerCount - the number of active brokers at the start of the scan
     * @param isPowerSavingEnabled - whether the device is currently in power saving mode
     * @param executionType - which manual flow triggered the scan (onboarding or profile edit)
     * @param notificationsPermissionGranted - whether notifications are enabled for the app
     * @param isFreeScan - whether the run is a free scan: scan-only mode for a user without a PIR subscription
     */
    suspend fun reportManualScanCompleted(
        totalTimeInMillis: Long,
        batteryOptimizationsEnabled: Boolean,
        totalScanJobs: Int,
        totalOptOutJobs: Int,
        profileQueryCount: Int,
        brokerCount: Int,
        isPowerSavingEnabled: Boolean,
        executionType: PirExecutionType,
        notificationsPermissionGranted: Boolean,
        isFreeScan: Boolean,
    )

    /**
     * Emits a pixel to signal that a manually initiated scan failed to start as foreground.
     */
    fun reportManualScanStartFailed()

    /**
     * Emits a pixel to signal that the foreground scan service is running low on memory.
     */
    fun reportManualScanLowMemory()

    /**
     * Emits a pixel to signal that the scheduled scan has been scheduled.
     */
    fun reportScheduledScanScheduled()

    /**
     * Emits a pixel to signal that s scheduled scan run has started.
     *
     * @param profileQueryCount - the number of profile queries used in the scan
     * @param brokerCount - the number of active brokers at the start of the scan
     * @param isFreeScan - whether the run is a free scan: scan-only mode for a user without a PIR subscription
     */
    fun reportScheduledScanStarted(
        profileQueryCount: Int,
        brokerCount: Int,
        isFreeScan: Boolean,
    )

    /**
     * Emits a pixel to signal that a scheduled scan run has been completed.
     *
     * @param totalTimeInMillis - how long it took for the scan to complete
     * @param totalScanJobs - the number of scan jobs executed during the run
     * @param totalOptOutJobs - the number of opt-out jobs executed during the run
     * @param profileQueryCount - the number of profile queries used in the scan
     * @param brokerCount - the number of active brokers at the start of the scan
     * @param isFreeScan - whether the run is a free scan: scan-only mode for a user without a PIR subscription
     */
    fun reportScheduledScanCompleted(
        totalTimeInMillis: Long,
        totalScanJobs: Int,
        totalOptOutJobs: Int,
        profileQueryCount: Int,
        brokerCount: Int,
        isFreeScan: Boolean,
    )

    /**
     * Emits a pixel to signal that an opt-out job for a specific extractedProfile has been successfully submitted.
     *
     * @param brokerUrl url of the Broker for which the opt-out is for
     * @param parent The parent data broker of the one this opt-out attempt targets
     * @param durationMs - Total duration of the opt-out attempt in milliseconds
     * @param optOutAttemptCount - The number of tries it took to submit successfully.
     * @param emailPattern - Email pattern used during submission, when available else null.
     */
    suspend fun reportOptOutSubmitted(
        brokerUrl: String,
        parent: String,
        durationMs: Long,
        optOutAttemptCount: Int,
        emailPattern: String?,
    )

    /**
     * Emits a pixel to signal that an opt-out job for a specific extractedProfile has been failed.
     *
     * @param brokerUrl url of the Broker for which the opt-out is for
     * @param parent The parent data broker of the one this opt-out attempt targets
     * @param brokerJsonVersion The version of the broker JSON file
     * @param durationMs - Total duration of the opt-out attempt in milliseconds
     * @param stage - The stage where the failure occurred
     * @param tries - The number of tries it took to submit successfully.
     * @param emailPattern - Email pattern used during submission, when available else null.
     * @param actionId - Predefined identifier of the broker action that failed
     * @param actionType - Type of action that failed
     */
    suspend fun reportOptOutFailed(
        brokerUrl: String,
        parent: String,
        brokerJsonVersion: String,
        durationMs: Long,
        stage: PirStage,
        tries: Int,
        emailPattern: String?,
        actionId: String,
        actionType: String,
    )

    /**
     * Sends a pixel when the CPU Usage threshold has been reached while executing
     * PIR related work.
     *
     * @param averageCpuUsagePercent - average CPU usage percent
     */
    fun sendCPUUsageAlert(averageCpuUsagePercent: Int)

    /**
     * Emits a pixel when the client received the email confirmation link provided by the BE.
     *
     * @param brokerUrl The URL of the data broker that this action was operating on
     * @param brokerVersion The version of the broker JSON file
     * @param linkAgeMs Time from when the link was received by the BE (returned in the response) to when it was fetched by the client.
     * Sent as an [EmailConfirmationLinkAgeBucket], never as the exact value.
     */
    fun reportEmailConfirmationLinkFetched(
        brokerUrl: String,
        brokerVersion: String,
        linkAgeMs: Long,
    )

    /**
     * Emits a pixel when the backend returns an unknown/error status while polling email data
     *
     * @param brokerUrl The URL of the data broker that this action was operating on
     * @param brokerVersion The version of the broker JSON file
     * @param status Backend item status (['unknown', 'error'])
     * @param errorCode Backend item error code (['server_error', 'extraction_error', 'request_error'])
     */
    fun reportEmailConfirmationLinkFetchBEError(
        brokerUrl: String,
        brokerVersion: String,
        status: String,
        errorCode: String,
    )

    /**
     * Emits a pixel when the opt-out form is submitted and the operation is awaiting email confirmation
     *
     * @param brokerUrl The URL of the data broker that this action was operating on
     * @param brokerVersion The version of the broker JSON file
     * @param actionId The ID of the action, to disambiguate between multiple actions in the same opt out attempt
     * @param durationMs The duration of the action execution in milliseconds
     * @param tries The number of tries it took for the action to complete
     */
    fun reportStagePendingEmailConfirmation(
        brokerUrl: String,
        brokerVersion: String,
        actionId: String,
        durationMs: Long,
        tries: Int,
    )

    /**
     * Emits a pixel when an email confirmation attempt is starting
     *
     * @param brokerUrl The URL of the data broker that this action was operating on
     * @param brokerVersion The version of the broker JSON file
     * @param attemptNumber The confirmation attempt number (1..3)
     * @param actionId The ID of the action, to disambiguate between multiple actions in the same opt out attempt
     */
    fun reportEmailConfirmationAttemptStart(
        brokerUrl: String,
        brokerVersion: String,
        attemptNumber: Int,
        actionId: String,
    )

    /**
     * Emits a pixel when an email confirmation attempt succeeds
     *
     * @param brokerUrl The URL of the data broker that this action was operating on
     * @param brokerVersion The version of the broker JSON file
     * @param attemptNumber The confirmation attempt number (1..3)
     * @param actionId The ID of the action, to disambiguate between multiple actions in the same opt out attempt
     * @param durationMs The duration of the attempt in milliseconds
     */
    suspend fun reportEmailConfirmationAttemptSuccess(
        brokerUrl: String,
        brokerVersion: String,
        attemptNumber: Int,
        actionId: String,
        durationMs: Long,
    )

    /**
     * Emits a pixel when an email confirmation attempt fails (non-final).
     *
     * @param brokerUrl The URL of the data broker that this action was operating on
     * @param brokerVersion The version of the broker JSON file
     * @param attemptNumber The confirmation attempt number (1..3)
     * @param actionId The ID of the action, to disambiguate between multiple actions in the same opt out attempt
     * @param durationMs The duration of the attempt in milliseconds
     */
    suspend fun reportEmailConfirmationAttemptFailed(
        brokerUrl: String,
        brokerVersion: String,
        attemptNumber: Int,
        actionId: String,
        durationMs: Long,
    )

    /**
     * Emits a pixel when the email confirmation job hits the maximum number of retries (final failure).
     *
     * @param brokerUrl The URL of the data broker that this action was operating on
     * @param brokerVersion The version of the broker JSON file
     * @param actionId The ID of the action, to disambiguate between multiple actions in the same opt out attempt
     */
    fun reportEmailConfirmationAttemptRetriesExceeded(
        brokerUrl: String,
        brokerVersion: String,
        actionId: String,
    )

    /**
     * Emits a pixel when the email confirmation job and everything else have been completely updated accordingly.
     *
     * @param brokerUrl The URL of the data broker that this action was operating on
     * @param brokerVersion The version of the broker JSON file
     */
    fun reportEmailConfirmationJobSuccess(
        brokerUrl: String,
        brokerVersion: String,
    )

    fun reportEmailConfirmationStarted()

    fun reportEmailConfirmationCompleted(
        totalTimeInMillis: Long,
        totalFetchAttempts: Int,
        totalEmailConfirmationJobs: Int,
    )

    /**
     * Emits a pixel to signal that PIR encrypted database is unavailable.
     */
    fun reportSecureStorageUnavailable()

    /**
     * Emits a pixel containing the opt-out submit success rate for a broker for the last 24 hours
     *
     * @param brokerUrl url of the Broker for which the opt-out submit rate is for
     * @param optOutSuccessRate opt out submit success rate for the past 24 hours
     */
    fun reportBrokerCustomStateOptOutSubmitRate(
        brokerUrl: String,
        optOutSuccessRate: Double,
    )

    /**
     * Emits a pixel when an opt-out has been confirmed within 7 days.
     */
    fun reportBrokerOptOutConfirmed7Days(brokerUrl: String)

    /**
     * Emits a pixel when an opt-out is unconfirmed within 7 days.
     */
    fun reportBrokerOptOutUnconfirmed7Days(brokerUrl: String)

    /**
     * Emits a pixel when an opt-out has been confirmed within 14 days.
     */
    fun reportBrokerOptOutConfirmed14Days(brokerUrl: String)

    /**
     * Emits a pixel when an opt-out is unconfirmed within 14 days.
     */
    fun reportBrokerOptOutUnconfirmed14Days(brokerUrl: String)

    /**
     * Emits a pixel when an opt-out has been confirmed within 21 days.
     */
    fun reportBrokerOptOutConfirmed21Days(brokerUrl: String)

    /**
     * Emits a pixel when an opt-out is unconfirmed within 21 days.
     */
    fun reportBrokerOptOutUnconfirmed21Days(brokerUrl: String)

    /**
     * Emits a pixel when an opt-out has been confirmed within 42 days.
     */
    fun reportBrokerOptOutConfirmed42Days(brokerUrl: String)

    /**
     * Emits a pixel when an opt-out is unconfirmed within 42 days.
     */
    fun reportBrokerOptOutUnconfirmed42Days(brokerUrl: String)

    /**
     * Fired when a previously-removed profile reappears in a later scan, causing its opt-out job
     * record to be reverted from REMOVED back to REQUESTED.
     */
    fun reportBrokerOptOutProfileReappeared(brokerUrl: String)

    /**
     * Fired when a stored profile is marked removed although the same scan found a profile with the same
     * identifier, so only its name or profile URL changed.
     *
     * @param brokerUrl The url of the broker where the profile was found.
     * @param changedField Which part of the match key no longer matched.
     * @param previousStatus Status of the opt-out job before it was marked removed.
     */
    fun reportBrokerOptOutRemovedWithIdentifierFound(
        brokerUrl: String,
        changedField: ChangedField,
        previousStatus: OptOutJobStatus,
    )

    /**
     * Emits a daily pixel to report that the user is eligible to run PIR.
     */
    fun reportCanRunPir()

    /**
     * Emits a pixel to report Daily Active Users for PIR.
     *
     * @param isAuthenticated whether the user holds an active subscription that includes PIR, see [com.duckduckgo.pir.impl.PirUserUtils.hasPirSubscription]
     */
    fun reportDAU(isAuthenticated: Boolean)

    /**
     * Emits a pixel to report Weekly Active Users for PIR.
     *
     * @param isAuthenticated whether the user holds an active subscription that includes PIR, see [com.duckduckgo.pir.impl.PirUserUtils.hasPirSubscription]
     */
    fun reportWAU(isAuthenticated: Boolean)

    /**
     * Emits a pixel to report Monthly Active Users for PIR.
     *
     * @param isAuthenticated whether the user holds an active subscription that includes PIR, see [com.duckduckgo.pir.impl.PirUserUtils.hasPirSubscription]
     */
    fun reportMAU(isAuthenticated: Boolean)

    /**
     * Emits a pixel to report user-interacted Daily Active Users for PIR (the PIR dashboard was presented).
     *
     * @param isAuthenticated whether the user holds an active subscription that includes PIR, see [com.duckduckgo.pir.impl.PirUserUtils.hasPirSubscription]
     */
    fun reportInteractionDAU(isAuthenticated: Boolean)

    /**
     * Emits a pixel to report user-interacted Weekly Active Users for PIR (the PIR dashboard was presented).
     *
     * @param isAuthenticated whether the user holds an active subscription that includes PIR, see [com.duckduckgo.pir.impl.PirUserUtils.hasPirSubscription]
     */
    fun reportInteractionWAU(isAuthenticated: Boolean)

    /**
     * Emits a pixel to report user-interacted Monthly Active Users for PIR (the PIR dashboard was presented).
     *
     * @param isAuthenticated whether the user holds an active subscription that includes PIR, see [com.duckduckgo.pir.impl.PirUserUtils.hasPirSubscription]
     */
    fun reportInteractionMAU(isAuthenticated: Boolean)

    /**
     * Emits a unique pixel (once per install) when the user starts their first PIR scan.
     *
     * @param isAuthenticated whether the scan runs under a subscription that includes PIR rather than as a free scan
     */
    fun reportFirstScanStarted(isAuthenticated: Boolean)

    /**
     * Emits a pixel to report weekly data on orphaned opt-out records on child data brokers that don't have matching profiles on their parent broker.
     *
     * @param brokerUrl The URL of the child data broker site
     * @param childParentRecordDifference (child extracted profile count) - (parent extracted profile count)
     * @param orphanedRecordsCount The Number of child profiles with no parent match
     */
    fun reportWeeklyChildOrphanedOptOuts(
        brokerUrl: String,
        childParentRecordDifference: Int,
        orphanedRecordsCount: Int,
    )

    fun reportScanStarted(
        brokerUrl: String,
        isFreeScan: Boolean,
    )

    fun reportScanStage(
        brokerUrl: String,
        brokerVersion: String,
        tries: Int,
        parentUrl: String,
        actionId: String,
        actionType: String,
        isFreeScan: Boolean,
    )

    fun reportScanStageEmailGetData(
        brokerUrl: String,
        parentUrl: String,
        brokerVersion: String,
        durationMs: Long,
        tries: Int,
        actionId: String,
    )

    suspend fun reportScanMatches(
        brokerUrl: String,
        totalMatches: Int,
        durationMs: Long,
        inManualStarted: Boolean,
        parentUrl: String,
        isFreeScan: Boolean,
    )

    suspend fun reportScanNoMatch(
        brokerUrl: String,
        brokerVersion: String,
        durationMs: Long,
        inManualStarted: Boolean,
        parentUrl: String,
        actionId: String,
        actionType: String,
        isFreeScan: Boolean,
    )

    suspend fun reportScanError(
        brokerUrl: String,
        brokerVersion: String,
        durationMs: Long,
        errorCategory: String,
        errorDetails: String,
        inManualStarted: Boolean,
        parentUrl: String,
        actionId: String,
        actionType: String,
        isFreeScan: Boolean,
    )

    fun reportOptOutStageStart(
        brokerUrl: String,
        parentUrl: String,
    )

    fun reportOptOutStageEmailGenerate(
        brokerUrl: String,
        parentUrl: String,
        brokerVersion: String,
        durationMs: Long,
        tries: Int,
        actionId: String,
    )

    fun reportOptOutStageEmailGetData(
        brokerUrl: String,
        parentUrl: String,
        brokerVersion: String,
        durationMs: Long,
        tries: Int,
        actionId: String,
    )

    fun reportOptOutStageCaptchaParse(
        brokerUrl: String,
        parentUrl: String,
        brokerVersion: String,
        durationMs: Long,
        tries: Int,
        actionId: String,
    )

    fun reportOptOutStageCaptchaSend(
        brokerUrl: String,
        parentUrl: String,
        brokerVersion: String,
        durationMs: Long,
        tries: Int,
        actionId: String,
    )

    fun reportOptOutStageCaptchaSolve(
        brokerUrl: String,
        parentUrl: String,
        brokerVersion: String,
        durationMs: Long,
        tries: Int,
        actionId: String,
    )

    fun reportOptOutStageSubmit(
        brokerUrl: String,
        parentUrl: String,
        brokerVersion: String,
        durationMs: Long,
        tries: Int,
        actionId: String,
    )

    fun reportOptOutStageValidate(
        brokerUrl: String,
        parentUrl: String,
        brokerVersion: String,
        durationMs: Long,
        tries: Int,
        actionId: String,
    )

    fun reportOptOutStageFillForm(
        brokerUrl: String,
        parentUrl: String,
        brokerVersion: String,
        durationMs: Long,
        tries: Int,
        actionId: String,
    )

    fun reportOptOutConditionFound(
        brokerUrl: String,
        parentUrl: String,
        brokerVersion: String,
        durationMs: Long,
        tries: Int,
        actionId: String,
    )

    fun reportOptOutConditionNotFound(
        brokerUrl: String,
        parentUrl: String,
        brokerVersion: String,
        durationMs: Long,
        tries: Int,
        actionId: String,
    )

    fun reportOptOutStageFinish(
        brokerUrl: String,
        parentUrl: String,
        durationMs: Long,
    )

    /**
     * @param isFreeScan whether the user has no PIR subscription
     */
    fun reportUpdateBrokerJsonSuccess(
        brokerJsonFileName: String,
        removedAtMs: Long,
        isFreeScan: Boolean?,
    )

    /**
     * @param isFreeScan whether the user has no PIR subscription
     * @param reason why the broker JSON was not stored
     */
    fun reportUpdateBrokerJsonFailure(
        brokerJsonFileName: String,
        removedAtMs: Long,
        isFreeScan: Boolean?,
        reason: BrokerJsonUpdateFailureReason,
    )

    suspend fun reportDownloadMainConfigBEFailure(
        errorCode: String,
    )

    suspend fun reportDownloadMainConfigFailure(
        message: String,
    )

    suspend fun reportDownloadBrokerJsonFailure(
        message: String,
    )

    suspend fun reportBundleBrokerJsonLoaded()

    fun reportBundleBrokerJsonFailure(
        message: String,
    )

    fun reportBrokerActionFailure(
        brokerUrl: String,
        brokerVersion: String,
        parentUrl: String,
        actionId: String,
        errorMessage: String,
        stepType: String,
        isFreeScan: Boolean,
    )

    fun reportFreemiumUpsell()

    fun reportFreemiumMaintenanceScanSkipped()

    /**
     * Emits a count and a daily pixel every time the PIR dashboard is presented.
     *
     * @param isAuthenticated whether the user holds an active subscription that includes PIR, see [com.duckduckgo.pir.impl.PirUserUtils.hasPirSubscription]
     */
    fun reportDashboardOpened(isAuthenticated: Boolean)

    fun reportInitialScanIncomplete()

    suspend fun reportInitialScanDuration(
        durationMs: Long,
        profileQueryCount: Int,
        isPowerSavingEnabled: Boolean,
        batteryOptimizationsEnabled: Boolean,
        brokerCount: Int,
        executionType: PirExecutionType,
        notificationsPermissionGranted: Boolean,
        isFreeScan: Boolean,
    )

    fun reportBackgroundScanStats(
        scanFrequencyWithinThreshold: Boolean,
    )

    fun reportScanInvalidEvent(
        brokerUrl: String,
        brokerVersion: String,
    )

    fun reportOptOutInvalidEvent(
        brokerUrl: String,
        brokerVersion: String,
    )

    fun reportUserReset()

    fun reportRendererGone(
        executionType: PirExecutionType,
        didCrash: Boolean,
    )

    fun reportFreemiumSettingsEntryPointImpression(ctaState: PirFreemiumCtaState)

    fun reportFreemiumSettingsEntryPointClicked(ctaState: PirFreemiumCtaState)

    fun reportAppSettingsClick()

    fun reportFreemiumScanCompleteNotificationSent()

    fun reportFreemiumScanCompleteNotificationOpened()

    fun reportScanCompleteNotificationSent()

    fun reportNotificationPermissionPromptShown(promptType: PirNotificationPromptType)

    fun reportNotificationPermissionPromptAccepted(promptType: PirNotificationPromptType)

    fun reportNotificationPermissionPromptDismissed(promptType: PirNotificationPromptType)

    fun reportNotificationPermissionGranted(promptType: PirNotificationPromptType)
}

@ContributesBinding(AppScope::class)
class RealPirPixelSender @Inject constructor(
    private val pixelSender: Pixel,
    private val networkProtectionState: NetworkProtectionState,
    private val pirRemoteFeatures: PirRemoteFeatures,
    private val gatedActionDelayProvider: PirGatedActionDelayProvider,
) : PirPixelSender {
    override suspend fun reportManualScanStarted(
        isPowerSavingEnabled: Boolean,
        profileQueryCount: Int,
        brokerCount: Int,
        executionType: PirExecutionType,
        notificationsPermissionGranted: Boolean,
        isFreeScan: Boolean,
    ) {
        val params = mapOf(
            PARAM_KEY_POWER_SAVING to isPowerSavingEnabled.toString(),
            PARAM_KEY_PROFILE_QUERY_COUNT to profileQueryCount.toString(),
            PARAM_KEY_BROKER_COUNT to brokerCount.toString(),
            PARAM_KEY_VPN_STATE to networkProtectionState.safeIsVpnRunning().toVpnConnectionState(),
            PARAM_KEY_SCAN_TRIGGER to executionType.toScanTriggerParam(),
            PARAM_KEY_NOTIFICATIONS_PERMISSION to notificationsPermissionGranted.toString(),
            PARAM_KEY_FREE_SCAN to isFreeScan.toString(),
        )
        fire(PIR_FOREGROUND_RUN_STARTED, params)
    }

    override suspend fun reportManualScanCompleted(
        totalTimeInMillis: Long,
        batteryOptimizationsEnabled: Boolean,
        totalScanJobs: Int,
        totalOptOutJobs: Int,
        profileQueryCount: Int,
        brokerCount: Int,
        isPowerSavingEnabled: Boolean,
        executionType: PirExecutionType,
        notificationsPermissionGranted: Boolean,
        isFreeScan: Boolean,
    ) {
        val params = mapOf(
            PARAM_KEY_TOTAL_TIME to totalTimeInMillis.toString(),
            PARAM_KEY_BATTERY_OPTIMIZATIONS to batteryOptimizationsEnabled.toString(),
            PARAM_KEY_TOTAL_SCAN to totalScanJobs.toString(),
            PARAM_KEY_TOTAL_OPTOUT to totalOptOutJobs.toString(),
            PARAM_KEY_PROFILE_QUERY_COUNT to profileQueryCount.toString(),
            PARAM_KEY_BROKER_COUNT to brokerCount.toString(),
            PARAM_KEY_POWER_SAVING to isPowerSavingEnabled.toString(),
            PARAM_KEY_VPN_STATE to networkProtectionState.safeIsVpnRunning().toVpnConnectionState(),
            PARAM_KEY_SCAN_TRIGGER to executionType.toScanTriggerParam(),
            PARAM_KEY_NOTIFICATIONS_PERMISSION to notificationsPermissionGranted.toString(),
            PARAM_KEY_FREE_SCAN to isFreeScan.toString(),
        )
        fire(PIR_FOREGROUND_RUN_COMPLETED, params)
    }

    override fun reportManualScanStartFailed() {
        enqueueFire(PIR_FOREGROUND_RUN_START_FAILED)
    }

    override fun reportManualScanLowMemory() {
        enqueueFire(PIR_FOREGROUND_RUN_LOW_MEMORY)
    }

    override fun reportScheduledScanScheduled() {
        fire(PIR_SCHEDULED_RUN_SCHEDULED)
    }

    override fun reportScheduledScanStarted(
        profileQueryCount: Int,
        brokerCount: Int,
        isFreeScan: Boolean,
    ) {
        val params = mapOf(
            PARAM_KEY_PROFILE_QUERY_COUNT to profileQueryCount.toString(),
            PARAM_KEY_BROKER_COUNT to brokerCount.toString(),
            PARAM_KEY_FREE_SCAN to isFreeScan.toString(),
        )
        fire(PIR_SCHEDULED_RUN_STARTED, params)
    }

    override fun reportScheduledScanCompleted(
        totalTimeInMillis: Long,
        totalScanJobs: Int,
        totalOptOutJobs: Int,
        profileQueryCount: Int,
        brokerCount: Int,
        isFreeScan: Boolean,
    ) {
        val params = mapOf(
            PARAM_KEY_TOTAL_TIME to totalTimeInMillis.toString(),
            PARAM_KEY_TOTAL_SCAN to totalScanJobs.toString(),
            PARAM_KEY_TOTAL_OPTOUT to totalOptOutJobs.toString(),
            PARAM_KEY_PROFILE_QUERY_COUNT to profileQueryCount.toString(),
            PARAM_KEY_BROKER_COUNT to brokerCount.toString(),
            PARAM_KEY_FREE_SCAN to isFreeScan.toString(),
        )
        fire(PIR_SCHEDULED_RUN_COMPLETED, params)
    }

    override suspend fun reportOptOutSubmitted(
        brokerUrl: String,
        parent: String,
        durationMs: Long,
        optOutAttemptCount: Int,
        emailPattern: String?,
    ) {
        val params = mapOf(
            PARAM_KEY_BROKER to brokerUrl,
            PARAM_KEY_PARENT to parent,
            PARAM_DURATION to durationMs.toString(),
            PARAM_TRIES to optOutAttemptCount.toString(),
            PARAM_KEY_PATTERN to (emailPattern ?: ""),
            PARAM_KEY_VPN_STATE to networkProtectionState.safeIsVpnRunning().toVpnConnectionState(),
            PARAM_KEY_TRACKER_BLOCKING to trackerBlockingState(),
            PARAM_KEY_GATED_ACTION_DELAY to gatedActionDelayProvider.getGatedActionDelayMs().toString(),
        )
        fire(PIR_OPTOUT_SUBMIT_SUCCESS, params)
    }

    override suspend fun reportOptOutFailed(
        brokerUrl: String,
        parent: String,
        brokerJsonVersion: String,
        durationMs: Long,
        stage: PirStage,
        tries: Int,
        emailPattern: String?,
        actionId: String,
        actionType: String,
    ) {
        val params = mapOf(
            PARAM_KEY_BROKER to brokerUrl,
            PARAM_KEY_PARENT to parent,
            PARAM_BROKER_VERSION to brokerJsonVersion,
            PARAM_DURATION to durationMs.toString(),
            PARAM_KEY_STAGE to stage.stageName,
            PARAM_TRIES to tries.toString(),
            PARAM_KEY_PATTERN to (emailPattern ?: ""),
            PARAM_ACTION_ID to actionId,
            PARAM_KEY_ACTION_TYPE to actionType,
            PARAM_KEY_VPN_STATE to networkProtectionState.safeIsVpnRunning().toVpnConnectionState(),
            PARAM_KEY_TRACKER_BLOCKING to trackerBlockingState(),
            PARAM_KEY_GATED_ACTION_DELAY to gatedActionDelayProvider.getGatedActionDelayMs().toString(),
        )

        fire(PIR_OPTOUT_SUBMIT_FAILURE, params)
    }

    override fun sendCPUUsageAlert(averageCpuUsagePercent: Int) {
        val params = mapOf(
            PARAM_KEY_CPU_USAGE to averageCpuUsagePercent.toString(),
        )
        fire(PIR_CPU_USAGE, params)
    }

    override fun reportEmailConfirmationLinkFetched(
        brokerUrl: String,
        brokerVersion: String,
        linkAgeMs: Long,
    ) {
        val params = mapOf(
            PARAM_KEY_BROKER to brokerUrl,
            PARAM_BROKER_VERSION to brokerVersion,
            PARAM_LINK_AGE_BUCKET to EmailConfirmationLinkAgeBucket.fromLinkAge(linkAgeMs.milliseconds).pixelValue,
        )
        fire(PIR_EMAIL_CONFIRMATION_LINK_RECEIVED, params)
    }

    override fun reportEmailConfirmationLinkFetchBEError(
        brokerUrl: String,
        brokerVersion: String,
        status: String,
        errorCode: String,
    ) {
        val params = mapOf(
            PARAM_KEY_BROKER to brokerUrl,
            PARAM_BROKER_VERSION to brokerVersion,
            PARAM_STATUS to status,
            PARAM_ERROR_CODE to errorCode,
        )
        fire(PIR_EMAIL_CONFIRMATION_LINK_BE_ERROR, params)
    }

    override fun reportStagePendingEmailConfirmation(
        brokerUrl: String,
        brokerVersion: String,
        actionId: String,
        durationMs: Long,
        tries: Int,
    ) {
        val params = mapOf(
            PARAM_KEY_BROKER to brokerUrl,
            PARAM_BROKER_VERSION to brokerVersion,
            PARAM_ACTION_ID to actionId,
            PARAM_DURATION to durationMs.toString(),
            PARAM_TRIES to tries.toString(),
        )
        fire(PIR_OPTOUT_STAGE_PENDING_EMAIL_CONFIRMATION, params)
    }

    override fun reportEmailConfirmationAttemptStart(
        brokerUrl: String,
        brokerVersion: String,
        attemptNumber: Int,
        actionId: String,
    ) {
        val params = mapOf(
            PARAM_KEY_BROKER to brokerUrl,
            PARAM_BROKER_VERSION to brokerVersion,
            PARAM_ATTEMPT_NUMBER to attemptNumber.toString(),
            PARAM_ACTION_ID to actionId,
        )
        fire(PIR_EMAIL_CONFIRMATION_ATTEMPT_START, params)
    }

    override suspend fun reportEmailConfirmationAttemptSuccess(
        brokerUrl: String,
        brokerVersion: String,
        attemptNumber: Int,
        actionId: String,
        durationMs: Long,
    ) {
        val params = mapOf(
            PARAM_KEY_BROKER to brokerUrl,
            PARAM_BROKER_VERSION to brokerVersion,
            PARAM_ATTEMPT_NUMBER to attemptNumber.toString(),
            PARAM_ACTION_ID to actionId,
            PARAM_DURATION to durationMs.toString(),
            PARAM_KEY_TRACKER_BLOCKING to trackerBlockingState(),
            PARAM_KEY_GATED_ACTION_DELAY to gatedActionDelayProvider.getGatedActionDelayMs().toString(),
        )
        fire(PIR_EMAIL_CONFIRMATION_ATTEMPT_SUCCESS, params)
    }

    override suspend fun reportEmailConfirmationAttemptFailed(
        brokerUrl: String,
        brokerVersion: String,
        attemptNumber: Int,
        actionId: String,
        durationMs: Long,
    ) {
        val params = mapOf(
            PARAM_KEY_BROKER to brokerUrl,
            PARAM_BROKER_VERSION to brokerVersion,
            PARAM_ATTEMPT_NUMBER to attemptNumber.toString(),
            PARAM_ACTION_ID to actionId,
            PARAM_DURATION to durationMs.toString(),
            PARAM_KEY_TRACKER_BLOCKING to trackerBlockingState(),
            PARAM_KEY_GATED_ACTION_DELAY to gatedActionDelayProvider.getGatedActionDelayMs().toString(),
        )
        fire(PIR_EMAIL_CONFIRMATION_ATTEMPT_FAILED, params)
    }

    override fun reportEmailConfirmationAttemptRetriesExceeded(
        brokerUrl: String,
        brokerVersion: String,
        actionId: String,
    ) {
        val params = mapOf(
            PARAM_KEY_BROKER to brokerUrl,
            PARAM_BROKER_VERSION to brokerVersion,
            PARAM_ACTION_ID to actionId,
            PARAM_KEY_TRACKER_BLOCKING to trackerBlockingState(),
        )
        fire(PIR_EMAIL_CONFIRMATION_MAX_RETRIES_EXCEEDED, params)
    }

    override fun reportEmailConfirmationJobSuccess(
        brokerUrl: String,
        brokerVersion: String,
    ) {
        val params = mapOf(
            PARAM_KEY_BROKER to brokerUrl,
            PARAM_BROKER_VERSION to brokerVersion,
            PARAM_KEY_TRACKER_BLOCKING to trackerBlockingState(),
        )
        fire(PIR_EMAIL_CONFIRMATION_JOB_SUCCESS, params)
    }

    override fun reportEmailConfirmationStarted() {
        fire(PIR_EMAIL_CONFIRMATION_RUN_STARTED)
    }

    override fun reportEmailConfirmationCompleted(
        totalTimeInMillis: Long,
        totalFetchAttempts: Int,
        totalEmailConfirmationJobs: Int,
    ) {
        val params = mapOf(
            PARAM_KEY_TOTAL_TIME to totalTimeInMillis.toString(),
            PARAM_TOTAL_FETCH to totalFetchAttempts.toString(),
            PARAM_TOTAL_EMAIL_CONFIRMATION to totalEmailConfirmationJobs.toString(),
        )
        fire(PIR_EMAIL_CONFIRMATION_RUN_COMPLETED, params)
    }

    override fun reportSecureStorageUnavailable() {
        fire(PIR_INTERNAL_SECURE_STORAGE_UNAVAILABLE)
    }

    override fun reportBrokerCustomStateOptOutSubmitRate(
        brokerUrl: String,
        optOutSuccessRate: Double,
    ) {
        val params = mapOf(
            PARAM_KEY_BROKER to brokerUrl,
            PARAM_KEY_OPTOUT_SUBMIT_SUCCESS_RATE to optOutSuccessRate.toString(),
        )

        enqueueFire(PIR_BROKER_CUSTOM_STATS_OPTOUT_SUBMIT_SUCCESSRATE, params)
    }

    override fun reportBrokerOptOutConfirmed7Days(brokerUrl: String) {
        val params = mapOf(
            PARAM_KEY_BROKER to brokerUrl,
        )

        enqueueFire(PIR_BROKER_CUSTOM_STATS_7DAY_CONFIRMED_OPTOUT, params)
    }

    override fun reportBrokerOptOutUnconfirmed7Days(brokerUrl: String) {
        val params = mapOf(
            PARAM_KEY_BROKER to brokerUrl,
        )

        enqueueFire(PIR_BROKER_CUSTOM_STATS_7DAY_UNCONFIRMED_OPTOUT, params)
    }

    override fun reportBrokerOptOutConfirmed14Days(brokerUrl: String) {
        val params = mapOf(
            PARAM_KEY_BROKER to brokerUrl,
        )

        enqueueFire(PIR_BROKER_CUSTOM_STATS_14DAY_CONFIRMED_OPTOUT, params)
    }

    override fun reportBrokerOptOutUnconfirmed14Days(brokerUrl: String) {
        val params = mapOf(
            PARAM_KEY_BROKER to brokerUrl,
        )

        enqueueFire(PIR_BROKER_CUSTOM_STATS_14DAY_UNCONFIRMED_OPTOUT, params)
    }

    override fun reportBrokerOptOutConfirmed21Days(brokerUrl: String) {
        val params = mapOf(
            PARAM_KEY_BROKER to brokerUrl,
        )

        enqueueFire(PIR_BROKER_CUSTOM_STATS_21DAY_CONFIRMED_OPTOUT, params)
    }

    override fun reportBrokerOptOutUnconfirmed21Days(brokerUrl: String) {
        val params = mapOf(
            PARAM_KEY_BROKER to brokerUrl,
        )

        enqueueFire(PIR_BROKER_CUSTOM_STATS_21DAY_UNCONFIRMED_OPTOUT, params)
    }

    override fun reportBrokerOptOutConfirmed42Days(brokerUrl: String) {
        val params = mapOf(
            PARAM_KEY_BROKER to brokerUrl,
        )

        enqueueFire(PIR_BROKER_CUSTOM_STATS_42DAY_CONFIRMED_OPTOUT, params)
    }

    override fun reportBrokerOptOutUnconfirmed42Days(brokerUrl: String) {
        val params = mapOf(
            PARAM_KEY_BROKER to brokerUrl,
        )

        enqueueFire(PIR_BROKER_CUSTOM_STATS_42DAY_UNCONFIRMED_OPTOUT, params)
    }

    override fun reportBrokerOptOutProfileReappeared(brokerUrl: String) {
        val params = mapOf(
            PARAM_KEY_BROKER to brokerUrl,
        )

        enqueueFire(PIR_BROKER_CUSTOM_STATS_OPTOUT_PROFILE_REAPPEARED, params)
    }

    override fun reportBrokerOptOutRemovedWithIdentifierFound(
        brokerUrl: String,
        changedField: ChangedField,
        previousStatus: OptOutJobStatus,
    ) {
        val params = mapOf(
            PARAM_KEY_BROKER to brokerUrl,
            PARAM_KEY_CHANGED_FIELD to changedField.toChangedFieldParam(),
            PARAM_KEY_OPTOUT_STATUS to previousStatus.toOptOutStatusParam(),
        )

        enqueueFire(PIR_BROKER_CUSTOM_STATS_OPTOUT_REMOVED_IDENTIFIER_FOUND, params)
    }

    override fun reportCanRunPir() {
        enqueueFire(PIR_CAN_RUN_PIR)
    }

    override fun reportDAU(isAuthenticated: Boolean) {
        enqueueFire(PIR_ENGAGEMENT_DAU, usageParams(isAuthenticated))
    }

    override fun reportWAU(isAuthenticated: Boolean) {
        enqueueFire(PIR_ENGAGEMENT_WAU, usageParams(isAuthenticated))
    }

    override fun reportMAU(isAuthenticated: Boolean) {
        enqueueFire(PIR_ENGAGEMENT_MAU, usageParams(isAuthenticated))
    }

    override fun reportInteractionDAU(isAuthenticated: Boolean) {
        enqueueFire(PIR_INTERACTION_DAU, usageParams(isAuthenticated))
    }

    override fun reportInteractionWAU(isAuthenticated: Boolean) {
        enqueueFire(PIR_INTERACTION_WAU, usageParams(isAuthenticated))
    }

    override fun reportInteractionMAU(isAuthenticated: Boolean) {
        enqueueFire(PIR_INTERACTION_MAU, usageParams(isAuthenticated))
    }

    override fun reportFirstScanStarted(isAuthenticated: Boolean) {
        enqueueFire(PIR_FIRST_SCAN_STARTED, usageParams(isAuthenticated))
    }

    override fun reportWeeklyChildOrphanedOptOuts(
        brokerUrl: String,
        childParentRecordDifference: Int,
        orphanedRecordsCount: Int,
    ) {
        val params = mapOf(
            PARAM_KEY_BROKER to brokerUrl,
            PARAM_KEY_ORPHANED_DIFF to childParentRecordDifference.toString(),
            PARAM_KEY_ORPHANED_COUNT to orphanedRecordsCount.toString(),
        )

        enqueueFire(PIR_WEEKLY_CHILD_ORPHANED_OPTOUTS, params)
    }

    override fun reportScanStarted(
        brokerUrl: String,
        isFreeScan: Boolean,
    ) {
        val params = mapOf(
            PARAM_KEY_BROKER to brokerUrl,
            PARAM_KEY_FREE_SCAN to isFreeScan.toString(),
        )

        fire(PIR_SCAN_STARTED, params)
    }

    override fun reportScanStage(
        brokerUrl: String,
        brokerVersion: String,
        tries: Int,
        parentUrl: String,
        actionId: String,
        actionType: String,
        isFreeScan: Boolean,
    ) {
        val params = mapOf(
            PARAM_KEY_BROKER to brokerUrl,
            PARAM_BROKER_VERSION to brokerVersion,
            PARAM_TRIES to tries.toString(),
            PARAM_KEY_PARENT to parentUrl,
            PARAM_ACTION_ID to actionId,
            PARAM_KEY_ACTION_TYPE to actionType,
            PARAM_KEY_FREE_SCAN to isFreeScan.toString(),
        )

        fire(PIR_SCAN_STAGE, params)
    }

    override fun reportScanStageEmailGetData(
        brokerUrl: String,
        parentUrl: String,
        brokerVersion: String,
        durationMs: Long,
        tries: Int,
        actionId: String,
    ) {
        fire(
            PIR_SCAN_STAGE_EMAIL_GET_DATA,
            getFullStageParams(
                brokerUrl = brokerUrl,
                parentUrl = parentUrl,
                brokerVersion = brokerVersion,
                durationMs = durationMs,
                tries = tries,
                actionId = actionId,
            ),
        )
    }

    override suspend fun reportScanMatches(
        brokerUrl: String,
        totalMatches: Int,
        durationMs: Long,
        inManualStarted: Boolean,
        parentUrl: String,
        isFreeScan: Boolean,
    ) {
        val params = mapOf(
            PARAM_KEY_BROKER to brokerUrl,
            PARAM_KEY_MATCHES_COUNT to totalMatches.toString(),
            PARAM_DURATION to durationMs.toString(),
            PARAM_KEY_PARENT to parentUrl,
            PARAM_KEY_MANUAL_STARTED to inManualStarted.toString(),
            PARAM_KEY_PARENT to parentUrl,
            PARAM_KEY_VPN_STATE to networkProtectionState.safeIsVpnRunning().toVpnConnectionState(),
            PARAM_KEY_TRACKER_BLOCKING to trackerBlockingState(),
            PARAM_KEY_GATED_ACTION_DELAY to gatedActionDelayProvider.getGatedActionDelayMs().toString(),
        ) + usageParams(isAuthenticated = !isFreeScan)

        fire(PIR_SCAN_STAGE_RESULT_MATCHES, params)
    }

    override suspend fun reportScanNoMatch(
        brokerUrl: String,
        brokerVersion: String,
        durationMs: Long,
        inManualStarted: Boolean,
        parentUrl: String,
        actionId: String,
        actionType: String,
        isFreeScan: Boolean,
    ) {
        val params = mapOf(
            PARAM_KEY_BROKER to brokerUrl,
            PARAM_BROKER_VERSION to brokerVersion,
            PARAM_DURATION to durationMs.toString(),
            PARAM_KEY_MANUAL_STARTED to inManualStarted.toString(),
            PARAM_KEY_PARENT to parentUrl,
            PARAM_ACTION_ID to actionId,
            PARAM_KEY_ACTION_TYPE to actionType,
            PARAM_KEY_VPN_STATE to networkProtectionState.safeIsVpnRunning().toVpnConnectionState(),
            PARAM_KEY_TRACKER_BLOCKING to trackerBlockingState(),
            PARAM_KEY_GATED_ACTION_DELAY to gatedActionDelayProvider.getGatedActionDelayMs().toString(),
        ) + usageParams(isAuthenticated = !isFreeScan)

        fire(PIR_SCAN_STAGE_RESULT_NO_MATCH, params)
    }

    override suspend fun reportScanError(
        brokerUrl: String,
        brokerVersion: String,
        durationMs: Long,
        errorCategory: String,
        errorDetails: String,
        inManualStarted: Boolean,
        parentUrl: String,
        actionId: String,
        actionType: String,
        isFreeScan: Boolean,
    ) {
        val params = mapOf(
            PARAM_KEY_BROKER to brokerUrl,
            PARAM_BROKER_VERSION to brokerVersion,
            PARAM_DURATION to durationMs.toString(),
            PARAM_KEY_ERROR_CATEGORY to errorCategory,
            PARAM_KEY_ERROR_DETAILS to errorDetails,
            PARAM_KEY_MANUAL_STARTED to inManualStarted.toString(),
            PARAM_KEY_PARENT to parentUrl,
            PARAM_ACTION_ID to actionId,
            PARAM_KEY_ACTION_TYPE to actionType,
            PARAM_KEY_VPN_STATE to networkProtectionState.safeIsVpnRunning().toVpnConnectionState(),
            PARAM_KEY_TRACKER_BLOCKING to trackerBlockingState(),
            PARAM_KEY_GATED_ACTION_DELAY to gatedActionDelayProvider.getGatedActionDelayMs().toString(),
        ) + usageParams(isAuthenticated = !isFreeScan)

        fire(PIR_SCAN_STAGE_RESULT_ERROR, params)
    }

    override fun reportOptOutStageStart(
        brokerUrl: String,
        parentUrl: String,
    ) {
        val defaultParams = mutableMapOf(
            PARAM_KEY_BROKER to brokerUrl,
            PARAM_KEY_PARENT to parentUrl,
        )

        fire(PIR_OPTOUT_STAGE_START, defaultParams)
    }

    override fun reportOptOutStageEmailGenerate(
        brokerUrl: String,
        parentUrl: String,
        brokerVersion: String,
        durationMs: Long,
        tries: Int,
        actionId: String,
    ) {
        fire(
            PIR_OPTOUT_STAGE_EMAIL_GENERATE,
            getFullStageParams(
                brokerUrl = brokerUrl,
                parentUrl = parentUrl,
                brokerVersion = brokerVersion,
                durationMs = durationMs,
                tries = tries,
                actionId = actionId,
            ),
        )
    }

    override fun reportOptOutStageEmailGetData(
        brokerUrl: String,
        parentUrl: String,
        brokerVersion: String,
        durationMs: Long,
        tries: Int,
        actionId: String,
    ) {
        fire(
            PIR_OPTOUT_STAGE_EMAIL_GET_DATA,
            getFullStageParams(
                brokerUrl = brokerUrl,
                parentUrl = parentUrl,
                brokerVersion = brokerVersion,
                durationMs = durationMs,
                tries = tries,
                actionId = actionId,
            ),
        )
    }

    override fun reportOptOutStageCaptchaParse(
        brokerUrl: String,
        parentUrl: String,
        brokerVersion: String,
        durationMs: Long,
        tries: Int,
        actionId: String,
    ) {
        fire(
            PIR_OPTOUT_STAGE_CAPTCHA_PARSE,
            getFullStageParams(
                brokerUrl = brokerUrl,
                parentUrl = parentUrl,
                brokerVersion = brokerVersion,
                durationMs = durationMs,
                tries = tries,
                actionId = actionId,
            ),
        )
    }

    override fun reportOptOutStageCaptchaSend(
        brokerUrl: String,
        parentUrl: String,
        brokerVersion: String,
        durationMs: Long,
        tries: Int,
        actionId: String,
    ) {
        fire(
            PIR_OPTOUT_STAGE_CAPTCHA_SEND,
            getFullStageParams(
                brokerUrl = brokerUrl,
                parentUrl = parentUrl,
                brokerVersion = brokerVersion,
                durationMs = durationMs,
                tries = tries,
                actionId = actionId,
            ),
        )
    }

    override fun reportOptOutStageCaptchaSolve(
        brokerUrl: String,
        parentUrl: String,
        brokerVersion: String,
        durationMs: Long,
        tries: Int,
        actionId: String,
    ) {
        fire(
            PIR_OPTOUT_STAGE_CAPTCHA_SOLVE,
            getFullStageParams(
                brokerUrl = brokerUrl,
                parentUrl = parentUrl,
                brokerVersion = brokerVersion,
                durationMs = durationMs,
                tries = tries,
                actionId = actionId,
            ),
        )
    }

    override fun reportOptOutStageSubmit(
        brokerUrl: String,
        parentUrl: String,
        brokerVersion: String,
        durationMs: Long,
        tries: Int,
        actionId: String,
    ) {
        fire(
            PIR_OPTOUT_STAGE_SUBMIT,
            getFullStageParams(
                brokerUrl = brokerUrl,
                parentUrl = parentUrl,
                brokerVersion = brokerVersion,
                durationMs = durationMs,
                tries = tries,
                actionId = actionId,
            ),
        )
    }

    override fun reportOptOutStageValidate(
        brokerUrl: String,
        parentUrl: String,
        brokerVersion: String,
        durationMs: Long,
        tries: Int,
        actionId: String,
    ) {
        fire(
            PIR_OPTOUT_STAGE_VALIDATE,
            getFullStageParams(
                brokerUrl = brokerUrl,
                parentUrl = parentUrl,
                brokerVersion = brokerVersion,
                durationMs = durationMs,
                tries = tries,
                actionId = actionId,
            ),
        )
    }

    override fun reportOptOutStageFillForm(
        brokerUrl: String,
        parentUrl: String,
        brokerVersion: String,
        durationMs: Long,
        tries: Int,
        actionId: String,
    ) {
        fire(
            PIR_OPTOUT_STAGE_FILLFORM,
            getFullStageParams(
                brokerUrl = brokerUrl,
                parentUrl = parentUrl,
                brokerVersion = brokerVersion,
                durationMs = durationMs,
                tries = tries,
                actionId = actionId,
            ),
        )
    }

    override fun reportOptOutConditionFound(
        brokerUrl: String,
        parentUrl: String,
        brokerVersion: String,
        durationMs: Long,
        tries: Int,
        actionId: String,
    ) {
        fire(
            PIR_OPTOUT_STAGE_CONDITION_FOUND,
            getFullStageParams(
                brokerUrl = brokerUrl,
                parentUrl = parentUrl,
                brokerVersion = brokerVersion,
                durationMs = durationMs,
                tries = tries,
                actionId = actionId,
            ),
        )
    }

    override fun reportOptOutConditionNotFound(
        brokerUrl: String,
        parentUrl: String,
        brokerVersion: String,
        durationMs: Long,
        tries: Int,
        actionId: String,
    ) {
        fire(
            PIR_OPTOUT_STAGE_CONDITION_NOT_FOUND,
            getFullStageParams(
                brokerUrl = brokerUrl,
                parentUrl = parentUrl,
                brokerVersion = brokerVersion,
                durationMs = durationMs,
                tries = tries,
                actionId = actionId,
            ),
        )
    }

    private fun getFullStageParams(
        brokerUrl: String,
        parentUrl: String,
        brokerVersion: String,
        durationMs: Long,
        tries: Int,
        actionId: String,
    ): Map<String, String> {
        return mapOf(
            PARAM_KEY_BROKER to brokerUrl,
            PARAM_KEY_PARENT to parentUrl,
            PARAM_BROKER_VERSION to brokerVersion,
            PARAM_DURATION to durationMs.roundToNearest10Ms().toString(),
            PARAM_TRIES to tries.toString(),
            PARAM_ACTION_ID to actionId,
        )
    }

    override fun reportOptOutStageFinish(
        brokerUrl: String,
        parentUrl: String,
        durationMs: Long,
    ) {
        val params = mapOf(
            PARAM_KEY_BROKER to brokerUrl,
            PARAM_KEY_PARENT to parentUrl,
            PARAM_DURATION to durationMs.toString(),
        )

        fire(PIR_OPTOUT_STAGE_FINISH, params)
    }

    override fun reportUpdateBrokerJsonSuccess(
        brokerJsonFileName: String,
        removedAtMs: Long,
        isFreeScan: Boolean?,
    ) {
        fire(PIR_UPDATE_BROKER_SUCCESS, brokerUpdateParams(brokerJsonFileName, removedAtMs, isFreeScan))
    }

    override fun reportUpdateBrokerJsonFailure(
        brokerJsonFileName: String,
        removedAtMs: Long,
        isFreeScan: Boolean?,
        reason: BrokerJsonUpdateFailureReason,
    ) {
        val params = brokerUpdateParams(brokerJsonFileName, removedAtMs, isFreeScan) + (PARAM_KEY_REASON to reason.pixelValue)
        fire(PIR_UPDATE_BROKER_FAILURE, params)
    }

    override suspend fun reportDownloadMainConfigBEFailure(errorCode: String) {
        val params = mapOf(
            PARAM_ERROR_CODE to errorCode,
            PARAM_KEY_VPN_STATE to networkProtectionState.safeIsVpnRunning().toVpnConnectionState(),
        )

        fire(PIR_DOWNLOAD_MAINCONFIG_BE_FAILURE, params)
    }

    override suspend fun reportDownloadMainConfigFailure(message: String) {
        val params = mapOf(
            PARAM_KEY_ERROR_DETAILS to message,
            PARAM_KEY_VPN_STATE to networkProtectionState.safeIsVpnRunning().toVpnConnectionState(),
        )
        fire(PIR_DOWNLOAD_MAINCONFIG_FAILURE, params)
    }

    override suspend fun reportDownloadBrokerJsonFailure(message: String) {
        val params = mapOf(
            PARAM_KEY_ERROR_DETAILS to message,
            PARAM_KEY_VPN_STATE to networkProtectionState.safeIsVpnRunning().toVpnConnectionState(),
        )
        fire(PIR_DOWNLOAD_BROKER_JSON_FAILURE, params)
    }

    override suspend fun reportBundleBrokerJsonLoaded() {
        val params = mapOf(
            PARAM_KEY_VPN_STATE to networkProtectionState.safeIsVpnRunning().toVpnConnectionState(),
        )
        enqueueFire(PIR_BUNDLE_BROKER_JSON_LOADED, params)
    }

    override fun reportBundleBrokerJsonFailure(message: String) {
        val params = mapOf(
            PARAM_KEY_ERROR_DETAILS to message,
        )
        fire(PIR_BUNDLE_BROKER_JSON_FAILURE, params)
    }

    override fun reportBrokerActionFailure(
        brokerUrl: String,
        brokerVersion: String,
        parentUrl: String,
        actionId: String,
        errorMessage: String,
        stepType: String,
        isFreeScan: Boolean,
    ) {
        val params = mapOf(
            PARAM_KEY_BROKER to brokerUrl,
            PARAM_KEY_PARENT to parentUrl,
            PARAM_BROKER_VERSION to brokerVersion,
            PARAM_ACTION_ID to actionId,
            PARAM_KEY_MSG to errorMessage,
            PARAM_KEY_STEP to stepType,
            PARAM_KEY_FREE_SCAN to isFreeScan.toString(),
        )

        fire(PIR_BROKER_ACTION_FAILED, params)
    }

    override fun reportFreemiumUpsell() {
        fire(PIR_FREEMIUM_UPSELL)
    }

    override fun reportFreemiumMaintenanceScanSkipped() {
        fire(PIR_FREEMIUM_MAINTENANCE_SCAN_SKIPPED)
    }

    override fun reportDashboardOpened(isAuthenticated: Boolean) {
        fire(PIR_DASHBOARD_OPENED, usageParams(isAuthenticated))
    }

    override fun reportInitialScanIncomplete() {
        fire(PIR_INITIAL_SCAN_INCOMPLETE)
    }

    override suspend fun reportInitialScanDuration(
        durationMs: Long,
        profileQueryCount: Int,
        isPowerSavingEnabled: Boolean,
        batteryOptimizationsEnabled: Boolean,
        brokerCount: Int,
        executionType: PirExecutionType,
        notificationsPermissionGranted: Boolean,
        isFreeScan: Boolean,
    ) {
        val params = mapOf(
            PARAM_KEY_DURATION_MS to durationMs.toString(),
            PARAM_KEY_PROFILE_QUERY_COUNT to profileQueryCount.toString(),
            PARAM_KEY_TRACKER_BLOCKING to trackerBlockingState(),
            PARAM_KEY_POWER_SAVING to isPowerSavingEnabled.toString(),
            PARAM_KEY_BATTERY_OPTIMIZATIONS to batteryOptimizationsEnabled.toString(),
            PARAM_KEY_BROKER_COUNT to brokerCount.toString(),
            PARAM_KEY_SCAN_TRIGGER to executionType.toScanTriggerParam(),
            PARAM_KEY_VPN_STATE to networkProtectionState.safeIsVpnRunning().toVpnConnectionState(),
            PARAM_KEY_NOTIFICATIONS_PERMISSION to notificationsPermissionGranted.toString(),
            PARAM_KEY_FREE_SCAN to isFreeScan.toString(),
        )

        fire(PIR_INITIAL_SCAN_DURATION, params)
    }

    override fun reportBackgroundScanStats(scanFrequencyWithinThreshold: Boolean) {
        val params = mapOf(
            PARAM_KEY_SCAN_FREQUENCY to scanFrequencyWithinThreshold.toString(),
        )
        enqueueFire(PIR_BG_STATS, params)
    }

    override fun reportScanInvalidEvent(
        brokerUrl: String,
        brokerVersion: String,
    ) {
        val params = mapOf(
            PARAM_KEY_BROKER to brokerUrl,
            PARAM_BROKER_VERSION to brokerVersion,
        )
        fire(PIR_SCAN_INVALID_EVENT, params)
    }

    override fun reportOptOutInvalidEvent(
        brokerUrl: String,
        brokerVersion: String,
    ) {
        val params = mapOf(
            PARAM_KEY_BROKER to brokerUrl,
            PARAM_BROKER_VERSION to brokerVersion,
        )
        fire(PIR_OPTOUT_INVALID_EVENT, params)
    }

    override fun reportUserReset() {
        fire(PIR_MANUAL_RESET)
    }

    override fun reportRendererGone(
        executionType: PirExecutionType,
        didCrash: Boolean,
    ) {
        val params = mapOf(
            PARAM_KEY_DID_CRASH to didCrash.toString(),
            PARAM_KEY_SCAN_TRIGGER to executionType.toScanTriggerParam(),
        )
        enqueueFire(PIR_SCAN_RENDERER_GONE, params)
    }

    override fun reportFreemiumSettingsEntryPointImpression(ctaState: PirFreemiumCtaState) {
        fire(PIR_FREEMIUM_SETTINGS_ENTRY_POINT_IMPRESSION, mapOf(PARAM_KEY_CTA_STATE to ctaState.paramValue))
    }

    override fun reportFreemiumSettingsEntryPointClicked(ctaState: PirFreemiumCtaState) {
        fire(PIR_FREEMIUM_SETTINGS_ENTRY_POINT_CLICKED, mapOf(PARAM_KEY_CTA_STATE to ctaState.paramValue))
    }

    override fun reportAppSettingsClick() {
        fire(PIR_APP_SETTINGS_CLICK)
    }

    override fun reportFreemiumScanCompleteNotificationSent() {
        fire(PIR_FREEMIUM_NOTIFICATION_SENT_FIRST_SCAN_COMPLETE)
    }

    override fun reportFreemiumScanCompleteNotificationOpened() {
        fire(PIR_FREEMIUM_NOTIFICATION_OPENED_FIRST_SCAN_COMPLETE)
    }

    override fun reportScanCompleteNotificationSent() {
        fire(PIR_NOTIFICATION_SENT_FIRST_SCAN_COMPLETE)
    }

    override fun reportNotificationPermissionPromptShown(promptType: PirNotificationPromptType) {
        fire(PIR_NOTIFICATION_PERMISSION_PROMPT_SHOWN, mapOf(PARAM_KEY_PROMPT_TYPE to promptType.paramValue))
    }

    override fun reportNotificationPermissionPromptAccepted(promptType: PirNotificationPromptType) {
        fire(PIR_NOTIFICATION_PERMISSION_PROMPT_ACCEPTED, mapOf(PARAM_KEY_PROMPT_TYPE to promptType.paramValue))
    }

    override fun reportNotificationPermissionPromptDismissed(promptType: PirNotificationPromptType) {
        fire(PIR_NOTIFICATION_PERMISSION_PROMPT_DISMISSED, mapOf(PARAM_KEY_PROMPT_TYPE to promptType.paramValue))
    }

    override fun reportNotificationPermissionGranted(promptType: PirNotificationPromptType) {
        fire(PIR_NOTIFICATION_PERMISSION_GRANTED, mapOf(PARAM_KEY_PROMPT_TYPE to promptType.paramValue))
    }

    private fun usageParams(isAuthenticated: Boolean): Map<String, String> = mapOf(
        PARAM_KEY_IS_AUTHENTICATED to isAuthenticated.toString(),
        PARAM_KEY_FREE_SCAN to (!isAuthenticated).toString(),
    )

    private fun brokerUpdateParams(
        brokerJsonFileName: String,
        removedAtMs: Long,
        isFreeScan: Boolean?,
    ): Map<String, String> = buildMap {
        put(PARAM_KEY_BROKER_JSON_FILE, brokerJsonFileName)
        put(PARAM_KEY_REMOVED_AT, removedAtMs.toString())
        isFreeScan?.let { put(PARAM_KEY_FREE_SCAN, it.toString()) }
    }

    private fun fire(
        pixel: PirPixel,
        params: Map<String, String> = emptyMap(),
    ) {
        val allParams = params.withRunContext(pixel)
        pixel.getPixelNames().forEach { (pixelType, pixelName) ->
            logcat { "PIR-LOGGING: $pixelName params: $allParams" }
            pixelSender.fire(pixelName = pixelName, type = pixelType, parameters = allParams)
        }
    }

    private fun enqueueFire(
        pixel: PirPixel,
        params: Map<String, String> = emptyMap(),
    ) {
        val allParams = params.withRunContext(pixel)
        pixel.getPixelNames().forEach { (pixelType, pixelName) ->
            logcat { "PIR-LOGGING: $pixelName params: $allParams" }
            pixelSender.enqueueFire(pixelName = pixelName, type = pixelType, parameters = allParams)
        }
    }

    private fun Map<String, String>.withRunContext(pixel: PirPixel): Map<String, String> =
        if (pixel in RUN_PIXELS) this + (PARAM_KEY_SCAN_WEBVIEW_SIZE to scanWebViewSizeState()) else this

    private fun scanWebViewSizeState(): String {
        return if (pirRemoteFeatures.scanWebViewSize().isEnabled()) {
            "enabled"
        } else {
            "disabled"
        }
    }

    private suspend fun NetworkProtectionState.safeIsVpnRunning(): Boolean {
        return runCatching { this.isRunning() }.getOrElse { false }
    }

    private fun Boolean.toVpnConnectionState(): String {
        return if (this) {
            "connected"
        } else {
            "disconnected"
        }
    }

    private fun trackerBlockingState(): String {
        return if (pirRemoteFeatures.trackerBlocking().isEnabled()) {
            "enabled"
        } else {
            "disabled"
        }
    }

    private fun PirExecutionType.toScanTriggerParam(): String = when (this) {
        PirExecutionType.MANUAL_INITIAL -> "onboarding"
        PirExecutionType.MANUAL_INITIAL_RESUME -> "onboarding_resume"
        PirExecutionType.MANUAL_EDIT_PROFILE -> "profile_edit"
        PirExecutionType.SCHEDULED -> "scheduled"
    }

    private fun ChangedField.toChangedFieldParam(): String = when (this) {
        ChangedField.NAME -> "name"
        ChangedField.PROFILE_URL -> "profile_url"
        ChangedField.NAME_AND_PROFILE_URL -> "name_and_profile_url"
    }

    private fun OptOutJobStatus.toOptOutStatusParam(): String = when (this) {
        OptOutJobStatus.NOT_EXECUTED -> "not_executed"
        OptOutJobStatus.REQUESTED -> "requested"
        OptOutJobStatus.REMOVED -> "removed"
        OptOutJobStatus.ERROR -> "error"
        OptOutJobStatus.PENDING_EMAIL_CONFIRMATION -> "pending_email_confirmation"
        OptOutJobStatus.REMOVED_BY_USER -> "removed_by_user"
    }

    private fun Long.roundToNearest10Ms(): Long = ((this + 5) / 10) * 10

    companion object {
        /**
         * Pixels emitted by, or reporting the outcome of, scan and opt-out runs. They carry the scan WebView size
         * state so results can be compared with the scanWebViewSize flag on and off.
         */
        private val RUN_PIXELS = setOf(
            PIR_FOREGROUND_RUN_STARTED,
            PIR_FOREGROUND_RUN_COMPLETED,
            PIR_FOREGROUND_RUN_LOW_MEMORY,
            PIR_INITIAL_SCAN_INCOMPLETE,
            PIR_SCHEDULED_RUN_STARTED,
            PIR_SCHEDULED_RUN_COMPLETED,
            PIR_CPU_USAGE,
            PIR_EMAIL_CONFIRMATION_ATTEMPT_START,
            PIR_EMAIL_CONFIRMATION_ATTEMPT_SUCCESS,
            PIR_EMAIL_CONFIRMATION_ATTEMPT_FAILED,
            PIR_EMAIL_CONFIRMATION_MAX_RETRIES_EXCEEDED,
            PIR_EMAIL_CONFIRMATION_JOB_SUCCESS,
            PIR_EMAIL_CONFIRMATION_RUN_STARTED,
            PIR_EMAIL_CONFIRMATION_RUN_COMPLETED,
            PIR_OPTOUT_SUBMIT_SUCCESS,
            PIR_OPTOUT_SUBMIT_FAILURE,
            PIR_BROKER_CUSTOM_STATS_OPTOUT_SUBMIT_SUCCESSRATE,
            PIR_BROKER_CUSTOM_STATS_7DAY_CONFIRMED_OPTOUT,
            PIR_BROKER_CUSTOM_STATS_7DAY_UNCONFIRMED_OPTOUT,
            PIR_BROKER_CUSTOM_STATS_14DAY_CONFIRMED_OPTOUT,
            PIR_BROKER_CUSTOM_STATS_14DAY_UNCONFIRMED_OPTOUT,
            PIR_BROKER_CUSTOM_STATS_21DAY_CONFIRMED_OPTOUT,
            PIR_BROKER_CUSTOM_STATS_21DAY_UNCONFIRMED_OPTOUT,
            PIR_BROKER_CUSTOM_STATS_42DAY_CONFIRMED_OPTOUT,
            PIR_BROKER_CUSTOM_STATS_42DAY_UNCONFIRMED_OPTOUT,
            PIR_BROKER_CUSTOM_STATS_OPTOUT_PROFILE_REAPPEARED,
            PIR_BROKER_CUSTOM_STATS_OPTOUT_REMOVED_IDENTIFIER_FOUND,
            PIR_FIRST_SCAN_STARTED,
            PIR_SCAN_STARTED,
            PIR_SCAN_STAGE,
            PIR_SCAN_STAGE_EMAIL_GET_DATA,
            PIR_SCAN_STAGE_RESULT_MATCHES,
            PIR_SCAN_STAGE_RESULT_NO_MATCH,
            PIR_SCAN_STAGE_RESULT_ERROR,
            PIR_OPTOUT_STAGE_START,
            PIR_OPTOUT_STAGE_EMAIL_GENERATE,
            PIR_OPTOUT_STAGE_EMAIL_GET_DATA,
            PIR_OPTOUT_STAGE_PENDING_EMAIL_CONFIRMATION,
            PIR_OPTOUT_STAGE_CAPTCHA_PARSE,
            PIR_OPTOUT_STAGE_CAPTCHA_SEND,
            PIR_OPTOUT_STAGE_CAPTCHA_SOLVE,
            PIR_OPTOUT_STAGE_SUBMIT,
            PIR_OPTOUT_STAGE_CONDITION_FOUND,
            PIR_OPTOUT_STAGE_CONDITION_NOT_FOUND,
            PIR_OPTOUT_STAGE_VALIDATE,
            PIR_OPTOUT_STAGE_FILLFORM,
            PIR_OPTOUT_STAGE_FINISH,
            PIR_BROKER_ACTION_FAILED,
            PIR_INITIAL_SCAN_DURATION,
            PIR_BG_STATS,
            PIR_SCAN_INVALID_EVENT,
            PIR_OPTOUT_INVALID_EVENT,
            PIR_SCAN_RENDERER_GONE,
        )

        private const val PARAM_KEY_SCAN_WEBVIEW_SIZE = "scan_webview_size_state"
        private const val PARAM_KEY_TOTAL_TIME = "totalTimeInMillis"
        private const val PARAM_KEY_CPU_USAGE = "cpuUsage"
        private const val PARAM_BROKER_VERSION = "broker_version"
        private const val PARAM_LINK_AGE_BUCKET = "link_age_bucket"
        private const val PARAM_STATUS = "status"
        private const val PARAM_ERROR_CODE = "error_code"
        private const val PARAM_ACTION_ID = "action_id"
        private const val PARAM_DURATION = "duration"
        private const val PARAM_TRIES = "tries"
        private const val PARAM_ATTEMPT_NUMBER = "attempt_number"
        private const val PARAM_TOTAL_FETCH = "totalFetchAttempts"
        private const val PARAM_TOTAL_EMAIL_CONFIRMATION = "totalEmailConfirmationJobs"
        private const val PARAM_KEY_IS_AUTHENTICATED = "is_authenticated"
        private const val PARAM_KEY_FREE_SCAN = "free_scan"

        private const val PARAM_KEY_BROKER = "data_broker"
        private const val PARAM_KEY_CHANGED_FIELD = "changed_field"
        private const val PARAM_KEY_OPTOUT_STATUS = "optout_status"
        private const val PARAM_KEY_PARENT = "parent"
        private const val PARAM_KEY_STAGE = "stage"
        private const val PARAM_KEY_PATTERN = "pattern"
        private const val PARAM_KEY_ACTION_TYPE = "action_type"
        private const val PARAM_KEY_OPTOUT_SUBMIT_SUCCESS_RATE = "optout_submit_success_rate"
        private const val PARAM_KEY_ORPHANED_DIFF = "child-parent-record-difference"
        private const val PARAM_KEY_ORPHANED_COUNT = "calculated-orphaned-records"
        private const val PARAM_KEY_MATCHES_COUNT = "num_found"
        private const val PARAM_KEY_MANUAL_STARTED = "is_manual_scan"
        private const val PARAM_KEY_ERROR_CATEGORY = "error_category"
        private const val PARAM_KEY_ERROR_DETAILS = "error_details"
        private const val PARAM_KEY_BROKER_JSON_FILE = "data_broker_json_file"
        private const val PARAM_KEY_REMOVED_AT = "removed_at"
        private const val PARAM_KEY_REASON = "reason"
        private const val PARAM_KEY_MSG = "message"
        private const val PARAM_KEY_STEP = "stepType"
        private const val PARAM_KEY_DURATION_MS = "duration_in_ms"
        private const val PARAM_KEY_PROFILE_QUERY_COUNT = "profile_queries"
        private const val PARAM_KEY_SCAN_FREQUENCY = "scanFrequencyWithinThreshold"
        private const val PARAM_KEY_VPN_STATE = "vpn_connection_state"
        private const val PARAM_KEY_POWER_SAVING = "power_saving"
        private const val PARAM_KEY_BATTERY_OPTIMIZATIONS = "battery-optimizations"
        private const val PARAM_KEY_TOTAL_SCAN = "total_scan"
        private const val PARAM_KEY_TOTAL_OPTOUT = "total_optout"
        private const val PARAM_KEY_BROKER_COUNT = "broker_count"
        private const val PARAM_KEY_TRACKER_BLOCKING = "tracker_blocking_state"
        private const val PARAM_KEY_GATED_ACTION_DELAY = "gated_action_delay_ms"
        private const val PARAM_KEY_SCAN_TRIGGER = "scan_trigger"
        private const val PARAM_KEY_NOTIFICATIONS_PERMISSION = "notifications_permission_granted"
        private const val PARAM_KEY_DID_CRASH = "did_crash"
        private const val PARAM_KEY_CTA_STATE = "cta_state"
        private const val PARAM_KEY_PROMPT_TYPE = "prompt_type"
    }
}
