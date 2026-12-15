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
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.util.UUID
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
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
    fun whenJobHasNoWorkSpecThenItIsCancelled() {
        jobScheduler.schedule(
            JobInfo.Builder(nextJobId++, ComponentName(context.packageName, WORK_MANAGER_JOB_SERVICE)).setMinimumLatency(HOUR_MS).build(),
        )

        testee.onJobLimitExceeded()

        assertEquals(emptyList<Int>(), pendingJobIds())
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
        verify(pixel).fire(WORK_MANAGER_JOB_LIMIT_EXCEEDED_COUNT, mapOf("orphaned_jobs" to "1_to_50", "scan" to "ok", "process_name" to "main"))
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
        val context: Context = mock { on { packageName } doReturn this@OrphanedJobCleanerTest.context.packageName }
        val cleaner = OrphanedJobCleaner(context, lazyOf(pixel), "main", coroutineRule.testScope, coroutineRule.testDispatcherProvider)
        whenever(context.getSystemService(JobScheduler::class.java)).thenReturn(failingScheduler)

        cleaner.onJobLimitExceeded()

        verify(pixel).fire(
            WORK_MANAGER_JOB_LIMIT_EXCEEDED_COUNT,
            mapOf("orphaned_jobs" to "none", "scan" to "pending_jobs_unavailable", "process_name" to "main"),
        )
    }

    private fun enqueueWork(): UUID {
        val request = OneTimeWorkRequestBuilder<NoOpWorker>().setInitialDelay(1, TimeUnit.HOURS).build()
        workManager.enqueue(request).result.get()
        return request.id
    }

    private fun scheduleJobFor(workSpecId: UUID): Int {
        val jobId = nextJobId++
        jobScheduler.schedule(WorkManagerJobInfos.create(context, workSpecId.toString(), jobId))
        return jobId
    }

    private fun pendingJobIds(): List<Int> = jobScheduler.allPendingJobs.map { it.id }.sorted()

    class NoOpWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
        override fun doWork(): Result = Result.success()
    }

    private companion object {
        const val WORK_MANAGER_JOB_SERVICE = "androidx.work.impl.background.systemjob.SystemJobService"
        val HOUR_MS = TimeUnit.HOURS.toMillis(1)
    }
}
