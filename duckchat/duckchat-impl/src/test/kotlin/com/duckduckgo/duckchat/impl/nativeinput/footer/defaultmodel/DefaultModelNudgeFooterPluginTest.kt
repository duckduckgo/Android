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
package com.duckduckgo.duckchat.impl.nativeinput.footer.defaultmodel

import android.annotation.SuppressLint
import android.content.Context
import android.text.Spanned
import android.text.style.ClickableSpan
import android.view.ContextThemeWrapper
import android.widget.ImageView
import android.widget.TextView
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import app.cash.turbine.turbineScope
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.browsermode.api.BrowserModeDataProvider
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.duckchat.api.nativeinput.NativeInputState
import com.duckduckgo.duckchat.api.nativeinput.NativeInputStateProvider
import com.duckduckgo.duckchat.impl.R
import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import com.duckduckgo.duckchat.impl.models.AIChatModel
import com.duckduckgo.duckchat.impl.models.DuckAiModelManager
import com.duckduckgo.duckchat.impl.models.ModelState
import com.duckduckgo.duckchat.impl.models.NewChatDefault
import com.duckduckgo.duckchat.impl.models.ReasoningMode
import com.duckduckgo.duckchat.impl.models.UserDefaultModelRepository
import com.duckduckgo.duckchat.impl.nativeinput.footer.FakeNativeInputFooterHost
import com.duckduckgo.duckchat.impl.nativeinput.footer.FooterCategory
import com.duckduckgo.duckchat.impl.nativeinput.footer.NativeInputFooter
import com.duckduckgo.duckchat.impl.nativeinput.footer.NativeInputFooterContext
import com.duckduckgo.duckchat.impl.nativeinput.footer.NativeInputFooterState
import com.duckduckgo.duckchat.store.impl.DuckAiBridgeStorage
import com.duckduckgo.duckchat.store.impl.store.DuckAiBridgeSettingEntity
import com.duckduckgo.duckchat.store.impl.store.DuckAiBridgeSettingsDao
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import java.util.UUID

