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

package com.duckduckgo.sync.impl.ui.setup

import app.cash.turbine.test
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Event
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.FailureReason
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Response
import com.duckduckgo.sync.impl.auth.FakeSyncAuthenticator
import com.duckduckgo.sync.impl.auth.FakeSyncAuthenticators
import com.duckduckgo.sync.impl.autorestore.RestorePayload
import com.duckduckgo.sync.impl.autorestore.SyncAutoRestoreManager
import com.duckduckgo.sync.impl.pixels.SyncPixels
import com.duckduckgo.sync.impl.pixels.SyncPixels.AuthenticationSource
import com.duckduckgo.sync.impl.pixels.SyncPixels.SetupMode
import com.duckduckgo.sync.impl.ui.setup.PreviousSessionReadyViewModel.Command.Close
import com.duckduckgo.sync.impl.ui.setup.PreviousSessionReadyViewModel.Command.SetContinueSetupResult
import com.duckduckgo.sync.impl.ui.setup.PreviousSessionReadyViewModel.Command.SetResumeResult
import com.duckduckgo.sync.impl.ui.setup.PreviousSessionReadyViewModel.Command.ShowError
import com.duckduckgo.sync.impl.wideevents.SyncSetupWideEvent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class PreviousSessionReadyViewModelTest {

    @get:Rule
    val coroutineTestRule: CoroutineTestRule = CoroutineTestRule()

    private val restorePayload = RestorePayload(
        recoveryCode = "recovery-code",
        deviceId = "device-id",
    )

    private val syncAutoRestoreManager = mock<SyncAutoRestoreManager>()
    private val syncAuthenticator = FakeSyncAuthenticator()
    private val syncAuthenticators = FakeSyncAuthenticators(syncAuthenticator)
    private val syncPixels = mock<SyncPixels>()
    private val syncSetupWideEvent = mock<SyncSetupWideEvent>()

    private val testee by lazy {
        PreviousSessionReadyViewModel(
            "sync_backup",
            syncAutoRestoreManager,
            syncAuthenticators,
            syncPixels,
            syncSetupWideEvent,
            coroutineTestRule.testDispatcherProvider,
        )
    }

    @Test
    fun `when the screen is shown then the ready shown pixel is fired with the source`() = runTest {
        testee.onScreenShown()

        verify(syncPixels).fireAutoRestoreSettingsReadyShown(source = "sync_backup")
    }

    @Test
    fun `when the screen is shown then the restore offer step is recorded`() = runTest {
        testee.onScreenShown()

        verify(syncSetupWideEvent).onUnifiedRestoreOfferShown()
    }

    @Test
    fun `when resume is clicked and a payload exists then the resume result is set and the screen closes`() = runTest {
        whenever(syncAutoRestoreManager.retrieveRecoveryPayload()).thenReturn(restorePayload)

        testee.commands.test {
            testee.onResumeClicked()
            assertEquals("recovery-code", (awaitItem() as SetResumeResult).recoveryCode)
            verify(syncSetupWideEvent).onUnifiedSetupModeSelected(SetupMode.RECOVERY)
            assertIs<Close>(awaitItem())

            cancel()
        }

        verify(syncPixels).fireAutoRestoreSettingsRestoreTapped(source = "sync_backup")
        verify(syncSetupWideEvent).onSyncRestoreStarted()
    }

    @Test
    fun `when continue setup is clicked then the setup mode is kept`() = runTest {
        testee.commands.test {
            testee.onContinueSetupClicked()
            cancelAndIgnoreRemainingEvents()
        }

        verify(syncSetupWideEvent, never()).onUnifiedSetupModeSelected(any())
    }

    @Test
    fun `when resume is clicked and the payload is missing then an error is shown`() = runTest {
        whenever(syncAutoRestoreManager.retrieveRecoveryPayload()).thenReturn(null)

        testee.commands.test {
            testee.onResumeClicked()
            assertIs<ShowError>(awaitItem())

            cancel()
        }

        verify(syncSetupWideEvent, never()).onUnifiedSetupModeSelected(any())
    }

    @Test
    fun `when continue setup is clicked then the continue setup result is set and the screen closes`() = runTest {
        testee.commands.test {
            testee.onContinueSetupClicked()
            assertIs<SetContinueSetupResult>(awaitItem())
            assertIs<Close>(awaitItem())

            cancel()
        }

        verify(syncPixels).fireAutoRestoreSettingsSkipRestoreTapped(source = "sync_backup")
    }

    @Test
    fun `when close is clicked then the screen closes`() = runTest {
        testee.commands.test {
            testee.onCloseClicked()
            assertIs<Close>(awaitItem())

            cancel()
        }

        verify(syncPixels).fireAutoRestoreSettingsCancelled(source = "sync_backup")
    }

    @Test
    fun `when resume is clicked then the user is asked to authenticate`() = runTest {
        whenever(syncAutoRestoreManager.retrieveRecoveryPayload()).thenReturn(restorePayload)

        testee.commands.test {
            testee.onResumeClicked()
            skipItems(2)

            assertEquals(1, syncAuthenticator.requests.size)

            cancel()
        }
    }

    @Test
    fun `when continue setup is clicked then the user is asked to authenticate`() = runTest {
        testee.commands.test {
            testee.onContinueSetupClicked()
            skipItems(2)

            assertEquals(1, syncAuthenticator.requests.size)

            cancel()
        }
    }

    @Test
    fun `when the user is asked to authenticate then the session restore source is used`() = runTest {
        testee.commands.test {
            testee.onContinueSetupClicked()
            skipItems(2)

            assertEquals(listOf(AuthenticationSource.SESSION_RESTORE), syncAuthenticator.sources)

            cancel()
        }
    }

    @Test
    fun `when the user dismisses verification on resume then the restore does not start`() = runTest {
        syncAuthenticator.response = Response.Canceled.ByUser

        testee.commands.test {
            testee.onResumeClicked()
            expectNoEvents()

            cancel()
        }

        verify(syncSetupWideEvent, never()).onSyncRestoreStarted()
        verify(syncSetupWideEvent, never()).onUnifiedSetupModeSelected(any())
    }

    @Test
    fun `when the device locks during verification on resume then the restore does not start`() = runTest {
        syncAuthenticator.response = Response.Canceled.ByLifecycle

        testee.commands.test {
            testee.onResumeClicked()
            expectNoEvents()

            cancel()
        }

        verify(syncSetupWideEvent, never()).onSyncRestoreStarted()
        verify(syncSetupWideEvent, never()).onUnifiedSetupModeSelected(any())
    }

    @Test
    fun `when the device locks during verification on continue setup then the setup does not continue`() = runTest {
        syncAuthenticator.response = Response.Canceled.ByLifecycle

        testee.commands.test {
            testee.onContinueSetupClicked()
            expectNoEvents()

            cancel()
        }
    }

    @Test
    fun `when the user dismisses verification on continue setup then the setup does not continue`() = runTest {
        syncAuthenticator.response = Response.Canceled.ByUser

        testee.commands.test {
            testee.onContinueSetupClicked()
            expectNoEvents()

            cancel()
        }
    }

    @Test
    fun `when the user closes enrollment on continue setup then the setup does not continue`() = runTest {
        syncAuthenticator.response = Response.NotEnrolled

        testee.commands.test {
            testee.onContinueSetupClicked()
            expectNoEvents()

            cancel()
        }
    }

    @Test
    fun `when authentication fails on continue setup then an error is shown`() = runTest {
        syncAuthenticator.response = Response.Failed(FailureReason.HwUnavailable, "error")

        testee.commands.test {
            testee.onContinueSetupClicked()
            assertIs<ShowError>(awaitItem())

            cancel()
        }
    }

    @Test
    fun `when authentication is pending then another tap is ignored`() = runTest {
        syncAuthenticator.suspendResponse()

        testee.onContinueSetupClicked()
        testee.onResumeClicked()

        assertEquals(1, syncAuthenticator.requests.size)
    }

    @Test
    fun `when the user authenticates then the user auth success event is tracked`() = runTest {
        syncAuthenticator.response = Response.Allowed.UserVerified

        testee.commands.test {
            testee.onContinueSetupClicked()
            skipItems(2)

            verify(syncSetupWideEvent).onUserAuthSuccess()

            cancel()
        }
    }

    @Test
    fun `when the user is within the grace period then the user auth success event is tracked`() = runTest {
        syncAuthenticator.response = Response.Allowed.VerificationReused

        testee.commands.test {
            testee.onContinueSetupClicked()
            skipItems(2)

            verify(syncSetupWideEvent).onUserAuthSuccess()

            cancel()
        }
    }

    @Test
    fun `when the user dismisses verification then no auth outcome event is tracked`() = runTest {
        syncAuthenticator.response = Response.Canceled.ByUser

        testee.onContinueSetupClicked()

        verify(syncSetupWideEvent, never()).onUserAuthSuccess()
    }

    @Test
    fun `when authentication fails then no auth outcome event is tracked`() = runTest {
        syncAuthenticator.response = Response.Failed(FailureReason.HwUnavailable, "error")

        testee.commands.test {
            testee.onContinueSetupClicked()
            skipItems(1)

            verify(syncSetupWideEvent, never()).onUserAuthSuccess()

            cancel()
        }
    }

    @Test
    fun `when the device has no screen lock then the device auth not enrolled event is tracked`() = runTest {
        syncAuthenticator.events = listOf(Event.EnrollmentNeeded, Event.EnrollmentShown)
        syncAuthenticator.response = Response.NotEnrolled

        testee.onContinueSetupClicked()

        verify(syncSetupWideEvent).onDeviceAuthNotEnrolled()
    }

    @Test
    fun `when the enroll dialog is shown then the setup flow is not aborted`() = runTest {
        syncAuthenticator.events = listOf(Event.EnrollmentNeeded, Event.EnrollmentShown)
        syncAuthenticator.response = Response.NotEnrolled

        testee.onContinueSetupClicked()
    }
}

private inline fun <reified T> assertIs(value: Any?) {
    assertTrue("Expected ${T::class.simpleName} but was ${value?.let { it::class.simpleName }}", value is T)
}
