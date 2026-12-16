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

package com.duckduckgo.duckchat.impl.responseready

import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import com.duckduckgo.duckchat.impl.repository.DuckChatFeatureRepository
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.sync.api.DeviceSyncState
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class ResponseReadyNotificationsUserSettingsImplTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val feature = FakeFeatureToggleFactory.create(DuckChatFeature::class.java)
    private val repository = FakeRepository()
    private val deviceSyncState: DeviceSyncState = mock()
    private val permission: ResponseReadyNotificationPermission = mock()
    private val notifier: DuckAiResponseReadyNotifier = mock()
    private val permissionBroker: ResponseNotificationsPermissionBroker = mock()

    private lateinit var testee: ResponseReadyNotificationsUserSettingsImpl

    @Before
    fun setUp() = runTest {
        feature.self().setRawStoredState(Toggle.State(enable = true))
        feature.nativeChatInput().setRawStoredState(Toggle.State(enable = true))
        feature.nativeDuckAiSidebar().setRawStoredState(Toggle.State(enable = true))
        feature.useNativeStorageChatData().setRawStoredState(Toggle.State(enable = true))
        feature.duckAiNativeStorage().setRawStoredState(Toggle.State(enable = true))
        feature.responseReadyNotifications().setRawStoredState(Toggle.State(enable = true))
        whenever(deviceSyncState.isDuckChatSyncFeatureEnabled()).thenReturn(true)
        whenever(permission.canPost()).thenReturn(true)
        testee = ResponseReadyNotificationsUserSettingsImpl(
            duckChatFeature = lazy { feature },
            duckChatFeatureRepository = repository.mock,
            deviceSyncState = deviceSyncState,
            permission = permission,
            permissionBroker = permissionBroker,
            notifier = notifier,
            dispatchers = coroutineRule.testDispatcherProvider,
            appCoroutineScope = coroutineRule.testScope,
        )
    }

    // --- Availability ---

    @Test
    fun `when every gate is on then available`() = runTest {
        assertTrue(testee.isAvailable())
    }

    @Test
    fun `when Duck ai feature off then unavailable`() = assertUnavailableWhen { feature.self().setRawStoredState(Toggle.State(enable = false)) }

    @Test
    fun `when native input off then unavailable`() = assertUnavailableWhen {
        feature.nativeChatInput().setRawStoredState(Toggle.State(enable = false))
    }

    @Test
    fun `when native sidebar off then unavailable`() = assertUnavailableWhen {
        feature.nativeDuckAiSidebar().setRawStoredState(Toggle.State(enable = false))
    }

    @Test
    fun `when native storage chat data off then unavailable`() = assertUnavailableWhen {
        feature.useNativeStorageChatData().setRawStoredState(Toggle.State(enable = false))
    }

    @Test
    fun `when native storage off then unavailable`() = assertUnavailableWhen {
        feature.duckAiNativeStorage().setRawStoredState(Toggle.State(enable = false))
    }

    @Test
    fun `when response-ready flag off then unavailable`() = assertUnavailableWhen {
        feature.responseReadyNotifications().setRawStoredState(Toggle.State(enable = false))
    }

    @Test
    fun `when user disabled Duck ai then unavailable`() = assertUnavailableWhen { repository.duckChatUserEnabled = false }

    @Test
    fun `when Duck ai sync feature off then unavailable`() = assertUnavailableWhen {
        whenever(deviceSyncState.isDuckChatSyncFeatureEnabled()).thenReturn(false)
    }

    @Test
    fun `when Chat History off then still available`() = runTest {
        repository.historyEnabled = false

        assertTrue(testee.isAvailable())
    }

    // --- Shown value ---

    @Test
    fun `when stored on and can post then enabled`() = runTest {
        repository.userEnabled = true

        assertTrue(testee.isEnabled())
        assertTrue(testee.enabled.value)
    }

    @Test
    fun `when stored on and cannot post then not enabled`() = runTest {
        repository.userEnabled = true
        whenever(permission.canPost()).thenReturn(false)

        assertFalse(testee.isEnabled())
        assertFalse(testee.enabled.value)
    }

    @Test
    fun `when stored off and can post then not enabled`() = runTest {
        assertFalse(testee.isEnabled())
    }

    @Test
    fun `when the app opens then the cached value is refreshed`() = runTest {
        repository.userEnabled = true
        whenever(permission.canPost()).thenReturn(false)
        testee.isEnabled()
        whenever(permission.canPost()).thenReturn(true)

        testee.onOpen(isFreshLaunch = false)

        assertTrue(testee.enabled.value)
    }

    // --- Writes ---

    @Test
    fun `when turned on and can post then stored on without asking`() = runTest {
        assertTrue(testee.setEnabled(true))
        assertTrue(repository.userEnabled)
        assertTrue(testee.enabled.value)
        verify(permissionBroker, never()).runPermissionFlow()
    }

    @Test
    fun `when turned on and the user allows notifications then stored on`() = runTest {
        // The app can't post before the flow and can after it.
        whenever(permission.canPost()).thenReturn(false, true)

        assertTrue(testee.setEnabled(true))
        assertTrue(repository.userEnabled)
    }

    @Test
    fun `when turned on and the user denies notifications then stays off`() = runTest {
        whenever(permission.canPost()).thenReturn(false)

        assertFalse(testee.setEnabled(true))
        assertFalse(repository.userEnabled)
        verify(permissionBroker).runPermissionFlow()
    }

    @Test
    fun `when turned off while turning on waits for the permission flow then it stays off`() = runTest {
        whenever(permission.canPost()).thenReturn(false, true)
        whenever(permissionBroker.runPermissionFlow()).doSuspendableAnswer {
            testee.setEnabled(false)
            Unit
        }

        assertFalse(testee.setEnabled(true))
        assertFalse(repository.userEnabled)
    }

    @Test
    fun `when turned off then stored off and every notification is removed`() = runTest {
        repository.userEnabled = true
        testee.isEnabled()

        assertFalse(testee.setEnabled(false))
        assertFalse(repository.userEnabled)
        assertFalse(testee.enabled.value)
        verify(notifier).cancelAll(browserMode = null)
    }

    @Test
    fun `when turned on then no notification is removed`() = runTest {
        testee.setEnabled(true)

        verify(notifier, never()).cancelAll(any())
    }

    private fun assertUnavailableWhen(setup: suspend () -> Unit) = runTest {
        setup()

        assertEquals(false, testee.isAvailable())
    }

    private class FakeRepository {
        var userEnabled = false
        var duckChatUserEnabled = true
        var historyEnabled = true

        val mock: DuckChatFeatureRepository = mock {
            onBlocking { isResponseNotificationsUserEnabled() }.thenAnswer { userEnabled }
            onBlocking { setResponseNotificationsUserEnabled(any()) }.thenAnswer {
                userEnabled = it.arguments[0] as Boolean
                Unit
            }
            onBlocking { isDuckChatUserEnabled() }.thenAnswer { duckChatUserEnabled }
            onBlocking { isAIChatHistoryEnabled() }.thenAnswer { historyEnabled }
        }
    }
}
