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

@file:SuppressLint("NoImplImportsInAppModule")

package com.duckduckgo.app.browser.nativeinput

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Resources
import android.os.Looper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.view.isVisible
import androidx.core.widget.NestedScrollView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.LiveData
import androidx.recyclerview.widget.RecyclerView
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.app.browser.R
import com.duckduckgo.app.browser.newtab.BottomUpLinearLayout
import com.duckduckgo.app.browser.newtab.ViewFade
import com.duckduckgo.app.browser.omnibar.Omnibar
import com.duckduckgo.app.browser.omnibar.OmnibarLayout
import com.duckduckgo.app.browser.omnibar.OmnibarType
import com.duckduckgo.app.browser.omnibar.QueryUrlPredictor
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteSuggestion
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.utils.edgetoedge.EdgeToEdgeHandler
import com.duckduckgo.duckchat.api.DuckAiFeatureState
import com.duckduckgo.duckchat.api.DuckChat
import com.duckduckgo.duckchat.api.DuckChatEntryPoint
import com.duckduckgo.duckchat.api.DuckChatInputModeState
import com.duckduckgo.duckchat.api.InputMode
import com.duckduckgo.duckchat.api.NativeInputEventListener
import com.duckduckgo.duckchat.api.nativeinput.NativeInputState
import com.duckduckgo.duckchat.api.nativeinput.NewChatHintsRenderer
import com.duckduckgo.duckchat.impl.ui.nativeinput.views.NativeInputWidget
import com.duckduckgo.duckchat.store.impl.DuckAiChatStore
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle.State
import com.duckduckgo.navigation.api.GlobalActivityStarter
import com.duckduckgo.voice.api.VoiceSearchAvailability
import com.google.android.material.card.MaterialCardView
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.atLeastOnce
import org.mockito.kotlin.clearInvocations
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.eq
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.nullableArgumentCaptor
import org.mockito.kotlin.spy
import org.mockito.kotlin.stub
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import java.time.Duration

