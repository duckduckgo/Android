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

package com.duckduckgo.pir.impl.scheduling

import android.content.Context
import android.os.PowerManager
import androidx.core.app.NotificationManagerCompat
import com.duckduckgo.common.utils.CurrentTimeProvider
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.common.utils.extensions.isIgnoringBatteryOptimizations
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.networkprotection.api.NetworkProtectionState
import com.duckduckgo.pir.impl.PirRemoteFeatures
import com.duckduckgo.pir.impl.brokers.BrokerJsonUpdater
import com.duckduckgo.pir.impl.checker.PirRunMode
import com.duckduckgo.pir.impl.common.PirJob.RunType
import com.duckduckgo.pir.impl.common.PirRendererGoneException
import com.duckduckgo.pir.impl.common.PirWebViewCountProvider
import com.duckduckgo.pir.impl.freemium.PirFreeScanBrokerFilter
import com.duckduckgo.pir.impl.freemium.PirFreeScanWorkWindow
import com.duckduckgo.pir.impl.models.ProfileQuery
import com.duckduckgo.pir.impl.models.scheduling.JobRecord.OptOutJobRecord
import com.duckduckgo.pir.impl.models.scheduling.JobRecord.ScanJobRecord
import com.duckduckgo.pir.impl.notifications.PirScanCompleteNotifier
import com.duckduckgo.pir.impl.optout.PirOptOut
import com.duckduckgo.pir.impl.pixels.PirPixelSender
import com.duckduckgo.pir.impl.scan.PirScan
import com.duckduckgo.pir.impl.scan.PirScanScheduler
import com.duckduckgo.pir.impl.store.PirFreemiumDataStore
import com.duckduckgo.pir.impl.store.PirFreemiumFirstScanResult
import com.duckduckgo.pir.impl.store.PirRepository
import com.duckduckgo.pir.impl.store.PirSchedulingRepository
import com.duckduckgo.pir.impl.wideevents.PirInitialScanCompletionWideEvent
import com.duckduckgo.pir.impl.wideevents.PirScanWideEvent
import com.duckduckgo.pir.impl.wideevents.PirScanWideEvent.FailureReason
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import logcat.LogPriority.ERROR
import logcat.logcat
import javax.inject.Inject

interface PirJobsRunner {
    /**
     * This method is responsible for executing scans and opt-out jobs for any [ScanJobRecord] and/or [OptOutJobRecord] that is
     * eligible to be run at the current time.
     *
     * Note that any new [ScanJobRecord] and [OptOutJobRecord] are also created as part of the execution path.
     *
     * [PirRunMode.SCAN_ONLY] restricts the run to brokers whose scan is not subscription-gated.
     */
    suspend fun runEligibleJobs(
        context: Context,
        executionType: PirExecutionType,
        runMode: PirRunMode,
    ): Result<Unit>

    /**
     * Stop any job that is in progress if any.
     */
    fun stop()
}

