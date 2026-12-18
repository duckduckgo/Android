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
import com.duckduckgo.duckchat.impl.responseready.ResponseReadyNotificationsUserSettings.State
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.sync.api.DeviceSyncState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class ResponseReadyNotificationsUserSettingsImplTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule(StandardTestDispatcher())

    private val feature = FakeFeatureToggleFactory.create(DuckChatFeature::class.java)
    private val repository = FakeRepository()
    private val deviceSyncState: DeviceSyncState = mock()
    private val permission: ResponseReadyNotificationPermission = mock()
    private val permissionBroker: ResponseNotificationsPermissionBroker = mock()

    private val testee by lazy {
        ResponseReadyNotificationsUserSettingsImpl(
            duckChatFeature = lazy { feature },
            duckChatFeatureRepository = repository.mock,
            deviceSyncState = deviceSyncState,
            permission = permission,
            permissionBroker = permissionBroker,
            dispatchers = coroutineRule.testDispatcherProvider,
            appCoroutineScope = coroutineRule.testScope,
        )
    }

    private val state: State
        get() {
            testee
            coroutineRule.testScope.advanceUntilIdle()
            return testee.state.value
        }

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
    }

    // --- Availability ---

    @Test
    fun `when every gate is on then offered`() = runTest {
        assertEquals(State.OFF, state)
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
    fun `when user disabled Duck ai then unavailable`() = assertUnavailableWhen { repository.duckChatUserEnabled.value = false }

    @Test
    fun `when Duck ai sync feature off then unavailable`() = assertUnavailableWhen {
        whenever(deviceSyncState.isDuckChatSyncFeatureEnabled()).thenReturn(false)
    }

    @Test
    fun `when Chat History off then it needs Chat History`() = runTest {
        repository.historyEnabled.value = false

        assertEquals(State.NEEDS_CHAT_HISTORY, state)
    }

    @Test
    fun `when a stored config turns a flag off then hidden`() = runTest {
        assertEquals(State.OFF, state)
        feature.responseReadyNotifications().setRawStoredState(Toggle.State(enable = false))

        testee.onPrivacyConfigPersisted()

        assertEquals(State.HIDDEN, state)
    }

    @Test
    fun `when the user turns Duck ai off then hidden`() = runTest {
        assertEquals(State.OFF, state)

        repository.duckChatUserEnabled.value = false

        assertEquals(State.HIDDEN, state)
    }

    // --- Shown value ---

    @Test
    fun `when stored on and can post then enabled`() = runTest {
        repository.userEnabled = true

        assertEquals(State.ON, state)
    }

    @Test
    fun `when stored on and cannot post then not enabled`() = runTest {
        repository.userEnabled = true
        whenever(permission.canPost()).thenReturn(false)

        assertEquals(State.OFF, state)
    }

    @Test
    fun `when stored off and can post then not enabled`() = runTest {
        assertEquals(State.OFF, state)
    }

    @Test
    fun `when the app opens then a change in system settings shows up`() = runTest {
        repository.userEnabled = true
        whenever(permission.canPost()).thenReturn(false)
        assertEquals(State.OFF, state)
        whenever(permission.canPost()).thenReturn(true)

        testee.onOpen(isFreshLaunch = false)

        assertEquals(State.ON, state)
    }

    // --- Writes ---

    @Test
    fun `when turned on and can post then stored on without asking`() = runTest {
        assertTrue(testee.tryEnable())
        assertTrue(repository.userEnabled)
        assertEquals(State.ON, state)
        verify(permissionBroker, never()).runPermissionFlow()
    }

    @Test
    fun `when turned on and the user allows notifications then stored on`() = runTest {
        // The app can't post before the flow and can after it.
        whenever(permission.canPost()).thenReturn(false, true)

        assertTrue(testee.tryEnable())
        assertTrue(repository.userEnabled)
    }

    @Test
    fun `when turned on and the user denies notifications then stays off`() = runTest {
        whenever(permission.canPost()).thenReturn(false)

        assertFalse(testee.tryEnable())
        assertFalse(repository.userEnabled)
        verify(permissionBroker).runPermissionFlow()
    }

    @Test
    fun `when Chat History turns off during the permission flow then it stays off`() = runTest {
        whenever(permission.canPost()).thenReturn(false, true)
        whenever(permissionBroker.runPermissionFlow()).doSuspendableAnswer {
            repository.historyEnabled.value = false
            yield()
        }

        assertFalse(testee.tryEnable())
        assertFalse(repository.userEnabled)
    }

    @Test
    fun `when turned on before the observed Chat History value loads then stored on`() = runTest {
        repository.historyEnabled.value = false
        whenever(repository.mock.isAIChatHistoryEnabled()).thenReturn(true)

        testee.tryEnable()

        assertTrue(repository.userEnabled)
    }

    @Test
    fun `when turned off then stored off`() = runTest {
        repository.userEnabled = true
        assertEquals(State.ON, state)

        testee.disable()

        assertFalse(repository.userEnabled)
        assertEquals(State.OFF, state)
    }

    // --- Chat History ---

    @Test
    fun `when Chat History turns off then the setting turns off`() = runTest {
        repository.userEnabled = true
        assertEquals(State.ON, state)

        repository.historyEnabled.value = false
        advanceUntilIdle()

        assertFalse(repository.userEnabled)
        assertEquals(State.NEEDS_CHAT_HISTORY, state)
    }

    @Test
    fun `when Chat History comes back on then the setting stays off`() = runTest {
        repository.userEnabled = true
        assertEquals(State.ON, state)
        repository.historyEnabled.value = false
        advanceUntilIdle()

        repository.historyEnabled.value = true

        assertEquals(State.OFF, state)
    }

    @Test
    fun `when the first Chat History value is a placeholder off then the stored setting is kept`() = runTest {
        repository.userEnabled = true
        repository.historyEnabled.value = false
        assertEquals(State.NEEDS_CHAT_HISTORY, state)

        repository.historyEnabled.value = true

        assertEquals(State.ON, state)
        assertTrue(repository.userEnabled)
    }

    private fun assertUnavailableWhen(setup: suspend () -> Unit) = runTest {
        setup()

        assertEquals(State.HIDDEN, state)
    }

    private class FakeRepository {
        var userEnabled = false
        val duckChatUserEnabled = MutableStateFlow(true)
        val historyEnabled = MutableStateFlow(true)

        val mock: DuckChatFeatureRepository = mock {
            onBlocking { isResponseNotificationsUserEnabled() }.thenAnswer { userEnabled }
            onBlocking { setResponseNotificationsUserEnabled(any()) }.thenAnswer {
                userEnabled = it.arguments[0] as Boolean
                Unit
            }
            onBlocking { isDuckChatUserEnabled() }.thenAnswer { duckChatUserEnabled.value }
            onBlocking { isAIChatHistoryEnabled() }.thenAnswer { historyEnabled.value }
            on { observeDuckChatUserEnabled() } doReturn duckChatUserEnabled
            on { observeAIChatHistoryEnabled() } doReturn historyEnabled
        }
    }
}
