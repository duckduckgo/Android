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

package com.duckduckgo.duckchat.impl.contextual

import android.view.View
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import app.cash.turbine.test
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.duckchat.api.DuckAiFeatureState
import com.duckduckgo.duckchat.api.nativeinput.NativeInputState
import com.duckduckgo.duckchat.api.nativeinput.NativeInputStatePublisher
import com.duckduckgo.duckchat.impl.DuckChatInternal
import com.duckduckgo.duckchat.impl.nativeinput.footer.NativeInputFooterView
import com.duckduckgo.duckchat.impl.ui.nativeinput.views.NativeInputLayout
import com.duckduckgo.duckchat.impl.ui.nativeinput.views.NativeInputModeWidget
import com.duckduckgo.js.messaging.api.JsMessaging
import com.duckduckgo.js.messaging.api.SubscriptionEventData
import com.duckduckgo.voice.api.VoiceSearchAvailability
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
class RealContextualNativeInputManagerTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val duckChatInternal: DuckChatInternal = mock()
    private val publisher: NativeInputStatePublisher = mock()
    private val showVoiceChatEntry = MutableStateFlow(false)
    private val showVoiceSearchToggle = MutableStateFlow(true)
    private val duckAiFeatureState: DuckAiFeatureState = mock {
        whenever(it.showVoiceChatEntry).thenReturn(showVoiceChatEntry)
        whenever(it.showVoiceSearchToggle).thenReturn(showVoiceSearchToggle)
    }
    private val voiceSearchAvailable = MutableStateFlow(false)
    private val voiceSearchAvailability: VoiceSearchAvailability = mock {
        whenever(it.observeVoiceSearchAvailability()).thenReturn(voiceSearchAvailable)
    }
    private val testee =
        RealContextualNativeInputManager(duckChatInternal, publisher, duckAiFeatureState, voiceSearchAvailability, RealContextualPendingImages())

    @Test
    fun `when onContextualClosed called with blank tabId then publisher is not touched`() {
        testee.onContextualClosed("")

        verify(publisher, never()).update(any(), any())
    }

    @Test
    fun `when sheet opens then the tab new chat pick is dropped and stays dropped after close`() {
        val store = FakeStatePublisher()
        val manager =
            RealContextualNativeInputManager(duckChatInternal, store, duckAiFeatureState, voiceSearchAvailability, RealContextualPendingImages())
        store.update("tab") { it.copy(newChatModelId = "omnibar-model", newChatReasoningMode = "reasoning") }

        manager.onContextualReopened("tab")
        assertNull(store.state("tab").newChatModelId)
        assertNull(store.state("tab").newChatReasoningMode)

        manager.onContextualClosed("tab")
        assertNull(store.state("tab").newChatModelId)
        assertNull(store.state("tab").newChatReasoningMode)
    }

    @Test
    fun `when sheet closes then its unsent new chat pick does not reach the omnibar`() {
        val store = FakeStatePublisher()
        val manager =
            RealContextualNativeInputManager(duckChatInternal, store, duckAiFeatureState, voiceSearchAvailability, RealContextualPendingImages())
        manager.onContextualReopened("tab")
        store.update("tab") { it.copy(newChatModelId = "sheet-model", newChatReasoningMode = "reasoning") }

        manager.onContextualClosed("tab")

        assertNull(store.state("tab").newChatModelId)
        assertNull(store.state("tab").newChatReasoningMode)
    }

    @Test
    fun `when onContextualClosed called then publisher resets inputContext to browser`() {
        val tabId = "tab-1"
        val previous = NativeInputState(
            inputMode = NativeInputState.InputMode.SEARCH_ONLY,
            inputContext = NativeInputState.InputContext.DUCK_AI_CONTEXTUAL,
            toggleSelection = NativeInputState.ToggleSelection.DUCK_AI,
        )

        testee.onContextualClosed(tabId)

        val captor = argumentCaptor<(NativeInputState) -> NativeInputState>()
        verify(publisher).update(eq(tabId), captor.capture())
        val updated = captor.firstValue.invoke(previous)

        assertEquals(NativeInputState.InputContext.BROWSER, updated.inputContext)
        assertEquals(NativeInputState.ToggleSelection.SEARCH, updated.toggleSelection)
    }

    @Test
    fun `when onContextualClosed called then inputMode is preserved`() {
        val tabId = "tab-1"
        val previous = NativeInputState(
            inputMode = NativeInputState.InputMode.SEARCH_ONLY,
            inputContext = NativeInputState.InputContext.DUCK_AI_CONTEXTUAL,
            toggleSelection = NativeInputState.ToggleSelection.DUCK_AI,
        )

        testee.onContextualClosed(tabId)

        val captor = argumentCaptor<(NativeInputState) -> NativeInputState>()
        verify(publisher).update(eq(tabId), captor.capture())
        val updated = captor.firstValue.invoke(previous)

        // inputMode is owned by the main widget VM; the reset must leave it alone.
        assertEquals(NativeInputState.InputMode.SEARCH_ONLY, updated.inputMode)
    }

    @Test
    fun `when an image waits before the input is set up then it keeps waiting`() {
        val pendingImages = RealContextualPendingImages()
        val manager = RealContextualNativeInputManager(duckChatInternal, publisher, duckAiFeatureState, voiceSearchAvailability, pendingImages)
        pendingImages.put("tab", "token")

        assertFalse(manager.attachPendingImage("tab", startsNewChat = false))
        assertTrue(pendingImages.has("tab"))
    }

    @Test
    fun `when an image waits and the input is set up then it goes to the widget`() {
        whenever(duckChatInternal.observeNativeChatInputEnabled()).thenReturn(MutableStateFlow(true))
        whenever(duckChatInternal.isContextualNativeInputEnabled()).thenReturn(true)
        val pendingImages = RealContextualPendingImages()
        val manager = RealContextualNativeInputManager(duckChatInternal, publisher, duckAiFeatureState, voiceSearchAvailability, pendingImages)
        val widget = mock<NativeInputModeWidget>()
        manager.init(
            tabId = "tab",
            inputLayout = mockCard().withWidget(widget),
            jsMessaging = mock<JsMessaging>(),
            lifecycleOwner = lifecycleOwner(),
            chatIdFlow = emptyFlow(),
            onSearchSubmitted = {},
        )
        pendingImages.put("tab", "token", startsNewChat = true)

        assertTrue(manager.attachPendingImage("tab", startsNewChat = true))
        verify(widget).addPendingImage("token", true)
        assertFalse(pendingImages.has("tab"))
    }

    @Test
    fun `when no image waits then nothing is attached`() {
        whenever(duckChatInternal.observeNativeChatInputEnabled()).thenReturn(MutableStateFlow(true))
        whenever(duckChatInternal.isContextualNativeInputEnabled()).thenReturn(true)
        val widget = mock<NativeInputModeWidget>()
        testee.init(
            tabId = "tab",
            inputLayout = mockCard().withWidget(widget),
            jsMessaging = mock<JsMessaging>(),
            lifecycleOwner = lifecycleOwner(),
            chatIdFlow = emptyFlow(),
            onSearchSubmitted = {},
        )

        assertFalse(testee.attachPendingImage("tab", startsNewChat = false))
        verify(widget, never()).addPendingImage(any(), any())
    }

    @Test
    fun `when webview mode then input mode modelPickerEnabled emits false then true`() = runTest {
        val enabled = MutableStateFlow(true)
        whenever(duckChatInternal.observeNativeChatInputEnabled()).thenReturn(enabled)
        whenever(duckChatInternal.isContextualNativeInputEnabled()).thenReturn(true)
        val widget = mock<NativeInputModeWidget>()
        val pickerFlowCaptor = argumentCaptor<Flow<Boolean>>()
        testee.init(
            tabId = "tab",
            inputLayout = mockCard().withWidget(widget),
            jsMessaging = mock<JsMessaging>(),
            lifecycleOwner = lifecycleOwner(),
            chatIdFlow = emptyFlow(),
            onSearchSubmitted = {},
        )
        verify(widget).bindModelPickerEnabledSource(pickerFlowCaptor.capture())
        val pickerFlow = pickerFlowCaptor.firstValue

        pickerFlow.test {
            assertTrue(awaitItem())

            testee.onWebViewMode()
            assertFalse(awaitItem())

            testee.onInputMode()
            assertTrue(awaitItem())

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `when the sheet switches between entry input and running chat then the widget is told which`() {
        whenever(duckChatInternal.observeNativeChatInputEnabled()).thenReturn(MutableStateFlow(true))
        whenever(duckChatInternal.isContextualNativeInputEnabled()).thenReturn(true)
        val widget = mock<NativeInputModeWidget>()
        testee.init(
            tabId = "tab",
            inputLayout = mockCard().withWidget(widget),
            jsMessaging = mock<JsMessaging>(),
            lifecycleOwner = lifecycleOwner(),
            chatIdFlow = emptyFlow(),
            onSearchSubmitted = {},
        )

        testee.onInputMode()
        testee.onWebViewMode()

        inOrder(widget) {
            verify(widget).setContextualEntry(true)
            verify(widget).setContextualEntry(false)
        }
    }

    @Test
    fun `when native chat input flips off in web view mode then card is hidden`() {
        val enabled = MutableStateFlow(true)
        whenever(duckChatInternal.observeNativeChatInputEnabled()).thenReturn(enabled)
        val card = mockCard()
        val widget = mock<NativeInputModeWidget>()
        testee.init(
            tabId = "tab",
            inputLayout = card.withWidget(widget),
            jsMessaging = mock<JsMessaging>(),
            lifecycleOwner = lifecycleOwner(),
            chatIdFlow = emptyFlow(),
            onSearchSubmitted = {},
        )
        testee.onWebViewMode()

        enabled.value = false

        verify(card).visibility = View.GONE
    }

    @Test
    fun `when native chat input flips off in web view mode then input visibility change is reported`() {
        val enabled = MutableStateFlow(true)
        whenever(duckChatInternal.observeNativeChatInputEnabled()).thenReturn(enabled)
        val visibilityChanges = mutableListOf<Boolean>()
        testee.init(
            tabId = "tab",
            inputLayout = mockCard().withWidget(mock<NativeInputModeWidget>()),
            jsMessaging = mock<JsMessaging>(),
            lifecycleOwner = lifecycleOwner(),
            chatIdFlow = emptyFlow(),
            onSearchSubmitted = {},
            onInputVisibilityChanged = { visibilityChanges += it },
        )
        testee.onWebViewMode()

        enabled.value = false

        assertEquals(listOf(true, false), visibilityChanges)
    }

    @Test
    fun `when contextual native input enabled and onInputMode then card shown`() {
        val enabled = MutableStateFlow(true)
        whenever(duckChatInternal.observeNativeChatInputEnabled()).thenReturn(enabled)
        whenever(duckChatInternal.isContextualNativeInputEnabled()).thenReturn(true)
        val card = mockCard()
        // View.show() only writes visibility when it isn't already VISIBLE; a mock defaults to 0
        // (VISIBLE), so start it GONE to observe the transition.
        whenever(card.visibility).thenReturn(View.GONE)
        val widget = mock<NativeInputModeWidget>()
        testee.init(
            tabId = "tab",
            inputLayout = card.withWidget(widget),
            jsMessaging = mock<JsMessaging>(),
            lifecycleOwner = lifecycleOwner(),
            chatIdFlow = emptyFlow(),
            onSearchSubmitted = {},
        )

        testee.onInputMode()

        // The model picker is re-enabled via the bound modelPickerEnabled flow (covered separately);
        // here we assert the contextual card itself is shown in INPUT mode.
        verify(card).visibility = View.VISIBLE
    }

    @Test
    fun `when native chat input disabled and onInputMode then card hidden`() {
        val enabled = MutableStateFlow(false)
        whenever(duckChatInternal.observeNativeChatInputEnabled()).thenReturn(enabled)
        val card = mockCard()
        val footer = mock<NativeInputFooterView>()
        val widget = mock<NativeInputModeWidget>()
        testee.init(
            tabId = "tab",
            inputLayout = card.withWidget(widget),
            footer = footer,
            jsMessaging = mock<JsMessaging>(),
            lifecycleOwner = lifecycleOwner(),
            chatIdFlow = emptyFlow(),
            onSearchSubmitted = {},
        )

        testee.onInputMode()

        verify(card).visibility = View.GONE
        verify(footer).setSurfaceVisible(false)
    }

    @Test
    fun `when input mode and chat submitted then routes to new chat callback with widget selections`() {
        val enabled = MutableStateFlow(true)
        whenever(duckChatInternal.observeNativeChatInputEnabled()).thenReturn(enabled)
        val widget = mock<NativeInputModeWidget>()
        whenever(widget.getSelectedModelId()).thenReturn("model-1")
        whenever(widget.getResolvedReasoningEffort()).thenReturn("high")
        whenever(widget.getSelectedTool()).thenReturn("web-search")
        var submitted: NativeInputPrompt? = null
        testee.init(
            tabId = "tab",
            inputLayout = mockCard().withWidget(widget),
            jsMessaging = mock<JsMessaging>(),
            lifecycleOwner = lifecycleOwner(),
            chatIdFlow = emptyFlow(),
            onSearchSubmitted = {},
            onPromptSubmitted = { submitted = it },
        )
        testee.onInputMode()

        val captor = argumentCaptor<(String) -> Unit>()
        verify(widget).bindInputEvents(any(), any(), captor.capture(), any())
        captor.firstValue.invoke("hello")

        assertEquals("hello", submitted?.prompt)
        assertEquals("model-1", submitted?.modelId)
        assertEquals("high", submitted?.reasoningEffort)
        assertEquals("web-search", submitted?.selectedTool)
    }

    @Test
    fun `when web view mode and chat submitted then routes to prompt callback and does not send event directly`() {
        val enabled = MutableStateFlow(true)
        whenever(duckChatInternal.observeNativeChatInputEnabled()).thenReturn(enabled)
        val widget = mock<NativeInputModeWidget>()
        whenever(widget.getSelectedModelId()).thenReturn("model-1")
        val jsMessaging = mock<JsMessaging>()
        var submitted: NativeInputPrompt? = null
        testee.init(
            tabId = "tab",
            inputLayout = mockCard().withWidget(widget),
            jsMessaging = jsMessaging,
            lifecycleOwner = lifecycleOwner(),
            chatIdFlow = emptyFlow(),
            onSearchSubmitted = {},
            onPromptSubmitted = { submitted = it },
        )
        testee.onWebViewMode()

        val captor = argumentCaptor<(String) -> Unit>()
        verify(widget).bindInputEvents(any(), any(), captor.capture(), any())
        captor.firstValue.invoke("hello")

        // Follow-ups in a running chat now route through the ViewModel too, so page context is attached
        // in one place; the manager no longer builds and sends its own in-chat event.
        assertEquals("hello", submitted?.prompt)
        assertEquals("model-1", submitted?.modelId)
        verify(jsMessaging, never()).sendSubscriptionEvent(any())
    }

    @Test
    fun `when chat submitted before any mode set then routes to new chat callback`() {
        val enabled = MutableStateFlow(true)
        whenever(duckChatInternal.observeNativeChatInputEnabled()).thenReturn(enabled)
        val widget = mock<NativeInputModeWidget>()
        val jsMessaging = mock<JsMessaging>()
        var submitted: NativeInputPrompt? = null
        testee.init(
            tabId = "tab",
            inputLayout = mockCard().withWidget(widget),
            jsMessaging = jsMessaging,
            lifecycleOwner = lifecycleOwner(),
            chatIdFlow = emptyFlow(),
            onSearchSubmitted = {},
            onPromptSubmitted = { submitted = it },
        )
        // Submit before onInputMode/onWebViewMode runs (lastMode still null): must start a new chat,
        // not fall through to the in-chat JS path.

        val captor = argumentCaptor<(String) -> Unit>()
        verify(widget).bindInputEvents(any(), any(), captor.capture(), any())
        captor.firstValue.invoke("hello")

        assertEquals("hello", submitted?.prompt)
        verify(jsMessaging, never()).sendSubscriptionEvent(any())
    }

    @Test
    fun `when voice chat entry enabled then widget voice chat is made available`() {
        val enabled = MutableStateFlow(true)
        whenever(duckChatInternal.observeNativeChatInputEnabled()).thenReturn(enabled)
        showVoiceChatEntry.value = true
        val widget = mock<NativeInputModeWidget>()
        testee.init(
            tabId = "tab",
            inputLayout = mockCard().withWidget(widget),
            jsMessaging = mock<JsMessaging>(),
            lifecycleOwner = lifecycleOwner(),
            chatIdFlow = emptyFlow(),
            onSearchSubmitted = {},
        )

        verify(widget).setVoiceChatAvailable(true)
    }

    @Test
    fun `when voice chat entry disabled then widget voice chat is not available`() {
        val enabled = MutableStateFlow(true)
        whenever(duckChatInternal.observeNativeChatInputEnabled()).thenReturn(enabled)
        showVoiceChatEntry.value = false
        val widget = mock<NativeInputModeWidget>()
        testee.init(
            tabId = "tab",
            inputLayout = mockCard().withWidget(widget),
            jsMessaging = mock<JsMessaging>(),
            lifecycleOwner = lifecycleOwner(),
            chatIdFlow = emptyFlow(),
            onSearchSubmitted = {},
        )

        verify(widget).setVoiceChatAvailable(false)
    }

    @Test
    fun `when a footer asks for the default model setting then the host callback runs`() {
        whenever(duckChatInternal.observeNativeChatInputEnabled()).thenReturn(MutableStateFlow(true))
        val widget = mock<NativeInputModeWidget>()
        var requests = 0
        testee.init(
            tabId = "tab",
            inputLayout = mockCard().withWidget(widget),
            jsMessaging = mock(),
            lifecycleOwner = lifecycleOwner(),
            chatIdFlow = emptyFlow(),
            onSearchSubmitted = {},
            onDefaultModelSettingsRequested = { requests++ },
        )

        val captor = argumentCaptor<() -> Unit>()
        verify(widget).onDefaultModelSettingsRequested = captor.capture()
        captor.firstValue.invoke()

        assertEquals(1, requests)
    }

    @Test
    fun `when init then widget voice chat click is wired to requested callback`() {
        val enabled = MutableStateFlow(true)
        whenever(duckChatInternal.observeNativeChatInputEnabled()).thenReturn(enabled)
        val widget = mock<NativeInputModeWidget>()
        var voiceChatRequested = false
        testee.init(
            tabId = "tab",
            inputLayout = mockCard().withWidget(widget),
            jsMessaging = mock<JsMessaging>(),
            lifecycleOwner = lifecycleOwner(),
            chatIdFlow = emptyFlow(),
            onSearchSubmitted = {},
            onVoiceChatRequested = { voiceChatRequested = true },
        )

        val captor = argumentCaptor<() -> Unit>()
        verify(widget).onVoiceChatClick = captor.capture()
        captor.firstValue.invoke()

        assertTrue(voiceChatRequested)
    }

    @Test
    fun `when voice search device available and duck ai toggle on then widget voice search is made available`() {
        val enabled = MutableStateFlow(true)
        whenever(duckChatInternal.observeNativeChatInputEnabled()).thenReturn(enabled)
        voiceSearchAvailable.value = true
        showVoiceSearchToggle.value = true
        val widget = mock<NativeInputModeWidget>()
        testee.init(
            tabId = "tab",
            inputLayout = mockCard().withWidget(widget),
            jsMessaging = mock<JsMessaging>(),
            lifecycleOwner = lifecycleOwner(),
            chatIdFlow = emptyFlow(),
            onSearchSubmitted = {},
        )

        verify(widget).setVoiceSearchAvailable(true)
    }

    @Test
    fun `when voice search device unavailable then widget voice search is not available`() {
        val enabled = MutableStateFlow(true)
        whenever(duckChatInternal.observeNativeChatInputEnabled()).thenReturn(enabled)
        voiceSearchAvailable.value = false
        showVoiceSearchToggle.value = true
        val widget = mock<NativeInputModeWidget>()
        testee.init(
            tabId = "tab",
            inputLayout = mockCard().withWidget(widget),
            jsMessaging = mock<JsMessaging>(),
            lifecycleOwner = lifecycleOwner(),
            chatIdFlow = emptyFlow(),
            onSearchSubmitted = {},
        )

        verify(widget).setVoiceSearchAvailable(false)
    }

    @Test
    fun `when voice search device available but duck ai toggle off then widget voice search is not available`() {
        val enabled = MutableStateFlow(true)
        whenever(duckChatInternal.observeNativeChatInputEnabled()).thenReturn(enabled)
        voiceSearchAvailable.value = true
        showVoiceSearchToggle.value = false
        val widget = mock<NativeInputModeWidget>()
        testee.init(
            tabId = "tab",
            inputLayout = mockCard().withWidget(widget),
            jsMessaging = mock<JsMessaging>(),
            lifecycleOwner = lifecycleOwner(),
            chatIdFlow = emptyFlow(),
            onSearchSubmitted = {},
        )

        verify(widget).setVoiceSearchAvailable(false)
    }

    @Test
    fun `when duck ai voice search toggle turns off then widget voice search becomes unavailable`() {
        val enabled = MutableStateFlow(true)
        whenever(duckChatInternal.observeNativeChatInputEnabled()).thenReturn(enabled)
        voiceSearchAvailable.value = true
        showVoiceSearchToggle.value = true
        val widget = mock<NativeInputModeWidget>()
        testee.init(
            tabId = "tab",
            inputLayout = mockCard().withWidget(widget),
            jsMessaging = mock<JsMessaging>(),
            lifecycleOwner = lifecycleOwner(),
            chatIdFlow = emptyFlow(),
            onSearchSubmitted = {},
        )
        verify(widget).setVoiceSearchAvailable(true)

        // Toggling the Duck.ai voice-search entry point off must re-emit and hide the mic immediately.
        showVoiceSearchToggle.value = false

        verify(widget).setVoiceSearchAvailable(false)
    }

    @Test
    fun `when init then widget voice search click is wired to requested callback`() {
        val enabled = MutableStateFlow(true)
        whenever(duckChatInternal.observeNativeChatInputEnabled()).thenReturn(enabled)
        val widget = mock<NativeInputModeWidget>()
        var voiceSearchRequested = false
        testee.init(
            tabId = "tab",
            inputLayout = mockCard().withWidget(widget),
            jsMessaging = mock<JsMessaging>(),
            lifecycleOwner = lifecycleOwner(),
            chatIdFlow = emptyFlow(),
            onSearchSubmitted = {},
            onVoiceSearchRequested = { voiceSearchRequested = true },
        )

        val captor = argumentCaptor<() -> Unit>()
        verify(widget).onVoiceSearchClick = captor.capture()
        captor.firstValue.invoke()

        assertTrue(voiceSearchRequested)
    }

    @Test
    fun `when input focus changes then submitNativeInputFocused is sent with the focused flag`() {
        val enabled = MutableStateFlow(true)
        whenever(duckChatInternal.observeNativeChatInputEnabled()).thenReturn(enabled)
        val widget = mock<NativeInputModeWidget>()
        val jsMessaging = mock<JsMessaging>()
        testee.init(
            tabId = "tab",
            inputLayout = mockCard().withWidget(widget),
            jsMessaging = jsMessaging,
            lifecycleOwner = lifecycleOwner(),
            chatIdFlow = emptyFlow(),
            onSearchSubmitted = {},
        )

        val listener = argumentCaptor<(Boolean) -> Unit>()
        verify(widget).onInputFocusChanged = listener.capture()
        listener.firstValue.invoke(true)
        listener.firstValue.invoke(false)

        val events = argumentCaptor<SubscriptionEventData>()
        verify(jsMessaging, times(2)).sendSubscriptionEvent(events.capture())
        assertEquals("aiChat", events.firstValue.featureName)
        assertEquals("submitNativeInputFocused", events.firstValue.subscriptionName)
        assertTrue(events.firstValue.params.getBoolean("focused"))
        assertFalse(events.secondValue.params.getBoolean("focused"))
    }

    @Test
    fun `when input focus changes then focus change is reported`() {
        val enabled = MutableStateFlow(true)
        whenever(duckChatInternal.observeNativeChatInputEnabled()).thenReturn(enabled)
        val widget = mock<NativeInputModeWidget>()
        val focusChanges = mutableListOf<Boolean>()
        testee.init(
            tabId = "tab",
            inputLayout = mockCard().withWidget(widget),
            jsMessaging = mock<JsMessaging>(),
            lifecycleOwner = lifecycleOwner(),
            chatIdFlow = emptyFlow(),
            onSearchSubmitted = {},
            onInputFocusChanged = { focusChanges += it },
        )

        val listener = argumentCaptor<(Boolean) -> Unit>()
        verify(widget).onInputFocusChanged = listener.capture()
        listener.firstValue.invoke(true)
        listener.firstValue.invoke(false)

        assertEquals(listOf(true, false), focusChanges)
    }

    private fun mockCard(): NativeInputLayout = mock()

    private fun NativeInputLayout.withWidget(widget: NativeInputModeWidget): NativeInputLayout = apply {
        whenever(this.widget).thenReturn(widget)
    }

    private fun lifecycleOwner(): LifecycleOwner {
        val owner = object : LifecycleOwner {
            lateinit var registry: LifecycleRegistry
            override val lifecycle: Lifecycle get() = registry
        }
        // createUnsafe bypasses the main-thread assertion so the registry can be driven from the test thread.
        owner.registry = LifecycleRegistry.createUnsafe(owner).apply { currentState = Lifecycle.State.RESUMED }
        return owner
    }

    private class FakeStatePublisher : NativeInputStatePublisher {
        private val states = mutableMapOf<String, NativeInputState>()

        fun state(tabId: String): NativeInputState = states[tabId] ?: NativeInputState.zero()

        override fun publish(tabId: String, state: NativeInputState) {
            states[tabId] = state
        }

        override fun update(tabId: String, transform: (NativeInputState) -> NativeInputState) {
            states[tabId] = transform(state(tabId))
        }

        override fun clearTab(tabId: String) {
            states.remove(tabId)
        }

        override fun clearAll() = states.clear()
    }
}
