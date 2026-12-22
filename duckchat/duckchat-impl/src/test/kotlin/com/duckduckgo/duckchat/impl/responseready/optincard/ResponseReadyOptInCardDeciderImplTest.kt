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

package com.duckduckgo.duckchat.impl.responseready.optincard

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.utils.CurrentTimeProvider
import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import com.duckduckgo.duckchat.impl.models.Tool
import com.duckduckgo.duckchat.impl.pendingresponse.DuckAiPendingResponseTracker
import com.duckduckgo.duckchat.impl.pendingresponse.OnScreenResponse
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixels
import com.duckduckgo.duckchat.impl.repository.DuckChatFeatureRepository
import com.duckduckgo.duckchat.impl.responseready.ResponseReadyNotificationsUserSettings
import com.duckduckgo.duckchat.impl.responseready.ResponseReadyNotificationsUserSettings.State
import com.duckduckgo.duckchat.impl.responseready.optincard.ResponseReadyOptInCardDecider.RefusalReason
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.time.LocalDateTime
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class ResponseReadyOptInCardDeciderImplTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule(StandardTestDispatcher())

    private val scheduler get() = coroutineRule.testScope.testScheduler
    private val tracker = FakeTracker()
    private val userSettings = FakeUserSettings()
    private val killSwitch = ObservableToggle(FakeFeatureToggleFactory.create(DuckChatFeature::class.java).responseReadyOptInCard())
    private val feature: DuckChatFeature = mock { on { responseReadyOptInCard() } doReturn killSwitch }
    private val everEnabled = MutableStateFlow(false)
    private val repository: DuckChatFeatureRepository = mock()
    private val preferences = InMemoryPreferencesDataStore()
    private val pixels: DuckChatPixels = mock()
    private val scheduleStore = OptInCardScheduleStore(preferences)
    private val clock = object : CurrentTimeProvider {
        override fun elapsedRealtime(): Long = scheduler.currentTime
        override fun currentTimeMillis(): Long = START + scheduler.currentTime
        override fun localDateTimeNow(): LocalDateTime = throw UnsupportedOperationException()
    }

    private var cardTabs: Set<String> = emptySet()
    private var nextId = 0L

    private lateinit var testee: ResponseReadyOptInCardDeciderImpl

    @Before
    fun setup() {
        whenever(repository.observeResponseNotificationsEverEnabled()).thenReturn(everEnabled)
        setKillSwitch(on = true)
        testee = startDecider(tracker, feature, scheduleStore) { cardTabs = it }
    }

    private fun startDecider(
        tracker: DuckAiPendingResponseTracker,
        feature: DuckChatFeature,
        scheduleStore: OptInCardScheduleStore,
        onCardTabs: (Set<String>) -> Unit,
    ): ResponseReadyOptInCardDeciderImpl {
        val decider = ResponseReadyOptInCardDeciderImpl(
            tracker = tracker,
            userSettings = userSettings,
            duckChatFeature = lazy { feature },
            duckChatFeatureRepository = repository,
            scheduleStore = scheduleStore,
            currentTimeProvider = clock,
            pixels = pixels,
            dispatchers = coroutineRule.testDispatcherProvider,
            appCoroutineScope = coroutineRule.testScope,
        )
        decider.onCreate(mock())
        coroutineRule.testScope.launch { decider.cardTabIds.collect(onCardTabs) }
        scheduler.runCurrent()
        return decider
    }

    private fun setKillSwitch(on: Boolean, settings: String? = null) {
        killSwitch.store(Toggle.State(enable = on, settings = settings))
    }

    private fun advance(duration: Duration) {
        scheduler.advanceTimeBy(duration.inWholeMilliseconds)
        scheduler.runCurrent()
    }

    private fun generating(
        tabId: String = "t1",
        chatId: String? = "A",
        tool: Tool? = null,
        browserMode: BrowserMode = BrowserMode.REGULAR,
        canNotify: Boolean = browserMode == BrowserMode.REGULAR,
    ): OnScreenResponse {
        val response = OnScreenResponse(
            id = nextId++,
            tabId = tabId,
            chatId = chatId,
            browserMode = browserMode,
            isImageGeneration = tool == Tool.IMAGE_GENERATION,
            canNotify = canNotify,
            done = false,
        )
        onScreen(response)
        return response
    }

    private fun onScreen(response: OnScreenResponse?) {
        tracker.onScreenResponse.value = response
        scheduler.runCurrent()
    }

    private fun longResponse(tabId: String = "t1", chatId: String? = "A") {
        generating(tabId = tabId, chatId = chatId)
        advance(LONG_RESPONSE)
    }

    private fun storedSchedule(): OptInCardSchedule {
        var schedule: OptInCardSchedule? = null
        coroutineRule.testScope.launch { schedule = scheduleStore.schedule.first() }
        scheduler.runCurrent()
        return checkNotNull(schedule)
    }

    private fun storeSchedule(schedule: OptInCardSchedule) {
        coroutineRule.testScope.launch { scheduleStore.update { schedule } }
        scheduler.runCurrent()
    }

    // --- Trigger ---

    @Test
    fun `when an image generation is on screen then the card shows at once`() {
        generating(tool = Tool.IMAGE_GENERATION)

        assertEquals(setOf("t1"), cardTabs)
        assertEquals(1, storedSchedule().shownCount)
    }

    @Test
    fun `when an address bar prompt turns out to be image generation then the card shows at once`() {
        val response = generating()
        advance(1.seconds)

        onScreen(response.copy(isImageGeneration = true))

        assertEquals(setOf("t1"), cardTabs)
        assertEquals(1, storedSchedule().shownCount)
    }

    @Test
    fun `when the response finishes while its show is being recorded then the show still completes`() {
        val writeGate = CompletableDeferred<Unit>()
        preferences.writeGate = writeGate
        val response = generating(tool = Tool.IMAGE_GENERATION)

        onScreen(response.copy(done = true))
        preferences.writeGate = null
        writeGate.complete(Unit)
        scheduler.runCurrent()

        assertEquals(setOf("t1"), cardTabs)
        assertEquals(1, storedSchedule().shownCount)
    }

    @Test
    fun `when a plain response is still generating at longResponseSeconds then the card shows, and not before`() {
        generating()

        advance(LONG_RESPONSE - 1.milliseconds)
        assertEquals(emptySet<String>(), cardTabs)

        advance(1.milliseconds)
        assertEquals(setOf("t1"), cardTabs)
    }

    @Test
    fun `when longResponseSeconds is set remotely then the trigger follows it`() {
        setKillSwitch(on = true, settings = """{"longResponseSeconds":3}""")
        generating()

        advance(3.seconds)

        assertEquals(setOf("t1"), cardTabs)
    }

    @Test
    fun `when the response finishes before longResponseSeconds then nothing is shown or counted`() {
        val response = generating()
        advance(5.seconds)

        onScreen(response.copy(done = true))
        advance(1.days)

        assertEquals(emptySet<String>(), cardTabs)
        assertEquals(OptInCardSchedule(), storedSchedule())
    }

    @Test
    fun `when the user leaves before longResponseSeconds then nothing is shown`() {
        generating()
        advance(5.seconds)

        onScreen(null)
        advance(1.days)

        assertEquals(emptySet<String>(), cardTabs)
        assertEquals(OptInCardSchedule(), storedSchedule())
    }

    @Test
    fun `when the user comes back mid-stream then the clock starts again from the return`() {
        val response = generating()
        advance(5.seconds)
        onScreen(null)
        advance(5.seconds)

        onScreen(response)
        advance(LONG_RESPONSE - 1.milliseconds)
        assertEquals(emptySet<String>(), cardTabs)

        advance(1.milliseconds)
        assertEquals(setOf("t1"), cardTabs)
    }

    @Test
    fun `when the new chat gets its id while generating then the clock keeps running`() {
        val response = generating(chatId = null)
        advance(5.seconds)

        onScreen(response.copy(chatId = "A"))
        advance(5.seconds)

        assertEquals(setOf("t1"), cardTabs)
    }

    @Test
    fun `when a response is evaluated then coming back to it evaluates nothing more`() {
        val response = generating(tool = Tool.IMAGE_GENERATION)
        val afterFirst = storedSchedule()

        onScreen(null)
        onScreen(response)
        advance(1.days)

        assertEquals(afterFirst, storedSchedule())
    }

    // --- Eligibility ---

    private fun assertNeverShows(setup: () -> Unit) {
        setup()
        scheduler.runCurrent()

        longResponse()
        generating(tool = Tool.IMAGE_GENERATION)

        assertEquals(emptySet<String>(), cardTabs)
        assertEquals(OptInCardSchedule(), storedSchedule())
        verify(pixels, never()).reportResponseReadyOptInCardShown()
    }

    @Test
    fun `when the response is in a fire tab then nothing is shown or counted`() {
        generating(browserMode = BrowserMode.FIRE)
        advance(LONG_RESPONSE)
        generating(browserMode = BrowserMode.FIRE, tool = Tool.IMAGE_GENERATION)

        assertEquals(emptySet<String>(), cardTabs)
        assertEquals(OptInCardSchedule(), storedSchedule())
    }

    @Test
    fun `when the response can't notify, such as in a voice session, then nothing is shown or counted`() {
        generating(canNotify = false)
        advance(LONG_RESPONSE)

        assertEquals(emptySet<String>(), cardTabs)
        assertEquals(OptInCardSchedule(), storedSchedule())
    }

    @Test
    fun `when Chat History is off then nothing is shown or counted`() = assertNeverShows(
        setup = { userSettings.state.value = State.NEEDS_CHAT_HISTORY },
    )

    @Test
    fun `when the setting is hidden then nothing is shown or counted`() = assertNeverShows(setup = { userSettings.state.value = State.HIDDEN })

    @Test
    fun `when the setting is on then nothing is shown or counted`() = assertNeverShows(setup = { userSettings.state.value = State.ON })

    @Test
    fun `when the setting was ever enabled then nothing is shown or counted`() = assertNeverShows(setup = { everEnabled.value = true })

    @Test
    fun `when the kill switch is off then nothing is shown or counted`() = assertNeverShows(setup = { setKillSwitch(on = false) })

    @Test
    fun `when the kill switch is at its default then the card shows`() {
        // Wrapped only so enabled() emits on the test dispatcher; the value is the toggle's own default.
        val defaultToggle = ObservableToggle(FakeFeatureToggleFactory.create(DuckChatFeature::class.java).responseReadyOptInCard())
        val defaultFeature: DuckChatFeature = mock { on { responseReadyOptInCard() } doReturn defaultToggle }
        val ownTracker = FakeTracker()
        var shownTabs = emptySet<String>()
        startDecider(ownTracker, defaultFeature, OptInCardScheduleStore(InMemoryPreferencesDataStore())) { shownTabs = it }

        ownTracker.onScreenResponse.value = OnScreenResponse(
            id = 0,
            tabId = "t1",
            chatId = "A",
            browserMode = BrowserMode.REGULAR,
            isImageGeneration = true,
            canNotify = true,
            done = false,
        )
        scheduler.runCurrent()

        assertEquals(setOf("t1"), shownTabs)
    }

    @Test
    fun `when a reshow is otherwise due but the setting was ever enabled then nothing is shown or counted`() {
        val due = OptInCardSchedule(shownCount = 4, cooldownStartedAt = START, longResponsesSinceCooldown = 3)
        storeSchedule(due)
        advance(7.days)
        everEnabled.value = true

        longResponse(tabId = "t1")
        generating(tabId = "t2", tool = Tool.IMAGE_GENERATION)

        assertEquals(emptySet<String>(), cardTabs)
        assertEquals(due, storedSchedule())

        everEnabled.value = false
        generating(tabId = "t3", tool = Tool.IMAGE_GENERATION)
        assertEquals(setOf("t3"), cardTabs)
    }

    // --- Schedule and lifetime ---

    @Test
    fun `when the tab already has the card then a new prompt and a new chat there only count`() {
        longResponse(chatId = "A")

        longResponse(chatId = "A")
        longResponse(chatId = "B")

        assertEquals(setOf("t1"), cardTabs)
        val shownAt = START + LONG_RESPONSE.inWholeMilliseconds
        assertEquals(OptInCardSchedule(shownCount = 1, cooldownStartedAt = shownAt, longResponsesSinceCooldown = 2), storedSchedule())
    }

    @Test
    fun `when a free show is left then a qualifying response in another tab shows the card there too`() {
        longResponse(tabId = "t1")

        longResponse(tabId = "t2")

        assertEquals(setOf("t1", "t2"), cardTabs)
        assertEquals(2, storedSchedule().shownCount)
    }

    @Test
    fun `when the free shows are used up then the next show waits for the cooldown and three counted responses`() {
        storeSchedule(OptInCardSchedule(shownCount = 4, cooldownStartedAt = START))

        repeat(3) { longResponse(tabId = "t$it") }
        assertEquals(emptySet<String>(), cardTabs)

        advance(7.days)
        longResponse(tabId = "t9")
        assertEquals(setOf("t9"), cardTabs)
        assertEquals(5, storedSchedule().shownCount)
    }

    @Test
    fun `when the card is refused then it leaves every tab and the schedule jumps to the first wait`() {
        longResponse(tabId = "t1")
        longResponse(tabId = "t2")

        testee.recordRefusal(RefusalReason.DONT_ALLOW)
        scheduler.runCurrent()

        assertEquals(emptySet<String>(), cardTabs)
        val refusedAt = START + scheduler.currentTime
        assertEquals(OptInCardSchedule(shownCount = 4, cooldownStartedAt = refusedAt, longResponsesSinceCooldown = 0), storedSchedule())
    }

    @Test
    fun `when Allow is denied then it counts as a refusal`() {
        longResponse()

        testee.recordRefusal(RefusalReason.ALLOW_DENIED)
        scheduler.runCurrent()

        assertEquals(emptySet<String>(), cardTabs)
        assertEquals(4, storedSchedule().shownCount)
    }

    @Test
    fun `when Allow succeeds then the card leaves every tab and the schedule is unchanged`() {
        longResponse(tabId = "t1")
        longResponse(tabId = "t2")
        val beforeAllow = storedSchedule()

        testee.recordAllowed()
        scheduler.runCurrent()

        assertEquals(emptySet<String>(), cardTabs)
        assertEquals(beforeAllow, storedSchedule())
    }

    @Test
    fun `when the card is refused while a response is being evaluated then no tab gets the card back and shown doesn't fire`() {
        longResponse(tabId = "t1")
        val writeGate = CompletableDeferred<Unit>()
        preferences.writeGate = writeGate
        generating(tabId = "t2", tool = Tool.IMAGE_GENERATION)

        testee.recordRefusal(RefusalReason.DONT_ALLOW)
        scheduler.runCurrent()
        preferences.writeGate = null
        writeGate.complete(Unit)
        scheduler.runCurrent()

        assertEquals(emptySet<String>(), cardTabs)
        verify(pixels, times(1)).reportResponseReadyOptInCardShown()
        val refusedAt = START + scheduler.currentTime
        assertEquals(OptInCardSchedule(shownCount = 4, cooldownStartedAt = refusedAt, longResponsesSinceCooldown = 0), storedSchedule())
    }

    @Test
    fun `when Allow succeeds while a response is being evaluated then no tab gets the card back`() {
        longResponse(tabId = "t1")
        val writeGate = CompletableDeferred<Unit>()
        preferences.writeGate = writeGate
        generating(tabId = "t2", tool = Tool.IMAGE_GENERATION)

        testee.recordAllowed()
        scheduler.runCurrent()
        preferences.writeGate = null
        writeGate.complete(Unit)
        scheduler.runCurrent()

        assertEquals(emptySet<String>(), cardTabs)
        verify(pixels, times(1)).reportResponseReadyOptInCardShown()
    }

    @Test
    fun `when the card is refused just before an evaluation starts writing then the refusal waits for it and the card stays hidden`() {
        longResponse(tabId = "t1")
        generating(tabId = "t2")
        val writeGate = CompletableDeferred<Unit>()
        coroutineRule.testScope.launch {
            delay(LONG_RESPONSE)
            preferences.writeGate = writeGate
            testee.recordRefusal(RefusalReason.DONT_ALLOW)
        }
        advance(LONG_RESPONSE)
        preferences.writeGate = null
        writeGate.complete(Unit)
        scheduler.runCurrent()

        assertEquals(emptySet<String>(), cardTabs)
    }

    // --- Shown pixel ---

    @Test
    fun `when the card shows in two tabs then the shown pixel fires once for each show`() {
        longResponse(tabId = "t1")
        longResponse(tabId = "t2")

        verify(pixels, times(2)).reportResponseReadyOptInCardShown()
    }

    @Test
    fun `when a qualifying response only counts or the user comes back to it then the shown pixel does not fire again`() {
        val response = generating(tool = Tool.IMAGE_GENERATION)
        onScreen(null)
        onScreen(response)
        longResponse(chatId = "B")

        verify(pixels, times(1)).reportResponseReadyOptInCardShown()
    }

    @Test
    fun `when the schedule doesn't allow a show then the shown pixel doesn't fire`() {
        storeSchedule(OptInCardSchedule(shownCount = 4, cooldownStartedAt = START))

        longResponse()

        verify(pixels, never()).reportResponseReadyOptInCardShown()
    }

    // --- Visibility of tabs with the card ---

    @Test
    fun `when the setting leaves off then the card hides and comes back when it is off again`() {
        longResponse()

        userSettings.state.value = State.NEEDS_CHAT_HISTORY
        scheduler.runCurrent()
        assertEquals(emptySet<String>(), cardTabs)

        userSettings.state.value = State.OFF
        scheduler.runCurrent()
        assertEquals(setOf("t1"), cardTabs)
    }

    @Test
    fun `when the kill switch turns off remotely then the card hides and comes back when it turns on`() {
        longResponse()

        setKillSwitch(on = false)
        scheduler.runCurrent()
        assertEquals(emptySet<String>(), cardTabs)

        setKillSwitch(on = true)
        scheduler.runCurrent()
        assertEquals(setOf("t1"), cardTabs)
    }

    @Test
    fun `when the setting was turned on elsewhere then the card stays away after it is turned off`() {
        longResponse()

        userSettings.state.value = State.ON
        everEnabled.value = true
        scheduler.runCurrent()
        userSettings.state.value = State.OFF
        scheduler.runCurrent()

        assertEquals(emptySet<String>(), cardTabs)
    }

    private class FakeTracker : DuckAiPendingResponseTracker {
        override val onScreenResponse = MutableStateFlow<OnScreenResponse?>(null)
        override fun onNativePromptSubmitted(tabId: String, browserMode: BrowserMode, selectedTool: Tool?) = Unit
        override fun onResponseState(tabId: String, status: String, browserMode: BrowserMode) = Unit
        override fun onStopTapped(tabId: String) = Unit
    }

    /** Emits from [enabled] on every [store], like the production toggle store does on a remote config change. */
    private class ObservableToggle(private val toggle: Toggle) : Toggle by toggle {
        private val changes = MutableStateFlow(0)

        fun store(state: Toggle.State) {
            toggle.setRawStoredState(state)
            changes.value++
        }

        override fun enabled(): Flow<Boolean> = changes.map { toggle.isEnabled() }
    }

    private class FakeUserSettings : ResponseReadyNotificationsUserSettings {
        override val state = MutableStateFlow(State.OFF)
        override suspend fun tryEnable(): Boolean = throw UnsupportedOperationException()
        override suspend fun disable() = throw UnsupportedOperationException()
    }

    private class InMemoryPreferencesDataStore : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())

        /** While set, writes wait for it, so a test can act in the middle of one. */
        var writeGate: CompletableDeferred<Unit>? = null
        var writes = 0

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            writeGate?.await()
            writes++
            return transform(data.value).also { data.value = it }
        }
    }

    private companion object {
        const val START = 1_734_000_000_000L
        val LONG_RESPONSE = 10.seconds
    }
}
