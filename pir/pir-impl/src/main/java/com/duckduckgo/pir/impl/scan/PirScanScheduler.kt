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

package com.duckduckgo.pir.impl.scan

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.PeriodicWorkRequest
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkRequest
import androidx.work.multiprocess.RemoteListenableWorker
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.common.utils.CurrentTimeProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.pir.impl.common.PirJobConstants.BG_STATS_REPORT_INTERVAL_HOURS
import com.duckduckgo.pir.impl.common.PirJobConstants.CUSTOM_PIXEL_INTERVAL_HOURS
import com.duckduckgo.pir.impl.common.PirJobConstants.EMAIL_CONFIRMATION_INTERVAL_HOURS
import com.duckduckgo.pir.impl.common.PirJobConstants.SCHEDULED_SCAN_INTERVAL_HOURS
import com.duckduckgo.pir.impl.email.PirEmailConfirmationRemoteWorker
import com.duckduckgo.pir.impl.email.PirEmailConfirmationRemoteWorker.Companion.KEY_EXTRACTED_PROFILE_ID
import com.duckduckgo.pir.impl.email.PirEmailConfirmationRemoteWorker.Companion.TAG_EMAIL_CONFIRMATION
import com.duckduckgo.pir.impl.email.PirEmailConfirmationRemoteWorker.Companion.TAG_EMAIL_CONFIRMATION_FOLLOW_UP
import com.duckduckgo.pir.impl.pixels.PirBackgroundScanStatsWorker
import com.duckduckgo.pir.impl.pixels.PirBackgroundScanStatsWorker.Companion.TAG_PIR_BACKGROUND_STATS_DAILY
import com.duckduckgo.pir.impl.pixels.PirCustomStatsWorker
import com.duckduckgo.pir.impl.pixels.PirCustomStatsWorker.Companion.TAG_PIR_RECURRING_CUSTOM_STATS
import com.duckduckgo.pir.impl.pixels.PirPixelSender
import com.duckduckgo.pir.impl.scan.PirScheduledScanRemoteWorker.Companion.TAG_SCHEDULED_SCAN
import com.duckduckgo.pir.impl.store.PirEventsRepository
import com.duckduckgo.pir.impl.store.db.EventType
import com.duckduckgo.pir.impl.store.db.PirEventLog
import dev.zacsweers.metro.ContributesBinding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import logcat.logcat
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlin.time.Duration

interface PirScanScheduler {
    fun scheduleScans()

    /**
     * The periodic work a scan-only user gets: the scan and stats workers, never the email-confirmation
     * worker, which exists to finish opt-outs.
     */
    fun scheduleScanOnlyWork()

    /**
     * Re-applies the scheduled scan work spec (interval / constraints) to the already-enqueued
     * periodic scan so that changes are picked up by already-enrolled users after an app update.
     *
     * The scan-only counterpart of [rescheduleAllWork]: it never touches the email-confirmation
     * worker, which is opt-out work.
     */
    fun rescheduleScanWork()

    /**
     * Re-applies every periodic work spec a user who can run opt-outs gets. Also the path back for a
     * freemium user who subscribes: they can be missing the scan worker (retired once their initial
     * scan finished), the email-confirmation worker (never scheduled) and both stats workers, and
     * nothing else re-enqueues them since [scheduleScans] only ever runs on profile save.
     *
     * Unlike [scheduleScans] this reports no pixel and logs no event, so it is safe to call on every
     * app start.
     */
    fun rescheduleAllWork()

    fun cancelScheduledScans(context: Context)

    /**
     * Cancels only the periodic scan worker. Used to retire a free user's background scans once their
     * initial scan no longer needs resuming, leaving the stats workers running.
     */
    fun cancelScheduledScanWorker()

    /**
     * Cancels only the email-confirmation unique work. Used to retire a lapsed subscriber's opt-out
     * work — already enqueued from when they were paying — once they fall back to scan-only.
     */
    fun cancelScheduledEmailConfirmation()

    /**
     * Schedules one-time email-confirmation checks for an opt-out that stopped at emailConfirmation, spread
     * across [emailExpiry] so a short-lived link is opened before it expires. Calling it again for the same
     * [extractedProfileId] replaces that record's pending checks. A check whose record is gone does nothing.
     */
    fun scheduleEmailConfirmationFollowUps(
        extractedProfileId: Long,
        emailExpiry: Duration,
    )

