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

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.localmodels.api.LocalModel
import com.duckduckgo.localmodels.api.LocalModelError
import com.duckduckgo.localmodels.api.LocalModelRequest
import com.duckduckgo.localmodels.api.LocalModelRunEvent
import com.duckduckgo.localmodels.api.LocalModelState
import com.duckduckgo.localmodels.api.LocalModelTask
import com.duckduckgo.localmodels.impl.LocalModelPrompt
import com.duckduckgo.localmodels.impl.LocalModelPrompts
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.common.GenAiException.ErrorCode
import com.google.mlkit.genai.prompt.Candidate.FinishReason
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration

class AiCoreEngineTest {

    private val client = FakeAiCoreClient()
    private val ready = LocalModelState.Ready(
        LocalModel(id = "nano-v4-fast", name = "Gemini Nano"),
        setOf(LocalModelTask.SUMMARIZE, LocalModelTask.TITLE),
    )
    private val request =
        LocalModelRequest(LocalModelTask.SUMMARIZE, action = "summarize-page", instruction = "Summarize this page.", content = "Page text")

    @Test
    fun whenStatusIsCheckedThenItMapsToState() = runTest(UnconfinedTestDispatcher()) {
        val expected = mapOf(
            FeatureStatus.UNAVAILABLE to LocalModelState.Unsupported,
            FeatureStatus.DOWNLOADABLE to LocalModelState.NotSetUp(),
            FeatureStatus.DOWNLOADING to LocalModelState.Downloading,
            FeatureStatus.AVAILABLE to ready,
        )
        expected.forEach { (status, state) ->
            client.status = status
            val testee = testee()

            testee.refresh()

            assertEquals(state, testee.state.value)
        }
    }

    @Test
    fun whenNotRefreshedThenAiCoreIsNotChecked() = runTest(UnconfinedTestDispatcher()) {
        client.status = FeatureStatus.AVAILABLE

        val testee = testee()

        assertEquals(0, client.statusCalls)
        assertEquals(LocalModelState.Unsupported, testee.state.value)
    }

    @Test
    fun whenStatusCheckThrowsThenStateIsUnsupported() = runTest(UnconfinedTestDispatcher()) {
        client.statusError = GenAiException("unavailable", null, ErrorCode.NOT_AVAILABLE)
        val testee = testee()

        testee.refresh()

        assertEquals(LocalModelState.Unsupported, testee.state.value)
    }

    @Test
    fun whenStatusCheckFailsWithTransientErrorThenPreviousStateIsKept() = runTest(UnconfinedTestDispatcher()) {
        val testee = readyTestee()

        client.statusError = GenAiException("busy", null, ErrorCode.BUSY)
        testee.refresh()
        assertEquals(ready, testee.state.value)

        client.statusError = IllegalStateException("binder died")
        testee.refresh()
        assertEquals(ready, testee.state.value)
    }

    @Test
    fun whenStatusCheckFailsWithModelUnavailableErrorThenStateIsUnsupported() = runTest(UnconfinedTestDispatcher()) {
        val testee = readyTestee()

        client.statusError = GenAiException("not supported", null, ErrorCode.NOT_SUPPORTED)
        testee.refresh()

        assertEquals(LocalModelState.Unsupported, testee.state.value)
    }

    @Test
    fun whenModelNameCheckFailsWithTransientErrorThenPreviousStateIsKept() = runTest(UnconfinedTestDispatcher()) {
        val testee = readyTestee()

        client.modelNameError = GenAiException("busy", null, ErrorCode.BUSY)
        testee.refresh()

        assertEquals(ready, testee.state.value)
    }

    @Test
    fun whenStatusCheckFailsWhileDownloadingThenStateStaysDownloading() = runTest(UnconfinedTestDispatcher()) {
        client.status = FeatureStatus.DOWNLOADING
        val testee = testee()
        testee.refresh()

        client.statusError = GenAiException("busy", null, ErrorCode.BUSY)
        advanceTimeBy(10_001)

        assertEquals(LocalModelState.Downloading, testee.state.value)
    }

    @Test
    fun whenUnavailableBecomesAvailableThenNextRefreshReportsReady() = runTest(UnconfinedTestDispatcher()) {
        val testee = testee()
        testee.refresh()

        client.status = FeatureStatus.AVAILABLE
        testee.refresh()

        assertEquals(ready, testee.state.value)
    }

    @Test
    fun whenDownloadingWithoutOwnDownloadThenStatusIsPolledUntilReady() = runTest(UnconfinedTestDispatcher()) {
        client.status = FeatureStatus.DOWNLOADING
        val testee = testee()
        testee.refresh()
        assertEquals(LocalModelState.Downloading, testee.state.value)

        client.status = FeatureStatus.AVAILABLE
        advanceTimeBy(10_001)

        assertEquals(ready, testee.state.value)
    }

