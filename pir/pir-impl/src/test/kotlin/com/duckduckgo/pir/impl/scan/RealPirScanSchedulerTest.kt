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

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.multiprocess.RemoteListenableWorker
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.common.utils.CurrentTimeProvider
import com.duckduckgo.pir.impl.email.PirEmailConfirmationRemoteWorker
import com.duckduckgo.pir.impl.pixels.PirBackgroundScanStatsWorker
import com.duckduckgo.pir.impl.pixels.PirCustomStatsWorker
import com.duckduckgo.pir.impl.pixels.PirPixelSender
import com.duckduckgo.pir.impl.store.PirEventsRepository
import com.duckduckgo.pir.impl.store.db.EventType
import com.duckduckgo.pir.impl.store.db.PirEventLog
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds

@RunWith(AndroidJUnit4::class)
class RealPirScanSchedulerTest {
    private lateinit var testee: RealPirScanScheduler
    private val mockAppBuildConfig: AppBuildConfig = mock()
    private val mockWorkManager: WorkManager = mock()
    private val testDispatcher = StandardTestDispatcher()
    private val testScope = TestScope(testDispatcher)
    private val mockCurrentTimeProvider: CurrentTimeProvider = mock()
    private val mockPirPixelSender: PirPixelSender = mock()
    private val mockEventsRepository: PirEventsRepository = mock()
    private val mockContext: Context = mock()

    @Before
    fun setUp() {
        whenever(mockAppBuildConfig.applicationId).thenReturn("com.test.app")
        whenever(mockCurrentTimeProvider.currentTimeMillis()).thenReturn(12345678L)

        testee = RealPirScanScheduler(
            appBuildConfig = mockAppBuildConfig,
            workManager = mockWorkManager,
            coroutineScope = testScope,
            currentTimeProvider = mockCurrentTimeProvider,
            pirPixelSender = mockPirPixelSender,
            eventsRepository = mockEventsRepository,
        )
    }

    @Test
    fun whenScheduleScansThenSchedulesAllThreeWorkers() {
        testee.scheduleScans()

        val tagCaptor = argumentCaptor<String>()
        verify(mockWorkManager, times(4)).enqueueUniquePeriodicWork(
            tagCaptor.capture(),
            eq(ExistingPeriodicWorkPolicy.UPDATE),
            any<PeriodicWorkRequest>(),
        )

        val tags = tagCaptor.allValues
        assertTrue(tags.contains(PirScheduledScanRemoteWorker.TAG_SCHEDULED_SCAN))
        assertTrue(tags.contains(PirEmailConfirmationRemoteWorker.TAG_EMAIL_CONFIRMATION))
        assertTrue(tags.contains(PirCustomStatsWorker.TAG_PIR_RECURRING_CUSTOM_STATS))
        assertTrue(tags.contains(PirBackgroundScanStatsWorker.TAG_PIR_BACKGROUND_STATS_DAILY))
    }

    @Test
    fun whenScheduleScansThenReportsScheduledScanPixel() {
        testee.scheduleScans()

        verify(mockPirPixelSender).reportScheduledScanScheduled()
    }

    @Test
    fun whenScheduleScansThenSavesScheduledScanEventLog() = runTest {
        testee.scheduleScans()

        testDispatcher.scheduler.advanceUntilIdle()

        val eventCaptor = argumentCaptor<PirEventLog>()
        verify(mockEventsRepository).saveEventLog(eventCaptor.capture())

        assertEquals(EventType.SCHEDULED_SCAN_SCHEDULED, eventCaptor.firstValue.eventType)
        assertEquals(12345678L, eventCaptor.firstValue.eventTimeInMillis)
    }

