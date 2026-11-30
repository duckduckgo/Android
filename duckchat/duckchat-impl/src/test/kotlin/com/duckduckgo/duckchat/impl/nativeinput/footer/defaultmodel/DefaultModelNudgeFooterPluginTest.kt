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
import android.os.Looper
import android.text.Spanned
import android.text.style.ClickableSpan
import android.view.ContextThemeWrapper
import android.widget.ImageView
import android.widget.TextView
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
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
import com.duckduckgo.duckchat.impl.nativeinput.footer.NativeInputFooterContext
import com.duckduckgo.duckchat.store.impl.DuckAiBridgeStorage
import com.duckduckgo.duckchat.store.impl.store.DuckAiBridgeSettingEntity
import com.duckduckgo.duckchat.store.impl.store.DuckAiBridgeSettingsDao
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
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
import org.robolectric.Shadows.shadowOf
import java.time.Duration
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
    fun whenFirstNonDefaultPickThenFooterHidden() = runTest {
        testee.createFooter(context, hostContext, host).state.test {
            assertFalse(awaitItem().visible)

            pick(SONNET)

            assertEquals(1, store.state.first().nonDefaultPicks)
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenSecondNonDefaultPickAfterAPromptThenFooterVisible() = runTest {
        testee.createFooter(context, hostContext, host).state.test {
            assertFalse(awaitItem().visible)

            pick(SONNET)
            submitPromptAndStartNewChat()
            pick(OPUS)

            assertTrue(awaitItem().visible)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenTwoPicksInOneNewChatThenBothCountAndFooterVisible() = runTest {
        testee.createFooter(context, hostContext, host).state.test {
            assertFalse(awaitItem().visible)

            pick(SONNET)
            pick(OPUS)

            assertTrue(awaitItem().visible)
            assertEquals(2, store.state.first().nonDefaultPicks)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenDueButOnTheDefaultModelThenFooterHiddenUntilANonDefaultPick() = runTest {
        store.recordNonDefaultPick()
        store.recordNonDefaultPick()

        testee.createFooter(context, hostContext, host).state.test {
            assertFalse(awaitItem().visible)

            pick(SONNET)

            assertTrue(awaitItem().visible)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenDueInAChatAlreadySentThenFooterHidden() = runTest {
        givenNudgeDue()
        inputState.value = inputState.value.copy(chatId = "chat-1")

        assertFalse(testee.createFooter(context, hostContext, host).state.first().visible)
    }

    @Test
    fun whenAHigherFooterHoldsTheSlotThenNotMarkedShown() = runTest {
        givenNudgeDue()
        val footer = testee.createFooter(context, hostContext, host)

        footer.state.test {
            assertTrue(awaitItem().visible)
            assertFalse(store.state.first().shown)

            submitPromptAndStartNewChat()
            assertFalse(awaitItem().visible)
            pick(OPUS)
            assertTrue(awaitItem().visible)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenPromptSentBeforeTheChatIsReportedThenHiddenAndNotMarkedShown() = runTest {
        givenNudgeDue()
        val footer = testee.createFooter(context, hostContext, host)

        footer.state.test {
            assertTrue(awaitItem().visible)

            hostContext.value = hostContext.value.copy(promptSubmissions = hostContext.value.promptSubmissions + 1)
            assertFalse(awaitItem().visible)
            inputState.value = inputState.value.copy(chatId = "chat-1")
            expectNoEvents()

            inputState.value = inputState.value.copy(chatId = null, newChatModelId = null)
            pick(OPUS)
            assertTrue(awaitItem().visible)
            assertFalse(store.state.first().shown)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenAnotherInputSeesThePickThenOnlyTheFocusedDuckAiInputCountsIt() = runTest {
        val browserInput = MutableStateFlow(duckAiContext().copy(inputContext = NativeInputState.InputContext.BROWSER))
        val unfocusedChatInput = MutableStateFlow(duckAiContext(isInputFocused = false))
        val focusedInput = testee.createFooter(context, hostContext, host).state
        val otherInputs = listOf(
            testee.createFooter(context, browserInput, host).state,
            testee.createFooter(context, unfocusedChatInput, host).state,
        )

        turbineScope {
            val collectors = (otherInputs + focusedInput).map { it.testIn(backgroundScope) }
            collectors.forEach { it.awaitItem() }

            pick(SONNET)

            assertEquals(1, store.state.first().nonDefaultPicks)
            collectors.forEach { it.cancelAndIgnoreRemainingEvents() }
        }
    }

    @Test
    fun whenPickingTheDefaultModelThenItDoesNotCount() = runTest {
        inputState.value = inputState.value.copy(newChatModelId = SONNET)

        testee.createFooter(context, hostContext, host).state.test {
            assertFalse(awaitItem().visible)

            pick(LUNA)

            assertEquals(0, store.state.first().nonDefaultPicks)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenDisplayedThenStaysUpForThatPromptAndNeverReturns() = runTest {
        givenNudgeDue()
        val footer = testee.createFooter(context, hostContext, host)

        footer.state.test {
            assertTrue(awaitItem().visible)
            footer.onDisplayed(true)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
            assertTrue(store.state.first().shown)
            expectNoEvents()

            submitPromptAndStartNewChat()
            assertFalse(awaitItem().visible)
            pick(SONNET)
            submitPromptAndStartNewChat()
            pick(OPUS)
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }

        assertFalse(testee.createFooter(context, hostContext, host).state.first().visible)
    }

    @Test
    fun whenDisplayedOnlyBrieflyDuringASendThenNotMarkedShownAndReturnsInTheNextChat() = runTest {
        givenNudgeDue()
        val footer = testee.createFooter(context, hostContext, host)

        footer.state.test {
            assertTrue(awaitItem().visible)
            footer.onDisplayed(true)
            hostContext.value = hostContext.value.copy(promptSubmissions = hostContext.value.promptSubmissions + 1)
            assertFalse(awaitItem().visible)
            footer.onDisplayed(false)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
            assertFalse(store.state.first().shown)

            inputState.value = inputState.value.copy(chatId = "chat-1")
            inputState.value = inputState.value.copy(chatId = null, newChatModelId = null)
            pick(OPUS)
            assertTrue(awaitItem().visible)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenDismissTappedThenFooterHidesAndNeverReturns() = runTest {
        givenNudgeDue()
        val footer = testee.createFooter(context, hostContext, host)

        footer.state.test {
            assertTrue(awaitItem().visible)

            footer.view.findViewById<ImageView>(R.id.defaultModelNudgeFooterDismiss).performClick()

            assertFalse(awaitItem().visible)
            cancelAndIgnoreRemainingEvents()
        }

        assertFalse(testee.createFooter(context, hostContext, host).state.first().visible)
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
        givenNudgeDue()
        val footer = testee.createFooter(context, hostContext, host)

        footer.state.test {
            assertTrue(awaitItem().visible)
            val message = footer.view.findViewById<TextView>(R.id.defaultModelNudgeFooterMessage).text as Spanned

            message.getSpans(0, message.length, ClickableSpan::class.java).single().onClick(footer.view)

            assertFalse(awaitItem().visible)
            cancelAndIgnoreRemainingEvents()
        }
        assertEquals(1, host.openDefaultModelSettingsCalls)
        assertFalse(testee.createFooter(context, hostContext, host).state.first().visible)
    }

    @Test
    fun whenUserDefaultAlreadySetThenPicksDoNotCountAndFooterHidden() = runTest {
        userDefaultSetting.value = DuckAiBridgeSettingEntity(key = USER_DEFAULT_MODEL_KEY, value = "\"$SONNET\"")
        givenNudgeDue()

        testee.createFooter(context, hostContext, host).state.test {
            assertFalse(awaitItem().visible)

            pick(OPUS)

            assertEquals(2, store.state.first().nonDefaultPicks)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenFeatureDisabledThenPicksDoNotCountAndFooterHidden() = runTest {
        setFeatureEnabled(false)
        givenNudgeDue()

        testee.createFooter(context, hostContext, host).state.test {
            assertFalse(awaitItem().visible)

            pick(OPUS)

            assertEquals(2, store.state.first().nonDefaultPicks)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenFireModeThenPicksDoNotCountAndFooterHidden() = runTest {
        givenNudgeDue()
        hostContext.value = duckAiContext(browserMode = BrowserMode.FIRE)

        testee.createFooter(context, hostContext, host).state.test {
            assertFalse(awaitItem().visible)

            pick(OPUS)

            assertEquals(2, store.state.first().nonDefaultPicks)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenInBrowserInputThenFooterHidden() = runTest {
        givenNudgeDue()
        hostContext.value = duckAiContext(inputContext = NativeInputState.InputContext.BROWSER)

        testee.createFooter(context, hostContext, host).state.test {
            assertFalse(awaitItem().visible)

            hostContext.value = duckAiContext(inputContext = NativeInputState.InputContext.DUCK_AI_CONTEXTUAL)
            assertTrue(awaitItem().visible)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenEditingOrUnfocusedThenFooterHidden() = runTest {
        givenNudgeDue()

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

    private suspend fun givenNudgeDue() {
        store.recordNonDefaultPick()
        store.recordNonDefaultPick()
        pick(SONNET)
    }

    private fun pick(modelId: String) {
        inputState.value = inputState.value.copy(newChatModelId = modelId)
    }

    private fun submitPromptAndStartNewChat() {
        val submissions = hostContext.value.promptSubmissions + 1
        hostContext.value = hostContext.value.copy(promptSubmissions = submissions)
        inputState.value = inputState.value.copy(chatId = "chat-$submissions", newChatModelId = null)
        inputState.value = inputState.value.copy(chatId = null)
    }

    private fun setFeatureEnabled(enabled: Boolean) {
        feature.resetModelForNewChats().setRawStoredState(Toggle.State(enable = enabled))
        feature.userDefaultModel().setRawStoredState(Toggle.State(enable = enabled))
        feature.duckAiNativeStorage().setRawStoredState(Toggle.State(enable = enabled))
    }

    private fun model(id: String) = AIChatModel(id, id, id, id, listOf("free"), isAccessible = true)

    private fun duckAiContext(
        isEditing: Boolean = false,
        isInputFocused: Boolean = true,
        browserMode: BrowserMode = BrowserMode.REGULAR,
        inputContext: NativeInputState.InputContext = NativeInputState.InputContext.DUCK_AI,
    ) = NativeInputFooterContext(
        isDuckAiSelected = true,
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
