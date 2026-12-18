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

import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import com.duckduckgo.duckchat.impl.store.DuckChatDataStore
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.js.messaging.api.SubscriptionEventData
import com.duckduckgo.localmodels.api.LocalModel
import com.duckduckgo.localmodels.api.LocalModelError
import com.duckduckgo.localmodels.api.LocalModelRequest
import com.duckduckgo.localmodels.api.LocalModelRunEvent
import com.duckduckgo.localmodels.api.LocalModelRunMetrics
import com.duckduckgo.localmodels.api.LocalModelState
import com.duckduckgo.localmodels.api.LocalModelTask
import com.duckduckgo.localmodels.api.LocalModels
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock

class LocalModelJsBridgeTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val localModels = FakeLocalModels()
    private val duckChatFeature = FakeFeatureToggleFactory.create(DuckChatFeature::class.java).apply {
        localModels().setRawStoredState(Toggle.State(enable = true))
    }
    private val optedIn = MutableStateFlow(true)
    private var dismissCount = 0
    private val dataStore: DuckChatDataStore = mock {
        on { observeOnDeviceAiEnabled() } doReturn optedIn
        onBlocking { isOnDeviceAiEnabled() } doAnswer { optedIn.value }
        onBlocking { setOnDeviceAiEnabled(any()) } doAnswer { optedIn.value = it.getArgument(0) }
        onBlocking { onDeviceAiPromptDismissedCount() } doAnswer { dismissCount }
        onBlocking { incrementOnDeviceAiPromptDismissed() } doAnswer { dismissCount += 1 }
    }

    private val bridge = LocalModelJsBridge(
        localModels = localModels,
        duckChatFeature = duckChatFeature,
        dataStore = dataStore,
        appCoroutineScope = coroutineRule.testScope,
        dispatcherProvider = coroutineRule.testDispatcherProvider,
    )

    @Test
    fun whenFlagOffThenConfigIsLeftOut() = runTest {
        duckChatFeature.localModels().setRawStoredState(Toggle.State(enable = false))

        assertNull(bridge.configValue(TAB, contextual = false, BrowserMode.REGULAR))
    }

    @Test
    fun whenFireModeThenConfigIsLeftOut() = runTest {
        assertNull(bridge.configValue(TAB, contextual = false, BrowserMode.FIRE))
    }

    @Test
    fun whenDeviceUnsupportedThenConfigIsLeftOut() = runTest {
        localModels.state.value = LocalModelState.Unsupported

        assertNull(bridge.configValue(TAB, contextual = false, BrowserMode.REGULAR))
    }

    @Test
    fun whenNoTabThenConfigIsLeftOut() = runTest {
        assertNull(bridge.configValue("", contextual = false, BrowserMode.REGULAR))
    }

    @Test
    fun whenReadyAndOptedInThenConfigIsReadyWithTheModelAndItsTasks() = runTest {
        localModels.state.value = READY

        val config = bridge.configValue(TAB, contextual = false, BrowserMode.REGULAR)!!

        assertEquals("ready", config.getString("state"))
        assertEquals("[\"summarize\"]", config.getJSONArray("tasks").toString())
        assertEquals("gemini-nano", config.getJSONObject("model").getString("id"))
        assertEquals("Gemini Nano", config.getJSONObject("model").getString("name"))
        assertFalse(config.has("errorCode"))
    }

    @Test
    fun whenReadyButNotOptedInThenConfigIsNotSetUp() = runTest {
        localModels.state.value = READY
        optedIn.value = false

        val config = bridge.configValue(TAB, contextual = false, BrowserMode.REGULAR)!!

        assertEquals("not_set_up", config.getString("state"))
    }

    @Test
    fun whenNotSetUpThenConfigOffersEveryTaskWithoutAModel() = runTest {
        val config = bridge.configValue(TAB, contextual = false, BrowserMode.REGULAR)!!

        assertEquals("not_set_up", config.getString("state"))
        assertEquals("[\"summarize\",\"title\"]", config.getJSONArray("tasks").toString())
        assertFalse(config.has("model"))
    }

    @Test
    fun whenSetupFailedThenConfigCarriesTheErrorCode() = runTest {
        localModels.state.value = LocalModelState.NotSetUp(LocalModelError.NETWORK)

        val config = bridge.configValue(TAB, contextual = false, BrowserMode.REGULAR)!!

        assertEquals("network", config.getString("errorCode"))
    }

    @Test
    fun whenStateChangesThenPagesThatFetchedConfigGetItOnce() = runTest {
        val events = collect(TAB)
        val otherPage = collect(TAB, contextual = true)
        bridge.configValue(TAB, contextual = false, BrowserMode.REGULAR)

        localModels.state.value = LocalModelState.Downloading
        localModels.state.value = LocalModelState.Downloading
        localModels.state.value = LocalModelState.NotSetUp(LocalModelError.DISK_FULL)

        assertEquals(
            listOf(mapOf("state" to "downloading"), mapOf("state" to "not_set_up", "errorCode" to "disk_full")),
            events.map { it.params.toMap() },
        )
        assertTrue(events.all { it.featureName == "aiChat" && it.subscriptionName == "submitAIChatLocalModelState" })
        assertTrue(otherPage.isEmpty())
    }

    @Test
    fun whenStateIsUnchangedSinceConfigThenNothingIsPushed() = runTest {
        val events = collect(TAB)
        bridge.configValue(TAB, contextual = false, BrowserMode.REGULAR)

        assertTrue(events.isEmpty())
    }

    @Test
    fun whenUserOptsOutThenPagesGetNotSetUp() = runTest {
        localModels.state.value = READY
        val events = collect(TAB)
        bridge.configValue(TAB, contextual = false, BrowserMode.REGULAR)

        optedIn.value = false

        assertEquals(listOf(mapOf("state" to "not_set_up")), events.map { it.params.toMap() })
    }

    @Test
    fun whenPageGoneThenItGetsNoMorePushes() = runTest {
        val events = collect(TAB)
        bridge.configValue(TAB, contextual = false, BrowserMode.REGULAR)

        bridge.onPageGone(TAB, contextual = false)
        localModels.state.value = LocalModelState.Downloading

        assertTrue(events.isEmpty())
    }

    @Test
    fun whenRunArgumentsAreInvalidThenItIsRejected() = runTest {
        localModels.state.value = READY
        val invalid = listOf(
            runParams(requestId = ""),
            runParams(instruction = ""),
            runParams(content = ""),
            runParams(task = "translate"),
            JSONObject(),
        )

        invalid.forEach { params ->
            assertEquals("invalid_arguments", errorOf(bridge.startRun(params, TAB, contextual = false, BrowserMode.REGULAR)))
        }
        assertTrue(localModels.requests.isEmpty())
    }

    @Test
    fun whenRequestIdIsAlreadyRunningInThePageThenItIsRejected() = runTest {
        localModels.state.value = READY
        start()

        assertEquals("invalid_arguments", errorOf(start()))
        assertEquals(1, localModels.requests.size)
    }

    @Test
    fun whenModelIsNotReadyOrNotOptedInThenRunIsUnavailable() = runTest {
        assertEquals("unavailable", errorOf(start()))

        localModels.state.value = READY
        optedIn.value = false
        assertEquals("unavailable", errorOf(start()))

        optedIn.value = true
        assertEquals("unavailable", errorOf(start(browserMode = BrowserMode.FIRE)))

        duckChatFeature.localModels().setRawStoredState(Toggle.State(enable = false))
        assertEquals("unavailable", errorOf(start()))
        assertTrue(localModels.requests.isEmpty())
    }

    @Test
    fun whenRunStartsThenItRepliesWithTheModelAndRunsTheRequest() = runTest {
        localModels.state.value = READY
        val events = collect(TAB)

        val reply = start(params = runParams(action = "summarize-page"))

        assertEquals("gemini-nano", reply.getJSONObject("model").getString("id"))
        assertEquals("Gemini Nano", reply.getJSONObject("model").getString("name"))
        assertEquals(
            listOf(LocalModelRequest(LocalModelTask.SUMMARIZE, "summarize-page", "Summarize this page", "Page text")),
            localModels.requests,
        )
        assertTrue(events.isEmpty())
    }

    @Test
    fun whenModelStreamsThenFirstTextGoesAtOnceAndLaterTextWithin50Ms() = runTest {
        localModels.state.value = READY
        val events = collect(TAB)
        start()

        engine().trySend(LocalModelRunEvent.Chunk(0, "Hello"))
        assertEquals(listOf("Hello"), events.texts())

        advanceBy(10)
        engine().trySend(LocalModelRunEvent.Chunk(1, " wor"))
        engine().trySend(LocalModelRunEvent.Chunk(2, "ld"))
        advanceBy(49)
        assertEquals(listOf("Hello"), events.texts())

        advanceBy(1)
        engine().trySend(LocalModelRunEvent.Chunk(3, "!"))
        engine().trySend(LocalModelRunEvent.Completed(METRICS, cutOff = false))

        assertEquals(listOf("Hello", " world", "!"), events.texts())
        assertEquals(listOf(0, 1, 2), events.map { it.params.getInt("seq") })
        assertTrue(events.all { it.featureName == "aiChat" && it.subscriptionName == "submitAIChatLocalRunChunk" })
        assertTrue(events.all { it.params.getString("requestId") == REQUEST })
        val last = events.last().params
        assertTrue(last.getBoolean("done"))
        assertEquals("ok", last.getString("status"))
        assertEquals(
            mapOf(
                "timeToFirstWordMs" to 120L,
                "totalMs" to 900L,
                "loadMs" to 40L,
                "promptTokens" to 300,
                "outputTokens" to 80,
                "inputTruncated" to false,
            ),
            last.getJSONObject("metrics").toMap(),
        )
        assertTrue(events.dropLast(1).none { it.params.has("done") })
    }

    @Test
    fun whenRunEndsWhileAPageIsStillTakingTheBatchThenNoTextIsLostAndSeqStaysInOrder() = runTest {
        localModels.state.value = READY
        val events = mutableListOf<SubscriptionEventData>()
        val pageTakesNext = Channel<Unit>(Channel.UNLIMITED)
        coroutineRule.testScope.launch {
            bridge.events(TAB, contextual = false).collect {
                events += it
                pageTakesNext.receive()
            }
        }
        start()

        engine().trySend(LocalModelRunEvent.Chunk(0, "a"))
        engine().trySend(LocalModelRunEvent.Chunk(1, "b"))
        advanceBy(50)
        engine().trySend(LocalModelRunEvent.Completed(METRICS, cutOff = false))
        advanceBy(0)
        repeat(3) { pageTakesNext.trySend(Unit) }
        advanceBy(0)

        assertEquals(listOf("a", "b", ""), events.texts())
        assertEquals(listOf(0, 1, 2), events.map { it.params.getInt("seq") })
    }

    @Test
    fun whenModelHitsItsLengthLimitThenLastChunkIsCutOff() = runTest {
        localModels.state.value = READY
        val events = collect(TAB)
        start()

        engine().trySend(LocalModelRunEvent.Completed(METRICS, cutOff = true))

        assertEquals("cut_off", events.single().params.getString("status"))
    }

    @Test
    fun whenRunFailsThenLastChunkIsAnErrorWithItsCode() = runTest {
        localModels.state.value = READY
        val events = collect(TAB)
        start()

        engine().trySend(LocalModelRunEvent.Chunk(0, "Partial"))
        engine().trySend(LocalModelRunEvent.Failed(LocalModelError.REFUSED))

        val last = events.last().params
        assertEquals(1, last.getInt("seq"))
        assertTrue(last.getBoolean("done"))
        assertEquals("error", last.getString("status"))
        assertEquals("refused", last.getString("errorCode"))
        assertFalse(last.has("metrics"))
    }

    @Test
    fun whenRunningRunIsCancelledThenLastChunkCarriesTheLeftoverTextAsCancelled() = runTest {
        localModels.state.value = READY
        val events = collect(TAB)
        start()
        engine().trySend(LocalModelRunEvent.Chunk(0, "Hello"))
        engine().trySend(LocalModelRunEvent.Chunk(1, " there"))

        bridge.cancelRun(JSONObject().put("requestId", REQUEST), TAB, contextual = false)

        assertEquals(listOf("Hello", " there"), events.texts())
        val last = events.last().params
        assertEquals(1, last.getInt("seq"))
        assertTrue(last.getBoolean("done"))
        assertEquals("cancelled", last.getString("status"))
    }

    @Test
    fun whenQueuedRunIsCancelledThenItGetsAnEmptyCancelledChunk() = runTest {
        localModels.state.value = READY
        val events = collect(TAB)
        start()

        val reply = bridge.cancelRun(JSONObject().put("requestId", REQUEST), TAB, contextual = false)

        assertEquals(0, reply.length())
        assertEquals(
            mapOf("requestId" to REQUEST, "seq" to 0, "text" to "", "done" to true, "status" to "cancelled"),
            events.single().params.toMap(),
        )
    }

    @Test
    fun whenAnotherPageCancelsTheRequestIdThenTheRunGoesOn() = runTest {
        localModels.state.value = READY
        val events = collect(TAB)
        val otherPageEvents = collect(TAB, contextual = true)
        start()

        bridge.cancelRun(JSONObject().put("requestId", REQUEST), TAB, contextual = true)
        engine().trySend(LocalModelRunEvent.Chunk(0, "Hello"))

        assertEquals(listOf("Hello"), events.texts())
        assertTrue(otherPageEvents.isEmpty())
    }

    @Test
    fun whenModelLeavesReadyThenRunsEndCancelled() = runTest {
        localModels.state.value = READY
        val events = collect(TAB)
        start()

        localModels.state.value = LocalModelState.Downloading

        assertEquals("cancelled", events.single().params.getString("status"))
    }

    @Test
    fun whenUserOptsOutThenRunsEndCancelled() = runTest {
        localModels.state.value = READY
        val events = collect(TAB)
        start()

        optedIn.value = false

        assertEquals("cancelled", events.single().params.getString("status"))
    }

    @Test
    fun whenPageGoneThenItsRunsEndSilently() = runTest {
        localModels.state.value = READY
        val events = collect(TAB)
        start()
        engine().trySend(LocalModelRunEvent.Chunk(0, "Hello"))

        bridge.onPageGone(TAB, contextual = false)
        engine().trySend(LocalModelRunEvent.Chunk(1, " there"))
        advanceBy(50)

        assertEquals(listOf("Hello"), events.texts())
        assertTrue(events.none { it.params.has("done") })
        assertTrue(start().has("model"))
    }

    @Test
    fun whenAccessIsRequestedWhereLocalModelsAreUnavailableThenItIsAnError() = runTest {
        assertEquals("unavailable", errorOf(bridge.requestAccess(TAB, contextual = false, BrowserMode.FIRE)))

        localModels.state.value = LocalModelState.Unsupported
        assertEquals("unavailable", errorOf(bridge.requestAccess(TAB, contextual = false, BrowserMode.REGULAR)))

        localModels.state.value = READY
        duckChatFeature.localModels().setRawStoredState(Toggle.State(enable = false))
        assertEquals("unavailable", errorOf(bridge.requestAccess(TAB, contextual = false, BrowserMode.REGULAR)))
    }

    @Test
    fun whenReadyAndOptedInThenAccessIsAllowedWithoutAPrompt() = runTest {
        localModels.state.value = READY
        val prompts = collectPrompts()

        assertEquals("allowed", requestAccess().await())
        assertTrue(prompts.isEmpty())
    }

    @Test
    fun whenDownloadingThenAccessIsInstallingWithoutAPrompt() = runTest {
        localModels.state.value = LocalModelState.Downloading
        val prompts = collectPrompts()

        assertEquals("installing", requestAccess().await())
        assertTrue(prompts.isEmpty())
    }

    @Test
    fun whenDownloadingButNotOptedInAndUserInstallsThenAccessIsInstalling() = runTest {
        localModels.state.value = LocalModelState.Downloading
        optedIn.value = false
        val prompts = collectPrompts()

        val reply = requestAccess()
        prompts.single().answer(install = true)

        assertEquals("installing", reply.await())
        assertTrue(optedIn.value)
        assertEquals(1, localModels.setUpCalls)
    }

    @Test
    fun whenPromptWasClosedThreeTimesThenAccessIsDeclinedWithoutAPrompt() = runTest {
        optedIn.value = false
        dismissCount = 3
        val prompts = collectPrompts()

        assertEquals("declined", requestAccess().await())
        assertTrue(prompts.isEmpty())
    }

    @Test
    fun whenReadyButNotOptedInAndUserInstallsThenAccessIsAllowed() = runTest {
        localModels.state.value = READY
        optedIn.value = false
        val prompts = collectPrompts()

        val reply = requestAccess()
        prompts.single().answer(install = true)

        assertEquals("allowed", reply.await())
        assertTrue(optedIn.value)
        assertEquals(0, localModels.setUpCalls)
    }

    @Test
    fun whenNotSetUpAndUserInstallsThenModelIsSetUpAndAccessIsInstalling() = runTest {
        optedIn.value = false
        val prompts = collectPrompts()

        val reply = requestAccess()
        prompts.single().answer(install = true)

        assertEquals("installing", reply.await())
        assertTrue(optedIn.value)
        assertEquals(1, localModels.setUpCalls)
    }

    @Test
    fun whenUserClosesThePromptWithoutInstallingThenAccessIsDeclinedAndCounted() = runTest {
        optedIn.value = false
        val prompts = collectPrompts()

        val reply = requestAccess()
        prompts.single().answer(install = false)

        assertEquals("declined", reply.await())
        assertEquals(1, dismissCount)
        assertFalse(optedIn.value)
        assertEquals(0, localModels.setUpCalls)
    }

    @Test
    fun whenAccessIsRequestedAgainWhileThePromptIsOpenThenBothGetTheSameAnswer() = runTest {
        optedIn.value = false
        val prompts = collectPrompts()

        val first = requestAccess()
        val second = requestAccess()
        prompts.single().answer(install = true)

        assertEquals("installing", first.await())
        assertEquals("installing", second.await())
        assertEquals(1, localModels.setUpCalls)
    }

    @Test
    fun whenPageGoesAwayWhileThePromptIsOpenThenAccessIsDeclinedWithoutCounting() = runTest {
        optedIn.value = false
        val prompts = collectPrompts()

        val reply = requestAccess()
        bridge.onPageGone(TAB, contextual = false)

        assertEquals("declined", reply.await())
        assertFalse(prompts.single().isOpen)
        assertEquals(0, dismissCount)
    }

    @Test
    fun whenTheSheetRequestsAccessThenOnlyTheSheetSeesThePrompt() = runTest {
        optedIn.value = false
        val tabPrompts = collectPrompts(contextual = false)
        val sheetPrompts = collectPrompts(contextual = true)

        val reply = requestAccess(contextual = true)
        sheetPrompts.single().answer(install = true)

        assertTrue(tabPrompts.isEmpty())
        assertEquals("installing", reply.await())
    }

    private fun requestAccess(contextual: Boolean = false): Deferred<String> =
        coroutineRule.testScope.async { bridge.requestAccess(TAB, contextual, BrowserMode.REGULAR).getString("result") }

    private fun collectPrompts(contextual: Boolean = false): List<LocalModelJsBridge.AccessPrompt> {
        val prompts = mutableListOf<LocalModelJsBridge.AccessPrompt>()
        coroutineRule.testScope.launch { bridge.accessPrompt(TAB, contextual).collect { it?.let(prompts::add) } }
        return prompts
    }

    private suspend fun start(
        params: JSONObject = runParams(),
        browserMode: BrowserMode = BrowserMode.REGULAR,
    ): JSONObject = bridge.startRun(params, TAB, contextual = false, browserMode)

    private fun runParams(
        requestId: String = REQUEST,
        task: String = "summarize",
        instruction: String = "Summarize this page",
        content: String = "Page text",
        action: String? = null,
    ): JSONObject = JSONObject()
        .put("requestId", requestId)
        .put("task", task)
        .put("instruction", instruction)
        .put("content", content)
        .apply { action?.let { put("action", it) } }

    private fun errorOf(reply: JSONObject): String = reply.getJSONObject("error").getString("message")

    private fun engine(): Channel<LocalModelRunEvent> = localModels.runs.last()

    private fun advanceBy(millis: Long) {
        coroutineRule.testScope.testScheduler.advanceTimeBy(millis)
        coroutineRule.testScope.testScheduler.runCurrent()
    }

    private fun List<SubscriptionEventData>.texts(): List<String> = map { it.params.getString("text") }

    private fun JSONObject.toMap(): Map<String, Any> = keys().asSequence().associateWith { get(it) }

    private fun collect(
        tabId: String,
        contextual: Boolean = false,
    ): List<SubscriptionEventData> {
        val events = mutableListOf<SubscriptionEventData>()
        coroutineRule.testScope.launch { bridge.events(tabId, contextual).collect { events += it } }
        return events
    }

    private class FakeLocalModels : LocalModels {
        override val state = MutableStateFlow<LocalModelState>(LocalModelState.NotSetUp())
        val requests = mutableListOf<LocalModelRequest>()
        val runs = mutableListOf<Channel<LocalModelRunEvent>>()
        var setUpCalls = 0

        override fun run(request: LocalModelRequest): Flow<LocalModelRunEvent> = flow {
            val events = Channel<LocalModelRunEvent>(Channel.UNLIMITED)
            requests += request
            runs += events
            for (event in events) {
                emit(event)
                if (event !is LocalModelRunEvent.Chunk) break
            }
        }

        override fun refresh() = Unit

        override fun setUp() {
            setUpCalls++
        }

        override fun remove() = Unit
    }

    private companion object {
        const val TAB = "tab-1"
        const val REQUEST = "request-1"
        val METRICS = LocalModelRunMetrics(
            timeToFirstWordMs = 120,
            totalMs = 900,
            loadMs = 40,
            promptTokens = 300,
            outputTokens = 80,
            inputTruncated = false,
        )
        val READY = LocalModelState.Ready(LocalModel("gemini-nano", "Gemini Nano"), setOf(LocalModelTask.SUMMARIZE))
    }
}