@ContributesBinding(scope = AppScope::class)
@SingleIn(AppScope::class)
class RealPirJobsRunner @Inject constructor(
    private val dispatcherProvider: DispatcherProvider,
    private val pirRepository: PirRepository,
    private val pirSchedulingRepository: PirSchedulingRepository,
    private val eligibleOptOutJobProvider: EligibleOptOutJobProvider,
    private val eligibleScanJobProvider: EligibleScanJobProvider,
    private val pirScan: PirScan,
    private val pirOptOut: PirOptOut,
    private val currentTimeProvider: CurrentTimeProvider,
    private val pixelSender: PirPixelSender,
    private val brokerJsonUpdater: BrokerJsonUpdater,
    private val pirRemoteFeatures: PirRemoteFeatures,
    private val pirScanWideEvent: PirScanWideEvent,
    private val pirInitialScanCompletionWideEvent: PirInitialScanCompletionWideEvent,
    private val networkProtectionState: NetworkProtectionState,
    private val pirWebViewCountProvider: PirWebViewCountProvider,
    private val pirFreeScanBrokerFilter: PirFreeScanBrokerFilter,
    private val pirFreeScanWorkWindow: PirFreeScanWorkWindow,
    private val pirScanScheduler: PirScanScheduler,
    private val pirFreemiumDataStore: PirFreemiumDataStore,
    private val pirScanCompleteNotifier: PirScanCompleteNotifier,
) : PirJobsRunner {
    override suspend fun runEligibleJobs(
        context: Context,
        executionType: PirExecutionType,
        runMode: PirRunMode,
    ): Result<Unit> = withContext(dispatcherProvider.io()) {
        val startTimeInMillis = currentTimeProvider.currentTimeMillis()
        val isFreeScan = runMode == PirRunMode.SCAN_ONLY

        // Multiple profile support (includes deprecated profiles as we need to process opt-out for them if there are extracted profiles)
        val profileQueries = obtainProfiles()
        var activeBrokers = pirRepository.getAllActiveBrokers().toHashSet()

        // Clean up any already running scan jobs before starting new ones as this function can be called
        // while previous instance is still running in case of profile edits.
        //
        // The PirScan is a singleton and already stops any ongoing work if execute is called on it while a previous work is still ongoing.
        //
        // This handles case when user removes a profile while a scan or opt-out is ongoing for that profile.
        // Without this, the scan would continue to run on the removed profile, potentially finding new extracted profiles
        // and creating opt-out jobs for them, which we don't want.
        // We only want to continue running opt-outs and confirmation scans for extracted profiles that were found up until the point of profile edit.
        pirScan.stop()

        if (profileQueries.isEmpty()) {
            emitStartPixel(context, executionType, 0, activeBrokers.size, isFreeScan)
            logcat { "PIR-JOB-RUNNER: No profile queries available. Completing run." }
            emitCompletedPixel(
                context = context,
                executionType = executionType,
                startTimeInMillis = startTimeInMillis,
                totalScanJobs = 0,
                totalOptOutJobs = 0,
                profileQueryCount = 0,
                brokerCount = activeBrokers.size,
                isFreeScan = isFreeScan,
            )
            return@withContext Result.success(Unit)
        }

        // If no active brokers found, attempt to load broker data before giving up.
        // This handles a race condition where the scan starts before broker data has been downloaded
        // (e.g., on first scan after feature flag enablement, or with slow network/VPN).
        if (activeBrokers.isEmpty() && pirRemoteFeatures.ensureBrokerDataBeforeScan().isEnabled()) {
            logcat { "PIR-JOB-RUNNER: No active brokers, attempting to ensure broker data is loaded..." }
            try {
                brokerJsonUpdater.update()
                activeBrokers = pirRepository.getAllActiveBrokers().toHashSet()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                logcat { "PIR-JOB-RUNNER: Failed to update broker data." }
            }
        }

        var allActiveBrokersAreGated = false
        if (runMode == PirRunMode.SCAN_ONLY) {
            val ungatedBrokerNames = pirFreeScanBrokerFilter
                .excludingGatedBrokers(pirRepository.getAllActiveBrokerObjects())
                .mapTo(hashSetOf()) { it.name }
            val ungatedActiveBrokers = activeBrokers.intersect(ungatedBrokerNames).toHashSet()
            allActiveBrokersAreGated = activeBrokers.isNotEmpty() && ungatedActiveBrokers.isEmpty()
            activeBrokers = ungatedActiveBrokers
        }

        emitStartPixel(context, executionType, profileQueries.size, activeBrokers.size, isFreeScan)

        // Pre-create scan jobs and resolve eligible jobs up front so the wide event has the accurate
        // total_scan_jobs count at flowStart.
        val eligibleJobs = if (activeBrokers.isNotEmpty()) {
            attemptCreateScanJobs(activeBrokers, profileQueries)
            val activeBrokerJobs = eligibleScanJobProvider.getAllEligibleScanJobs(currentTimeProvider.currentTimeMillis())
                .filter { it.brokerName in activeBrokers }
            if (isFreeScan) {
                // Repeat scans only serve removals, so a scan-only user gets one successful scan per broker.
                val (maintenanceJobs, firstScanJobs) = activeBrokerJobs.partition { it.hasTerminalResult }
                if (maintenanceJobs.isNotEmpty()) pixelSender.reportFreemiumMaintenanceScanSkipped()
                firstScanJobs
            } else {
                activeBrokerJobs
            }
        } else {
            emptyList()
        }

        // Activation pixel: once per install when the user starts their first scan.
        if (executionType == PirExecutionType.MANUAL_INITIAL && eligibleJobs.isNotEmpty()) {
            pixelSender.reportFirstScanStarted(isAuthenticated = runMode == PirRunMode.SCAN_AND_OPT_OUT)
        }

        val isPowerSavingEnabled = context.isPowerSavingModeEnabled()
        val isVpnConnected = networkProtectionState.safeIsVpnRunning()
        val batteryOptimizationsEnabled = !context.isIgnoringBatteryOptimizations()
        val notificationsPermissionGranted = context.areNotificationsPermissionGranted()
        val isTrackerBlockingEnabled = pirRemoteFeatures.trackerBlocking().isEnabled()
        val webViewCount = minOf(eligibleJobs.size, pirWebViewCountProvider.getMaxWebViewCount())

        pirScanWideEvent.onRunStarted(
            executionType = executionType,
            profileQueriesCount = profileQueries.size,
            brokerCount = activeBrokers.size,
            totalScanJobs = eligibleJobs.size,
            webViewCount = webViewCount,
            isPowerSavingEnabled = isPowerSavingEnabled,
            isVpnConnected = isVpnConnected,
            batteryOptimizationsEnabled = batteryOptimizationsEnabled,
            notificationsPermissionGranted = notificationsPermissionGranted,
            isTrackerBlockingEnabled = isTrackerBlockingEnabled,
            isFreeScan = isFreeScan,
        )

        pirInitialScanCompletionWideEvent.onRunStarted(
            executionType = executionType,
            profileQueriesCount = profileQueries.size,
            brokerCount = activeBrokers.size,
            totalScanJobs = eligibleJobs.size,
            webViewCount = webViewCount,
            isPowerSavingEnabled = isPowerSavingEnabled,
            isVpnConnected = isVpnConnected,
            batteryOptimizationsEnabled = batteryOptimizationsEnabled,
            notificationsPermissionGranted = notificationsPermissionGranted,
            isTrackerBlockingEnabled = isTrackerBlockingEnabled,
            isFreeScan = isFreeScan,
        )

        if (activeBrokers.isEmpty()) {
            if (allActiveBrokersAreGated) {
                // Every broker this user has is behind the subscription: a product exclusion, not a failed run.
                // onScanCompleted closes the scan interval that onRunStarted opened; onOptOutSkipped only closes the flow interval.
                logcat { "PIR-JOB-RUNNER: All active brokers are subscription-gated. Completing run." }
                pirScanWideEvent.onScanCompleted(executionType)
                pirScanWideEvent.onOptOutSkipped(executionType)
                recordFreemiumFirstScanResultIfNeeded(runMode)
                pirScanCompleteNotifier.onRunCompleted(runMode)
            } else {
                logcat { "PIR-JOB-RUNNER: No active brokers available. Completing run." }
                pirScanWideEvent.onRunFailed(executionType = executionType, reason = FailureReason.NO_ACTIVE_BROKERS)
            }
            emitCompletedPixel(
                context = context,
                executionType = executionType,
                startTimeInMillis = startTimeInMillis,
                totalScanJobs = 0,
                totalOptOutJobs = 0,
                profileQueryCount = profileQueries.size,
                brokerCount = 0,
                isFreeScan = isFreeScan,
            )
            return@withContext Result.success(Unit)
        }

        try {
            storeScanStats(startTimeInMillis, executionType)

            val onJobCompletedCallback: suspend () -> Unit = {
                pirScanWideEvent.onScanJobCompleted(executionType)
            }
            val onScanJobsResolvedCallback: suspend (Int) -> Unit = { actual ->
                pirScanWideEvent.onScanJobsResolved(executionType, actual)
            }
            val onRendererGoneCallback: suspend (Boolean) -> Unit = { didCrash ->
                pirScanWideEvent.onRendererGoneRecovered(executionType = executionType, didCrash = didCrash)
                pixelSender.reportRendererGone(executionType = executionType, didCrash = didCrash)
            }
            val totalScanJobs = executeScanJobs(
                context = context,
                executionType = executionType,
                eligibleJobs = eligibleJobs,
                isFreeScan = isFreeScan,
                onJobCompleted = onJobCompletedCallback,
                onScanJobsResolved = onScanJobsResolvedCallback,
                onRendererGone = onRendererGoneCallback,
            )

            pirScanWideEvent.onScanCompleted(executionType)
            pirInitialScanCompletionWideEvent.onScanCompleted()
            recordFreemiumFirstScanResultIfNeeded(runMode)

            // A scheduled run IS the scheduled scan worker; cancelling its own unique work here would cancel this coroutine.
            if (runMode == PirRunMode.SCAN_ONLY && executionType != PirExecutionType.SCHEDULED) {
                retireScanWorkerIfInitialScanIsDone()
            }

            if (executionType.isManual) {
                val batteryOptimizationsEnabled = !context.isIgnoringBatteryOptimizations()
                pixelSender.reportInitialScanDuration(
                    durationMs = currentTimeProvider.currentTimeMillis() - startTimeInMillis,
                    profileQueryCount = profileQueries.size,
                    isPowerSavingEnabled = context.isPowerSavingModeEnabled(),
                    batteryOptimizationsEnabled = batteryOptimizationsEnabled,
                    brokerCount = activeBrokers.size,
                    executionType = executionType,
                    notificationsPermissionGranted = context.areNotificationsPermissionGranted(),
                    isFreeScan = isFreeScan,
                )
            }

            // Removing data requires a subscription, so a scan-only run ends here. Opt-out jobs are never
            // created, leaving nothing for a later run to pick up.
            if (runMode == PirRunMode.SCAN_ONLY) {
                logcat { "PIR-JOB-RUNNER: Scan-only run. Skipping the opt-out phase." }
                pirScanWideEvent.onOptOutSkipped(executionType)
                emitCompletedPixel(
                    context = context,
                    executionType = executionType,
                    startTimeInMillis = startTimeInMillis,
                    totalScanJobs = totalScanJobs,
                    totalOptOutJobs = 0,
                    profileQueryCount = profileQueries.size,
                    brokerCount = activeBrokers.size,
                    isFreeScan = isFreeScan,
                )
                pirScanCompleteNotifier.onRunCompleted(runMode)
                return@withContext Result.success(Unit)
            }

            val formOptOutBrokers = pirRepository.getBrokersForOptOut(true).toSet()
            val activeFormOptOutBrokers = formOptOutBrokers.intersect(activeBrokers)

            if (activeFormOptOutBrokers.isEmpty()) {
                logcat { "PIR-JOB-RUNNER: No active parent brokers available for optout. Completing run." }
                pirScanWideEvent.onOptOutSkipped(executionType)
                emitCompletedPixel(
                    context = context,
                    executionType = executionType,
                    startTimeInMillis = startTimeInMillis,
                    totalScanJobs = totalScanJobs,
                    totalOptOutJobs = 0,
                    profileQueryCount = profileQueries.size,
                    brokerCount = activeBrokers.size,
                    isFreeScan = isFreeScan,
                )
                pirScanCompleteNotifier.onRunCompleted(runMode)
                return@withContext Result.success(Unit)
            }

            pirScanWideEvent.onOptOutStarted(executionType)

            attemptCreateOptOutJobs(activeFormOptOutBrokers)
            val totalOptOutJobs = executeOptOutJobs(context, activeFormOptOutBrokers, onRendererGoneCallback)

            pirScanWideEvent.onOptOutCompleted(executionType = executionType, totalOptOutJobs = totalOptOutJobs)

            logcat { "PIR-JOB-RUNNER: Completed." }
            emitCompletedPixel(
                context = context,
                executionType = executionType,
                startTimeInMillis = startTimeInMillis,
                totalScanJobs = totalScanJobs,
                totalOptOutJobs = totalOptOutJobs,
                profileQueryCount = profileQueries.size,
                brokerCount = activeBrokers.size,
                isFreeScan = isFreeScan,
            )
            pirScanCompleteNotifier.onRunCompleted(runMode)
            return@withContext Result.success(Unit)
        } catch (e: TimeoutCancellationException) {
            pirScanWideEvent.onRunFailed(executionType = executionType, reason = FailureReason.TIMEOUT_CANCELLATION_EXCEPTION)
            throw e
        } catch (e: CancellationException) {
            pirScanWideEvent.onRunCancelled(executionType, PirScanWideEvent.CancellationReason.WORK_STOPPED)
            throw e
        } catch (e: PirRendererGoneException) {
            pixelSender.reportRendererGone(executionType = executionType, didCrash = e.didCrash)
            pirScanWideEvent.onRunFailed(
                executionType = executionType,
                reason = FailureReason.RENDERER_GONE,
                didCrash = e.didCrash,
            )
            return@withContext Result.failure(e)
        } catch (e: Exception) {
            pirScanWideEvent.onRunFailed(executionType = executionType, reason = FailureReason.fromException(e))
            throw e
        }
    }

    private suspend fun storeScanStats(
        startTimeInMillis: Long,
        executionType: PirExecutionType,
    ) {
        val previousRun = pirRepository.latestBackgroundScanRunInMs()

        // The first run will be the starting point of counting the stats (regardless if manual or scheduled)
        if (previousRun == 0L) {
            pirRepository.setLatestBackgroundScanRunInMs(startTimeInMillis)
        } else {
            // We will only update the values on the succeeding background scans only
            if (executionType == PirExecutionType.SCHEDULED) {
                pirRepository.setLatestBackgroundScanRunInMs(startTimeInMillis)
            }
        }
    }

    private suspend fun emitStartPixel(
        context: Context,
        executionType: PirExecutionType,
        profileQueryCount: Int,
        brokerCount: Int,
        isFreeScan: Boolean,
    ) {
        if (executionType.isManual) {
            val isPowerSavingEnabled = context.isPowerSavingModeEnabled()
            pixelSender.reportManualScanStarted(
                isPowerSavingEnabled = isPowerSavingEnabled,
                profileQueryCount = profileQueryCount,
                brokerCount = brokerCount,
                executionType = executionType,
                notificationsPermissionGranted = context.areNotificationsPermissionGranted(),
                isFreeScan = isFreeScan,
            )
        } else {
            pixelSender.reportScheduledScanStarted(profileQueryCount, brokerCount, isFreeScan)
        }
    }

    private suspend fun emitCompletedPixel(
        context: Context,
        executionType: PirExecutionType,
        startTimeInMillis: Long,
        totalScanJobs: Int,
        totalOptOutJobs: Int,
        profileQueryCount: Int,
        brokerCount: Int,
        isFreeScan: Boolean,
    ) {
        val totalTimeMillis = currentTimeProvider.currentTimeMillis() - startTimeInMillis
        if (executionType.isManual) {
            val batteryOptimizationsEnabled = !context.isIgnoringBatteryOptimizations()
            pixelSender.reportManualScanCompleted(
                totalTimeInMillis = totalTimeMillis,
                batteryOptimizationsEnabled = batteryOptimizationsEnabled,
                totalScanJobs = totalScanJobs,
                totalOptOutJobs = totalOptOutJobs,
                profileQueryCount = profileQueryCount,
                brokerCount = brokerCount,
                isPowerSavingEnabled = context.isPowerSavingModeEnabled(),
                executionType = executionType,
                notificationsPermissionGranted = context.areNotificationsPermissionGranted(),
                isFreeScan = isFreeScan,
            )
        } else {
            pixelSender.reportScheduledScanCompleted(
                totalTimeInMillis = totalTimeMillis,
                totalScanJobs = totalScanJobs,
                totalOptOutJobs = totalOptOutJobs,
                profileQueryCount = profileQueryCount,
                brokerCount = brokerCount,
                isFreeScan = isFreeScan,
            )
        }
    }

    private suspend fun obtainProfiles(): List<ProfileQuery> {
        return pirRepository.getAllUserProfileQueries()
    }

    private suspend fun recordFreemiumFirstScanResultIfNeeded(runMode: PirRunMode) {
        if (runMode != PirRunMode.SCAN_ONLY) return
        val storedResult = pirFreemiumDataStore.firstScanResult
        if (storedResult == PirFreemiumFirstScanResult.MATCHES_FOUND) return

        runCatching {
            val result = if (pirRepository.getAllExtractedProfiles().isEmpty()) {
                PirFreemiumFirstScanResult.NO_MATCHES
            } else {
                PirFreemiumFirstScanResult.MATCHES_FOUND
            }
            if (result != storedResult) {
                pirFreemiumDataStore.recordFirstScanResult(result)
                logcat { "PIR-JOB-RUNNER: Recorded freemium first scan result: $result" }
            }
        }.onFailure {
            if (it is CancellationException) throw it
            logcat(ERROR) { "PIR-JOB-RUNNER: Failed to record freemium first scan result: $it" }
        }
    }

    /** The worker exists only to resume an interrupted initial scan, so it goes once there is nothing left to resume. */
    private suspend fun retireScanWorkerIfInitialScanIsDone() {
        if (!pirFreeScanWorkWindow.isOpen()) {
            logcat { "PIR-JOB-RUNNER: Free scan window closed. Retiring the scheduled scan worker." }
            pirScanScheduler.cancelScheduledScanWorker()
        }
    }

    private suspend fun attemptCreateScanJobs(
        activeBrokers: Set<String>,
        profileQueries: List<ProfileQuery>,
    ) {
        logcat { "PIR-JOB-RUNNER: Attempting to create new scan jobs" }
        // No scan jobs mean that this is the first time PIR is being run OR all jobs have been invalidated.
        val toCreate = mutableListOf<ScanJobRecord>()

        profileQueries.filter {
            // we should not create any new scan jobs for deprecated profile queries
            !it.deprecated
        }.forEach { profile ->
            activeBrokers.forEach { broker ->
                if (pirSchedulingRepository.getValidScanJobRecord(broker, profile.id) == null) {
                    toCreate.add(
                        ScanJobRecord(
                            brokerName = broker,
                            userProfileId = profile.id,
                        ),
                    )
                }
            }
        }

        if (toCreate.isNotEmpty()) {
            logcat { "PIR-JOB-RUNNER: New scan job records created. Saving... $toCreate" }
            pirSchedulingRepository.saveScanJobRecords(toCreate)
        } else {
            logcat { "PIR-JOB-RUNNER: No new scan job records created." }
        }
    }

    private suspend fun executeScanJobs(
        context: Context,
        executionType: PirExecutionType,
        eligibleJobs: List<ScanJobRecord>,
        isFreeScan: Boolean,
        onJobCompleted: suspend () -> Unit = {},
        onScanJobsResolved: suspend (Int) -> Unit = {},
        onRendererGone: suspend (Boolean) -> Unit = {},
    ): Int {
        val runType = if (executionType.isManual) {
            RunType.MANUAL
        } else {
            RunType.SCHEDULED
        }
        if (eligibleJobs.isNotEmpty()) {
            logcat { "PIR-JOB-RUNNER: Executing scan for ${eligibleJobs.size} eligible scan jobs." }
            pirScan.executeScanForJobs(eligibleJobs, context, runType, isFreeScan, onJobCompleted, onScanJobsResolved, onRendererGone)
        } else {
            logcat { "PIR-JOB-RUNNER: No eligible scan jobs to execute." }
            onScanJobsResolved(0)
        }
        return eligibleJobs.size
    }

    private suspend fun attemptCreateOptOutJobs(activeFormOptOutBrokers: Set<String>) {
        val toCreate = mutableListOf<OptOutJobRecord>()
        val extractedProfiles = pirRepository.getAllExtractedProfiles()

        extractedProfiles.forEach {
            // we should create new opt-out jobs even for deprecated profile queries that have extracted profiles associated with them
            if (activeFormOptOutBrokers.contains(it.brokerName) &&
                pirSchedulingRepository.getValidOptOutJobRecord(it.dbId, includeDeprecated = true) == null
            ) {
                toCreate.add(
                    OptOutJobRecord(
                        extractedProfileId = it.dbId,
                        brokerName = it.brokerName,
                        userProfileId = it.profileQueryId,
                    ),
                )
            }
        }

        if (toCreate.isNotEmpty()) {
            logcat { "PIR-JOB-RUNNER: New opt-out job records created. Saving... $toCreate" }
            pirSchedulingRepository.saveOptOutJobRecords(toCreate)
        } else {
            logcat { "PIR-JOB-RUNNER: No new opt-out job records created." }
        }
    }

    private suspend fun executeOptOutJobs(
        context: Context,
        activeFormOptOutBrokers: Set<String>,
        onRendererGone: suspend (Boolean) -> Unit,
    ): Int {
        val eligibleJobs = eligibleOptOutJobProvider.getAllEligibleOptOutJobs(currentTimeProvider.currentTimeMillis())
            .filter { activeFormOptOutBrokers.contains(it.brokerName) }
        if (eligibleJobs.isNotEmpty()) {
            logcat { "PIR-JOB-RUNNER: Executing opt-outs for ${eligibleJobs.size} eligible optout jobs." }
            pirOptOut.executeOptOutForJobs(eligibleJobs, context, onRendererGone)
        } else {
            logcat { "PIR-JOB-RUNNER: No eligible opt-out jobs to execute." }
        }
        return eligibleJobs.size
    }

    override fun stop() {
        pirScan.stop()
        pirOptOut.stop()
    }

    private fun Context.isPowerSavingModeEnabled(): Boolean {
        return runCatching {
            (getSystemService(Context.POWER_SERVICE) as PowerManager).isPowerSaveMode
        }.getOrDefault(false)
    }

    private fun Context.areNotificationsPermissionGranted(): Boolean {
        return runCatching {
            NotificationManagerCompat.from(this).areNotificationsEnabled()
        }.getOrDefault(false)
    }

    private suspend fun NetworkProtectionState.safeIsVpnRunning(): Boolean {
        return runCatching { isRunning() }.getOrDefault(false)
    }
}
