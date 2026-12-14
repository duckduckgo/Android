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

package com.duckduckgo.pir.impl.email

import android.content.Context
import androidx.work.Data
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.pir.impl.PirFeatureDataCleaner
import com.duckduckgo.pir.impl.checker.PirEligibility
import com.duckduckgo.pir.impl.checker.PirRunMode
import com.duckduckgo.pir.impl.checker.PirWorkHandler
import com.duckduckgo.pir.impl.models.scheduling.JobRecord.EmailConfirmationJobRecord
import com.duckduckgo.pir.impl.models.scheduling.JobRecord.EmailConfirmationJobRecord.EmailData
import com.duckduckgo.pir.impl.scan.PirScanScheduler
import com.duckduckgo.pir.impl.store.PirSchedulingRepository
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever

class PirEmailConfirmationRemoteWorkerTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val mockPirEmailConfirmationJobsRunner: PirEmailConfirmationJobsRunner = mock()
    private val mockPirWorkHandler: PirWorkHandler = mock()
    private val mockPirFeatureDataCleaner: PirFeatureDataCleaner = mock()
    private val mockPirScanScheduler: PirScanScheduler = mock()
    private val mockPirSchedulingRepository: PirSchedulingRepository = mock()
    private lateinit var context: Context

    @Before
    fun setup() {
        context = mock()
        whenever(context.applicationContext).thenReturn(context)
    }

    private fun buildWorker(inputData: Data = Data.EMPTY): PirEmailConfirmationRemoteWorker =
        TestListenableWorkerBuilder<PirEmailConfirmationRemoteWorker>(context = context, inputData = inputData).build().also {
            it.pirEmailConfirmationJobsRunner = mockPirEmailConfirmationJobsRunner
            it.pirWorkHandler = mockPirWorkHandler
            it.pirFeatureDataCleaner = mockPirFeatureDataCleaner
            it.dispatcherProvider = coroutineRule.testDispatcherProvider
            it.pirScanScheduler = mockPirScanScheduler
            it.pirSchedulingRepository = mockPirSchedulingRepository
        }

    private fun followUpFor(extractedProfileId: Long): Data =
        Data.Builder().putLong(PirEmailConfirmationRemoteWorker.KEY_EXTRACTED_PROFILE_ID, extractedProfileId).build()

    @Test
    fun whenRunModeIsScanOnlyThenNoEmailConfirmationWorkRuns() = runTest {
        whenever(mockPirWorkHandler.canRunPir()).thenReturn(flowOf(PirEligibility.Enabled(PirRunMode.SCAN_ONLY)))

        val result = buildWorker().doRemoteWork()

        assertEquals(ListenableWorker.Result.success(), result)
        verifyNoInteractions(mockPirEmailConfirmationJobsRunner)
    }

    @Test
    fun whenRunModeIsScanOnlyThenScheduledEmailConfirmationIsCancelled() = runTest {
        whenever(mockPirWorkHandler.canRunPir()).thenReturn(flowOf(PirEligibility.Enabled(PirRunMode.SCAN_ONLY)))

        buildWorker().doRemoteWork()

        verify(mockPirScanScheduler).cancelScheduledEmailConfirmation()
    }

    @Test
    fun whenRunModeIsScanAndOptOutThenEmailConfirmationWorkRuns() = runTest {
        whenever(mockPirWorkHandler.canRunPir()).thenReturn(flowOf(PirEligibility.Enabled(PirRunMode.SCAN_AND_OPT_OUT)))
        whenever(mockPirEmailConfirmationJobsRunner.runEligibleJobs(any())).thenReturn(kotlin.Result.success(Unit))

        buildWorker().doRemoteWork()

        verify(mockPirEmailConfirmationJobsRunner).runEligibleJobs(any())
    }

    @Test
    fun whenRunModeIsScanAndOptOutThenScheduledEmailConfirmationIsNeverCancelled() = runTest {
        whenever(mockPirWorkHandler.canRunPir()).thenReturn(flowOf(PirEligibility.Enabled(PirRunMode.SCAN_AND_OPT_OUT)))
        whenever(mockPirEmailConfirmationJobsRunner.runEligibleJobs(any())).thenReturn(kotlin.Result.success(Unit))

        buildWorker().doRemoteWork()

        verify(mockPirScanScheduler, never()).cancelScheduledEmailConfirmation()
    }

    @Test
    fun whenEmailConfirmationRunThrowsThenWorkerFailsWithoutFurtherRunnerCalls() = runTest {
        whenever(mockPirWorkHandler.canRunPir()).thenReturn(flowOf(PirEligibility.Enabled(PirRunMode.SCAN_AND_OPT_OUT)))
        whenever(mockPirEmailConfirmationJobsRunner.runEligibleJobs(any())).doSuspendableAnswer { throw IllegalStateException() }

        val result = buildWorker().doRemoteWork()

        assertEquals(ListenableWorker.Result.failure(), result)
        verify(mockPirEmailConfirmationJobsRunner).runEligibleJobs(any())
        verifyNoMoreInteractions(mockPirEmailConfirmationJobsRunner)
    }

    @Test
    fun whenEligibilityCheckThrowsThenWorkerFailsWithoutTouchingEmailConfirmation() = runTest {
        whenever(mockPirWorkHandler.canRunPir()).thenReturn(flow { throw IllegalStateException() })

        val result = buildWorker().doRemoteWork()

        assertEquals(ListenableWorker.Result.failure(), result)
        verifyNoInteractions(mockPirEmailConfirmationJobsRunner)
    }

    @Test
    fun whenNoEligibilityEmittedThenSkipsWithoutCancellingScheduledEmailConfirmation() = runTest {
        whenever(mockPirWorkHandler.canRunPir()).thenReturn(emptyFlow())

        val result = buildWorker().doRemoteWork()

        assertEquals(ListenableWorker.Result.success(), result)
        verifyNoInteractions(mockPirEmailConfirmationJobsRunner)
        verify(mockPirScanScheduler, never()).cancelScheduledEmailConfirmation()
    }

    @Test
    fun whenFollowUpRunsForRecordNoLongerPendingThenSucceedsWithoutRunningEmailConfirmation() = runTest {
        whenever(mockPirWorkHandler.canRunPir()).thenReturn(flowOf(PirEligibility.Enabled(PirRunMode.SCAN_AND_OPT_OUT)))
        whenever(mockPirSchedulingRepository.getEmailConfirmationJob(456L)).thenReturn(null)

        val result = buildWorker(followUpFor(456L)).doRemoteWork()

        assertEquals(ListenableWorker.Result.success(), result)
        verifyNoInteractions(mockPirEmailConfirmationJobsRunner)
    }

    @Test
    fun whenFollowUpRunsForPendingRecordThenEmailConfirmationWorkRuns() = runTest {
        whenever(mockPirWorkHandler.canRunPir()).thenReturn(flowOf(PirEligibility.Enabled(PirRunMode.SCAN_AND_OPT_OUT)))
        whenever(mockPirSchedulingRepository.getEmailConfirmationJob(456L)).thenReturn(
            EmailConfirmationJobRecord(
                brokerName = "test-broker",
                userProfileId = 123L,
                extractedProfileId = 456L,
                emailData = EmailData(email = "test@example.com", attemptId = "attempt-123"),
            ),
        )
        whenever(mockPirEmailConfirmationJobsRunner.runEligibleJobs(any())).thenReturn(kotlin.Result.success(Unit))

        val result = buildWorker(followUpFor(456L)).doRemoteWork()

        assertEquals(ListenableWorker.Result.success(), result)
        verify(mockPirEmailConfirmationJobsRunner).runEligibleJobs(any())
    }
}