    @Test
    fun whenScheduleScansThenUsesUpdatePolicy() {
        testee.scheduleScans()

        val policyCaptor = argumentCaptor<ExistingPeriodicWorkPolicy>()
        verify(mockWorkManager, times(4)).enqueueUniquePeriodicWork(
            any(),
            policyCaptor.capture(),
            any<PeriodicWorkRequest>(),
        )

        policyCaptor.allValues.forEach { policy ->
            assertEquals(ExistingPeriodicWorkPolicy.UPDATE, policy)
        }
    }

    @Test
    fun whenScheduleScansThenSchedulesScheduledScanWorker() {
        testee.scheduleScans()

        verify(mockWorkManager).enqueueUniquePeriodicWork(
            eq(PirScheduledScanRemoteWorker.TAG_SCHEDULED_SCAN),
            any(),
            any<PeriodicWorkRequest>(),
        )
    }

    @Test
    fun whenScheduleScansThenScheduledScanWorkRequiresCharging() {
        testee.scheduleScans()

        val scheduledScan = capturePeriodicWorkRequests().getValue(PirScheduledScanRemoteWorker.TAG_SCHEDULED_SCAN)

        assertTrue(scheduledScan.workSpec.constraints.requiresCharging())
    }

    @Test
    fun whenScheduleScansThenScheduledScanWorkStillRequiresConnectedNetwork() {
        testee.scheduleScans()

        val scheduledScan = capturePeriodicWorkRequests().getValue(PirScheduledScanRemoteWorker.TAG_SCHEDULED_SCAN)

        assertEquals(NetworkType.CONNECTED, scheduledScan.workSpec.constraints.requiredNetworkType)
    }

    @Test
    fun whenScheduleScansThenEmailConfirmationWorkDoesNotRequireCharging() {
        testee.scheduleScans()

        val emailConfirmation = capturePeriodicWorkRequests().getValue(PirEmailConfirmationRemoteWorker.TAG_EMAIL_CONFIRMATION)

        assertFalse(emailConfirmation.workSpec.constraints.requiresCharging())
    }

    @Test
    fun whenScheduleScansThenSchedulesEmailConfirmationWorker() {
        testee.scheduleScans()

        verify(mockWorkManager).enqueueUniquePeriodicWork(
            eq(PirEmailConfirmationRemoteWorker.TAG_EMAIL_CONFIRMATION),
            any(),
            any<PeriodicWorkRequest>(),
        )
    }

    @Test
    fun whenScheduleScansThenSchedulesPixelStatsWorker() {
        testee.scheduleScans()

        verify(mockWorkManager).enqueueUniquePeriodicWork(
            eq(PirCustomStatsWorker.TAG_PIR_RECURRING_CUSTOM_STATS),
            any(),
            any<PeriodicWorkRequest>(),
        )
    }

    @Test
    fun whenCancelScheduledScansThenCancelsScheduledScanWork() {
        testee.cancelScheduledScans(mockContext)

        verify(mockWorkManager).cancelUniqueWork(PirScheduledScanRemoteWorker.TAG_SCHEDULED_SCAN)
    }

    @Test
    fun whenCancelScheduledScansThenCancelsEmailConfirmationWork() {
        testee.cancelScheduledScans(mockContext)

        verify(mockWorkManager).cancelUniqueWork(PirEmailConfirmationRemoteWorker.TAG_EMAIL_CONFIRMATION)
    }

    @Test
    fun whenCancelScheduledScansThenCancelsPixelStatsWork() {
        testee.cancelScheduledScans(mockContext)

        verify(mockWorkManager).cancelUniqueWork(PirCustomStatsWorker.TAG_PIR_RECURRING_CUSTOM_STATS)
    }

    @Test
    fun whenCancelScheduledScansThenStopsRemoteWorkerService() {
        testee.cancelScheduledScans(mockContext)

        verify(mockContext).stopService(any())
    }

    @Test
    fun whenCancelScheduledScansThenCancelsAllThreeWorkers() {
        testee.cancelScheduledScans(mockContext)

        verify(mockWorkManager, times(4)).cancelUniqueWork(any())
    }

