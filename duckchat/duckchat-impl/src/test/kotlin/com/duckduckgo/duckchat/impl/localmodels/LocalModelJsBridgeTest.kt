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
import com.duckduckgo.localmodels.api.LocalModelState
import com.duckduckgo.localmodels.api.LocalModelTask
import com.duckduckgo.localmodels.api.LocalModels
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
    private val dataStore: DuckChatDataStore = mock {
        on { observeOnDeviceAiEnabled() } doReturn optedIn
        onBlocking { isOnDeviceAiEnabled() } doAnswer { optedIn.value }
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

        override fun setUp() {
            setUpCalls++
        }

        override fun remove() = Unit
    }

    private companion object {
        const val TAB = "tab-1"
        val READY = LocalModelState.Ready(LocalModel("gemini-nano", "Gemini Nano"), setOf(LocalModelTask.SUMMARIZE))
    }
}
