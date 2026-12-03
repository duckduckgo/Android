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
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.utils.CurrentTimeProvider
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.networkprotection.api.NetworkProtectionState
import com.duckduckgo.pir.impl.PirRemoteFeatures
import com.duckduckgo.pir.impl.brokers.BrokerJsonUpdater
import com.duckduckgo.pir.impl.checker.PirRunMode
import com.duckduckgo.pir.impl.common.PirJob.RunType
import com.duckduckgo.pir.impl.common.PirRendererGoneException
import com.duckduckgo.pir.impl.common.PirWebViewCountProvider
import com.duckduckgo.pir.impl.freemium.PirFreeScanBrokerFilter
import com.duckduckgo.pir.impl.freemium.PirFreeScanWorkWindow
import com.duckduckgo.pir.impl.models.Broker
import com.duckduckgo.pir.impl.models.ExtractedProfile
import com.duckduckgo.pir.impl.models.ProfileQuery
import com.duckduckgo.pir.impl.models.scheduling.JobRecord.OptOutJobRecord
import com.duckduckgo.pir.impl.models.scheduling.JobRecord.OptOutJobRecord.OptOutJobStatus
import com.duckduckgo.pir.impl.models.scheduling.JobRecord.ScanJobRecord
import com.duckduckgo.pir.impl.models.scheduling.JobRecord.ScanJobRecord.ScanJobStatus
import com.duckduckgo.pir.impl.notifications.PirScanCompleteNotifier
import com.duckduckgo.pir.impl.optout.PirOptOut
import com.duckduckgo.pir.impl.pixels.PirPixelSender
import com.duckduckgo.pir.impl.scan.PirScan
import com.duckduckgo.pir.impl.scan.PirScanScheduler
import com.duckduckgo.pir.impl.scheduling.PirExecutionType.MANUAL_EDIT_PROFILE
import com.duckduckgo.pir.impl.scheduling.PirExecutionType.MANUAL_INITIAL
import com.duckduckgo.pir.impl.scheduling.PirExecutionType.MANUAL_INITIAL_RESUME
import com.duckduckgo.pir.impl.scheduling.PirExecutionType.SCHEDULED
import com.duckduckgo.pir.impl.store.PirFreemiumDataStore
import com.duckduckgo.pir.impl.store.PirFreemiumFirstScanResult.MATCHES_FOUND
import com.duckduckgo.pir.impl.store.PirFreemiumFirstScanResult.NO_MATCHES
import com.duckduckgo.pir.impl.store.PirRepository
import com.duckduckgo.pir.impl.store.PirSchedulingRepository
import com.duckduckgo.pir.impl.wideevents.PirInitialScanCompletionWideEvent
import com.duckduckgo.pir.impl.wideevents.PirScanWideEvent
import com.duckduckgo.pir.impl.wideevents.PirScanWideEvent.FailureReason
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.eq
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever

class RealPirJobsRunnerTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private lateinit var testee: RealPirJobsRunner

    private val mockPirRepository: PirRepository = mock()
    private val mockPirSchedulingRepository: PirSchedulingRepository = mock()
    private val mockEligibleOptOutJobProvider: EligibleOptOutJobProvider = mock()
    private val mockEligibleScanJobProvider: EligibleScanJobProvider = mock()
    private val mockPirScan: PirScan = mock()
    private val mockPirOptOut: PirOptOut = mock()
    private val mockCurrentTimeProvider: CurrentTimeProvider = mock()
    private val mockContext: Context = mock()
    private val mockPowerManager: PowerManager = mock()
    private val mockPixelSender: PirPixelSender = mock()
    private val mockBrokerJsonUpdater: BrokerJsonUpdater = mock()
    private val mockPirRemoteFeatures: PirRemoteFeatures = mock()
    private val mockEnsureBrokerDataToggle: Toggle = mock()
    private val mockTrackerBlockingToggle: Toggle = mock()
    private val mockPirScanWideEvent: PirScanWideEvent = mock()
    private val mockPirInitialScanCompletionWideEvent: PirInitialScanCompletionWideEvent = mock()
    private val mockNetworkProtectionState: NetworkProtectionState = mock()
    private val mockPirWebViewCountProvider: PirWebViewCountProvider = mock()
    private val mockPirFreeScanBrokerFilter: PirFreeScanBrokerFilter = mock()
    private val mockPirFreeScanWorkWindow: PirFreeScanWorkWindow = mock()
    private val mockPirScanScheduler: PirScanScheduler = mock()
    private val mockPirFreemiumDataStore: PirFreemiumDataStore = mock()
    private val mockPirScanCompleteNotifier: PirScanCompleteNotifier = mock()

    @Before
    fun setUp() = kotlinx.coroutines.runBlocking {
        whenever(mockContext.getSystemService(Context.POWER_SERVICE)).thenReturn(mockPowerManager)
        whenever(mockContext.packageName).thenReturn("com.duckduckgo.mobile.android")
        whenever(mockPowerManager.isPowerSaveMode).thenReturn(false)
        whenever(mockPowerManager.isIgnoringBatteryOptimizations(any())).thenReturn(true)
        whenever(mockPirRemoteFeatures.ensureBrokerDataBeforeScan()).thenReturn(mockEnsureBrokerDataToggle)
        whenever(mockEnsureBrokerDataToggle.isEnabled()).thenReturn(true)
        whenever(mockPirRemoteFeatures.trackerBlocking()).thenReturn(mockTrackerBlockingToggle)
        whenever(mockTrackerBlockingToggle.isEnabled()).thenReturn(false)
        whenever(mockNetworkProtectionState.isRunning()).thenReturn(false)
        whenever(mockPirWebViewCountProvider.getMaxWebViewCount()).thenReturn(20)
        whenever(mockPirFreeScanWorkWindow.isOpen()).thenReturn(true)
        whenever(mockPirRepository.getAllExtractedProfiles()).thenReturn(emptyList())

        testee = RealPirJobsRunner(
            dispatcherProvider = coroutineRule.testDispatcherProvider,
            pirRepository = mockPirRepository,
            pirSchedulingRepository = mockPirSchedulingRepository,
            eligibleOptOutJobProvider = mockEligibleOptOutJobProvider,
            eligibleScanJobProvider = mockEligibleScanJobProvider,
            pirScan = mockPirScan,
            pirOptOut = mockPirOptOut,
            currentTimeProvider = mockCurrentTimeProvider,
            pixelSender = mockPixelSender,
            brokerJsonUpdater = mockBrokerJsonUpdater,
            pirRemoteFeatures = mockPirRemoteFeatures,
            pirScanWideEvent = mockPirScanWideEvent,
            pirInitialScanCompletionWideEvent = mockPirInitialScanCompletionWideEvent,
            networkProtectionState = mockNetworkProtectionState,
            pirWebViewCountProvider = mockPirWebViewCountProvider,
            pirFreeScanBrokerFilter = mockPirFreeScanBrokerFilter,
            pirFreeScanWorkWindow = mockPirFreeScanWorkWindow,
            pirScanScheduler = mockPirScanScheduler,
            pirFreemiumDataStore = mockPirFreemiumDataStore,
            pirScanCompleteNotifier = mockPirScanCompleteNotifier,
        )
    }

    // Test data
    private val testCurrentTime = 1000L
    private val testBrokerName = "test-broker"
    private val testBrokerName2 = "test-broker-2"
    private val testActiveBrokers = listOf(testBrokerName, testBrokerName2)
    private val testProfileQuery = ProfileQuery(
        id = 123L,
        firstName = "John",
        lastName = "Doe",
        city = "New York",
        state = "NY",
        addresses = emptyList(),
        birthYear = 1990,
        fullName = "John Doe",
        age = 33,
        deprecated = false,
    )
    private val testDeprecatedProfileQuery = ProfileQuery(
        id = 456L,
        firstName = "Jane",
        lastName = "Smith",
        city = "Chicago",
        state = "IL",
        addresses = emptyList(),
        birthYear = 1985,
        fullName = "Jane Smith",
        age = 38,
        deprecated = true,
    )
    private val testUserProfileQueries = listOf(testProfileQuery, testDeprecatedProfileQuery)

    private val testScanJobRecord = ScanJobRecord(
        brokerName = testBrokerName,
        userProfileId = testProfileQuery.id,
        status = ScanJobStatus.NOT_EXECUTED,
        lastScanDateInMillis = 0L,
    )

    private val testExtractedProfile = ExtractedProfile(
        dbId = 789L,
        profileQueryId = testProfileQuery.id,
        brokerName = testBrokerName,
        name = "John Doe",
        alternativeNames = emptyList(),
        age = "33",
        addresses = emptyList(),
        phoneNumbers = emptyList(),
        relatives = emptyList(),
        reportId = "report123",
        email = "john@example.com",
        fullName = "John Doe",
        profileUrl = "https://example.com/profile",
        identifier = "id123",
    )

    private val testOptOutJobRecord = OptOutJobRecord(
        extractedProfileId = testExtractedProfile.dbId,
        brokerName = testBrokerName,
        userProfileId = testProfileQuery.id,
        status = OptOutJobStatus.NOT_EXECUTED,
        attemptCount = 0,
        lastOptOutAttemptDateInMillis = 0L,
        optOutRequestedDateInMillis = testCurrentTime,
        optOutRemovedDateInMillis = 0L,
    )

    private fun brokerObject(name: String) = Broker(
        name = name,
        fileName = "$name.json",
        url = "$name.com",
        version = "1.0.0",
        parent = null,
        addedDatetime = 0L,
        removedAt = 0L,
    )

    @Test
    fun whenEmptyActiveBrokersAndEmptyProfileQueriesThenCompleteQuick() = runTest {
        // Given
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(emptyList())
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(emptyList())

        // When
        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)

        // Then
        verify(mockPirRepository, never()).setLatestBackgroundScanRunInMs(any())
        verify(mockPixelSender).reportManualScanStarted(any(), any(), any(), eq(MANUAL_INITIAL), any(), any())
        verify(mockPixelSender).reportManualScanCompleted(any(), any(), any(), any(), any(), any(), any(), eq(MANUAL_INITIAL), any(), any())
        verify(mockPirScan).stop()
        verifyNoMoreInteractions(mockPixelSender)
        verifyNoInteractions(mockPirSchedulingRepository)
        verifyNoInteractions(mockEligibleScanJobProvider)
        verifyNoInteractions(mockEligibleOptOutJobProvider)
        verifyNoInteractions(mockPirOptOut)
    }

    @Test
    fun whenEmptyProfileQueriesThenCompletesQuick() = runTest {
        // Given
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(testActiveBrokers)
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(emptyList())

        // When
        val result = testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)

        // Then
        assertTrue(result.isSuccess)
        verify(mockPixelSender).reportManualScanStarted(any(), any(), any(), eq(MANUAL_INITIAL), any(), any())
        verify(mockPixelSender).reportManualScanCompleted(any(), any(), any(), any(), any(), any(), any(), eq(MANUAL_INITIAL), any(), any())
        verifyNoMoreInteractions(mockPixelSender)
        verifyNoInteractions(mockPirSchedulingRepository)
        verifyNoInteractions(mockEligibleScanJobProvider)
        verifyNoInteractions(mockEligibleOptOutJobProvider)
        verifyNoInteractions(mockPirOptOut)
    }

    @Test
    fun whenEmptyActiveBrokersThenCompletesQuick() = runTest {
        // Given
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(emptyList())
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(testUserProfileQueries)

        // When
        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)

        // Then
        verify(mockPirRepository, never()).setLatestBackgroundScanRunInMs(any())
        verify(mockPixelSender).reportManualScanStarted(any(), any(), any(), eq(MANUAL_INITIAL), any(), any())
        // No eligible scan jobs (no active brokers) -> first-scan activation pixel does not fire
        verify(mockPixelSender, never()).reportFirstScanStarted(any())
        verify(mockPixelSender).reportManualScanCompleted(any(), any(), any(), any(), any(), any(), any(), eq(MANUAL_INITIAL), any(), any())
        verify(mockPirScan).stop()
        verifyNoMoreInteractions(mockPixelSender)
        verifyNoInteractions(mockPirSchedulingRepository)
        verifyNoInteractions(mockEligibleScanJobProvider)
        verifyNoInteractions(mockEligibleOptOutJobProvider)
        verifyNoInteractions(mockPirOptOut)
    }

    @Test
    fun whenBrokerIsNotActiveThenExecutesScanJobsForValidBrokersOnly() = runTest {
        // Given
        val invalidBrokerJobRecord = testScanJobRecord.copy(brokerName = testBrokerName2)
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(listOf(testBrokerName))
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(testUserProfileQueries)
        whenever(mockPirRepository.getBrokersForOptOut(true)).thenReturn(emptyList())
        whenever(
            mockPirSchedulingRepository.getValidScanJobRecord(
                testBrokerName,
                testProfileQuery.id,
            ),
        ).thenReturn(testScanJobRecord)
        whenever(
            mockPirSchedulingRepository.getValidScanJobRecord(
                testBrokerName2,
                testProfileQuery.id,
            ),
        ).thenReturn(invalidBrokerJobRecord)
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(testCurrentTime)).thenReturn(
            listOf(testScanJobRecord, invalidBrokerJobRecord),
        )
        whenever(mockPirRepository.getAllExtractedProfiles()).thenReturn(emptyList())
        whenever(mockEligibleOptOutJobProvider.getAllEligibleOptOutJobs(testCurrentTime)).thenReturn(
            emptyList(),
        )
        whenever(mockCurrentTimeProvider.currentTimeMillis()).thenReturn(testCurrentTime)
        whenever(
            mockPirScan.executeScanForJobs(
                eq(listOf(testScanJobRecord)),
                eq(mockContext),
                eq(RunType.MANUAL),
                any(),
                anyOrNull(),
                anyOrNull(),
                anyOrNull(),
            ),
        ).thenReturn(Result.success(Unit))
        whenever(mockPirRepository.latestBackgroundScanRunInMs()).thenReturn(testCurrentTime)

        // When
        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)

        // Then
        verify(mockPixelSender).reportManualScanStarted(any(), any(), any(), eq(MANUAL_INITIAL), any(), any())
        verify(mockPixelSender).reportFirstScanStarted(isAuthenticated = true)
        // we just dont attempt what the mock for time provider is giving us
        verify(mockPixelSender).reportInitialScanDuration(eq(0L), eq(2), eq(false), eq(false), eq(1), eq(MANUAL_INITIAL), any(), any())
        verify(mockPixelSender).reportManualScanCompleted(any(), any(), any(), any(), any(), any(), any(), eq(MANUAL_INITIAL), any(), any())
        verify(mockPirScan).executeScanForJobs(
            eq(listOf(testScanJobRecord)),
            eq(mockContext),
            eq(RunType.MANUAL),
            any(),
            anyOrNull(),
            anyOrNull(),
            anyOrNull(),
        )
        verifyNoMoreInteractions(mockPixelSender)
    }

    @Test
    fun whenManualExecutionTypeThenExecutesScanJobsWithManualRunType() = runTest {
        // Given
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(testActiveBrokers)
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(testUserProfileQueries)
        whenever(mockPirRepository.getBrokersForOptOut(true)).thenReturn(emptyList())
        whenever(
            mockPirSchedulingRepository.getValidScanJobRecord(
                testBrokerName,
                testProfileQuery.id,
            ),
        ).thenReturn(testScanJobRecord)
        whenever(
            mockPirSchedulingRepository.getValidScanJobRecord(
                testBrokerName2,
                testProfileQuery.id,
            ),
        ).thenReturn(testScanJobRecord)
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(testCurrentTime)).thenReturn(
            listOf(testScanJobRecord),
        )
        whenever(mockPirRepository.getAllExtractedProfiles()).thenReturn(emptyList())
        whenever(mockEligibleOptOutJobProvider.getAllEligibleOptOutJobs(testCurrentTime)).thenReturn(
            emptyList(),
        )
        whenever(mockCurrentTimeProvider.currentTimeMillis()).thenReturn(testCurrentTime)
        whenever(
            mockPirScan.executeScanForJobs(
                eq(listOf(testScanJobRecord)),
                eq(mockContext),
                eq(RunType.MANUAL),
                any(),
                anyOrNull(),
                anyOrNull(),
                anyOrNull(),
            ),
        ).thenReturn(Result.success(Unit))
        whenever(mockPirRepository.latestBackgroundScanRunInMs()).thenReturn(testCurrentTime)

        // When
        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)

        // Then
        verify(mockPixelSender).reportManualScanStarted(any(), any(), any(), eq(MANUAL_INITIAL), any(), any())
        verify(mockPixelSender).reportFirstScanStarted(isAuthenticated = true)
        verify(mockPixelSender).reportManualScanCompleted(any(), any(), any(), any(), any(), any(), any(), eq(MANUAL_INITIAL), any(), any())
        // we just dont attempt what the mock for time provider is giving us
        verify(mockPixelSender).reportInitialScanDuration(eq(0L), eq(2), eq(false), eq(false), eq(2), eq(MANUAL_INITIAL), any(), any())
        verify(mockPirScan).executeScanForJobs(
            eq(listOf(testScanJobRecord)),
            eq(mockContext),
            eq(RunType.MANUAL),
            any(),
            anyOrNull(),
            anyOrNull(),
            anyOrNull(),
        )
        verifyNoMoreInteractions(mockPixelSender)
    }

    @Test
    fun whenManualEditProfileExecutionTypeThenForwardsTriggerToPixelSender() = runTest {
        // Given
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(listOf(testBrokerName))
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(listOf(testProfileQuery))
        whenever(mockPirRepository.getBrokersForOptOut(true)).thenReturn(emptyList())
        whenever(
            mockPirSchedulingRepository.getValidScanJobRecord(
                testBrokerName,
                testProfileQuery.id,
            ),
        ).thenReturn(testScanJobRecord)
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(testCurrentTime)).thenReturn(
            emptyList(),
        )
        whenever(mockPirRepository.getAllExtractedProfiles()).thenReturn(emptyList())
        whenever(mockEligibleOptOutJobProvider.getAllEligibleOptOutJobs(testCurrentTime)).thenReturn(
            emptyList(),
        )
        whenever(mockCurrentTimeProvider.currentTimeMillis()).thenReturn(testCurrentTime)
        whenever(mockPirRepository.latestBackgroundScanRunInMs()).thenReturn(testCurrentTime)

        // When
        testee.runEligibleJobs(mockContext, MANUAL_EDIT_PROFILE, PirRunMode.SCAN_AND_OPT_OUT)

        // Then
        verify(mockPixelSender).reportManualScanStarted(any(), any(), any(), eq(MANUAL_EDIT_PROFILE), any(), any())
        verify(mockPixelSender).reportInitialScanDuration(any(), any(), any(), any(), any(), eq(MANUAL_EDIT_PROFILE), any(), any())
        verify(mockPixelSender).reportManualScanCompleted(any(), any(), any(), any(), any(), any(), any(), eq(MANUAL_EDIT_PROFILE), any(), any())
        verify(mockPixelSender, never()).reportFirstScanStarted(any())
    }

    @Test
    fun whenInitialResumeExecutionTypeThenForwardsResumeTriggerAndDoesNotReportFirstScan() = runTest {
        // Given
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(listOf(testBrokerName))
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(listOf(testProfileQuery))
        whenever(mockPirRepository.getBrokersForOptOut(true)).thenReturn(emptyList())
        whenever(
            mockPirSchedulingRepository.getValidScanJobRecord(
                testBrokerName,
                testProfileQuery.id,
            ),
        ).thenReturn(testScanJobRecord)
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(testCurrentTime)).thenReturn(
            emptyList(),
        )
        whenever(mockPirRepository.getAllExtractedProfiles()).thenReturn(emptyList())
        whenever(mockEligibleOptOutJobProvider.getAllEligibleOptOutJobs(testCurrentTime)).thenReturn(
            emptyList(),
        )
        whenever(mockCurrentTimeProvider.currentTimeMillis()).thenReturn(testCurrentTime)
        whenever(mockPirRepository.latestBackgroundScanRunInMs()).thenReturn(testCurrentTime)

        // When
        testee.runEligibleJobs(mockContext, MANUAL_INITIAL_RESUME, PirRunMode.SCAN_AND_OPT_OUT)

        // Then - a resume is a manual run (forwards the resume trigger to pixels and both wide events)
        // but must NOT re-fire the once-per-install first-scan pixel.
        verify(mockPixelSender).reportManualScanStarted(any(), any(), any(), eq(MANUAL_INITIAL_RESUME), any(), any())
        verify(mockPixelSender).reportInitialScanDuration(any(), any(), any(), any(), any(), eq(MANUAL_INITIAL_RESUME), any(), any())
        verify(mockPixelSender).reportManualScanCompleted(any(), any(), any(), any(), any(), any(), any(), eq(MANUAL_INITIAL_RESUME), any(), any())
        verify(mockPixelSender, never()).reportFirstScanStarted(any())
        verify(mockPirScanWideEvent).onRunStarted(
            executionType = eq(MANUAL_INITIAL_RESUME),
            profileQueriesCount = any(),
            brokerCount = any(),
            totalScanJobs = any(),
            webViewCount = any(),
            isPowerSavingEnabled = any(),
            isVpnConnected = any(),
            batteryOptimizationsEnabled = any(),
            notificationsPermissionGranted = any(),
            isTrackerBlockingEnabled = any(),
            isFreeScan = any(),
        )
        verify(mockPirInitialScanCompletionWideEvent).onRunStarted(
            executionType = eq(MANUAL_INITIAL_RESUME),
            profileQueriesCount = any(),
            brokerCount = any(),
            totalScanJobs = any(),
            webViewCount = any(),
            isPowerSavingEnabled = any(),
            isVpnConnected = any(),
            batteryOptimizationsEnabled = any(),
            notificationsPermissionGranted = any(),
            isTrackerBlockingEnabled = any(),
            isFreeScan = any(),
        )
    }

    @Test
    fun whenScheduledExecutionTypeThenExecutesScanJobsWithScheduledRunType() = runTest {
        // Given
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(testActiveBrokers)
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(testUserProfileQueries)
        whenever(mockPirRepository.getBrokersForOptOut(true)).thenReturn(emptyList())
        whenever(
            mockPirSchedulingRepository.getValidScanJobRecord(
                testBrokerName,
                testProfileQuery.id,
            ),
        ).thenReturn(testScanJobRecord)
        whenever(
            mockPirSchedulingRepository.getValidScanJobRecord(
                testBrokerName2,
                testProfileQuery.id,
            ),
        ).thenReturn(testScanJobRecord)
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(testCurrentTime)).thenReturn(
            listOf(testScanJobRecord),
        )
        whenever(mockPirRepository.getAllExtractedProfiles()).thenReturn(emptyList())
        whenever(mockEligibleOptOutJobProvider.getAllEligibleOptOutJobs(testCurrentTime)).thenReturn(
            emptyList(),
        )
        whenever(mockCurrentTimeProvider.currentTimeMillis()).thenReturn(testCurrentTime)
        whenever(
            mockPirScan.executeScanForJobs(
                eq(listOf(testScanJobRecord)),
                eq(mockContext),
                eq(RunType.SCHEDULED),
                any(),
                anyOrNull(),
                anyOrNull(),
                anyOrNull(),
            ),
        ).thenReturn(Result.success(Unit))
        whenever(mockPirRepository.latestBackgroundScanRunInMs()).thenReturn(testCurrentTime)

        // When
        testee.runEligibleJobs(mockContext, SCHEDULED, PirRunMode.SCAN_AND_OPT_OUT)

        // Then
        verify(mockPixelSender).reportScheduledScanStarted(any(), any(), any())
        verify(mockPixelSender).reportScheduledScanCompleted(any(), any(), any(), any(), any(), any())
        verify(mockPixelSender, never()).reportFirstScanStarted(any())
        verify(mockPirScan).executeScanForJobs(
            eq(listOf(testScanJobRecord)),
            eq(mockContext),
            eq(RunType.SCHEDULED),
            any(),
            anyOrNull(),
            anyOrNull(),
            anyOrNull(),
        )
        verifyNoMoreInteractions(mockPixelSender)
    }

    @Test
    fun whenValidScanJobRecordExistsThenDoesNotCreateNewScanJob() = runTest {
        // Given
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(listOf(testBrokerName))
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(listOf(testProfileQuery))
        whenever(mockPirRepository.getBrokersForOptOut(true)).thenReturn(emptyList())
        whenever(
            mockPirSchedulingRepository.getValidScanJobRecord(
                testBrokerName,
                testProfileQuery.id,
            ),
        ).thenReturn(testScanJobRecord)
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(testCurrentTime)).thenReturn(
            emptyList(),
        )
        whenever(mockPirRepository.getAllExtractedProfiles()).thenReturn(emptyList())
        whenever(mockEligibleOptOutJobProvider.getAllEligibleOptOutJobs(testCurrentTime)).thenReturn(
            emptyList(),
        )
        whenever(mockCurrentTimeProvider.currentTimeMillis()).thenReturn(testCurrentTime)
        whenever(mockPirRepository.latestBackgroundScanRunInMs()).thenReturn(testCurrentTime)

        // When
        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)

        // Then
        verify(mockPirSchedulingRepository, never()).saveScanJobRecords(any())
    }

    @Test
    fun whenNoValidScanJobRecordExistsThenCreatesNewScanJob() = runTest {
        // Given
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(listOf(testBrokerName))
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(listOf(testProfileQuery))
        whenever(mockPirRepository.getBrokersForOptOut(true)).thenReturn(emptyList())
        whenever(
            mockPirSchedulingRepository.getValidScanJobRecord(
                testBrokerName,
                testProfileQuery.id,
            ),
        ).thenReturn(null)
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(testCurrentTime)).thenReturn(
            emptyList(),
        )
        whenever(mockPirRepository.getAllExtractedProfiles()).thenReturn(emptyList())
        whenever(mockEligibleOptOutJobProvider.getAllEligibleOptOutJobs(testCurrentTime)).thenReturn(
            emptyList(),
        )
        whenever(mockCurrentTimeProvider.currentTimeMillis()).thenReturn(testCurrentTime)
        whenever(mockPirRepository.latestBackgroundScanRunInMs()).thenReturn(testCurrentTime)

        // When
        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)

        // Then
        verify(mockPirSchedulingRepository).saveScanJobRecords(
            listOf(ScanJobRecord(brokerName = testBrokerName, userProfileId = testProfileQuery.id)),
        )
    }

    @Test
    fun whenDeprecatedProfileQueryThenDoesNotCreateScanJob() = runTest {
        // Given
        whenever(mockPirRepository.getBrokersForOptOut(true)).thenReturn(emptyList())
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(listOf(testBrokerName))
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(
            listOf(
                testDeprecatedProfileQuery,
            ),
        )
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(testCurrentTime)).thenReturn(
            emptyList(),
        )
        whenever(mockPirRepository.getAllExtractedProfiles()).thenReturn(emptyList())
        whenever(mockEligibleOptOutJobProvider.getAllEligibleOptOutJobs(testCurrentTime)).thenReturn(
            emptyList(),
        )
        whenever(mockCurrentTimeProvider.currentTimeMillis()).thenReturn(testCurrentTime)
        whenever(mockPirRepository.latestBackgroundScanRunInMs()).thenReturn(testCurrentTime)

        // When
        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)

        // Then
        verify(mockPirSchedulingRepository, never()).saveScanJobRecords(any())
    }

    @Test
    fun whenActiveBrokerIsNotFormOptOutThenDoNotCreateJob() = runTest {
        // Given
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(listOf(testBrokerName))
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(listOf(testProfileQuery))
        whenever(mockPirRepository.getBrokersForOptOut(true)).thenReturn(listOf("some-other-broker"))
        whenever(
            mockPirSchedulingRepository.getValidScanJobRecord(
                testBrokerName,
                testProfileQuery.id,
            ),
        ).thenReturn(testScanJobRecord)
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(testCurrentTime)).thenReturn(
            emptyList(),
        )
        whenever(mockPirRepository.getAllExtractedProfiles()).thenReturn(listOf(testExtractedProfile))
        whenever(mockPirSchedulingRepository.getValidOptOutJobRecord(testExtractedProfile.dbId, includeDeprecated = true)).thenReturn(
            null,
        )
        whenever(mockEligibleOptOutJobProvider.getAllEligibleOptOutJobs(testCurrentTime)).thenReturn(
            emptyList(),
        )
        whenever(mockCurrentTimeProvider.currentTimeMillis()).thenReturn(testCurrentTime)
        whenever(mockPirRepository.latestBackgroundScanRunInMs()).thenReturn(testCurrentTime)

        // When
        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)

        // Then
        verify(mockPirScan).stop()
        verify(mockPixelSender).reportManualScanStarted(any(), any(), any(), eq(MANUAL_INITIAL), any(), any())
        verify(mockPixelSender).reportManualScanCompleted(any(), any(), any(), any(), any(), any(), any(), eq(MANUAL_INITIAL), any(), any())
        verify(mockPirSchedulingRepository, never()).saveOptOutJobRecords(
            listOf(
                OptOutJobRecord(
                    extractedProfileId = testExtractedProfile.dbId,
                    brokerName = testExtractedProfile.brokerName,
                    userProfileId = testExtractedProfile.profileQueryId,
                ),
            ),
        )
    }

    @Test
    fun whenExtractedProfilesExistThenCreatesOptOutJobs() = runTest {
        // Given
        whenever(mockPirRepository.getBrokersForOptOut(true)).thenReturn(listOf(testBrokerName))
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(listOf(testBrokerName))
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(listOf(testProfileQuery))
        whenever(
            mockPirSchedulingRepository.getValidScanJobRecord(
                testBrokerName,
                testProfileQuery.id,
            ),
        ).thenReturn(testScanJobRecord)
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(testCurrentTime)).thenReturn(
            emptyList(),
        )
        whenever(mockPirRepository.getAllExtractedProfiles()).thenReturn(listOf(testExtractedProfile))
        whenever(mockPirSchedulingRepository.getValidOptOutJobRecord(testExtractedProfile.dbId, includeDeprecated = true)).thenReturn(
            null,
        )
        whenever(mockEligibleOptOutJobProvider.getAllEligibleOptOutJobs(testCurrentTime)).thenReturn(
            emptyList(),
        )
        whenever(mockCurrentTimeProvider.currentTimeMillis()).thenReturn(testCurrentTime)
        whenever(mockPirRepository.latestBackgroundScanRunInMs()).thenReturn(testCurrentTime)

        // When
        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)

        // Then
        verify(mockPirSchedulingRepository).saveOptOutJobRecords(
            listOf(
                OptOutJobRecord(
                    extractedProfileId = testExtractedProfile.dbId,
                    brokerName = testExtractedProfile.brokerName,
                    userProfileId = testExtractedProfile.profileQueryId,
                ),
            ),
        )
    }

    @Test
    fun whenValidOptOutJobRecordExistsThenDoesNotCreateNewOptOutJob() = runTest {
        // Given
        whenever(mockPirRepository.getBrokersForOptOut(true)).thenReturn(listOf(testBrokerName))
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(listOf(testBrokerName))
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(listOf(testProfileQuery))
        whenever(
            mockPirSchedulingRepository.getValidScanJobRecord(
                testBrokerName,
                testProfileQuery.id,
            ),
        ).thenReturn(testScanJobRecord)
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(testCurrentTime)).thenReturn(
            emptyList(),
        )
        whenever(mockPirRepository.getAllExtractedProfiles()).thenReturn(listOf(testExtractedProfile))
        whenever(mockPirSchedulingRepository.getValidOptOutJobRecord(testExtractedProfile.dbId, includeDeprecated = true)).thenReturn(
            testOptOutJobRecord,
        )
        whenever(mockEligibleOptOutJobProvider.getAllEligibleOptOutJobs(testCurrentTime)).thenReturn(
            emptyList(),
        )
        whenever(mockCurrentTimeProvider.currentTimeMillis()).thenReturn(testCurrentTime)
        whenever(mockPirRepository.latestBackgroundScanRunInMs()).thenReturn(testCurrentTime)

        // When
        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)

        // Then
        verify(mockPirSchedulingRepository, never()).saveOptOutJobRecords(any())
    }

    @Test
    fun whenExtractedProfileBrokerNotActiveThenDoesNotCreateOptOutJob() = runTest {
        // Given
        val inactiveBrokerExtractedProfile =
            testExtractedProfile.copy(brokerName = "inactive-broker")
        whenever(mockPirRepository.getBrokersForOptOut(true)).thenReturn(emptyList())
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(listOf(testBrokerName))
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(listOf(testProfileQuery))
        whenever(
            mockPirSchedulingRepository.getValidScanJobRecord(
                testBrokerName,
                testProfileQuery.id,
            ),
        ).thenReturn(testScanJobRecord)
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(testCurrentTime)).thenReturn(
            emptyList(),
        )
        whenever(mockPirRepository.getAllExtractedProfiles()).thenReturn(
            listOf(
                inactiveBrokerExtractedProfile,
            ),
        )
        whenever(mockEligibleOptOutJobProvider.getAllEligibleOptOutJobs(testCurrentTime)).thenReturn(
            emptyList(),
        )
        whenever(mockCurrentTimeProvider.currentTimeMillis()).thenReturn(testCurrentTime)
        whenever(mockPirRepository.latestBackgroundScanRunInMs()).thenReturn(testCurrentTime)

        // When
        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)

        // Then
        verify(mockPirSchedulingRepository, never()).saveOptOutJobRecords(any())
    }

    @Test
    fun whenEligibleOptOutJobsExistAndBrokerDoesNotSupportFormOptOutThenDoesNothing() = runTest {
        // Given
        whenever(mockPirRepository.getBrokersForOptOut(true)).thenReturn(listOf("some-other-broker"))
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(listOf(testBrokerName))
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(listOf(testProfileQuery))
        whenever(
            mockPirSchedulingRepository.getValidScanJobRecord(
                testBrokerName,
                testProfileQuery.id,
            ),
        ).thenReturn(testScanJobRecord)
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(testCurrentTime)).thenReturn(
            emptyList(),
        )
        whenever(mockPirRepository.getAllExtractedProfiles()).thenReturn(emptyList())
        whenever(mockEligibleOptOutJobProvider.getAllEligibleOptOutJobs(testCurrentTime)).thenReturn(
            listOf(testOptOutJobRecord),
        )
        whenever(mockCurrentTimeProvider.currentTimeMillis()).thenReturn(testCurrentTime)
        whenever(
            mockPirOptOut.executeOptOutForJobs(
                eq(listOf(testOptOutJobRecord)),
                eq(mockContext),
                any(),
            ),
        ).thenReturn(Result.success(Unit))
        whenever(mockPirRepository.latestBackgroundScanRunInMs()).thenReturn(testCurrentTime)

        // When
        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)

        // Then
        verify(mockPixelSender).reportManualScanStarted(any(), any(), any(), eq(MANUAL_INITIAL), any(), any())
        verify(mockPixelSender).reportManualScanCompleted(any(), any(), any(), any(), any(), any(), any(), eq(MANUAL_INITIAL), any(), any())
        verify(mockPirOptOut, never()).executeOptOutForJobs(eq(listOf(testOptOutJobRecord)), eq(mockContext), any())
    }

    @Test
    fun whenEligibleOptOutJobsExistAndBrokerSupportsFormOptOutThenExecutesOptOut() = runTest {
        // Given
        whenever(mockPirRepository.getBrokersForOptOut(true)).thenReturn(listOf(testBrokerName))
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(listOf(testBrokerName))
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(listOf(testProfileQuery))
        whenever(
            mockPirSchedulingRepository.getValidScanJobRecord(
                testBrokerName,
                testProfileQuery.id,
            ),
        ).thenReturn(testScanJobRecord)
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(testCurrentTime)).thenReturn(
            emptyList(),
        )
        whenever(mockPirRepository.getAllExtractedProfiles()).thenReturn(emptyList())
        whenever(mockEligibleOptOutJobProvider.getAllEligibleOptOutJobs(testCurrentTime)).thenReturn(
            listOf(testOptOutJobRecord),
        )
        whenever(mockCurrentTimeProvider.currentTimeMillis()).thenReturn(testCurrentTime)
        whenever(
            mockPirOptOut.executeOptOutForJobs(
                eq(listOf(testOptOutJobRecord)),
                eq(mockContext),
                any(),
            ),
        ).thenReturn(Result.success(Unit))
        whenever(mockPirRepository.latestBackgroundScanRunInMs()).thenReturn(testCurrentTime)

        // When
        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)

        // Then
        verify(mockPirOptOut).executeOptOutForJobs(eq(listOf(testOptOutJobRecord)), eq(mockContext), any())
    }

    @Test
    fun whenEligibleOptOutJobsExistButBrokerDoesNotSupportFormOptOutThenDoesNotExecuteOptOut() =
        runTest {
            // Given
            whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(listOf(testBrokerName))
            whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(listOf(testProfileQuery))
            whenever(
                mockPirSchedulingRepository.getValidScanJobRecord(
                    testBrokerName,
                    testProfileQuery.id,
                ),
            ).thenReturn(testScanJobRecord)
            whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(testCurrentTime)).thenReturn(
                emptyList(),
            )
            whenever(mockPirRepository.getAllExtractedProfiles()).thenReturn(emptyList())
            whenever(mockEligibleOptOutJobProvider.getAllEligibleOptOutJobs(testCurrentTime)).thenReturn(
                listOf(testOptOutJobRecord),
            )
            whenever(mockPirRepository.getBrokersForOptOut(true)).thenReturn(emptyList())
            whenever(mockCurrentTimeProvider.currentTimeMillis()).thenReturn(testCurrentTime)
            whenever(mockPirRepository.latestBackgroundScanRunInMs()).thenReturn(testCurrentTime)

            // When
            testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)

            // Then
            verify(mockPirOptOut, never()).executeOptOutForJobs(
                eq(listOf(testOptOutJobRecord)),
                eq(mockContext),
                any(),
            )
        }

    @Test
    fun whenRunEligibleJobsThenAllRequiredMethodsAreCalled() = runTest {
        // Given
        whenever(mockPirRepository.getBrokersForOptOut(true)).thenReturn(listOf(testBrokerName))
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(listOf(testBrokerName))
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(listOf(testProfileQuery))
        whenever(
            mockPirSchedulingRepository.getValidScanJobRecord(
                testBrokerName,
                testProfileQuery.id,
            ),
        ).thenReturn(null)
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(testCurrentTime)).thenReturn(
            listOf(testScanJobRecord),
        )
        whenever(mockPirRepository.getAllExtractedProfiles()).thenReturn(listOf(testExtractedProfile))
        whenever(mockPirSchedulingRepository.getValidOptOutJobRecord(testExtractedProfile.dbId, includeDeprecated = true)).thenReturn(
            null,
        )
        whenever(mockEligibleOptOutJobProvider.getAllEligibleOptOutJobs(testCurrentTime)).thenReturn(
            listOf(testOptOutJobRecord),
        )
        whenever(mockPirRepository.getBrokersForOptOut(true)).thenReturn(listOf(testBrokerName))
        whenever(mockCurrentTimeProvider.currentTimeMillis()).thenReturn(testCurrentTime)
        whenever(
            mockPirScan.executeScanForJobs(
                eq(listOf(testScanJobRecord)),
                eq(mockContext),
                eq(RunType.MANUAL),
                any(),
                anyOrNull(),
                anyOrNull(),
                anyOrNull(),
            ),
        ).thenReturn(Result.success(Unit))
        whenever(
            mockPirOptOut.executeOptOutForJobs(
                eq(listOf(testOptOutJobRecord)),
                eq(mockContext),
                any(),
            ),
        ).thenReturn(Result.success(Unit))
        whenever(mockPirRepository.latestBackgroundScanRunInMs()).thenReturn(testCurrentTime)

        // When
        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)

        // Then
        // Verify all major operations are called
        verify(mockPirScan).stop()
        verify(mockPirRepository).getAllActiveBrokers()
        verify(mockPirRepository).getAllUserProfileQueries()
        verify(mockPirSchedulingRepository).getValidScanJobRecord(
            testBrokerName,
            testProfileQuery.id,
        )
        verify(mockPirSchedulingRepository).saveScanJobRecords(
            listOf(ScanJobRecord(brokerName = testBrokerName, userProfileId = testProfileQuery.id)),
        )
        verify(mockEligibleScanJobProvider).getAllEligibleScanJobs(testCurrentTime)
        verify(mockPirScan).executeScanForJobs(
            eq(listOf(testScanJobRecord)),
            eq(mockContext),
            eq(RunType.MANUAL),
            any(),
            anyOrNull(),
            anyOrNull(),
            anyOrNull(),
        )
        verify(mockPirRepository).getAllExtractedProfiles()
        verify(mockPirSchedulingRepository).getValidOptOutJobRecord(testExtractedProfile.dbId, includeDeprecated = true)
        verify(mockPirSchedulingRepository).saveOptOutJobRecords(
            listOf(
                OptOutJobRecord(
                    extractedProfileId = testExtractedProfile.dbId,
                    brokerName = testExtractedProfile.brokerName,
                    userProfileId = testExtractedProfile.profileQueryId,
                ),
            ),
        )
        verify(mockEligibleOptOutJobProvider).getAllEligibleOptOutJobs(testCurrentTime)
        verify(mockPirRepository).getBrokersForOptOut(true)
        verify(mockPirOptOut).executeOptOutForJobs(eq(listOf(testOptOutJobRecord)), eq(mockContext), any())
    }

    @Test
    fun whenRunEligibleJobsThenStopsPirScanFirst() = runTest {
        // Given
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(emptyList())
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(emptyList())
        whenever(mockPirRepository.latestBackgroundScanRunInMs()).thenReturn(testCurrentTime)

        // When
        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)

        // Then
        verify(mockPirScan).stop()
    }

    @Test
    fun whenDeprecatedProfileWithExtractedProfilesThenCreatesOptOutJob() = runTest {
        // Given
        val extractedProfileForDeprecatedProfile = testExtractedProfile.copy(
            profileQueryId = testDeprecatedProfileQuery.id,
        )
        whenever(mockPirRepository.getBrokersForOptOut(true)).thenReturn(listOf(testBrokerName))
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(listOf(testBrokerName))
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(
            listOf(testDeprecatedProfileQuery),
        )
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(testCurrentTime)).thenReturn(
            emptyList(),
        )
        whenever(mockPirRepository.getAllExtractedProfiles()).thenReturn(
            listOf(extractedProfileForDeprecatedProfile),
        )
        whenever(mockPirSchedulingRepository.getValidOptOutJobRecord(extractedProfileForDeprecatedProfile.dbId, includeDeprecated = true)).thenReturn(
            null,
        )
        whenever(mockEligibleOptOutJobProvider.getAllEligibleOptOutJobs(testCurrentTime)).thenReturn(
            emptyList(),
        )
        whenever(mockCurrentTimeProvider.currentTimeMillis()).thenReturn(testCurrentTime)
        whenever(mockPirRepository.latestBackgroundScanRunInMs()).thenReturn(testCurrentTime)

        // When
        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)

        // Then
        // Should create opt-out job even for deprecated profile if it has extracted profiles
        verify(mockPirSchedulingRepository).saveOptOutJobRecords(
            listOf(
                OptOutJobRecord(
                    extractedProfileId = extractedProfileForDeprecatedProfile.dbId,
                    brokerName = extractedProfileForDeprecatedProfile.brokerName,
                    userProfileId = extractedProfileForDeprecatedProfile.profileQueryId,
                ),
            ),
        )
    }

    @Test
    fun whenDeprecatedProfileWithExtractedProfilesAndExistingOptOutJobThenDoesNotCreateNew() = runTest {
        // Given
        val extractedProfileForDeprecatedProfile = testExtractedProfile.copy(
            profileQueryId = testDeprecatedProfileQuery.id,
        )
        val existingOptOutJob = testOptOutJobRecord.copy(
            extractedProfileId = extractedProfileForDeprecatedProfile.dbId,
            userProfileId = testDeprecatedProfileQuery.id,
        )
        whenever(mockPirRepository.getBrokersForOptOut(true)).thenReturn(listOf(testBrokerName))
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(listOf(testBrokerName))
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(
            listOf(testDeprecatedProfileQuery),
        )
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(testCurrentTime)).thenReturn(
            emptyList(),
        )
        whenever(mockPirRepository.getAllExtractedProfiles()).thenReturn(
            listOf(extractedProfileForDeprecatedProfile),
        )
        whenever(mockPirSchedulingRepository.getValidOptOutJobRecord(extractedProfileForDeprecatedProfile.dbId, includeDeprecated = true)).thenReturn(
            existingOptOutJob,
        )
        whenever(mockEligibleOptOutJobProvider.getAllEligibleOptOutJobs(testCurrentTime)).thenReturn(
            emptyList(),
        )
        whenever(mockCurrentTimeProvider.currentTimeMillis()).thenReturn(testCurrentTime)
        whenever(mockPirRepository.latestBackgroundScanRunInMs()).thenReturn(testCurrentTime)

        // When
        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)

        // Then
        // Should not create new opt-out job if one already exists
        verify(mockPirSchedulingRepository, never()).saveOptOutJobRecords(any())
    }

    @Test
    fun whenMixOfDeprecatedAndNonDeprecatedProfilesThenCreatesJobsCorrectly() = runTest {
        // Given
        val extractedProfileForNormal = testExtractedProfile.copy(
            dbId = 100L,
            profileQueryId = testProfileQuery.id,
        )
        val extractedProfileForDeprecated = testExtractedProfile.copy(
            dbId = 200L,
            profileQueryId = testDeprecatedProfileQuery.id,
        )
        whenever(mockPirRepository.getBrokersForOptOut(true)).thenReturn(listOf(testBrokerName))
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(listOf(testBrokerName))
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(
            listOf(testProfileQuery, testDeprecatedProfileQuery),
        )
        whenever(
            mockPirSchedulingRepository.getValidScanJobRecord(
                testBrokerName,
                testProfileQuery.id,
            ),
        ).thenReturn(testScanJobRecord)
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(testCurrentTime)).thenReturn(
            emptyList(),
        )
        whenever(mockPirRepository.getAllExtractedProfiles()).thenReturn(
            listOf(extractedProfileForNormal, extractedProfileForDeprecated),
        )
        whenever(mockPirSchedulingRepository.getValidOptOutJobRecord(extractedProfileForNormal.dbId, includeDeprecated = true)).thenReturn(
            null,
        )
        whenever(mockPirSchedulingRepository.getValidOptOutJobRecord(extractedProfileForDeprecated.dbId, includeDeprecated = true)).thenReturn(
            null,
        )
        whenever(mockEligibleOptOutJobProvider.getAllEligibleOptOutJobs(testCurrentTime)).thenReturn(
            emptyList(),
        )
        whenever(mockCurrentTimeProvider.currentTimeMillis()).thenReturn(testCurrentTime)
        whenever(mockPirRepository.latestBackgroundScanRunInMs()).thenReturn(testCurrentTime)

        // When
        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)

        // Then
        // Should create scan job only for non-deprecated profile
        verify(mockPirSchedulingRepository, never()).saveScanJobRecords(any())

        // Should create opt-out jobs for both profiles since both have extracted profiles
        verify(mockPirSchedulingRepository).saveOptOutJobRecords(
            listOf(
                OptOutJobRecord(
                    extractedProfileId = extractedProfileForNormal.dbId,
                    brokerName = extractedProfileForNormal.brokerName,
                    userProfileId = extractedProfileForNormal.profileQueryId,
                ),
                OptOutJobRecord(
                    extractedProfileId = extractedProfileForDeprecated.dbId,
                    brokerName = extractedProfileForDeprecated.brokerName,
                    userProfileId = extractedProfileForDeprecated.profileQueryId,
                ),
            ),
        )
    }

    @Test
    fun whenStopThenCallsStopOnPirScanAndPirOptOut() {
        // When
        testee.stop()

        // Then
        verify(mockPirScan).stop()
        verify(mockPirOptOut).stop()
    }

    @Test
    fun whenFirstManualScanRunThenSetLastBgScanInitialValue() = runTest {
        // Given
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(listOf(testBrokerName))
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(listOf(testProfileQuery))
        whenever(mockPirRepository.getBrokersForOptOut(true)).thenReturn(emptyList())
        whenever(
            mockPirSchedulingRepository.getValidScanJobRecord(
                testBrokerName,
                testProfileQuery.id,
            ),
        ).thenReturn(testScanJobRecord)
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(testCurrentTime)).thenReturn(
            emptyList(),
        )
        whenever(mockPirRepository.getAllExtractedProfiles()).thenReturn(emptyList())
        whenever(mockEligibleOptOutJobProvider.getAllEligibleOptOutJobs(testCurrentTime)).thenReturn(
            emptyList(),
        )
        whenever(mockCurrentTimeProvider.currentTimeMillis()).thenReturn(testCurrentTime)
        whenever(mockPirRepository.latestBackgroundScanRunInMs()).thenReturn(0L)

        // When
        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)

        // Then
        verify(mockPirRepository).setLatestBackgroundScanRunInMs(any())
    }

    @Test
    fun whenFirstScheduledScanRunThenSetLastBgScanInitialValue() = runTest {
        // Given
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(listOf(testBrokerName))
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(listOf(testProfileQuery))
        whenever(mockPirRepository.getBrokersForOptOut(true)).thenReturn(emptyList())
        whenever(
            mockPirSchedulingRepository.getValidScanJobRecord(
                testBrokerName,
                testProfileQuery.id,
            ),
        ).thenReturn(testScanJobRecord)
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(testCurrentTime)).thenReturn(
            emptyList(),
        )
        whenever(mockPirRepository.getAllExtractedProfiles()).thenReturn(emptyList())
        whenever(mockEligibleOptOutJobProvider.getAllEligibleOptOutJobs(testCurrentTime)).thenReturn(
            emptyList(),
        )
        whenever(mockCurrentTimeProvider.currentTimeMillis()).thenReturn(testCurrentTime)
        whenever(mockPirRepository.latestBackgroundScanRunInMs()).thenReturn(0L)

        // When
        testee.runEligibleJobs(mockContext, SCHEDULED, PirRunMode.SCAN_AND_OPT_OUT)

        // Then
        verify(mockPirRepository).setLatestBackgroundScanRunInMs(any())
    }

    @Test
    fun whenNextScheduledScanRunThenUpdateBgScanRun() = runTest {
        // Given
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(listOf(testBrokerName))
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(listOf(testProfileQuery))
        whenever(mockPirRepository.getBrokersForOptOut(true)).thenReturn(emptyList())
        whenever(
            mockPirSchedulingRepository.getValidScanJobRecord(
                testBrokerName,
                testProfileQuery.id,
            ),
        ).thenReturn(testScanJobRecord)
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(testCurrentTime)).thenReturn(
            emptyList(),
        )
        whenever(mockPirRepository.getAllExtractedProfiles()).thenReturn(emptyList())
        whenever(mockEligibleOptOutJobProvider.getAllEligibleOptOutJobs(testCurrentTime)).thenReturn(
            emptyList(),
        )
        whenever(mockCurrentTimeProvider.currentTimeMillis()).thenReturn(testCurrentTime)
        whenever(mockPirRepository.latestBackgroundScanRunInMs()).thenReturn(testCurrentTime)

        // When
        testee.runEligibleJobs(mockContext, SCHEDULED, PirRunMode.SCAN_AND_OPT_OUT)

        // Then
        verify(mockPirRepository).setLatestBackgroundScanRunInMs(testCurrentTime)
    }

    @Test
    fun whenNextManualScanRunThenDontUpdateBgScanRun() = runTest {
        // Given
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(listOf(testBrokerName))
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(listOf(testProfileQuery))
        whenever(mockPirRepository.getBrokersForOptOut(true)).thenReturn(emptyList())
        whenever(
            mockPirSchedulingRepository.getValidScanJobRecord(
                testBrokerName,
                testProfileQuery.id,
            ),
        ).thenReturn(testScanJobRecord)
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(testCurrentTime)).thenReturn(
            emptyList(),
        )
        whenever(mockPirRepository.getAllExtractedProfiles()).thenReturn(emptyList())
        whenever(mockEligibleOptOutJobProvider.getAllEligibleOptOutJobs(testCurrentTime)).thenReturn(
            emptyList(),
        )
        whenever(mockCurrentTimeProvider.currentTimeMillis()).thenReturn(testCurrentTime)
        whenever(mockPirRepository.latestBackgroundScanRunInMs()).thenReturn(testCurrentTime)

        // When
        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)

        // Then
        verify(mockPirRepository, never()).setLatestBackgroundScanRunInMs(any())
    }

    @Test
    fun whenEmptyActiveBrokersThenCallsBrokerJsonUpdater() = runTest {
        // Given
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(emptyList())
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(testUserProfileQueries)
        whenever(mockBrokerJsonUpdater.update()).thenReturn(true)

        // When
        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)

        // Then
        verify(mockBrokerJsonUpdater).update()
    }

    @Test
    fun whenEmptyActiveBrokersAndUpdatePopulatesBrokersThenScanProceeds() = runTest {
        // Given - first call returns empty, second call (after update) returns brokers
        whenever(mockPirRepository.getAllActiveBrokers())
            .thenReturn(emptyList())
            .thenReturn(testActiveBrokers)
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(testUserProfileQueries)
        whenever(mockBrokerJsonUpdater.update()).thenReturn(true)
        whenever(mockPirRepository.getBrokersForOptOut(true)).thenReturn(emptyList())
        whenever(
            mockPirSchedulingRepository.getValidScanJobRecord(
                testBrokerName,
                testProfileQuery.id,
            ),
        ).thenReturn(testScanJobRecord)
        whenever(
            mockPirSchedulingRepository.getValidScanJobRecord(
                testBrokerName2,
                testProfileQuery.id,
            ),
        ).thenReturn(testScanJobRecord)
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(testCurrentTime)).thenReturn(
            emptyList(),
        )
        whenever(mockPirRepository.getAllExtractedProfiles()).thenReturn(emptyList())
        whenever(mockEligibleOptOutJobProvider.getAllEligibleOptOutJobs(testCurrentTime)).thenReturn(
            emptyList(),
        )
        whenever(mockCurrentTimeProvider.currentTimeMillis()).thenReturn(testCurrentTime)
        whenever(mockPirRepository.latestBackgroundScanRunInMs()).thenReturn(testCurrentTime)

        // When
        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)

        // Then - scan should proceed (scan jobs attempted, not just completing with empty brokers)
        verify(mockBrokerJsonUpdater).update()
        verify(mockEligibleScanJobProvider).getAllEligibleScanJobs(testCurrentTime)
    }

    @Test
    fun whenEmptyActiveBrokersAndUpdateStillYieldsEmptyThenCompletesRun() = runTest {
        // Given - both calls return empty
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(emptyList())
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(testUserProfileQueries)
        whenever(mockBrokerJsonUpdater.update()).thenReturn(false)

        // When
        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)

        // Then
        verify(mockBrokerJsonUpdater).update()
        verify(mockPixelSender).reportManualScanStarted(any(), any(), any(), eq(MANUAL_INITIAL), any(), any())
        // No eligible scan jobs (broker data still empty) -> first-scan activation pixel does not fire
        verify(mockPixelSender, never()).reportFirstScanStarted(any())
        verify(mockPixelSender).reportManualScanCompleted(any(), any(), any(), any(), any(), any(), any(), eq(MANUAL_INITIAL), any(), any())
        verifyNoMoreInteractions(mockPixelSender)
        verifyNoInteractions(mockEligibleScanJobProvider)
    }

    @Test
    fun whenActiveBrokersExistThenBrokerJsonUpdaterNotCalled() = runTest {
        // Given
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(testActiveBrokers)
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(testUserProfileQueries)
        whenever(mockPirRepository.getBrokersForOptOut(true)).thenReturn(emptyList())
        whenever(
            mockPirSchedulingRepository.getValidScanJobRecord(
                testBrokerName,
                testProfileQuery.id,
            ),
        ).thenReturn(testScanJobRecord)
        whenever(
            mockPirSchedulingRepository.getValidScanJobRecord(
                testBrokerName2,
                testProfileQuery.id,
            ),
        ).thenReturn(testScanJobRecord)
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(testCurrentTime)).thenReturn(
            emptyList(),
        )
        whenever(mockPirRepository.getAllExtractedProfiles()).thenReturn(emptyList())
        whenever(mockEligibleOptOutJobProvider.getAllEligibleOptOutJobs(testCurrentTime)).thenReturn(
            emptyList(),
        )
        whenever(mockCurrentTimeProvider.currentTimeMillis()).thenReturn(testCurrentTime)
        whenever(mockPirRepository.latestBackgroundScanRunInMs()).thenReturn(testCurrentTime)

        // When
        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)

        // Then
        verifyNoInteractions(mockBrokerJsonUpdater)
    }

    @Test
    fun whenEmptyActiveBrokersAndFeatureFlagDisabledThenDoesNotCallBrokerJsonUpdater() = runTest {
        // Given
        whenever(mockEnsureBrokerDataToggle.isEnabled()).thenReturn(false)
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(emptyList())
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(testUserProfileQueries)

        // When
        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)

        // Then
        verifyNoInteractions(mockBrokerJsonUpdater)
        verify(mockPixelSender).reportManualScanStarted(any(), any(), any(), eq(MANUAL_INITIAL), any(), any())
        // No eligible scan jobs (no active brokers) -> first-scan activation pixel does not fire
        verify(mockPixelSender, never()).reportFirstScanStarted(any())
        verify(mockPixelSender).reportManualScanCompleted(any(), any(), any(), any(), any(), any(), any(), eq(MANUAL_INITIAL), any(), any())
        verifyNoMoreInteractions(mockPixelSender)
    }

    @Test
    fun whenManualInitialRunThenWideEventLifecycleCalled() = runTest {
        // Given
        whenever(mockPirRepository.getBrokersForOptOut(true)).thenReturn(listOf(testBrokerName))
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(listOf(testBrokerName))
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(listOf(testProfileQuery))
        whenever(mockPirSchedulingRepository.getValidScanJobRecord(testBrokerName, testProfileQuery.id))
            .thenReturn(testScanJobRecord)
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(testCurrentTime))
            .thenReturn(listOf(testScanJobRecord))
        whenever(mockPirRepository.getAllExtractedProfiles()).thenReturn(emptyList())
        whenever(mockEligibleOptOutJobProvider.getAllEligibleOptOutJobs(testCurrentTime))
            .thenReturn(listOf(testOptOutJobRecord))
        whenever(mockCurrentTimeProvider.currentTimeMillis()).thenReturn(testCurrentTime)
        whenever(
            mockPirScan.executeScanForJobs(
                eq(listOf(testScanJobRecord)),
                eq(mockContext),
                eq(RunType.MANUAL),
                any(),
                anyOrNull(),
                anyOrNull(),
                anyOrNull(),
            ),
        ).thenReturn(Result.success(Unit))
        whenever(mockPirOptOut.executeOptOutForJobs(eq(listOf(testOptOutJobRecord)), eq(mockContext), any()))
            .thenReturn(Result.success(Unit))
        whenever(mockPirRepository.latestBackgroundScanRunInMs()).thenReturn(testCurrentTime)

        // When
        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)

        // Then
        verify(mockPirScanWideEvent).onRunStarted(
            executionType = MANUAL_INITIAL,
            profileQueriesCount = 1,
            brokerCount = 1,
            totalScanJobs = 1,
            webViewCount = 1,
            isPowerSavingEnabled = false,
            isVpnConnected = false,
            batteryOptimizationsEnabled = false,
            notificationsPermissionGranted = false,
            isTrackerBlockingEnabled = false,
            isFreeScan = false,
        )
        verify(mockPirScanWideEvent).onScanCompleted(any())
        verify(mockPirScanWideEvent).onOptOutStarted(any())
        verify(mockPirScanWideEvent).onOptOutCompleted(any(), any())
        verify(mockPirScanWideEvent, never()).onOptOutSkipped(any())
        verify(mockPirScanWideEvent, never()).onRunFailed(any(), any(), anyOrNull())
        verify(mockPirScanWideEvent, never()).onRunCancelled(any(), any())
    }

    @Test
    fun whenManualEditProfileRunThenWideEventLifecycleCalled() = runTest {
        // Given
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(listOf(testBrokerName))
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(listOf(testProfileQuery))
        whenever(mockPirRepository.getBrokersForOptOut(true)).thenReturn(emptyList())
        whenever(mockPirSchedulingRepository.getValidScanJobRecord(testBrokerName, testProfileQuery.id))
            .thenReturn(testScanJobRecord)
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(testCurrentTime))
            .thenReturn(emptyList())
        whenever(mockPirRepository.getAllExtractedProfiles()).thenReturn(emptyList())
        whenever(mockEligibleOptOutJobProvider.getAllEligibleOptOutJobs(testCurrentTime))
            .thenReturn(emptyList())
        whenever(mockCurrentTimeProvider.currentTimeMillis()).thenReturn(testCurrentTime)
        whenever(mockPirRepository.latestBackgroundScanRunInMs()).thenReturn(testCurrentTime)

        // When
        testee.runEligibleJobs(mockContext, MANUAL_EDIT_PROFILE, PirRunMode.SCAN_AND_OPT_OUT)

        // Then
        verify(mockPirScanWideEvent).onRunStarted(
            executionType = MANUAL_EDIT_PROFILE,
            profileQueriesCount = 1,
            brokerCount = 1,
            totalScanJobs = 0,
            webViewCount = 0,
            isPowerSavingEnabled = false,
            isVpnConnected = false,
            batteryOptimizationsEnabled = false,
            notificationsPermissionGranted = false,
            isTrackerBlockingEnabled = false,
            isFreeScan = false,
        )
        verify(mockPirScanWideEvent).onScanCompleted(any())
        verify(mockPirScanWideEvent).onOptOutSkipped(any())
        verify(mockPirScanWideEvent, never()).onOptOutStarted(any())
        verify(mockPirScanWideEvent, never()).onOptOutCompleted(any(), any())
    }

    @Test
    fun whenScheduledRunThenWideEventLifecycleCalled() = runTest {
        // Given
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(listOf(testBrokerName))
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(listOf(testProfileQuery))
        whenever(mockPirRepository.getBrokersForOptOut(true)).thenReturn(emptyList())
        whenever(mockPirSchedulingRepository.getValidScanJobRecord(testBrokerName, testProfileQuery.id))
            .thenReturn(testScanJobRecord)
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(testCurrentTime))
            .thenReturn(listOf(testScanJobRecord))
        whenever(mockPirRepository.getAllExtractedProfiles()).thenReturn(emptyList())
        whenever(mockEligibleOptOutJobProvider.getAllEligibleOptOutJobs(testCurrentTime))
            .thenReturn(emptyList())
        whenever(mockCurrentTimeProvider.currentTimeMillis()).thenReturn(testCurrentTime)
        whenever(
            mockPirScan.executeScanForJobs(
                eq(listOf(testScanJobRecord)),
                eq(mockContext),
                eq(RunType.SCHEDULED),
                any(),
                anyOrNull(),
                anyOrNull(),
                anyOrNull(),
            ),
        ).thenReturn(Result.success(Unit))
        whenever(mockPirRepository.latestBackgroundScanRunInMs()).thenReturn(testCurrentTime)

        // When
        testee.runEligibleJobs(mockContext, SCHEDULED, PirRunMode.SCAN_AND_OPT_OUT)

        // Then - scheduled runs now also drive the wide-event lifecycle (sampling is handled
        // inside the wide-event impl, not at the call site).
        verify(mockPirScanWideEvent).onRunStarted(
            executionType = SCHEDULED,
            profileQueriesCount = 1,
            brokerCount = 1,
            totalScanJobs = 1,
            webViewCount = 1,
            isPowerSavingEnabled = false,
            isVpnConnected = false,
            batteryOptimizationsEnabled = false,
            notificationsPermissionGranted = false,
            isTrackerBlockingEnabled = false,
            isFreeScan = false,
        )
        verify(mockPirScanWideEvent).onScanCompleted(SCHEDULED)
        verify(mockPirScanWideEvent).onOptOutSkipped(SCHEDULED)
    }

    @Test
    fun whenManualRunHasNoActiveBrokersThenWideEventOnRunFailed() = runTest {
        // Given
        whenever(mockEnsureBrokerDataToggle.isEnabled()).thenReturn(false)
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(emptyList())
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(listOf(testProfileQuery))
        whenever(mockCurrentTimeProvider.currentTimeMillis()).thenReturn(testCurrentTime)
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(testCurrentTime))
            .thenReturn(emptyList())

        // When
        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)

        // Then
        verify(mockPirScanWideEvent).onRunStarted(
            executionType = MANUAL_INITIAL,
            profileQueriesCount = 1,
            brokerCount = 0,
            totalScanJobs = 0,
            webViewCount = 0,
            isPowerSavingEnabled = false,
            isVpnConnected = false,
            batteryOptimizationsEnabled = false,
            notificationsPermissionGranted = false,
            isTrackerBlockingEnabled = false,
            isFreeScan = false,
        )
        verify(mockPirScanWideEvent).onRunFailed(any(), eq(FailureReason.NO_ACTIVE_BROKERS), anyOrNull())
        verify(mockPirScanWideEvent, never()).onScanCompleted(any())
        verify(mockPirScanWideEvent, never()).onOptOutStarted(any())
        verify(mockPirScanWideEvent, never()).onOptOutSkipped(any())
    }

    @Test
    fun whenScanThrowsCancellationExceptionThenWideEventOnRunCancelled() = runTest {
        // Given
        whenever(mockPirRepository.getBrokersForOptOut(true)).thenReturn(emptyList())
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(listOf(testBrokerName))
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(listOf(testProfileQuery))
        whenever(mockPirSchedulingRepository.getValidScanJobRecord(testBrokerName, testProfileQuery.id))
            .thenReturn(testScanJobRecord)
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(testCurrentTime))
            .thenReturn(listOf(testScanJobRecord))
        whenever(mockCurrentTimeProvider.currentTimeMillis()).thenReturn(testCurrentTime)
        whenever(mockPirRepository.latestBackgroundScanRunInMs()).thenReturn(testCurrentTime)
        whenever(
            mockPirScan.executeScanForJobs(
                eq(listOf(testScanJobRecord)),
                eq(mockContext),
                eq(RunType.MANUAL),
                any(),
                anyOrNull(),
                anyOrNull(),
                anyOrNull(),
            ),
        ).thenThrow(CancellationException("cancelled"))

        // When
        try {
            testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)
            fail("Expected CancellationException to propagate")
        } catch (e: CancellationException) {
            assertEquals("cancelled", e.message)
        }

        // Then
        verify(mockPirScanWideEvent).onRunStarted(
            executionType = MANUAL_INITIAL,
            profileQueriesCount = 1,
            brokerCount = 1,
            totalScanJobs = 1,
            webViewCount = 1,
            isPowerSavingEnabled = false,
            isVpnConnected = false,
            batteryOptimizationsEnabled = false,
            notificationsPermissionGranted = false,
            isTrackerBlockingEnabled = false,
            isFreeScan = false,
        )
        verify(mockPirScanWideEvent).onRunCancelled(any(), any())
        verify(mockPirScanWideEvent, never()).onScanCompleted(any())
        verify(mockPirScanWideEvent, never()).onRunFailed(any(), any(), anyOrNull())
    }

    @Test
    fun whenScanThrowsIllegalStateExceptionThenWideEventOnRunFailedWithIllegalStateException() = runTest {
        // Given
        whenever(mockPirRepository.getBrokersForOptOut(true)).thenReturn(emptyList())
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(listOf(testBrokerName))
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(listOf(testProfileQuery))
        whenever(mockPirSchedulingRepository.getValidScanJobRecord(testBrokerName, testProfileQuery.id))
            .thenReturn(testScanJobRecord)
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(testCurrentTime))
            .thenReturn(listOf(testScanJobRecord))
        whenever(mockCurrentTimeProvider.currentTimeMillis()).thenReturn(testCurrentTime)
        whenever(mockPirRepository.latestBackgroundScanRunInMs()).thenReturn(testCurrentTime)
        whenever(
            mockPirScan.executeScanForJobs(
                eq(listOf(testScanJobRecord)),
                eq(mockContext),
                eq(RunType.MANUAL),
                any(),
                anyOrNull(),
                anyOrNull(),
                anyOrNull(),
            ),
        ).thenThrow(IllegalStateException("boom"))

        // When
        try {
            testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)
            fail("Expected IllegalStateException to propagate")
        } catch (e: IllegalStateException) {
            assertEquals("boom", e.message)
        }

        // Then
        verify(mockPirScanWideEvent).onRunStarted(
            executionType = MANUAL_INITIAL,
            profileQueriesCount = 1,
            brokerCount = 1,
            totalScanJobs = 1,
            webViewCount = 1,
            isPowerSavingEnabled = false,
            isVpnConnected = false,
            batteryOptimizationsEnabled = false,
            notificationsPermissionGranted = false,
            isTrackerBlockingEnabled = false,
            isFreeScan = false,
        )
        verify(mockPirScanWideEvent).onRunFailed(any(), eq(FailureReason.ILLEGAL_STATE_EXCEPTION), anyOrNull())
        verify(mockPirScanWideEvent, never()).onScanCompleted(any())
        verify(mockPirScanWideEvent, never()).onRunCancelled(any(), any())
    }

    @Test
    fun whenScanThrowsRendererGoneThenFiresPixelAndReturnsFailureWithoutRethrowing() = runTest {
        // Given
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(listOf(testBrokerName))
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(testUserProfileQueries)
        whenever(mockPirRepository.getBrokersForOptOut(true)).thenReturn(emptyList())
        whenever(
            mockPirSchedulingRepository.getValidScanJobRecord(testBrokerName, testProfileQuery.id),
        ).thenReturn(testScanJobRecord)
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(testCurrentTime)).thenReturn(
            listOf(testScanJobRecord),
        )
        whenever(mockCurrentTimeProvider.currentTimeMillis()).thenReturn(testCurrentTime)
        whenever(mockPirRepository.latestBackgroundScanRunInMs()).thenReturn(testCurrentTime)
        whenever(
            mockPirScan.executeScanForJobs(any(), eq(mockContext), eq(RunType.MANUAL), any(), anyOrNull(), anyOrNull(), anyOrNull()),
        ).thenAnswer { throw PirRendererGoneException(didCrash = true) }

        // When - runEligibleJobs must NOT rethrow; it must convert renderer-gone into a failure Result
        // so the foreground service's launch{} coroutine does not crash the :pir process.
        val result = testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)

        // Then
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is PirRendererGoneException)
        verify(mockPixelSender).reportRendererGone(executionType = MANUAL_INITIAL, didCrash = true)
        verify(mockPirScanWideEvent).onRunFailed(
            executionType = MANUAL_INITIAL,
            reason = PirScanWideEvent.FailureReason.RENDERER_GONE,
            didCrash = true,
        )
    }

    @Test
    fun whenScanRecoversFromRendererDeathThenRecordsTheDeathAndCompletesRun() = runTest {
        // Given
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(listOf(testBrokerName))
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(testUserProfileQueries)
        whenever(mockPirRepository.getBrokersForOptOut(true)).thenReturn(emptyList())
        whenever(
            mockPirSchedulingRepository.getValidScanJobRecord(testBrokerName, testProfileQuery.id),
        ).thenReturn(testScanJobRecord)
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(testCurrentTime)).thenReturn(
            listOf(testScanJobRecord),
        )
        whenever(mockCurrentTimeProvider.currentTimeMillis()).thenReturn(testCurrentTime)
        whenever(mockPirRepository.latestBackgroundScanRunInMs()).thenReturn(testCurrentTime)
        whenever(
            mockPirScan.executeScanForJobs(any(), eq(mockContext), eq(RunType.MANUAL), any(), anyOrNull(), anyOrNull(), anyOrNull()),
        ).doSuspendableAnswer {
            @Suppress("UNCHECKED_CAST")
            val onRendererGone = it.arguments[6] as suspend (Boolean) -> Unit
            onRendererGone(false)
            Result.success(Unit)
        }

        // When
        val result = testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)

        // Then
        assertTrue(result.isSuccess)
        verify(mockPixelSender).reportRendererGone(executionType = MANUAL_INITIAL, didCrash = false)
        verify(mockPirScanWideEvent).onRendererGoneRecovered(executionType = MANUAL_INITIAL, didCrash = false)
        verify(mockPirScanWideEvent).onScanCompleted(MANUAL_INITIAL)
        verify(mockPirScanWideEvent, never()).onRunFailed(any(), any(), anyOrNull())
    }

    @Test
    fun whenScanThrowsTimeoutCancellationExceptionThenWideEventOnRunFailedWithTimeoutReason() = runTest {
        // Given - TimeoutCancellationException extends CancellationException, so the runner has to
        // match it BEFORE the generic cancellation catch, otherwise timeouts get silently
        // misclassified as user cancellations. Its constructor is internal in kotlinx.coroutines,
        // so we capture a real instance by triggering an actual timeout.
        val timeoutException = runCatching {
            kotlinx.coroutines.runBlocking {
                kotlinx.coroutines.withTimeout(1L) { kotlinx.coroutines.delay(1000L) }
            }
        }.exceptionOrNull() as TimeoutCancellationException

        whenever(mockPirRepository.getBrokersForOptOut(true)).thenReturn(emptyList())
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(listOf(testBrokerName))
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(listOf(testProfileQuery))
        whenever(mockPirSchedulingRepository.getValidScanJobRecord(testBrokerName, testProfileQuery.id))
            .thenReturn(testScanJobRecord)
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(testCurrentTime))
            .thenReturn(listOf(testScanJobRecord))
        whenever(mockCurrentTimeProvider.currentTimeMillis()).thenReturn(testCurrentTime)
        whenever(mockPirRepository.latestBackgroundScanRunInMs()).thenReturn(testCurrentTime)
        whenever(
            mockPirScan.executeScanForJobs(
                eq(listOf(testScanJobRecord)),
                eq(mockContext),
                eq(RunType.MANUAL),
                any(),
                anyOrNull(),
                anyOrNull(),
                anyOrNull(),
            ),
        ).thenThrow(timeoutException)

        // When
        try {
            testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)
            fail("Expected TimeoutCancellationException to propagate")
        } catch (_: TimeoutCancellationException) {
            // expected
        }

        // Then
        verify(mockPirScanWideEvent).onRunFailed(any(), eq(FailureReason.TIMEOUT_CANCELLATION_EXCEPTION), anyOrNull())
        verify(mockPirScanWideEvent, never()).onRunCancelled(any(), any())
    }

    @Test
    fun whenOptOutThrowsIllegalStateExceptionThenWideEventOnRunFailedWithIllegalStateException() = runTest {
        // Given - scan completes, then opt-out execution throws.
        whenever(mockPirRepository.getBrokersForOptOut(true)).thenReturn(listOf(testBrokerName))
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(listOf(testBrokerName))
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(listOf(testProfileQuery))
        whenever(mockPirSchedulingRepository.getValidScanJobRecord(testBrokerName, testProfileQuery.id))
            .thenReturn(testScanJobRecord)
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(testCurrentTime))
            .thenReturn(emptyList())
        whenever(mockPirRepository.getAllExtractedProfiles()).thenReturn(emptyList())
        whenever(mockEligibleOptOutJobProvider.getAllEligibleOptOutJobs(testCurrentTime))
            .thenReturn(listOf(testOptOutJobRecord))
        whenever(mockCurrentTimeProvider.currentTimeMillis()).thenReturn(testCurrentTime)
        whenever(mockPirRepository.latestBackgroundScanRunInMs()).thenReturn(testCurrentTime)
        whenever(
            mockPirOptOut.executeOptOutForJobs(
                eq(listOf(testOptOutJobRecord)),
                eq(mockContext),
                any(),
            ),
        ).thenThrow(IllegalStateException("opt-out boom"))

        // When
        try {
            testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)
            fail("Expected IllegalStateException to propagate")
        } catch (e: IllegalStateException) {
            assertEquals("opt-out boom", e.message)
        }

        // Then
        verify(mockPirScanWideEvent).onScanCompleted(any())
        verify(mockPirScanWideEvent).onOptOutStarted(any())
        verify(mockPirScanWideEvent).onRunFailed(any(), eq(FailureReason.ILLEGAL_STATE_EXCEPTION), anyOrNull())
        verify(mockPirScanWideEvent, never()).onOptOutCompleted(any(), any())
        verify(mockPirScanWideEvent, never()).onRunCancelled(any(), any())
    }

    @Test
    fun whenScanOnlyThenGatedBrokersAreExcludedFromTheRun() = runTest {
        val ungated = brokerObject("Ungated")
        val gated = brokerObject("Gated")
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(listOf(testProfileQuery))
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(listOf("Ungated", "Gated"))
        whenever(mockPirRepository.getAllActiveBrokerObjects()).thenReturn(listOf(ungated, gated))
        whenever(mockPirFreeScanBrokerFilter.excludingGatedBrokers(listOf(ungated, gated))).thenReturn(listOf(ungated))
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(any())).thenReturn(
            listOf(
                ScanJobRecord(brokerName = "Ungated", userProfileId = 1L),
                ScanJobRecord(brokerName = "Gated", userProfileId = 1L),
            ),
        )
        whenever(mockPirRepository.latestBackgroundScanRunInMs()).thenReturn(testCurrentTime)
        whenever(mockPirRepository.getBrokersForOptOut(true)).thenReturn(emptyList())

        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_ONLY)

        argumentCaptor<List<ScanJobRecord>>().apply {
            verify(mockPirScan).executeScanForJobs(capture(), any(), any(), any(), any(), any(), anyOrNull())
            assertEquals(listOf("Ungated"), firstValue.map { it.brokerName })
        }
    }

    @Test
    fun whenScanAndOptOutThenGatedBrokersAreNotExcluded() = runTest {
        val ungated = brokerObject("Ungated")
        val gated = brokerObject("Gated")
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(listOf(testProfileQuery))
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(listOf("Ungated", "Gated"))
        whenever(mockPirRepository.getAllActiveBrokerObjects()).thenReturn(listOf(ungated, gated))
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(any())).thenReturn(
            listOf(
                ScanJobRecord(brokerName = "Ungated", userProfileId = 1L),
                ScanJobRecord(brokerName = "Gated", userProfileId = 1L),
            ),
        )
        whenever(mockPirRepository.latestBackgroundScanRunInMs()).thenReturn(testCurrentTime)
        whenever(mockPirRepository.getBrokersForOptOut(true)).thenReturn(emptyList())

        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)

        verifyNoInteractions(mockPirFreeScanBrokerFilter)
        argumentCaptor<List<ScanJobRecord>>().apply {
            verify(mockPirScan).executeScanForJobs(capture(), any(), any(), any(), any(), any(), anyOrNull())
            assertEquals(setOf("Ungated", "Gated"), firstValue.map { it.brokerName }.toSet())
        }
    }

    @Test
    fun whenEveryActiveBrokerIsGatedThenRunIsNotReportedAsFailed() = runTest {
        val gated = brokerObject("Gated")
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(listOf(testProfileQuery))
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(listOf("Gated"))
        whenever(mockPirRepository.getAllActiveBrokerObjects()).thenReturn(listOf(gated))
        whenever(mockPirFreeScanBrokerFilter.excludingGatedBrokers(listOf(gated))).thenReturn(emptyList())

        val result = testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_ONLY)

        assertTrue(result.isSuccess)
        verify(mockPirScanWideEvent, never()).onRunFailed(eq(MANUAL_INITIAL), eq(FailureReason.NO_ACTIVE_BROKERS), anyOrNull())
        val inOrder = inOrder(mockPirScanWideEvent)
        inOrder.verify(mockPirScanWideEvent).onScanCompleted(MANUAL_INITIAL)
        inOrder.verify(mockPirScanWideEvent).onOptOutSkipped(MANUAL_INITIAL)
    }

    @Test
    fun whenScanOnlyAndNoActiveBrokersAtAllThenWideEventOnRunFailed() = runTest {
        whenever(mockEnsureBrokerDataToggle.isEnabled()).thenReturn(false)
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(listOf(testProfileQuery))
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(emptyList())
        whenever(mockPirRepository.getAllActiveBrokerObjects()).thenReturn(emptyList())
        whenever(mockPirFreeScanBrokerFilter.excludingGatedBrokers(emptyList())).thenReturn(emptyList())

        val result = testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_ONLY)

        assertTrue(result.isSuccess)
        verify(mockPirScanWideEvent).onRunFailed(eq(MANUAL_INITIAL), eq(FailureReason.NO_ACTIVE_BROKERS), anyOrNull())
        verify(mockPirScanWideEvent, never()).onOptOutSkipped(any())
    }

    @Test
    fun whenScanOnlyRunFinishesAndWindowIsClosedThenScanWorkerIsCancelled() = runTest {
        givenAScanOnlyRunWithOneUngatedBroker()
        whenever(mockPirFreeScanWorkWindow.isOpen()).thenReturn(false)

        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_ONLY)

        verify(mockPirScanScheduler).cancelScheduledScanWorker()
    }

    @Test
    fun whenScanOnlyRunFinishesAndWindowIsOpenThenScanWorkerIsKept() = runTest {
        givenAScanOnlyRunWithOneUngatedBroker()
        whenever(mockPirFreeScanWorkWindow.isOpen()).thenReturn(true)

        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_ONLY)

        verify(mockPirScanScheduler, never()).cancelScheduledScanWorker()
    }

    @Test
    fun whenScanAndOptOutRunFinishesThenWindowIsNotConsulted() = runTest {
        givenAScanOnlyRunWithOneUngatedBroker()

        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)

        verifyNoInteractions(mockPirFreeScanWorkWindow)
        verify(mockPirScanScheduler, never()).cancelScheduledScanWorker()
    }

    @Test
    fun whenScanOnlyScheduledRunFinishesAndWindowIsClosedThenScanWorkerIsNotCancelled() = runTest {
        givenAScanOnlyRunWithOneUngatedBroker()
        whenever(mockPirFreeScanWorkWindow.isOpen()).thenReturn(false)

        testee.runEligibleJobs(mockContext, SCHEDULED, PirRunMode.SCAN_ONLY)

        verify(mockPirScanScheduler, never()).cancelScheduledScanWorker()
    }

    @Test
    fun whenScanOnlyRunCompletesThenOptOutJobsAreNeitherCreatedNorExecuted() = runTest {
        givenAScanOnlyRunWithOneUngatedBroker()
        givenTheUngatedBrokerHasAnOptOutableMatch()

        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_ONLY)

        verify(mockPirSchedulingRepository, never()).saveOptOutJobRecords(any())
        verifyNoInteractions(mockPirOptOut)
    }

    @Test
    fun whenScanOnlyRunCompletesThenWideEventOptOutPhaseIsSkipped() = runTest {
        givenAScanOnlyRunWithOneUngatedBroker()
        givenTheUngatedBrokerHasAnOptOutableMatch()

        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_ONLY)

        val inOrder = inOrder(mockPirScanWideEvent)
        inOrder.verify(mockPirScanWideEvent).onScanCompleted(MANUAL_INITIAL)
        inOrder.verify(mockPirScanWideEvent).onOptOutSkipped(MANUAL_INITIAL)
        verify(mockPirScanWideEvent, never()).onOptOutStarted(any())
        verify(mockPirScanWideEvent, never()).onOptOutCompleted(any(), any())
    }

    @Test
    fun whenScanOnlyRunCompletesThenCompletedPixelReportsNoOptOutJobs() = runTest {
        givenAScanOnlyRunWithOneUngatedBroker()
        givenTheUngatedBrokerHasAnOptOutableMatch()

        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_ONLY)

        verify(mockPixelSender).reportManualScanCompleted(any(), any(), eq(1), eq(0), any(), any(), any(), eq(MANUAL_INITIAL), any(), any())
    }

    @Test
    fun whenScanOnlyRunCompletesThenInitialScanDurationIsStillReported() = runTest {
        givenAScanOnlyRunWithOneUngatedBroker()
        givenTheUngatedBrokerHasAnOptOutableMatch()

        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_ONLY)

        verify(mockPixelSender).reportInitialScanDuration(any(), any(), any(), any(), any(), eq(MANUAL_INITIAL), any(), any())
    }

    @Test
    fun whenScanOnlyThenJobsThatAlreadyFoundMatchesAreSkipped() = runTest {
        givenAScanRunWithUngatedBrokers("Scanned", "Fresh")
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(any())).thenReturn(
            listOf(
                ScanJobRecord(
                    brokerName = "Scanned",
                    userProfileId = testProfileQuery.id,
                    status = ScanJobStatus.MATCHES_FOUND,
                    lastScanDateInMillis = 500L,
                ),
                ScanJobRecord(brokerName = "Fresh", userProfileId = testProfileQuery.id),
            ),
        )

        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_ONLY)

        argumentCaptor<List<ScanJobRecord>>().apply {
            verify(mockPirScan).executeScanForJobs(capture(), any(), any(), any(), any(), any(), anyOrNull())
            assertEquals(listOf("Fresh"), firstValue.map { it.brokerName })
        }
    }

    @Test
    fun whenScanOnlyThenJobsThatCompletedWithNoMatchAreSkipped() = runTest {
        givenAScanRunWithUngatedBrokers("Scanned", "Fresh")
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(any())).thenReturn(
            listOf(
                ScanJobRecord(
                    brokerName = "Scanned",
                    userProfileId = testProfileQuery.id,
                    status = ScanJobStatus.NO_MATCH_FOUND,
                    lastScanDateInMillis = 500L,
                ),
                ScanJobRecord(brokerName = "Fresh", userProfileId = testProfileQuery.id),
            ),
        )

        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_ONLY)

        argumentCaptor<List<ScanJobRecord>>().apply {
            verify(mockPirScan).executeScanForJobs(capture(), any(), any(), any(), any(), any(), anyOrNull())
            assertEquals(listOf("Fresh"), firstValue.map { it.brokerName })
        }
    }

    @Test
    fun whenScanOnlyThenJobsThatEndedInErrorAreStillRetried() = runTest {
        givenAScanRunWithUngatedBrokers("Errored")
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(any())).thenReturn(
            listOf(
                ScanJobRecord(
                    brokerName = "Errored",
                    userProfileId = testProfileQuery.id,
                    status = ScanJobStatus.ERROR,
                    lastScanDateInMillis = 500L,
                ),
            ),
        )

        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_ONLY)

        argumentCaptor<List<ScanJobRecord>>().apply {
            verify(mockPirScan).executeScanForJobs(capture(), any(), any(), any(), any(), any(), anyOrNull())
            assertEquals(listOf("Errored"), firstValue.map { it.brokerName })
        }
    }

    @Test
    fun whenScanAndOptOutThenJobsWithATerminalResultStillRun() = runTest {
        givenAScanRunWithUngatedBrokers("Matched", "NoMatch")
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(any())).thenReturn(
            listOf(
                ScanJobRecord(
                    brokerName = "Matched",
                    userProfileId = testProfileQuery.id,
                    status = ScanJobStatus.MATCHES_FOUND,
                    lastScanDateInMillis = 500L,
                ),
                ScanJobRecord(
                    brokerName = "NoMatch",
                    userProfileId = testProfileQuery.id,
                    status = ScanJobStatus.NO_MATCH_FOUND,
                    lastScanDateInMillis = 500L,
                ),
            ),
        )

        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)

        argumentCaptor<List<ScanJobRecord>>().apply {
            verify(mockPirScan).executeScanForJobs(capture(), any(), any(), any(), any(), any(), anyOrNull())
            assertEquals(setOf("Matched", "NoMatch"), firstValue.map { it.brokerName }.toSet())
        }
    }

    @Test
    fun whenScanOnlySkipsMaintenanceJobsThenReportsItOncePerRun() = runTest {
        givenAScanRunWithUngatedBrokers("Matched", "NoMatch", "Fresh")
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(any())).thenReturn(
            listOf(
                ScanJobRecord(
                    brokerName = "Matched",
                    userProfileId = testProfileQuery.id,
                    status = ScanJobStatus.MATCHES_FOUND,
                    lastScanDateInMillis = 500L,
                ),
                ScanJobRecord(
                    brokerName = "NoMatch",
                    userProfileId = testProfileQuery.id,
                    status = ScanJobStatus.NO_MATCH_FOUND,
                    lastScanDateInMillis = 500L,
                ),
                ScanJobRecord(brokerName = "Fresh", userProfileId = testProfileQuery.id),
            ),
        )

        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_ONLY)

        verify(mockPixelSender, times(1)).reportFreemiumMaintenanceScanSkipped()
        argumentCaptor<List<ScanJobRecord>>().apply {
            verify(mockPirScan).executeScanForJobs(capture(), any(), any(), any(), any(), any(), anyOrNull())
            assertEquals(listOf("Fresh"), firstValue.map { it.brokerName })
        }
    }

    @Test
    fun whenScanOnlyAndEveryEligibleJobIsMaintenanceThenReportsSkipAndRunsNoScan() = runTest {
        givenAScanRunWithUngatedBrokers("Scanned")
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(any())).thenReturn(
            listOf(
                ScanJobRecord(
                    brokerName = "Scanned",
                    userProfileId = testProfileQuery.id,
                    status = ScanJobStatus.MATCHES_FOUND,
                    lastScanDateInMillis = 500L,
                ),
            ),
        )

        val result = testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_ONLY)

        assertTrue(result.isSuccess)
        verify(mockPixelSender).reportFreemiumMaintenanceScanSkipped()
        verify(mockPirScan, never()).executeScanForJobs(any(), any(), any(), any(), any(), any(), anyOrNull())
    }

    @Test
    fun whenScanOnlyHasNoMaintenanceJobsThenDoesNotReportSkip() = runTest {
        givenAScanRunWithUngatedBrokers("Fresh")
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(any())).thenReturn(
            listOf(ScanJobRecord(brokerName = "Fresh", userProfileId = testProfileQuery.id)),
        )

        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_ONLY)

        verify(mockPixelSender, never()).reportFreemiumMaintenanceScanSkipped()
    }

    @Test
    fun whenScanAndOptOutHasMaintenanceJobsThenDoesNotReportSkip() = runTest {
        givenAScanRunWithUngatedBrokers("Matched")
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(any())).thenReturn(
            listOf(
                ScanJobRecord(
                    brokerName = "Matched",
                    userProfileId = testProfileQuery.id,
                    status = ScanJobStatus.MATCHES_FOUND,
                    lastScanDateInMillis = 500L,
                ),
            ),
        )

        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)

        verify(mockPixelSender, never()).reportFreemiumMaintenanceScanSkipped()
    }

    @Test
    fun whenScanOnlyRunStartsThenWideEventIsFreeScan() = runTest {
        givenAScanRunWithUngatedBrokers("Fresh")
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(any())).thenReturn(
            listOf(ScanJobRecord(brokerName = "Fresh", userProfileId = testProfileQuery.id)),
        )

        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_ONLY)

        verify(mockPirScanWideEvent).onRunStarted(
            executionType = any(),
            profileQueriesCount = any(),
            brokerCount = any(),
            totalScanJobs = any(),
            webViewCount = any(),
            isPowerSavingEnabled = any(),
            isVpnConnected = any(),
            batteryOptimizationsEnabled = any(),
            notificationsPermissionGranted = any(),
            isTrackerBlockingEnabled = any(),
            isFreeScan = eq(true),
        )
    }

    @Test
    fun whenScanOnlyInitialScanCompletesThenDurationPixelReportsFreeScan() = runTest {
        givenAScanRunWithUngatedBrokers("Fresh")
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(any())).thenReturn(
            listOf(ScanJobRecord(brokerName = "Fresh", userProfileId = testProfileQuery.id)),
        )

        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_ONLY)

        verify(mockPixelSender).reportInitialScanDuration(any(), any(), any(), any(), any(), eq(MANUAL_INITIAL), any(), eq(true))
    }

    @Test
    fun whenScanOnlyRunStartsThenInitialScanCompletionWideEventIsFreeScan() = runTest {
        givenAScanRunWithUngatedBrokers("Fresh")
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(any())).thenReturn(
            listOf(ScanJobRecord(brokerName = "Fresh", userProfileId = testProfileQuery.id)),
        )

        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_ONLY)

        verify(mockPirInitialScanCompletionWideEvent).onRunStarted(
            executionType = any(),
            profileQueriesCount = any(),
            brokerCount = any(),
            totalScanJobs = any(),
            webViewCount = any(),
            isPowerSavingEnabled = any(),
            isVpnConnected = any(),
            batteryOptimizationsEnabled = any(),
            notificationsPermissionGranted = any(),
            isTrackerBlockingEnabled = any(),
            isFreeScan = eq(true),
        )
    }

    @Test
    fun whenScanOnlyManualRunThenRunPixelsReportFreeScan() = runTest {
        givenAScanRunWithUngatedBrokers("Fresh")
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(any())).thenReturn(
            listOf(ScanJobRecord(brokerName = "Fresh", userProfileId = testProfileQuery.id)),
        )

        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_ONLY)

        verify(mockPixelSender).reportManualScanStarted(any(), any(), any(), eq(MANUAL_INITIAL), any(), eq(true))
        verify(mockPixelSender).reportManualScanCompleted(any(), any(), any(), any(), any(), any(), any(), eq(MANUAL_INITIAL), any(), eq(true))
    }

    @Test
    fun whenScanOnlyScheduledRunThenRunPixelsReportFreeScan() = runTest {
        givenAScanRunWithUngatedBrokers("Fresh")
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(any())).thenReturn(
            listOf(ScanJobRecord(brokerName = "Fresh", userProfileId = testProfileQuery.id)),
        )

        testee.runEligibleJobs(mockContext, SCHEDULED, PirRunMode.SCAN_ONLY)

        verify(mockPixelSender).reportScheduledScanStarted(any(), any(), eq(true))
        verify(mockPixelSender).reportScheduledScanCompleted(any(), any(), any(), any(), any(), eq(true))
    }

    @Test
    fun whenSubscribedRunWithoutProfilesThenRunPixelsReportNotFreeScan() = runTest {
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(testActiveBrokers)
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(emptyList())

        testee.runEligibleJobs(mockContext, SCHEDULED, PirRunMode.SCAN_AND_OPT_OUT)

        verify(mockPixelSender).reportScheduledScanStarted(any(), any(), eq(false))
        verify(mockPixelSender).reportScheduledScanCompleted(any(), any(), any(), any(), any(), eq(false))
    }

    @Test
    fun whenScanOnlyThenScanJobsRunAsFreeScan() = runTest {
        givenAScanRunWithUngatedBrokers("Fresh")
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(any())).thenReturn(
            listOf(ScanJobRecord(brokerName = "Fresh", userProfileId = testProfileQuery.id)),
        )

        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_ONLY)

        verify(mockPirScan).executeScanForJobs(any(), any(), any(), eq(true), any(), any(), anyOrNull())
    }

    @Test
    fun whenScheduledScanOnlyThenScanJobsRunAsFreeScan() = runTest {
        givenAScanRunWithUngatedBrokers("Fresh")
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(any())).thenReturn(
            listOf(ScanJobRecord(brokerName = "Fresh", userProfileId = testProfileQuery.id)),
        )

        testee.runEligibleJobs(mockContext, SCHEDULED, PirRunMode.SCAN_ONLY)

        verify(mockPirScan).executeScanForJobs(any(), any(), eq(RunType.SCHEDULED), eq(true), any(), any(), anyOrNull())
    }

    @Test
    fun whenScanAndOptOutThenScanJobsRunAsPaidScan() = runTest {
        givenAScanRunWithUngatedBrokers("Fresh")
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(any())).thenReturn(
            listOf(ScanJobRecord(brokerName = "Fresh", userProfileId = testProfileQuery.id)),
        )

        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)

        verify(mockPirScan).executeScanForJobs(any(), any(), any(), eq(false), any(), any(), anyOrNull())
    }

    @Test
    fun whenScanOnlyAndEveryEligibleJobIsMaintenanceThenRunCompletesWithoutScanning() = runTest {
        givenAScanRunWithUngatedBrokers("Scanned")
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(any())).thenReturn(
            listOf(
                ScanJobRecord(
                    brokerName = "Scanned",
                    userProfileId = testProfileQuery.id,
                    status = ScanJobStatus.MATCHES_FOUND,
                    lastScanDateInMillis = 500L,
                ),
            ),
        )

        val result = testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_ONLY)

        assertTrue(result.isSuccess)
        verify(mockPirScan, never()).executeScanForJobs(any(), any(), any(), any(), any(), any(), anyOrNull())
        verify(mockPirScanWideEvent).onRunStarted(
            executionType = eq(MANUAL_INITIAL),
            profileQueriesCount = any(),
            brokerCount = any(),
            totalScanJobs = eq(0),
            webViewCount = any(),
            isPowerSavingEnabled = any(),
            isVpnConnected = any(),
            batteryOptimizationsEnabled = any(),
            notificationsPermissionGranted = any(),
            isTrackerBlockingEnabled = any(),
            isFreeScan = any(),
        )
        verify(mockPirScanWideEvent).onOptOutSkipped(MANUAL_INITIAL)
    }

    @Test
    fun whenScanOnlyInitialRunStartsThenReportsFirstScanAsFree() = runTest {
        givenAScanOnlyRunWithOneUngatedBroker()

        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_ONLY)

        verify(mockPixelSender).reportFirstScanStarted(isAuthenticated = false)
    }

    @Test
    fun whenScanOnlyRunCompletesWithoutMatchesThenFirstScanResultIsNoMatches() = runTest {
        givenAScanOnlyRunWithOneUngatedBroker()

        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_ONLY)

        verify(mockPirFreemiumDataStore).recordFirstScanResult(NO_MATCHES)
    }

    @Test
    fun whenScanOnlyRunCompletesWithMatchesThenFirstScanResultIsMatchesFound() = runTest {
        givenAScanOnlyRunWithOneUngatedBroker()
        whenever(mockPirRepository.getAllExtractedProfiles())
            .thenReturn(listOf(testExtractedProfile.copy(brokerName = "Ungated")))

        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_ONLY)

        verify(mockPirFreemiumDataStore).recordFirstScanResult(MATCHES_FOUND)
    }

    @Test
    fun whenScheduledScanOnlyRunCompletesThenFirstScanResultIsRecorded() = runTest {
        givenAScanOnlyRunWithOneUngatedBroker()

        testee.runEligibleJobs(mockContext, SCHEDULED, PirRunMode.SCAN_ONLY)

        verify(mockPirFreemiumDataStore).recordFirstScanResult(NO_MATCHES)
    }

    @Test
    fun whenEveryActiveBrokerIsGatedThenFirstScanResultIsNoMatches() = runTest {
        val gated = brokerObject("Gated")
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(listOf(testProfileQuery))
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(listOf("Gated"))
        whenever(mockPirRepository.getAllActiveBrokerObjects()).thenReturn(listOf(gated))
        whenever(mockPirFreeScanBrokerFilter.excludingGatedBrokers(listOf(gated))).thenReturn(emptyList())

        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_ONLY)

        verify(mockPirFreemiumDataStore).recordFirstScanResult(NO_MATCHES)
    }

    @Test
    fun whenScanOnlyRunHasNothingLeftToScanAndMatchesExistThenFirstScanResultIsMatchesFound() = runTest {
        givenAScanRunWithUngatedBrokers("Scanned")
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(any())).thenReturn(
            listOf(
                ScanJobRecord(
                    brokerName = "Scanned",
                    userProfileId = testProfileQuery.id,
                    status = ScanJobStatus.MATCHES_FOUND,
                    lastScanDateInMillis = 500L,
                ),
            ),
        )
        whenever(mockPirRepository.getAllExtractedProfiles())
            .thenReturn(listOf(testExtractedProfile.copy(brokerName = "Scanned")))

        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_ONLY)

        verify(mockPirScan, never()).executeScanForJobs(any(), any(), any(), any(), any(), any(), anyOrNull())
        verify(mockPirFreemiumDataStore).recordFirstScanResult(MATCHES_FOUND)
    }

    @Test
    fun whenScanAndOptOutRunCompletesThenFirstScanResultIsNotRecorded() = runTest {
        givenAScanOnlyRunWithOneUngatedBroker()

        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)

        verify(mockPirFreemiumDataStore, never()).recordFirstScanResult(any())
    }

    @Test
    fun whenMatchesFoundIsAlreadyRecordedThenExtractedProfilesAreNotRead() = runTest {
        givenAScanOnlyRunWithOneUngatedBroker()
        whenever(mockPirFreemiumDataStore.firstScanResult).thenReturn(MATCHES_FOUND)

        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_ONLY)

        verify(mockPirRepository, never()).getAllExtractedProfiles()
        verify(mockPirFreemiumDataStore, never()).recordFirstScanResult(any())
    }

    @Test
    fun whenNoMatchesIsRecordedAndALaterScanFindsMatchesThenFirstScanResultIsMatchesFound() = runTest {
        givenAScanOnlyRunWithOneUngatedBroker()
        whenever(mockPirFreemiumDataStore.firstScanResult).thenReturn(NO_MATCHES)
        whenever(mockPirRepository.getAllExtractedProfiles())
            .thenReturn(listOf(testExtractedProfile.copy(brokerName = "Ungated")))

        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_ONLY)

        verify(mockPirFreemiumDataStore).recordFirstScanResult(MATCHES_FOUND)
    }

    @Test
    fun whenNoMatchesIsRecordedAndThereAreStillNoMatchesThenNothingIsRecordedAgain() = runTest {
        givenAScanOnlyRunWithOneUngatedBroker()
        whenever(mockPirFreemiumDataStore.firstScanResult).thenReturn(NO_MATCHES)

        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_ONLY)

        verify(mockPirFreemiumDataStore, never()).recordFirstScanResult(any())
    }

    @Test
    fun whenSubscribedRunFindsMatchesAfterNoMatchesWasRecordedThenFreemiumStateIsUntouched() = runTest {
        givenAScanOnlyRunWithOneUngatedBroker()
        whenever(mockPirFreemiumDataStore.firstScanResult).thenReturn(NO_MATCHES)
        whenever(mockPirRepository.getAllExtractedProfiles())
            .thenReturn(listOf(testExtractedProfile.copy(brokerName = "Ungated")))

        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)

        verifyNoInteractions(mockPirFreemiumDataStore)
    }

    @Test
    fun whenScanOnlyRunHasNoProfileQueriesThenFirstScanResultIsNotRecorded() = runTest {
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(testActiveBrokers)
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(emptyList())

        val result = testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_ONLY)

        assertTrue(result.isSuccess)
        verify(mockPirFreemiumDataStore, never()).recordFirstScanResult(any())
    }

    @Test
    fun whenScanOnlyRunHasNoActiveBrokersThenFirstScanResultIsNotRecorded() = runTest {
        whenever(mockEnsureBrokerDataToggle.isEnabled()).thenReturn(false)
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(listOf(testProfileQuery))
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(emptyList())
        whenever(mockPirRepository.getAllActiveBrokerObjects()).thenReturn(emptyList())
        whenever(mockPirFreeScanBrokerFilter.excludingGatedBrokers(emptyList())).thenReturn(emptyList())

        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_ONLY)

        verify(mockPirFreemiumDataStore, never()).recordFirstScanResult(any())
    }

    @Test
    fun whenScanOnlyRunThrowsThenFirstScanResultIsNotRecorded() = runTest {
        givenAScanOnlyRunWithOneUngatedBroker()
        whenever(mockPirScan.executeScanForJobs(any(), any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull()))
            .thenAnswer { throw IllegalStateException("boom") }

        try {
            testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_ONLY)
            fail("Expected IllegalStateException to propagate")
        } catch (_: IllegalStateException) {
            // expected
        }

        verify(mockPirFreemiumDataStore, never()).recordFirstScanResult(any())
    }

    @Test
    fun whenScanOnlyRunIsCancelledThenFirstScanResultIsNotRecorded() = runTest {
        givenAScanOnlyRunWithOneUngatedBroker()
        whenever(mockPirScan.executeScanForJobs(any(), any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull()))
            .thenAnswer { throw CancellationException("cancelled") }

        try {
            testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_ONLY)
            fail("Expected CancellationException to propagate")
        } catch (_: CancellationException) {
            // expected
        }

        verify(mockPirFreemiumDataStore, never()).recordFirstScanResult(any())
    }

    @Test
    fun whenScanOnlyRunLosesItsRendererThenFirstScanResultIsNotRecorded() = runTest {
        givenAScanOnlyRunWithOneUngatedBroker()
        whenever(mockPirScan.executeScanForJobs(any(), any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull()))
            .thenAnswer { throw PirRendererGoneException(didCrash = true) }

        val result = testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_ONLY)

        assertTrue(result.isFailure)
        verify(mockPirFreemiumDataStore, never()).recordFirstScanResult(any())
    }

    @Test
    fun whenRecordingFirstScanResultFailsThenScanOnlyRunStillCompletes() = runTest {
        givenAScanOnlyRunWithOneUngatedBroker()
        whenever(mockPirRepository.getAllExtractedProfiles()).thenAnswer { throw IllegalStateException("db") }

        val result = testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_ONLY)

        assertTrue(result.isSuccess)
        verify(mockPirScanWideEvent, never()).onRunFailed(any(), any(), anyOrNull())
        verify(mockPirScanWideEvent).onOptOutSkipped(MANUAL_INITIAL)
    }

    @Test
    fun whenRecordingFirstScanResultFailsForAnAllGatedRunThenRunStillCompletes() = runTest {
        val gated = brokerObject("Gated")
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(listOf(testProfileQuery))
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(listOf("Gated"))
        whenever(mockPirRepository.getAllActiveBrokerObjects()).thenReturn(listOf(gated))
        whenever(mockPirFreeScanBrokerFilter.excludingGatedBrokers(listOf(gated))).thenReturn(emptyList())
        whenever(mockPirRepository.getAllExtractedProfiles()).thenAnswer { throw IllegalStateException("db") }

        val result = testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_ONLY)

        assertTrue(result.isSuccess)
        verify(mockPixelSender).reportManualScanCompleted(any(), any(), any(), any(), any(), any(), any(), eq(MANUAL_INITIAL), any(), any())
    }

    @Test
    fun whenRecordingFirstScanResultIsCancelledThenCancellationPropagates() = runTest {
        givenAScanOnlyRunWithOneUngatedBroker()
        whenever(mockPirRepository.getAllExtractedProfiles()).thenAnswer { throw CancellationException("cancelled") }

        try {
            testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_ONLY)
            fail("Expected CancellationException to propagate")
        } catch (_: CancellationException) {
            // expected
        }

        verify(mockPirScanWideEvent).onRunCancelled(any(), any())
    }

    @Test
    fun whenScanOnlyRunCompletesThenNotifierIsToldWithScanOnly() = runTest {
        givenAScanOnlyRunWithOneUngatedBroker()

        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_ONLY)

        verify(mockPirScanCompleteNotifier).onRunCompleted(PirRunMode.SCAN_ONLY)
    }

    @Test
    fun whenScanOnlyRunCompletesThenNotifierIsToldAfterFirstScanResultIsRecorded() = runTest {
        givenAScanOnlyRunWithOneUngatedBroker()

        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_ONLY)

        inOrder(mockPirFreemiumDataStore, mockPirScanCompleteNotifier) {
            verify(mockPirFreemiumDataStore).recordFirstScanResult(NO_MATCHES)
            verify(mockPirScanCompleteNotifier).onRunCompleted(PirRunMode.SCAN_ONLY)
        }
    }

    @Test
    fun whenScheduledScanOnlyRunCompletesThenNotifierIsTold() = runTest {
        givenAScanOnlyRunWithOneUngatedBroker()

        testee.runEligibleJobs(mockContext, SCHEDULED, PirRunMode.SCAN_ONLY)

        verify(mockPirScanCompleteNotifier).onRunCompleted(PirRunMode.SCAN_ONLY)
    }

    @Test
    fun whenEveryActiveBrokerIsGatedThenNotifierIsTold() = runTest {
        val gated = brokerObject("Gated")
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(listOf(testProfileQuery))
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(listOf("Gated"))
        whenever(mockPirRepository.getAllActiveBrokerObjects()).thenReturn(listOf(gated))
        whenever(mockPirFreeScanBrokerFilter.excludingGatedBrokers(listOf(gated))).thenReturn(emptyList())

        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_ONLY)

        verify(mockPirScanCompleteNotifier).onRunCompleted(PirRunMode.SCAN_ONLY)
    }

    @Test
    fun whenScanAndOptOutRunCompletesItsOptOutPhaseThenNotifierIsToldWithScanAndOptOut() = runTest {
        givenAScanOnlyRunWithOneUngatedBroker()

        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)

        verify(mockPirScanWideEvent).onOptOutCompleted(eq(MANUAL_INITIAL), any())
        verify(mockPirScanCompleteNotifier).onRunCompleted(PirRunMode.SCAN_AND_OPT_OUT)
    }

    @Test
    fun whenScanAndOptOutRunHasNoBrokersToOptOutOfThenNotifierIsToldWithScanAndOptOut() = runTest {
        givenAScanOnlyRunWithOneUngatedBroker()
        whenever(mockPirRepository.getBrokersForOptOut(true)).thenReturn(emptyList())

        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)

        verify(mockPirScanWideEvent).onOptOutSkipped(MANUAL_INITIAL)
        verify(mockPirScanCompleteNotifier).onRunCompleted(PirRunMode.SCAN_AND_OPT_OUT)
    }

    @Test
    fun whenScanAndOptOutRunExecutesOptOutsThenNotifierIsToldAfterThem() = runTest {
        givenAScanOnlyRunWithOneUngatedBroker()
        givenTheUngatedBrokerHasAnOptOutableMatch()
        whenever(mockPirOptOut.executeOptOutForJobs(any(), any(), any())).thenReturn(Result.success(Unit))

        testee.runEligibleJobs(mockContext, SCHEDULED, PirRunMode.SCAN_AND_OPT_OUT)

        inOrder(mockPirOptOut, mockPirScanCompleteNotifier) {
            verify(mockPirOptOut).executeOptOutForJobs(any(), any(), any())
            verify(mockPirScanCompleteNotifier).onRunCompleted(PirRunMode.SCAN_AND_OPT_OUT)
        }
    }

    @Test
    fun whenScanAndOptOutRunFailsDuringOptOutsThenNotifierIsNotTold() = runTest {
        givenAScanOnlyRunWithOneUngatedBroker()
        givenTheUngatedBrokerHasAnOptOutableMatch()
        whenever(mockPirOptOut.executeOptOutForJobs(any(), any(), any())).thenAnswer { throw IllegalStateException("boom") }

        try {
            testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)
            fail("Expected IllegalStateException to propagate")
        } catch (_: IllegalStateException) {
            // expected
        }

        verify(mockPirScanCompleteNotifier, never()).onRunCompleted(any())
    }

    @Test
    fun whenScanAndOptOutRunIsCancelledDuringOptOutsThenNotifierIsNotTold() = runTest {
        givenAScanOnlyRunWithOneUngatedBroker()
        givenTheUngatedBrokerHasAnOptOutableMatch()
        whenever(mockPirOptOut.executeOptOutForJobs(any(), any(), any())).thenAnswer { throw CancellationException("cancelled") }

        try {
            testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)
            fail("Expected CancellationException to propagate")
        } catch (_: CancellationException) {
            // expected
        }

        verify(mockPirScanCompleteNotifier, never()).onRunCompleted(any())
    }

    @Test
    fun whenScanOnlyRunHasNoProfileQueriesThenNotifierIsNotTold() = runTest {
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(testActiveBrokers)
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(emptyList())

        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_ONLY)

        verify(mockPirScanCompleteNotifier, never()).onRunCompleted(any())
    }

    @Test
    fun whenScanAndOptOutRunHasNoProfileQueriesThenNotifierIsNotTold() = runTest {
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(testActiveBrokers)
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(emptyList())

        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)

        verify(mockPirScanCompleteNotifier, never()).onRunCompleted(any())
    }

    @Test
    fun whenScanOnlyRunHasNoActiveBrokersThenNotifierIsNotTold() = runTest {
        whenever(mockEnsureBrokerDataToggle.isEnabled()).thenReturn(false)
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(listOf(testProfileQuery))
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(emptyList())
        whenever(mockPirRepository.getAllActiveBrokerObjects()).thenReturn(emptyList())
        whenever(mockPirFreeScanBrokerFilter.excludingGatedBrokers(emptyList())).thenReturn(emptyList())

        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_ONLY)

        verify(mockPirScanCompleteNotifier, never()).onRunCompleted(any())
    }

    @Test
    fun whenScanAndOptOutRunHasNoActiveBrokersThenNotifierIsNotTold() = runTest {
        whenever(mockEnsureBrokerDataToggle.isEnabled()).thenReturn(false)
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(listOf(testProfileQuery))
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(emptyList())

        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_AND_OPT_OUT)

        verify(mockPirScanCompleteNotifier, never()).onRunCompleted(any())
    }

    @Test
    fun whenScanOnlyRunThrowsThenNotifierIsNotTold() = runTest {
        givenAScanOnlyRunWithOneUngatedBroker()
        whenever(mockPirScan.executeScanForJobs(any(), any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull()))
            .thenAnswer { throw IllegalStateException("boom") }

        try {
            testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_ONLY)
            fail("Expected IllegalStateException to propagate")
        } catch (_: IllegalStateException) {
            // expected
        }

        verify(mockPirScanCompleteNotifier, never()).onRunCompleted(any())
    }

    @Test
    fun whenScanOnlyRunIsCancelledThenNotifierIsNotTold() = runTest {
        givenAScanOnlyRunWithOneUngatedBroker()
        whenever(mockPirScan.executeScanForJobs(any(), any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull()))
            .thenAnswer { throw CancellationException("cancelled") }

        try {
            testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_ONLY)
            fail("Expected CancellationException to propagate")
        } catch (_: CancellationException) {
            // expected
        }

        verify(mockPirScanCompleteNotifier, never()).onRunCompleted(any())
    }

    @Test
    fun whenScanOnlyRunLosesItsRendererThenNotifierIsNotTold() = runTest {
        givenAScanOnlyRunWithOneUngatedBroker()
        whenever(mockPirScan.executeScanForJobs(any(), any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull()))
            .thenAnswer { throw PirRendererGoneException(didCrash = true) }

        testee.runEligibleJobs(mockContext, MANUAL_INITIAL, PirRunMode.SCAN_ONLY)

        verify(mockPirScanCompleteNotifier, never()).onRunCompleted(any())
    }

    private suspend fun givenAScanRunWithUngatedBrokers(vararg brokerNames: String) {
        val brokers = brokerNames.map { brokerObject(it) }
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(listOf(testProfileQuery))
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(brokerNames.toList())
        whenever(mockPirRepository.getAllActiveBrokerObjects()).thenReturn(brokers)
        whenever(mockPirFreeScanBrokerFilter.excludingGatedBrokers(brokers)).thenReturn(brokers)
        whenever(mockPirRepository.getBrokersForOptOut(true)).thenReturn(emptyList())
        whenever(mockPirRepository.latestBackgroundScanRunInMs()).thenReturn(testCurrentTime)
        whenever(mockPirRepository.getAllExtractedProfiles()).thenReturn(emptyList())
        whenever(mockEligibleOptOutJobProvider.getAllEligibleOptOutJobs(any())).thenReturn(emptyList())
    }

    private suspend fun givenAScanOnlyRunWithOneUngatedBroker() {
        val ungated = brokerObject("Ungated")
        whenever(mockPirRepository.getAllUserProfileQueries()).thenReturn(listOf(testProfileQuery))
        whenever(mockPirRepository.getAllActiveBrokers()).thenReturn(listOf("Ungated"))
        whenever(mockPirRepository.getAllActiveBrokerObjects()).thenReturn(listOf(ungated))
        whenever(mockPirRepository.getBrokersForOptOut(true)).thenReturn(listOf("Ungated"))
        whenever(mockPirRepository.latestBackgroundScanRunInMs()).thenReturn(testCurrentTime)
        whenever(mockPirFreeScanBrokerFilter.excludingGatedBrokers(listOf(ungated))).thenReturn(listOf(ungated))
        whenever(mockEligibleScanJobProvider.getAllEligibleScanJobs(any()))
            .thenReturn(listOf(ScanJobRecord(brokerName = "Ungated", userProfileId = 1L)))
        whenever(mockPirRepository.getAllExtractedProfiles()).thenReturn(emptyList())
        whenever(mockEligibleOptOutJobProvider.getAllEligibleOptOutJobs(any())).thenReturn(emptyList())
    }

    private suspend fun givenTheUngatedBrokerHasAnOptOutableMatch() {
        whenever(mockPirRepository.getAllExtractedProfiles())
            .thenReturn(listOf(testExtractedProfile.copy(brokerName = "Ungated")))
        whenever(mockEligibleOptOutJobProvider.getAllEligibleOptOutJobs(any()))
            .thenReturn(listOf(testOptOutJobRecord.copy(brokerName = "Ungated")))
    }
}