    @Test
    fun whenScheduleScansThenExecutesInOrder() {
        testee.scheduleScans()

        val inOrder = org.mockito.kotlin.inOrder(mockWorkManager, mockPirPixelSender)

        inOrder.verify(mockPirPixelSender).reportScheduledScanScheduled()
        inOrder.verify(mockWorkManager).enqueueUniquePeriodicWork(
            eq(PirScheduledScanRemoteWorker.TAG_SCHEDULED_SCAN),
            any(),
            any<PeriodicWorkRequest>(),
        )
    }

    @Test
    fun whenScheduleScansThenEventsRepositoryIsCalledAsync() = runTest {
        testee.scheduleScans()

        testDispatcher.scheduler.advanceUntilIdle()

        verify(mockEventsRepository).saveEventLog(any())
    }

    @Test
    fun whenScheduleScansThenUsesCorrectApplicationId() {
        whenever(mockAppBuildConfig.applicationId).thenReturn("com.custom.app")

        testee = RealPirScanScheduler(
            appBuildConfig = mockAppBuildConfig,
            workManager = mockWorkManager,
            coroutineScope = testScope,
            currentTimeProvider = mockCurrentTimeProvider,
            pirPixelSender = mockPirPixelSender,
            eventsRepository = mockEventsRepository,
        )

        testee.scheduleScans()

        verify(mockWorkManager, times(4)).enqueueUniquePeriodicWork(
            any(),
            any(),
            any<PeriodicWorkRequest>(),
        )
    }

    @Test
    fun whenScheduleScansTwiceThenSchedulesWorkTwice() {
        testee.scheduleScans()
        testee.scheduleScans()

        verify(mockWorkManager, times(8)).enqueueUniquePeriodicWork(
            any(),
            any(),
            any<PeriodicWorkRequest>(),
        )
    }

    @Test
    fun whenScheduleScansTwiceThenReportsPixelTwice() {
        testee.scheduleScans()
        testee.scheduleScans()

        verify(mockPirPixelSender, times(2)).reportScheduledScanScheduled()
    }

    @Test
    fun whenCancelThenScheduleAgainThenWorkIsRescheduled() {
        testee.scheduleScans()
        testee.cancelScheduledScans(mockContext)
        testee.scheduleScans()

        verify(mockWorkManager, times(4)).cancelUniqueWork(any())
        verify(mockWorkManager, times(8)).enqueueUniquePeriodicWork(
            any(),
            any(),
            any<PeriodicWorkRequest>(),
        )
    }

    @Test
    fun whenScheduleScansThenUsesDifferentTagsForEachWorker() {
        testee.scheduleScans()

        verify(mockWorkManager).enqueueUniquePeriodicWork(
            eq(PirScheduledScanRemoteWorker.TAG_SCHEDULED_SCAN),
            any(),
            any<PeriodicWorkRequest>(),
        )
        verify(mockWorkManager).enqueueUniquePeriodicWork(
            eq(PirEmailConfirmationRemoteWorker.TAG_EMAIL_CONFIRMATION),
            any(),
            any<PeriodicWorkRequest>(),
        )
        verify(mockWorkManager).enqueueUniquePeriodicWork(
            eq(PirCustomStatsWorker.TAG_PIR_RECURRING_CUSTOM_STATS),
            any(),
            any<PeriodicWorkRequest>(),
        )
        verify(mockWorkManager).enqueueUniquePeriodicWork(
            eq(PirBackgroundScanStatsWorker.TAG_PIR_BACKGROUND_STATS_DAILY),
            any(),
            any<PeriodicWorkRequest>(),
        )
    }

    @Test
    fun whenRescheduleScanWorkThenSchedulesScheduledScanWorkerWithUpdatePolicy() {
        testee.rescheduleScanWork()

        verify(mockWorkManager).enqueueUniquePeriodicWork(
            eq(PirScheduledScanRemoteWorker.TAG_SCHEDULED_SCAN),
            eq(ExistingPeriodicWorkPolicy.UPDATE),
            any<PeriodicWorkRequest>(),
        )
    }