    /**
     * @return true if the periodic scheduled-scan worker ([PirScheduledScanRemoteWorker]) is currently
     * in [WorkInfo.State.RUNNING].
     */
    suspend fun isScheduledScanRunning(): Boolean
}

@ContributesBinding(AppScope::class)
class RealPirScanScheduler @Inject constructor(
    private val appBuildConfig: AppBuildConfig,
    private val workManager: WorkManager,
    @AppCoroutineScope private val coroutineScope: CoroutineScope,
    private val currentTimeProvider: CurrentTimeProvider,
    private val pirPixelSender: PirPixelSender,
    private val eventsRepository: PirEventsRepository,
) : PirScanScheduler {
    override fun scheduleScans() {
        logcat { "PIR-SCHEDULED: Scheduling periodic scan appId: ${appBuildConfig.applicationId}" }

        reportScheduledScan()
        rescheduleAllWork()
    }

    override fun scheduleScanOnlyWork() {
        logcat { "PIR-SCHEDULED: Scheduling scan-only periodic work appId: ${appBuildConfig.applicationId}" }

        reportScheduledScan()
        enqueueScheduledScanWork()
        scheduleRecurringPixelStats()
        scheduleBackgroundScanStats()
    }

    override fun rescheduleScanWork() {
        logcat { "PIR-SCHEDULED: Re-applying scheduled scan work spec appId: ${appBuildConfig.applicationId}" }
        enqueueScheduledScanWork()
    }

    override fun rescheduleAllWork() {
        logcat { "PIR-SCHEDULED: Re-applying all periodic work specs appId: ${appBuildConfig.applicationId}" }

        enqueueScheduledScanWork()
        scheduleEmailConfirmation()
        scheduleRecurringPixelStats()
        scheduleBackgroundScanStats()
    }

    private fun reportScheduledScan() {
        pirPixelSender.reportScheduledScanScheduled()
        coroutineScope.launch {
            eventsRepository.saveEventLog(
                PirEventLog(
                    eventTimeInMillis = currentTimeProvider.currentTimeMillis(),
                    eventType = EventType.SCHEDULED_SCAN_SCHEDULED,
                ),
            )
        }
    }

    private fun enqueueScheduledScanWork() {
        val constraints =
            Constraints
                .Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresCharging(true)
                .build()

        val periodicWorkRequest =
            PeriodicWorkRequest
                .Builder(
                    PirScheduledScanRemoteWorker::class.java,
                    SCHEDULED_SCAN_INTERVAL_HOURS,
                    TimeUnit.HOURS,
                ).boundToPirProcess(appBuildConfig.applicationId)
                .setConstraints(constraints)
                .setInitialDelay(SCHEDULED_SCAN_INTERVAL_HOURS, TimeUnit.HOURS)
                .build()

        workManager.enqueueUniquePeriodicWork(
            TAG_SCHEDULED_SCAN,
            ExistingPeriodicWorkPolicy.UPDATE,
            periodicWorkRequest,
        )
    }

    private fun scheduleEmailConfirmation() {
        val constraints =
            Constraints
                .Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

        val periodicWorkRequest =
            PeriodicWorkRequest
                .Builder(
                    PirEmailConfirmationRemoteWorker::class.java,
                    EMAIL_CONFIRMATION_INTERVAL_HOURS,
                    TimeUnit.HOURS,
                ).boundToPirProcess(appBuildConfig.applicationId)
                .setConstraints(constraints)
                .setInitialDelay(EMAIL_CONFIRMATION_INTERVAL_HOURS, TimeUnit.HOURS)
                .build()

        workManager.enqueueUniquePeriodicWork(
            TAG_EMAIL_CONFIRMATION,
            ExistingPeriodicWorkPolicy.UPDATE,
            periodicWorkRequest,
        )
    }

    private fun scheduleRecurringPixelStats() {
        val periodicWorkRequest = PeriodicWorkRequestBuilder<PirCustomStatsWorker>(CUSTOM_PIXEL_INTERVAL_HOURS, TimeUnit.HOURS)
            .addTag(TAG_PIR_RECURRING_CUSTOM_STATS)
            .setInitialDelay(CUSTOM_PIXEL_INTERVAL_HOURS, TimeUnit.HOURS)
            .build()

        workManager.enqueueUniquePeriodicWork(
            TAG_PIR_RECURRING_CUSTOM_STATS,
            ExistingPeriodicWorkPolicy.UPDATE,
            periodicWorkRequest,
        )
    }

    private fun scheduleBackgroundScanStats() {
        val periodicWorkRequest = PeriodicWorkRequestBuilder<PirBackgroundScanStatsWorker>(BG_STATS_REPORT_INTERVAL_HOURS, TimeUnit.HOURS)
            .addTag(TAG_PIR_BACKGROUND_STATS_DAILY)
            .setInitialDelay(BG_STATS_REPORT_INTERVAL_HOURS, TimeUnit.HOURS)
            .build()

        workManager.enqueueUniquePeriodicWork(
            TAG_PIR_BACKGROUND_STATS_DAILY,
            ExistingPeriodicWorkPolicy.UPDATE,
            periodicWorkRequest,
        )
    }

    override suspend fun isScheduledScanRunning(): Boolean {
        return runCatching {
            workManager.getWorkInfosForUniqueWorkFlow(TAG_SCHEDULED_SCAN)
                .firstOrNull()
                ?.any { it.state == WorkInfo.State.RUNNING } ?: false
        }.getOrElse {
            logcat { "PIR-SCHEDULED: Failed to read scheduled scan work info: $it" }
            false
        }
    }

    override fun scheduleEmailConfirmationFollowUps(
        extractedProfileId: Long,
        emailExpiry: Duration,
    ) {
        val constraints =
            Constraints
                .Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
        val inputData = Data.Builder().putLong(KEY_EXTRACTED_PROFILE_ID, extractedProfileId).build()

        EMAIL_CONFIRMATION_FOLLOW_UP_FRACTIONS.forEachIndexed { slot, fraction ->
            val delay = emailExpiry * fraction
            logcat { "PIR-SCHEDULED: Scheduling email confirmation follow-up $slot for $extractedProfileId in $delay" }

            val request =
                OneTimeWorkRequest
                    .Builder(PirEmailConfirmationRemoteWorker::class.java)
                    .boundToPirProcess(appBuildConfig.applicationId, inputData)
                    .setConstraints(constraints)
                    .setInitialDelay(delay.inWholeMilliseconds, TimeUnit.MILLISECONDS)
                    .addTag(TAG_EMAIL_CONFIRMATION_FOLLOW_UP)
                    .build()

            workManager.enqueueUniqueWork(
                "$TAG_EMAIL_CONFIRMATION_FOLLOW_UP-$extractedProfileId-$slot",
                ExistingWorkPolicy.REPLACE,
                request,
            )
        }
    }

    override fun cancelScheduledScans(context: Context) {
        workManager.cancelUniqueWork(TAG_SCHEDULED_SCAN)
        workManager.cancelUniqueWork(TAG_EMAIL_CONFIRMATION)
        workManager.cancelAllWorkByTag(TAG_EMAIL_CONFIRMATION_FOLLOW_UP)
        workManager.cancelUniqueWork(TAG_PIR_RECURRING_CUSTOM_STATS)
        workManager.cancelUniqueWork(TAG_PIR_BACKGROUND_STATS_DAILY)
        context.stopService(Intent(context, PirRemoteWorkerService::class.java))
    }

    override fun cancelScheduledScanWorker() {
        workManager.cancelUniqueWork(TAG_SCHEDULED_SCAN)
    }

    override fun cancelScheduledEmailConfirmation() {
        workManager.cancelUniqueWork(TAG_EMAIL_CONFIRMATION)
        workManager.cancelAllWorkByTag(TAG_EMAIL_CONFIRMATION_FOLLOW_UP)
    }

    private fun <B : WorkRequest.Builder<B, *>> B.boundToPirProcess(
        applicationId: String,
        inputData: Data = Data.EMPTY,
    ): B {
        val componentName = ComponentName(applicationId, PirRemoteWorkerService::class.java.name)
        val data =
            Data
                .Builder()
                .putAll(inputData)
                .putString(RemoteListenableWorker.ARGUMENT_PACKAGE_NAME, componentName.packageName)
                .putString(RemoteListenableWorker.ARGUMENT_CLASS_NAME, componentName.className)
                .build()

        return setInputData(data)
    }

    private companion object {
        // 5, 20 and 45 minutes for a one-hour link.
        val EMAIL_CONFIRMATION_FOLLOW_UP_FRACTIONS = listOf(1.0 / 12, 1.0 / 3, 3.0 / 4)
    }
}
