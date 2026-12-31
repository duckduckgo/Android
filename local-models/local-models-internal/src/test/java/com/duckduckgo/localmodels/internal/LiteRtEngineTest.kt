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

package com.duckduckgo.localmodels.internal

import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.data.store.api.FakeSharedPreferencesProvider
import com.duckduckgo.localmodels.api.LocalModelError
import com.duckduckgo.localmodels.api.LocalModelRequest
import com.duckduckgo.localmodels.api.LocalModelRunEvent
import com.duckduckgo.localmodels.api.LocalModelState
import com.duckduckgo.localmodels.api.LocalModelTask
import com.duckduckgo.localmodels.api.LocalModelsConfig
import com.duckduckgo.localmodels.impl.LocalModelsSettingsStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class LiteRtEngineTest {

    private val settingsJson = MutableStateFlow<String?>("{}")
    private val config = object : LocalModelsConfig {
        override val settings = settingsJson
    }
    private val devSettings = LocalModelsDevSettings(FakeSharedPreferencesProvider())
    private val deviceMemory = FakeDeviceMemory()
    private val nativeLibrary = FakeLiteRtNativeLibrary()

    @Test
    fun whenEightGbArm64DeviceAndSettingsAllowLiteRtThenNotSetUp() = runTest(UnconfinedTestDispatcher()) {
        assertEquals(LocalModelState.NotSetUp(), testee().state.value)
    }

    @Test
    fun whenLocalModelsSettingsAreOffThenUnsupported() = runTest(UnconfinedTestDispatcher()) {
        settingsJson.value = null

        assertEquals(LocalModelState.Unsupported, testee().state.value)
    }

    @Test
    fun whenRuntimesListsLiteRtThenNotSetUp() = runTest(UnconfinedTestDispatcher()) {
        settingsJson.value = """{"runtimes":["aicore","litert"]}"""

        assertEquals(LocalModelState.NotSetUp(), testee().state.value)
    }

    @Test
    fun whenRuntimesLeaveOutLiteRtThenUnsupported() = runTest(UnconfinedTestDispatcher()) {
        settingsJson.value = """{"runtimes":["aicore"]}"""

        assertEquals(LocalModelState.Unsupported, testee().state.value)
    }

    @Test
    fun whenRemoteSettingsChangeThenStateFollows() = runTest(UnconfinedTestDispatcher()) {
        val testee = testee()

        settingsJson.value = """{"runtimes":[]}"""
        assertEquals(LocalModelState.Unsupported, testee.state.value)

        settingsJson.value = "{}"
        assertEquals(LocalModelState.NotSetUp(), testee.state.value)
    }

    @Test
    fun whenDeviceHasNoArm64AbiThenUnsupported() = runTest(UnconfinedTestDispatcher()) {
        deviceMemory.supportedAbis = listOf("armeabi-v7a", "armeabi")

        assertEquals(LocalModelState.Unsupported, testee().state.value)
    }

    @Test
    fun whenDeviceIsLowRamThenUnsupported() = runTest(UnconfinedTestDispatcher()) {
        deviceMemory.isLowRamDevice = true

        assertEquals(LocalModelState.Unsupported, testee().state.value)
    }

    @Test
    fun whenRamIsBelowNinetyPercentOfTheFloorThenUnsupported() = runTest(UnconfinedTestDispatcher()) {
        deviceMemory.totalBytes = gib(7.19)

        assertEquals(LocalModelState.Unsupported, testee().state.value)
    }

    @Test
    fun whenRamIsAtNinetyPercentOfTheFloorThenNotSetUp() = runTest(UnconfinedTestDispatcher()) {
        deviceMemory.totalBytes = gib(7.2)

        assertEquals(LocalModelState.NotSetUp(), testee().state.value)
    }

    @Test
    fun whenRemoteRamFloorIsAboveDeviceRamThenUnsupported() = runTest(UnconfinedTestDispatcher()) {
        settingsJson.value = """{"minRamGb":12}"""

        assertEquals(LocalModelState.Unsupported, testee().state.value)
    }

    @Test
    fun whenDevRamFloorOverrideIsSetThenItReplacesTheRemoteFloor() = runTest(UnconfinedTestDispatcher()) {
        settingsJson.value = """{"minRamGb":12}"""
        val testee = testee()

        devSettings.setMinRamGbOverride(6)
        assertEquals(LocalModelState.NotSetUp(), testee.state.value)

        settingsJson.value = """{"minRamGb":4}"""
        devSettings.setMinRamGbOverride(12)
        assertEquals(LocalModelState.Unsupported, testee.state.value)
    }

    @Test
    fun whenDeviceChecksAreSkippedThenIneligibleDeviceIsNotSetUp() = runTest(UnconfinedTestDispatcher()) {
        deviceMemory.supportedAbis = listOf("x86")
        deviceMemory.isLowRamDevice = true
        deviceMemory.totalBytes = gib(2.0)
        val testee = testee()

        devSettings.setForceLiteRtEligible(true)

        assertEquals(LocalModelState.NotSetUp(), testee.state.value)
    }

    @Test
    fun whenDeviceChecksAreSkippedThenRemoteSettingsStillApply() = runTest(UnconfinedTestDispatcher()) {
        devSettings.setForceLiteRtEligible(true)
        settingsJson.value = """{"runtimes":["aicore"]}"""

        assertEquals(LocalModelState.Unsupported, testee().state.value)
    }

    @Test
    fun whenNativeLibraryFailsToLoadThenUnsupported() = runTest(UnconfinedTestDispatcher()) {
        nativeLibrary.loads = false

        assertEquals(LocalModelState.Unsupported, testee().state.value)
    }

    @Test
    fun whenDeviceIsIneligibleThenNativeLibraryIsNotLoaded() = runTest(UnconfinedTestDispatcher()) {
        deviceMemory.isLowRamDevice = true

        testee()

        assertEquals(0, nativeLibrary.loadCount)
    }

    @Test
    fun whenRunThenFailsWithModelUnavailable() = runTest(UnconfinedTestDispatcher()) {
        val request = LocalModelRequest(LocalModelTask.SUMMARIZE, action = "summarize-page", instruction = "Summarize.", content = "Page")

        val events = testee().run(request).toList()

        assertEquals(listOf(LocalModelRunEvent.Failed(LocalModelError.MODEL_UNAVAILABLE)), events)
    }

    private fun TestScope.testee(): LiteRtEngine {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        return LiteRtEngine(
            settingsStore = LocalModelsSettingsStore(config, backgroundScope),
            devSettings = devSettings,
            deviceMemory = deviceMemory,
            nativeLibrary = nativeLibrary,
            appCoroutineScope = backgroundScope,
            dispatcherProvider = object : DispatcherProvider {
                override fun io(): CoroutineDispatcher = dispatcher
            },
        )
    }

    private fun gib(value: Double): Long = (value * 1024 * 1024 * 1024).toLong()

    private class FakeDeviceMemory : DeviceMemory {
        // Pixel 6 (8 GB) MemTotal.
        override var totalBytes: Long = 7_787_844L * 1024
        override var isLowRamDevice: Boolean = false
        override var supportedAbis: List<String> = listOf("arm64-v8a", "armeabi-v7a", "armeabi")
    }

    private class FakeLiteRtNativeLibrary : LiteRtNativeLibrary {
        var loads = true
        var loadCount = 0

        override fun load(): Boolean {
            loadCount++
            return loads
        }
    }
}
