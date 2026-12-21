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
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Count
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.networkprotection.api.NetworkProtectionState
import com.duckduckgo.pir.impl.PirRemoteFeatures
import com.duckduckgo.pir.impl.brokers.BrokerJsonUpdateFailureReason
import com.duckduckgo.pir.impl.common.FakePirGatedActionDelayProvider
import com.duckduckgo.pir.impl.models.RemovedProfileWithIdentifierFound.ChangedField
import com.duckduckgo.pir.impl.models.scheduling.JobRecord.OptOutJobRecord.OptOutJobStatus
import com.duckduckgo.pir.impl.scheduling.PirExecutionType
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.atLeast
import org.mockito.kotlin.mock
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class RealPirPixelSenderTest {
    private lateinit var testee: RealPirPixelSender
    private val mockPixelSender: Pixel = mock()
    private val mockNetworkProtectionState: NetworkProtectionState = mock()
    private val mockPirRemoteFeatures: PirRemoteFeatures = mock()
    private val fakeGatedActionDelayProvider = FakePirGatedActionDelayProvider()
    private val mockToggle: Toggle = mock()
    private val mockScanWebViewSizeToggle: Toggle = mock()

    @Before
    fun setUp() {
        whenever(mockPirRemoteFeatures.trackerBlocking()).thenReturn(mockToggle)
        whenever(mockToggle.isEnabled()).thenReturn(false)
        whenever(mockPirRemoteFeatures.scanWebViewSize()).thenReturn(mockScanWebViewSizeToggle)
        whenever(mockScanWebViewSizeToggle.isEnabled()).thenReturn(false)
        testee = RealPirPixelSender(mockPixelSender, mockNetworkProtectionState, mockPirRemoteFeatures, fakeGatedActionDelayProvider)
    }

    @Test
    fun whenReportManualScanStartedThenFiresPixelWithPowerSavingParam() = runTest {
        whenever(mockNetworkProtectionState.isRunning()).thenReturn(false)

        testee.reportManualScanStarted(
            isPowerSavingEnabled = true,
            profileQueryCount = 3,
            brokerCount = 10,
            executionType = PirExecutionType.MANUAL_INITIAL,
            notificationsPermissionGranted = true,
            isFreeScan = true,
        )

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender, times(2)).fire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        assert(paramsCaptor.firstValue.containsKey("power_saving"))
        assert(paramsCaptor.firstValue["power_saving"] == "true")
        assert(paramsCaptor.firstValue.containsKey("profile_queries"))
        assert(paramsCaptor.firstValue["profile_queries"] == "3")
        assert(paramsCaptor.firstValue.containsKey("broker_count"))
        assert(paramsCaptor.firstValue["broker_count"] == "10")
        assert(paramsCaptor.firstValue["scan_trigger"] == "onboarding")
        assert(paramsCaptor.firstValue["vpn_connection_state"] == "disconnected")
        assert(paramsCaptor.firstValue["notifications_permission_granted"] == "true")
        assert(paramsCaptor.firstValue["free_scan"] == "true")
    }

    @Test
    fun whenReportManualScanStartedWithEditProfileThenScanTriggerIsProfileEdit() = runTest {
        whenever(mockNetworkProtectionState.isRunning()).thenReturn(true)

        testee.reportManualScanStarted(
            isPowerSavingEnabled = false,
            profileQueryCount = 1,
            brokerCount = 5,
            executionType = PirExecutionType.MANUAL_EDIT_PROFILE,
            notificationsPermissionGranted = false,
            isFreeScan = false,
        )

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender, times(2)).fire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        assert(paramsCaptor.firstValue["scan_trigger"] == "profile_edit")
        assert(paramsCaptor.firstValue["vpn_connection_state"] == "connected")
        assert(paramsCaptor.firstValue["notifications_permission_granted"] == "false")
        assert(paramsCaptor.firstValue["free_scan"] == "false")
    }

    @Test
    fun whenReportManualScanCompletedThenFiresPixelWithTotalTimeAndBatteryOptimizations() = runTest {
        whenever(mockNetworkProtectionState.isRunning()).thenReturn(false)
        val totalTimeInMillis = 12345L

        testee.reportManualScanCompleted(
            totalTimeInMillis,
            batteryOptimizationsEnabled = false,
            totalScanJobs = 5,
            totalOptOutJobs = 3,
            profileQueryCount = 3,
            brokerCount = 10,
            isPowerSavingEnabled = true,
            executionType = PirExecutionType.MANUAL_INITIAL,
            notificationsPermissionGranted = true,
            isFreeScan = true,
        )

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).fire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        assert(paramsCaptor.firstValue.containsKey("totalTimeInMillis"))
        assert(paramsCaptor.firstValue["totalTimeInMillis"] == "12345")
        assert(paramsCaptor.firstValue.containsKey("battery-optimizations"))
        assert(paramsCaptor.firstValue["battery-optimizations"] == "false")
        assert(paramsCaptor.firstValue.containsKey("total_scan"))
        assert(paramsCaptor.firstValue["total_scan"] == "5")
        assert(paramsCaptor.firstValue.containsKey("total_optout"))
        assert(paramsCaptor.firstValue["total_optout"] == "3")
        assert(paramsCaptor.firstValue.containsKey("profile_queries"))
        assert(paramsCaptor.firstValue["profile_queries"] == "3")
        assert(paramsCaptor.firstValue.containsKey("broker_count"))
        assert(paramsCaptor.firstValue["broker_count"] == "10")
        assert(paramsCaptor.firstValue.containsKey("power_saving"))
        assert(paramsCaptor.firstValue["power_saving"] == "true")
        assert(paramsCaptor.firstValue["scan_trigger"] == "onboarding")
        assert(paramsCaptor.firstValue["vpn_connection_state"] == "disconnected")
        assert(paramsCaptor.firstValue["notifications_permission_granted"] == "true")
        assert(paramsCaptor.firstValue["free_scan"] == "true")
    }

    @Test
    fun whenReportManualScanCompletedWithEditProfileThenScanTriggerIsProfileEdit() = runTest {
        whenever(mockNetworkProtectionState.isRunning()).thenReturn(true)

        testee.reportManualScanCompleted(
            totalTimeInMillis = 1L,
            batteryOptimizationsEnabled = false,
            totalScanJobs = 0,
            totalOptOutJobs = 0,
            profileQueryCount = 0,
            brokerCount = 0,
            isPowerSavingEnabled = false,
            executionType = PirExecutionType.MANUAL_EDIT_PROFILE,
            notificationsPermissionGranted = false,
            isFreeScan = false,
        )

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).fire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        assert(paramsCaptor.firstValue["scan_trigger"] == "profile_edit")
        assert(paramsCaptor.firstValue["vpn_connection_state"] == "connected")
        assert(paramsCaptor.firstValue["notifications_permission_granted"] == "false")
        assert(paramsCaptor.firstValue["free_scan"] == "false")
    }

    @Test
    fun whenReportManualScanStartFailedThenEnqueuesCorrectPixel() = runTest {
        testee.reportManualScanStartFailed()

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).enqueueFire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        assert(paramsCaptor.firstValue.isEmpty())
    }

    @Test
    fun whenReportManualScanLowMemoryThenEnqueuesCorrectPixel() = runTest {
        testee.reportManualScanLowMemory()

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).enqueueFire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        assertEquals(mapOf("scan_webview_size_state" to "disabled"), paramsCaptor.firstValue)
    }

    @Test
    fun whenReportScheduledScanScheduledThenFiresCorrectPixel() = runTest {
        testee.reportScheduledScanScheduled()

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).fire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        assert(paramsCaptor.firstValue.isEmpty())
    }

    @Test
    fun whenReportScheduledScanStartedThenFiresCorrectPixel() = runTest {
        testee.reportScheduledScanStarted(
            profileQueryCount = 3,
            brokerCount = 10,
            isFreeScan = true,
        )

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).fire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        assert(paramsCaptor.firstValue.containsKey("profile_queries"))
        assert(paramsCaptor.firstValue["profile_queries"] == "3")
        assert(paramsCaptor.firstValue.containsKey("broker_count"))
        assert(paramsCaptor.firstValue["broker_count"] == "10")
        assert(paramsCaptor.firstValue["free_scan"] == "true")
    }

    @Test
    fun whenReportScheduledScanCompletedThenFiresPixelWithTotalTime() = runTest {
        val totalTimeInMillis = 54321L

        testee.reportScheduledScanCompleted(
            totalTimeInMillis = totalTimeInMillis,
            totalScanJobs = 7,
            totalOptOutJobs = 4,
            profileQueryCount = 3,
            brokerCount = 10,
            isFreeScan = false,
        )

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).fire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        assert(paramsCaptor.firstValue.containsKey("totalTimeInMillis"))
        assert(paramsCaptor.firstValue["totalTimeInMillis"] == "54321")
        assert(paramsCaptor.firstValue.containsKey("total_scan"))
        assert(paramsCaptor.firstValue["total_scan"] == "7")
        assert(paramsCaptor.firstValue.containsKey("total_optout"))
        assert(paramsCaptor.firstValue["total_optout"] == "4")
        assert(paramsCaptor.firstValue.containsKey("profile_queries"))
        assert(paramsCaptor.firstValue["profile_queries"] == "3")
        assert(paramsCaptor.firstValue.containsKey("broker_count"))
        assert(paramsCaptor.firstValue["broker_count"] == "10")
        assert(paramsCaptor.firstValue["free_scan"] == "false")
    }

    @Test
    fun whenReportOptOutSubmittedThenFiresPixelWithAllParameters() = runTest {
        whenever(mockNetworkProtectionState.isRunning()).thenReturn(false)
        testee.reportOptOutSubmitted(
            brokerUrl = "https://broker.com",
            parent = "parent-broker",
            durationMs = 5000L,
            optOutAttemptCount = 2,
            emailPattern = "pattern-abc",
        )

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).fire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        val params = paramsCaptor.firstValue
        assert(params["data_broker"] == "https://broker.com")
        assert(params["parent"] == "parent-broker")
        assert(params["duration"] == "5000")
        assert(params["tries"] == "2")
        assert(params["pattern"] == "pattern-abc")
        assert(params["vpn_connection_state"] == "disconnected")
        assert(params["tracker_blocking_state"] == "disabled")
        assert(params["gated_action_delay_ms"] == "3000")
    }

    @Test
    fun whenReportOptOutSubmittedWithNullEmailPatternThenFiresPixelWithEmptyPattern() = runTest {
        testee.reportOptOutSubmitted(
            brokerUrl = "https://broker.com",
            parent = "parent-broker",
            durationMs = 5000L,
            optOutAttemptCount = 2,
            emailPattern = null,
        )

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).fire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        assert(paramsCaptor.firstValue["pattern"] == "")
    }

    @Test
    fun whenReportOptOutFailedThenFiresPixelWithAllParameters() = runTest {
        whenever(mockNetworkProtectionState.isRunning()).thenReturn(true)
        testee.reportOptOutFailed(
            brokerUrl = "https://broker.com",
            parent = "parent-broker",
            brokerJsonVersion = "1.0",
            durationMs = 3000L,
            stage = PirStage.FILL_FORM,
            tries = 3,
            emailPattern = "pattern-xyz",
            actionId = "action-1",
            actionType = "fillform",
        )

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender, org.mockito.kotlin.atLeastOnce()).fire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        // Check the captured parameters (may be fired once or twice for Count/Daily)
        val params = paramsCaptor.allValues.first()
        assert(params["data_broker"] == "https://broker.com")
        assert(params["parent"] == "parent-broker")
        assert(params["broker_version"] == "1.0")
        assert(params["duration"] == "3000")
        assert(params["stage"] == "fill-form")
        assert(params["tries"] == "3")
        assert(params["pattern"] == "pattern-xyz")
        assert(params["action_id"] == "action-1")
        assert(params["action_type"] == "fillform")
        assert(params["vpn_connection_state"] == "connected")
        assert(params["tracker_blocking_state"] == "disabled")
        assert(params["gated_action_delay_ms"] == "3000")
    }

    @Test
    fun whenSendCPUUsageAlertThenFiresPixelWithCpuUsage() = runTest {
        testee.sendCPUUsageAlert(85)

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).fire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        assert(paramsCaptor.firstValue["cpuUsage"] == "85")
    }

    @Test
    fun whenReportEmailConfirmationLinkFetchedThenFiresPixelWithAllParameters() = runTest {
        testee.reportEmailConfirmationLinkFetched(
            brokerUrl = "https://broker.com",
            brokerVersion = "2.0",
            linkAgeMs = 305_540L,
        )

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).fire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        val params = paramsCaptor.firstValue
        assert(params["data_broker"] == "https://broker.com")
        assert(params["broker_version"] == "2.0")
        assert(params["link_age_bucket"] == "under_10m")
        assert("link_age_ms" !in params)
    }

    @Test
    fun whenReportEmailConfirmationLinkFetchBEErrorThenFiresPixelWithAllParameters() = runTest {
        testee.reportEmailConfirmationLinkFetchBEError(
            brokerUrl = "https://broker.com",
            brokerVersion = "2.0",
            status = "error",
            errorCode = "server_error",
        )

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).fire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        val params = paramsCaptor.firstValue
        assert(params["data_broker"] == "https://broker.com")
        assert(params["broker_version"] == "2.0")
        assert(params["status"] == "error")
        assert(params["error_code"] == "server_error")
    }

    @Test
    fun whenReportStagePendingEmailConfirmationThenFiresPixelWithAllParameters() = runTest {
        testee.reportStagePendingEmailConfirmation(
            brokerUrl = "https://broker.com",
            brokerVersion = "2.0",
            actionId = "action-2",
            durationMs = 2000L,
            tries = 1,
        )

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).fire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        val params = paramsCaptor.firstValue
        assert(params["data_broker"] == "https://broker.com")
        assert(params["broker_version"] == "2.0")
        assert(params["action_id"] == "action-2")
        assert(params["duration"] == "2000")
        assert(params["tries"] == "1")
    }

    @Test
    fun whenReportEmailConfirmationAttemptStartThenFiresPixelWithAllParameters() = runTest {
        testee.reportEmailConfirmationAttemptStart(
            brokerUrl = "https://broker.com",
            brokerVersion = "2.0",
            attemptNumber = 1,
            actionId = "action-3",
        )

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).fire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        val params = paramsCaptor.firstValue
        assert(params["data_broker"] == "https://broker.com")
        assert(params["broker_version"] == "2.0")
        assert(params["attempt_number"] == "1")
        assert(params["action_id"] == "action-3")
    }

    @Test
    fun whenReportEmailConfirmationAttemptSuccessThenFiresPixelWithAllParameters() = runTest {
        testee.reportEmailConfirmationAttemptSuccess(
            brokerUrl = "https://broker.com",
            brokerVersion = "2.0",
            attemptNumber = 2,
            actionId = "action-4",
            durationMs = 1500L,
        )

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).fire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        val params = paramsCaptor.firstValue
        assert(params["data_broker"] == "https://broker.com")
        assert(params["broker_version"] == "2.0")
        assert(params["attempt_number"] == "2")
        assert(params["action_id"] == "action-4")
        assert(params["duration"] == "1500")
        assert(params["tracker_blocking_state"] == "disabled")
        assert(params["gated_action_delay_ms"] == "3000")
    }

    @Test
    fun whenReportEmailConfirmationAttemptFailedThenFiresPixelWithAllParameters() = runTest {
        testee.reportEmailConfirmationAttemptFailed(
            brokerUrl = "https://broker.com",
            brokerVersion = "2.0",
            attemptNumber = 3,
            actionId = "action-5",
            durationMs = 1000L,
        )

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).fire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        val params = paramsCaptor.firstValue
        assert(params["data_broker"] == "https://broker.com")
        assert(params["broker_version"] == "2.0")
        assert(params["attempt_number"] == "3")
        assert(params["action_id"] == "action-5")
        assert(params["duration"] == "1000")
        assert(params["tracker_blocking_state"] == "disabled")
        assert(params["gated_action_delay_ms"] == "3000")
    }

    @Test
    fun whenReportEmailConfirmationAttemptRetriesExceededThenFiresPixelWithAllParameters() = runTest {
        testee.reportEmailConfirmationAttemptRetriesExceeded(
            brokerUrl = "https://broker.com",
            brokerVersion = "2.0",
            actionId = "action-6",
        )

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).fire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        val params = paramsCaptor.firstValue
        assert(params["data_broker"] == "https://broker.com")
        assert(params["broker_version"] == "2.0")
        assert(params["action_id"] == "action-6")
        assert(params["tracker_blocking_state"] == "disabled")
    }

    @Test
    fun whenReportEmailConfirmationJobSuccessThenFiresPixelWithAllParameters() = runTest {
        testee.reportEmailConfirmationJobSuccess(
            brokerUrl = "https://broker.com",
            brokerVersion = "2.0",
        )

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).fire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        val params = paramsCaptor.firstValue
        assert(params["data_broker"] == "https://broker.com")
        assert(params["broker_version"] == "2.0")
        assert(params["tracker_blocking_state"] == "disabled")
    }

    @Test
    fun whenReportEmailConfirmationStartedThenFiresCorrectPixel() = runTest {
        testee.reportEmailConfirmationStarted()

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).fire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        assertEquals(mapOf("scan_webview_size_state" to "disabled"), paramsCaptor.firstValue)
    }

    @Test
    fun whenReportEmailConfirmationCompletedThenFiresPixelWithAllParameters() = runTest {
        testee.reportEmailConfirmationCompleted(
            totalTimeInMillis = 30000L,
            totalFetchAttempts = 5,
            totalEmailConfirmationJobs = 10,
        )

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).fire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        val params = paramsCaptor.firstValue
        assert(params["totalTimeInMillis"] == "30000")
        assert(params["totalFetchAttempts"] == "5")
        assert(params["totalEmailConfirmationJobs"] == "10")
    }

    @Test
    fun whenReportSecureStorageUnavailableThenFiresCorrectPixel() = runTest {
        testee.reportSecureStorageUnavailable()

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender, org.mockito.kotlin.times(2)).fire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        // Check both captured values are empty
        paramsCaptor.allValues.forEach { params ->
            assert(params.isEmpty())
        }
    }

    @Test
    fun whenReportBrokerCustomStateOptOutSubmitRateThenEnqueuesPixelWithParameters() = runTest {
        testee.reportBrokerCustomStateOptOutSubmitRate(
            brokerUrl = "https://broker.com",
            optOutSuccessRate = 0.75,
        )

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).enqueueFire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        val params = paramsCaptor.firstValue
        assert(params["data_broker"] == "https://broker.com")
        assert(params["optout_submit_success_rate"] == "0.75")
    }

    @Test
    fun whenReportBrokerOptOutRemovedWithIdentifierFoundThenEnqueuesPixelWithParameters() = runTest {
        testee.reportBrokerOptOutRemovedWithIdentifierFound(
            brokerUrl = "https://broker.com",
            changedField = ChangedField.NAME_AND_PROFILE_URL,
            previousStatus = OptOutJobStatus.PENDING_EMAIL_CONFIRMATION,
        )

        val nameCaptor = argumentCaptor<String>()
        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).enqueueFire(
            pixelName = nameCaptor.capture(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        assertEquals("m_dbp_optoutjob_removed-identifier-found_c", nameCaptor.firstValue)
        assertEquals(
            mapOf(
                "data_broker" to "https://broker.com",
                "changed_field" to "name_and_profile_url",
                "optout_status" to "pending_email_confirmation",
                "scan_webview_size_state" to "disabled",
            ),
            paramsCaptor.firstValue,
        )
    }

    @Test
    fun whenReportBrokerOptOutConfirmed7DaysThenEnqueuesPixelWithBrokerUrl() = runTest {
        testee.reportBrokerOptOutConfirmed7Days("https://broker.com")

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).enqueueFire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        assert(paramsCaptor.firstValue["data_broker"] == "https://broker.com")
    }

    @Test
    fun whenReportBrokerOptOutUnconfirmed7DaysThenEnqueuesPixelWithBrokerUrl() = runTest {
        testee.reportBrokerOptOutUnconfirmed7Days("https://broker.com")

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).enqueueFire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        assert(paramsCaptor.firstValue["data_broker"] == "https://broker.com")
    }

    @Test
    fun whenReportDAUForPaidUserThenEnqueuesPixelWithPaidParams() = runTest {
        testee.reportDAU(isAuthenticated = true)

        val pixelNameCaptor = argumentCaptor<String>()
        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).enqueueFire(
            pixelName = pixelNameCaptor.capture(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        assertEquals("m_dbp_engagement_dau_c", pixelNameCaptor.firstValue)
        assertEquals(mapOf("is_authenticated" to "true", "free_scan" to "false"), paramsCaptor.firstValue)
    }

    @Test
    fun whenReportDAUForFreeUserThenEnqueuesPixelWithFreeParams() = runTest {
        testee.reportDAU(isAuthenticated = false)

        val pixelNameCaptor = argumentCaptor<String>()
        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).enqueueFire(
            pixelName = pixelNameCaptor.capture(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        assertEquals("m_dbp_engagement_dau_c", pixelNameCaptor.firstValue)
        assertEquals(mapOf("is_authenticated" to "false", "free_scan" to "true"), paramsCaptor.firstValue)
    }

    @Test
    fun whenReportWAUForFreeUserThenEnqueuesPixelWithFreeParams() = runTest {
        testee.reportWAU(isAuthenticated = false)

        val pixelNameCaptor = argumentCaptor<String>()
        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).enqueueFire(
            pixelName = pixelNameCaptor.capture(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        assertEquals("m_dbp_engagement_wau_c", pixelNameCaptor.firstValue)
        assertEquals(mapOf("is_authenticated" to "false", "free_scan" to "true"), paramsCaptor.firstValue)
    }

    @Test
    fun whenReportMAUForFreeUserThenEnqueuesPixelWithFreeParams() = runTest {
        testee.reportMAU(isAuthenticated = false)

        val pixelNameCaptor = argumentCaptor<String>()
        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).enqueueFire(
            pixelName = pixelNameCaptor.capture(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        assertEquals("m_dbp_engagement_mau_c", pixelNameCaptor.firstValue)
        assertEquals(mapOf("is_authenticated" to "false", "free_scan" to "true"), paramsCaptor.firstValue)
    }

    @Test
    fun whenReportWeeklyChildOrphanedOptOutsThenEnqueuesPixelWithAllParameters() = runTest {
        testee.reportWeeklyChildOrphanedOptOuts(
            brokerUrl = "https://child-broker.com",
            childParentRecordDifference = 5,
            orphanedRecordsCount = 3,
        )

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).enqueueFire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        val params = paramsCaptor.firstValue
        assert(params["data_broker"] == "https://child-broker.com")
        assert(params["child-parent-record-difference"] == "5")
        assert(params["calculated-orphaned-records"] == "3")
    }

    @Test
    fun whenReportScanStartedThenFiresPixelWithBrokerUrl() = runTest {
        testee.reportScanStarted(brokerUrl = "https://broker.com", isFreeScan = true)

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).fire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        assert(paramsCaptor.firstValue["data_broker"] == "https://broker.com")
        assert(paramsCaptor.firstValue["free_scan"] == "true")
    }

    @Test
    fun whenReportScanStageThenFiresPixelWithAllParameters() = runTest {
        testee.reportScanStage(
            brokerUrl = "https://broker.com",
            brokerVersion = "3.0",
            tries = 2,
            parentUrl = "https://parent.com",
            actionId = "action-scan-1",
            actionType = "navigate",
            isFreeScan = false,
        )

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).fire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        val params = paramsCaptor.firstValue
        assert(params["data_broker"] == "https://broker.com")
        assert(params["broker_version"] == "3.0")
        assert(params["tries"] == "2")
        assert(params["parent"] == "https://parent.com")
        assert(params["action_id"] == "action-scan-1")
        assert(params["free_scan"] == "false")
        assert(params["action_type"] == "navigate")
    }

    @Test
    fun whenReportScanMatchesThenFiresPixelWithAllParameters() = runTest {
        whenever(mockNetworkProtectionState.isRunning()).thenReturn(false)
        testee.reportScanMatches(
            brokerUrl = "https://broker.com",
            totalMatches = 3,
            durationMs = 5000L,
            inManualStarted = true,
            parentUrl = "https://parent.com",
            isFreeScan = false,
        )

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).fire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        val params = paramsCaptor.firstValue
        assert(params["data_broker"] == "https://broker.com")
        assert(params["num_found"] == "3")
        assert(params["duration"] == "5000")
        assert(params["is_manual_scan"] == "true")
        assert(params["parent"] == "https://parent.com")
        assert(params["vpn_connection_state"] == "disconnected")
        assert(params["is_authenticated"] == "true")
        assert(params["free_scan"] == "false")
        assert(params["tracker_blocking_state"] == "disabled")
        assert(params["gated_action_delay_ms"] == "3000")
    }

    @Test
    fun whenReportScanNoMatchThenFiresPixelWithAllParameters() = runTest {
        whenever(mockNetworkProtectionState.isRunning()).thenReturn(true)
        testee.reportScanNoMatch(
            brokerUrl = "https://broker.com",
            brokerVersion = "3.0",
            durationMs = 3000L,
            inManualStarted = false,
            parentUrl = "https://parent.com",
            actionId = "action-scan-2",
            actionType = "extract",
            isFreeScan = false,
        )

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).fire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        val params = paramsCaptor.firstValue
        assert(params["data_broker"] == "https://broker.com")
        assert(params["broker_version"] == "3.0")
        assert(params["duration"] == "3000")
        assert(params["is_manual_scan"] == "false")
        assert(params["parent"] == "https://parent.com")
        assert(params["action_id"] == "action-scan-2")
        assert(params["action_type"] == "extract")
        assert(params["vpn_connection_state"] == "connected")
        assert(params["is_authenticated"] == "true")
        assert(params["free_scan"] == "false")
        assert(params["tracker_blocking_state"] == "disabled")
        assert(params["gated_action_delay_ms"] == "3000")
    }

    @Test
    fun whenReportScanErrorThenFiresPixelWithAllParameters() = runTest {
        whenever(mockNetworkProtectionState.isRunning()).thenReturn(false)
        testee.reportScanError(
            brokerUrl = "https://broker.com",
            brokerVersion = "3.0",
            durationMs = 2000L,
            errorCategory = "network",
            errorDetails = "timeout",
            inManualStarted = true,
            parentUrl = "https://parent.com",
            actionId = "action-scan-3",
            actionType = "navigate",
            isFreeScan = false,
        )

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).fire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        val params = paramsCaptor.firstValue
        assert(params["data_broker"] == "https://broker.com")
        assert(params["broker_version"] == "3.0")
        assert(params["duration"] == "2000")
        assert(params["error_category"] == "network")
        assert(params["error_details"] == "timeout")
        assert(params["is_manual_scan"] == "true")
        assert(params["parent"] == "https://parent.com")
        assert(params["action_id"] == "action-scan-3")
        assert(params["action_type"] == "navigate")
        assert(params["vpn_connection_state"] == "disconnected")
        assert(params["is_authenticated"] == "true")
        assert(params["free_scan"] == "false")
        assert(params["tracker_blocking_state"] == "disabled")
        assert(params["gated_action_delay_ms"] == "3000")
    }

    @Test
    fun whenReportScanErrorForFreeScanThenSendsFreeTier() = runTest {
        whenever(mockNetworkProtectionState.isRunning()).thenReturn(false)
        testee.reportScanError(
            brokerUrl = "https://broker.com",
            brokerVersion = "3.0",
            durationMs = 2000L,
            errorCategory = "network",
            errorDetails = "timeout",
            inManualStarted = true,
            parentUrl = "https://parent.com",
            actionId = "action-scan-3",
            actionType = "navigate",
            isFreeScan = true,
        )

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).fire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )
        assertEquals("false", paramsCaptor.firstValue["is_authenticated"])
        assertEquals("true", paramsCaptor.firstValue["free_scan"])
    }

    @Test
    fun whenReportScanStageForFreeScanThenSendsFreeScanOnly() = runTest {
        testee.reportScanStage(
            brokerUrl = "https://broker.com",
            brokerVersion = "3.0",
            tries = 2,
            parentUrl = "https://parent.com",
            actionId = "action-scan-1",
            actionType = "navigate",
            isFreeScan = true,
        )

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).fire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )
        assertEquals("true", paramsCaptor.firstValue["free_scan"])
        assertFalse(paramsCaptor.firstValue.containsKey("is_authenticated"))
    }

    @Test
    fun whenReportScanMatchesWithTrackerBlockingEnabledThenIncludesEnabledParam() = runTest {
        whenever(mockNetworkProtectionState.isRunning()).thenReturn(false)
        whenever(mockToggle.isEnabled()).thenReturn(true)

        testee.reportScanMatches(
            brokerUrl = "https://broker.com",
            totalMatches = 1,
            durationMs = 1000L,
            inManualStarted = false,
            parentUrl = "https://parent.com",
            isFreeScan = false,
        )

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).fire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        assert(paramsCaptor.firstValue["tracker_blocking_state"] == "enabled")
    }

    @Test
    fun whenReportScanErrorWithRemoteDelayThenIncludesConfiguredDelay() = runTest {
        whenever(mockNetworkProtectionState.isRunning()).thenReturn(false)
        fakeGatedActionDelayProvider.delayMs = 1_500L

        testee.reportScanError(
            brokerUrl = "https://broker.com",
            brokerVersion = "1.0",
            durationMs = 1000L,
            errorCategory = "client-error",
            errorDetails = "details",
            inManualStarted = false,
            parentUrl = "https://parent.com",
            actionId = "action-1",
            actionType = "expectation",
            isFreeScan = false,
        )

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).fire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        assert(paramsCaptor.firstValue["gated_action_delay_ms"] == "1500")
    }

    @Test
    fun whenReportOptOutStageStartThenFiresPixelWithAllParameters() = runTest {
        testee.reportOptOutStageStart(
            brokerUrl = "https://broker.com",
            parentUrl = "https://parent.com",
        )

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).fire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        val params = paramsCaptor.firstValue
        assert(params["data_broker"] == "https://broker.com")
        assert(params["parent"] == "https://parent.com")
    }

    @Test
    fun whenReportOptOutStageEmailGenerateThenFiresPixelWithAllParameters() = runTest {
        testee.reportOptOutStageEmailGenerate(
            brokerUrl = "https://broker.com",
            parentUrl = "https://parent.com",
            brokerVersion = "4.0",
            durationMs = 1000L,
            tries = 1,
            actionId = "action-email-1",
        )

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).fire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        val params = paramsCaptor.firstValue
        assert(params["data_broker"] == "https://broker.com")
        assert(params["parent"] == "https://parent.com")
        assert(params["broker_version"] == "4.0")
        assert(params["duration"] == "1000")
        assert(params["tries"] == "1")
        assert(params["action_id"] == "action-email-1")
    }

    @Test
    fun whenReportOptOutStageFinishThenFiresPixelWithAllParameters() = runTest {
        testee.reportOptOutStageFinish(
            brokerUrl = "https://broker.com",
            parentUrl = "https://parent.com",
            durationMs = 10000L,
        )

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).fire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        val params = paramsCaptor.firstValue
        assert(params["data_broker"] == "https://broker.com")
        assert(params["parent"] == "https://parent.com")
        assert(params["duration"] == "10000")
    }

    @Test
    fun whenReportUpdateBrokerJsonSuccessThenFiresPixelWithAllParameters() = runTest {
        testee.reportUpdateBrokerJsonSuccess(
            brokerJsonFileName = "broker.json",
            removedAtMs = 123456789L,
            isFreeScan = false,
        )

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).fire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        val params = paramsCaptor.firstValue

        assert(params["free_scan"] == "false")
        assert(params["data_broker_json_file"] == "broker.json")
        assert(params["removed_at"] == "123456789")
    }

    @Test
    fun whenReportUpdateBrokerJsonFailureThenFiresPixelWithAllParameters() = runTest {
        testee.reportUpdateBrokerJsonFailure(
            brokerJsonFileName = "broker.json",
            removedAtMs = 987654321L,
            isFreeScan = false,
            reason = BrokerJsonUpdateFailureReason.UNSUPPORTED_ACTION,
        )

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).fire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        val params = paramsCaptor.firstValue

        assert(params["free_scan"] == "false")
        assert(params["data_broker_json_file"] == "broker.json")
        assert(params["removed_at"] == "987654321")
        assert(params["reason"] == "unsupported_action")
    }

    @Test
    fun whenReportUpdateBrokerJsonSuccessWithUnknownTierThenOmitsFreeScan() = runTest {
        testee.reportUpdateBrokerJsonSuccess(
            brokerJsonFileName = "broker.json",
            removedAtMs = 0L,
            isFreeScan = null,
        )

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).fire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )
        assertFalse(paramsCaptor.firstValue.containsKey("free_scan"))
    }

    @Test
    fun whenReportDownloadMainConfigBEFailureThenFiresPixelWithErrorCode() = runTest {
        whenever(mockNetworkProtectionState.isRunning()).thenReturn(false)
        testee.reportDownloadMainConfigBEFailure("404")

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).fire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        val params = paramsCaptor.firstValue
        assert(params["error_code"] == "404")
        assert(params["vpn_connection_state"] == "disconnected")
    }

    @Test
    fun whenReportDownloadMainConfigFailureThenFiresCorrectPixel() = runTest {
        whenever(mockNetworkProtectionState.isRunning()).thenReturn(true)
        testee.reportDownloadMainConfigFailure("test")

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender, times(2)).fire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        val params = paramsCaptor.allValues.first()
        assert(params["error_details"] == "test")
        assert(params["vpn_connection_state"] == "connected")
    }

    @Test
    fun whenReportBrokerActionFailureThenFiresPixelWithAllParameters() = runTest {
        testee.reportBrokerActionFailure(
            brokerUrl = "https://broker.com",
            brokerVersion = "5.0",
            parentUrl = "https://parent.com",
            actionId = "action-fail-1",
            errorMessage = "Action failed due to error",
            stepType = "scan",
            isFreeScan = false,
        )

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender, org.mockito.kotlin.atLeastOnce()).fire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        val params = paramsCaptor.allValues.first()
        assert(params["data_broker"] == "https://broker.com")
        assert(params["parent"] == "https://parent.com")
        assert(params["broker_version"] == "5.0")
        assert(params["action_id"] == "action-fail-1")
        assert(params["message"] == "Action failed due to error")
        assert(params["free_scan"] == "false")
        assert(params["stepType"] == "scan")
    }

    @Test
    fun whenReportFreemiumMaintenanceScanSkippedThenFiresCountAndDaily() = runTest {
        testee.reportFreemiumMaintenanceScanSkipped()

        val pixelNameCaptor = argumentCaptor<String>()
        verify(mockPixelSender, times(2)).fire(
            pixelName = pixelNameCaptor.capture(),
            parameters = any(),
            encodedParameters = any(),
            type = any(),
        )
        assertEquals(
            setOf("m_dbp_freemium_pir_maintenance_scan_skipped_c", "m_dbp_freemium_pir_maintenance_scan_skipped_d"),
            pixelNameCaptor.allValues.toSet(),
        )
    }

    @Test
    fun whenReportDashboardOpenedThenFiresCountAndDailyWithTierParams() = runTest {
        testee.reportDashboardOpened(isAuthenticated = false)

        val pixelNameCaptor = argumentCaptor<String>()
        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender, times(2)).fire(
            pixelName = pixelNameCaptor.capture(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        assertEquals(setOf("pir_webui_dashboard_opened_c", "pir_webui_dashboard_opened_d"), pixelNameCaptor.allValues.toSet())
        paramsCaptor.allValues.forEach { params ->
            assertEquals(mapOf("is_authenticated" to "false", "free_scan" to "true"), params)
        }
    }

    @Test
    fun whenReportInitialScanDurationThenFiresPixelWithAllParameters() = runTest {
        whenever(mockNetworkProtectionState.isRunning()).thenReturn(false)

        testee.reportInitialScanDuration(
            durationMs = 45000L,
            profileQueryCount = 3,
            isPowerSavingEnabled = true,
            batteryOptimizationsEnabled = false,
            brokerCount = 10,
            executionType = PirExecutionType.MANUAL_INITIAL,
            notificationsPermissionGranted = true,
            isFreeScan = false,
        )

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).fire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        val params = paramsCaptor.firstValue

        assert(params["free_scan"] == "false")
        assert(params["duration_in_ms"] == "45000")
        assert(params["profile_queries"] == "3")
        assert(params["tracker_blocking_state"] == "disabled")
        assert(params["power_saving"] == "true")
        assert(params["battery-optimizations"] == "false")
        assert(params["broker_count"] == "10")
        assert(params["scan_trigger"] == "onboarding")
        assert(params["vpn_connection_state"] == "disconnected")
        assert(params["notifications_permission_granted"] == "true")
    }

    @Test
    fun whenReportInitialScanDurationForFreeScanThenSendsFreeScan() = runTest {
        whenever(mockNetworkProtectionState.isRunning()).thenReturn(false)

        testee.reportInitialScanDuration(
            durationMs = 45000L,
            profileQueryCount = 1,
            isPowerSavingEnabled = false,
            batteryOptimizationsEnabled = false,
            brokerCount = 10,
            executionType = PirExecutionType.MANUAL_INITIAL,
            notificationsPermissionGranted = true,
            isFreeScan = true,
        )

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).fire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )
        assertEquals("true", paramsCaptor.firstValue["free_scan"])
    }

    @Test
    fun whenReportInitialScanDurationWithEditProfileThenScanTriggerIsProfileEdit() = runTest {
        whenever(mockNetworkProtectionState.isRunning()).thenReturn(true)

        testee.reportInitialScanDuration(
            durationMs = 1L,
            profileQueryCount = 0,
            isPowerSavingEnabled = false,
            batteryOptimizationsEnabled = true,
            brokerCount = 0,
            executionType = PirExecutionType.MANUAL_EDIT_PROFILE,
            notificationsPermissionGranted = false,
            isFreeScan = false,
        )

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).fire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        assert(paramsCaptor.firstValue["scan_trigger"] == "profile_edit")
        assert(paramsCaptor.firstValue["vpn_connection_state"] == "connected")
        assert(paramsCaptor.firstValue["notifications_permission_granted"] == "false")
    }

    @Test
    fun whenReportInitialScanDurationWithInitialResumeThenScanTriggerIsOnboardingResume() = runTest {
        whenever(mockNetworkProtectionState.isRunning()).thenReturn(false)

        testee.reportInitialScanDuration(
            durationMs = 1L,
            profileQueryCount = 1,
            isPowerSavingEnabled = false,
            batteryOptimizationsEnabled = false,
            brokerCount = 1,
            executionType = PirExecutionType.MANUAL_INITIAL_RESUME,
            notificationsPermissionGranted = true,
            isFreeScan = false,
        )

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).fire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        assert(paramsCaptor.firstValue["scan_trigger"] == "onboarding_resume")
    }

    @Test
    fun whenReportInteractionDAUThenEnqueuesPixelWithAuthParams() = runTest {
        testee.reportInteractionDAU(isAuthenticated = true)

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).enqueueFire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        assert(paramsCaptor.firstValue["is_authenticated"] == "true")
        assert(paramsCaptor.firstValue["free_scan"] == "false")
    }

    @Test
    fun whenReportInteractionWAUThenEnqueuesPixelWithAuthParams() = runTest {
        testee.reportInteractionWAU(isAuthenticated = true)

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).enqueueFire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        assert(paramsCaptor.firstValue["is_authenticated"] == "true")
        assert(paramsCaptor.firstValue["free_scan"] == "false")
    }

    @Test
    fun whenReportInteractionMAUThenEnqueuesPixelWithAuthParams() = runTest {
        testee.reportInteractionMAU(isAuthenticated = true)

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).enqueueFire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        assert(paramsCaptor.firstValue["is_authenticated"] == "true")
        assert(paramsCaptor.firstValue["free_scan"] == "false")
    }

    @Test
    fun whenReportInteractionDAUForFreeUserThenEnqueuesPixelWithFreeParams() = runTest {
        testee.reportInteractionDAU(isAuthenticated = false)

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).enqueueFire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        assertEquals(mapOf("is_authenticated" to "false", "free_scan" to "true"), paramsCaptor.firstValue)
    }

    @Test
    fun whenReportFirstScanStartedThenEnqueuesUniquePixelWithAuthParams() = runTest {
        testee.reportFirstScanStarted(isAuthenticated = true)

        val pixelNameCaptor = argumentCaptor<String>()
        val paramsCaptor = argumentCaptor<Map<String, String>>()
        val typeCaptor = argumentCaptor<Pixel.PixelType>()
        verify(mockPixelSender).enqueueFire(
            pixelName = pixelNameCaptor.capture(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = typeCaptor.capture(),
        )

        assert(pixelNameCaptor.firstValue == "m_dbp_first_scan_u")
        assert(typeCaptor.firstValue is Pixel.PixelType.Unique)
        assert(paramsCaptor.firstValue["is_authenticated"] == "true")
        assert(paramsCaptor.firstValue["free_scan"] == "false")
    }

    @Test
    fun whenReportFirstScanStartedForFreeScanThenEnqueuesPixelWithFreeParams() = runTest {
        testee.reportFirstScanStarted(isAuthenticated = false)

        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender).enqueueFire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        assertEquals(
            mapOf("is_authenticated" to "false", "free_scan" to "true", "scan_webview_size_state" to "disabled"),
            paramsCaptor.firstValue,
        )
    }

    @Test
    fun whenReportRendererGoneThenEnqueuesCountAndDailyWithDidCrashAndScanTrigger() = runTest {
        testee.reportRendererGone(
            executionType = PirExecutionType.SCHEDULED,
            didCrash = false,
        )

        val nameCaptor = argumentCaptor<String>()
        val paramsCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender, times(2)).enqueueFire(
            pixelName = nameCaptor.capture(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )

        assertTrue(nameCaptor.allValues.contains("m_dbp_scan_renderer-gone_c"))
        assertTrue(nameCaptor.allValues.contains("m_dbp_scan_renderer-gone_d"))
        assertEquals("false", paramsCaptor.firstValue["did_crash"])
        assertEquals("scheduled", paramsCaptor.firstValue["scan_trigger"])
    }

    @Test
    fun whenReportFreemiumSettingsEntryPointImpressionBeforeFirstScanThenCtaStateIsStartFreeScan() {
        testee.reportFreemiumSettingsEntryPointImpression(PirFreemiumCtaState.START_FREE_SCAN)

        verify(mockPixelSender).fire(
            pixelName = "m_dbp_freemium_settings_entry_point_impression_c",
            type = Count,
            parameters = mapOf("cta_state" to "start_free_scan"),
        )
    }

    @Test
    fun whenReportFreemiumSettingsEntryPointImpressionAfterFirstScanThenCtaStateIsViewScanResults() {
        testee.reportFreemiumSettingsEntryPointImpression(PirFreemiumCtaState.VIEW_SCAN_RESULTS)

        verify(mockPixelSender).fire(
            pixelName = "m_dbp_freemium_settings_entry_point_impression_c",
            type = Count,
            parameters = mapOf("cta_state" to "view_scan_results"),
        )
    }

    @Test
    fun whenReportFreemiumSettingsEntryPointClickedBeforeFirstScanThenCtaStateIsStartFreeScan() {
        testee.reportFreemiumSettingsEntryPointClicked(PirFreemiumCtaState.START_FREE_SCAN)

        verify(mockPixelSender).fire(
            pixelName = "m_dbp_freemium_settings_entry_point_clicked_c",
            type = Count,
            parameters = mapOf("cta_state" to "start_free_scan"),
        )
    }

    @Test
    fun whenReportFreemiumSettingsEntryPointClickedAfterFirstScanThenCtaStateIsViewScanResults() {
        testee.reportFreemiumSettingsEntryPointClicked(PirFreemiumCtaState.VIEW_SCAN_RESULTS)

        verify(mockPixelSender).fire(
            pixelName = "m_dbp_freemium_settings_entry_point_clicked_c",
            type = Count,
            parameters = mapOf("cta_state" to "view_scan_results"),
        )
    }

    @Test
    fun whenScanWebViewSizeEnabledThenRunPixelReportsEnabledState() = runTest {
        whenever(mockScanWebViewSizeToggle.isEnabled()).thenReturn(true)

        testee.reportScanStarted(brokerUrl = "https://broker.com", isFreeScan = false)

        assertEquals("enabled", firedParams().single()["scan_webview_size_state"])
    }

    @Test
    fun whenScanWebViewSizeDisabledThenRunPixelReportsDisabledState() = runTest {
        testee.reportScanStarted(brokerUrl = "https://broker.com", isFreeScan = false)

        assertEquals("disabled", firedParams().single()["scan_webview_size_state"])
    }

    @Test
    fun whenScanWebViewSizeEnabledThenEnqueuedRunPixelReportsEnabledState() = runTest {
        whenever(mockScanWebViewSizeToggle.isEnabled()).thenReturn(true)

        testee.reportManualScanLowMemory()

        assertEquals("enabled", firedParams().single()["scan_webview_size_state"])
    }

    @Test
    fun whenScanWebViewSizeEnabledThenPixelOutsideRunsHasNoScanWebViewSizeState() = runTest {
        whenever(mockScanWebViewSizeToggle.isEnabled()).thenReturn(true)

        testee.reportDashboardOpened(isAuthenticated = false)

        firedParams().forEach { assertFalse(it.containsKey("scan_webview_size_state")) }
    }

    private fun firedParams(): List<Map<String, String>> {
        val paramsCaptor = argumentCaptor<Map<String, String>>()
        val enqueuedCaptor = argumentCaptor<Map<String, String>>()
        verify(mockPixelSender, atLeast(0)).fire(
            pixelName = any(),
            parameters = paramsCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )
        verify(mockPixelSender, atLeast(0)).enqueueFire(
            pixelName = any(),
            parameters = enqueuedCaptor.capture(),
            encodedParameters = any(),
            type = any(),
        )
        return paramsCaptor.allValues + enqueuedCaptor.allValues
    }
}