    @Test
    fun whenRescheduleScanWorkThenOnlySchedulesScheduledScanWorker() {
        testee.rescheduleScanWork()

        verify(mockWorkManager, times(1)).enqueueUniquePeriodicWork(
            any(),
            any(),
            any<PeriodicWorkRequest>(),
        )
    }

    @Test
    fun whenRescheduleScanWorkThenDoesNotReportScheduledScanPixel() {
        testee.rescheduleScanWork()

        verify(mockPirPixelSender, never()).reportScheduledScanScheduled()
    }

    @Test
    fun whenRescheduleScanWorkThenDoesNotSaveEventLog() = runTest {
        testee.rescheduleScanWork()

        testDispatcher.scheduler.advanceUntilIdle()

        verify(mockEventsRepository, never()).saveEventLog(any())
    }

    @Test
    fun whenRescheduleAllWorkThenSchedulesEveryWorkerWithUpdatePolicy() {
        testee.rescheduleAllWork()

        argumentCaptor<String>().apply {
            verify(mockWorkManager, times(4)).enqueueUniquePeriodicWork(
                capture(),
                eq(ExistingPeriodicWorkPolicy.UPDATE),
                any<PeriodicWorkRequest>(),
            )
            assertEquals(
                setOf(
                    PirScheduledScanRemoteWorker.TAG_SCHEDULED_SCAN,
                    PirEmailConfirmationRemoteWorker.TAG_EMAIL_CONFIRMATION,
                    PirCustomStatsWorker.TAG_PIR_RECURRING_CUSTOM_STATS,
                    PirBackgroundScanStatsWorker.TAG_PIR_BACKGROUND_STATS_DAILY,
                ),
                allValues.toSet(),
            )
        }
    }

    @Test
    fun whenRescheduleAllWorkThenDoesNotReportScheduledScanPixel() {
        testee.rescheduleAllWork()

        verify(mockPirPixelSender, never()).reportScheduledScanScheduled()
    }

    @Test
    fun whenRescheduleAllWorkThenDoesNotSaveEventLog() = runTest {
        testee.rescheduleAllWork()

        testDispatcher.scheduler.advanceUntilIdle()

        verify(mockEventsRepository, never()).saveEventLog(any())
    }

    @Test
    fun whenCancelScheduledScansThenCancelsUsingCorrectTags() {
        testee.cancelScheduledScans(mockContext)

        verify(mockWorkManager).cancelUniqueWork(eq(PirScheduledScanRemoteWorker.TAG_SCHEDULED_SCAN))
        verify(mockWorkManager).cancelUniqueWork(eq(PirEmailConfirmationRemoteWorker.TAG_EMAIL_CONFIRMATION))
        verify(mockWorkManager).cancelUniqueWork(eq(PirCustomStatsWorker.TAG_PIR_RECURRING_CUSTOM_STATS))
        verify(mockWorkManager).cancelUniqueWork(eq(PirBackgroundScanStatsWorker.TAG_PIR_BACKGROUND_STATS_DAILY))
    }

    @Test
    fun whenScheduledScanWorkerIsRunningThenIsScheduledScanRunningReturnsTrue() = runTest {
        val running: WorkInfo = mock()
        whenever(running.state).thenReturn(WorkInfo.State.RUNNING)
        whenever(mockWorkManager.getWorkInfosForUniqueWorkFlow(PirScheduledScanRemoteWorker.TAG_SCHEDULED_SCAN))
            .thenReturn(flowOf(listOf(running)))

        assertTrue(testee.isScheduledScanRunning())
    }