@RunWith(AndroidJUnit4::class)
class RealNativeInputManagerNtpCardPlacementTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val duckChat: DuckChat = mock()
    private val duckAiFeatureState: DuckAiFeatureState = mock()
    private val duckChatInputModeState: DuckChatInputModeState = mock()
    private val animator: NativeInputAnimator = mock()
    private val omnibar: Omnibar = mock()
    private val ntpToggleAnimationFeature = FakeFeatureToggleFactory.create(DuckAiNtpToggleAnimationFeature::class.java).apply {
        self().setRawStoredState(State(enable = true))
    }
    private val inputModeCapability = MutableStateFlow(NativeInputState.InputMode.SEARCH_AND_DUCK_AI)
    private var storedToggle = CompletableDeferred(NativeInputState.ToggleSelection.SEARCH)
    private val lifecycleOwner = FakeLifecycleOwner()
    private val keyboardLiftStore = FakeKeyboardLiftStore()

    private val testee = RealNativeInputManager(
        duckChat,
        animator,
        mock<VoiceSearchAvailability>().also { whenever(it.observeVoiceSearchAvailability()).thenReturn(MutableStateFlow(false)) },
        mock<GlobalActivityStarter>(),
        mock<QueryUrlPredictor>().also {
            whenever(
                it.isUrl(any()),
            ).thenAnswer { invocation -> (invocation.arguments[0] as String).startsWith("https://") }
        },
        duckAiFeatureState,
        duckChatInputModeState,
        mock<Pixel>(),
        FakeFeatureToggleFactory.create(NativeInputStateBugKillSwitch::class.java),
        mock<NativeInputEventListener>(),
        EdgeToEdgeHandler(),
        mock<DuckAiChatStore> { onBlocking { hasMigrated() } doReturn false },
        object : NewChatHintsRenderer {
            override suspend fun create(context: Context, tabId: String): View? = null
        },
        FakeFeatureToggleFactory.create(NativeInputRecalculateContentPaddingOnTabSwitchFeature::class.java),
        ntpToggleAnimationFeature,
        keyboardLiftStore,
    )

    private lateinit var root: CoordinatorLayout
    private lateinit var activity: Activity
    private lateinit var delegate: NativeInputWidget
    private lateinit var widget: ToggleWidget
    private lateinit var widgetView: View
    private lateinit var autoCompleteList: RecyclerView
    private lateinit var ntpStack: BottomUpLinearLayout
    private val newTabPageContentOverPage = mutableListOf<String>()
    private var systemBacksClosingInput = 0
    private val navBarEnabled = MutableStateFlow(false)
    private var chatsPressed = 0
    private lateinit var navBar: FrameLayout
    private lateinit var ntpScrollView: NestedScrollView
    private lateinit var focusedView: View

    @Before
    fun setUp() {
        whenever(duckChatInputModeState.inputModeCapability).thenReturn(inputModeCapability)
        whenever(duckChat.observeNativeInputNavBarEnabled()).thenReturn(navBarEnabled)
        whenever(duckChat.observeNativeChatInputEnabled()).thenReturn(MutableStateFlow(true))
        whenever(duckAiFeatureState.showVoiceSearchToggle).thenReturn(MutableStateFlow(false))
        whenever(duckAiFeatureState.showVoiceChatEntry).thenReturn(MutableStateFlow(false))
        whenever(omnibar.viewMode).thenReturn(Omnibar.ViewMode.NewTab)
        whenever(omnibar.omnibarType).thenReturn(OmnibarType.SINGLE_TOP)
        whenever(omnibar.getText()).thenReturn("")
        duckChatInputModeState.stub { onBlocking { getInitialToggleSelection() } doSuspendableAnswer { storedToggle.await() } }
        activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        root = CoordinatorLayout(activity)
        activity.setContentView(root)
        ntpStack = BottomUpLinearLayout(activity).apply {
            id = R.id.newTabRootLayout
            orientation = LinearLayout.VERTICAL
            addView(FrameLayout(activity), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(
                FrameLayout(activity).apply { id = R.id.newTabContainerLayout },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT),
            )
        }
        ntpScrollView = NestedScrollView(activity).apply {
            id = R.id.newTabContainerScrollView
            addView(ntpStack)
        }
        root.addView(
            FrameLayout(activity).apply {
                id = R.id.includeNewBrowserTab
                addView(ntpScrollView)
            },
        )
        root.addView(FrameLayout(activity).apply { id = R.id.browserLayout })
        autoCompleteList = RecyclerView(activity).apply { id = R.id.autoCompleteSuggestionsList }
        focusedView = FrameLayout(activity).apply { id = R.id.focusedView }
        root.addView(autoCompleteList)
        root.addView(focusedView)
        givenOmnibarCard()
        testee.init(omnibar, root, lifecycleOwner)
    }

    @Test
    fun whenUserPicksDuckAiThenCardSlidesDownToTheComposer() {
        givenNtpInput()

        widget.tapChatTab()
        drawFrame()

        assertCardAtBottom()
        verify(delegate).setWidgetPosition(true)
        verify(animator).animateCardSlide(any(), any(), any())
    }

    @Test
    fun whenTheCardMovesToTheComposerThenTheFieldKeepsTheAddressBarKeyboardSetup() {
        givenNtpInput()
        drawFrame()

        widget.tapChatTab()
        drawFrame()
        widget.tapSearchTab()
        drawFrame()

        // Marked before the position it qualifies, and never unmarked on the way back up, where it has no effect.
        inOrder(delegate) {
            verify(delegate).setBottomPlacementIsVisualOnly(true)
            verify(delegate).setWidgetPosition(true)
        }
        verify(delegate, never()).setBottomPlacementIsVisualOnly(false)
    }

    @Test
    fun whenEnterIsToInsertANewlineAtTheComposerThenTheFieldTakesTheBottomKeyboardSetup() {
        ntpToggleAnimationFeature.enterInsertsNewline().setRawStoredState(State(enable = true))
        givenNtpInput()
        drawFrame()

        widget.tapChatTab()
        drawFrame()
        widget.tapSearchTab()
        drawFrame()

        verify(delegate).setWidgetPosition(true)
        verify(delegate, never()).setBottomPlacementIsVisualOnly(any())
    }

    @Test
    fun whenEnterIsToInsertANewlineButTheMainFlagIsOffThenNothingChanges() {
        ntpToggleAnimationFeature.self().setRawStoredState(State(enable = false))
        ntpToggleAnimationFeature.enterInsertsNewline().setRawStoredState(State(enable = true))
        givenNtpInput()
        drawFrame()

        widget.tapChatTab()
        drawFrame()

        verify(delegate, never()).setWidgetPosition(true)
        verify(delegate, never()).setBottomPlacementIsVisualOnly(any())
    }

    @Test
    fun whenUserPicksSearchAgainThenCardSlidesBackUp() {
        givenNtpInput()
        widget.tapChatTab()
        drawFrame()

        widget.tapSearchTab()
        drawFrame()

        assertCardAtTop()
        verify(delegate).setWidgetPosition(false)
        verify(animator, times(2)).animateCardSlide(any(), any(), any())
    }

    @Test
    fun whenUserPicksDuckAiThenInputStaysOpenOnTheNtp() {
        givenNtpInput()

        widget.tapChatTab()

        assertTrue(testee.isNativeInputShown())
        assertTrue(root.findViewById<View>(R.id.includeNewBrowserTab).isVisible)
        verify(delegate, never()).clearInputFocus()
    }

    @Test
    fun whenInputOpensOnDuckAiThenCardAppearsAtTheComposerWithoutTheAddressBarMorph() {
        givenNtpInput(initialInputMode = InputMode.DUCK_AI)
        drawFrame()

        assertCardAtBottom()
        assertTrue(card().isVisible)
        verify(animator, never()).init(any(), any(), any(), any(), any())
        verify(animator, never()).animateCardSlide(any(), any(), any())
        verify(delegate).focusInput(anyOrNull())
    }

    @Test
    fun whenStoredToggleIsDuckAiThenCardStaysHiddenUntilKnownThenAppearsAtTheComposer() {
        storedToggle = CompletableDeferred()
        givenNtpInput()

        assertFalse(card().isVisible)
        verify(animator, never()).init(any(), any(), any(), any(), any())

        storedToggle.complete(NativeInputState.ToggleSelection.DUCK_AI)
        drawFrame()

        assertTrue(card().isVisible)
        assertCardAtBottom()
        verify(animator, never()).init(any(), any(), any(), any(), any())
        verify(animator, never()).animateCardSlide(any(), any(), any())
    }

    @Test
    fun whenUserTapsTheAddressBarAndStoredToggleIsDuckAiThenTheCardTravelsFromTheBarToTheComposer() {
        givenTapTravel()

        assertCardAtBottom()
        assertTrue(widget.isChatTabSelected())
        verify(animator).animateEnterToRest(any(), any(), any(), any(), any(), any(), any(), any())
        verify(animator, never()).animateEnter(any(), any(), any(), any(), any(), any(), any(), any())
        verify(animator, never()).animateCardSlide(any(), any(), any())
        assertEquals(0f, ntpScrollView.alpha)
    }

    @Test
    fun whenTheTravelSetsOffThenTheKeyboardIsRequested() {
        givenTapTravel()

        travel().onStart()

        verify(delegate).focusInput(anyOrNull())
    }

    @Test
    fun whenTheTravelLandsThenThePageFadesBackIn() {
        givenTapTravel()

        travel().onComplete()
        repeat(5) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
            drawFrame()
        }

        assertCardAtBottom()
        assertEquals(1f, ntpScrollView.alpha)
    }

    @Test
    fun whenTheKeyboardHasNotResizedTheTabThenTheCardAimsAboveTheRememberedKeyboard() {
        givenTapTravel(keyboardLift = 640)

        assertEquals(640f, travel().pendingLift())
        assertEquals(KeyboardMotion.Awaited, travel().keyboard())
    }

    @Test
    fun whenNoKeyboardComesWithinTheWaitThenTheCardHeadsForItsLayoutPlace() {
        givenTapTravel(keyboardLift = 640)

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1_100))

        assertEquals(0f, travel().pendingLift())
        assertEquals(KeyboardMotion.Absent, travel().keyboard())
    }

    @Test
    fun whenTheToggleFlipsInCodeWhileTheCardTravelsThenItKeepsHeadingForTheComposer() {
        givenTapTravel()

        widget.selectSearchTab()
        drawFrame()
        assertCardAtBottom()
        widget.selectChatTab()
        travel().onComplete()
        drawFrame()

        assertCardAtBottom()
    }

    @Test
    fun whenTheInputClosesWhileTheCardTravelsThenThePageShowsAgain() {
        givenTapTravel()

        testee.hideNativeInput(animate = false)

        assertEquals(1f, ntpScrollView.alpha)
    }

    @Test
    fun whenUserTapsTheAddressBarBeforeAnyKeyboardHeightIsKnownThenTheCardWaitsForTheKeyboardAtTheComposer() {
        storedToggle = CompletableDeferred(NativeInputState.ToggleSelection.DUCK_AI)
        whenever(animator.init(any(), any(), any(), any(), any())).thenReturn(Margins(0, 0))
        givenNtpInput(openedByUserTap = true)
        drawFrame()

        assertCardAtBottom()
        assertEquals(0f, card().alpha)
        assertEquals(0f, ntpScrollView.alpha)
        verify(animator, never()).animateEnterToRest(any(), any(), any(), any(), any(), any(), any(), any())
        verify(animator, never()).init(any(), any(), any(), any(), any())
    }

    @Test
    fun whenUserTapsTheAddressBarAndTheTravelCannotRunThenTheCardWaitsForTheKeyboardAtTheComposer() {
        keyboardLiftStore.lift = 640
        storedToggle = CompletableDeferred(NativeInputState.ToggleSelection.DUCK_AI)
        givenNtpInput(openedByUserTap = true)
        drawFrame()

        assertCardAtBottom()
        assertEquals(0f, card().alpha)
        verify(animator, never()).animateEnterToRest(any(), any(), any(), any(), any(), any(), any(), any())
    }

    @Test
    fun whenUserTapsTheAddressBarAndStoredToggleIsSearchThenCardStaysAtTheTop() {
        whenever(animator.init(any(), any(), any(), any(), any())).thenReturn(Margins(0, 0))
        givenNtpInput(openedByUserTap = true)
        drawFrame()

        finishEnterMorph()
        drawFrame()

        assertCardAtTop()
        verify(animator, never()).animateCardSlide(any(), any(), any())
    }

    @Test
    fun whenInputOpensAtTheComposerByItselfThenCardAndPageStayHiddenUntilTheKeyboardIsUp() {
        storedToggle = CompletableDeferred(NativeInputState.ToggleSelection.DUCK_AI)
        givenNtpInput()
        drawFrame()

        assertCardAtBottom()
        assertEquals(0f, card().alpha)
        assertEquals(0f, ntpScrollView.alpha)
        verify(delegate).focusInput(anyOrNull())
    }

    @Test
    fun whenTheKeyboardNeverComesThenCardAndPageAppearAtTheComposer() {
        givenNtpInput(initialInputMode = InputMode.DUCK_AI)
        drawFrame()

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        drawFrame()

        assertCardAtBottom()
        assertCardShown()
        assertEquals(1f, ntpScrollView.alpha)
    }

    @Test
    fun whenInputClosesBeforeTheKeyboardComesThenThePageShowsAgain() {
        givenNtpInput(initialInputMode = InputMode.DUCK_AI)
        drawFrame()

        testee.hideNativeInput(animate = false)

        assertEquals(1f, ntpScrollView.alpha)
    }

    @Test
    fun whenFlagOffAndInputOpensByItselfThenCardAndPageShowAtOnce() {
        ntpToggleAnimationFeature.self().setRawStoredState(State(enable = false))
        givenNtpInput(initialInputMode = InputMode.DUCK_AI)
        drawFrame()

        assertCardShown()
        assertEquals(1f, ntpScrollView.alpha)
    }

    @Test
    fun whenUserTapsTheAddressBarWithADuckAiTargetThenCardAppearsAtTheComposerWithoutTheMorph() {
        givenNtpInput(initialInputMode = InputMode.DUCK_AI, openedByUserTap = true)
        drawFrame()

        assertCardAtBottom()
        verify(animator, never()).init(any(), any(), any(), any(), any())
        verify(animator, never()).animateCardSlide(any(), any(), any())
    }

    @Test
    fun whenStoredToggleIsSearchThenCardMorphsOutOfTheAddressBarAtTheTop() {
        givenNtpInput()
        drawFrame()

        assertTrue(card().isVisible)
        assertCardAtTop()
        verify(animator).init(any(), any(), any(), any(), any())
    }

    @Test
    fun whenFlagOffThenOpeningMorphsWithoutWaitingForTheStoredToggle() {
        ntpToggleAnimationFeature.self().setRawStoredState(State(enable = false))
        storedToggle = CompletableDeferred()

        givenNtpInput()

        assertTrue(card().isVisible)
        verify(animator).init(any(), any(), any(), any(), any())
    }

    @Test
    fun whenInputOpensOnSearchThenCardStaysAtTheTop() {
        givenNtpInput(initialInputMode = InputMode.SEARCH)
        drawFrame()

        assertCardAtTop()
        verify(animator).init(any(), any(), any(), any(), any())
        verify(delegate, never()).setWidgetPosition(any())
        verify(animator, never()).animateCardSlide(any(), any(), any())
    }

    @Test
    fun whenSearchModeTargetLandsOnAnInputAtTheComposerThenCardReturnsToTheTopWithoutAnimating() {
        givenNtpInput(initialInputMode = InputMode.DUCK_AI)

        testee.selectInputMode(InputMode.SEARCH)
        drawFrame()

        assertCardAtTop()
        verify(animator, never()).animateCardSlide(any(), any(), any())
    }

    @Test
    fun whenFlagOffThenDuckAiKeepsTheCardAtTheTop() {
        ntpToggleAnimationFeature.self().setRawStoredState(State(enable = false))
        givenNtpInput()

        widget.tapChatTab()
        drawFrame()

        assertCardAtTop()
        verify(delegate, never()).setWidgetPosition(any())
        verify(animator, never()).animateCardSlide(any(), any(), any())
    }

    @Test
    fun whenBottomAddressBarThenDuckAiDoesNotMoveTheCard() {
        whenever(omnibar.omnibarType).thenReturn(OmnibarType.SINGLE_BOTTOM)
        givenNtpInput()

        widget.tapChatTab()
        widget.tapSearchTab()
        drawFrame()

        assertCardAtBottom()
        verify(delegate, never()).setWidgetPosition(any())
        verify(animator, never()).animateCardSlide(any(), any(), any())
    }

    @Test
    fun whenSplitAddressBarThenDuckAiDoesNotMoveTheCard() {
        whenever(omnibar.omnibarType).thenReturn(OmnibarType.SPLIT)
        givenNtpInput()

        widget.tapChatTab()
        drawFrame()

        verify(delegate, never()).setWidgetPosition(any())
        verify(animator, never()).animateCardSlide(any(), any(), any())
    }

    @Test
    fun whenOnAPageThenTheInputOpensOnSearchUnderTheAddressBar() {
        givenPageInput()
        drawFrame()

        assertCardAtTop()
        assertTrue(root.findViewById<View>(R.id.includeNewBrowserTab).isVisible)
        verify(animator, never()).animateCardSlide(any(), any(), any())
    }

    @Test
    fun whenOnAPageAndUserPicksDuckAiThenCardSlidesDownOverTheNewTabPage() {
        givenPageInput()
        drawFrame()

        widget.tapChatTab()
        drawFrame()

        assertCardAtBottom()
        assertNtpAnchored(true)
        assertTrue(root.findViewById<View>(R.id.includeNewBrowserTab).isVisible)
        verify(animator).animateCardSlide(any(), any(), any())
        verify(delegate).setBottomPlacementIsVisualOnly(true)
    }

    @Test
    fun whenOnAPageAndUserPicksSearchAgainThenCardSlidesBackUp() {
        givenPageInput()
        drawFrame()
        widget.tapChatTab()
        drawFrame()

        widget.tapSearchTab()
        drawFrame()

        assertCardAtTop()
        assertNtpAnchored(false)
        verify(animator, times(2)).animateCardSlide(any(), any(), any())
    }

    @Test
    fun whenOnAPageReopenedAfterADuckAiSessionThenTheCardStaysAtTheTopOnSearch() {
        givenPageInput(previousSessionSelection = NativeInputState.ToggleSelection.DUCK_AI)
        drawFrame()

        assertCardAtTop()
        assertFalse(widget.isChatTabSelected())
        verify(delegate, never()).setBottomPlacementIsVisualOnly(true)
        verify(animator, never()).animateCardSlide(any(), any(), any())
    }

    @Test
    fun whenOnAPageReopenedAfterADuckAiSessionAndUserPicksDuckAiThenCardSlidesDown() {
        givenPageInput(previousSessionSelection = NativeInputState.ToggleSelection.DUCK_AI)
        drawFrame()

        widget.tapChatTab()
        drawFrame()

        assertCardAtBottom()
        verify(animator).animateCardSlide(any(), any(), any())
    }

    @Test
    fun whenOnAPageAndOpenedOnDuckAiThenCardIsAtTheBottomWithoutAnimating() {
        givenPageInput(initialInputMode = InputMode.DUCK_AI)
        drawFrame()

        assertCardAtBottom()
        verify(animator, never()).animateCardSlide(any(), any(), any())
    }

    @Test
    fun whenClosedFromTheComposerOnAPageThenThePageShowsAgain() {
        givenPageInput()
        drawFrame()
        widget.tapChatTab()
        drawFrame()

        testee.hideNativeInput(animate = false, isNavigation = true)

        assertFalse(testee.isNativeInputShown())
        assertTrue(root.findViewById<View>(R.id.browserLayout).isVisible)
        assertFalse(root.findViewById<View>(R.id.includeNewBrowserTab).isVisible)
        assertNtpAnchored(false)
    }

    @Test
    fun whenOnAPageWithTheFlagOffThenDuckAiKeepsTheCardAtTheTop() {
        ntpToggleAnimationFeature.self().setRawStoredState(State(enable = false))
        givenPageInput()
        drawFrame()

        widget.tapChatTab()
        drawFrame()

        assertCardAtTop()
        verify(animator, never()).animateCardSlide(any(), any(), any())
    }

    @Test
    fun whenTheReturnHatchTabIsBurnedWithTheInputOpenOnSearchThenTheInputTakesFocusAndKeyboardBack() {
        givenNtpInput()
        drawFrame()
        clearInvocations(delegate)

        testee.refocusInputAfterReturnHatchBurn()

        verify(delegate).focusInput(anyOrNull())
        assertCardAtTop()
    }

    @Test
    fun whenTheReturnHatchTabIsBurnedWithTheCardAtTheComposerThenTheInputTakesFocusAndKeyboardBackAtTheComposer() {
        givenCardAtComposer()
        clearInvocations(delegate)

        testee.refocusInputAfterReturnHatchBurn()

        verify(delegate).focusInput(anyOrNull())
        assertCardAtBottom()
        verify(delegate, never()).setWidgetPosition(false)
    }

    @Test
    fun whenFlagOffThenBurningTheReturnHatchTabLeavesTheInputAlone() {
        ntpToggleAnimationFeature.self().setRawStoredState(State(enable = false))
        givenNtpInput()
        drawFrame()
        clearInvocations(delegate)

        testee.refocusInputAfterReturnHatchBurn()

        verify(delegate, never()).focusInput(anyOrNull())
    }

    @Test
    fun whenTheInputIsClosedThenBurningTheReturnHatchTabDoesNotReopenIt() {
        givenNtpInput()
        drawFrame()
        testee.hideNativeInput(animate = false, isNavigation = true)
        clearInvocations(delegate)

        testee.refocusInputAfterReturnHatchBurn()

        verify(delegate, never()).focusInput(anyOrNull())
        assertFalse(testee.isNativeInputShown())
    }

    @Test
    fun whenTheCardIsAtTheTopOfTheNtpThenTheNavBarHasTheAddressBarActions() {
        navBarEnabled.value = true
        givenNtpInput()
        drawFrame()

        assertNavBarActions(InputNavBarActions.BROWSER)
    }

    @Test
    fun whenTheCardGoesToTheComposerOnTheNtpThenTheNavBarSwapsToTheChatActionsAsTheSlideStarts() {
        navBarEnabled.value = true
        givenNtpInput()
        drawFrame()

        widget.tapChatTab()

        assertNavBarActions(InputNavBarActions.DUCK_AI)
    }

    @Test
    fun whenTheCardGoesBackUpOnTheNtpThenTheNavBarHasTheAddressBarActionsAgain() {
        navBarEnabled.value = true
        givenNtpInput()
        drawFrame()
        widget.tapChatTab()
        drawFrame()

        widget.tapSearchTab()

        assertNavBarActions(InputNavBarActions.BROWSER)
    }

    @Test
    fun whenTheNtpInputOpensOnDuckAiThenTheNavBarHasTheChatActionsFromTheStart() {
        navBarEnabled.value = true
        givenNtpInput(initialInputMode = InputMode.DUCK_AI)

        assertNavBarActions(InputNavBarActions.DUCK_AI)
    }

    @Test
    fun whenChatsTappedInTheNavBarThenTheChatsOpen() {
        navBarEnabled.value = true
        givenNtpInput()
        drawFrame()
        widget.tapChatTab()

        navBar.findViewById<View>(R.id.inputModeWidgetNavChats).performClick()

        assertEquals(1, chatsPressed)
    }

    @Test
    fun whenFlagOffThenTheNavBarKeepsTheAddressBarActionsOnDuckAi() {
        ntpToggleAnimationFeature.self().setRawStoredState(State(enable = false))
        navBarEnabled.value = true
        givenNtpInput()
        drawFrame()

        widget.tapChatTab()

        assertNavBarActions(InputNavBarActions.BROWSER)
    }

    @Test
    fun whenTypingWithTheCardAtTheComposerThenTheNavBarStays() {
        navBarEnabled.value = true
        givenNtpInput()
        drawFrame()
        widget.tapChatTab()
        drawFrame()

        widget.typeText()
        widget.clearText()
        widget.typeText()

        assertNavBarShown(true)
    }

    @Test
    fun whenTypingWithTheCardUnderTheAddressBarThenTheNavBarGoes() {
        navBarEnabled.value = true
        givenNtpInput()
        drawFrame()

        widget.typeText()

        assertNavBarShown(false)
    }

    @Test
    fun whenSwitchingToSearchAfterTypingAtTheComposerThenTheNavBarGoesAndComesBackOnDuckAi() {
        navBarEnabled.value = true
        givenNtpInput()
        drawFrame()
        widget.tapChatTab()
        drawFrame()
        widget.typeText()

        widget.tapSearchTab()
        drawFrame()
        assertNavBarShown(false)
        assertEquals(-NAV_BAR_HEIGHT_PX.toFloat(), widgetView.translationY)

        widget.tapChatTab()
        drawFrame()
        assertNavBarShown(true)
    }

    @Test
    fun whenOpenedOnDuckAiAndTypingThenTheNavBarStays() {
        navBarEnabled.value = true
        givenNtpInput(initialInputMode = InputMode.DUCK_AI)
        drawFrame()

        widget.typeText()

        assertNavBarShown(true)
    }

    @Test
    fun whenFlagOffThenTypingOnDuckAiPutsTheNavBarAway() {
        ntpToggleAnimationFeature.self().setRawStoredState(State(enable = false))
        navBarEnabled.value = true
        givenNtpInput()
        drawFrame()
        widget.tapChatTab()
        drawFrame()

        widget.typeText()

        assertNavBarShown(false)
    }

    @Test
    fun whenOnAPageThenTheNavBarShowsWithTheAddressBarActionsInsteadOfTheInCardBack() {
        navBarEnabled.value = true
        givenPageInput()
        drawFrame()

        assertNavBarActions(InputNavBarActions.BROWSER)
        assertNavBarShown(true)
    }

    @Test
    fun whenOnAPageAndUserPicksDuckAiThenTheNavBarSwapsToTheChatActions() {
        navBarEnabled.value = true
        givenPageInput()
        drawFrame()

        widget.tapChatTab()

        assertNavBarActions(InputNavBarActions.DUCK_AI)
        assertNavBarShown(true)
    }

    @Test
    fun whenOnAPageAndOpenedOnDuckAiThenTheNavBarHasTheChatActionsFromTheStart() {
        navBarEnabled.value = true
        givenPageInput(initialInputMode = InputMode.DUCK_AI)

        assertNavBarActions(InputNavBarActions.DUCK_AI)
    }

    @Test
    fun whenTypingOnAPageUnderTheAddressBarThenTheNavBarGoes() {
        navBarEnabled.value = true
        givenPageInput()
        drawFrame()

        widget.typeText()

        assertNavBarShown(false)
    }

    @Test
    fun whenTypingOnAPageWithTheCardAtTheComposerThenTheNavBarStays() {
        navBarEnabled.value = true
        givenPageInput()
        drawFrame()
        widget.tapChatTab()
        drawFrame()

        widget.typeText()

        assertNavBarShown(true)
    }

    @Test
    fun whenChatsTappedInTheNavBarOnAPageThenTheChatsOpen() {
        navBarEnabled.value = true
        givenPageInput()
        drawFrame()
        widget.tapChatTab()

        navBar.findViewById<View>(R.id.inputModeWidgetNavChats).performClick()

        assertEquals(1, chatsPressed)
    }

    @Test
    fun whenNavBarBackTappedOnAPageThenTheInputClosesThroughTheWidgetBack() {
        navBarEnabled.value = true
        givenPageInput()
        drawFrame()

        navBar.findViewById<View>(R.id.inputModeWidgetNavBack).performClick()

        verify(delegate).onBackPressed()
    }

    @Test
    fun whenOnAPageAndUserGoesToDuckAiAndBackToSearchThenTheNavBarStays() {
        navBarEnabled.value = true
        givenPageInput()
        drawFrame()
        widget.tapChatTab()
        drawFrame()

        widget.tapSearchTab()
        drawFrame()

        assertEquals("https://example.com", widget.text)
        assertNavBarActions(InputNavBarActions.BROWSER)
        assertNavBarShown(true)
    }

    @Test
    fun whenOnAPageWithTheFlagOffThenThereIsNoNavBar() {
        ntpToggleAnimationFeature.self().setRawStoredState(State(enable = false))
        navBarEnabled.value = true
        givenPageInput()
        drawFrame()

        assertNull(root.findViewById<View?>(R.id.inputModeWidgetNavLayout))
    }

    @Test
    fun whenOnAPageWithTheBottomAddressBarThenThereIsNoNavBar() {
        whenever(omnibar.omnibarType).thenReturn(OmnibarType.SINGLE_BOTTOM)
        navBarEnabled.value = true
        givenPageInput()
        drawFrame()

        assertNull(root.findViewById<View?>(R.id.inputModeWidgetNavLayout))
    }

    @Test
    fun whenOnAPageWithTheSplitAddressBarThenThereIsNoNavBar() {
        whenever(omnibar.omnibarType).thenReturn(OmnibarType.SPLIT)
        navBarEnabled.value = true
        givenPageInput()
        drawFrame()

        assertNull(root.findViewById<View?>(R.id.inputModeWidgetNavLayout))
    }

    private fun assertNavBarShown(expected: Boolean) {
        val shown = argumentCaptor<Boolean>()
        verify(delegate, atLeastOnce()).setNavBarVisible(shown.capture())
        assertEquals(expected, shown.lastValue)
    }

    private fun assertNavBarActions(expected: InputNavBarActions) {
        assertTrue(root.findViewById<View?>(R.id.inputModeWidgetNavLayout) === navBar)
        assertEquals(expected.showsChats, navBar.findViewById<View>(R.id.inputModeWidgetNavChats).isVisible)
        assertEquals(expected.showsFire, navBar.findViewById<View>(R.id.inputModeWidgetNavFire).isVisible)
        assertEquals(expected.showsMenu, navBar.findViewById<View>(R.id.inputModeWidgetNavMenu).isVisible)
    }

    @Test
    fun whenOnAPageAndTheCardGoesToTheComposerThenTheNewTabPageContentShowsBehindItOnce() {
        givenPageInput()
        drawFrame()

        widget.tapChatTab()
        drawFrame()

        assertEquals(listOf("shown"), newTabPageContentOverPage)
    }

    @Test
    fun whenOnAPageAndTheCardGoesBackUpThenTheNewTabPageContentIsPutAway() {
        givenPageInput()
        drawFrame()
        widget.tapChatTab()
        drawFrame()

        widget.tapSearchTab()
        drawFrame()

        assertEquals(listOf("shown", "hidden"), newTabPageContentOverPage)
    }

    @Test
    fun whenClosedFromTheComposerOnAPageThenTheNewTabPageContentIsPutAway() {
        givenPageInput()
        drawFrame()
        widget.tapChatTab()
        drawFrame()

        testee.hideNativeInput(animate = false, isNavigation = true)

        assertEquals(listOf("shown", "hidden"), newTabPageContentOverPage)
    }

    @Test
    fun whenOnAPageAndOpenedOnDuckAiThenTheNewTabPageContentShowsBehindIt() {
        givenPageInput(initialInputMode = InputMode.DUCK_AI)
        drawFrame()

        assertEquals(listOf("shown"), newTabPageContentOverPage)
    }

    @Test
    fun whenBackArrowAtTheComposerOnAPageThenCardShrinksIntoTheAddressBarInOneMotionBackToThePage() {
        givenCardAtComposerOnAPage()

        widget.pressBack()
        drawFrame()

        assertClosedBackToThePage()
        assertEquals(0, systemBacksClosingInput)
    }

    @Test
    fun whenSystemBackWithTheKeyboardDownAtTheComposerOnAPageThenCardShrinksIntoTheAddressBarInOneMotionBackToThePage() {
        givenCardAtComposerOnAPage()

        assertTrue(testee.hideNativeInput())
        drawFrame()

        assertClosedBackToThePage()
    }

    @Test
    fun whenSystemBackWithTheKeyboardUpAtTheComposerOnAPageThenCardShrinksIntoTheAddressBarInOneMotionBackToThePage() {
        givenCardAtComposerOnAPage()
        val handler = nullableArgumentCaptor<() -> Boolean>()
        verify(delegate).setBackBeforeKeyboardHandler(handler.capture())

        assertTrue(handler.lastValue!!.invoke())
        drawFrame()

        assertClosedBackToThePage()
        assertEquals(1, systemBacksClosingInput)
    }

    @Test
    fun whenBackAgainAfterClosingBackToThePageThenTheTabHandlesIt() {
        givenCardAtComposerOnAPage()
        testee.hideNativeInput()
        drawFrame()
        finishExitFromComposer()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))

        assertFalse(testee.isNativeInputShown())
        assertFalse(testee.hideNativeInput())
    }

    @Test
    fun whenTheCloseFromTheComposerLandsOnAPageThenOnlyThePageShowsAndTheNextOpenStartsOnSearchAtTheTop() {
        givenCardAtComposerOnAPage()
        testee.hideNativeInput()
        drawFrame()
        finishExitFromComposer()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))

        assertFalse(testee.isNativeInputShown())
        assertEquals(listOf("shown", "hidden"), newTabPageContentOverPage)
        assertFalse(root.findViewById<View>(R.id.includeNewBrowserTab).isVisible)
        assertTrue(root.findViewById<View>(R.id.browserLayout).isVisible)
        assertEquals(1f, ViewFade.target(ntpScrollView) ?: ntpScrollView.alpha)
        assertNtpAnchored(false)

        givenPageInput(previousSessionSelection = NativeInputState.ToggleSelection.DUCK_AI)
        drawFrame()

        assertCardAtTop()
        assertFalse(widget.isChatTabSelected())
    }

    @Test
    fun whenOnAPageAtTheTopOrWithTheFlagOffThenThePageKeepsItsUsualLayerBehindTheInput() {
        ntpToggleAnimationFeature.self().setRawStoredState(State(enable = false))
        givenPageInput()
        drawFrame()

        widget.tapChatTab()
        drawFrame()
        testee.hideNativeInput(animate = false, isNavigation = true)

        assertTrue(newTabPageContentOverPage.isEmpty())
    }

    @Test
    fun whenOnTheNewTabPageThenItsOwnContentIsLeftAlone() {
        givenNtpInput()
        drawFrame()

        widget.tapChatTab()
        drawFrame()
        widget.tapSearchTab()
        drawFrame()

        assertTrue(newTabPageContentOverPage.isEmpty())
    }

    // The address bar focused on a site: browser mode, its URL in the field, the New Tab Page shown behind the input.
    private fun givenPageInput(
        initialInputMode: InputMode? = null,
        previousSessionSelection: NativeInputState.ToggleSelection = NativeInputState.ToggleSelection.SEARCH,
    ) {
        whenever(omnibar.viewMode).thenReturn(Omnibar.ViewMode.Browser("https://example.com"))
        whenever(omnibar.getText()).thenReturn("https://example.com")
        givenNtpInput(initialInputMode = initialInputMode, url = "https://example.com", previousSessionSelection = previousSessionSelection)
    }

    @Test
    fun whenCardAtTheComposerThenChatSuggestionsStayHidden() {
        givenNtpInput()
        widget.tapChatTab()
        val searchAdapter = autoCompleteList.adapter

        widget.showChatSuggestions(ChatAdapter())

        assertFalse(autoCompleteList.isVisible)
        assertFalse(focusedView.isVisible)
        assertEquals(searchAdapter, autoCompleteList.adapter)
    }

    @Test
    fun whenFlagOffThenChatSuggestionsShowOnDuckAi() {
        ntpToggleAnimationFeature.self().setRawStoredState(State(enable = false))
        givenNtpInput()
        widget.tapChatTab()
        val chatAdapter = ChatAdapter()

        widget.showChatSuggestions(chatAdapter)

        assertTrue(autoCompleteList.isVisible)
        assertEquals(chatAdapter, autoCompleteList.adapter)
    }

    @Test
    fun whenBottomAddressBarThenChatSuggestionsShowOnDuckAi() {
        whenever(omnibar.omnibarType).thenReturn(OmnibarType.SINGLE_BOTTOM)
        givenNtpInput()
        widget.tapChatTab()

        widget.showChatSuggestions(ChatAdapter())

        assertTrue(autoCompleteList.isVisible)
    }

    @Test
    fun whenBackOnSearchThenChatSuggestionsShowAgainUnderTheTopCard() {
        givenNtpInput()
        widget.tapChatTab()
        widget.tapSearchTab()
        val chatAdapter = ChatAdapter()

        widget.showChatSuggestions(chatAdapter)

        assertTrue(autoCompleteList.isVisible)
        assertEquals(chatAdapter, autoCompleteList.adapter)
    }

    @Test
    fun whenBackArrowAtTheComposerThenCardShrinksIntoTheAddressBarInOneMotion() {
        givenCardAtComposer()

        widget.pressBack()
        drawFrame()

        assertClosingInOneMotionIntoTheAddressBar()
    }

    @Test
    fun whenSystemBackAtTheComposerThenCardShrinksIntoTheAddressBarInOneMotion() {
        givenCardAtComposer()

        assertTrue(testee.hideNativeInput())
        drawFrame()

        assertClosingInOneMotionIntoTheAddressBar()
    }

    @Test
    fun whenBackPressedAgainDuringTheCloseFromTheComposerThenCloseRunsOnce() {
        givenCardAtComposer()
        testee.hideNativeInput()
        drawFrame()

        testee.hideNativeInput()
        drawFrame()

        verify(animator).animateExitFrom(any(), any(), any(), any(), any(), any(), any())
        verify(animator, never()).animateExit(any(), any(), any(), any(), any(), any(), any())
    }

    @Test
    fun whenCardAtTheComposerThenBackBeforeTheKeyboardClosesTheInputInOneMotion() {
        givenCardAtComposer()
        val handler = nullableArgumentCaptor<() -> Boolean>()
        verify(delegate).setBackBeforeKeyboardHandler(handler.capture())

        assertTrue(handler.lastValue!!.invoke())
        drawFrame()

        assertClosingInOneMotionIntoTheAddressBar()
        assertEquals(1, systemBacksClosingInput)
    }

    @Test
    fun whenTheCloseFromTheComposerLandsThenTheNewTabPageFadesBackAndTheInputCloses() {
        givenCardAtComposer()
        testee.hideNativeInput()
        drawFrame()

        finishExitFromComposer()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))

        assertEquals(1f, ViewFade.target(ntpScrollView) ?: ntpScrollView.alpha)
        assertFalse(testee.isNativeInputShown())
        assertNtpAnchored(false)
    }

    @Test
    fun whenTheCloseFromTheComposerIsCancelledThenTheNewTabPageShowsAgain() {
        givenCardAtComposer()
        testee.hideNativeInput()
        drawFrame()

        val onCancel = argumentCaptor<() -> Unit>()
        verify(animator).animateExitFrom(any(), any(), any(), any(), any(), onCancel.capture(), any())
        onCancel.lastValue.invoke()

        assertEquals(1f, ntpScrollView.alpha)
    }

    @Test
    fun whenCardReturnsToTheTopThenBackIsLeftToTheKeyboardAgain() {
        givenCardAtComposer()

        widget.tapSearchTab()

        val handler = nullableArgumentCaptor<() -> Boolean>()
        verify(delegate, times(2)).setBackBeforeKeyboardHandler(handler.capture())
        assertEquals(null, handler.lastValue)
    }

    @Test
    fun whenCardAtTheTopThenBackIsLeftToTheKeyboard() {
        givenNtpInput()
        drawFrame()

        verify(delegate, never()).setBackBeforeKeyboardHandler(anyOrNull())
    }

    @Test
    fun whenFlagOffThenBackIsLeftToTheKeyboardOnDuckAi() {
        ntpToggleAnimationFeature.self().setRawStoredState(State(enable = false))
        givenNtpInput()

        widget.tapChatTab()
        drawFrame()

        verify(delegate, never()).setBackBeforeKeyboardHandler(anyOrNull())
    }

    @Test
    fun whenClosedFromTheComposerThenBackHandlerIsCleared() {
        givenCardAtComposer()
        val closed = delegate

        testee.hideNativeInput(animate = false, isNavigation = true)

        val handler = nullableArgumentCaptor<() -> Boolean>()
        verify(closed, times(2)).setBackBeforeKeyboardHandler(handler.capture())
        assertEquals(null, handler.lastValue)
    }

    @Test
    fun whenUserPicksDuckAiThenTheNtpLearnsTheCardSlidDown() {
        givenNtpInput()
        drawFrame()

        widget.tapChatTab()

        assertEquals(InputCardPlacementChange(InputCardPlacement.DUCK_AI_COMPOSER, animate = true), ntpPlacement().value)
    }

    @Test
    fun whenUserPicksSearchAgainThenTheNtpLearnsTheCardSlidUp() {
        givenCardAtComposer()

        widget.tapSearchTab()

        assertEquals(InputCardPlacementChange(InputCardPlacement.ADDRESS_BAR, animate = true), ntpPlacement().value)
    }

    @Test
    fun whenInputOpensOnDuckAiThenTheNtpLearnsTheCardIsAtTheComposerWithoutAnimating() {
        givenNtpInput(initialInputMode = InputMode.DUCK_AI)

        assertEquals(InputCardPlacementChange(InputCardPlacement.DUCK_AI_COMPOSER, animate = false), ntpPlacement().value)
    }

    @Test
    fun whenInputClosesFromTheComposerThenTheNtpSnapsBackToTheAddressBarPlacement() {
        givenCardAtComposer()

        testee.hideNativeInput(animate = false, isNavigation = true)

        assertEquals(InputCardPlacementChange(InputCardPlacement.ADDRESS_BAR, animate = false), ntpPlacement().value)
    }

    @Test
    fun whenFlagOffThenTheNtpNeverLearnsOfAMove() {
        ntpToggleAnimationFeature.self().setRawStoredState(State(enable = false))
        givenNtpInput()

        widget.tapChatTab()

        assertEquals(InputCardPlacementChange(InputCardPlacement.ADDRESS_BAR, animate = false), ntpPlacement().value)
    }

    private fun ntpPlacement() = requireNotNull(ViewTreeInputCardPlacement.find(root.findViewById(R.id.includeNewBrowserTab)))

    @Test
    fun whenUserPicksDuckAiThenTheNtpStackHangsOffTheCard() {
        givenNtpInput()
        drawFrame()

        widget.tapChatTab()

        assertNtpAnchored(true)
    }

    @Test
    fun whenUserPicksSearchAgainThenTheNtpStackReturnsTopDown() {
        givenCardAtComposer()

        widget.tapSearchTab()

        assertNtpAnchored(false)
    }

    @Test
    fun whenInputOpensOnDuckAiThenTheNtpStackHangsOffTheCard() {
        givenNtpInput(initialInputMode = InputMode.DUCK_AI)

        assertNtpAnchored(true)
    }

    @Test
    fun whenInputClosesFromTheComposerThenTheNtpStackReturnsTopDown() {
        givenCardAtComposer()

        testee.hideNativeInput(animate = false, isNavigation = true)

        assertNtpAnchored(false)
    }

    @Test
    fun whenFlagOffThenTheNtpStackStaysTopDown() {
        ntpToggleAnimationFeature.self().setRawStoredState(State(enable = false))
        givenNtpInput()

        widget.tapChatTab()

        assertNtpAnchored(false)
    }

    private fun assertNtpAnchored(anchored: Boolean) {
        val container = root.findViewById<View>(R.id.newTabContainerLayout).layoutParams as LinearLayout.LayoutParams
        assertEquals(anchored, ntpStack.isStackedFromBottom)
        assertEquals(anchored, ntpScrollView.isFillViewport)
        assertEquals(if (anchored) 1f else 0f, container.weight)
        assertEquals(if (anchored) 0 else LinearLayout.LayoutParams.WRAP_CONTENT, container.height)
    }

    @Test
    fun whenTheCardReturnsFromTheComposerThenItsTopPlacementIsExactlyAsWhenFreshlyOpened() {
        givenNtpInput(withPositionChrome = true)
        drawFrame()
        val freshlyOpened = positionChrome()

        widget.tapChatTab()
        drawFrame()
        widget.tapSearchTab()
        drawFrame()

        assertEquals(freshlyOpened, positionChrome())
    }

    @Test
    fun whenBackAtTheTopThenCloseMorphsWithoutASlide() {
        givenNtpInput()
        drawFrame()

        testee.hideNativeInput()

        verify(animator, never()).animateCardSlide(any(), any(), any())
        verify(animator).animateExit(any(), any(), any(), any(), any(), any(), any())
    }

    @Test
    fun whenLeavingFromDuckAiThenLastUsedToggleIsSaved() {
        givenNtpInput()
        widget.tapChatTab()

        testee.hideNativeInput(animate = false, isNavigation = true)

        verify(delegate).saveLastUsedTogglePosition(true)
        assertFalse(testee.isNativeInputShown())
    }

    @Test
    fun whenReopenedAfterBackFromTheComposerThenCardOpensAtTheTop() {
        givenCardAtComposer()
        val closed = delegate
        testee.hideNativeInput()
        drawFrame()
        finishExitFromComposer()

        givenNtpInput(initialInputMode = InputMode.SEARCH)
        drawFrame()

        assertLeftAtTheTop(closed)
        assertCardAtTop()
    }

    @Test
    fun whenReopenedAfterNavigatingAwayFromTheComposerThenCardOpensAtTheTop() {
        givenCardAtComposer()
        val closed = delegate

        testee.hideNativeInput(animate = false, isNavigation = true)
        givenNtpInput(initialInputMode = InputMode.SEARCH)
        drawFrame()

        assertLeftAtTheTop(closed)
        assertCardAtTop()
    }

    @Test
    fun whenReopenedAfterSubmittingToDuckAiFromTheComposerThenCardOpensAtTheTop() {
        givenCardAtComposer()
        val closed = delegate

        widget.submitChat("hello")
        assertFalse(testee.isNativeInputShown())
        givenNtpInput(initialInputMode = InputMode.SEARCH)
        drawFrame()

        assertLeftAtTheTop(closed)
        assertCardAtTop()
    }

    @Test
    fun whenReopenedOnDuckAiAfterClosingFromTheComposerThenCardAppearsAtTheComposerAgain() {
        givenCardAtComposer()
        testee.hideNativeInput(animate = false)

        givenNtpInput(initialInputMode = InputMode.DUCK_AI)
        drawFrame()

        assertCardAtBottom()
        verify(animator, never()).init(any(), any(), any(), any(), any())
    }

    @Test
    fun whenTabGoesOffScreenAndBackThenInputStaysAtTheComposer() {
        givenCardAtComposer()

        testee.onTabVisibilityChanged(false)
        testee.onTabVisibilityChanged(true)
        drawFrame()

        assertTrue(testee.isNativeInputShown())
        assertCardAtBottom()
    }

    @Test
    fun whenDuckAiChatComposerTogglesThenItStaysAtTheBottom() {
        whenever(omnibar.viewMode).thenReturn(Omnibar.ViewMode.DuckAI)
        whenever(duckChat.isDuckChatUrl(any())).thenReturn(true)
        // A chat floats the overlays over the legacy app bar with a dimension the test resources lack.
        root.removeView(autoCompleteList)
        root.removeView(focusedView)
        // The Duck.ai header styling uses shadow colour APIs this Robolectric SDK lacks; the chat needs no omnibar card here.
        doReturn(null).whenever(omnibar).omnibarView
        givenNtpInput(url = "https://duck.ai/chat?chatID=existing")

        widget.tapSearchTab()
        widget.tapChatTab()
        drawFrame()

        assertCardAtBottom()
        verify(delegate, never()).setWidgetPosition(any())
        verify(animator, never()).animateCardSlide(any(), any(), any())
    }

    private fun givenCardAtComposer() {
        givenNtpInput()
        drawFrame()
        widget.tapChatTab()
        drawFrame()
        clearInvocations(animator)
    }

    private fun givenCardAtComposerOnAPage() {
        givenPageInput()
        drawFrame()
        widget.tapChatTab()
        drawFrame()
        clearInvocations(animator)
    }

    private fun assertClosedBackToThePage() {
        assertClosingInOneMotionIntoTheAddressBar()
        assertEquals(listOf("shown", "hidden"), newTabPageContentOverPage)
        assertFalse(root.findViewById<View>(R.id.includeNewBrowserTab).isVisible)
        assertTrue(root.findViewById<View>(R.id.browserLayout).isVisible)
    }

    private fun assertCardShown() {
        assertTrue(card().isVisible)
        assertEquals(1f, card().alpha)
    }

    private fun finishEnterMorph() {
        val onComplete = argumentCaptor<() -> Unit>()
        verify(animator).animateEnter(any(), any(), any(), any(), any(), any(), any(), onComplete.capture())
        onComplete.lastValue.invoke()
    }

    private class Travel(
        val pendingLift: () -> Float,
        val keyboard: () -> KeyboardMotion,
        val onStart: () -> Unit,
        val onComplete: () -> Unit,
    )

    private fun givenTapTravel(keyboardLift: Int = 640) {
        keyboardLiftStore.lift = keyboardLift
        storedToggle = CompletableDeferred(NativeInputState.ToggleSelection.DUCK_AI)
        whenever(animator.init(any(), any(), any(), any(), any())).thenReturn(Margins(0, 0))
        givenNtpInput(openedByUserTap = true)
        drawFrame()
    }

    private fun travel(): Travel {
        val pendingLift = argumentCaptor<() -> Float>()
        val keyboard = argumentCaptor<() -> KeyboardMotion>()
        val onStart = argumentCaptor<() -> Unit>()
        val onComplete = argumentCaptor<() -> Unit>()
        verify(animator).animateEnterToRest(
            any(),
            any(),
            any(),
            pendingLift.capture(),
            keyboard.capture(),
            onStart.capture(),
            any(),
            onComplete.capture(),
        )
        return Travel(pendingLift.lastValue, keyboard.lastValue, onStart.lastValue, onComplete.lastValue)
    }

    private fun assertClosingInOneMotionIntoTheAddressBar() {
        assertCardAtTop()
        assertTrue(testee.isNativeInputShown())
        verify(delegate).setWidgetPosition(false)
        verify(delegate).clearInputFocus()
        verify(animator, never()).animateCardSlide(any(), any(), any())
        verify(animator, never()).animateExit(any(), any(), any(), any(), any(), any(), any())
        verify(animator).animateExitFrom(any(), any(), any(), any(), any(), any(), any())
        assertEquals(0f, ntpScrollView.alpha)
    }

    private fun finishExitFromComposer() {
        val onComplete = argumentCaptor<() -> Unit>()
        verify(animator).animateExitFrom(any(), any(), any(), any(), any(), any(), onComplete.capture())
        onComplete.lastValue.invoke()
    }

    private fun assertLeftAtTheTop(closed: NativeInputWidget) {
        inOrder(closed) {
            verify(closed).setWidgetPosition(true)
            verify(closed).setWidgetPosition(false)
        }
    }

    private fun card(): View = widgetView.findViewById(R.id.inputModeWidgetCard)

    private fun givenOmnibarCard() {
        val omnibarView: OmnibarLayout = mock()
        val card: MaterialCardView = mock()
        whenever(card.width).thenReturn(200)
        whenever(card.height).thenReturn(40)
        whenever(omnibarView.context).thenReturn(activity)
        whenever(omnibarView.findViewById<View?>(R.id.omniBarContainerShadow)).thenReturn(card)
        whenever(omnibar.omnibarView).thenReturn(omnibarView)
    }

    /** What applyPositionChrome sets on the card, its row and the inline buttons. */
    private fun positionChrome(): List<Any> {
        val card = widgetView.findViewById<View>(R.id.inputModeWidgetCard)
        val row = card.parent as View
        val buttons = widgetView.findViewById<View>(R.id.inlineNavButtonsContainer)
        val cardParams = card.layoutParams as ViewGroup.MarginLayoutParams
        val buttonParams = buttons.layoutParams as LinearLayout.LayoutParams
        return listOf(
            listOf(row.paddingLeft, row.paddingTop, row.paddingRight, row.paddingBottom),
            listOf(cardParams.topMargin, cardParams.bottomMargin, cardParams.leftMargin, cardParams.rightMargin),
            listOf(buttonParams.gravity, buttonParams.topMargin, buttonParams.bottomMargin, buttonParams.marginStart, buttonParams.marginEnd),
        )
    }

    // Unit tests run without the design system's resources, so the keylines applyPositionChrome reads are stubbed.
    private fun chromeContext(): Context {
        val resources = spy(activity.resources)
        doReturn(KEYLINE_1_PX).whenever(resources).getDimensionPixelSize(com.duckduckgo.mobile.android.R.dimen.keyline_1)
        doReturn(KEYLINE_2_PX).whenever(resources).getDimensionPixelSize(com.duckduckgo.mobile.android.R.dimen.keyline_2)
        return object : ContextWrapper(activity) {
            override fun getResources(): Resources = resources
        }
    }

    private fun assertCardAtBottom() {
        assertEquals(Gravity.BOTTOM, (widgetView.layoutParams as CoordinatorLayout.LayoutParams).gravity)
    }

    private fun assertCardAtTop() {
        assertEquals(Gravity.TOP, (widgetView.layoutParams as CoordinatorLayout.LayoutParams).gravity)
    }

    private fun drawFrame() {
        shadowOf(Looper.getMainLooper()).idle()
        root.viewTreeObserver.dispatchOnPreDraw()
    }

    private fun givenNtpInput(
        initialInputMode: InputMode? = null,
        url: String? = null,
        withPositionChrome: Boolean = false,
        openedByUserTap: Boolean = false,
        previousSessionSelection: NativeInputState.ToggleSelection = NativeInputState.ToggleSelection.SEARCH,
    ) {
        delegate = mock()
        widget = ToggleWidget(activity, delegate, previousSessionSelection).apply { id = com.duckduckgo.duckchat.impl.R.id.inputModeWidget }
        val card = FrameLayout(activity).apply {
            id = R.id.inputModeWidgetCard
            addView(widget)
        }
        widgetView = if (withPositionChrome) {
            // The wrapper's row: the card beside the inline nav buttons, which applyPositionChrome places per position.
            val context = chromeContext()
            FrameLayout(context).apply {
                id = R.id.inputModeRoot
                addView(
                    LinearLayout(context).apply {
                        addView(card, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                        addView(
                            View(context).apply { id = R.id.inlineNavButtonsContainer },
                            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT),
                        )
                    },
                )
            }
        } else {
            FrameLayout(activity).apply {
                id = R.id.inputModeRoot
                addView(card)
            }
        }
        // The bar's buttons that the placement swaps, plus back; the tab switcher is a custom view left out here.
        navBar = FrameLayout(activity).apply {
            id = R.id.inputModeWidgetNavLayout
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, NAV_BAR_HEIGHT_PX)
            listOf(R.id.inputModeWidgetNavBack, R.id.inputModeWidgetNavChats, R.id.inputModeWidgetNavFire, R.id.inputModeWidgetNavMenu)
                .forEach { buttonId -> addView(View(activity).apply { id = buttonId }) }
            findViewById<View>(R.id.inputModeWidgetNavChats).visibility = View.GONE
        }
        val inflater: LayoutInflater = mock()
        whenever(inflater.inflate(any<Int>(), anyOrNull<ViewGroup>(), any<Boolean>())).thenReturn(widgetView)
        whenever(inflater.inflate(eq(R.layout.input_mode_widget_nav_bar), anyOrNull<ViewGroup>(), any<Boolean>())).thenReturn(navBar)
        testee.showNativeInput(
            tabId = "tab",
            layoutInflater = inflater,
            lifecycleOwner = lifecycleOwner,
            tabs = mock<LiveData<List<TabEntity>>>(),
            currentTabUrl = MutableStateFlow(url),
            callbacks = NativeInputCallbacks(
                onSearchTextChanged = {},
                onSearchSubmitted = {},
                showNewTabPageContentOverPage = { newTabPageContentOverPage += "shown" },
                hideNewTabPageContentOverPage = { newTabPageContentOverPage += "hidden" },
                onSystemBackClosedInput = { systemBacksClosingInput++ },
                onChatsPressed = { chatsPressed++ },
                onDuckAiChatSubmitted = { _, _, _, _, _, _, _, _ -> },
                onChatSuggestionSelected = {},
                onClearAutocomplete = {},
                onStopTapped = {},
            ),
            initialInputMode = initialInputMode,
            openedByUserTap = openedByUserTap,
        )
        shadowOf(Looper.getMainLooper()).idle()
    }

    private class FakeLifecycleOwner : LifecycleOwner {
        private val registry = LifecycleRegistry(this).apply { currentState = Lifecycle.State.RESUMED }
        override val lifecycle: Lifecycle get() = registry
    }

    private class ChatAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun onCreateViewHolder(
            parent: ViewGroup,
            viewType: Int,
        ): RecyclerView.ViewHolder = object : RecyclerView.ViewHolder(View(parent.context)) {}
        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) = Unit
        override fun getItemCount(): Int = 0
    }

    /** Follows the widget's contract: a tap reports animate = true, a selection made in code reports false. */
    private class ToggleWidget(
        context: Context,
        private val delegate: NativeInputWidget,
        private val previousSessionSelection: NativeInputState.ToggleSelection,
    ) : View(context), NativeInputWidget by delegate {
        override var onSearchSelected: ((animate: Boolean) -> Unit)? = null
        override var onChatSelected: ((animate: Boolean) -> Unit)? = null
        override var onVoiceChatClick: (() -> Unit)? = null
        override var text: String = ""
            set(value) {
                field = value
                onInputTextEmptyChanged?.invoke(value.isEmpty())
            }
        override var nextDuckAiEntryPoint: DuckChatEntryPoint = DuckChatEntryPoint.ADDRESS_BAR_PROMPT
        override var onBack: (() -> Unit)? = null
        private var chatTabSelected = false
        private var onChatSubmitted: ((String) -> Unit)? = null

        override fun bindInputEvents(
            onSearchTextChanged: (String) -> Unit,
            onSearchSubmitted: (String) -> Unit,
            onChatSubmitted: (String) -> Unit,
            onInputTextEmptyChanged: (isEmpty: Boolean) -> Unit,
        ) {
            this.onChatSubmitted = onChatSubmitted
            this.onInputTextEmptyChanged = onInputTextEmptyChanged
        }

        private var onInputTextEmptyChanged: ((Boolean) -> Unit)? = null

        fun typeText() {
            onInputTextEmptyChanged?.invoke(false)
        }

        fun clearText() {
            onInputTextEmptyChanged?.invoke(true)
        }

        fun submitChat(query: String) {
            onChatSubmitted?.invoke(query)
        }

        fun pressBack() {
            onBack?.invoke()
        }
        private var onShowSuggestions: ((RecyclerView.Adapter<*>) -> Unit)? = null

        override fun bindChatSuggestions(
            lifecycleOwner: LifecycleOwner,
            onChatSuggestionSelected: (String) -> Unit,
            onChatUrlSuggestionClicked: (AutoCompleteSuggestion) -> Unit,
            onSearchForQuerySubmitted: (String) -> Unit,
            onChatHistoryShortcutClicked: () -> Unit,
            onShowSuggestions: (RecyclerView.Adapter<*>) -> Unit,
            onClearSuggestions: (Boolean) -> Unit,
            onChatSuggestionDelete: (chatUrl: String) -> Unit,
        ) {
            this.onShowSuggestions = onShowSuggestions
        }

        fun showChatSuggestions(adapter: RecyclerView.Adapter<*>) {
            onShowSuggestions?.invoke(adapter)
        }

        fun tapChatTab() = select(chat = true, animate = true)

        fun tapSearchTab() = select(chat = false, animate = true)

        private var pickedInCode = false

        override fun beginEnterAnimationPreview(isBottom: Boolean, inputMode: NativeInputState.InputMode) {
            delegate.beginEnterAnimationPreview(isBottom, inputMode)
            if (!pickedInCode) select(chat = previousSessionSelection == NativeInputState.ToggleSelection.DUCK_AI, animate = false)
        }

        override fun selectChatTab() {
            pickedInCode = true
            select(chat = true, animate = false)
        }

        override fun selectSearchTab() {
            pickedInCode = true
            select(chat = false, animate = false)
        }

        private fun select(chat: Boolean, animate: Boolean) {
            if (chatTabSelected == chat) return
            chatTabSelected = chat
            if (chat) onChatSelected?.invoke(animate) else onSearchSelected?.invoke(animate)
        }

        override fun isChatTabSelected(): Boolean = chatTabSelected

        override fun asView(): View = this
    }

    private companion object {
        const val KEYLINE_1_PX = 11
        const val NAV_BAR_HEIGHT_PX = 120
        const val KEYLINE_2_PX = 22
    }
}