    @Test
    fun whenStoppedWhileDownloadingThenPollingStopsUntilNextRefresh() = runTest(UnconfinedTestDispatcher()) {
        client.status = FeatureStatus.DOWNLOADING
        val testee = testee()
        testee.refresh()

        testee.onStop(lifecycleOwner)
        client.status = FeatureStatus.AVAILABLE
        advanceTimeBy(10_001)
        assertEquals(LocalModelState.Downloading, testee.state.value)

        testee.refresh()
        assertEquals(ready, testee.state.value)
    }

    @Test
    fun whenDownloadEndsWhileInBackgroundThenStatusIsCheckedOnceAndNotPolled() = runTest(UnconfinedTestDispatcher()) {
        val downloadGate = CompletableDeferred<Unit>()
        client.status = FeatureStatus.DOWNLOADABLE
        client.downloadFlow = flow {
            downloadGate.await()
            emit(DownloadStatus.DownloadCompleted)
        }
        val testee = testee()
        testee.setUp()

        testee.onStop(lifecycleOwner)
        client.status = FeatureStatus.DOWNLOADING
        val statusCallsBefore = client.statusCalls
        downloadGate.complete(Unit)
        advanceTimeBy(30_001)

        assertEquals(statusCallsBefore + 1, client.statusCalls)
        assertEquals(LocalModelState.Downloading, testee.state.value)
    }

    @Test
    fun whenSetUpAndDownloadableThenDownloadRunsUntilReady() = runTest(UnconfinedTestDispatcher()) {
        client.status = FeatureStatus.DOWNLOADABLE
        val gate = CompletableDeferred<Unit>()
        client.downloadFlow = flow {
            emit(DownloadStatus.DownloadStarted(100))
            gate.await()
            emit(DownloadStatus.DownloadCompleted)
        }
        val testee = testee()

        testee.setUp()
        assertEquals(LocalModelState.Downloading, testee.state.value)

        client.status = FeatureStatus.AVAILABLE
        gate.complete(Unit)

        assertEquals(ready, testee.state.value)
        assertEquals(1, client.downloadCalls)
    }

    @Test
    fun whenSetUpTwiceWhileDownloadingThenDownloadStartsOnce() = runTest(UnconfinedTestDispatcher()) {
        client.status = FeatureStatus.DOWNLOADABLE
        client.downloadFlow = flow {
            emit(DownloadStatus.DownloadStarted(100))
            CompletableDeferred<Unit>().await()
        }
        val testee = testee()

        testee.setUp()
        testee.setUp()

        assertEquals(1, client.downloadCalls)
    }

    @Test
    fun whenSetUpAndNotDownloadableThenNoDownloadAndStateRefreshes() = runTest(UnconfinedTestDispatcher()) {
        client.status = FeatureStatus.AVAILABLE
        val testee = testee()

        testee.setUp()

        assertEquals(0, client.downloadCalls)
        assertEquals(ready, testee.state.value)
    }

    @Test
    fun whenDownloadFailsThenStateIsNotSetUpWithSetupError() = runTest(UnconfinedTestDispatcher()) {
        val cases = listOf(
            GenAiException("no space", null, ErrorCode.NOT_ENOUGH_DISK_SPACE) to LocalModelError.DISK_FULL,
            GenAiException("download", null, ErrorCode.UNKNOWN, Duration.ZERO, 0, 1) to LocalModelError.NETWORK,
            GenAiException("UNAVAILABLE: Unable to resolve host", null, ErrorCode.UNKNOWN) to LocalModelError.NETWORK,
            GenAiException("other", null, ErrorCode.UNKNOWN) to LocalModelError.UNKNOWN,
            GenAiException("busy", null, ErrorCode.BUSY) to LocalModelError.UNKNOWN,
        )
        cases.forEach { (exception, error) ->
            client.status = FeatureStatus.DOWNLOADABLE
            client.downloadFlow = flowOf(DownloadStatus.DownloadStarted(100), DownloadStatus.DownloadFailed(exception))
            val testee = testee()

            testee.setUp()

            assertEquals(LocalModelState.NotSetUp(error), testee.state.value)
        }
    }

    @Test
    fun whenDownloadThrowsNonGenAiExceptionThenStateIsNotSetUpWithUnknown() = runTest(UnconfinedTestDispatcher()) {
        client.status = FeatureStatus.DOWNLOADABLE
        client.downloadFlow = flow { throw IllegalStateException("aicore died") }
        val testee = testee()

        testee.setUp()

        assertEquals(LocalModelState.NotSetUp(LocalModelError.UNKNOWN), testee.state.value)
    }