    @Test
    fun whenScheduledScanWorkerIsEnqueuedThenIsScheduledScanRunningReturnsFalse() = runTest {
        val enqueued: WorkInfo = mock()
        whenever(enqueued.state).thenReturn(WorkInfo.State.ENQUEUED)
        whenever(mockWorkManager.getWorkInfosForUniqueWorkFlow(PirScheduledScanRemoteWorker.TAG_SCHEDULED_SCAN))
            .thenReturn(flowOf(listOf(enqueued)))

        assertFalse(testee.isScheduledScanRunning())
    }

    @Test
    fun whenNoScheduledScanWorkThenIsScheduledScanRunningReturnsFalse() = runTest {
        whenever(mockWorkManager.getWorkInfosForUniqueWorkFlow(PirScheduledScanRemoteWorker.TAG_SCHEDULED_SCAN))
            .thenReturn(flowOf(emptyList()))

        assertFalse(testee.isScheduledScanRunning())
    }

    @Test
    fun whenScheduleScanOnlyWorkThenEmailConfirmationWorkerIsNotEnqueued() {
        testee.scheduleScanOnlyWork()

        argumentCaptor<String>().apply {
            verify(mockWorkManager, times(3)).enqueueUniquePeriodicWork(capture(), any(), any<PeriodicWorkRequest>())
            assertEquals(
                listOf(
                    PirScheduledScanRemoteWorker.TAG_SCHEDULED_SCAN,
                    PirCustomStatsWorker.TAG_PIR_RECURRING_CUSTOM_STATS,
                    PirBackgroundScanStatsWorker.TAG_PIR_BACKGROUND_STATS_DAILY,
                ),
                allValues,
            )
        }
    }

    @Test
    fun whenCancelScheduledScanWorkerThenOnlyTheScanWorkIsCancelled() {
        testee.cancelScheduledScanWorker()

        verify(mockWorkManager).cancelUniqueWork(PirScheduledScanRemoteWorker.TAG_SCHEDULED_SCAN)
        verify(mockWorkManager, never()).cancelUniqueWork(PirEmailConfirmationRemoteWorker.TAG_EMAIL_CONFIRMATION)
        verify(mockWorkManager, never()).cancelUniqueWork(PirCustomStatsWorker.TAG_PIR_RECURRING_CUSTOM_STATS)
        verify(mockWorkManager, never()).cancelUniqueWork(PirBackgroundScanStatsWorker.TAG_PIR_BACKGROUND_STATS_DAILY)
    }

    @Test
    fun whenCancelScheduledEmailConfirmationThenOnlyTheEmailConfirmationWorkIsCancelled() {
        testee.cancelScheduledEmailConfirmation()

        verify(mockWorkManager).cancelUniqueWork(PirEmailConfirmationRemoteWorker.TAG_EMAIL_CONFIRMATION)
        verify(mockWorkManager, never()).cancelUniqueWork(PirScheduledScanRemoteWorker.TAG_SCHEDULED_SCAN)
        verify(mockWorkManager, never()).cancelUniqueWork(PirCustomStatsWorker.TAG_PIR_RECURRING_CUSTOM_STATS)
        verify(mockWorkManager, never()).cancelUniqueWork(PirBackgroundScanStatsWorker.TAG_PIR_BACKGROUND_STATS_DAILY)
    }

    @Test
    fun whenScheduleEmailConfirmationFollowUpsForOneHourLinkThenEnqueuesChecksAtFiveTwentyAndFortyFiveMinutes() {
        testee.scheduleEmailConfirmationFollowUps(extractedProfileId = 456L, emailExpiry = 3600.seconds)

        val requests = captureFollowUpWorkRequests()

        assertEquals(
            listOf(
                "TAG-PIR-EMAIL-CONFIRMATION-FOLLOW-UP-456-0",
                "TAG-PIR-EMAIL-CONFIRMATION-FOLLOW-UP-456-1",
                "TAG-PIR-EMAIL-CONFIRMATION-FOLLOW-UP-456-2",
            ),
            requests.keys.toList(),
        )
        assertEquals(
            listOf(5L, 20L, 45L).map { TimeUnit.MINUTES.toMillis(it) },
            requests.values.map { it.workSpec.initialDelay },
        )
    }