@SuppressLint("DenyListedApi")
@RunWith(AndroidJUnit4::class)
class DefaultModelNudgeFooterPluginTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val context: Context = ContextThemeWrapper(
        ApplicationProvider.getApplicationContext(),
        com.duckduckgo.mobile.android.R.style.Theme_DuckDuckGo_Light,
    )
    private val feature = FakeFeatureToggleFactory.create(DuckChatFeature::class.java, ioDispatcher = coroutineRule.testDispatcher)
    private val modelState = MutableStateFlow(
        ModelState(
            models = listOf(model(LUNA), model(SONNET), model(OPUS)),
            selectedModelId = LUNA,
            selectedModelShortName = LUNA,
            newChatDefault = NewChatDefault(LUNA, ReasoningMode.FAST),
        ),
    )
    private val modelManager: DuckAiModelManager = mock()
    private val inputState = MutableStateFlow(NativeInputState.zero())
    private val nativeInputStateProvider: NativeInputStateProvider = mock()
    private val userDefaultSetting = MutableStateFlow<DuckAiBridgeSettingEntity?>(null)
    private val storageProvider: BrowserModeDataProvider<DuckAiBridgeStorage> = mock()
    private val regularStorage: DuckAiBridgeStorage = mock()
    private val regularSettings: DuckAiBridgeSettingsDao = mock()
    private val hostContext = MutableStateFlow(duckAiContext())
    private val host = FakeNativeInputFooterHost()
    private lateinit var store: DefaultModelNudgeStore
    private lateinit var testee: DefaultModelNudgeFooterPlugin

    @Before
    fun setUp() {
        whenever(modelManager.modelState).thenReturn(modelState)
        whenever(nativeInputStateProvider.state).thenReturn(inputState)
        whenever(storageProvider.forMode(BrowserMode.REGULAR)).thenReturn(regularStorage)
        whenever(regularStorage.settings).thenReturn(regularSettings)
        whenever(regularSettings.observe(USER_DEFAULT_MODEL_KEY)).thenReturn(userDefaultSetting)
        setFeatureEnabled(true)
        store = DefaultModelNudgeStore(
            PreferenceDataStoreFactory.create(
                scope = coroutineRule.testScope,
                produceFile = { context.preferencesDataStoreFile("default_model_nudge_${UUID.randomUUID()}") },
            ),
        )
        testee = DefaultModelNudgeFooterPlugin(
            modelManager = modelManager,
            nativeInputStateProvider = nativeInputStateProvider,
            userDefaultModelRepository = UserDefaultModelRepository(lazy { storageProvider }, feature),
            store = store,
            appCoroutineScope = coroutineRule.testScope,
        )
    }

    @Test
    fun whenRegisteredThenItYieldsToOtherUsageNotices() {
        assertEquals(FooterCategory.USAGE_NOTICE, testee.category)
        assertEquals(110, testee.priority)
    }

    @Test
    fun whenFirstChatOnANonDefaultModelThenFooterHidden() = runTest {
        testee.createFooter(context, hostContext, host).state.test {
            assertFalse(awaitItem().visible)

            pick(SONNET)
            submitPrompt()

            assertEquals(DefaultModelNudgeState(streakModelId = SONNET, streakChats = 1), store.state.first())
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenSecondChatPicksTheSameModelThenFooterVisibleBeforeSending() = runTest {
        testee.createFooter(context, hostContext, host).state.test {
            assertFalse(awaitItem().visible)

            sendChat(SONNET)
            pick(SONNET)

            assertTrue(awaitItem().visible)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenFirstChatWasNotSentThenItDoesNotCount() = runTest {
        testee.createFooter(context, hostContext, host).state.test {
            assertFalse(awaitItem().visible)

            pick(SONNET)
            startNewChat()
            pick(SONNET)

            assertEquals(DefaultModelNudgeState(), store.state.first())
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenSecondChatPicksADifferentModelThenTheStreakRestartsOnIt() = runTest {
        testee.createFooter(context, hostContext, host).state.test {
            assertFalse(awaitItem().visible)

            sendChat(SONNET)
            pick(OPUS)
            expectNoEvents()
            submitPrompt()
            startNewChat()
            pick(SONNET)
            assertEquals(DefaultModelNudgeState(streakModelId = OPUS, streakChats = 1), store.state.first())
            expectNoEvents()

            pick(OPUS)
            assertTrue(awaitItem().visible)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenAChatIsSentOnTheDefaultModelThenTheStreakRestarts() = runTest {
        testee.createFooter(context, hostContext, host).state.test {
            assertFalse(awaitItem().visible)

            sendChat(SONNET)
            sendChat(null)
            pick(SONNET)

            assertEquals(DefaultModelNudgeState(), store.state.first())
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenNudgeShownThenItReturnsOnTheThirdConsecutiveChatOnOneModel() = runTest {
        val footer = testee.createFooter(context, hostContext, host)

        footer.state.test {
            assertFalse(awaitItem().visible)
            showNudge(footer)
            submitPrompt()
            startNewChat()
            assertFalse(awaitItem().visible)
            assertEquals(DefaultModelNudgeState(nudgesShown = 1), store.state.first())

            sendChat(SONNET)
            pick(SONNET)
            expectNoEvents()
            submitPrompt()
            startNewChat()
            pick(SONNET)

            assertTrue(awaitItem().visible)
            assertEquals(DefaultModelNudgeState(streakModelId = SONNET, streakChats = 2, nudgesShown = 1), store.state.first())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenRecurringStreakSwitchesModelThenItRestartsOnThatModel() = runTest {
        val footer = testee.createFooter(context, hostContext, host)

        footer.state.test {
            assertFalse(awaitItem().visible)
            showNudge(footer)
            submitPrompt()
            startNewChat()
            assertFalse(awaitItem().visible)

            sendChat(SONNET)
            sendChat(OPUS)
            pick(OPUS)
            expectNoEvents()
            submitPrompt()
            startNewChat()
            pick(OPUS)

            assertTrue(awaitItem().visible)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenNudgeShownThenItStaysInThatChatAfterSendingUntilTheUserLeaves() = runTest {
        val footer = testee.createFooter(context, hostContext, host)

        footer.state.test {
            assertFalse(awaitItem().visible)
            showNudge(footer)

            submitPrompt()
            submitPrompt(chatId = inputState.value.chatId)
            expectNoEvents()
            assertEquals(0, store.state.first().dismissals)

            startNewChat()
            assertFalse(awaitItem().visible)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenUserMovesFromASentNudgeChatToAnotherChatThenTheNudgeHides() = runTest {
        val footer = testee.createFooter(context, hostContext, host)

        footer.state.test {
            assertFalse(awaitItem().visible)
            showNudge(footer)
            submitPrompt()
            expectNoEvents()

            inputState.value = inputState.value.copy(chatId = "another-chat")

            assertFalse(awaitItem().visible)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenUserMovesFromAnUnsentNudgeChatToAnotherChatThenTheNudgeHides() = runTest {
        val footer = testee.createFooter(context, hostContext, host)

        footer.state.test {
            assertFalse(awaitItem().visible)
            showNudge(footer)

            inputState.value = inputState.value.copy(chatId = "another-chat")

            assertFalse(awaitItem().visible)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenAHigherFooterHoldsTheSlotThenTheNudgeIsNotCountedAsShown() = runTest {
        val footer = testee.createFooter(context, hostContext, host)

        footer.state.test {
            assertFalse(awaitItem().visible)
            sendChat(SONNET)
            pick(SONNET)
            assertTrue(awaitItem().visible)

            footer.onDisplayed(false)

            assertEquals(0, store.state.first().nudgesShown)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenDismissedOnceThenTheNudgeHidesAndCanReturn() = runTest {
        val footer = testee.createFooter(context, hostContext, host)

        footer.state.test {
            assertFalse(awaitItem().visible)
            showNudge(footer)

            dismiss(footer)
            assertFalse(awaitItem().visible)
            submitPrompt()
            startNewChat()
            assertEquals(DefaultModelNudgeState(nudgesShown = 1, dismissals = 1), store.state.first())

            sendChat(SONNET)
            sendChat(SONNET)
            pick(SONNET)
            assertTrue(awaitItem().visible)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenDismissedTwiceThenTheNudgeNeverReturns() = runTest {
        val footer = testee.createFooter(context, hostContext, host)

        footer.state.test {
            assertFalse(awaitItem().visible)
            showNudge(footer)
            dismiss(footer)
            assertFalse(awaitItem().visible)
            submitPrompt()
            startNewChat()
            sendChat(SONNET)
            sendChat(SONNET)
            pick(SONNET)
            assertTrue(awaitItem().visible)
            footer.onDisplayed(true)
            dismiss(footer)
            assertFalse(awaitItem().visible)
            submitPrompt()
            startNewChat()

            repeat(3) { sendChat(SONNET) }
            pick(SONNET)

            assertTrue(store.state.first().isRetired)
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
        assertFalse(testee.createFooter(context, hostContext, host).state.first().visible)
    }

    @Test
    fun whenAnotherInputSeesThePromptThenOnlyTheSubmittingInputCountsIt() = runTest {
        val otherInput = MutableStateFlow(duckAiContext(inputContext = NativeInputState.InputContext.DUCK_AI_CONTEXTUAL))
        val footers = listOf(
            testee.createFooter(context, hostContext, host).state,
            testee.createFooter(context, otherInput, host).state,
        )

        turbineScope {
            val collectors = footers.map { it.testIn(backgroundScope) }
            collectors.forEach { it.awaitItem() }

            sendChat(SONNET)

            assertEquals(1, store.state.first().streakChats)
            collectors.forEach { it.cancelAndIgnoreRemainingEvents() }
        }
    }

    @Test
    fun whenPromptSentFromTheBrowserInputThenEachPromptCountsAsAChat() = runTest {
        hostContext.value = duckAiContext(inputContext = NativeInputState.InputContext.BROWSER)

        testee.createFooter(context, hostContext, host).state.test {
            assertFalse(awaitItem().visible)

            pick(SONNET)
            submitPrompt(chatId = null)
            submitPrompt(chatId = null)

            assertEquals(2, store.state.first().streakChats)
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenFooterIsCreatedThenItShowsTheMessageWithSettingsLink() {
        val message = testee.createFooter(context, hostContext, host).view
            .findViewById<TextView>(R.id.defaultModelNudgeFooterMessage).text as Spanned

        assertEquals("You can change your default model for all new chats in Settings.", message.toString())
        val link = message.getSpans(0, message.length, ClickableSpan::class.java).single()
        assertEquals("Settings", message.subSequence(message.getSpanStart(link), message.getSpanEnd(link)).toString())
    }

    @Test
    fun whenSettingsTappedThenDefaultModelSettingOpensAndFooterNeverReturns() = runTest {
        val footer = testee.createFooter(context, hostContext, host)

        footer.state.test {
            assertFalse(awaitItem().visible)
            showNudge(footer)
            val message = footer.view.findViewById<TextView>(R.id.defaultModelNudgeFooterMessage).text as Spanned

            message.getSpans(0, message.length, ClickableSpan::class.java).single().onClick(footer.view)

            assertFalse(awaitItem().visible)
            cancelAndIgnoreRemainingEvents()
        }
        assertEquals(1, host.openDefaultModelSettingsCalls)
        assertTrue(store.state.first().isRetired)
    }

    @Test
    fun whenUserDefaultAlreadySetThenChatsDoNotCountAndFooterHidden() = runTest {
        userDefaultSetting.value = DuckAiBridgeSettingEntity(key = USER_DEFAULT_MODEL_KEY, value = "\"$SONNET\"")
        assertChatsDoNotCountAndFooterHidden()
    }

    @Test
    fun whenFeatureDisabledThenChatsDoNotCountAndFooterHidden() = runTest {
        setFeatureEnabled(false)
        assertChatsDoNotCountAndFooterHidden()
    }

    @Test
    fun whenFireModeThenChatsDoNotCountAndFooterHidden() = runTest {
        hostContext.value = duckAiContext(browserMode = BrowserMode.FIRE)
        assertChatsDoNotCountAndFooterHidden()
    }

    @Test
    fun whenInBrowserInputThenFooterHidden() = runTest {
        store.recordSentChat(SONNET)
        hostContext.value = duckAiContext(inputContext = NativeInputState.InputContext.BROWSER)

        testee.createFooter(context, hostContext, host).state.test {
            assertFalse(awaitItem().visible)
            pick(SONNET)
            expectNoEvents()

            hostContext.value = duckAiContext()
            assertTrue(awaitItem().visible)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenInContextualSheetThenFooterShows() = runTest {
        store.recordSentChat(SONNET)
        hostContext.value = duckAiContext(inputContext = NativeInputState.InputContext.DUCK_AI_CONTEXTUAL)

        testee.createFooter(context, hostContext, host).state.test {
            assertFalse(awaitItem().visible)
            pick(SONNET)
            assertTrue(awaitItem().visible)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenSearchIsSelectedThenFooterHiddenAndSendsDoNotCount() = runTest {
        store.recordSentChat(SONNET)
        pick(SONNET)

        testee.createFooter(context, hostContext, host).state.test {
            assertTrue(awaitItem().visible)

            hostContext.value = duckAiContext(isDuckAiSelected = false)
            assertFalse(awaitItem().visible)
            submitPrompt()
            startNewChat()

            assertEquals(DefaultModelNudgeState(streakModelId = SONNET, streakChats = 1), store.state.first())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenWidgetGoesAwayRightAfterAPromptThenThePromptStillCounts() = runTest {
        hostContext.value = duckAiContext(inputContext = NativeInputState.InputContext.BROWSER)
        val collection = launch { testee.createFooter(context, hostContext, host).state.collect {} }
        runCurrent()
        pick(SONNET)
        runCurrent()

        hostContext.value = hostContext.value.copy(promptSubmissions = hostContext.value.promptSubmissions + 1)
        collection.cancel()
        runCurrent()

        assertEquals(DefaultModelNudgeState(streakModelId = SONNET, streakChats = 1), store.state.first())
    }

    @Test
    fun whenWidgetGoesAwayWithoutAPromptThenNothingCounts() = runTest {
        hostContext.value = duckAiContext(inputContext = NativeInputState.InputContext.BROWSER)
        val before = store.state.first()
        val collection = launch { testee.createFooter(context, hostContext, host).state.collect {} }
        runCurrent()
        pick(SONNET)
        runCurrent()

        collection.cancel()
        runCurrent()

        assertEquals(before, store.state.first())
    }

    @Test
    fun whenEditingOrUnfocusedThenFooterHidden() = runTest {
        store.recordSentChat(SONNET)
        pick(SONNET)

        testee.createFooter(context, hostContext, host).state.test {
            assertTrue(awaitItem().visible)

            hostContext.value = duckAiContext(isEditing = true)
            assertFalse(awaitItem().visible)
            hostContext.value = duckAiContext()
            assertTrue(awaitItem().visible)
            hostContext.value = duckAiContext(isInputFocused = false)
            assertFalse(awaitItem().visible)
            cancelAndIgnoreRemainingEvents()
        }
    }

    private suspend fun assertChatsDoNotCountAndFooterHidden() {
        testee.createFooter(context, hostContext, host).state.test {
            assertFalse(awaitItem().visible)

            sendChat(SONNET)
            pick(SONNET)

            assertEquals(DefaultModelNudgeState(), store.state.first())
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
    }

    /** Leaves the nudge on screen in a new chat picked on [SONNET]. */
    private suspend fun ReceiveTurbine<NativeInputFooterState>.showNudge(footer: NativeInputFooter) {
        sendChat(SONNET)
        pick(SONNET)
        assertTrue(awaitItem().visible)
        footer.onDisplayed(true)
        assertEquals(1, store.state.first().nudgesShown)
    }

    private fun dismiss(footer: NativeInputFooter) {
        footer.view.findViewById<ImageView>(R.id.defaultModelNudgeFooterDismiss).performClick()
    }

    private fun pick(modelId: String) {
        inputState.value = inputState.value.copy(newChatModelId = modelId)
    }

    private fun submitPrompt(chatId: String? = "chat-${hostContext.value.promptSubmissions + 1}") {
        hostContext.value = hostContext.value.copy(promptSubmissions = hostContext.value.promptSubmissions + 1)
        inputState.value = inputState.value.copy(chatId = chatId)
    }

    private fun startNewChat() {
        inputState.value = inputState.value.copy(chatId = null, newChatModelId = null)
    }

    /** Sends a chat on [modelId], or on the default model when null, then opens a new chat. */
    private fun sendChat(modelId: String?) {
        modelId?.let(::pick)
        submitPrompt()
        startNewChat()
    }

    private fun setFeatureEnabled(enabled: Boolean) {
        feature.resetModelForNewChats().setRawStoredState(Toggle.State(enable = enabled))
        feature.userDefaultModel().setRawStoredState(Toggle.State(enable = enabled))
        feature.duckAiNativeStorage().setRawStoredState(Toggle.State(enable = enabled))
    }

    private fun model(id: String) = AIChatModel(id, id, id, id, listOf("free"), isAccessible = true)

    private fun duckAiContext(
        isEditing: Boolean = false,
        isDuckAiSelected: Boolean = true,
        isInputFocused: Boolean = true,
        browserMode: BrowserMode = BrowserMode.REGULAR,
        inputContext: NativeInputState.InputContext = NativeInputState.InputContext.DUCK_AI,
    ) = NativeInputFooterContext(
        isDuckAiSelected = isDuckAiSelected,
        isEditing = isEditing,
        browserMode = browserMode,
        isInputFocused = isInputFocused,
        inputContext = inputContext,
    )

    private companion object {
        const val LUNA = "gpt-6-luna"
        const val SONNET = "claude-sonnet-4-6"
        const val OPUS = "claude-opus-4-8"
        const val USER_DEFAULT_MODEL_KEY = "defaultDuckaiModel"
    }
}
