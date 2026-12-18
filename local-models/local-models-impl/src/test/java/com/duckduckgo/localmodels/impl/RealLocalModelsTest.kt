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

package com.duckduckgo.localmodels.impl

import com.duckduckgo.common.utils.plugins.PluginPoint
import com.duckduckgo.localmodels.api.LocalModel
import com.duckduckgo.localmodels.api.LocalModelError
import com.duckduckgo.localmodels.api.LocalModelRequest
import com.duckduckgo.localmodels.api.LocalModelRunEvent
import com.duckduckgo.localmodels.api.LocalModelRunMetrics
import com.duckduckgo.localmodels.api.LocalModelState
import com.duckduckgo.localmodels.api.LocalModelTask
import com.duckduckgo.localmodels.api.LocalModelsConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RealLocalModelsTest {

    private val ready = LocalModelState.Ready(LocalModel(id = "model", name = "Model"), setOf(LocalModelTask.SUMMARIZE))
    private val request = LocalModelRequest(LocalModelTask.SUMMARIZE, action = null, instruction = "Summarize", content = "text")

    private val aiCore = FakeLocalModelEngine("aicore")
    private val liteRt = FakeLocalModelEngine("litert")
    private val engineOverride = FakeLocalModelEngineOverride()
    private val config = object : LocalModelsConfig {
        override val settings = MutableStateFlow<String?>("{}")
    }

    @Test
    fun whenNoEnginesThenStateIsUnsupported() = runTest(UnconfinedTestDispatcher()) {
        val testee = testee(backgroundScope)

        assertEquals(LocalModelState.Unsupported, testee.state.value)
    }

    @Test
    fun whenNoEnginesThenRunFailsWithModelUnavailable() = runTest(UnconfinedTestDispatcher()) {
        val testee = testee(backgroundScope)

        assertEquals(listOf(LocalModelRunEvent.Failed(LocalModelError.MODEL_UNAVAILABLE)), testee.run(request).toList())
    }

    @Test
    fun whenRefreshedThenEveryEngineChecksTheDevice() = runTest(UnconfinedTestDispatcher()) {
        val testee = testee(backgroundScope, aiCore, liteRt)

        testee.refresh()

        assertEquals(1, aiCore.refreshCalls)
        assertEquals(1, liteRt.refreshCalls)
    }

    @Test
    fun whenAiCoreReadyThenAiCoreIsSelected() = runTest(UnconfinedTestDispatcher()) {
        aiCore.state.value = ready
        liteRt.state.value = LocalModelState.NotSetUp()
        val testee = testee(backgroundScope, aiCore, liteRt)

        testee.setUp()

        assertEquals(ready, testee.state.value)
        assertEquals(1, aiCore.setUpCalls)
        assertEquals(0, liteRt.setUpCalls)
    }

    @Test
    fun whenAiCoreNotSetUpThenAiCoreIsSelected() = runTest(UnconfinedTestDispatcher()) {
        aiCore.state.value = LocalModelState.NotSetUp()
        liteRt.state.value = ready
        val testee = testee(backgroundScope, aiCore, liteRt)

        assertEquals(LocalModelState.NotSetUp(), testee.state.value)
    }

    @Test
    fun whenAiCoreUnsupportedAndLiteRtReadyThenLiteRtIsSelected() = runTest(UnconfinedTestDispatcher()) {
        liteRt.state.value = ready
        val testee = testee(backgroundScope, aiCore, liteRt)

        testee.remove()

        assertEquals(ready, testee.state.value)
        assertEquals(0, aiCore.removeCalls)
        assertEquals(1, liteRt.removeCalls)
    }

    @Test
    fun whenAllEnginesUnsupportedThenStateIsUnsupportedAndCallsAreIgnored() = runTest(UnconfinedTestDispatcher()) {
        val testee = testee(backgroundScope, aiCore, liteRt)

        testee.setUp()
        testee.remove()

        assertEquals(LocalModelState.Unsupported, testee.state.value)
        assertEquals(listOf(LocalModelRunEvent.Failed(LocalModelError.MODEL_UNAVAILABLE)), testee.run(request).toList())
        assertEquals(0, aiCore.setUpCalls + aiCore.removeCalls + liteRt.setUpCalls + liteRt.removeCalls)
    }

    @Test
    fun whenAiCoreBecomesUnsupportedThenSelectionSwitchesToLiteRt() = runTest(UnconfinedTestDispatcher()) {
        aiCore.state.value = ready
        liteRt.state.value = LocalModelState.NotSetUp()
        val testee = testee(backgroundScope, aiCore, liteRt)

        aiCore.state.value = LocalModelState.Unsupported
        testee.setUp()

        assertEquals(LocalModelState.NotSetUp(), testee.state.value)
        assertEquals(0, aiCore.setUpCalls)
        assertEquals(1, liteRt.setUpCalls)
    }

    @Test
    fun whenSelectedEngineStateChangesThenStateFollowsIt() = runTest(UnconfinedTestDispatcher()) {
        aiCore.state.value = LocalModelState.NotSetUp()
        val testee = testee(backgroundScope, aiCore, liteRt)

        aiCore.state.value = LocalModelState.Downloading

        assertEquals(LocalModelState.Downloading, testee.state.value)
    }

    @Test
    fun whenRunThenEventsComeFromSelectedEngine() = runTest(UnconfinedTestDispatcher()) {
        aiCore.state.value = ready
        val testee = testee(backgroundScope, aiCore, liteRt)
        aiCore.gate.complete(Unit)

        assertEquals(listOf(CHUNK, COMPLETED), testee.run(request).toList())
        assertEquals(1, aiCore.runsStarted)
        assertEquals(0, liteRt.runsStarted)
    }

    @Test
    fun whenSecondRunStartsThenItWaitsForTheFirst() = runTest(UnconfinedTestDispatcher()) {
        aiCore.state.value = ready
        val testee = testee(backgroundScope, aiCore)
        val first = mutableListOf<LocalModelRunEvent>()
        val second = mutableListOf<LocalModelRunEvent>()

        launch { testee.run(request).collect { first.add(it) } }
        launch { testee.run(request).collect { second.add(it) } }

        assertEquals(listOf(CHUNK), first)
        assertTrue(second.isEmpty())
        assertEquals(1, aiCore.runsStarted)

        aiCore.gate.complete(Unit)

        assertEquals(listOf(CHUNK, COMPLETED), first)
        assertEquals(listOf(CHUNK, COMPLETED), second)
        assertEquals(2, aiCore.runsStarted)
    }

    @Test
    fun whenFirstRunIsCancelledThenSecondRunStarts() = runTest(UnconfinedTestDispatcher()) {
        aiCore.state.value = ready
        val testee = testee(backgroundScope, aiCore)
        val second = mutableListOf<LocalModelRunEvent>()

        val firstJob = launch { testee.run(request).collect {} }
        val secondJob = launch { testee.run(request).collect { second.add(it) } }
        assertTrue(second.isEmpty())

        firstJob.cancel()

        assertEquals(listOf(CHUNK), second)
        assertEquals(2, aiCore.runsStarted)
        secondJob.cancel()
    }

    @Test
    fun whenAiCoreForcedWhileUnsupportedThenStateIsUnsupported() = runTest(UnconfinedTestDispatcher()) {
        liteRt.state.value = ready
        engineOverride.forcedId.value = "aicore"
        val testee = testee(backgroundScope, aiCore, liteRt)

        testee.setUp()

        assertEquals(LocalModelState.Unsupported, testee.state.value)
        assertEquals(0, liteRt.setUpCalls)
    }

    @Test
    fun whenLiteRtForcedThenItIsSelectedOverAiCore() = runTest(UnconfinedTestDispatcher()) {
        aiCore.state.value = ready
        liteRt.state.value = LocalModelState.NotSetUp()
        engineOverride.forcedId.value = "litert"
        val testee = testee(backgroundScope, aiCore, liteRt)

        testee.setUp()

        assertEquals(LocalModelState.NotSetUp(), testee.state.value)
        assertEquals(0, aiCore.setUpCalls)
        assertEquals(1, liteRt.setUpCalls)
    }

    @Test
    fun whenNoneForcedThenStateIsUnsupportedAndRunFails() = runTest(UnconfinedTestDispatcher()) {
        aiCore.state.value = ready
        engineOverride.forcedId.value = LocalModelEngineOverride.NONE_ID
        val testee = testee(backgroundScope, aiCore, liteRt)

        assertEquals(LocalModelState.Unsupported, testee.state.value)
        assertEquals(listOf(LocalModelRunEvent.Failed(LocalModelError.MODEL_UNAVAILABLE)), testee.run(request).toList())
        assertEquals(0, aiCore.runsStarted)
    }

    @Test
    fun whenOverrideClearedThenDefaultSelectionIsRestored() = runTest(UnconfinedTestDispatcher()) {
        aiCore.state.value = ready
        engineOverride.forcedId.value = LocalModelEngineOverride.NONE_ID
        val testee = testee(backgroundScope, aiCore, liteRt)

        engineOverride.forcedId.value = null

        assertEquals(ready, testee.state.value)
    }

    @Test
    fun whenRuntimesExcludeLiteRtThenLiteRtIsSkipped() = runTest(UnconfinedTestDispatcher()) {
        liteRt.state.value = ready
        config.settings.value = """{"runtimes":["aicore"]}"""
        val testee = testee(backgroundScope, aiCore, liteRt)

        testee.setUp()

        assertEquals(LocalModelState.Unsupported, testee.state.value)
        assertEquals(0, liteRt.setUpCalls)
    }

    @Test
    fun whenRuntimesExcludeReadyAiCoreThenLiteRtIsSelected() = runTest(UnconfinedTestDispatcher()) {
        aiCore.state.value = ready
        liteRt.state.value = ready
        config.settings.value = """{"runtimes":["litert"]}"""
        val testee = testee(backgroundScope, aiCore, liteRt)

        testee.setUp()

        assertEquals(0, aiCore.setUpCalls)
        assertEquals(1, liteRt.setUpCalls)
    }

    @Test
    fun whenRuntimesEmptyThenStateIsUnsupported() = runTest(UnconfinedTestDispatcher()) {
        aiCore.state.value = ready
        liteRt.state.value = ready
        config.settings.value = """{"runtimes":[]}"""
        val testee = testee(backgroundScope, aiCore, liteRt)

        assertEquals(LocalModelState.Unsupported, testee.state.value)
        assertEquals(listOf(LocalModelRunEvent.Failed(LocalModelError.MODEL_UNAVAILABLE)), testee.run(request).toList())
    }

    @Test
    fun whenRuntimesListUnknownIdsThenTheyAreIgnored() = runTest(UnconfinedTestDispatcher()) {
        liteRt.state.value = ready
        config.settings.value = """{"runtimes":["llamacpp","litert"]}"""
        val testee = testee(backgroundScope, aiCore, liteRt)

        assertEquals(ready, testee.state.value)
    }

    @Test
    fun whenForcedEngineNotInRuntimesThenStateIsUnsupported() = runTest(UnconfinedTestDispatcher()) {
        aiCore.state.value = ready
        liteRt.state.value = ready
        engineOverride.forcedId.value = "litert"
        config.settings.value = """{"runtimes":["aicore"]}"""
        val testee = testee(backgroundScope, aiCore, liteRt)

        assertEquals(LocalModelState.Unsupported, testee.state.value)
    }

    @Test
    fun whenFeatureOffThenStateIsUnsupportedAndRunFails() = runTest(UnconfinedTestDispatcher()) {
        aiCore.state.value = ready
        liteRt.state.value = ready
        config.settings.value = null
        val testee = testee(backgroundScope, aiCore, liteRt)

        assertEquals(LocalModelState.Unsupported, testee.state.value)
        assertEquals(listOf(LocalModelRunEvent.Failed(LocalModelError.MODEL_UNAVAILABLE)), testee.run(request).toList())
    }

    @Test
    fun whenFeatureOffThenForcedEngineIsNotSelected() = runTest(UnconfinedTestDispatcher()) {
        liteRt.state.value = ready
        engineOverride.forcedId.value = "litert"
        config.settings.value = null
        val testee = testee(backgroundScope, aiCore, liteRt)

        assertEquals(LocalModelState.Unsupported, testee.state.value)
    }

    @Test
    fun whenFeatureTurnedOffThenSelectionStops() = runTest(UnconfinedTestDispatcher()) {
        liteRt.state.value = ready
        val testee = testee(backgroundScope, aiCore, liteRt)
        assertEquals(ready, testee.state.value)

        config.settings.value = null

        assertEquals(LocalModelState.Unsupported, testee.state.value)
    }

    @Test
    fun whenConfigNotReadYetThenNoEngineIsSelected() = runTest(UnconfinedTestDispatcher()) {
        liteRt.state.value = ready
        val unread = object : LocalModelsConfig {
            override val settings = MutableSharedFlow<String?>()
        }
        val testee = testee(backgroundScope, aiCore, liteRt, config = unread)

        assertEquals(LocalModelState.Unsupported, testee.state.value)

        unread.settings.emit("{}")

        assertEquals(ready, testee.state.value)
    }

    @Test
    fun whenRuntimesChangeThenSelectionFollows() = runTest(UnconfinedTestDispatcher()) {
        liteRt.state.value = ready
        val testee = testee(backgroundScope, aiCore, liteRt)
        assertEquals(ready, testee.state.value)

        config.settings.value = """{"runtimes":["aicore"]}"""

        assertEquals(LocalModelState.Unsupported, testee.state.value)
    }

    private fun testee(
        scope: CoroutineScope,
        vararg engines: LocalModelEngine,
        config: LocalModelsConfig = this.config,
    ) = RealLocalModels(
        engines = object : PluginPoint<LocalModelEngine> {
            override fun getPlugins(): Collection<LocalModelEngine> = engines.toList()
        },
        engineOverrides = object : PluginPoint<LocalModelEngineOverride> {
            override fun getPlugins(): Collection<LocalModelEngineOverride> = listOf(engineOverride)
        },
        settingsStore = LocalModelsSettingsStore(config, scope),
        appCoroutineScope = scope,
    )

    private class FakeLocalModelEngineOverride : LocalModelEngineOverride {
        val forcedId = MutableStateFlow<String?>(null)

        override fun forcedEngineId(): Flow<String?> = forcedId
    }

    private class FakeLocalModelEngine(override val id: String) : LocalModelEngine {
        override val state = MutableStateFlow<LocalModelState>(LocalModelState.Unsupported)
        val gate = CompletableDeferred<Unit>()
        var refreshCalls = 0
        var setUpCalls = 0
        var removeCalls = 0
        var runsStarted = 0

        override fun refresh() {
            refreshCalls++
        }

        override fun setUp() {
            setUpCalls++
        }

        override fun remove() {
            removeCalls++
        }

        override fun run(request: LocalModelRequest): Flow<LocalModelRunEvent> = flow {
            runsStarted++
            emit(CHUNK)
            gate.await()
            emit(COMPLETED)
        }
    }

    private companion object {
        val CHUNK = LocalModelRunEvent.Chunk(seq = 0, text = "a")
        val COMPLETED = LocalModelRunEvent.Completed(
            metrics = LocalModelRunMetrics(
                timeToFirstWordMs = 1,
                totalMs = 2,
                loadMs = 0,
                promptTokens = 3,
                outputTokens = 4,
                inputTruncated = false,
            ),
            cutOff = false,
        )
    }
}
