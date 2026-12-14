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

package com.duckduckgo.pir.impl.email

import android.content.Context
import android.os.Process
import androidx.work.WorkerParameters
import androidx.work.multiprocess.RemoteCoroutineWorker
import com.duckduckgo.codegen.annotations.ContributesWorker
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.pir.impl.PirFeatureDataCleaner
import com.duckduckgo.pir.impl.checker.PirEligibility
import com.duckduckgo.pir.impl.checker.PirRunMode
import com.duckduckgo.pir.impl.checker.PirWorkHandler
import com.duckduckgo.pir.impl.checker.runModeOrNull
import com.duckduckgo.pir.impl.scan.PirScanScheduler
import com.duckduckgo.pir.impl.store.PirSchedulingRepository
import com.duckduckgo.pir.impl.wideevents.PirScanWideEvent.CancellationReason
import kotlinx.coroutines.flow.firstOrNull
import logcat.logcat
import javax.inject.Inject

@ContributesWorker(AppScope::class)
class PirEmailConfirmationRemoteWorker(
    private val context: Context,
    workerParameters: WorkerParameters,
) : RemoteCoroutineWorker(context, workerParameters) {
    @Inject
    lateinit var pirEmailConfirmationJobsRunner: PirEmailConfirmationJobsRunner

    @Inject
    lateinit var dispatcherProvider: DispatcherProvider

    @Inject
    lateinit var pirWorkHandler: PirWorkHandler

    @Inject
    lateinit var pirFeatureDataCleaner: PirFeatureDataCleaner

    @Inject
    lateinit var pirScanScheduler: PirScanScheduler

    @Inject
    lateinit var pirSchedulingRepository: PirSchedulingRepository

    override suspend fun doRemoteWork(): Result {
        logcat { "PIR-WORKER ($this}: doRemoteWork ${Process.myPid()}" }
        return try {
            val eligibility = pirWorkHandler.canRunPir().firstOrNull()
            if (eligibility is PirEligibility.Disabled) {
                logcat { "PIR-WORKER ($this}: PIR not allowed to run!" }
                pirWorkHandler.cancelWork(CancellationReason.fromDisabledReason(eligibility.reason))
                pirFeatureDataCleaner.removeAllData()
                return Result.failure()
            }

            val runMode = eligibility.runModeOrNull
            if (runMode == null) {
                // Unresolved, not disabled: skip this run only, or one empty emission would cancel a
                // paying subscriber's confirmation work forever since nothing else reschedules it.
                logcat { "PIR-WORKER ($this}: Eligibility unresolved this run, skipping without cancelling" }
                return Result.success()
            }

            if (runMode != PirRunMode.SCAN_AND_OPT_OUT) {
                // A lapsed subscriber falls back to SCAN_ONLY still holding this worker from when they paid.
                logcat { "PIR-WORKER ($this}: Scan-only user, retiring email confirmation work" }
                pirScanScheduler.cancelScheduledEmailConfirmation()
                return Result.success()
            }

            val followUpForProfileId = inputData.getLong(KEY_EXTRACTED_PROFILE_ID, NO_EXTRACTED_PROFILE_ID)
            if (followUpForProfileId != NO_EXTRACTED_PROFILE_ID &&
                pirSchedulingRepository.getEmailConfirmationJob(followUpForProfileId) == null
            ) {
                logcat { "PIR-WORKER ($this}: No email confirmation pending for $followUpForProfileId, skipping follow-up" }
                return Result.success()
            }

            val result = pirEmailConfirmationJobsRunner.runEligibleJobs(context.applicationContext)

            if (result.isSuccess) {
                logcat { "PIR-WORKER ($this}: Successfully completed!" }
                Result.success()
            } else {
                logcat { "PIR-WORKER ($this}: Failed to complete." }
                Result.failure()
            }
        } catch (_: Exception) {
            // The runner cleans up its own run; this worker may never have held the run lock.
            logcat { "PIR-WORKER ($this}: Exception occurred, failing this run" }
            Result.failure()
        }
    }

    companion object {
        internal const val TAG_EMAIL_CONFIRMATION = "TAG-PIR-EMAIL-CONFIRMATION"
        internal const val TAG_EMAIL_CONFIRMATION_FOLLOW_UP = "TAG-PIR-EMAIL-CONFIRMATION-FOLLOW-UP"
        internal const val KEY_EXTRACTED_PROFILE_ID = "extractedProfileId"
        private const val NO_EXTRACTED_PROFILE_ID = -1L
    }
}