    @Test
    fun whenNotReadyThenRunFailsWithModelUnavailable() = runTest(UnconfinedTestDispatcher()) {
        client.status = FeatureStatus.DOWNLOADING
        val testee = testee()
        testee.refresh()

        assertEquals(listOf(LocalModelRunEvent.Failed(LocalModelError.MODEL_UNAVAILABLE)), testee.run(request).toList())
        assertEquals(0, client.generateCalls)
        assertEquals(1, client.statusCalls)
    }

    @Test
    fun whenRunFailsWithModelUnavailableThenStateIsRefreshed() = runTest(UnconfinedTestDispatcher()) {
        val testee = readyTestee()
        client.status = FeatureStatus.UNAVAILABLE
        client.outputs = flow { throw GenAiException("gone", null, ErrorCode.NOT_AVAILABLE) }

        assertEquals(listOf(LocalModelRunEvent.Failed(LocalModelError.MODEL_UNAVAILABLE)), testee.run(request).toList())
        assertEquals(LocalModelState.Unsupported, testee.state.value)

        assertEquals(listOf(LocalModelRunEvent.Failed(LocalModelError.MODEL_UNAVAILABLE)), testee.run(request).toList())
        assertEquals(1, client.generateCalls)
    }

    @Test
    fun whenRunFailsWithOtherErrorThenStateIsNotRefreshed() = runTest(UnconfinedTestDispatcher()) {
        val testee = readyTestee()
        val statusCallsBefore = client.statusCalls
        client.outputs = flow { throw GenAiException("busy", null, ErrorCode.BUSY) }

        testee.run(request).toList()

        assertEquals(statusCallsBefore, client.statusCalls)
        assertEquals(ready, testee.state.value)
    }

    @Test
    fun whenUnknownActionThenRunsWithSummarizePrompt() = runTest(UnconfinedTestDispatcher()) {
        val testee = readyTestee()

        testee.run(request.copy(action = "translate")).toList()

        assertEquals(1, client.generateCalls)
        assertEquals(LocalModelPrompts.forRequest(request), client.lastPrompt)
    }

    @Test
    fun whenRunSucceedsThenChunksAreNumberedAndRunCompletes() = runTest(UnconfinedTestDispatcher()) {
        client.outputs = flowOf(
            AiCoreOutput("Hel", finishReason = null, promptTokens = null, outputTokens = null),
            AiCoreOutput("", finishReason = null, promptTokens = null, outputTokens = null),
            AiCoreOutput("lo", finishReason = FinishReason.STOP, promptTokens = 10, outputTokens = 2),
        )
        val testee = readyTestee()

        val events = testee.run(request).toList()

        assertEquals(LocalModelRunEvent.Chunk(0, "Hel"), events[0])
        assertEquals(LocalModelRunEvent.Chunk(1, "lo"), events[1])
        val completed = events[2] as LocalModelRunEvent.Completed
        assertEquals(3, events.size)
        assertFalse(completed.cutOff)
        assertEquals(10, completed.metrics.promptTokens)
        assertEquals(2, completed.metrics.outputTokens)
        assertEquals(0, completed.metrics.loadMs)
        assertFalse(completed.metrics.inputTruncated)
        assertEquals("Summarize this page.\n\n<page>\nPage text\n</page>", client.lastUserMessage)
        assertEquals(512, client.lastPrompt?.maxOutputTokens)
    }

    @Test
    fun whenOutputHitsMaxTokensThenRunIsCutOff() = runTest(UnconfinedTestDispatcher()) {
        client.outputs = flowOf(AiCoreOutput("text", finishReason = FinishReason.MAX_TOKENS, promptTokens = 10, outputTokens = 512))
        val testee = readyTestee()

        val completed = testee.run(request).toList().last() as LocalModelRunEvent.Completed

        assertTrue(completed.cutOff)
    }

