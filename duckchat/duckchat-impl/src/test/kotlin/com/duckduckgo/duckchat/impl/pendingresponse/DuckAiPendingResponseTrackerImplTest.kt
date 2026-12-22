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

package com.duckduckgo.duckchat.impl.pendingresponse

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.dataclearing.api.plugin.ClearableData
import com.duckduckgo.dataclearing.api.settings.DataClearingSettings
import com.duckduckgo.duckchat.api.DuckChat
import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import com.duckduckgo.duckchat.impl.models.Tool
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixels
import com.duckduckgo.duckchat.impl.responding.DuckAiRespondingServiceController
import com.duckduckgo.duckchat.impl.responseready.DuckAiResponseReadyMonitor
import com.duckduckgo.duckchat.impl.responseready.DuckAiResponseReadyNotifier
import com.duckduckgo.duckchat.impl.responseready.PageSignal
import com.duckduckgo.duckchat.impl.responseready.ResponseReadyNotificationsRemoteSettings
import com.duckduckgo.duckchat.impl.responseready.ResponseReadyNotificationsUserSettings
import com.duckduckgo.duckchat.impl.responseready.ResponseReadyNotificationsUserSettings.State
import com.duckduckgo.duckchat.impl.responseready.WaitResult
import com.duckduckgo.duckchat.impl.voice.VoiceSessionStateManager
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import org.robolectric.annotation.Config
import kotlin.coroutines.resume

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class DuckAiPendingResponseTrackerImplTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule(StandardTestDispatcher())

    private val duckChat: DuckChat = mock()
    private val duckChatFeature = FakeFeatureToggleFactory.create(DuckChatFeature::class.java)
    private val fireTabRepository: TabRepository = mock()
    private val voiceSessionStateManager: VoiceSessionStateManager = mock()
    private val automaticallyCleared = MutableStateFlow<Set<ClearableData>>(emptySet())
    private val dataClearingSettings = object : DataClearingSettings {
        override fun automaticallyCleared() = this@DuckAiPendingResponseTrackerImplTest.automaticallyCleared
    }
    private val pixels: DuckChatPixels = mock()

    private val log = mutableListOf<String>()
    private val readyMonitor = FakeReadyMonitor(log)
    private val notifier = FakeNotifier(log)
    private val serviceController = FakeServiceController(log)
    private val userSettings = FakeUserSettings()

    /** [log] without keep-alive changes. */
    private val effects get() = log.filterNot { it.startsWith("keepAlive") }

    private lateinit var testee: DuckAiPendingResponseTrackerImpl

    @Before
    fun setup() = runTest {
        whenever(duckChat.isDuckChatUrl(any())).thenAnswer { invocation ->
            (invocation.arguments[0] as Uri).toString().startsWith(DUCK_AI_URL)
        }
        testee = DuckAiPendingResponseTrackerImpl(
            duckChat = duckChat,
            duckChatFeature = lazy { duckChatFeature },
            fireTabRepository = lazy { fireTabRepository },
            voiceSessionStateManager = voiceSessionStateManager,
            dataClearingSettings = dataClearingSettings,
            userSettings = userSettings,
            readyMonitor = readyMonitor,
            notifier = notifier,
            serviceController = serviceController,
            pixels = lazy { pixels },
            dispatchers = coroutineRule.testDispatcherProvider,
            appCoroutineScope = coroutineRule.testScope,
        )
        // The real setting starts hidden and turns on once loaded.
        idle()
        userSettings.available = true
        testee.onOpen(isFreshLaunch = true)
        testee.onLaunchLandingResolved(tabId = null, url = null)
        idle()
    }

    private fun setNotifications(enabled: Boolean) {
        userSettings.enabled = enabled
        idle()
    }

    private fun idle() = coroutineRule.testScope.testScheduler.advanceUntilIdle()

    private fun runCurrent() = coroutineRule.testScope.testScheduler.runCurrent()

    private fun onChat(tabId: String, chatId: String?) {
        testee.onSelectedTabChanged(tabId = tabId, url = chatUrl(chatId))
        idle()
    }

    private fun promptInChat(
        tabId: String = "t1",
        chatId: String? = "A",
        streamStarted: Boolean = true,
        browserMode: BrowserMode = BrowserMode.REGULAR,
        tool: Tool? = null,
    ) {
        onChat(tabId = tabId, chatId = chatId)
        testee.onNativePromptSubmitted(tabId = tabId, browserMode = browserMode, selectedTool = tool)
        if (streamStarted) testee.onResponseState(tabId = tabId, status = "start_stream:new_prompt", browserMode = browserMode)
        idle()
    }

    private fun status(status: String, tabId: String = "t1") {
        testee.onResponseState(tabId = tabId, status = status, browserMode = BrowserMode.REGULAR)
        idle()
    }

    private fun switchToOtherSite(tabId: String = "t2") {
        testee.onSelectedTabChanged(tabId = tabId, url = OTHER_URL)
        idle()
    }

    private fun findChatId(chatId: String) {
        coroutineRule.testScope.launch { readyMonitor.findChatId(chatId) }
        idle()
    }

    private fun finishWait(result: WaitResult, index: Int = readyMonitor.waits.lastIndex) {
        readyMonitor.finish(result, index)
        idle()
    }

    private fun leaveRegularAAndFireB() {
        promptInChat(tabId = "t1", chatId = "A")
        promptInChat(tabId = "t2", chatId = "B", browserMode = BrowserMode.FIRE)
        switchToOtherSite(tabId = "t3")
        log.clear()
    }

    // Returns the log as it was when onClearData returned, so tests can check the effects happened before then.
    private fun clear(vararg types: ClearableData): List<String> {
        var logOnReturn: List<String>? = null
        coroutineRule.testScope.launch {
            testee.onClearData(types.toSet())
            logOnReturn = log.toList()
        }
        idle()
        return checkNotNull(logOnReturn)
    }

    // Only the notification of the chat coming on screen is cancelled, which happens whether or not the response is tracked.
    private fun assertNotTrackedWhen(setup: () -> Unit) {
        setup()
        idle()
        log.clear()
        promptInChat()
        status("loading")
        switchToOtherSite()

        assertEquals(listOf("cancel A"), log)
    }

    // --- On-screen response ---

    private val onScreen get() = testee.onScreenResponse.value

    @Test
    fun `when a prompt is sent on screen then the on-screen response is generating in that tab and chat`() {
        promptInChat(tabId = "t1", chatId = "A")

        val response = checkNotNull(onScreen)
        assertEquals("t1", response.tabId)
        assertEquals("A", response.chatId)
        assertEquals(BrowserMode.REGULAR, response.browserMode)
        assertTrue(response.canNotify)
        assertFalse(response.done)
        assertFalse(response.isImageGeneration)
    }

    @Test
    fun `when the response finishes on screen then it stays done`() {
        promptInChat()
        val id = onScreen?.id

        status("ready")

        assertEquals(id, onScreen?.id)
        assertEquals(true, onScreen?.done)
    }

    @Test
    fun `when stop is tapped then the on-screen response stays done`() {
        promptInChat()

        testee.onStopTapped("t1")
        idle()

        assertEquals(true, onScreen?.done)
    }

    @Test
    fun `when the user leaves to another site then there is no on-screen response`() {
        promptInChat()

        switchToOtherSite(tabId = "t1")

        assertNull(onScreen)
    }

    @Test
    fun `when the user switches tab then there is no on-screen response`() {
        promptInChat(tabId = "t1")

        switchToOtherSite(tabId = "t2")

        assertNull(onScreen)
    }

    @Test
    fun `when the tab moves to another chat then there is no on-screen response`() {
        promptInChat(chatId = "A")

        onChat(tabId = "t1", chatId = "B")

        assertNull(onScreen)
    }

    @Test
    fun `when the app goes to the background then there is no on-screen response`() {
        promptInChat()

        testee.onClose()
        idle()

        assertNull(onScreen)
    }

    @Test
    fun `when a done response leaves then it is gone after returning`() {
        promptInChat()
        status("ready")
        switchToOtherSite(tabId = "t2")

        onChat(tabId = "t1", chatId = "A")

        assertNull(onScreen)
    }

    @Test
    fun `when chats are cleared then there is no on-screen response`() {
        promptInChat()

        clear(ClearableData.DuckChats.All)

        assertNull(onScreen)
    }

    @Test
    fun `when the chat on screen is deleted then there is no on-screen response`() {
        promptInChat(chatId = "A")

        testee.onChatDeleted("A", BrowserMode.REGULAR)
        idle()

        assertNull(onScreen)
    }

    @Test
    fun `when the setting becomes unavailable then there is no on-screen response`() {
        promptInChat()

        userSettings.available = false
        idle()

        assertNull(onScreen)
    }

    @Test
    fun `when a new chat gets its id then the on-screen response keeps its identity`() {
        promptInChat(chatId = null)
        val id = onScreen?.id

        onChat(tabId = "t1", chatId = "A")

        assertEquals(id, onScreen?.id)
        assertEquals("A", onScreen?.chatId)
    }

    @Test
    fun `when a new prompt is sent in the same chat then the on-screen response has a new identity and the same chat`() {
        promptInChat(chatId = "A")
        val first = checkNotNull(onScreen)
        status("ready")

        promptInChat(chatId = "A")

        val second = checkNotNull(onScreen)
        assertNotEquals(first.id, second.id)
        assertEquals("A", second.chatId)
        assertFalse(second.done)
    }

    @Test
    fun `when image generation is the submitted tool then the response is image generation`() {
        promptInChat(tool = Tool.IMAGE_GENERATION)

        assertEquals(true, onScreen?.isImageGeneration)
    }

    @Test
    fun `when web search is the submitted tool then the response is not image generation`() {
        promptInChat(tool = Tool.WEB_SEARCH)

        assertEquals(false, onScreen?.isImageGeneration)
    }

    @Test
    fun `when an address bar image prompt is matched to the response its page started then the response is image generation`() {
        testee.onDuckAiPageVisible(tabId = "t1", url = HANDOVER_URL)
        idle()
        val id = onScreen?.id
        assertEquals(false, onScreen?.isImageGeneration)

        testee.onNativePromptSubmitted(tabId = "t1", browserMode = BrowserMode.REGULAR, selectedTool = Tool.IMAGE_GENERATION)
        testee.onDuckAiPageVisible(tabId = "t1", url = HANDOVER_URL)
        status("start_stream:new_prompt")

        assertEquals(id, onScreen?.id)
        assertEquals(true, onScreen?.isImageGeneration)
    }

    @Test
    fun `when the page starts an edit or retry after an image prompt then the new response is not image generation`() {
        promptInChat(tool = Tool.IMAGE_GENERATION)
        status("ready")
        switchToOtherSite(tabId = "t2")
        onChat(tabId = "t1", chatId = "A")

        status("start_stream:retry")

        assertEquals(false, onScreen?.isImageGeneration)
        assertEquals(false, onScreen?.done)
    }

    @Test
    fun `when the page regenerates a finished image response on screen then it is a new response that is not image generation`() {
        promptInChat(tool = Tool.IMAGE_GENERATION)
        val first = checkNotNull(onScreen)
        status("ready")

        status("start_stream:restart_stream")

        val regenerated = checkNotNull(onScreen)
        assertNotEquals(first.id, regenerated.id)
        assertFalse(regenerated.isImageGeneration)
        assertFalse(regenerated.done)
        assertEquals("A", regenerated.chatId)
    }

    @Test
    fun `when the page edits the last prompt after a finished response on screen then it is a new response`() {
        promptInChat()
        val first = checkNotNull(onScreen)
        status("ready")

        status("start_stream:edit_last_prompt")

        assertNotEquals(first.id, onScreen?.id)
    }

    @Test
    fun `when the page resyncs a stream still in progress then the response keeps its identity`() {
        promptInChat()
        val first = checkNotNull(onScreen)

        status("start_stream:restart_stream_reconnection")

        assertEquals(first.id, onScreen?.id)
    }

    @Test
    fun `when the page resyncs a finished stream on screen then the response keeps its identity`() {
        promptInChat()
        val first = checkNotNull(onScreen)
        status("ready")

        status("start_stream:restart_stream_reconnection")

        assertEquals(first.id, onScreen?.id)
    }

    @Test
    fun `when the response is in fire mode then it cannot notify`() {
        promptInChat(browserMode = BrowserMode.FIRE)

        assertEquals(false, onScreen?.canNotify)
        assertEquals(BrowserMode.FIRE, onScreen?.browserMode)
    }

    // --- On screen and away ---

    @Test
    fun `when app backgrounded while loading then the response is awaited`() {
        promptInChat()
        status("loading")

        testee.onClose()
        idle()

        assertEquals(listOf("cancel A", "await t1 A"), effects)
    }

    @Test
    fun `when user returns while loading and leaves again then it is awaited twice`() {
        promptInChat()
        status("loading")
        switchToOtherSite()
        onChat("t1", "A")
        switchToOtherSite()

        assertEquals(listOf("cancel A", "await t1 A", "cancel A", "wait cancelled t1", "await t1 A"), effects)
    }

    @Test
    fun `when user returns while loading then later statuses are not forwarded`() {
        promptInChat()
        status("loading")
        switchToOtherSite()
        onChat("t1", "A")
        status("streaming")

        assertEquals(listOf("cancel A", "await t1 A", "cancel A", "wait cancelled t1"), effects)
    }

    @Test
    fun `when ready on screen then leaving awaits nothing`() {
        promptInChat()
        status("ready")
        switchToOtherSite()

        assertEquals(listOf("cancel A"), effects)
    }

    @Test
    fun `when idle ready arrives before the stream then the response is still generating`() {
        promptInChat(streamStarted = false)
        status("ready")
        switchToOtherSite()

        assertEquals(listOf("cancel A", "await t1 A"), effects)
    }

    @Test
    fun `when stale ready arrives while away then it is not forwarded`() {
        promptInChat(streamStarted = false)
        switchToOtherSite()
        status("ready")

        assertEquals(listOf("cancel A", "await t1 A"), effects)
    }

    @Test
    fun `when away then page signals are forwarded`() {
        promptInChat()
        switchToOtherSite()
        status("streaming")
        status("start_stream:restart_stream_reconnection")
        status("error")
        status("ready")

        assertEquals(
            listOf(
                "cancel A",
                "await t1 A",
                "signal NONE",
                "signal CANCEL_ERROR_SETTLE",
                "signal START_ERROR_SETTLE",
                "signal NONE",
            ),
            effects,
        )
    }

    @Test
    fun `when the page restarts a stream on screen and the user leaves before it streams then ready is not a ready signal`() {
        promptInChat()
        status("start_stream:restart_stream_reconnection")
        switchToOtherSite()
        status("ready")

        assertEquals(listOf("cancel A", "await t1 A", "signal NONE"), effects)
    }

    @Test
    fun `when error on screen and the page retries then leaving awaits the response`() {
        promptInChat()
        status("error")
        status("start_stream:auto_retry_last_prompt")
        switchToOtherSite()

        assertEquals(listOf("cancel A", "await t1 A"), effects)
    }

    @Test
    fun `when returned after ready while away then a later leave awaits nothing`() {
        promptInChat()
        status("streaming")
        switchToOtherSite()
        status("ready")
        onChat("t1", "A")
        switchToOtherSite()

        assertEquals(listOf("cancel A", "await t1 A", "signal READY", "cancel A", "wait cancelled t1"), effects)
    }

    @Test
    fun `when the tab moves to another chat then the old response is left and the new chat's statuses do not reach it`() {
        promptInChat()
        status("loading")
        onChat("t1", "B")
        status("ready")

        assertEquals(listOf("cancel A", "cancel B", "await t1 A"), effects)
    }

    @Test
    fun `when the chat reopens in another tab then a later wait uses the new tab`() {
        promptInChat()
        status("loading")
        switchToOtherSite()
        onChat("t3", "A")
        switchToOtherSite()

        assertEquals("await t3 A", effects.last())
    }

    @Test
    fun `when the chat id appears after the prompt then the wait carries it`() {
        promptInChat(chatId = null)
        onChat("t1", "A")
        switchToOtherSite()

        assertEquals(listOf("cancel A", "await t1 A"), effects)
    }

    @Test
    fun `when stop tapped then leaving awaits nothing`() {
        promptInChat()
        status("loading")
        testee.onStopTapped("t1")
        idle()
        switchToOtherSite()

        assertEquals(listOf("cancel A"), effects)
    }

    @Test
    fun `when blocked then leaving awaits nothing`() {
        promptInChat()
        status("blocked")
        switchToOtherSite()

        assertEquals(listOf("cancel A"), effects)
    }

    @Test
    fun `when the next prompt is sent in the same tab then only the new response is awaited`() {
        promptInChat()
        status("ready")
        promptInChat()
        switchToOtherSite()

        assertEquals(listOf("cancel A", "cancel A", "await t1 A"), effects)
    }

    @Test
    fun `when a new prompt is sent while the previous one is generating then only the new one is awaited on leave`() {
        promptInChat()
        status("loading")
        promptInChat()
        switchToOtherSite()

        assertEquals(listOf("cancel A", "cancel A", "await t1 A"), effects)
    }

    @Test
    fun `when prompt is in fire mode then nothing is awaited and keep alive stays off`() {
        promptInChat(browserMode = BrowserMode.FIRE)
        switchToOtherSite()

        assertEquals(listOf("cancel A"), log)
    }

    // --- Feature gate ---

    @Test
    fun `when the setting is unavailable then nothing is tracked`() = assertNotTrackedWhen {
        userSettings.available = false
    }

    @Test
    fun `when the gate turns off mid-response then the response is dropped`() {
        promptInChat()
        status("loading")
        userSettings.available = false
        switchToOtherSite()
        userSettings.available = true
        onChat("t1", "A")

        assertEquals(listOf("cancel A", "cancelAll", "cancel A"), effects)
    }

    @Test
    fun `when the gate turns off while away then the wait and notification are cancelled and the response is no longer tracked`() {
        promptInChat()
        status("loading")
        switchToOtherSite()
        log.clear()

        userSettings.available = false
        status("streaming")
        userSettings.available = true
        onChat("t1", "A")

        assertEquals(listOf("cancel A", "wait cancelled t1", "keepAlive false", "cancelAll", "cancel A"), log)
    }

    @Test
    fun `when the chat comes on screen while the gate is off then a prompt after re-enabling starts on screen`() {
        userSettings.available = false
        idle()
        log.clear()
        onChat("t1", "A")
        userSettings.available = true
        testee.onNativePromptSubmitted(tabId = "t1", browserMode = BrowserMode.REGULAR, selectedTool = null)
        status("start_stream:new_prompt")
        switchToOtherSite()

        assertEquals(listOf("cancel A", "await t1 A"), effects)
    }

    // --- Eligibility ---

    @Test
    fun `when history off then left response is not awaited`() = assertNotTrackedWhen {
        userSettings.historyEnabled = false
    }

    @Test
    fun `when voice session active then left response is not awaited`() = assertNotTrackedWhen {
        whenever(voiceSessionStateManager.isVoiceSessionActive("t1")).thenReturn(true)
    }

    @Test
    fun `when automatic clearing includes chats then left response is not awaited`() = assertNotTrackedWhen {
        automaticallyCleared.value = setOf(ClearableData.DuckChats.AllForMode(BrowserMode.REGULAR))
    }

    @Test
    fun `when automatic clearing includes chats then the response cannot notify`() {
        automaticallyCleared.value = setOf(ClearableData.DuckChats.AllForMode(BrowserMode.REGULAR))
        promptInChat()

        assertEquals(false, onScreen?.canNotify)
    }

    @Test
    fun `when automatic clearing leaves chats then left response is awaited`() {
        automaticallyCleared.value = setOf(
            ClearableData.Tabs.AllForMode(BrowserMode.REGULAR),
            ClearableData.BrowserData.AllForMode(BrowserMode.REGULAR),
        )
        log.clear()
        promptInChat()
        status("loading")
        switchToOtherSite()

        assertEquals(listOf("cancel A", "await t1 A"), effects)
    }

    @Test
    fun `when automatic clearing of chats turns off then the next left response is awaited`() {
        automaticallyCleared.value = setOf(ClearableData.DuckChats.AllForMode(BrowserMode.REGULAR))
        promptInChat()
        status("ready")
        automaticallyCleared.value = emptySet()
        log.clear()
        promptInChat()
        status("loading")
        switchToOtherSite()

        assertEquals(listOf("cancel A", "await t1 A"), effects)
    }

    // --- Notification setting ---

    @Test
    fun `when the setting is off then leaving starts no wait and keep alive stays off`() {
        setNotifications(false)
        log.clear()
        promptInChat()
        status("loading")
        switchToOtherSite()

        assertEquals(listOf("cancel A"), log)
    }

    @Test
    fun `when the setting is off then the response is still tracked and turning it on while away awaits it`() {
        setNotifications(false)
        promptInChat()
        status("loading")
        switchToOtherSite()
        log.clear()

        setNotifications(true)

        assertEquals(listOf("keepAlive true", "await t1 A"), log)
    }

    @Test
    fun `when the setting turns off while away then the wait stops and keep alive turns off but the response stays tracked`() {
        promptInChat()
        status("loading")
        switchToOtherSite()
        log.clear()

        setNotifications(false)
        setNotifications(true)

        assertEquals(listOf("wait cancelled t1", "keepAlive false", "cancelAll", "keepAlive true", "await t1 A"), log)
    }

    @Test
    fun `when the wait finishes just as the setting turns off then nothing is posted`() {
        promptInChat()
        switchToOtherSite()

        userSettings.enabled = false
        readyMonitor.finish(WaitResult.Ready)
        idle()

        assertTrue(effects.none { it.startsWith("notify") })
    }

    @Test
    fun `when the setting turns off while the notification is being posted then it is cancelled after the post`() {
        promptInChat()
        switchToOtherSite()
        notifier.onNotify = { userSettings.enabled = false }
        log.clear()

        readyMonitor.finish(WaitResult.Ready)
        idle()

        assertEquals(listOf("notify t1 A", "cancelAll"), effects.filter { it.startsWith("notify") || it.startsWith("cancel") })
    }

    @Test
    fun `when the setting turns off then every notification is removed`() {
        log.clear()

        setNotifications(false)

        assertEquals(listOf("cancelAll"), effects)
    }

    @Test
    fun `when Chat History turns off then every notification is removed`() {
        log.clear()

        userSettings.historyEnabled = false
        idle()

        assertEquals(listOf("cancelAll"), effects)
    }

    @Test
    fun `when the setting turns on at startup then no notification is removed`() {
        assertTrue(log.none { it.startsWith("cancel") })
    }

    @Test
    fun `when the setting turns on then no notification is removed`() {
        setNotifications(false)
        log.clear()

        setNotifications(true)

        assertTrue(effects.none { it.startsWith("cancel") })
    }

    @Test
    fun `when the setting turns on after the response finished while away then nothing is awaited`() {
        setNotifications(false)
        promptInChat()
        switchToOtherSite()
        status("ready")
        log.clear()

        setNotifications(true)

        assertEquals(emptyList<String>(), log)
    }

    @Test
    fun `when the setting turns off and on after the wait found the response ready then nothing is awaited`() {
        promptInChat()
        switchToOtherSite()
        finishWait(WaitResult.Ready)
        log.clear()

        setNotifications(false)
        setNotifications(true)

        assertTrue(log.none { it.startsWith("await") || it.startsWith("notify") })
    }

    @Test
    fun `when a status arrives while away without a wait then it is not forwarded`() {
        userSettings.available = false
        idle()
        log.clear()
        promptInChat()
        switchToOtherSite()
        status("streaming")

        assertEquals(listOf("cancel A"), log)
    }

    // --- Notifier failures ---

    @Test
    fun `when the notifier throws then later actions still go through and keep alive still updates`() {
        notifier.cancelFailure = IllegalStateException("notifier failure")

        promptInChat()
        status("streaming")
        switchToOtherSite()
        onChat("t1", "A")
        switchToOtherSite()
        status("ready")
        onChat("t1", "A")

        assertEquals(
            listOf(
                "cancel A failed",
                "keepAlive true",
                "await t1 A",
                "cancel A failed",
                "wait cancelled t1",
                "await t1 A",
                "signal READY",
                "cancel A failed",
                "wait cancelled t1",
                "keepAlive false",
            ),
            log,
        )
    }

    @Test
    fun `when the notifier throws CancellationException then later actions and clears still go through`() {
        notifier.cancelFailure = CancellationException("notifier timeout")

        promptInChat()
        switchToOtherSite()
        val logOnReturn = clear(ClearableData.DuckChats.All)
        promptInChat()

        assertEquals(
            listOf(
                "cancel A failed",
                "keepAlive true",
                "await t1 A",
                "cancelAll failed",
                "wait cancelled t1",
                "keepAlive false",
            ),
            logOnReturn,
        )
        assertEquals("keepAlive true", log.last())
    }

    @Test
    fun `when the notifier throws CancellationException then a clear still aborts every response`() {
        notifier.cancelFailure = CancellationException("notifier timeout")
        promptInChat(tabId = "t1", chatId = "A")
        promptInChat(tabId = "t2", chatId = "B")
        switchToOtherSite(tabId = "t3")
        log.clear()

        val logOnReturn = clear(ClearableData.DuckChats.All)

        assertEquals(
            listOf("cancelAll failed", "wait cancelled t1", "wait cancelled t2", "keepAlive false"),
            logOnReturn,
        )
    }

    @Test
    fun `when the notifier throws on ready then keep alive still turns off`() {
        notifier.notifyFailure = RuntimeException("notify failed")
        promptInChat()
        switchToOtherSite()

        finishWait(WaitResult.Ready)

        assertEquals(listOf("cancel A", "keepAlive true", "await t1 A", "keepAlive false"), log)
    }

    // --- Away and back ---

    @Test
    fun `when the prompt reaches the page after the app was backgrounded then the user is away`() {
        onChat(tabId = "t1", chatId = null)
        testee.onClose()
        testee.onNativePromptSubmitted(tabId = "t1", browserMode = BrowserMode.REGULAR, selectedTool = null)
        status("start_stream:new_prompt")
        testee.onOpen(isFreshLaunch = false)
        testee.onLaunchLandingResolved(tabId = "t1", url = chatUrl("A"))
        idle()

        assertEquals(listOf("await t1 null", "signal CANCEL_ERROR_SETTLE", "cancel A", "wait cancelled t1"), effects)
    }

    @Test
    fun `when the prompt reaches the page after the tab was switched then the user is away`() {
        onChat(tabId = "t1", chatId = null)
        switchToOtherSite()
        testee.onNativePromptSubmitted(tabId = "t1", browserMode = BrowserMode.REGULAR, selectedTool = null)
        status("start_stream:new_prompt")
        onChat(tabId = "t1", chatId = "A")

        assertEquals(listOf("await t1 null", "signal CANCEL_ERROR_SETTLE", "cancel A", "wait cancelled t1"), effects)
    }

    @Test
    fun `when an address bar prompt page loads and the app is backgrounded then it is awaited once`() {
        testee.onDuckAiPageVisible(tabId = "t1", url = HANDOVER_URL)
        testee.onClose()
        testee.onDuckAiPageVisible(tabId = "t1", url = HANDOVER_URL)
        testee.onNativePromptSubmitted(tabId = "t1", browserMode = BrowserMode.REGULAR, selectedTool = null)
        status("start_stream:new_prompt")
        idle()

        assertEquals(listOf("await t1 null", "signal CANCEL_ERROR_SETTLE"), effects)
    }

    @Test
    fun `when an address bar prompt page loads in a fire tab then nothing is awaited and keep alive stays off`() = runTest {
        whenever(fireTabRepository.getTab("t1")).thenReturn(TabEntity(tabId = "t1"))
        testee.onDuckAiPageVisible(tabId = "t1", url = HANDOVER_URL)
        testee.onClose()
        idle()

        assertEquals(emptyList<String>(), log)
    }

    @Test
    fun `when a handover page loads without a query then nothing is tracked`() {
        testee.onDuckAiPageVisible(tabId = "t1", url = "$DUCK_AI_URL?prompt=1")
        testee.onClose()
        idle()

        assertEquals(emptyList<String>(), log)
    }

    @Test
    fun `when the app reopens on the chat then the wait and notification are cancelled`() {
        promptInChat()
        status("loading")
        testee.onClose()
        testee.onOpen(isFreshLaunch = false)
        testee.onLaunchLandingResolved(tabId = "t1", url = chatUrl("A"))
        idle()

        assertEquals(listOf("cancel A", "cancel A"), effects)
    }

    @Test
    fun `when user returns still generating then keep alive stays on`() {
        promptInChat()
        status("loading")
        switchToOtherSite()
        onChat("t1", "A")

        assertEquals(listOf("cancel A", "keepAlive true", "await t1 A", "cancel A", "wait cancelled t1"), log)
    }

    @Test
    fun `when user returns after ready while away then keep alive turns off`() {
        promptInChat()
        status("streaming")
        switchToOtherSite()
        status("ready")
        onChat("t1", "A")

        assertEquals(
            listOf(
                "cancel A",
                "keepAlive true",
                "await t1 A",
                "signal READY",
                "cancel A",
                "wait cancelled t1",
                "keepAlive false",
            ),
            log,
        )
    }

    @Test
    fun `when user returns while still generating then ready on screen turns keep alive off`() {
        promptInChat()
        status("loading")
        switchToOtherSite()
        onChat("t1", "A")
        status("ready")

        assertEquals(listOf("cancel A", "keepAlive true", "await t1 A", "cancel A", "wait cancelled t1", "keepAlive false"), log)
    }

    @Test
    fun `when the user returns after the wait timed out then the notification is still cancelled`() {
        promptInChat(chatId = null)
        switchToOtherSite()
        findChatId("A")
        finishWait(WaitResult.TimedOut)
        log.clear()

        onChat("t1", "A")

        assertEquals(listOf("cancel A"), effects)
    }

    // --- Clearing ---

    @Test
    fun `when fire chats are cleared then the regular response's wait keeps running`() {
        leaveRegularAAndFireB()

        clear(ClearableData.DuckChats.AllForMode(BrowserMode.FIRE))
        finishWait(WaitResult.Ready)

        assertEquals(listOf("cancelAll FIRE", "notify t1 A", "keepAlive false"), log)
    }

    @Test
    fun `when selected chats are cleared then only that chat in that mode is cancelled`() {
        leaveRegularAAndFireB()

        clear(ClearableData.DuckChats.SelectedForMode(setOf(chatUrl("A"), chatUrl("B")), BrowserMode.REGULAR))

        assertEquals(listOf("cancel A", "cancel B", "wait cancelled t1", "keepAlive false"), log)
    }

    @Test
    fun `when all chats are cleared then the regular response's wait and notification are cancelled`() {
        leaveRegularAAndFireB()

        clear(ClearableData.DuckChats.All)

        assertEquals(listOf("cancelAll", "wait cancelled t1", "keepAlive false"), log)
    }

    @Test
    fun `when tabs and browser data are cleared then nothing is cancelled`() {
        leaveRegularAAndFireB()

        clear(ClearableData.Tabs.AllForMode(BrowserMode.FIRE), ClearableData.BrowserData.AllForMode(BrowserMode.FIRE))

        assertEquals(emptyList<String>(), log)
    }

    @Test
    fun `when onClearData returns then the wait was cancelled and cancel ran`() {
        promptInChat()
        switchToOtherSite()
        log.clear()

        val logOnReturn = clear(ClearableData.DuckChats.All)

        assertEquals(listOf("cancelAll", "wait cancelled t1", "keepAlive false"), logOnReturn)
    }

    @Test
    fun `when tracking aborted before chat id is known then nothing is cancelled`() {
        promptInChat(chatId = null)
        switchToOtherSite()
        log.clear()

        clear(ClearableData.DuckChats.All)

        assertEquals(listOf("cancelAll", "wait cancelled t1", "keepAlive false"), log)
    }

    @Test
    fun `when the wait found the chat id and that chat is cleared then the wait and its notification are cancelled`() {
        promptInChat(chatId = null)
        switchToOtherSite()
        findChatId("A")
        log.clear()

        clear(ClearableData.DuckChats.SelectedForMode(setOf(chatUrl("A")), BrowserMode.REGULAR))

        assertEquals(listOf("cancel A", "wait cancelled t1", "keepAlive false"), log)
    }

    @Test
    fun `when the wait found the chat id and the page deletes that chat then the wait and its notification are cancelled`() {
        promptInChat(chatId = null)
        switchToOtherSite()
        findChatId("A")
        log.clear()

        testee.onChatDeleted("A", BrowserMode.REGULAR)
        idle()

        assertEquals(listOf("cancel A", "wait cancelled t1", "keepAlive false"), log)
    }

    @Test
    fun `when the chat on screen is deleted then nothing is awaited and a later leave awaits nothing`() {
        promptInChat()
        status("loading")
        testee.onChatDeleted("A", BrowserMode.REGULAR)
        idle()
        switchToOtherSite()

        assertEquals(listOf("cancel A", "cancel A"), effects)
    }

    @Test
    fun `when the page deletes a chat then its wait and notification are cancelled and it is no longer tracked`() {
        promptInChat()
        status("loading")
        switchToOtherSite()
        log.clear()

        testee.onChatDeleted("A", BrowserMode.REGULAR)
        idle()
        onChat("t1", "A")

        assertEquals(listOf("cancel A", "wait cancelled t1", "keepAlive false", "cancel A"), log)
    }

    @Test
    fun `when the page deletes a chat in fire mode then the regular response with that chat is untouched`() {
        // Both responses start without a chat ID, so each keeps its own tab until chat A shows up in t2 and they both match it.
        promptInChat(tabId = "t1", chatId = null)
        switchToOtherSite(tabId = "t3")
        promptInChat(tabId = "t2", chatId = null, browserMode = BrowserMode.FIRE)
        onChat("t1", "A")
        onChat("t2", "A")
        switchToOtherSite(tabId = "t3")
        log.clear()

        testee.onChatDeleted("A", BrowserMode.FIRE)
        idle()
        onChat("t1", "A")

        assertEquals(listOf("cancel A", "cancel A", "wait cancelled t2"), log)
    }

    @Test
    fun `when the page deletes all chats in fire mode then the regular response's wait keeps running`() {
        leaveRegularAAndFireB()

        testee.onAllChatsDeleted(BrowserMode.FIRE)
        idle()
        finishWait(WaitResult.Ready)

        assertEquals(listOf("cancelAll FIRE", "notify t1 A", "keepAlive false"), log)
    }

    // --- Notification removal without a tracked response ---

    @Test
    fun `when an untracked chat comes on screen then its notification is cancelled`() {
        onChat("t1", "A")

        assertEquals(listOf("cancel A"), log)
    }

    @Test
    fun `when an untracked chat comes on screen while tracking is off then its notification is cancelled`() {
        userSettings.available = false
        idle()
        log.clear()

        onChat("t1", "A")

        assertEquals(listOf("cancel A"), log)
    }

    @Test
    fun `when the app reopens on an untracked chat then its notification is cancelled again`() {
        onChat("t1", "A")
        testee.onClose()
        testee.onOpen(isFreshLaunch = false)
        testee.onLaunchLandingResolved(tabId = "t1", url = chatUrl("A"))
        idle()

        assertEquals(listOf("cancel A", "cancel A"), log)
    }

    @Test
    fun `when a new chat without an id comes on screen then nothing is cancelled`() {
        onChat("t1", chatId = null)

        assertEquals(emptyList<String>(), log)
    }

    @Test
    fun `when an untracked chat is deleted then its notification is cancelled`() {
        testee.onChatDeleted("A", BrowserMode.REGULAR)
        idle()

        assertEquals(listOf("cancel A"), log)
    }

    @Test
    fun `when all chats are deleted then that mode's notifications are cancelled`() {
        testee.onAllChatsDeleted(BrowserMode.REGULAR)
        idle()

        assertEquals(listOf("cancelAll REGULAR"), log)
    }

    @Test
    fun `when chats are deleted while tracking is off then notifications are still cancelled`() {
        userSettings.available = false
        idle()
        log.clear()

        testee.onChatDeleted("A", BrowserMode.REGULAR)
        testee.onAllChatsDeleted(BrowserMode.REGULAR)
        idle()

        assertEquals(listOf("cancel A", "cancelAll REGULAR"), log)
    }

    @Test
    fun `when fire chats are deleted then fire notifications are cancelled`() {
        testee.onChatDeleted("A", BrowserMode.FIRE)
        testee.onAllChatsDeleted(BrowserMode.FIRE)
        idle()

        assertEquals(listOf("cancel A", "cancelAll FIRE"), log)
    }

    @Test
    fun `when all Duck ai chats are cleared then every notification is cancelled before onClearData returns`() {
        assertEquals(listOf("cancelAll"), clear(ClearableData.DuckChats.All))
    }

    @Test
    fun `when regular Duck ai chats are cleared then regular notifications are cancelled before onClearData returns`() {
        assertEquals(listOf("cancelAll REGULAR"), clear(ClearableData.DuckChats.AllForMode(BrowserMode.REGULAR)))
    }

    @Test
    fun `when selected regular chats are cleared then each one's notification is cancelled before onClearData returns`() {
        val logOnReturn = clear(ClearableData.DuckChats.SelectedForMode(setOf(chatUrl("A"), chatUrl("B"), OTHER_URL), BrowserMode.REGULAR))

        assertEquals(listOf("cancel A", "cancel B"), logOnReturn)
    }

    @Test
    fun `when chats are cleared while tracking is off then notifications are still cancelled`() {
        userSettings.available = false
        idle()
        log.clear()

        assertEquals(listOf("cancelAll"), clear(ClearableData.DuckChats.All))
    }

    @Test
    fun `when fire chats are cleared then fire notifications are cancelled`() {
        val logOnReturn = clear(
            ClearableData.DuckChats.AllForMode(BrowserMode.FIRE),
            ClearableData.DuckChats.SelectedForMode(setOf(chatUrl("A")), BrowserMode.FIRE),
        )

        assertEquals(listOf("cancelAll FIRE", "cancel A"), logOnReturn)
    }

    // --- Keep-alive ---

    @Test
    fun `when prompt starts on screen then keep alive on`() {
        promptInChat()

        assertEquals(listOf("cancel A", "keepAlive true"), log)
    }

    @Test
    fun `when ready on screen then keep alive off`() {
        promptInChat()
        status("ready")

        assertEquals(listOf("cancel A", "keepAlive true", "keepAlive false"), log)
    }

    @Test
    fun `when stop tapped on screen then keep alive off`() {
        promptInChat()
        status("loading")
        testee.onStopTapped("t1")
        idle()
        testee.onStopTapped("t1")
        idle()

        assertEquals(listOf("cancel A", "keepAlive true", "keepAlive false"), log)
    }

    @Test
    fun `when user leaves while generating then await starts and keep alive never turns off`() {
        promptInChat()
        status("loading")
        switchToOtherSite()

        assertEquals(listOf("cancel A", "keepAlive true", "await t1 A"), log)
    }

    @Test
    fun `when the wait finishes then keep alive off`() {
        promptInChat()
        switchToOtherSite()

        finishWait(WaitResult.Stopped)

        assertEquals(listOf("cancel A", "keepAlive true", "await t1 A", "keepAlive false"), log)
    }

    @Test
    fun `when the page restarts a finished response on screen then keep alive on again`() {
        promptInChat()
        status("ready")
        status("start_stream:retry_last_prompt")

        assertEquals(listOf("cancel A", "keepAlive true", "keepAlive false", "keepAlive true"), log)
    }

    @Test
    fun `when the chat on screen is deleted while generating then keep alive off`() {
        promptInChat()
        status("loading")
        testee.onChatDeleted("A", BrowserMode.REGULAR)
        idle()

        assertEquals(listOf("cancel A", "keepAlive true", "cancel A", "keepAlive false"), log)
    }

    @Test
    fun `when the gate turns off while generating on screen then keep alive off`() {
        promptInChat()
        status("loading")
        userSettings.available = false
        status("streaming")

        assertEquals(listOf("cancel A", "keepAlive true", "keepAlive false", "cancelAll"), log)
    }

    @Test
    fun `when a new prompt replaces a generating response in the tab then keep alive stays on until the new one is ready`() {
        promptInChat()
        status("loading")
        promptInChat()
        status("ready")

        assertEquals(listOf("cancel A", "keepAlive true", "cancel A", "keepAlive false"), log)
    }

    @Test
    fun `when a prompt starts in an unselected tab then it is awaited`() {
        onChat(tabId = "t1", chatId = null)
        switchToOtherSite()
        testee.onNativePromptSubmitted(tabId = "t1", browserMode = BrowserMode.REGULAR, selectedTool = null)
        idle()

        assertEquals(listOf("keepAlive true", "await t1 null"), log)
    }

    // --- Streams the page starts ---

    @Test
    fun `when the page starts a stream with no tracked response then a response is tracked`() {
        onChat("t1", "A")
        status("start_stream:edit_last_prompt")

        assertEquals(listOf("cancel A", "keepAlive true"), log)

        switchToOtherSite()

        assertEquals(listOf("cancel A", "await t1 A"), effects)
    }

    @Test
    fun `when the page starts a stream in fire mode then nothing is awaited and keep alive stays off`() {
        onChat("t1", "A")
        testee.onResponseState(tabId = "t1", status = "start_stream:edit_last_prompt", browserMode = BrowserMode.FIRE)
        idle()
        switchToOtherSite()

        assertEquals(listOf("cancel A"), log)
    }

    @Test
    fun `when the tab moves to another chat and the page starts a stream then a new response is tracked and the old one stays left`() {
        promptInChat()
        status("loading")
        onChat("t1", "B")
        status("start_stream:new_prompt")
        switchToOtherSite()

        assertEquals(listOf("cancel A", "keepAlive true", "cancel B", "await t1 A", "await t1 B"), log)
    }

    @Test
    fun `when the page starts a stream while the app is closed then it is awaited`() {
        onChat("t1", "A")
        testee.onClose()
        status("start_stream:auto_retry_last_prompt")

        assertEquals(listOf("cancel A", "keepAlive true", "await t1 null", "signal CANCEL_ERROR_SETTLE"), log)
    }

    @Test
    fun `when the page starts a stream in an unselected tab then it is awaited`() {
        onChat("t1", "A")
        switchToOtherSite()
        status("start_stream:auto_retry_last_prompt")

        assertEquals(listOf("cancel A", "keepAlive true", "await t1 null", "signal CANCEL_ERROR_SETTLE"), log)
    }

    @Test
    fun `when the page starts a reconnection with no tracked response then nothing is tracked`() {
        onChat("t1", "A")
        log.clear()
        status("start_stream:restart_stream_reconnection")

        assertEquals(emptyList<String>(), log)

        switchToOtherSite()

        assertEquals(emptyList<String>(), log)
    }

    @Test
    fun `when a reconnection arrives for a tracked response then it counts as progress`() {
        promptInChat()
        status("ready")
        status("start_stream:restart_stream_reconnection")
        switchToOtherSite()

        assertEquals(listOf("cancel A", "await t1 A"), effects)
    }

    // --- Wait results ---

    @Test
    fun `when the wait is Ready then notify with the original tab`() {
        promptInChat()
        switchToOtherSite()

        finishWait(WaitResult.Ready)

        assertEquals(listOf("cancel A", "keepAlive true", "await t1 A", "notify t1 A", "keepAlive false"), log)
        verifyNoInteractions(pixels)
    }

    @Test
    fun `when the wait is Ready without a chat id then nothing notified`() {
        promptInChat(chatId = null)
        switchToOtherSite()

        finishWait(WaitResult.Ready)

        assertEquals(listOf("keepAlive true", "await t1 null", "keepAlive false"), log)
    }

    @Test
    fun `when the wait times out then pixel sent`() {
        promptInChat()
        switchToOtherSite()

        finishWait(WaitResult.TimedOut)

        verify(pixels).reportResponseReadyWaitTimedOut()
        assertEquals(listOf("cancel A", "keepAlive true", "await t1 A", "keepAlive false"), log)
    }

    @Test
    fun `when the wait is Stopped then no notification and no pixel`() {
        promptInChat()
        switchToOtherSite()

        finishWait(WaitResult.Stopped)

        assertEquals(listOf("cancel A", "keepAlive true", "await t1 A", "keepAlive false"), log)
        verifyNoInteractions(pixels)
    }

    @Test
    fun `when a Ready result arrives after the user returned then nothing is notified`() {
        finishAfterReturn(WaitResult.Ready)

        assertTrue(log.none { it.startsWith("notify") })
    }

    @Test
    fun `when a TimedOut result arrives after the user returned then no pixel is sent`() {
        finishAfterReturn(WaitResult.TimedOut)

        verify(pixels, never()).reportResponseReadyWaitTimedOut()
    }

    private fun finishAfterReturn(result: WaitResult) {
        promptInChat()
        switchToOtherSite()

        // The result is queued behind the return, so the return is handled first.
        readyMonitor.finish(result)
        testee.onSelectedTabChanged(tabId = "t1", url = chatUrl("A"))
        idle()
    }

    @Test
    fun `when the user leaves twice then only the second wait's result counts`() {
        promptInChat()
        switchToOtherSite()

        // The first result is queued behind the return and the second leave.
        readyMonitor.finish(WaitResult.Ready, index = 0)
        testee.onSelectedTabChanged(tabId = "t1", url = chatUrl("A"))
        testee.onSelectedTabChanged(tabId = "t2", url = OTHER_URL)
        idle()

        assertEquals(listOf("cancel A", "keepAlive true", "await t1 A", "cancel A", "await t1 A"), log)

        finishWait(WaitResult.Ready, index = 1)

        assertEquals(listOf("notify t1 A", "keepAlive false"), log.drop(5))
    }

    @Test
    fun `when the user returns while the ready notification is being posted then the notification is cancelled after it is posted`() {
        promptInChat()
        switchToOtherSite()

        readyMonitor.finish(WaitResult.Ready)
        runCurrent()
        onChat("t1", "A")
        idle()

        assertEquals(listOf("cancel A", "await t1 A", "notify t1 A", "cancel A"), effects)
    }

    private class FakeReadyMonitor(private val log: MutableList<String>) : DuckAiResponseReadyMonitor {
        val waits = mutableListOf<CompletableDeferred<WaitResult>>()
        private val chatIdCallbacks = mutableListOf<suspend (String) -> Unit>()

        override suspend fun await(
            tabId: String,
            chatId: String?,
            signals: ReceiveChannel<PageSignal>,
            settings: ResponseReadyNotificationsRemoteSettings,
            onChatIdFound: suspend (String) -> Unit,
        ): WaitResult = coroutineScope {
            log += "await $tabId $chatId"
            val result = CompletableDeferred<WaitResult>()
            waits += result
            chatIdCallbacks += onChatIdFound
            val signalLog = launch { for (signal in signals) log += "signal $signal" }
            try {
                // Logs when the wait is cancelled, not when its coroutine next runs on the IO dispatcher.
                suspendCancellableCoroutine { continuation ->
                    continuation.invokeOnCancellation { log += "wait cancelled $tabId" }
                    result.invokeOnCompletion { continuation.resume(result.getCompleted()) }
                }
            } finally {
                signalLog.cancel()
            }
        }

        suspend fun findChatId(chatId: String, index: Int = chatIdCallbacks.lastIndex) {
            chatIdCallbacks[index](chatId)
        }

        fun finish(result: WaitResult, index: Int = waits.lastIndex) {
            waits[index].complete(result)
        }
    }

    private class FakeNotifier(private val log: MutableList<String>) : DuckAiResponseReadyNotifier {
        var notifyFailure: Exception? = null
        var onNotify: () -> Unit = {}
        var cancelFailure: Exception? = null

        override suspend fun notifyReady(tabId: String, chatId: String, browserMode: BrowserMode) {
            // Suspends like posting a real notification would, so ordering bugs show.
            delay(1)
            notifyFailure?.let { throw it }
            onNotify()
            log += "notify $tabId $chatId"
        }

        override suspend fun cancel(chatId: String) {
            // Suspends, so a test fails if onClearData returns before the cancellation finished.
            yield()
            cancelFailure?.let {
                log += "cancel $chatId failed"
                throw it
            }
            log += "cancel $chatId"
        }

        override suspend fun cancelAll(browserMode: BrowserMode?) {
            yield()
            val entry = listOfNotNull("cancelAll", browserMode?.name).joinToString(" ")
            cancelFailure?.let {
                log += "$entry failed"
                throw it
            }
            log += entry
        }
    }

    private class FakeUserSettings : ResponseReadyNotificationsUserSettings {
        override val state = MutableStateFlow(State.HIDDEN)
        var available = true
            set(value) {
                field = value
                update()
            }
        var historyEnabled = true
            set(value) {
                field = value
                update()
            }
        var enabled = true
            set(value) {
                field = value
                update()
            }

        override suspend fun tryEnable(): Boolean {
            enabled = true
            return state.value == State.ON
        }
        override suspend fun disable() {
            enabled = false
        }

        private fun update() {
            state.value = when {
                !available -> State.HIDDEN
                !historyEnabled -> State.NEEDS_CHAT_HISTORY
                enabled -> State.ON
                else -> State.OFF
            }
        }
    }

    private class FakeServiceController(private val log: MutableList<String>) : DuckAiRespondingServiceController {
        override fun setKeepAliveOnLeave(enabled: Boolean) {
            log += "keepAlive $enabled"
        }
    }

    private companion object {
        const val DUCK_AI_URL = "https://duck.ai/"
        const val OTHER_URL = "https://example.com/"
        const val HANDOVER_URL = "$DUCK_AI_URL?q=hi&prompt=1"

        fun chatUrl(chatId: String?) = if (chatId == null) DUCK_AI_URL else "$DUCK_AI_URL?chatID=$chatId"
    }
}
