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

package com.duckduckgo.sync.impl.ui.pairing.recover

import app.cash.turbine.test
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.FailureReason
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Response
import com.duckduckgo.sync.impl.auth.FakeSyncAuthenticator
import com.duckduckgo.sync.impl.auth.FakeSyncAuthenticators
import com.duckduckgo.sync.impl.pixels.SyncPixels
import com.duckduckgo.sync.impl.ui.pairing.recover.RecoverSyncedDataViewModel.Command.ReadSyncCode
import com.duckduckgo.sync.impl.ui.pairing.recover.RecoverSyncedDataViewModel.Command.ShowAuthError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify

class RecoverSyncedDataViewModelTest {

    @get:Rule
    val coroutineTestRule: CoroutineTestRule = CoroutineTestRule()

    private val syncAuthenticator = FakeSyncAuthenticator()
    private val syncAuthenticators = FakeSyncAuthenticators(syncAuthenticator)
    private val syncPixels = mock<SyncPixels>()

    private fun createTestee(isAuthRequired: Boolean = true) = RecoverSyncedDataViewModel(
        isAuthRequired = isAuthRequired,
        syncAuthenticators = syncAuthenticators,
        syncPixels = syncPixels,
    )

    @Test
    fun `when the user taps recover then the recover confirmed pixel is fired`() = runTest {
        val testee = createTestee()

        testee.commands.test {
            testee.onRecoverDataClicked()
            skipItems(1)

            verify(syncPixels).fireRecoverSyncDataConfirmed()

            cancel()
        }
    }

    @Test
    fun `when auth is not required then the sync code is read`() = runTest {
        val testee = createTestee(isAuthRequired = false)

        testee.commands.test {
            testee.onRecoverDataClicked()
            assertEquals(ReadSyncCode, awaitItem())

            cancel()
        }
    }

    @Test
    fun `when auth is not required then the user is not asked to authenticate`() = runTest {
        val testee = createTestee(isAuthRequired = false)

        testee.commands.test {
            testee.onRecoverDataClicked()
            skipItems(1)

            assertTrue(syncAuthenticator.requests.isEmpty())

            cancel()
        }
    }

    @Test
    fun `when auth is required then the user is asked to authenticate`() = runTest {
        val testee = createTestee()

        testee.commands.test {
            testee.onRecoverDataClicked()
            skipItems(1)

            assertEquals(1, syncAuthenticator.requests.size)

            cancel()
        }
    }

    @Test
    fun `when the user authenticates then the sync code is read`() = runTest {
        syncAuthenticator.response = Response.Allowed.UserVerified
        val testee = createTestee()

        testee.commands.test {
            testee.onRecoverDataClicked()
            assertEquals(ReadSyncCode, awaitItem())

            cancel()
        }
    }

    @Test
    fun `when the user is within the grace period then the sync code is read`() = runTest {
        syncAuthenticator.response = Response.Allowed.VerificationReused
        val testee = createTestee()

        testee.commands.test {
            testee.onRecoverDataClicked()
            assertEquals(ReadSyncCode, awaitItem())

            cancel()
        }
    }

    @Test
    fun `when the user dismisses verification then nothing happens`() = runTest {
        syncAuthenticator.response = Response.Canceled.ByUser
        val testee = createTestee()

        testee.commands.test {
            testee.onRecoverDataClicked()
            expectNoEvents()

            cancel()
        }
    }

    @Test
    fun `when the device locks during verification then nothing happens`() = runTest {
        syncAuthenticator.response = Response.Canceled.ByLifecycle
        val testee = createTestee()

        testee.commands.test {
            testee.onRecoverDataClicked()
            expectNoEvents()

            cancel()
        }
    }

    @Test
    fun `when the user closes enrollment then nothing happens`() = runTest {
        syncAuthenticator.response = Response.NotEnrolled
        val testee = createTestee()

        testee.commands.test {
            testee.onRecoverDataClicked()
            expectNoEvents()

            cancel()
        }
    }

    @Test
    fun `when authentication fails then an auth error is shown`() = runTest {
        syncAuthenticator.response = Response.Failed(FailureReason.HwUnavailable, "error")
        val testee = createTestee()

        testee.commands.test {
            testee.onRecoverDataClicked()
            assertEquals(ShowAuthError, awaitItem())

            cancel()
        }
    }
}
