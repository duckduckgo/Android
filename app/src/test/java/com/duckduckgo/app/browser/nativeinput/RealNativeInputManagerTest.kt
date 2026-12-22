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

package com.duckduckgo.app.browser.nativeinput

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.net.Uri
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewPropertyAnimator
import android.view.ViewTreeObserver
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.LiveData
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.duckduckgo.app.browser.R
import com.duckduckgo.app.browser.omnibar.Omnibar
import com.duckduckgo.app.browser.omnibar.OmnibarLayout
import com.duckduckgo.app.browser.omnibar.OmnibarType
import com.duckduckgo.app.browser.omnibar.QueryUrlPredictor
import com.duckduckgo.app.pixels.AppPixelName
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.tabs.DuckChatLaunch
import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.utils.edgetoedge.EdgeToEdgeHandler
import com.duckduckgo.duckchat.api.DuckAiFeatureState
import com.duckduckgo.duckchat.api.DuckChat
import com.duckduckgo.duckchat.api.DuckChatEntryPoint
import com.duckduckgo.duckchat.api.DuckChatInputModeState
import com.duckduckgo.duckchat.api.NativeInputEventListener
import com.duckduckgo.duckchat.api.nativeinput.NativeInputState
import com.duckduckgo.duckchat.api.nativeinput.NewChatHintsRenderer
import com.duckduckgo.duckchat.impl.responseready.optincard.ResponseReadyOptInCardRenderer
import com.duckduckgo.duckchat.impl.ui.nativeinput.views.NativeInputWidget
import com.duckduckgo.duckchat.store.impl.DuckAiChat
import com.duckduckgo.duckchat.store.impl.DuckAiChatStore
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle.State
import com.duckduckgo.navigation.api.GlobalActivityStarter
import com.duckduckgo.voice.api.VoiceSearchAvailability
import com.google.android.material.card.MaterialCardView
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.clearInvocations
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.spy
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class RealNativeInputManagerTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val duckChat: DuckChat = mock()
    private val animator: NativeInputAnimator = mock()
    private val voiceSearchAvailability: VoiceSearchAvailability = mock()
    private val globalActivityStarter: GlobalActivityStarter = mock()
    private val queryUrlPredictor: QueryUrlPredictor = mock()
    private val duckAiFeatureState: DuckAiFeatureState = mock()
    private val duckChatInputModeState: DuckChatInputModeState = mock()
    private val pixel: Pixel = mock()
    private val nativeInputEventListener: NativeInputEventListener = mock()
    private val edgeToEdgeHandler = EdgeToEdgeHandler()
    private val duckAiChatStore: DuckAiChatStore = mock()
    private var autoFocusWidgetRoot: View? = null
    private var newChatHints: View? = null
    private val newChatHintsRenderer = object : NewChatHintsRenderer {
        override suspend fun create(context: Context, tabId: String): View = View(context).also { newChatHints = it }
    }
    private val optInCardRequests = mutableListOf<String>()
    private var optInCard: View? = null
    private var optInCardKillSwitchOn = true
    private var optInCardCreateGate: CompletableDeferred<Unit>? = null
    private val optInCardRenderer = object : ResponseReadyOptInCardRenderer {
        override suspend fun create(context: Context, tabId: String): View? {
            optInCardRequests += tabId
            optInCardCreateGate?.await()
            if (!optInCardKillSwitchOn) return null
            return View(context).also { optInCard = it }
        }
    }
    private val nativeInputStateBugKillSwitch = FakeFeatureToggleFactory.create(NativeInputStateBugKillSwitch::class.java)
    private val nativeInputRecalculateContentPaddingOnTabSwitchFeature = FakeFeatureToggleFactory.create(
        NativeInputRecalculateContentPaddingOnTabSwitchFeature::class.java,
    )

    private val appForegroundVisits = object : AppForegroundVisits {
        override val current = MutableStateFlow(1)
    }

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val layoutResources: Resources = spy(context.resources)
    private var rootHasWindowFocus = true
    private val rootView: ViewGroup = object : FrameLayout(context) {
        override fun getResources(): Resources = layoutResources
        override fun hasWindowFocus(): Boolean = rootHasWindowFocus
    }
    private val omnibar: Omnibar = mock()
    private val lifecycleOwner = FakeLifecycleOwner()

    private lateinit var testee: RealNativeInputManager

    private val inputModeCapabilityFlow = MutableStateFlow(NativeInputState.InputMode.SEARCH_AND_DUCK_AI)

    @Before
    fun setUp() {
        doReturn(8).whenever(layoutResources).getDimensionPixelSize(com.duckduckgo.mobile.android.R.dimen.keyline_2)
        whenever(duckChatInputModeState.inputModeCapability).thenReturn(inputModeCapabilityFlow)
        whenever(duckChat.observeNativeInputNavBarEnabled()).thenReturn(MutableStateFlow(false))
        whenever(voiceSearchAvailability.observeVoiceSearchAvailability()).thenReturn(MutableStateFlow(false))
        testee = RealNativeInputManager(
            duckChat,
            animator,
            voiceSearchAvailability,
            globalActivityStarter,
            queryUrlPredictor,
            duckAiFeatureState,
            duckChatInputModeState,
            pixel,
            nativeInputStateBugKillSwitch,
            nativeInputEventListener,
            edgeToEdgeHandler,
            duckAiChatStore,
            newChatHintsRenderer,
            optInCardRenderer,
            nativeInputRecalculateContentPaddingOnTabSwitchFeature,
            appForegroundVisits,
        )
    }

    @Test
    fun whenExistingConversationIsSelectedThenPreviousKeyboardIsHidden() = runTest {
        whenever(duckAiChatStore.hasMigrated()).thenReturn(false)
        val widget = givenAutoFocusWidget(hasOtherFocus = true, url = MutableStateFlow("https://duck.ai/chat?chatID=existing"))
        val root = requireNotNull(autoFocusWidgetRoot).parent as ViewGroup
        val inputMethodManager = root.context.getSystemService(InputMethodManager::class.java)
        inputMethodManager.showSoftInput(root.findFocus(), InputMethodManager.SHOW_IMPLICIT)
        assertTrue(shadowOf(inputMethodManager).isSoftInputVisible)

        testee.onTabVisibilityChanged(true)
        testee.requestTabInputFocus()
        shadowOf(Looper.getMainLooper()).idle()

        assertFalse(shadowOf(inputMethodManager).isSoftInputVisible)
        verify(widget, never()).focusInput(any())
        verify(widget, never()).requestInputFocus()
    }

    @Test
    fun whenAttachmentPickerReturnsToExistingChatThenKeyboardIsNotDismissed() = runTest {
        whenever(duckAiChatStore.hasMigrated()).thenReturn(false)
        val widget = givenAutoFocusWidget(hasOtherFocus = true, url = MutableStateFlow("https://duck.ai/chat?chatID=existing"))
        val root = requireNotNull(autoFocusWidgetRoot).parent as ViewGroup
        val inputMethodManager = root.context.getSystemService(InputMethodManager::class.java)
        testee.onTabVisibilityChanged(true)
        shadowOf(Looper.getMainLooper()).idle()
        clearInvocations(widget)
        testee.setPickingImage(true)
        testee.onTabVisibilityChanged(false)
        inputMethodManager.showSoftInput(root.findFocus(), InputMethodManager.SHOW_IMPLICIT)

        testee.onTabVisibilityChanged(true)
        shadowOf(Looper.getMainLooper()).idle()

        assertTrue(shadowOf(inputMethodManager).isSoftInputVisible)
        verify(widget, never()).clearInputFocus()
    }

    @Test
    fun whenNewChatIsSelectedThenWidgetFocusesOnlyOnce() {
        val widget = givenAutoFocusWidget()
        testee.onTabVisibilityChanged(true)
        testee.requestTabInputFocus()
        shadowOf(Looper.getMainLooper()).idle()
        verify(widget).focusInput(any())
        testee.onTabVisibilityChanged(true)
        shadowOf(Looper.getMainLooper()).idle()
        verify(widget, times(1)).focusInput(any())
    }

    @Test
    fun whenEmptyChatBecomesVisibleAgainThenKeyboardStaysDown() {
        val widget = givenAutoFocusWidget()
        testee.onTabVisibilityChanged(true)
        testee.requestTabInputFocus()
        shadowOf(Looper.getMainLooper()).idle()
        verify(widget).focusInput(any())

        testee.onTabVisibilityChanged(false)
        shadowOf(Looper.getMainLooper()).idle()
        verify(widget, times(1)).focusInput(any())

        testee.onTabVisibilityChanged(true)
        shadowOf(Looper.getMainLooper()).idle()

        verify(widget, times(1)).focusInput(any())
    }

    @Test
    fun whenTabIsHiddenWhileChatInputHasFocusThenFocusIsReleased() {
        val widget = givenAutoFocusWidget()
        whenever(widget.hasInputFocus()).thenReturn(true)
        testee.onTabVisibilityChanged(true)

        testee.onTabVisibilityChanged(false)

        verify(widget).clearInputFocus()
    }

    @Test
    fun whenComposerIsHiddenThenWidgetFocusesOnceItIsShown() {
        val widget = givenAutoFocusWidget()
        autoFocusWidgetRoot?.visibility = View.GONE
        shadowOf(Looper.getMainLooper()).idle()
        testee.onTabVisibilityChanged(true)
        testee.requestTabInputFocus()
        shadowOf(Looper.getMainLooper()).idle()
        verify(widget, never()).focusInput(any())

        autoFocusWidgetRoot?.visibility = View.VISIBLE
        shadowOf(Looper.getMainLooper()).idle()

        verify(widget).focusInput(any())
    }

    @Test
    fun whenUrlIsNotNewChatBeforeReadyThenWidgetStillFocusesOnNewChat() = runTest {
        whenever(duckAiChatStore.hasMigrated()).thenReturn(false)
        val url = MutableStateFlow<String?>("https://duck.ai/chat?chatID=previous")
        val widget = givenAutoFocusWidget(url = url)
        testee.onTabVisibilityChanged(true)
        shadowOf(Looper.getMainLooper()).idle()

        url.value = "https://duck.ai/chat"
        testee.requestTabInputFocus()
        shadowOf(Looper.getMainLooper()).idle()

        verify(widget).focusInput(any())
    }

    @Test
    fun whenNewChatIsInBackgroundThenWidgetWaitsForVisibility() {
        val widget = givenAutoFocusWidget()
        testee.requestTabInputFocus()
        shadowOf(Looper.getMainLooper()).idle()
        verify(widget, never()).focusInput(any())

        testee.onTabVisibilityChanged(true)
        shadowOf(Looper.getMainLooper()).idle()
        verify(widget).focusInput(any())
    }

    @Test
    fun whenHardwareKeyboardConnectedThenWidgetOnlyRequestsFocus() {
        val widget = givenAutoFocusWidget(hardwareKeyboard = true)
        testee.onTabVisibilityChanged(true)
        testee.requestTabInputFocus()
        shadowOf(Looper.getMainLooper()).idle()
        verify(widget).requestInputFocus()
        verify(widget, never()).focusInput(any())
    }

    @Test
    fun whenButtonHasFocusWithHardwareKeyboardThenChatInputCanReceiveFocus() {
        val widget = givenAutoFocusWidget(hardwareKeyboard = true)
        testee.onTabVisibilityChanged(true)
        shadowOf(Looper.getMainLooper()).idle()
        clearInvocations(widget)
        testee.requestTabInputFocus()

        val root = requireNotNull(autoFocusWidgetRoot).parent as ViewGroup
        val button = Button(root.context).apply { isFocusableInTouchMode = true }
        root.addView(button)
        button.requestFocus()
        shadowOf(Looper.getMainLooper()).idle()

        verify(widget).requestInputFocus()
        verify(widget, never()).focusInput(any())
    }

    @Test
    fun whenAnotherInputHasFocusThenWidgetNeverStealsIt() {
        val widget = givenAutoFocusWidget(hasOtherFocus = true)
        testee.onTabVisibilityChanged(true)
        testee.requestTabInputFocus()
        shadowOf(Looper.getMainLooper()).idle()
        verify(widget, never()).focusInput(any())
        verify(widget, never()).requestInputFocus()
    }

    @Test
    fun whenAnotherInputReleasesFocusThenPendingNewChatFocusIsRetried() {
        val widget = givenAutoFocusWidget(hasOtherFocus = true)
        testee.onTabVisibilityChanged(true)
        testee.requestTabInputFocus()
        shadowOf(Looper.getMainLooper()).idle()
        verify(widget, never()).focusInput(any())

        val root = requireNotNull(autoFocusWidgetRoot).parent as ViewGroup
        val dummy = View(root.context).apply {
            id = R.id.focusDummy
            isFocusableInTouchMode = true
        }
        root.addView(dummy)
        dummy.requestFocus()
        shadowOf(Looper.getMainLooper()).idle()

        verify(widget).focusInput(any())
    }

    @Test
    fun whenAnotherInputTakesFocusThenPendingRequestExpiresBeforeItCanRetry() {
        val widget = givenAutoFocusWidget()
        testee.onTabVisibilityChanged(true)
        shadowOf(Looper.getMainLooper()).idle()
        clearInvocations(widget)
        testee.requestTabInputFocus()

        val root = requireNotNull(autoFocusWidgetRoot).parent as ViewGroup
        val otherInput = EditText(root.context)
        root.addView(otherInput)
        otherInput.requestFocus()
        shadowOf(Looper.getMainLooper()).idle()

        verify(widget, never()).focusInput(any())

        val dummy = View(root.context).apply {
            id = R.id.focusDummy
            isFocusableInTouchMode = true
        }
        root.addView(dummy)
        dummy.requestFocus()
        root.viewTreeObserver.dispatchOnGlobalLayout()
        shadowOf(Looper.getMainLooper()).idle()

        verify(widget, never()).focusInput(any())
        verify(widget, never()).requestInputFocus()
    }

    @Test
    fun whenChatInputAlreadyHasFocusButKeyboardIsHiddenThenKeyboardIsShown() {
        val widget = givenAutoFocusWidget()
        whenever(widget.hasInputFocus()).thenReturn(true)
        testee.onTabVisibilityChanged(true)
        testee.requestTabInputFocus()
        shadowOf(Looper.getMainLooper()).idle()

        verify(widget).focusInput(any())
    }

    @Test
    fun whenPromptUrlThenWidgetDoesNotFocus() {
        val widget = givenAutoFocusWidget(url = MutableStateFlow("https://duck.ai/chat?prompt=1"))
        testee.onTabVisibilityChanged(true)
        testee.requestTabInputFocus()
        shadowOf(Looper.getMainLooper()).idle()
        verify(widget, never()).focusInput(any())
    }

    @Test
    fun whenPromptParameterIsRemovedThenWidgetDoesNotAutoFocus() {
        val url = MutableStateFlow<String?>("https://duck.ai/chat?prompt=1")
        val widget = givenAutoFocusWidget(url = url)
        testee.onTabVisibilityChanged(true)
        testee.requestTabInputFocus()
        shadowOf(Looper.getMainLooper()).idle()

        url.value = "https://duck.ai/chat"
        shadowOf(Looper.getMainLooper()).idle()

        verify(widget, never()).focusInput(any())
    }

    @Test
    fun whenNewChatUrlParametersChangeAfterFocusThenWidgetDoesNotFocusAgain() {
        val url = MutableStateFlow<String?>("https://duck.ai/chat")
        val widget = givenAutoFocusWidget(url = url)
        testee.onTabVisibilityChanged(true)
        testee.requestTabInputFocus()
        shadowOf(Looper.getMainLooper()).idle()

        url.value = "https://duck.ai/chat?native-input=true"
        shadowOf(Looper.getMainLooper()).idle()

        verify(widget, times(1)).focusInput(any())
    }

    @Test
    fun whenPromptIsSubmittedBeforePostedFocusThenWidgetDoesNotFocus() {
        val widget = givenAutoFocusWidget()
        testee.onTabVisibilityChanged(true)
        testee.requestTabInputFocus()
        requireNotNull(autoFocusWidgetRoot)
            .findViewById<TestNativeInputWidget>(com.duckduckgo.duckchat.impl.R.id.inputModeWidget)
            .submitMessage("A prompt")
        shadowOf(Looper.getMainLooper()).idle()

        verify(nativeInputEventListener).onChatPromptSubmitted()
        verify(widget, never()).focusInput(any())
    }

    @Test
    fun whenFocusRequestIsCancelledBeforePostedAttemptThenWidgetDoesNotFocus() {
        val widget = givenAutoFocusWidget()
        testee.onTabVisibilityChanged(true)
        testee.requestTabInputFocus()
        testee.onTabVisibilityChanged(false)
        shadowOf(Looper.getMainLooper()).idle()

        verify(widget, never()).focusInput(any())
    }

    @Test
    fun whenExistingChatNavigatesToNewChatThenWidgetFocuses() = runTest {
        whenever(duckAiChatStore.hasMigrated()).thenReturn(false)
        val url = MutableStateFlow<String?>("https://duck.ai/chat?chatID=previous")
        val widget = givenAutoFocusWidget(url = url)
        testee.onTabVisibilityChanged(true)
        testee.requestTabInputFocus()
        shadowOf(Looper.getMainLooper()).idle()
        verify(widget, never()).focusInput(any())

        url.value = "https://duck.ai/chat"
        shadowOf(Looper.getMainLooper()).idle()
        verify(widget).focusInput(any())
    }

    @Test
    fun whenVisibleNewChatNavigatesToExistingChatThenKeyboardIsHidden() = runTest {
        whenever(duckAiChatStore.hasMigrated()).thenReturn(false)
        val url = MutableStateFlow<String?>("https://duck.ai/chat")
        val (widget, inputMethodManager) = givenVisibleWidgetWithKeyboardUp(url)

        url.value = "https://duck.ai/chat?chatID=a"
        shadowOf(Looper.getMainLooper()).idle()

        assertFalse(shadowOf(inputMethodManager).isSoftInputVisible)
        verify(widget).clearInputFocus()
    }

    @Test
    fun whenVisibleExistingChatNavigatesToAnotherChatThenKeyboardIsHidden() = runTest {
        whenever(duckAiChatStore.hasMigrated()).thenReturn(false)
        val url = MutableStateFlow<String?>("https://duck.ai/chat?chatID=a")
        val (widget, inputMethodManager) = givenVisibleWidgetWithKeyboardUp(url)

        url.value = "https://duck.ai/chat?chatID=b"
        shadowOf(Looper.getMainLooper()).idle()

        assertFalse(shadowOf(inputMethodManager).isSoftInputVisible)
        verify(widget).clearInputFocus()
    }

    @Test
    fun whenVisibleNewChatNavigatesToPromptThenKeyboardIsHidden() {
        val url = MutableStateFlow<String?>("https://duck.ai/chat")
        val (widget, inputMethodManager) = givenVisibleWidgetWithKeyboardUp(url)

        url.value = "https://duck.ai/chat?prompt=1"
        shadowOf(Looper.getMainLooper()).idle()

        assertFalse(shadowOf(inputMethodManager).isSoftInputVisible)
        verify(widget).clearInputFocus()
    }

    @Test
    fun whenViewAttachesToNewWindowThenShownChangesStillTriggerFocus() {
        val widget = givenAutoFocusWidget()
        val wrapper = requireNotNull(autoFocusWidgetRoot)
        val root = wrapper.parent as View
        val previousActivity = root.context as Activity
        root.visibility = View.GONE
        shadowOf(Looper.getMainLooper()).idle()
        previousActivity.setContentView(View(previousActivity))
        shadowOf(Looper.getMainLooper()).idle()

        val nextActivity = Robolectric.buildActivity(Activity::class.java).setup().get()
        nextActivity.setContentView(root)
        testee.onTabVisibilityChanged(true)
        testee.requestTabInputFocus()
        shadowOf(Looper.getMainLooper()).idle()
        verify(widget, never()).focusInput(any())

        root.visibility = View.VISIBLE
        shadowOf(Looper.getMainLooper()).idle()
        verify(widget).focusInput(any())
    }

    @Test
    fun whenUrlBecomesIneligibleBeforePostedFocusThenWidgetDoesNotFocus() = runTest {
        whenever(duckAiChatStore.hasMigrated()).thenReturn(false)
        val url = MutableStateFlow<String?>("https://duck.ai/chat")
        val widget = givenAutoFocusWidget(url = url)
        testee.onTabVisibilityChanged(true)
        testee.requestTabInputFocus()
        url.value = "https://duck.ai/chat?chatID=previous"
        shadowOf(Looper.getMainLooper()).idle()

        verify(widget, never()).focusInput(any())
    }

    @Test
    fun whenImageGenerationWidgetIsReusedForNewChatThenAutoFocusStillWorks() {
        val widget = givenAutoFocusWidget(forceImageGeneration = true)
        shadowOf(Looper.getMainLooper()).idle()
        verify(widget).focusInput(any())

        testee.onTabVisibilityChanged(true)
        testee.requestTabInputFocus()
        shadowOf(Looper.getMainLooper()).idle()
        verify(widget, times(2)).focusInput(any())
    }

    @Test
    fun whenImageGenerationOpensOnExistingChatThenItsKeyboardIsNotClosed() = runTest {
        whenever(duckAiChatStore.hasMigrated()).thenReturn(false)
        val widget = givenAutoFocusWidget(
            forceImageGeneration = true,
            url = MutableStateFlow("https://duck.ai/chat?chatID=existing"),
            visibleBeforeShow = true,
        )
        shadowOf(Looper.getMainLooper()).idle()

        verify(widget).focusInput(any())
        verify(widget, never()).clearInputFocus()
    }

    @Test
    fun whenPickerIsCancelledThenLaterTabHideReleasesFocus() {
        val widget = givenAutoFocusWidget()
        testee.setPickingImage(true)
        testee.onTabVisibilityChanged(true)
        shadowOf(Looper.getMainLooper()).idle()
        whenever(widget.hasInputFocus()).thenReturn(true)

        testee.onTabVisibilityChanged(false)

        verify(widget).clearInputFocus()
    }

    private fun givenVisibleWidgetWithKeyboardUp(url: MutableStateFlow<String?>): Pair<NativeInputWidget, InputMethodManager> {
        val widget = givenAutoFocusWidget(hasOtherFocus = true, url = url)
        whenever(widget.hasInputFocus()).thenReturn(true)
        testee.onTabVisibilityChanged(true)
        shadowOf(Looper.getMainLooper()).idle()
        clearInvocations(widget)
        val root = requireNotNull(autoFocusWidgetRoot).parent as ViewGroup
        val inputMethodManager = root.context.getSystemService(InputMethodManager::class.java)
        inputMethodManager.showSoftInput(root.findFocus(), InputMethodManager.SHOW_IMPLICIT)
        assertTrue(shadowOf(inputMethodManager).isSoftInputVisible)
        return widget to inputMethodManager
    }

    private fun givenAutoFocusWidget(
        hardwareKeyboard: Boolean = false,
        forceImageGeneration: Boolean = false,
        hasOtherFocus: Boolean = false,
        url: MutableStateFlow<String?> = MutableStateFlow("https://duck.ai/chat"),
        visibleBeforeShow: Boolean = false,
    ): NativeInputWidget {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val root = object : FrameLayout(activity) {
            override fun getResources(): Resources = layoutResources
        }
        activity.setContentView(root)
        root.addView(FrameLayout(activity).apply { id = R.id.includeNewBrowserTab })
        if (hasOtherFocus) {
            root.addView(
                EditText(activity).apply {
                    isFocusableInTouchMode = true
                },
            )
            root.getChildAt(1).requestFocus()
        }
        root.addView(
            View(activity).apply {
                id = R.id.focusDummy
                isFocusableInTouchMode = true
            },
        )
        root.resources.configuration.keyboard = if (hardwareKeyboard) Configuration.KEYBOARD_QWERTY else Configuration.KEYBOARD_NOKEYS
        whenever(duckChat.observeNativeChatInputEnabled()).thenReturn(MutableStateFlow(true))
        whenever(duckAiFeatureState.showVoiceSearchToggle).thenReturn(MutableStateFlow(false))
        whenever(duckAiFeatureState.showVoiceChatEntry).thenReturn(MutableStateFlow(false))
        whenever(duckChat.isDuckChatUrl(any<Uri>())).thenReturn(true)
        whenever(omnibar.viewMode).thenReturn(Omnibar.ViewMode.DuckAI)
        whenever(omnibar.getText()).thenReturn("")
        testee.init(omnibar, root, lifecycleOwner)
        if (visibleBeforeShow) testee.onTabVisibilityChanged(true)
        val delegate: NativeInputWidget = mock()
        val widget = TestNativeInputWidget(activity, delegate).apply { id = com.duckduckgo.duckchat.impl.R.id.inputModeWidget }
        val widgetView = object : FrameLayout(activity) {
            override fun hasWindowFocus(): Boolean = true
        }.apply {
            id = R.id.inputModeRoot
            addView(FrameLayout(activity).apply { id = R.id.responseReadyOptInCardSlot })
            addView(
                FrameLayout(activity).apply {
                    id = R.id.inputModeWidgetCard
                    addView(widget)
                },
            )
        }
        autoFocusWidgetRoot = widgetView
        val inflater: LayoutInflater = mock()
        whenever(inflater.inflate(any<Int>(), any<ViewGroup>(), any<Boolean>())).thenReturn(widgetView)
        testee.showNativeInput(
            tabId = "tab",
            layoutInflater = inflater,
            lifecycleOwner = lifecycleOwner,
            tabs = mock<LiveData<List<TabEntity>>>(),
            currentTabUrl = url,
            launch = if (forceImageGeneration) DuckChatLaunch.ImageGeneration() else DuckChatLaunch.Open(),
            callbacks = NativeInputCallbacks(
                onSearchTextChanged = {},
                onSearchSubmitted = {},
                onDuckAiChatSubmitted = { _, _, _, _, _, _, _, _ -> },
                onChatSuggestionSelected = {},
                onClearAutocomplete = {},
                onStopTapped = {},
            ),
        )
        return delegate
    }

    @Test
    fun whenDuckAiInputIsShownThenOptInCardIsAddedToItsSlotForTheTab() {
        givenAutoFocusWidget()
        idle()

        val slot = requireNotNull(autoFocusWidgetRoot).findViewById<ViewGroup>(R.id.responseReadyOptInCardSlot)
        assertEquals(listOf("tab"), optInCardRequests)
        assertSame(optInCard, slot.getChildAt(0))
    }

    @Test
    fun whenOptInCardCreationIsStillRunningThenNewChatHintsAreAlreadyAdded() {
        val gate = CompletableDeferred<Unit>()
        optInCardCreateGate = gate

        givenAutoFocusWidget()
        idle()

        val slot = requireNotNull(autoFocusWidgetRoot).findViewById<ViewGroup>(R.id.responseReadyOptInCardSlot)
        assertEquals(listOf("tab"), optInCardRequests)
        assertNotNull(requireNotNull(newChatHints).parent)
        assertEquals(0, slot.childCount)

        gate.complete(Unit)
        idle()

        assertSame(optInCard, slot.getChildAt(0))
    }

    @Test
    fun whenOptInCardRendererReturnsNullThenTheSlotStaysEmpty() {
        optInCardKillSwitchOn = false

        givenAutoFocusWidget()
        idle()

        val slot = requireNotNull(autoFocusWidgetRoot).findViewById<ViewGroup>(R.id.responseReadyOptInCardSlot)
        assertEquals(listOf("tab"), optInCardRequests)
        assertEquals(0, slot.childCount)
    }

    @Test
    fun whenDuckAiSettingsPageIsShownThenNoOptInCardIsRequested() {
        givenAutoFocusWidget(url = MutableStateFlow("https://duck.ai/chat?settings=open"))
        idle()

        assertEquals(emptyList<String>(), optInCardRequests)
    }

    @Test
    fun whenDuckAiInputIsShownAgainForTheSameWidgetThenItKeepsOneOptInCard() {
        givenAutoFocusWidget()
        idle()

        testee.showNativeInput(
            tabId = "tab",
            layoutInflater = mock(),
            lifecycleOwner = lifecycleOwner,
            tabs = mock<LiveData<List<TabEntity>>>(),
            currentTabUrl = MutableStateFlow("https://duck.ai/chat"),
            callbacks = mock<NativeInputCallbacks>(),
        )
        idle()

        val slot = requireNotNull(autoFocusWidgetRoot).findViewById<ViewGroup>(R.id.responseReadyOptInCardSlot)
        assertEquals(1, optInCardRequests.size)
        assertEquals(1, slot.childCount)
    }

    @Test
    fun whenBrowserInputIsShownThenNoOptInCardIsRequested() {
        givenBrowserInputReady()

        showPrefilledWidget(prefill = QUERY, onSearchResultsPage = false)
        idle()

        assertEquals(emptyList<String>(), optInCardRequests)
    }

    @Test
    fun whenDuckAiInputIsRemovedThenOptInCardLeavesItsSlot() {
        givenAutoFocusWidget()
        idle()
        val slot = requireNotNull(autoFocusWidgetRoot).findViewById<ViewGroup>(R.id.responseReadyOptInCardSlot)

        testee.hideNativeInput(animate = false, isNavigation = true)

        assertEquals(0, slot.childCount)
        assertEquals(View.GONE, slot.visibility)
    }

    @Test
    fun whenExitMorphStartsAfterLeavingDuckAiModeThenOptInCardIsRemovedFirst() {
        givenAutoFocusWidget()
        idle()
        val slot = requireNotNull(autoFocusWidgetRoot).findViewById<ViewGroup>(R.id.responseReadyOptInCardSlot)
        givenOmnibarCard()
        whenever(omnibar.viewMode).thenReturn(Omnibar.ViewMode.Browser(null))

        testee.hideNativeInput(animate = true, isNavigation = false)

        verify(animator).animateExit(any(), any(), any(), any(), any(), any(), any())
        assertEquals(0, slot.childCount)
        assertEquals(View.GONE, slot.visibility)
    }

    @Test
    fun whenDuckAiWidgetIsAddedThenBottomCardChromeIsAlreadyApplied() {
        whenever(duckChat.observeNativeChatInputEnabled()).thenReturn(MutableStateFlow(true))
        whenever(duckAiFeatureState.showVoiceSearchToggle).thenReturn(MutableStateFlow(false))
        whenever(duckAiFeatureState.showVoiceChatEntry).thenReturn(MutableStateFlow(false))
        whenever(omnibar.viewMode).thenReturn(Omnibar.ViewMode.DuckAI)
        whenever(omnibar.getText()).thenReturn("")
        testee.init(omnibar, rootView, lifecycleOwner)
        rootView.addView(FrameLayout(context).apply { id = R.id.includeNewBrowserTab })
        val widgetDelegate: NativeInputWidget = mock()
        val widget = TestNativeInputWidget(context, widgetDelegate).apply { id = com.duckduckgo.duckchat.impl.R.id.inputModeWidget }
        val widgetView = FrameLayout(context).apply {
            id = R.id.inputModeRoot
            addView(
                FrameLayout(context).apply {
                    id = R.id.inputModeWidgetCard
                    addView(widget)
                },
            )
        }
        val inflater: LayoutInflater = mock()
        whenever(inflater.inflate(any<Int>(), any<ViewGroup>(), any<Boolean>())).thenReturn(widgetView)
        var inspectedBeforeConfiguration = false
        rootView.setOnHierarchyChangeListener(
            object : ViewGroup.OnHierarchyChangeListener {
                override fun onChildViewAdded(parent: View, child: View) {
                    if (child !== widgetView) return
                    inspectedBeforeConfiguration = true
                    verify(widgetDelegate).setOmnibarPosition(true)
                    verify(widgetDelegate, never()).configure(any(), any(), any(), any())
                }

                override fun onChildViewRemoved(parent: View, child: View) = Unit
            },
        )

        testee.showNativeInput(
            tabId = "tab",
            layoutInflater = inflater,
            lifecycleOwner = lifecycleOwner,
            tabs = mock<LiveData<List<TabEntity>>>(),
            currentTabUrl = emptyFlow(),
            callbacks = NativeInputCallbacks(
                onSearchTextChanged = {},
                onSearchSubmitted = {},
                onDuckAiChatSubmitted = { _, _, _, _, _, _, _, _ -> },
                onChatSuggestionSelected = {},
                onClearAutocomplete = {},
                onStopTapped = {},
            ),
        )

        assertTrue(inspectedBeforeConfiguration)
        verify(widgetDelegate).configure(tabId = "tab", isDuckAiMode = true, isBottom = true, launch = DuckChatLaunch.Open())
    }

    @Test
    fun whenExitIsCancelledThenNextDismissalCompletes() {
        val fade = givenDismissibleWidget()
        givenOmnibarCard()
        val onCancel = argumentCaptor<() -> Unit>()
        val onComplete = argumentCaptor<() -> Unit>()
        testee.hideNativeInput(isNavigation = true)
        verify(animator).animateExit(any(), any(), any(), any(), any(), onCancel.capture(), any())

        onCancel.firstValue.invoke()
        testee.hideNativeInput(isNavigation = true)

        verify(animator, times(2)).animateExit(any(), any(), any(), any(), any(), any(), onComplete.capture())
        onComplete.lastValue.invoke()
        val endAction = argumentCaptor<Runnable>()
        verify(fade).withEndAction(endAction.capture())
        endAction.firstValue.run()
        assertNull(rootView.findViewById<View?>(R.id.inputModeRoot))
        verify(omnibar, times(2)).show()
    }

    @Test
    fun whenCancelledExitBelongsToReplacedWidgetThenNewDismissalRemainsGuarded() {
        givenDismissibleWidget()
        givenOmnibarCard()
        val onCancel = argumentCaptor<() -> Unit>()
        testee.hideNativeInput(isNavigation = true)
        verify(animator).animateExit(any(), any(), any(), any(), any(), onCancel.capture(), any())
        testee.hideNativeInput(animate = false, isNavigation = true)
        givenDismissibleWidget()
        testee.hideNativeInput(isNavigation = true)
        clearInvocations(omnibar)

        onCancel.firstValue.invoke()
        testee.onKeyboardVisibilityChanged(true)

        verify(omnibar, never()).hide()
    }

    private fun givenOmnibarCard() {
        val omnibarView: OmnibarLayout = mock()
        val card: MaterialCardView = mock()
        whenever(card.width).thenReturn(100)
        whenever(omnibarView.context).thenReturn(context)
        whenever(omnibarView.findViewById<View?>(R.id.omniBarContainerShadow)).thenReturn(card)
        whenever(omnibar.omnibarView).thenReturn(omnibarView)
    }

    @Test
    fun whenKeyboardAppearsDuringDismissalFadeThenToolbarIsNotHidden() {
        givenDismissibleWidget()
        assertTrue(rootView.findViewById<View>(com.duckduckgo.duckchat.impl.R.id.inputModeWidget) is NativeInputWidget)
        testee.onKeyboardVisibilityChanged(true)
        verify(omnibar).hide()
        testee.hideNativeInput(isNavigation = true)
        clearInvocations(omnibar)

        testee.onKeyboardVisibilityChanged(true)

        verify(omnibar, never()).hide()
    }

    @Test
    fun whenDismissalFadeCompletesThenWidgetIsRemovedAndToolbarIsShown() {
        val fade = givenDismissibleWidget()
        testee.hideNativeInput(isNavigation = true)
        val endAction = argumentCaptor<Runnable>()
        verify(fade).withEndAction(endAction.capture())
        clearInvocations(omnibar)

        endAction.firstValue.run()

        assertNull(rootView.findViewById<View?>(R.id.inputModeRoot))
        verify(omnibar).show()
    }

    @Test
    fun whenOldDismissalCompletesAfterWidgetReplacementThenReplacementIsPreserved() {
        val fade = givenDismissibleWidget()
        testee.hideNativeInput(isNavigation = true)
        val endAction = argumentCaptor<Runnable>()
        verify(fade).withEndAction(endAction.capture())
        rootView.removeView(rootView.findViewById(R.id.inputModeRoot))
        val replacement = FrameLayout(context).apply { id = R.id.inputModeRoot }
        rootView.addView(replacement)
        clearInvocations(omnibar)

        endAction.firstValue.run()

        assertEquals(replacement, rootView.findViewById(R.id.inputModeRoot))
        verify(omnibar, never()).show()
    }

    private fun givenDismissibleWidget(): ViewPropertyAnimator {
        whenever(duckChat.observeNativeChatInputEnabled()).thenReturn(MutableStateFlow(false))
        whenever(omnibar.viewMode).thenReturn(Omnibar.ViewMode.NewTab)
        testee.init(omnibar, rootView, lifecycleOwner)
        val fade: ViewPropertyAnimator = mock(defaultAnswer = org.mockito.Answers.RETURNS_SELF)
        val card = object : FrameLayout(context) {
            override fun animate(): ViewPropertyAnimator = fade
        }.apply { id = R.id.inputModeWidgetCard }
        card.addView(TestNativeInputWidget(context).apply { id = com.duckduckgo.duckchat.impl.R.id.inputModeWidget })
        rootView.addView(
            FrameLayout(context).apply {
                id = R.id.inputModeRoot
                addView(card)
            },
        )
        return fade
    }

    @Test
    fun whenImmediateDismissalInterruptsFadeThenOldCallbackDoesNothing() {
        val fade = givenDismissibleWidget()
        testee.hideNativeInput(isNavigation = true)
        val endAction = argumentCaptor<Runnable>()
        verify(fade).withEndAction(endAction.capture())

        testee.hideNativeInput(animate = false, isNavigation = true)

        assertNull(rootView.findViewById<View?>(R.id.inputModeRoot))
        clearInvocations(omnibar)
        endAction.firstValue.run()
        verify(omnibar, never()).show()
    }

    @Test
    fun whenNewInputOpensAfterDismissalThenKeyboardCanHideToolbar() {
        val fade = givenDismissibleWidget()
        testee.hideNativeInput(isNavigation = true)
        val endAction = argumentCaptor<Runnable>()
        verify(fade).withEndAction(endAction.capture())
        endAction.firstValue.run()
        rootView.addView(
            FrameLayout(context).apply {
                id = R.id.inputModeRoot
                addView(TestNativeInputWidget(context).apply { id = com.duckduckgo.duckchat.impl.R.id.inputModeWidget })
            },
        )
        clearInvocations(omnibar)

        testee.onKeyboardVisibilityChanged(true)

        verify(omnibar).hide()
    }

    @Test
    fun whenDuckAiModeAndNativeChatInputDisabledThenShowNativeInputRemovesWidget() {
        whenever(duckChat.observeNativeChatInputEnabled()).thenReturn(MutableStateFlow(false))
        whenever(omnibar.viewMode).thenReturn(Omnibar.ViewMode.DuckAI)
        testee.init(omnibar, rootView, lifecycleOwner)
        rootView.addView(View(context).apply { id = R.id.inputModeRoot })

        showNativeInput()

        assertNull(rootView.findViewById<View?>(R.id.inputModeRoot))
    }

    @Test
    fun whenInputModeBecomesSearchOnlyWhileWidgetShownThenWidgetRemoved() {
        whenever(duckChat.observeNativeChatInputEnabled()).thenReturn(MutableStateFlow(false))
        testee.init(omnibar, rootView, lifecycleOwner)
        rootView.addView(View(context).apply { id = R.id.inputModeRoot })

        inputModeCapabilityFlow.value = NativeInputState.InputMode.SEARCH_ONLY

        assertNull(rootView.findViewById<View?>(R.id.inputModeRoot))
    }

    @Test
    fun whenNativeChatInputFlipsOffInDuckAiModeThenWidgetRemoved() {
        val nativeChatInputEnabled = MutableStateFlow(true)
        whenever(duckChat.observeNativeChatInputEnabled()).thenReturn(nativeChatInputEnabled)
        whenever(omnibar.viewMode).thenReturn(Omnibar.ViewMode.DuckAI)
        testee.init(omnibar, rootView, lifecycleOwner)
        rootView.addView(View(context).apply { id = R.id.inputModeRoot })

        nativeChatInputEnabled.value = false

        assertNull(rootView.findViewById<View?>(R.id.inputModeRoot))
    }

    @Test
    fun whenTabViewIsDetachedThenAutocompleteKeepsClearingWidget() {
        val tab = givenBottomWidgetOverAutocomplete(recalculateContentPaddingOnTabSwitch = true)

        tab.pager.removeView(tab.root)

        assertEquals(tab.paddingWhileShown, tab.autoCompleteList.paddingBottom)
    }

    @Test
    fun whenPaddingRecalculationDisabledAndTabViewIsDetachedThenAutocompleteReturnsToBasePadding() {
        val tab = givenBottomWidgetOverAutocomplete(recalculateContentPaddingOnTabSwitch = false)

        tab.pager.removeView(tab.root)

        assertEquals(0, tab.autoCompleteList.paddingBottom)
    }

    @Test
    fun whenWidgetIsRemovedThenAutocompleteReturnsToBasePadding() {
        val tab = givenBottomWidgetOverAutocomplete(recalculateContentPaddingOnTabSwitch = true)

        inputModeCapabilityFlow.value = NativeInputState.InputMode.SEARCH_ONLY

        assertNull(tab.root.findViewById<View?>(R.id.inputModeRoot))
        assertEquals(0, tab.autoCompleteList.paddingBottom)
    }

    private class TabWithAutocomplete(val pager: ViewGroup, val root: ViewGroup, val autoCompleteList: View) {
        val paddingWhileShown = autoCompleteList.paddingBottom.also { check(it > 0) }
    }

    private fun givenBottomWidgetOverAutocomplete(recalculateContentPaddingOnTabSwitch: Boolean): TabWithAutocomplete {
        nativeInputRecalculateContentPaddingOnTabSwitchFeature.self().setRawStoredState(State(enable = recalculateContentPaddingOnTabSwitch))
        whenever(duckChat.observeNativeChatInputEnabled()).thenReturn(MutableStateFlow(true))
        whenever(duckAiFeatureState.showVoiceSearchToggle).thenReturn(MutableStateFlow(false))
        whenever(duckAiFeatureState.showVoiceChatEntry).thenReturn(MutableStateFlow(false))
        whenever(omnibar.viewMode).thenReturn(Omnibar.ViewMode.NewTab)
        whenever(omnibar.omnibarType).thenReturn(OmnibarType.SINGLE_BOTTOM)
        whenever(omnibar.getText()).thenReturn("")
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val pager = FrameLayout(activity).also { activity.setContentView(it) }
        val autoCompleteList = RecyclerView(activity).apply { id = R.id.autoCompleteSuggestionsList }
        val root = CoordinatorLayout(activity).apply {
            addView(FrameLayout(activity).apply { id = R.id.includeNewBrowserTab })
            addView(autoCompleteList, CoordinatorLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        }
        pager.addView(root)
        testee.init(omnibar, root, lifecycleOwner)
        val widgetView = FrameLayout(activity).apply {
            id = R.id.inputModeRoot
            addView(TestNativeInputWidget(activity).apply { id = com.duckduckgo.duckchat.impl.R.id.inputModeWidget })
        }
        val inflater: LayoutInflater = mock()
        whenever(inflater.inflate(any<Int>(), any<ViewGroup>(), any<Boolean>())).thenReturn(widgetView)
        testee.showNativeInput(
            tabId = "tab",
            layoutInflater = inflater,
            lifecycleOwner = lifecycleOwner,
            tabs = mock<LiveData<List<TabEntity>>>(),
            currentTabUrl = emptyFlow(),
            callbacks = NativeInputCallbacks(
                onSearchTextChanged = {},
                onSearchSubmitted = {},
                onDuckAiChatSubmitted = { _, _, _, _, _, _, _, _ -> },
                onChatSuggestionSelected = {},
                onClearAutocomplete = {},
                onStopTapped = {},
            ),
        )
        shadowOf(Looper.getMainLooper()).idle()
        return TabWithAutocomplete(pager, root, autoCompleteList)
    }

    @Test
    fun whenContextualSheetWidgetIsAttachedThenInputFocusIsReadFromOmnibarWidget() {
        whenever(duckChat.observeNativeChatInputEnabled()).thenReturn(MutableStateFlow(false))
        whenever(omnibar.viewMode).thenReturn(Omnibar.ViewMode.NewTab)
        testee.init(omnibar, rootView, lifecycleOwner)
        val sheetWidget: NativeInputWidget = mock()
        whenever(sheetWidget.hasInputFocus()).thenReturn(true)
        rootView.addView(TestNativeInputWidget(context, sheetWidget).apply { id = com.duckduckgo.duckchat.impl.R.id.inputModeWidget })
        rootView.addView(
            FrameLayout(context).apply {
                id = R.id.inputModeRoot
                addView(TestNativeInputWidget(context).apply { id = com.duckduckgo.duckchat.impl.R.id.inputModeWidget })
            },
        )

        assertFalse(testee.hasInputFocus())
    }

    @Test
    fun whenWidgetRemovedThenNavBarAlsoRemoved() {
        whenever(duckChat.observeNativeChatInputEnabled()).thenReturn(MutableStateFlow(false))
        whenever(omnibar.viewMode).thenReturn(Omnibar.ViewMode.DuckAI)
        testee.init(omnibar, rootView, lifecycleOwner)
        rootView.addView(View(context).apply { id = R.id.inputModeRoot })
        rootView.addView(View(context).apply { id = R.id.inputModeWidgetNavLayout })

        showNativeInput()

        assertNull(rootView.findViewById<View?>(R.id.inputModeWidgetNavLayout))
    }

    @Test
    fun whenChatSelectedWithUrlThenInputCleared() {
        val input = givenUrlCachingBound(text = URL)
        input.switchToDuckAi()
        assertEquals("", input.text)
    }

    @Test
    fun whenSearchSelectedThenCachedUrlRestored() {
        val input = givenUrlCachingBound(text = URL)
        input.switchToDuckAi()
        input.switchToSearch()

        assertEquals(URL, input.text)
        assertEquals(1, input.selectAllTextCalls)
    }

    @Test
    fun whenInputContainsSearchQueryThenSwitchingModesDoesNotClearInput() {
        val input = givenUrlCachingBound(text = QUERY)
        input.switchToDuckAi()
        input.switchToSearch()

        assertEquals(QUERY, input.text)
        assertEquals(0, input.selectAllTextCalls)
    }

    @Test
    fun whenPromptTypedInDuckAiThenCachedUrlNotRestored() {
        val input = givenUrlCachingBound(text = URL)
        input.switchToDuckAi()
        input.text = QUERY
        input.switchToSearch()

        assertEquals(QUERY, input.text)
    }

    @Test
    fun whenUrlRestoredAndClearedThenCachedUrlCleared() {
        val input = givenUrlCachingBound(text = URL)
        input.switchToDuckAi()
        input.switchToSearch()
        input.text = ""
        input.switchToDuckAi()
        input.switchToSearch()

        assertEquals("", input.text)
    }

    @Test
    fun whenSwitchingModesThenExistingListenersStillFire() {
        var duckAiListenerFired = false
        var searchListenerFired = false
        val input = givenUrlCachingBound(text = URL) {
            onChatSelected = { duckAiListenerFired = true }
            onSearchSelected = { searchListenerFired = true }
        }
        input.switchToDuckAi()
        input.switchToSearch()

        assertTrue(duckAiListenerFired)
        assertTrue(searchListenerFired)
    }

    @Test
    fun whenSwitchingToDuckAiThenListenerTextCleared() {
        var listenerText: String? = null
        val input = givenUrlCachingBound(text = URL) {
            onChatSelected = { listenerText = text }
        }
        input.switchToDuckAi()

        assertEquals("", listenerText)
    }

    @Test
    fun whenUserTypedUrlIntoEmptyInputThenSwitchingToDuckAiDoesNotClearIt() {
        val input = givenUrlCachingBound(text = "")
        input.text = URL
        input.switchToDuckAi()

        assertEquals(URL, input.text)
    }

    @Test
    fun whenUserEditedPrefilledUrlThenSwitchingToDuckAiDoesNotClearIt() {
        val input = givenUrlCachingBound(text = URL)
        input.text = OTHER_URL
        input.switchToDuckAi()

        assertEquals(OTHER_URL, input.text)
    }

    @Test
    fun whenRestoredUrlIsUnchangedThenSwitchingToDuckAiClearsIt() {
        val input = givenUrlCachingBound(text = URL)
        input.switchToDuckAi()
        input.switchToSearch()
        input.switchToDuckAi()

        assertEquals("", input.text)
    }

    @Test
    fun whenInDuckAiModeThenInputNotCleared() {
        val input = givenUrlCachingBound(text = URL, duckAiMode = true)
        input.switchToDuckAi()

        assertEquals(URL, input.text)
    }

    private fun givenUrlCachingBound(
        text: String,
        duckAiMode: Boolean = false,
        existingListeners: FakeInput.() -> Unit = {},
    ): FakeInput {
        whenever(duckChat.observeNativeChatInputEnabled()).thenReturn(MutableStateFlow(true))
        whenever(omnibar.viewMode).thenReturn(if (duckAiMode) Omnibar.ViewMode.DuckAI else Omnibar.ViewMode.Browser(null))
        whenever(queryUrlPredictor.isUrl(URL)).thenReturn(true)
        whenever(queryUrlPredictor.isUrl(OTHER_URL)).thenReturn(true)
        whenever(queryUrlPredictor.isUrl(QUERY)).thenReturn(false)
        testee.init(omnibar, rootView, lifecycleOwner)

        val input = FakeInput(context).apply {
            id = com.duckduckgo.duckchat.impl.R.id.inputModeWidget
            this.text = text
            existingListeners()
        }
        testee.bindUrlCaching(FrameLayout(context).apply { addView(input) })
        return input
    }

    private class FakeInput(
        context: Context,
        delegate: NativeInputWidget = mock(),
    ) : FrameLayout(context), NativeInputWidget by delegate {
        override var text: String = ""
        override var onSearchSelected: ((animate: Boolean) -> Unit)? = null
        override var onChatSelected: ((animate: Boolean) -> Unit)? = null
        var selectAllTextCalls = 0
        var chatTabSelected = false

        override fun isChatTabSelected(): Boolean = chatTabSelected

        fun switchToDuckAi() {
            onChatSelected?.invoke(true)
        }

        fun switchToSearch() {
            onSearchSelected?.invoke(true)
        }

        override fun selectAllText() {
            selectAllTextCalls++
        }

        var focusInputCalled = false

        override fun focusInput(activity: Activity?) {
            focusInputCalled = true
        }
    }

    @Test
    fun whenBlankDuckAiVoiceResultFollowedByTypedSubmissionThenTypedSubmissionUsesAddressBarPromptEntryPoint() {
        val entryPoints = mutableListOf<DuckChatEntryPoint>()
        val widget = showVoiceTestWidget { _, entryPoint -> entryPoints += entryPoint }

        testee.handleDuckAiVoiceResult("")
        widget.submitMessage("typed query")

        assertEquals(listOf(DuckChatEntryPoint.ADDRESS_BAR_PROMPT), entryPoints)
    }

    @Test
    fun whenWhitespaceDuckAiVoiceResultFollowedByTypedSubmissionThenTypedSubmissionUsesAddressBarPromptEntryPoint() {
        val entryPoints = mutableListOf<DuckChatEntryPoint>()
        val widget = showVoiceTestWidget { _, entryPoint -> entryPoints += entryPoint }

        testee.handleDuckAiVoiceResult("   ")
        widget.submitMessage("typed query")

        assertEquals(listOf(DuckChatEntryPoint.ADDRESS_BAR_PROMPT), entryPoints)
    }

    @Test
    fun whenVoiceChatButtonClickedThenUsesAddressBarPromptEntryPoint() {
        val widget = showVoiceTestWidget { _, _ -> }

        widget.onVoiceChatClick!!.invoke()

        verify(duckChat).openVoiceDuckChat(DuckChatEntryPoint.ADDRESS_BAR_PROMPT)
    }

    @Test
    fun whenVoiceChatButtonClickedThenUsesTheResolvedEntryPoint() {
        val widget = showVoiceTestWidget { _, _ -> }
        widget.nextDuckAiEntryPoint = DuckChatEntryPoint.ONBOARDING_COMPLETION_PROMO

        widget.onVoiceChatClick!!.invoke()

        verify(duckChat).openVoiceDuckChat(DuckChatEntryPoint.ONBOARDING_COMPLETION_PROMO)
        assertEquals(DuckChatEntryPoint.ADDRESS_BAR_PROMPT, widget.nextDuckAiEntryPoint)
    }

    @Test
    fun whenDictatedPromptArrivesWithoutWidgetThenUsesAddressBarPromptEntryPoint() {
        whenever(duckChat.observeNativeChatInputEnabled()).thenReturn(MutableStateFlow(true))
        testee.init(omnibar, rootView, lifecycleOwner)

        testee.handleDuckAiVoiceResult("dictated prompt")

        verify(duckChat).openDuckChatWithAutoPrompt("dictated prompt", DuckChatEntryPoint.ADDRESS_BAR_PROMPT, voice = true)
    }

    @Test
    fun whenDictationIsFollowedByTypingThenVoiceFlagDoesNotLeak() {
        val flags = mutableListOf<Boolean>()
        showVoiceTestWidget(onVoiceFlag = { flags += it }) { _, _ -> }
        testee.handleDuckAiVoiceResult("dictated prompt")

        val widget = showVoiceTestWidget(onVoiceFlag = { flags += it }) { _, _ -> }
        widget.selectChatTab()
        widget.submitMessage("typed prompt")

        assertEquals(listOf(true, false), flags)
    }

    @Test
    fun whenBlankDictationThenNextTypedPromptIsNotVoice() {
        val flags = mutableListOf<Boolean>()
        val widget = showVoiceTestWidget(onVoiceFlag = { flags += it }) { _, _ -> }
        testee.handleDuckAiVoiceResult("")
        testee.handleDuckAiVoiceResult("   ")
        widget.selectChatTab()
        widget.submitMessage("typed prompt")

        assertEquals(listOf(false), flags)
    }

    @Test
    fun whenNonBlankDuckAiVoiceResultThenSubmissionUsesAddressBarPromptEntryPoint() {
        val entryPoints = mutableListOf<DuckChatEntryPoint>()
        showVoiceTestWidget { _, entryPoint -> entryPoints += entryPoint }

        testee.handleDuckAiVoiceResult("voice query")

        assertEquals(listOf(DuckChatEntryPoint.ADDRESS_BAR_PROMPT), entryPoints)
    }

    @Test
    fun whenTypedSubmissionFollowsSuccessfulDuckAiVoiceSubmissionThenTypedSubmissionUsesAddressBarPromptEntryPoint() {
        val entryPoints = mutableListOf<DuckChatEntryPoint>()
        val onSubmitted = { _: String, entryPoint: DuckChatEntryPoint -> entryPoints += entryPoint }
        showVoiceTestWidget(onDuckAiQuerySubmitted = onSubmitted)
        testee.handleDuckAiVoiceResult("voice query")

        val widget = showVoiceTestWidget(onDuckAiQuerySubmitted = onSubmitted)
        widget.selectChatTab()
        widget.submitMessage("typed query")

        assertEquals(
            listOf(DuckChatEntryPoint.ADDRESS_BAR_PROMPT, DuckChatEntryPoint.ADDRESS_BAR_PROMPT),
            entryPoints,
        )
    }

    @Test
    fun whenUrlChatIdIsVoiceOnlyOrUnstoredThenPublishedChatIdIsNull() = runTest {
        whenever(duckChat.isDuckChatUrl(any())).thenReturn(true)
        val voice = DuckAiChat(chatId = "voice", title = "t", model = "voice-mode", lastEdit = "now", pinned = false, isVoice = true)
        val text = DuckAiChat(chatId = "text", title = "t", model = "m", lastEdit = "now", pinned = false)
        whenever(duckAiChatStore.hasMigrated()).thenReturn(true)
        whenever(duckAiChatStore.getChatFlow(any())).thenAnswer { invocation ->
            flowOf(listOf(voice, text).firstOrNull { it.chatId == invocation.getArgument<String>(0) })
        }
        val widget = showVoiceTestWidget(
            currentTabUrl = flowOf(
                "https://duck.ai/?chatID=voice",
                "https://duck.ai/?chatID=text",
                "https://duck.ai/?chatID=unstored",
                "https://duck.ai/",
            ),
        ) { _, _ -> }

        widget.chatIdSource!!.test {
            assertNull(awaitItem())
            assertEquals("text", awaitItem())
            assertNull(awaitItem())
            awaitComplete()
        }
    }

    @Test
    fun whenWidgetIsRemovedThenItStopsObservingTheStoredChat() = runTest {
        whenever(duckChat.isDuckChatUrl(any())).thenReturn(true)
        whenever(duckAiChatStore.hasMigrated()).thenReturn(true)
        val storedChat = MutableStateFlow<DuckAiChat?>(
            DuckAiChat(chatId = "text", title = "t", model = "m", lastEdit = "now", pinned = false),
        )
        whenever(duckAiChatStore.getChatFlow("text")).thenReturn(storedChat)
        showVoiceTestWidget(currentTabUrl = flowOf("https://duck.ai/?chatID=text")) { _, _ -> }
        assertEquals(1, storedChat.subscriptionCount.value)

        testee.hideNativeInput(animate = false, isNavigation = true)

        assertEquals(0, storedChat.subscriptionCount.value)
    }

    @Test
    fun whenStoreNotMigratedThenPublishedChatIdComesFromUrl() = runTest {
        whenever(duckChat.isDuckChatUrl(any())).thenReturn(true)
        whenever(duckAiChatStore.hasMigrated()).thenReturn(false)
        val widget = showVoiceTestWidget(currentTabUrl = flowOf("https://duck.ai/?chatID=unstored", "https://duck.ai/")) { _, _ -> }

        widget.chatIdSource!!.test {
            assertEquals("unstored", awaitItem())
            assertNull(awaitItem())
            awaitComplete()
        }
    }

    private fun showVoiceTestWidget(
        currentTabUrl: Flow<String?> = emptyFlow(),
        onVoiceFlag: (Boolean) -> Unit = {},
        onDuckAiQuerySubmitted: (String, DuckChatEntryPoint) -> Unit,
    ): TestNativeInputWidget {
        whenever(duckChat.observeNativeChatInputEnabled()).thenReturn(MutableStateFlow(true))
        whenever(duckAiFeatureState.showVoiceSearchToggle).thenReturn(MutableStateFlow(false))
        whenever(duckAiFeatureState.showVoiceChatEntry).thenReturn(MutableStateFlow(false))
        whenever(omnibar.viewMode).thenReturn(Omnibar.ViewMode.NewTab)
        whenever(omnibar.getText()).thenReturn("")
        testee.init(omnibar, rootView, lifecycleOwner)
        if (rootView.findViewById<View?>(R.id.includeNewBrowserTab) == null) {
            rootView.addView(FrameLayout(context).apply { id = R.id.includeNewBrowserTab })
        }

        val widget = TestNativeInputWidget(context).apply { id = com.duckduckgo.duckchat.impl.R.id.inputModeWidget }
        val widgetView = FrameLayout(context).apply {
            id = R.id.inputModeRoot
            addView(widget)
        }
        val layoutInflater: LayoutInflater = mock()
        whenever(layoutInflater.inflate(any<Int>(), any<ViewGroup>(), any<Boolean>())).thenReturn(widgetView)
        testee.showNativeInput(
            tabId = "tab",
            layoutInflater = layoutInflater,
            lifecycleOwner = lifecycleOwner,
            tabs = mock<LiveData<List<TabEntity>>>(),
            currentTabUrl = currentTabUrl,
            callbacks = NativeInputCallbacks(
                onSearchTextChanged = {},
                onSearchSubmitted = {},
                onDuckAiChatSubmitted = { _, _, _, _, _, _, _, _ -> },
                onChatSuggestionSelected = {},
                onDuckAiQuerySubmitted = { query, entryPoint, voice ->
                    onVoiceFlag(voice)
                    onDuckAiQuerySubmitted(query, entryPoint)
                },
                onClearAutocomplete = {},
                onStopTapped = {},
            ),
        )
        return widget
    }

    @Test
    fun whenToggleQueryReopenedInSameVisitThenCursorStaysAtEnd() {
        givenBrowserInputReady()
        val first = showPrefilledWidget(QUERY, onSearchResultsPage = true)
        val second = showPrefilledWidget(QUERY, onSearchResultsPage = true)

        assertEquals(1, first.selectAllTextCalls)
        assertEquals(QUERY, second.text)
        assertEquals(0, second.selectAllTextCalls)
    }

    @Test
    fun whenToggleQuerySearchedFromEmptyInputThenCursorStaysAtEnd() {
        givenBrowserInputReady()
        showPrefilledWidget("", onSearchResultsPage = false)

        val reopened = showPrefilledWidget(QUERY, onSearchResultsPage = true)

        assertEquals(QUERY, reopened.text)
        assertEquals(0, reopened.selectAllTextCalls)
    }

    @Test
    fun whenToggleQueryReopenedInNewVisitThenQuerySelected() {
        givenBrowserInputReady()
        showPrefilledWidget(QUERY, onSearchResultsPage = true)
        testee.hideNativeInput(animate = false)
        appForegroundVisits.current.value++
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(1, showPrefilledWidget(QUERY, onSearchResultsPage = true).selectAllTextCalls)
    }

    @Test
    fun whenToggleUrlReopenedInSameVisitThenUrlSelected() {
        givenBrowserInputReady()
        showPrefilledWidget(URL, onSearchResultsPage = false)

        assertEquals(1, showPrefilledWidget(URL, onSearchResultsPage = false).selectAllTextCalls)
    }

    @Test
    fun whenToggleNonWebAddressReopenedInSameVisitThenAddressSelected() {
        givenBrowserInputReady()
        showPrefilledWidget(DUCK_PLAYER_ADDRESS, onSearchResultsPage = false)

        assertEquals(1, showPrefilledWidget(DUCK_PLAYER_ADDRESS, onSearchResultsPage = false).selectAllTextCalls)
    }

    @Test
    fun whenSearchOnlyQueryReopenedInSameVisitThenCursorStaysAtEnd() {
        inputModeCapabilityFlow.value = NativeInputState.InputMode.SEARCH_ONLY
        givenBrowserInputReady()
        showPrefilledWidget(QUERY, onSearchResultsPage = true)

        assertEquals(0, showPrefilledWidget(QUERY, onSearchResultsPage = true).selectAllTextCalls)
    }

    @Test
    fun whenToggleInputOpenWhileAppReturnsThenTextSelected() {
        givenBrowserInputReady()
        showPrefilledWidget(QUERY, onSearchResultsPage = true)
        val open = showPrefilledWidget(QUERY, onSearchResultsPage = true)

        appForegroundVisits.current.value++
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(1, open.selectAllTextCalls)
    }

    @Test
    fun whenHiddenTabInputOpenWhileAppReturnsThenTextUntouched() {
        givenBrowserInputReady()
        showPrefilledWidget(QUERY, onSearchResultsPage = true)
        val open = showPrefilledWidget(QUERY, onSearchResultsPage = true)
        testee.onTabVisibilityChanged(false)

        appForegroundVisits.current.value++
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(0, open.selectAllTextCalls)
    }

    @Test
    fun whenTextSelectedOnReturnThenNextOpenKeepsCursorAtEnd() {
        givenBrowserInputReady()
        showPrefilledWidget(QUERY, onSearchResultsPage = true)
        appForegroundVisits.current.value++
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(0, showPrefilledWidget(QUERY, onSearchResultsPage = true).selectAllTextCalls)
    }

    @Test
    fun whenSearchOnlyInputOpenWhileAppReturnsThenTextSelected() {
        inputModeCapabilityFlow.value = NativeInputState.InputMode.SEARCH_ONLY
        givenBrowserInputReady()
        showPrefilledWidget(QUERY, onSearchResultsPage = true)
        val open = showPrefilledWidget(QUERY, onSearchResultsPage = true)

        appForegroundVisits.current.value++
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(1, open.selectAllTextCalls)
    }

    @Test
    fun whenWebsiteAddressOpenWhileAppReturnsThenAddressSelected() {
        givenBrowserInputReady()
        val open = showPrefilledWidget(URL, onSearchResultsPage = false)

        appForegroundVisits.current.value++
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(2, open.selectAllTextCalls)
        assertTrue(open.focusInputCalled)
    }

    @Test
    fun whenEditedWebsiteAddressOpenWhileAppReturnsThenEditUntouched() {
        givenBrowserInputReady()
        val open = showPrefilledWidget(URL, onSearchResultsPage = false)
        open.text = "draft"

        appForegroundVisits.current.value++
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(1, open.selectAllTextCalls)
        assertFalse(open.focusInputCalled)
    }

    @Test
    fun whenEditedQueryOpenWhileAppReturnsThenQuerySelected() {
        givenBrowserInputReady()
        showPrefilledWidget(QUERY, onSearchResultsPage = true)
        val open = showPrefilledWidget(QUERY, onSearchResultsPage = true)
        open.text = "query more"

        appForegroundVisits.current.value++
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(1, open.selectAllTextCalls)
    }

    @Test
    fun whenEmptyInputOpenWhileAppReturnsThenQuerySearchedFromItKeepsCursorAtEnd() {
        givenBrowserInputReady()
        showPrefilledWidget("", onSearchResultsPage = false)
        appForegroundVisits.current.value++
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(0, showPrefilledWidget(QUERY, onSearchResultsPage = true).selectAllTextCalls)
    }

    @Test
    fun whenEditedWebsiteAddressOpenWhileAppReturnsThenQuerySearchedFromItKeepsCursorAtEnd() {
        givenBrowserInputReady()
        showPrefilledWidget(URL, onSearchResultsPage = false).text = "draft"
        appForegroundVisits.current.value++
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(0, showPrefilledWidget(QUERY, onSearchResultsPage = true).selectAllTextCalls)
    }

    @Test
    fun whenDuckAiTabSelectedWhileAppReturnsThenQuerySearchedFromItKeepsCursorAtEnd() {
        givenBrowserInputReady()
        showPrefilledWidget(QUERY, onSearchResultsPage = true)
        showPrefilledWidget(QUERY, onSearchResultsPage = true).chatTabSelected = true
        appForegroundVisits.current.value++
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(0, showPrefilledWidget(QUERY, onSearchResultsPage = true).selectAllTextCalls)
    }

    @Test
    fun whenAppReturnsBeforeWindowHasFocusThenTextSelectedOnceItDoes() {
        val window = attachRoot()
        givenBrowserInputReady()
        showPrefilledWidget(QUERY, onSearchResultsPage = true)
        val open = showPrefilledWidget(QUERY, onSearchResultsPage = true)
        rootHasWindowFocus = false
        val before = window.focusListenerCount()

        appForegroundVisits.current.value++
        idle()
        assertEquals(0, open.selectAllTextCalls)

        giveRootWindowFocus()

        assertEquals(1, open.selectAllTextCalls)
        assertEquals(before, window.focusListenerCount())
    }

    @Test
    fun whenTabDestroyedBeforeWindowHasFocusThenFocusListenerRemoved() {
        val window = attachRoot()
        givenBrowserInputReady()
        showPrefilledWidget(QUERY, onSearchResultsPage = true)
        showPrefilledWidget(QUERY, onSearchResultsPage = true)
        rootHasWindowFocus = false
        val before = window.focusListenerCount()
        appForegroundVisits.current.value++
        idle()
        assertEquals(before + 1, window.focusListenerCount())

        lifecycleOwner.destroy()

        assertEquals(before, window.focusListenerCount())
    }

    @Test
    fun whenAppReturnsWhileDetachedThenFocusListenerLeavesWindowOnDetach() {
        givenBrowserInputReady()
        showPrefilledWidget(QUERY, onSearchResultsPage = true)
        val open = showPrefilledWidget(QUERY, onSearchResultsPage = true)
        rootHasWindowFocus = false
        appForegroundVisits.current.value++
        idle()

        val window = attachRoot()
        val attached = window.focusListenerCount()
        detachRoot()

        assertEquals(attached - 1, window.focusListenerCount())
        lifecycleOwner.destroy()
        assertEquals(attached - 1, window.focusListenerCount())
        assertEquals(0, open.selectAllTextCalls)
    }

    @Test
    fun whenAppReturnsWhileDetachedThenTextSelectedOnAttachToFocusedWindow() {
        givenBrowserInputReady()
        showPrefilledWidget(QUERY, onSearchResultsPage = true)
        val open = showPrefilledWidget(QUERY, onSearchResultsPage = true)
        rootHasWindowFocus = false
        appForegroundVisits.current.value++
        idle()

        rootHasWindowFocus = true
        attachRoot()

        assertEquals(1, open.selectAllTextCalls)
    }

    @Test
    fun whenAppReturnsTwiceBeforeWindowHasFocusThenOneFocusListenerPending() {
        val window = attachRoot()
        givenBrowserInputReady()
        showPrefilledWidget(QUERY, onSearchResultsPage = true)
        val open = showPrefilledWidget(QUERY, onSearchResultsPage = true)
        rootHasWindowFocus = false
        val before = window.focusListenerCount()

        appForegroundVisits.current.value++
        idle()
        appForegroundVisits.current.value++
        idle()
        assertEquals(before + 1, window.focusListenerCount())

        giveRootWindowFocus()

        assertEquals(1, open.selectAllTextCalls)
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun attachRoot(): ViewTreeObserver {
        Robolectric.buildActivity(Activity::class.java).setup().get().setContentView(rootView)
        idle()
        return rootView.viewTreeObserver
    }

    private fun detachRoot() {
        (rootView.parent as ViewGroup).removeView(rootView)
        idle()
    }

    private fun giveRootWindowFocus() {
        rootHasWindowFocus = true
        ViewTreeObserver::class.java.getDeclaredMethod("dispatchOnWindowFocusChange", Boolean::class.javaPrimitiveType)
            .apply { isAccessible = true }
            .invoke(rootView.viewTreeObserver, true)
        idle()
    }

    private fun ViewTreeObserver.focusListenerCount(): Int =
        (
            ViewTreeObserver::class.java.getDeclaredField("mOnWindowFocusListeners")
                .apply { isAccessible = true }
                .get(this) as Collection<*>?
            )?.size ?: 0

    private fun givenBrowserInputReady() {
        whenever(duckChat.observeNativeChatInputEnabled()).thenReturn(MutableStateFlow(true))
        whenever(duckAiFeatureState.showVoiceSearchToggle).thenReturn(MutableStateFlow(false))
        whenever(duckAiFeatureState.showVoiceChatEntry).thenReturn(MutableStateFlow(false))
        whenever(omnibar.viewMode).thenReturn(Omnibar.ViewMode.Browser(null))
        whenever(omnibar.getText()).thenReturn("")
        testee.init(omnibar, rootView, lifecycleOwner)
        testee.onTabVisibilityChanged(true)
    }

    private fun showPrefilledWidget(prefill: String, onSearchResultsPage: Boolean): FakeInput {
        val input = FakeInput(context).apply { id = com.duckduckgo.duckchat.impl.R.id.inputModeWidget }
        val widgetView = FrameLayout(context).apply {
            id = R.id.inputModeRoot
            addView(input)
        }
        val layoutInflater: LayoutInflater = mock()
        whenever(layoutInflater.inflate(any<Int>(), any<ViewGroup>(), any<Boolean>())).thenReturn(widgetView)
        testee.showNativeInput(
            tabId = "tab",
            layoutInflater = layoutInflater,
            lifecycleOwner = lifecycleOwner,
            tabs = mock<LiveData<List<TabEntity>>>(),
            currentTabUrl = emptyFlow(),
            query = prefill,
            onSearchResultsPage = onSearchResultsPage,
            callbacks = NativeInputCallbacks(
                onSearchTextChanged = {},
                onSearchSubmitted = {},
                onDuckAiChatSubmitted = { _, _, _, _, _, _, _, _ -> },
                onChatSuggestionSelected = {},
                onClearAutocomplete = {},
                onStopTapped = {},
            ),
        )
        return input
    }

    private fun showNativeInput() {
        testee.showNativeInput(
            tabId = "tab",
            layoutInflater = LayoutInflater.from(context),
            lifecycleOwner = lifecycleOwner,
            tabs = mock<LiveData<List<TabEntity>>>(),
            currentTabUrl = emptyFlow(),
            query = "",
            callbacks = mock<NativeInputCallbacks>(),
        )
    }

    private companion object {
        private const val URL = "https://example.com"
        private const val OTHER_URL = "https://foo.com"
        private const val QUERY = "query"
        private const val DUCK_PLAYER_ADDRESS = "duck://player/abc123"
    }

    private class FakeLifecycleOwner : LifecycleOwner {
        private val registry = LifecycleRegistry(this).apply { currentState = Lifecycle.State.RESUMED }
        override val lifecycle: Lifecycle get() = registry

        fun destroy() {
            registry.currentState = Lifecycle.State.DESTROYED
        }
    }

    private class TestNativeInputWidget(
        context: Context,
        delegate: NativeInputWidget = mock(),
    ) : View(context), NativeInputWidget by delegate {
        override var onVoiceChatClick: (() -> Unit)? = null
        private var chatTabSelected = false
        private var onChatSubmitted: ((String) -> Unit)? = null
        var chatIdSource: Flow<String?>? = null

        override fun bindChatIdSource(source: Flow<String?>) {
            chatIdSource = source
        }

        override var text: String = ""
        override var nextDuckAiEntryPoint: DuckChatEntryPoint = DuckChatEntryPoint.ADDRESS_BAR_PROMPT

        override fun bindInputEvents(
            onSearchTextChanged: (String) -> Unit,
            onSearchSubmitted: (String) -> Unit,
            onChatSubmitted: (String) -> Unit,
            onInputTextEmptyChanged: (isEmpty: Boolean) -> Unit,
        ) {
            this.onChatSubmitted = onChatSubmitted
        }

        override fun selectChatTab() {
            chatTabSelected = true
        }

        override fun isChatTabSelected(): Boolean = chatTabSelected

        override fun submitMessage(message: String?) {
            message?.trim()?.takeIf { it.isNotEmpty() }?.let { onChatSubmitted?.invoke(it) }
        }

        override fun asView(): View = this
    }

    @Test
    fun whenChatHeaderUpgradeTappedByFreeUserThenPixelFiredWithFreeTierAndOrigin() {
        testee.fireChatHeaderUpgradeTapped(DuckAiTier.Free)

        verify(pixel).fire(
            AppPixelName.AI_CHAT_UNIFIED_INPUT_CHAT_HEADER_UPGRADE_TAPPED,
            mapOf("user_tier" to "free", "origin" to "funnel_duckai_android__freelabel"),
        )
    }

    @Test
    fun whenChatHeaderUpgradeTappedByPaidUserThenPixelFiredWithPlusTierAndOrigin() {
        testee.fireChatHeaderUpgradeTapped(DuckAiTier.Paid)

        verify(pixel).fire(
            AppPixelName.AI_CHAT_UNIFIED_INPUT_CHAT_HEADER_UPGRADE_TAPPED,
            mapOf("user_tier" to "plus", "origin" to "funnel_duckai_android__freelabel"),
        )
    }

    @Test
    fun whenUrlIsNullThenIsExistingDuckAiChatFalse() {
        assertFalse(testee.isExistingDuckAiChat(null))
    }

    @Test
    fun whenUrlIsBlankThenIsExistingDuckAiChatFalse() {
        assertFalse(testee.isExistingDuckAiChat(""))
        assertFalse(testee.isExistingDuckAiChat("   "))
    }

    @Test
    fun whenUrlIsNotDuckAiThenIsExistingDuckAiChatFalse() {
        whenever(duckChat.isDuckChatUrl(any())).thenReturn(false)

        assertFalse(testee.isExistingDuckAiChat("https://example.com/?chatID=abcd"))
    }

    @Test
    fun whenDuckAiUrlWithoutChatIdThenIsExistingDuckAiChatFalse() {
        whenever(duckChat.isDuckChatUrl(any())).thenReturn(true)

        assertFalse(testee.isExistingDuckAiChat("https://duck.ai/"))
    }

    @Test
    fun whenDuckAiUrlWithBlankChatIdThenIsExistingDuckAiChatFalse() {
        whenever(duckChat.isDuckChatUrl(any())).thenReturn(true)

        assertFalse(testee.isExistingDuckAiChat("https://duck.ai/?chatID="))
    }

    @Test
    fun whenDuckAiUrlWithChatIdThenIsExistingDuckAiChatTrue() {
        whenever(duckChat.isDuckChatUrl(any())).thenReturn(true)

        assertTrue(testee.isExistingDuckAiChat("https://duck.ai/?chatID=abc-123"))
    }

    @Test
    fun whenIsDuckChatUrlChecksParsedUriThenCheckedWithSameUri() {
        whenever(duckChat.isDuckChatUrl(any())).thenReturn(true)
        val raw = "https://duck.ai/chat?chatID=xyz"

        testee.isExistingDuckAiChat(raw)

        verify(duckChat).isDuckChatUrl(Uri.parse(raw))
    }

    @Test
    fun whenUrlIsNullThenExtractDuckAiChatIdNull() {
        assertNull(testee.extractDuckAiChatId(null))
    }

    @Test
    fun whenUrlIsBlankThenExtractDuckAiChatIdNull() {
        assertNull(testee.extractDuckAiChatId(""))
        assertNull(testee.extractDuckAiChatId("   "))
    }

    @Test
    fun whenUrlIsNotDuckAiThenExtractDuckAiChatIdNull() {
        whenever(duckChat.isDuckChatUrl(any())).thenReturn(false)
        assertNull(testee.extractDuckAiChatId("https://example.com/?chatID=abcd"))
    }

    @Test
    fun whenDuckAiUrlWithoutChatIdThenExtractDuckAiChatIdNull() {
        whenever(duckChat.isDuckChatUrl(any())).thenReturn(true)
        assertNull(testee.extractDuckAiChatId("https://duck.ai/"))
    }

    @Test
    fun whenDuckAiUrlWithBlankChatIdThenExtractDuckAiChatIdNull() {
        whenever(duckChat.isDuckChatUrl(any())).thenReturn(true)
        assertNull(testee.extractDuckAiChatId("https://duck.ai/?chatID="))
    }

    @Test
    fun whenDuckAiUrlWithChatIdThenExtractDuckAiChatIdReturnsValue() {
        whenever(duckChat.isDuckChatUrl(any())).thenReturn(true)
        assertEquals("abc-123", testee.extractDuckAiChatId("https://duck.ai/?chatID=abc-123"))
    }
}
