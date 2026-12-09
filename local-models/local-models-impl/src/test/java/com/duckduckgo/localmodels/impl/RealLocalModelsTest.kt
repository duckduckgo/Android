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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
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
    private val llamaCpp = FakeLocalModelEngine("llamacpp")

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
    fun whenAiCoreReadyThenAiCoreIsSelected() = runTest(UnconfinedTestDispatcher()) {
        aiCore.state.value = ready
        llamaCpp.state.value = LocalModelState.NotSetUp()
        val testee = testee(backgroundScope, aiCore, llamaCpp)

        testee.setUp()

        assertEquals(ready, testee.state.value)
        assertEquals(1, aiCore.setUpCalls)
        assertEquals(0, llamaCpp.setUpCalls)
    }

    @Test
    fun whenAiCoreNotSetUpThenAiCoreIsSelected() = runTest(UnconfinedTestDispatcher()) {
        aiCore.state.value = LocalModelState.NotSetUp()
        llamaCpp.state.value = ready
        val testee = testee(backgroundScope, aiCore, llamaCpp)

        assertEquals(LocalModelState.NotSetUp(), testee.state.value)
    }

    @Test
    fun whenAiCoreUnsupportedAndLlamaCppReadyThenLlamaCppIsSelected() = runTest(UnconfinedTestDispatcher()) {
        llamaCpp.state.value = ready
        val testee = testee(backgroundScope, aiCore, llamaCpp)

        testee.remove()

        assertEquals(ready, testee.state.value)
        assertEquals(0, aiCore.removeCalls)
        assertEquals(1, llamaCpp.removeCalls)
    }

    @Test
    fun whenAllEnginesUnsupportedThenStateIsUnsupportedAndCallsAreIgnored() = runTest(UnconfinedTestDispatcher()) {
        val testee = testee(backgroundScope, aiCore, llamaCpp)

        testee.setUp()
        testee.remove()

        assertEquals(LocalModelState.Unsupported, testee.state.value)
        assertEquals(listOf(LocalModelRunEvent.Failed(LocalModelError.MODEL_UNAVAILABLE)), testee.run(request).toList())
        assertEquals(0, aiCore.setUpCalls + aiCore.removeCalls + llamaCpp.setUpCalls + llamaCpp.removeCalls)
    }

    @Test
    fun whenAiCoreBecomesUnsupportedThenSelectionSwitchesToLlamaCpp() = runTest(UnconfinedTestDispatcher()) {
        aiCore.state.value = ready
        llamaCpp.state.value = LocalModelState.NotSetUp()
        val testee = testee(backgroundScope, aiCore, llamaCpp)

        aiCore.state.value = LocalModelState.Unsupported
        testee.setUp()

        assertEquals(LocalModelState.NotSetUp(), testee.state.value)
        assertEquals(0, aiCore.setUpCalls)
        assertEquals(1, llamaCpp.setUpCalls)
    }

    @Test
    fun whenSelectedEngineStateChangesThenStateFollowsIt() = runTest(UnconfinedTestDispatcher()) {
        aiCore.state.value = LocalModelState.NotSetUp()
        val testee = testee(backgroundScope, aiCore, llamaCpp)

        aiCore.state.value = LocalModelState.Downloading

        assertEquals(LocalModelState.Downloading, testee.state.value)
    }

    @Test
    fun whenRunThenEventsComeFromSelectedEngine() = runTest(UnconfinedTestDispatcher()) {
        aiCore.state.value = ready
        val testee = testee(backgroundScope, aiCore, llamaCpp)
        aiCore.gate.complete(Unit)

        assertEquals(listOf(CHUNK, COMPLETED), testee.run(request).toList())
        assertEquals(1, aiCore.runsStarted)
        assertEquals(0, llamaCpp.runsStarted)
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

    private fun testee(scope: CoroutineScope, vararg engines: LocalModelEngine) = RealLocalModels(
        engines = object : PluginPoint<LocalModelEngine> {
            override fun getPlugins(): Collection<LocalModelEngine> = engines.toList()
        },
        appCoroutineScope = scope,
    )

    private class FakeLocalModelEngine(override val id: String) : LocalModelEngine {
        override val state = MutableStateFlow<LocalModelState>(LocalModelState.Unsupported)
        val gate = CompletableDeferred<Unit>()
        var setUpCalls = 0
        var removeCalls = 0
        var runsStarted = 0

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
