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

package com.duckduckgo.duckchat.impl.localmodels

import androidx.lifecycle.LifecycleOwner
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import com.duckduckgo.duckchat.impl.store.DuckChatDataStore
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.localmodels.api.LocalModel
import com.duckduckgo.localmodels.api.LocalModelError
import com.duckduckgo.localmodels.api.LocalModelState
import com.duckduckgo.localmodels.api.LocalModels
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class LocalModelsRefresherTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val duckChatFeature = FakeFeatureToggleFactory.create(DuckChatFeature::class.java)
    private val localModelState = MutableStateFlow<LocalModelState>(LocalModelState.Unsupported)
    private val localModels: LocalModels = mock { on { state } doReturn localModelState }
    private val duckChatDataStore: DuckChatDataStore = mock()
    private val lifecycleOwner: LifecycleOwner = mock()

    private val testee = LocalModelsRefresher(
        duckChatFeature = duckChatFeature,
        localModels = localModels,
        duckChatDataStore = duckChatDataStore,
        dispatcherProvider = coroutineRule.testDispatcherProvider,
        appCoroutineScope = coroutineRule.testScope,
    )

    @Test
    fun whenAppStartsWithLocalModelsOnThenLocalModelsAreRefreshed() = runTest {
        duckChatFeature.localModels().setRawStoredState(Toggle.State(enable = true))

        testee.onStart(lifecycleOwner)
        coroutineRule.testScope.testScheduler.advanceUntilIdle()

        verify(localModels).refresh()
    }

    @Test
    fun whenAppStartsWithLocalModelsOffThenLocalModelsAreNotRefreshed() = runTest {
        duckChatFeature.localModels().setRawStoredState(Toggle.State(enable = false))

        testee.onStart(lifecycleOwner)
        coroutineRule.testScope.testScheduler.advanceUntilIdle()

        verify(localModels, never()).refresh()
    }

    @Test
    fun whenAppStartsEnabledWithModelNotSetUpThenSetUpIsRetried() = runTest {
        duckChatFeature.localModels().setRawStoredState(Toggle.State(enable = true))
        whenever(duckChatDataStore.isOnDeviceAiEnabled()).thenReturn(true)
        localModelState.value = LocalModelState.NotSetUp()

        testee.onStart(lifecycleOwner)
        coroutineRule.testScope.testScheduler.advanceUntilIdle()

        verify(localModels).setUp()
    }

    @Test
    fun whenAppReturnsEnabledAfterAFailedSetupThenSetUpIsRetried() = runTest {
        duckChatFeature.localModels().setRawStoredState(Toggle.State(enable = true))
        whenever(duckChatDataStore.isOnDeviceAiEnabled()).thenReturn(true)
        localModelState.value = LocalModelState.NotSetUp(errorCode = LocalModelError.NETWORK)

        testee.onStart(lifecycleOwner)
        coroutineRule.testScope.testScheduler.advanceUntilIdle()

        verify(localModels).setUp()
    }

    @Test
    fun whenAppReturnsEnabledAfterADiskFullFailureThenSetUpIsNotRetried() = runTest {
        duckChatFeature.localModels().setRawStoredState(Toggle.State(enable = true))
        whenever(duckChatDataStore.isOnDeviceAiEnabled()).thenReturn(true)
        localModelState.value = LocalModelState.NotSetUp(errorCode = LocalModelError.DISK_FULL)

        testee.onStart(lifecycleOwner)
        coroutineRule.testScope.testScheduler.advanceUntilIdle()

        verify(localModels, never()).setUp()
    }

    @Test
    fun whenAppStartsEnabledWithModelReadyThenSetUpIsNotCalled() = runTest {
        duckChatFeature.localModels().setRawStoredState(Toggle.State(enable = true))
        whenever(duckChatDataStore.isOnDeviceAiEnabled()).thenReturn(true)
        localModelState.value = LocalModelState.Ready(LocalModel(id = "gemini-nano", name = "Gemini Nano"), tasks = emptySet())

        testee.onStart(lifecycleOwner)
        coroutineRule.testScope.testScheduler.advanceUntilIdle()

        verify(localModels, never()).setUp()
    }

    @Test
    fun whenAppStartsWithOnDeviceAiDisabledThenSetUpIsNotCalled() = runTest {
        duckChatFeature.localModels().setRawStoredState(Toggle.State(enable = true))
        whenever(duckChatDataStore.isOnDeviceAiEnabled()).thenReturn(false)
        localModelState.value = LocalModelState.NotSetUp()

        testee.onStart(lifecycleOwner)
        coroutineRule.testScope.testScheduler.advanceUntilIdle()

        verify(localModels, never()).setUp()
    }

    @Test
    fun whenAppStartsEnabledOnAnUnsupportedDeviceThenSetUpIsNotCalled() = runTest {
        duckChatFeature.localModels().setRawStoredState(Toggle.State(enable = true))
        whenever(duckChatDataStore.isOnDeviceAiEnabled()).thenReturn(true)

        testee.onStart(lifecycleOwner)
        coroutineRule.testScope.testScheduler.advanceUntilIdle()

        verify(localModels, never()).setUp()
    }
}