    @Test
    fun whenGenerationFailsThenErrorIsMapped() = runTest(UnconfinedTestDispatcher()) {
        val cases = mapOf(
            ErrorCode.REQUEST_PROCESSING_ERROR to LocalModelError.REFUSED,
            ErrorCode.RESPONSE_PROCESSING_ERROR to LocalModelError.REFUSED,
            ErrorCode.RESPONSE_GENERATION_ERROR to LocalModelError.REFUSED,
            ErrorCode.BUSY to LocalModelError.RATE_LIMITED,
            ErrorCode.PER_APP_BATTERY_USE_QUOTA_EXCEEDED to LocalModelError.RATE_LIMITED,
            ErrorCode.BACKGROUND_USE_BLOCKED to LocalModelError.RATE_LIMITED,
            ErrorCode.REQUEST_TOO_LARGE to LocalModelError.CONTEXT_EXCEEDED,
            ErrorCode.NOT_AVAILABLE to LocalModelError.MODEL_UNAVAILABLE,
            ErrorCode.FEATURE_NOT_FOUND to LocalModelError.MODEL_UNAVAILABLE,
            ErrorCode.AICORE_INCOMPATIBLE to LocalModelError.MODEL_UNAVAILABLE,
            ErrorCode.NEEDS_SYSTEM_UPDATE to LocalModelError.MODEL_UNAVAILABLE,
            ErrorCode.NOT_SUPPORTED to LocalModelError.MODEL_UNAVAILABLE,
            ErrorCode.REQUEST_TOO_SMALL to LocalModelError.UNKNOWN,
            ErrorCode.UNKNOWN to LocalModelError.UNKNOWN,
        )
        val testee = readyTestee()
        cases.forEach { (code, error) ->
            client.outputs = flow {
                emit(AiCoreOutput("partial", finishReason = null, promptTokens = null, outputTokens = null))
                throw GenAiException("failed", null, code)
            }

            val events = testee.run(request).toList()

            assertEquals("code $code", listOf(LocalModelRunEvent.Chunk(0, "partial"), LocalModelRunEvent.Failed(error)), events)
        }
    }

    @Test
    fun whenContentIsTooLongThenItIsTrimmedAndRunIsMarkedTruncated() = runTest(UnconfinedTestDispatcher()) {
        client.tokenLimit = 1_000
        client.tokensFor = { it.length / 3 }
        val content = "a".repeat(3_000)
        val testee = readyTestee()

        val completed = testee.run(request.copy(content = content)).toList().last() as LocalModelRunEvent.Completed

        assertTrue(completed.metrics.inputTruncated)
        assertTrue(client.lastUserMessage!!.length / 3 <= 1_000 - 512)
    }

    @Test
    fun whenContentIsTrimmedThenShrinkScalesToTheBudget() = runTest(UnconfinedTestDispatcher()) {
        client.tokenLimit = 1_000
        client.tokensFor = { it.length / 3 }
        val budget = 1_000 - 512
        val testee = readyTestee()

        testee.run(request.copy(content = "a".repeat(3_000))).toList()

        val usedTokens = client.lastUserMessage!!.length / 3
        assertTrue("used $usedTokens of $budget", usedTokens in (budget * 0.9).toInt()..budget)
    }

    @Test
    fun whenContentStillTooLongAfterShrinkingThenRunFailsWithContextExceeded() = runTest(UnconfinedTestDispatcher()) {
        client.tokensFor = { 10_000 }
        val testee = readyTestee()

        val events = testee.run(request).toList()

        assertEquals(listOf(LocalModelRunEvent.Failed(LocalModelError.CONTEXT_EXCEEDED)), events)
        assertEquals(0, client.generateCalls)
    }

    private fun TestScope.readyTestee(): AiCoreEngine {
        client.status = FeatureStatus.AVAILABLE
        return testee().also { it.refresh() }
    }

    private fun TestScope.testee(): AiCoreEngine {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        return AiCoreEngine(
            client = client,
            appCoroutineScope = backgroundScope,
            dispatcherProvider = object : DispatcherProvider {
                override fun io(): CoroutineDispatcher = dispatcher
            },
        ).also { it.onStart(lifecycleOwner) }
    }

    private val lifecycleOwner = object : LifecycleOwner {
        override val lifecycle: Lifecycle get() = throw UnsupportedOperationException()
    }

    private class FakeAiCoreClient : AiCoreClient {
        var status = FeatureStatus.UNAVAILABLE
        var statusError: Exception? = null
        var statusCalls = 0
        var modelNameError: Exception? = null
        var downloadFlow: Flow<DownloadStatus> = flowOf(DownloadStatus.DownloadCompleted)
        var tokenLimit = 4_000
        var tokensFor: (String) -> Int = { it.length / 4 }
        var outputs: Flow<AiCoreOutput> = flowOf(AiCoreOutput("ok", finishReason = FinishReason.STOP, promptTokens = 1, outputTokens = 1))
        var downloadCalls = 0
        var generateCalls = 0
        var lastUserMessage: String? = null
        var lastPrompt: LocalModelPrompt? = null

        override suspend fun status(): Int {
            statusCalls++
            return statusError?.let { throw it } ?: status
        }

        override fun download(): Flow<DownloadStatus> {
            downloadCalls++
            return downloadFlow
        }

        override suspend fun modelName(): String = modelNameError?.let { throw it } ?: "nano-v4-fast"

        override suspend fun tokenLimit(): Int = tokenLimit

        override suspend fun countTokens(prompt: LocalModelPrompt, userMessage: String): Int = tokensFor(userMessage)

        override fun generate(prompt: LocalModelPrompt, userMessage: String): Flow<AiCoreOutput> {
            generateCalls++
            lastPrompt = prompt
            lastUserMessage = userMessage
            return outputs
        }
    }
}
