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
import com.duckduckgo.common.utils.CurrentTimeProvider
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.pir.impl.common.PirJob.RunType.EMAIL_CONFIRMATION
import com.duckduckgo.pir.impl.models.Broker
import com.duckduckgo.pir.impl.models.scheduling.JobRecord.EmailConfirmationJobRecord
import com.duckduckgo.pir.impl.models.scheduling.JobRecord.EmailConfirmationJobRecord.EmailData
import com.duckduckgo.pir.impl.pixels.PirPixelSender
import com.duckduckgo.pir.impl.scheduling.JobRecordUpdater
import com.duckduckgo.pir.impl.store.PirEventsRepository
import com.duckduckgo.pir.impl.store.PirRepository
import com.duckduckgo.pir.impl.store.PirRepository.EmailConfirmationLinkFetchStatus
import com.duckduckgo.pir.impl.store.PirSchedulingRepository
import com.duckduckgo.pir.impl.store.db.EmailConfirmationEventType
import com.duckduckgo.pir.impl.store.db.EventType.EMAIL_CONFIRMATION_COMPLETED
import com.duckduckgo.pir.impl.store.db.EventType.EMAIL_CONFIRMATION_STARTED
import com.duckduckgo.pir.impl.store.db.PirEventLog
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import logcat.logcat
import javax.inject.Inject

interface PirEmailConfirmationJobsRunner {
    suspend fun runEligibleJobs(context: Context): Result<Unit>

    /**
     * Attempts to fetch the email confirmation link for the given job record.
     * This is useful for debug scenarios where you want to manually trigger link fetching.
     *
     * @param jobRecord - The email confirmation job record to fetch the link for
     * @return Result containing the updated job record with the link, or failure if not available
     */
    suspend fun debugFetchLinkForJob(
        jobRecord: EmailConfirmationJobRecord,
    ): Result<EmailConfirmationJobRecord>
}

