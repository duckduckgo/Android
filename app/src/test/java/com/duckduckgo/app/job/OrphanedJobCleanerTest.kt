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

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import androidx.work.impl.WorkManagerImpl
import androidx.work.impl.background.systemjob.WorkManagerJobInfos
import androidx.work.testing.WorkManagerTestInitHelper
import com.duckduckgo.app.pixels.AppPixelName.WORK_MANAGER_JOB_LIMIT_EXCEEDED_COUNT
import com.duckduckgo.app.pixels.AppPixelName.WORK_MANAGER_JOB_LIMIT_EXCEEDED_DAILY
import com.duckduckgo.app.pixels.AppPixelName.WORK_MANAGER_ORPHANED_JOBS_BY_WORKER
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Daily
import com.duckduckgo.common.test.CoroutineTestRule
import com.google.common.util.concurrent.ListenableFuture
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.clearInvocations
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.annotation.Config
import java.util.UUID
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
@Config(sdk = [28])
class OrphanedJobCleanerTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val jobScheduler = context.getSystemService(JobScheduler::class.java)
    private val pixel: Pixel = mock()
    private lateinit var workManager: WorkManager
    private lateinit var testee: OrphanedJobCleaner
    private var nextJobId = 1

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        workManager = WorkManager.getInstance(context)
        testee = OrphanedJobCleaner(
            context = context,
            pixel = lazyOf(pixel),
            processName = "main",
            appCoroutineScope = coroutineRule.testScope,
            dispatcherProvider = coroutineRule.testDispatcherProvider,
        )
    }

    @Test
    fun whenJobBelongsToEnqueuedWorkThenItIsKept() {
        val jobId = scheduleJobFor(enqueueWork())

        testee.onJobLimitExceeded()

        assertEquals(listOf(jobId), pendingJobIds())
    }

    @Test
    fun whenUpdatedWorkHasMultipleJobsThenOnlyEarlierGenerationsAreCancelled() {
        val id = enqueueWork()
        scheduleJobFor(id)
        repeat(2) {
            val update = OneTimeWorkRequestBuilder<NoOpWorker>().setId(id).setInitialDelay(1, TimeUnit.HOURS).build()
            workManager.updateWork(update).get()
        }
        assertEquals(2, workManager.getWorkInfoById(id).get()!!.generation)
        scheduleJobFor(id, generation = 1)
        val current = scheduleJobFor(id, generation = 2)
        val newer = scheduleJobFor(id, generation = 3)

        testee.onJobLimitExceeded()

        assertEquals(listOf(current, newer), pendingJobIds())
    }

    @Test
    fun whenEarlierGenerationIsStillRunningThenItsJobIsKept() {
        val id = UUID.randomUUID()
        val running = scheduleJobFor(id)
        val info = WorkInfo(id, WorkInfo.State.RUNNING, emptySet(), generation = 1)
        val future: ListenableFuture<WorkInfo?> = mock { on { get() } doReturn info }
        WorkManagerImpl.setDelegate(mock { on { getWorkInfoById(id) } doReturn future })

        testee.onJobLimitExceeded()

        assertEquals(listOf(running), pendingJobIds())
    }

    @Test
    fun whenWorkIdOrGenerationCannotBeVerifiedThenItsJobIsKept() {
        val malformed = WorkManagerJobInfos.create(context, "invalid", 1)
        val unknownGeneration = WorkManagerJobInfos.create(context, UUID.randomUUID().toString(), 2)
        unknownGeneration.extras.remove("EXTRA_WORK_SPEC_GENERATION")
        jobScheduler.schedule(malformed)
        jobScheduler.schedule(unknownGeneration)

        testee.onJobLimitExceeded()

        assertEquals(listOf(1, 2), pendingJobIds())
    }

    @Test
    fun whenJobIdIsReusedDuringCleanupThenReplacementIsKept() {
        val id = UUID.randomUUID().toString()
        val oldJob = WorkManagerJobInfos.create(context, id, 1)
        val replacement = WorkManagerJobInfos.create(context, id, 1, generation = 1)
        val scheduler: JobScheduler = mock {
            on { allPendingJobs } doReturn listOf(oldJob)
            on { getPendingJob(1) } doReturn replacement
        }

        cleanerWith(scheduler).onJobLimitExceeded()

        verify(scheduler, never()).cancel(any())
    }

    @Test
    fun whenCancellationFailsThenTheJobIsNotCountedAsCancelled() {
        val job = WorkManagerJobInfos.create(context, UUID.randomUUID().toString(), 1)
        val scheduler: JobScheduler = mock {
            on { allPendingJobs } doReturn listOf(job)
            on { getPendingJob(1) } doReturn job
            on { cancel(1) } doThrow SecurityException()
        }

        cleanerWith(scheduler).onJobLimitExceeded()

        verify(pixel).fire(WORK_MANAGER_JOB_LIMIT_EXCEEDED_COUNT, mapOf("orphaned_jobs" to "none", "scan" to "partial", "process_name" to "main"))
    }

    @Test
    fun whenWorkIsNotInTheDatabaseThenItsJobIsCancelled() {
        scheduleJobFor(UUID.randomUUID())

        testee.onJobLimitExceeded()

        assertEquals(emptyList<Int>(), pendingJobIds())
    }

    @Test
    fun whenWorkIsFinishedThenItsJobIsCancelled() {
        val cancelled = enqueueWork()
        scheduleJobFor(cancelled)
        workManager.cancelWorkById(cancelled).result.get()

        testee.onJobLimitExceeded()

        assertEquals(emptyList<Int>(), pendingJobIds())
    }

    @Test
    fun whenJobHasNoWorkSpecThenItIsKept() {
        jobScheduler.schedule(
            JobInfo.Builder(nextJobId++, ComponentName(context.packageName, WORK_MANAGER_JOB_SERVICE)).setMinimumLatency(HOUR_MS).build(),
        )

        testee.onJobLimitExceeded()

        assertEquals(listOf(1), pendingJobIds())
    }

    @Test
    fun whenJobIsNotOwnedByWorkManagerThenItIsKept() {
        val jobId = nextJobId++
        jobScheduler.schedule(
            JobInfo.Builder(jobId, ComponentName(context.packageName, "com.example.OtherJobService")).setMinimumLatency(HOUR_MS).build(),
        )

        testee.onJobLimitExceeded()

        assertEquals(listOf(jobId), pendingJobIds())
    }

    @Test
    fun whenOrphansAreFoundThenOnlyOrphanedJobsAreCancelledAndCountIsReportedInABucket() {
        val trackedJob = scheduleJobFor(enqueueWork())
        repeat(3) { scheduleJobFor(UUID.randomUUID()) }

        testee.onJobLimitExceeded()

        val params = mapOf("orphaned_jobs" to "1_to_50", "scan" to "ok", "process_name" to "main")
        assertEquals(listOf(trackedJob), pendingJobIds())
        verify(pixel).fire(WORK_MANAGER_JOB_LIMIT_EXCEEDED_COUNT, params)
        verify(pixel).fire(WORK_MANAGER_JOB_LIMIT_EXCEEDED_DAILY, params, emptyMap(), Daily())
    }

    @Test
    fun whenProcessIsOutsideTheAllowlistThenPixelReportsUnknown() {
        val cleaner = OrphanedJobCleaner(context, lazyOf(pixel), ":other", coroutineRule.testScope, coroutineRule.testDispatcherProvider)

        cleaner.onJobLimitExceeded()

        verify(pixel).fire(WORK_MANAGER_JOB_LIMIT_EXCEEDED_COUNT, mapOf("orphaned_jobs" to "none", "scan" to "ok", "process_name" to "UNKNOWN"))
    }

    @Test
    fun whenThereAreNoOrphansThenPixelReportsNone() {
        scheduleJobFor(enqueueWork())

        testee.onJobLimitExceeded()

        verify(pixel).fire(WORK_MANAGER_JOB_LIMIT_EXCEEDED_COUNT, mapOf("orphaned_jobs" to "none", "scan" to "ok", "process_name" to "main"))
    }

    @Test
    fun whenHandlerIsInvokedRepeatedlyThenCleansAndReportsOnce() {
        val trackedJob = scheduleJobFor(enqueueWork())
        scheduleJobFor(UUID.randomUUID())

        testee.onJobLimitExceeded()
        val laterOrphan = scheduleJobFor(UUID.randomUUID())
        testee.onJobLimitExceeded()
        testee.onJobLimitExceeded()

        assertEquals(listOf(trackedJob, laterOrphan), pendingJobIds())
        verify(pixel, times(1)).fire(eq(WORK_MANAGER_JOB_LIMIT_EXCEEDED_COUNT), any(), any(), any())
        verify(pixel, times(1)).fire(eq(WORK_MANAGER_JOB_LIMIT_EXCEEDED_DAILY), any(), any(), any())
    }

    @Test
    fun whenWorkStateCannotBeReadThenItsJobIsKeptAndOthersAreStillCleaned() {
        val unreadable = UUID.randomUUID()
        val unreadableJob = scheduleJobFor(unreadable)
        scheduleJobFor(UUID.randomUUID())
        val failingFuture: ListenableFuture<WorkInfo?> = mock { on { get() } doThrow ExecutionException(IllegalStateException("db")) }
        val missingFuture: ListenableFuture<WorkInfo?> = mock { on { get() } doReturn null }
        val delegate: WorkManagerImpl = mock {
            on { getWorkInfoById(any()) } doReturn missingFuture
            on { getWorkInfoById(unreadable) } doReturn failingFuture
        }
        WorkManagerImpl.setDelegate(delegate)

        testee.onJobLimitExceeded()

        assertEquals(listOf(unreadableJob), pendingJobIds())
        verify(pixel).fire(WORK_MANAGER_JOB_LIMIT_EXCEEDED_COUNT, mapOf("orphaned_jobs" to "1_to_50", "scan" to "partial", "process_name" to "main"))
    }

    @Test
    fun whenWorkManagerIsUnavailableThenNothingIsCancelledAndScanIsReportedAsUnavailable() {
        val job = scheduleJobFor(UUID.randomUUID())
        WorkManagerImpl.setDelegate(null)

        testee.onJobLimitExceeded()

        assertEquals(listOf(job), pendingJobIds())
        verify(pixel).fire(
            WORK_MANAGER_JOB_LIMIT_EXCEEDED_COUNT,
            mapOf("orphaned_jobs" to "none", "scan" to "pending_jobs_unavailable", "process_name" to "main"),
        )
    }

    @Test
    fun whenReportingFailsThenNothingIsThrown() {
        whenever(pixel.fire(eq(WORK_MANAGER_JOB_LIMIT_EXCEEDED_COUNT), any(), any(), any())).thenThrow(IllegalStateException("boom"))

        testee.onJobLimitExceeded()

        verify(pixel).fire(eq(WORK_MANAGER_JOB_LIMIT_EXCEEDED_COUNT), any(), any(), any())
    }

    @Test
    fun whenPendingJobsCannotBeReadThenNothingIsCancelledAndScanIsReportedAsUnavailable() {
        val failingScheduler: JobScheduler = mock { on { allPendingJobs } doThrow SecurityException("blocked") }

        cleanerWith(failingScheduler).onJobLimitExceeded()

        verify(pixel).fire(
            WORK_MANAGER_JOB_LIMIT_EXCEEDED_COUNT,
            mapOf("orphaned_jobs" to "none", "scan" to "pending_jobs_unavailable", "process_name" to "main"),
        )
    }

    @Test
    @Config(sdk = [34])
    fun whenSupersededGenerationIsInWorkManagerNamespaceThenItIsCancelledThroughTheNamespaceScheduler() {
        val id = enqueueWork()
        repeat(2) { updateWork(id) }
        val superseded = WorkManagerJobInfos.create(context, id.toString(), 1, generation = 1)
        val current = WorkManagerJobInfos.create(context, id.toString(), 2, generation = 2)
        val orphan = WorkManagerJobInfos.create(context, UUID.randomUUID().toString(), 3)
        val namespaced: JobScheduler = mock {
            on { getPendingJob(1) } doReturn superseded
            on { getPendingJob(3) } doReturn orphan
        }
        val scheduler: JobScheduler = mock {
            on { pendingJobsInAllNamespaces } doReturn mapOf(WORK_MANAGER_NAMESPACE to listOf(superseded, current, orphan))
            on { forNamespace(WORK_MANAGER_NAMESPACE) } doReturn namespaced
        }

        cleanerWith(scheduler).onJobLimitExceeded()

        verify(scheduler).forNamespace(WORK_MANAGER_NAMESPACE)
        verify(namespaced).getPendingJob(1)
        verify(namespaced).cancel(1)
        verify(namespaced).cancel(3)
        verify(namespaced, never()).cancel(2)
        verify(scheduler, never()).cancel(any())
    }

    @Test
    @Config(sdk = [34])
    fun whenEarlierGenerationIsRunningInWorkManagerNamespaceThenItsJobIsKept() {
        val id = UUID.randomUUID()
        val running = WorkManagerJobInfos.create(context, id.toString(), 1)
        val info = WorkInfo(id, WorkInfo.State.RUNNING, emptySet(), generation = 1)
        val future: ListenableFuture<WorkInfo?> = mock { on { get() } doReturn info }
        WorkManagerImpl.setDelegate(mock { on { getWorkInfoById(id) } doReturn future })
        val namespaced: JobScheduler = mock { on { getPendingJob(1) } doReturn running }
        val scheduler: JobScheduler = mock {
            on { pendingJobsInAllNamespaces } doReturn mapOf(WORK_MANAGER_NAMESPACE to listOf(running))
            on { forNamespace(WORK_MANAGER_NAMESPACE) } doReturn namespaced
        }

        cleanerWith(scheduler).onJobLimitExceeded()

        verify(namespaced, never()).cancel(any())
    }

    @Test
    @Config(sdk = [34])
    fun whenJobsAreInOtherNamespacesThenOnlyWorkManagerJobsAreScannedThroughTheirOwnScheduler() {
        val foreignJob = JobInfo.Builder(1, ComponentName(context.packageName, "com.example.OtherJobService")).setMinimumLatency(HOUR_MS).build()
        val defaultOrphan = WorkManagerJobInfos.create(context, UUID.randomUUID().toString(), 2)
        val otherOrphan = WorkManagerJobInfos.create(context, UUID.randomUUID().toString(), 3)
        val other: JobScheduler = mock {
            on { getPendingJob(1) } doReturn foreignJob
            on { getPendingJob(3) } doReturn otherOrphan
        }
        val scheduler: JobScheduler = mock {
            on { pendingJobsInAllNamespaces } doReturn mapOf(
                null to listOf(defaultOrphan),
                "other" to listOf(foreignJob, otherOrphan),
            )
            on { forNamespace("other") } doReturn other
            on { getPendingJob(2) } doReturn defaultOrphan
        }

        cleanerWith(scheduler).onJobLimitExceeded()

        verify(scheduler).cancel(2)
        verify(other).cancel(3)
        verify(other, never()).cancel(1)
        verify(scheduler, never()).cancel(1)
        verify(scheduler, never()).cancel(3)
        verify(other, never()).cancel(2)
    }

    @Test
    @Config(sdk = [34])
    fun whenRecheckFindsReplacementInNamespaceThenItIsKept() {
        val id = UUID.randomUUID().toString()
        val oldJob = WorkManagerJobInfos.create(context, id, 1)
        val replacement = WorkManagerJobInfos.create(context, id, 1, generation = 1)
        val namespaced: JobScheduler = mock { on { getPendingJob(1) } doReturn replacement }
        val scheduler: JobScheduler = mock {
            on { pendingJobsInAllNamespaces } doReturn mapOf(WORK_MANAGER_NAMESPACE to listOf(oldJob))
            on { forNamespace(WORK_MANAGER_NAMESPACE) } doReturn namespaced
        }

        cleanerWith(scheduler).onJobLimitExceeded()

        verify(namespaced, never()).cancel(any())
        verify(scheduler, never()).cancel(any())
    }

    @Test
    fun whenOrphansBelongToDifferentWorkersAndReasonsThenOnePixelIsFiredPerGroup() {
        val keptJob = scheduleJobFor(enqueueWork(tag = SYNC_WORKER))
        repeat(2) { finishedWork(tag = SYNC_WORKER).also { scheduleJobFor(it) } }
        val superseded = enqueueWork()
        repeat(2) { updateWork(superseded) }
        scheduleJobFor(superseded, generation = 0)
        scheduleJobFor(superseded, generation = 2)
        repeat(7) { scheduleJobFor(UUID.randomUUID()) }

        testee.onJobLimitExceeded()

        assertEquals(2, pendingJobIds().size)
        assertEquals(true, keptJob in pendingJobIds())
        verify(pixel).fire(WORK_MANAGER_ORPHANED_JOBS_BY_WORKER, byWorker("sync_background", "finished_work", "2_to_5"))
        verify(pixel).fire(WORK_MANAGER_ORPHANED_JOBS_BY_WORKER, byWorker("other", "superseded_generation", "1"))
        verify(pixel).fire(WORK_MANAGER_ORPHANED_JOBS_BY_WORKER, byWorker("unknown", "missing_work", "6_to_20"))
        verify(pixel, times(3)).fire(eq(WORK_MANAGER_ORPHANED_JOBS_BY_WORKER), any(), any(), any())
    }

    @Test
    fun whenFinishedWorkHasNoKnownWorkerTagThenWorkerIsReportedAsOther() {
        scheduleJobFor(finishedWork())

        testee.onJobLimitExceeded()

        verify(pixel).fire(WORK_MANAGER_ORPHANED_JOBS_BY_WORKER, byWorker("other", "finished_work", "1"))
    }

    @Test
    fun whenWorkIsMissingThenWorkerIsReportedAsUnknown() {
        scheduleJobFor(UUID.randomUUID())

        testee.onJobLimitExceeded()

        verify(pixel).fire(WORK_MANAGER_ORPHANED_JOBS_BY_WORKER, byWorker("unknown", "missing_work", "1"))
    }

    @Test
    fun whenGroupSizeCrossesBucketBoundariesThenItIsReportedInTheMatchingBucket() {
        val expected = listOf(1 to "1", 2 to "2_to_5", 5 to "2_to_5", 6 to "6_to_20", 20 to "6_to_20", 21 to "over_20")

        expected.forEach { (count, bucket) ->
            clearInvocations(pixel)
            repeat(count) { scheduleJobFor(UUID.randomUUID()) }
            cleanerWith(jobScheduler).onJobLimitExceeded()

            verify(pixel).fire(WORK_MANAGER_ORPHANED_JOBS_BY_WORKER, byWorker("unknown", "missing_work", bucket))
        }
    }

    @Test
    fun whenNothingIsCancelledThenNoPixelIsFiredByWorker() {
        scheduleJobFor(enqueueWork(tag = SYNC_WORKER))

        testee.onJobLimitExceeded()

        verify(pixel, never()).fire(eq(WORK_MANAGER_ORPHANED_JOBS_BY_WORKER), any(), any(), any())
    }

    @Test
    fun whenEarlierGenerationIsStillRunningThenItIsNotReportedByWorker() {
        val id = UUID.randomUUID()
        scheduleJobFor(id)
        val info = WorkInfo(id, WorkInfo.State.RUNNING, setOf(SYNC_WORKER), generation = 1)
        val future: ListenableFuture<WorkInfo?> = mock { on { get() } doReturn info }
        WorkManagerImpl.setDelegate(mock { on { getWorkInfoById(id) } doReturn future })

        testee.onJobLimitExceeded()

        verify(pixel, never()).fire(eq(WORK_MANAGER_ORPHANED_JOBS_BY_WORKER), any(), any(), any())
    }

    @Test
    fun whenCancellationFailsThenTheJobIsNotReportedByWorker() {
        val job = WorkManagerJobInfos.create(context, UUID.randomUUID().toString(), 1)
        val scheduler: JobScheduler = mock {
            on { allPendingJobs } doReturn listOf(job)
            on { getPendingJob(1) } doReturn job
            on { cancel(1) } doThrow SecurityException()
        }

        cleanerWith(scheduler).onJobLimitExceeded()

        verify(pixel, never()).fire(eq(WORK_MANAGER_ORPHANED_JOBS_BY_WORKER), any(), any(), any())
    }

    @Test
    fun whenOverallPixelFailsThenTheWorkerPixelIsStillFired() {
        whenever(pixel.fire(eq(WORK_MANAGER_JOB_LIMIT_EXCEEDED_COUNT), any(), any(), any())).thenThrow(IllegalStateException("boom"))
        scheduleJobFor(UUID.randomUUID())

        testee.onJobLimitExceeded()

        verify(pixel).fire(WORK_MANAGER_ORPHANED_JOBS_BY_WORKER, byWorker("unknown", "missing_work", "1"))
    }

    @Test
    fun whenProcessIsOutsideTheAllowlistThenWorkerPixelReportsUnknownProcess() {
        val cleaner = OrphanedJobCleaner(context, lazyOf(pixel), ":other", coroutineRule.testScope, coroutineRule.testDispatcherProvider)
        scheduleJobFor(UUID.randomUUID())

        cleaner.onJobLimitExceeded()

        verify(pixel).fire(WORK_MANAGER_ORPHANED_JOBS_BY_WORKER, byWorker("unknown", "missing_work", "1", process = "UNKNOWN"))
    }

    @Test
    @Config(sdk = [34])
    fun whenOrphansAreInWorkManagerNamespaceThenTheyAreReportedByWorkerAndReason() {
        val id = enqueueWork(tag = SYNC_WORKER)
        repeat(2) { updateWork(id) }
        val superseded = WorkManagerJobInfos.create(context, id.toString(), 1, generation = 1)
        val current = WorkManagerJobInfos.create(context, id.toString(), 2, generation = 2)
        val missing = WorkManagerJobInfos.create(context, UUID.randomUUID().toString(), 3)
        val namespaced: JobScheduler = mock {
            on { getPendingJob(1) } doReturn superseded
            on { getPendingJob(3) } doReturn missing
        }
        val scheduler: JobScheduler = mock {
            on { pendingJobsInAllNamespaces } doReturn mapOf(WORK_MANAGER_NAMESPACE to listOf(superseded, current, missing))
            on { forNamespace(WORK_MANAGER_NAMESPACE) } doReturn namespaced
        }

        cleanerWith(scheduler).onJobLimitExceeded()

        verify(pixel).fire(WORK_MANAGER_ORPHANED_JOBS_BY_WORKER, byWorker("other", "superseded_generation", "1"))
        verify(pixel).fire(WORK_MANAGER_ORPHANED_JOBS_BY_WORKER, byWorker("unknown", "missing_work", "1"))
        verify(pixel, times(2)).fire(eq(WORK_MANAGER_ORPHANED_JOBS_BY_WORKER), any(), any(), any())
    }

    @Test
    fun whenOneWorkerPixelFailsThenTheRemainingGroupsAreStillFired() {
        whenever(pixel.fire(eq(WORK_MANAGER_ORPHANED_JOBS_BY_WORKER), eq(byWorker("other", "finished_work", "1")), any(), any()))
            .thenThrow(IllegalStateException("boom"))
        scheduleJobFor(finishedWork())
        scheduleJobFor(UUID.randomUUID())

        testee.onJobLimitExceeded()

        verify(pixel).fire(WORK_MANAGER_ORPHANED_JOBS_BY_WORKER, byWorker("unknown", "missing_work", "1"))
    }

    private fun byWorker(worker: String, reason: String, bucket: String, process: String = "main") = mapOf(
        "worker" to worker,
        "reason" to reason,
        "jobs_in_group" to bucket,
        "process_name" to process,
    )

    private fun finishedWork(tag: String? = null): UUID {
        val id = enqueueWork(tag)
        workManager.cancelWorkById(id).result.get()
        return id
    }

    private fun cleanerWith(scheduler: JobScheduler): OrphanedJobCleaner {
        val context: Context = mock { on { packageName } doReturn this@OrphanedJobCleanerTest.context.packageName }
        whenever(context.getSystemService(JobScheduler::class.java)).thenReturn(scheduler)
        return OrphanedJobCleaner(context, lazyOf(pixel), "main", coroutineRule.testScope, coroutineRule.testDispatcherProvider)
    }

    private fun updateWork(id: UUID) {
        val update = OneTimeWorkRequestBuilder<NoOpWorker>().setId(id).setInitialDelay(1, TimeUnit.HOURS).build()
        workManager.updateWork(update).get()
    }

    private fun enqueueWork(tag: String? = null): UUID {
        val builder = OneTimeWorkRequestBuilder<NoOpWorker>().setInitialDelay(1, TimeUnit.HOURS)
        if (tag != null) builder.addTag(tag)
        val request = builder.build()
        workManager.enqueue(request).result.get()
        return request.id
    }

    private fun scheduleJobFor(workSpecId: UUID, generation: Int = 0): Int {
        val jobId = nextJobId++
        jobScheduler.schedule(WorkManagerJobInfos.create(context, workSpecId.toString(), jobId, generation))
        return jobId
    }

    private fun pendingJobIds(): List<Int> = jobScheduler.allPendingJobs.map { it.id }.sorted()

    class NoOpWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
        override fun doWork(): Result = Result.success()
    }

    private companion object {
        const val WORK_MANAGER_NAMESPACE = "androidx.work.systemjobscheduler"
        const val WORK_MANAGER_JOB_SERVICE = "androidx.work.impl.background.systemjob.SystemJobService"
        const val SYNC_WORKER = "com.duckduckgo.sync.impl.triggers.SyncBackgroundWorker"
        val HOUR_MS = TimeUnit.HOURS.toMillis(1)
    }
}