    @Test
    fun whenScheduleEmailConfirmationFollowUpsForTwoHourLinkThenDelaysScaleWithExpiry() {
        testee.scheduleEmailConfirmationFollowUps(extractedProfileId = 456L, emailExpiry = 2.hours)

        assertEquals(
            listOf(10L, 40L, 90L).map { TimeUnit.MINUTES.toMillis(it) },
            captureFollowUpWorkRequests().values.map { it.workSpec.initialDelay },
        )
    }

    @Test
    fun whenScheduleEmailConfirmationFollowUpsThenEachCheckRunsEmailConfirmationWorkerInPirProcessForThatRecord() {
        testee.scheduleEmailConfirmationFollowUps(extractedProfileId = 456L, emailExpiry = 3600.seconds)

        captureFollowUpWorkRequests().values.forEach { request ->
            assertEquals(PirEmailConfirmationRemoteWorker::class.java.name, request.workSpec.workerClassName)
            assertTrue(request.tags.contains(PirEmailConfirmationRemoteWorker.TAG_EMAIL_CONFIRMATION_FOLLOW_UP))
            assertEquals(NetworkType.CONNECTED, request.workSpec.constraints.requiredNetworkType)
            assertEquals(456L, request.workSpec.input.getLong(PirEmailConfirmationRemoteWorker.KEY_EXTRACTED_PROFILE_ID, -1L))
            assertEquals("com.test.app", request.workSpec.input.getString(RemoteListenableWorker.ARGUMENT_PACKAGE_NAME))
            assertEquals(PirRemoteWorkerService::class.java.name, request.workSpec.input.getString(RemoteListenableWorker.ARGUMENT_CLASS_NAME))
        }
    }

    @Test
    fun whenScheduleEmailConfirmationFollowUpsThenReplacesPendingChecksForThatRecord() {
        testee.scheduleEmailConfirmationFollowUps(extractedProfileId = 456L, emailExpiry = 3600.seconds)

        verify(mockWorkManager, times(3)).enqueueUniqueWork(any<String>(), eq(ExistingWorkPolicy.REPLACE), any<OneTimeWorkRequest>())
    }

    @Test
    fun whenCancelScheduledScansThenCancelsEmailConfirmationFollowUps() {
        testee.cancelScheduledScans(mockContext)

        verify(mockWorkManager).cancelAllWorkByTag(PirEmailConfirmationRemoteWorker.TAG_EMAIL_CONFIRMATION_FOLLOW_UP)
    }

    @Test
    fun whenCancelScheduledEmailConfirmationThenCancelsEmailConfirmationFollowUps() {
        testee.cancelScheduledEmailConfirmation()

        verify(mockWorkManager).cancelAllWorkByTag(PirEmailConfirmationRemoteWorker.TAG_EMAIL_CONFIRMATION_FOLLOW_UP)
    }

    private fun captureFollowUpWorkRequests(): Map<String, OneTimeWorkRequest> {
        val nameCaptor = argumentCaptor<String>()
        val requestCaptor = argumentCaptor<OneTimeWorkRequest>()
        verify(mockWorkManager, times(3)).enqueueUniqueWork(
            nameCaptor.capture(),
            any<ExistingWorkPolicy>(),
            requestCaptor.capture(),
        )
        return nameCaptor.allValues.zip(requestCaptor.allValues).toMap()
    }

    private fun capturePeriodicWorkRequests(): Map<String, PeriodicWorkRequest> {
        val tagCaptor = argumentCaptor<String>()
        val requestCaptor = argumentCaptor<PeriodicWorkRequest>()
        verify(mockWorkManager, times(4)).enqueueUniquePeriodicWork(
            tagCaptor.capture(),
            any(),
            requestCaptor.capture(),
        )
        return tagCaptor.allValues.zip(requestCaptor.allValues).toMap()
    }
}