@ContributesBinding(AppScope::class)
@SingleIn(AppScope::class)
class RealPirEmailConfirmationJobsRunner @Inject constructor(
    private val dispatcherProvider: DispatcherProvider,
    private val pirSchedulingRepository: PirSchedulingRepository,
    private val pirRepository: PirRepository,
    private val jobRecordUpdater: JobRecordUpdater,
    private val emailConfirmation: PirEmailConfirmation,
    private val pirPixelSender: PirPixelSender,
    private val currentTimeProvider: CurrentTimeProvider,
    private val pirEventsRepository: PirEventsRepository,
) : PirEmailConfirmationJobsRunner {
    // Overlapping runs share PirEmailConfirmation, whose cleanup tears down the other run's WebViews.
    private val runMutex = Mutex()
    private var startedTimeMs: Long = 0L
    private var totalFetchAttempts: Int = 0
    private var totalEmailConfirmationJobs: Int = 0

    override suspend fun runEligibleJobs(context: Context): Result<Unit> = runMutex.withLock {
        try {
            totalFetchAttempts = 0
            totalEmailConfirmationJobs = 0

            startedTimeMs = currentTimeProvider.currentTimeMillis()
            pirPixelSender.reportEmailConfirmationStarted()
            pirEventsRepository.saveEventLog(
                PirEventLog(
                    eventTimeInMillis = startedTimeMs,
                    eventType = EMAIL_CONFIRMATION_STARTED,
                ),
            )

            logcat { "PIR-EMAIL-CONFIRMATION: Starting run." }
            val activeBrokersMap = pirRepository.getAllActiveBrokerObjects().associateBy { it.name }

            if (activeBrokersMap.isEmpty()) {
                logcat { "PIR-EMAIL-CONFIRMATION: NO active brokers." }
            } else {
                runEmailConfirmationFetch(activeBrokersMap)
                runEmailConfirmationJobs(context, activeBrokersMap)
                logcat { "PIR-EMAIL-CONFIRMATION: Completed run." }
            }

            handleJobCompleted()
            Result.success(Unit)
        } catch (e: Throwable) {
            // Cleanup happens under the lock so a caller still waiting for it cannot tear down this run.
            emailConfirmation.stop()
            throw e
        }
    }

    override suspend fun debugFetchLinkForJob(
        jobRecord: EmailConfirmationJobRecord,
    ): Result<EmailConfirmationJobRecord> = withContext(dispatcherProvider.io()) {
        logcat { "PIR-EMAIL-CONFIRMATION: Fetching link for job ${jobRecord.extractedProfileId}" }

        val emailDataList = listOf(jobRecord.emailData)
        val statusMap = pirRepository.getEmailConfirmationLinkStatus(emailDataList)

        val status = statusMap[jobRecord.emailData]
        if (status == null) {
            logcat { "PIR-EMAIL-CONFIRMATION: No status returned for email ${jobRecord.emailData.email}" }
            return@withContext Result.failure(IllegalStateException("No status returned"))
        }

        logcat { "PIR-EMAIL-CONFIRMATION: Status for ${jobRecord.emailData.email}: $status" }

        when (status) {
            is EmailConfirmationLinkFetchStatus.Ready -> {
                val link = status.data[KEY_LINK]
                if (link != null) {
                    val updatedRecord = jobRecordUpdater.markEmailConfirmationWithLink(jobRecord.extractedProfileId, link)
                    if (updatedRecord != null) {
                        logcat { "PIR-EMAIL-CONFIRMATION: Link fetched and saved successfully" }
                        return@withContext Result.success(updatedRecord)
                    } else {
                        return@withContext Result.failure(IllegalStateException("Failed to save link"))
                    }
                } else {
                    return@withContext Result.failure(IllegalStateException("Link not found in response data"))
                }
            }

            is EmailConfirmationLinkFetchStatus.Pending -> {
                return@withContext Result.failure(IllegalStateException("Link is still pending"))
            }

            is EmailConfirmationLinkFetchStatus.Error -> {
                return@withContext Result.failure(IllegalStateException("Error: ${status.error}"))
            }

            is EmailConfirmationLinkFetchStatus.Unknown -> {
                return@withContext Result.failure(IllegalStateException("Unknown status: ${status.errorCode}"))
            }
        }
    }

    private suspend fun runEmailConfirmationFetch(activeBrokersMap: Map<String, Broker>) =
        withContext(dispatcherProvider.io()) {
            logcat { "PIR-EMAIL-CONFIRMATION: Attempting to run email confirmation link fetch" }
            val eligibleJobRecordsMap =
                pirSchedulingRepository
                    .getEmailConfirmationJobsWithNoLink()
                    .filter {
                        it.brokerName in activeBrokersMap.keys
                    }.associateBy { it.emailData.email }
            if (eligibleJobRecordsMap.isEmpty()) {
                logcat { "PIR-EMAIL-CONFIRMATION: No fetch to run" }
                return@withContext
            }

            logcat { "PIR-EMAIL-CONFIRMATION: Attempting to fetch ${eligibleJobRecordsMap.size} links" }
            val emailDataForDeletion = mutableListOf<EmailData>()

            eligibleJobRecordsMap.forEach {
                jobRecordUpdater.recordEmailConfirmationFetchAttempt(it.value.extractedProfileId)
            }

            totalFetchAttempts = eligibleJobRecordsMap.size
            pirEventsRepository.saveEmailConfirmationLog(
                eventTimeInMillis = currentTimeProvider.currentTimeMillis(),
                type = EmailConfirmationEventType.LINK_FETCH_ATTEMPT,
                detail = totalFetchAttempts.toString(),
            )

            var ready = 0
            var error = 0

            pirRepository.getEmailConfirmationLinkStatus(eligibleJobRecordsMap.values.map { it.emailData }).forEach {
                val record = eligibleJobRecordsMap[it.key.email]
                if (record == null) {
                    logcat { "PIR-EMAIL-CONFIRMATION: No job record found for email ${it.key.email}, skipping" }
                    return@forEach
                }

                logcat { "PIR-EMAIL-CONFIRMATION: For ${record.emailData} result is ${it.value}" }
                when (val status = it.value) {
                    is EmailConfirmationLinkFetchStatus.Ready -> {
                        status.data[KEY_LINK]?.let { link ->
                            handleLinkReady(record.extractedProfileId, status.emailReceivedAtMs, link, activeBrokersMap[record.brokerName]!!)
                            emailDataForDeletion.add(it.key)
                            ready++
                        }
                    }

                    is EmailConfirmationLinkFetchStatus.Error -> {
                        handleLinkFetchFailed(record.extractedProfileId, status, activeBrokersMap[record.brokerName]!!)
                        emailDataForDeletion.add(it.key)
                        error++
                    }

                    is EmailConfirmationLinkFetchStatus.Unknown -> {
                        handleLinkFetchFailed(record.extractedProfileId, status, activeBrokersMap[record.brokerName]!!)
                        error++
                    }

                    is EmailConfirmationLinkFetchStatus.Pending -> {
                        // no-op, still pending
                    }
                }
            }
            pirEventsRepository.saveEmailConfirmationLog(
                eventTimeInMillis = currentTimeProvider.currentTimeMillis(),
                type = EmailConfirmationEventType.LINK_FETCH_READY,
                detail = ready.toString(),
            )
            pirEventsRepository.saveEmailConfirmationLog(
                eventTimeInMillis = currentTimeProvider.currentTimeMillis(),
                type = EmailConfirmationEventType.LINK_FETCH_ERROR,
                detail = error.toString(),
            )
            attemptDeleteEmailData(emailDataForDeletion)
        }

    private suspend fun handleLinkReady(
        extractedProfileId: Long,
        emailReceivedAtMs: Long,
        link: String,
        broker: Broker,
    ) {
        jobRecordUpdater.markEmailConfirmationWithLink(extractedProfileId, link)
        pirPixelSender.reportEmailConfirmationLinkFetched(
            brokerUrl = broker.url,
            brokerVersion = broker.version,
            linkAgeMs = currentTimeProvider.currentTimeMillis() - emailReceivedAtMs,
        )
    }

    private suspend fun handleLinkFetchFailed(
        extractedProfileId: Long,
        status: EmailConfirmationLinkFetchStatus,
        broker: Broker,
    ) {
        jobRecordUpdater.markEmailConfirmationLinkFetchFailed(extractedProfileId)

        when (status) {
            is EmailConfirmationLinkFetchStatus.Error -> {
                pirPixelSender.reportEmailConfirmationLinkFetchBEError(
                    brokerUrl = broker.url,
                    brokerVersion = broker.version,
                    status = status.statusString,
                    errorCode = status.errorCode,
                )
            }

            is EmailConfirmationLinkFetchStatus.Unknown -> {
                pirPixelSender.reportEmailConfirmationLinkFetchBEError(
                    brokerUrl = broker.url,
                    brokerVersion = broker.version,
                    status = status.statusString,
                    errorCode = status.errorCode,
                )
            }

            else -> {
                // no-op
            }
        }
    }

    private suspend fun attemptDeleteEmailData(emailData: List<EmailData>) {
        logcat { "PIR-EMAIL-CONFIRMATION: Attempting to delete ${emailData.size} email data" }
        if (emailData.isNotEmpty()) {
            pirRepository.deleteEmailData(emailData)
            logcat { "PIR-EMAIL-CONFIRMATION: Deletion complete." }
        }
    }

    private suspend fun runEmailConfirmationJobs(
        context: Context,
        activeBrokersMap: Map<String, Broker>,
    ) {
        logcat { "PIR-EMAIL-CONFIRMATION: Attempting to run email confirmation jobs" }
        val jobsWithLink =
            pirSchedulingRepository.getEmailConfirmationJobsWithLink().filter {
                it.brokerName in activeBrokersMap.keys
            }

        if (jobsWithLink.isNotEmpty()) {
            handleRecordsWithMaxAttempt(activeBrokersMap, jobsWithLink)
            handleEligibleJobRecords(context, jobsWithLink)
        } else {
            logcat { "PIR-EMAIL-CONFIRMATION: No jobs to run." }
        }
    }

    private suspend fun handleRecordsWithMaxAttempt(
        activeBrokersMap: Map<String, Broker>,
        jobsWithLink: List<EmailConfirmationJobRecord>,
    ) {
        logcat { "PIR-EMAIL-CONFIRMATION: Attempting to cleanup records that maxed attempts" }
        val toDelete =
            jobsWithLink.filter {
                it.jobAttemptData.jobAttemptCount >= EMAIL_CONFIRMATION_JOB_MAX_ATTEMPTS
            }

        if (toDelete.isNotEmpty()) {
            logcat { "PIR-EMAIL-CONFIRMATION: Cleaning up ${toDelete.size} records that maxed attempts" }
            toDelete.forEach {
                val broker = activeBrokersMap[it.brokerName]!!
                pirPixelSender.reportEmailConfirmationAttemptRetriesExceeded(
                    brokerUrl = broker.url,
                    brokerVersion = broker.version,
                    actionId = it.jobAttemptData.lastJobAttemptActionId,
                )

                jobRecordUpdater.recordEmailConfirmationAttemptMaxed(it.extractedProfileId)
            }
            pirEventsRepository.saveEmailConfirmationLog(
                eventTimeInMillis = currentTimeProvider.currentTimeMillis(),
                type = EmailConfirmationEventType.EMAIL_CONFIRMATION_MAXED_OUT,
                detail = toDelete.size.toString(),
            )
        } else {
            logcat { "PIR-EMAIL-CONFIRMATION: Nothing to clean" }
        }
    }

    private suspend fun handleEligibleJobRecords(
        context: Context,
        jobsWitLink: List<EmailConfirmationJobRecord>,
    ) {
        logcat { "PIR-EMAIL-CONFIRMATION: Attempting to run email confirmation jobs" }
        val eligibleJobs =
            jobsWitLink.filter {
                it.jobAttemptData.jobAttemptCount < EMAIL_CONFIRMATION_JOB_MAX_ATTEMPTS
            }

        totalEmailConfirmationJobs = eligibleJobs.size

        if (eligibleJobs.isNotEmpty()) {
            logcat { "PIR-EMAIL-CONFIRMATION: Running ${eligibleJobs.size} email confirmation jobs" }
            pirEventsRepository.saveEmailConfirmationLog(
                eventTimeInMillis = currentTimeProvider.currentTimeMillis(),
                type = EmailConfirmationEventType.EMAIL_CONFIRMATION_ATTEMPT,
                detail = eligibleJobs.size.toString(),
            )

            emailConfirmation.executeForEmailConfirmationJobs(
                eligibleJobs,
                context,
                EMAIL_CONFIRMATION,
            )
        } else {
            logcat { "PIR-EMAIL-CONFIRMATION: No email confirmation jobs to run." }
        }
    }

    private suspend fun handleJobCompleted() {
        pirPixelSender.reportEmailConfirmationCompleted(
            totalTimeInMillis = currentTimeProvider.currentTimeMillis() - startedTimeMs,
            totalFetchAttempts = totalFetchAttempts,
            totalEmailConfirmationJobs = totalEmailConfirmationJobs,
        )
        pirEventsRepository.saveEventLog(
            PirEventLog(
                eventTimeInMillis = currentTimeProvider.currentTimeMillis(),
                eventType = EMAIL_CONFIRMATION_COMPLETED,
            ),
        )
    }

    companion object {
        private const val EMAIL_CONFIRMATION_JOB_MAX_ATTEMPTS = 3
        private const val KEY_LINK = "link"
    }
}
