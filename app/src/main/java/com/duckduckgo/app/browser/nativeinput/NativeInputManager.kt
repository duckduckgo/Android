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
import android.content.res.Configuration
import android.graphics.Outline
import android.graphics.PointF
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.SystemClock
import android.transition.ChangeBounds
import android.transition.Fade
import android.transition.TransitionManager
import android.transition.TransitionSet
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.MarginLayoutParams
import android.view.ViewOutlineProvider
import android.view.ViewTreeObserver
import android.webkit.ValueCallback
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsAnimationCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnAttach
import androidx.core.view.doOnPreDraw
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LiveData
import androidx.lifecycle.Observer
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.map
import androidx.recyclerview.widget.RecyclerView
import com.duckduckgo.app.browser.R
import com.duckduckgo.app.browser.newtab.FADE_IN_MS
import com.duckduckgo.app.browser.newtab.ViewFade
import com.duckduckgo.app.browser.omnibar.Omnibar
import com.duckduckgo.app.browser.omnibar.QueryUrlPredictor
import com.duckduckgo.app.pixels.AppPixelName
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.tabs.DuckChatLaunch
import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteSuggestion
import com.duckduckgo.browser.ui.tabs.TabSwitcherButton
import com.duckduckgo.common.ui.view.getColorFromAttr
import com.duckduckgo.common.ui.view.gone
import com.duckduckgo.common.ui.view.hideKeyboard
import com.duckduckgo.common.ui.view.show
import com.duckduckgo.common.ui.view.toPx
import com.duckduckgo.common.utils.ConflatedJob
import com.duckduckgo.common.utils.edgetoedge.EdgeToEdgeHandler
import com.duckduckgo.di.scopes.FragmentScope
import com.duckduckgo.duckchat.api.DuckAiFeatureState
import com.duckduckgo.duckchat.api.DuckChat
import com.duckduckgo.duckchat.api.DuckChatEntryPoint
import com.duckduckgo.duckchat.api.DuckChatInputModeState
import com.duckduckgo.duckchat.api.InputMode
import com.duckduckgo.duckchat.api.NativeInputEventListener
import com.duckduckgo.duckchat.api.nativeinput.NativeInputState
import com.duckduckgo.duckchat.api.nativeinput.NativeInputState.InteractionLock
import com.duckduckgo.duckchat.api.nativeinput.NewChatHintsRenderer
import com.duckduckgo.duckchat.api.toChatIdOrNull
import com.duckduckgo.duckchat.impl.ui.nativeinput.views.NativeInputWidget
import com.duckduckgo.duckchat.store.impl.DuckAiChatStore
import com.duckduckgo.navigation.api.GlobalActivityStarter
import com.duckduckgo.subscriptions.api.SubscriptionScreens.SubscriptionPurchase
import com.duckduckgo.voice.api.VoiceSearchAvailability
import com.google.android.material.card.MaterialCardView
import dev.zacsweers.metro.ContributesBinding
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import org.json.JSONArray
import javax.inject.Inject

class NativeInputCallbacks(
    val onSearchTextChanged: (String) -> Unit,
    val onSearchSubmitted: (String) -> Unit,
    /**
     * Shows the tab's New Tab Page content behind an input over a page, creating it if the tab never showed its New Tab
     * Page: an input hanging at the Duck.ai composer over a page shows what it would on the New Tab Page.
     */
    val showNewTabPageContentOverPage: () -> Unit = {},
    /** Undoes [showNewTabPageContentOverPage], leaving the page's New Tab Page layer as it was. */
    val hideNewTabPageContentOverPage: () -> Unit = {},
    /** A system back the input's field took from the keyboard closed the input, as the tab's own back handling would have. */
    val onSystemBackClosedInput: () -> Unit = {},
    val onDuckAiChatSubmitted: (
        query: String,
        modelId: String?,
        reasoningEffort: String?,
        selectedTool: String?,
        imagesJson: JSONArray?,
        filesJson: JSONArray?,
        selectionsJson: JSONArray?,
        pastedJson: JSONArray?,
    ) -> Unit,
    val onChatSuggestionSelected: (String) -> Unit,
    val duckAiEntryPointResolver: (DuckChatEntryPoint) -> DuckChatEntryPoint = { it },
    val onDuckAiQuerySubmitted: (query: String, entryPoint: DuckChatEntryPoint, voice: Boolean) -> Unit = { _, _, _ -> },
    /** User picked a model in the native picker (→ submitChangeModelAction). */
    val onChangeModelSubmitted: (modelId: String) -> Unit = {},
    /** User tapped "Start using weekly limit" on the usage card (→ submitStartUsingWeeklyLimitAction). */
    val onStartUsingWeeklyLimit: () -> Unit = {},
    /** A footer asked the page to open the default model setting (→ submitOpenSettingsAction on the Default AI Model picker). */
    val onDefaultModelSettingsRequested: () -> Unit = {},
    val onCustomizeResponsesClicked: () -> Unit = {},
    val onChatUrlSuggestionClicked: (AutoCompleteSuggestion) -> Unit = {},
    val onChatHistoryShortcutClicked: () -> Unit = {},
    val onChatSuggestionDelete: (chatUrl: String) -> Unit = {},
    val onClearAutocomplete: () -> Unit,
    val onStopTapped: () -> Unit,
    /** Input gained or lost focus (→ submitNativeInputFocused). */
    val onInputFocusChanged: (focused: Boolean) -> Unit = {},
    val onFireButtonPressed: () -> Unit = {},
    val onTabSwitcherPressed: () -> Unit = {},
    val onBrowserMenuPressed: () -> Unit = {},
    /** The nav bar's chats button, shown while the input stands in for a new Duck.ai chat ([InputNavBarActions.DUCK_AI]). */
    val onChatsPressed: () -> Unit = {},
    val onVoiceSearchPressed: (isChatTab: Boolean) -> Unit = {},
    val onCameraCaptureRequested: (ValueCallback<Array<Uri>>) -> Unit = {},
    val onFilePickerRequested: (ValueCallback<Array<Uri>>, List<String>) -> Unit = { _, _ -> },
    /**
     * Restore the autocomplete view state from the always-on cache the viewmodel keeps for
     * the omnibar's text. Returns true when the cache matched [forQuery] and was applied;
     * the caller uses the return value to decide whether to re-show the suggestions list.
     */
    val restoreOmnibarAutocomplete: (forQuery: String) -> Boolean = { _ -> false },
)

interface NativeInputManager {
    fun init(
        omnibar: Omnibar,
        rootView: ViewGroup,
        lifecycleOwner: LifecycleOwner,
    )

    /** True when the native input widget is currently attached (top or bottom omnibar). */
    fun isNativeInputShown(): Boolean

    /** True when the widget is shown with the chat tab selected. */
    fun isChatTabSelected(): Boolean

    /** True when the widget is shown and its text field has focus. */
    fun hasInputFocus(): Boolean

    /** Switches the widget already shown to [mode]. No-op when no widget is shown. */
    fun selectInputMode(mode: InputMode)

    fun showNativeInput(
        tabId: String,
        layoutInflater: LayoutInflater,
        lifecycleOwner: LifecycleOwner,
        tabs: LiveData<List<TabEntity>>,
        currentTabUrl: Flow<String?>,
        query: String = "",
        callbacks: NativeInputCallbacks,
        initialInputMode: InputMode? = null,
        launch: DuckChatLaunch = DuckChatLaunch.Open(),
        textSelection: String? = null,
        files: List<Uri> = emptyList(),
        openedByUserTap: Boolean = false,
    )

    /** Applies [launch] to the Duck.ai input already shown, which [showNativeInput] ignores. */
    fun applyLaunch(tabId: String, launch: DuckChatLaunch)

    fun hideNativeInput(animate: Boolean = true, isNavigation: Boolean = false): Boolean
    fun handleDuckAiVoiceResult(query: String)
    fun onKeyboardVisibilityChanged(isVisible: Boolean)
    fun setPickingImage(picking: Boolean)
    fun isPickingAttachment(): Boolean
    fun setText(text: String)

    /**
     * Re-fetches the omnibar chat-history suggestions from the source of truth, e.g. after a
     * single-chat delete has completed and the chat is actually gone from the store. No-op when
     * the native input isn't shown or the chat tab isn't selected.
     */
    fun refreshChatSuggestions()

    /** The user confirmed deleting a recent chat from the chat-autocomplete fire dialog. */
    fun onChatDeleteConfirmed()

    /** The user cancelled deleting a recent chat from the chat-autocomplete fire dialog. */
    fun onChatDeleteCancelled()

    /** Lock the input field (making it non-interactive + dimmed).*/
    fun setInteractionLock(lock: InteractionLock)

    /** Show pulse animation around the Duck.ai fire button. */
    fun setDuckAiFireButtonHighlighted(highlighted: Boolean)

    /** Hide/show the subscription-tier indicator in the Duck.ai header (hidden during the onboarding lock). */
    fun setDuckAiTierVisible(visible: Boolean)

    fun onKeyboardAnimationChanged(isAnimating: Boolean)
    fun onTabVisibilityChanged(isVisible: Boolean)
    fun requestTabInputFocus()

    /**
     * Gives the open browser input its focus and keyboard back once the fire dialog is gone after the Return-to hatch's
     * tab was burned. Removing that tab re-lays out the tab pager, which detaches and re-attaches this tab's page and
     * clears the field's focus while the dialog holds the window, so nothing brings the keyboard back on its own.
     */
    fun refocusInputAfterReturnHatchBurn()
}

@OptIn(ExperimentalCoroutinesApi::class)
@ContributesBinding(FragmentScope::class)
class RealNativeInputManager @Inject constructor(
    private val duckChat: DuckChat,
    private val animator: NativeInputAnimator,
    private val voiceSearchAvailability: VoiceSearchAvailability,
    private val globalActivityStarter: GlobalActivityStarter,
    private val queryUrlPredictor: QueryUrlPredictor,
    private val duckAiFeatureState: DuckAiFeatureState,
    private val duckChatInputModeState: DuckChatInputModeState,
    private val pixel: Pixel,
    private val nativeInputStateBugKillSwitch: NativeInputStateBugKillSwitch,
    private val nativeInputEventListener: NativeInputEventListener,
    private val edgeToEdgeHandler: EdgeToEdgeHandler,
    private val duckAiChatStore: DuckAiChatStore,
    private val newChatHintsRenderer: NewChatHintsRenderer,
    private val nativeInputRecalculateContentPaddingOnTabSwitchFeature: NativeInputRecalculateContentPaddingOnTabSwitchFeature,
    private val duckAiNtpToggleAnimationFeature: DuckAiNtpToggleAnimationFeature,
    private val keyboardLiftStore: KeyboardLiftStore,
) : NativeInputManager {
    private lateinit var omnibarController: NativeInputOmnibarController
    private lateinit var rootView: ViewGroup
    private lateinit var layoutCoordinator: NativeInputLayoutCoordinator
    private var isNativeChatInputEnabled: Boolean = false
    private var isNavBarFeatureEnabled: Boolean = false
    private var inputModeCapability: NativeInputState.InputMode = NativeInputState.InputMode.SEARCH_ONLY
    private var submittingVoicePrompt = false
    private var isExiting: Boolean = false
    private var isPickingImage: Boolean = false
    private var duckAiToolbarHidden: Boolean = false
    private var floatingSubmitContainer: View? = null
    private var widgetRoot: View? = null
    private var newChatHintsView: View? = null
    private var navBarRoot: View? = null
    private var navBarShown: Boolean? = null

    // The nav bar is shown once when the browser input opens empty, then latched off the first time the
    // user types. Latched stays off for the session — clearing text or toggling the keyboard won't bring it back.
    private var navBarInteractionLatched: Boolean = false
    private var isSettingTextInCode: Boolean = false

    // True when this input session opened with the inline buttons shown (search-only, empty).
    private var inlineNavButtonsShown: Boolean = false
    private var navBarHeightPx: Int = 0
    private var navBarIsBottom: Boolean = false
    private var navBarTabCountLiveData: LiveData<Int>? = null
    private var navBarTabCountObserver: Observer<Int>? = null
    private var lastCallbacks: NativeInputCallbacks? = null

    /** True while an enter morph from [attachWidget] still owns [NativeInputLayoutCoordinator]'s animating flag. */
    private var pendingEnterOwnsAnimating = false

    private var isNtpToggleAnimationEnabled = false
    private var bottomPlacementEnterInsertsNewline = false
    private var cardPlacement = InputCardPlacement.ADDRESS_BAR

    // Set while an input over a page shows the New Tab Page content behind it, so it is put back when that ends.
    private var showsNewTabPageContentOverPage = false
    private val cardPlacementChanges = MutableStateFlow(InputCardPlacementChange(InputCardPlacement.ADDRESS_BAR, animate = false))

    // A placement picked while the enter morph runs waits for it: the morph sizes the card from the omnibar at the top.
    private var cardPlacementAfterEnter: InputCardPlacement? = null
    private var pageHiddenForTravel: View? = null
    private var keyboardWait: (() -> Unit)? = null

    // True while the card stays hidden until the stored toggle position says whether it opens at the top or the bottom.
    private var isEnterHeldForPlacement = false
    private val openingPlacementJob = ConflatedJob()

    // The NTP top stroke is driven by hasFavorites, so we save its visibility on attach and restore it
    // on detach rather than re-showing unconditionally (which would show it with no favorites present).
    private var savedTopNtpStrokeVisibility: Int? = null
    private var deferredRootBackground: Drawable? = null

    private val tabVisibility = MutableStateFlow(false)
    private val inputFocusJob = ConflatedJob()
    private val inputFocusPending = MutableStateFlow(false)
    private var inputFocusUrlType = DuckAiChatUrlType.NotDuckAi

    override fun onTabVisibilityChanged(isVisible: Boolean) {
        if (tabVisibility.value == isVisible) return
        tabVisibility.value = isVisible
        if (!isVisible) {
            releaseInputFocus()
        } else if (isPickingImage && ::rootView.isInitialized) {
            // The keyboard coming back normally clears this; after a cancelled picker it may not, and a stale flag
            // stops later tab hides from releasing focus. Posted so this resume still sees the picker return.
            rootView.post { isPickingImage = false }
        }
    }

    override fun requestTabInputFocus() {
        inputFocusPending.value = true
    }

    override fun refocusInputAfterReturnHatchBurn() {
        if (!isNtpToggleAnimationEnabled || isExiting || omnibarController.isDuckAiMode()) return
        val widgetView = widgetRoot ?: return
        if (!widgetView.isAttachedToWindow) return
        widgetFrom(widgetView)?.focusInput(rootView.context as? Activity)
    }

    private fun releaseInputFocus() {
        consumeInputFocusRequest()
        if (isPickingImage || !::rootView.isInitialized || !omnibarController.isDuckAiMode()) return
        omnibarWidget()?.takeIf { it.hasInputFocus() }?.let { widget ->
            rootView.hideKeyboard()
            widget.clearInputFocus()
        }
    }

    private fun consumeInputFocusRequest(): Boolean = inputFocusPending.compareAndSet(true, false)

    private var cachedUrl: String? = null
    private var isOnNewDuckAiChat: Boolean = true

    private val interactionLockSource = MutableStateFlow(InteractionLock.Unlocked)
    private val duckAiFireButtonHighlightSource = MutableStateFlow(false)

    private fun widgetFrom(widgetView: View): NativeInputWidget? {
        return widgetView.findViewById<View?>(com.duckduckgo.duckchat.impl.R.id.inputModeWidget) as? NativeInputWidget
    }

    // The contextual sheet's widget shares the id and also lives under rootView, so look inside the omnibar wrapper only.
    private fun omnibarWidget(): NativeInputWidget? = rootView.findViewById<View?>(R.id.inputModeRoot)?.let(::widgetFrom)

    override fun init(
        omnibar: Omnibar,
        rootView: ViewGroup,
        lifecycleOwner: LifecycleOwner,
    ) {
        this.omnibarController = RealNativeInputOmnibarController(omnibar, rootView, nativeInputStateBugKillSwitch)
        this.rootView = rootView
        ViewTreeInputCardPlacement.set(rootView, cardPlacementChanges)
        rootView.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> rememberKeyboardLift() }
        this.layoutCoordinator = NativeInputLayoutCoordinator(
            rootView,
            this.omnibarController,
            recalculateContentPaddingOnTabSwitch = nativeInputRecalculateContentPaddingOnTabSwitchFeature.self().isEnabled(),
        )
        duckChat.observeNativeChatInputEnabled()
            .onEach { isEnabled ->
                val wasEnabled = isNativeChatInputEnabled
                isNativeChatInputEnabled = isEnabled
                // If the flag turns off while Duck.ai is showing the native widget, tear it down so
                // Duck.ai's own web input is the only input — otherwise the two overlap. Go through
                // hideNativeInput (not a bare removeWidget) so the omnibar overlay chrome that
                // showNativeInput set up — forceToTop, hidden content — is restored too.
                if (wasEnabled && !isEnabled && omnibarController.isDuckAiMode()) {
                    hideNativeInput(animate = false)
                }
            }
            .launchIn(lifecycleOwner.lifecycleScope)
        duckChatInputModeState.inputModeCapability
            .onEach {
                inputModeCapability = it
                // Rebuild the browser omnibar's widget on the next focus (rather than half-update in place),
                // since its two search layouts differ. An active Duck.ai input is unaffected, so just refresh
                // its nav bar.
                if (!omnibarController.isDuckAiMode()) {
                    hideNativeInput(animate = false)
                } else {
                    refreshNavBarVisibility()
                }
            }
            .launchIn(lifecycleOwner.lifecycleScope)
        duckChat.observeNativeInputNavBarEnabled()
            .onEach {
                isNavBarFeatureEnabled = it
                refreshNavBarVisibility()
            }
            .launchIn(lifecycleOwner.lifecycleScope)
        voiceSearchAvailability.observeVoiceSearchAvailability()
            .onEach { omnibarWidget()?.let { widget -> updateVoiceButtons(widget) } }
            .launchIn(lifecycleOwner.lifecycleScope)
    }

    override fun selectInputMode(mode: InputMode) {
        if (!::rootView.isInitialized) return
        val widget = omnibarWidget() ?: return
        when (mode) {
            InputMode.DUCK_AI -> widget.selectChatTab()
            InputMode.SEARCH -> widget.selectSearchTab()
        }
    }

    override fun isNativeInputShown(): Boolean {
        if (!::rootView.isInitialized) return false
        return widgetRoot != null ||
            rootView.findViewById<View?>(R.id.inputModeRoot) != null
    }

    override fun isChatTabSelected(): Boolean {
        if (!::rootView.isInitialized) return false
        val widget = omnibarWidget() ?: return false
        return widget.isChatTabSelected()
    }

    override fun hasInputFocus(): Boolean {
        if (!::rootView.isInitialized) return false
        return omnibarWidget()?.hasInputFocus() == true
    }

    override fun setPickingImage(picking: Boolean) {
        isPickingImage = picking
    }

    override fun isPickingAttachment(): Boolean = isPickingImage

    override fun setText(text: String) {
        if (!::rootView.isInitialized) return
        val widget = omnibarWidget() ?: return
        widget.text = text
    }

    override fun refreshChatSuggestions() {
        if (!::rootView.isInitialized) return
        val widget = omnibarWidget() ?: return
        widget.refreshChatSuggestions()
    }

    override fun onChatDeleteConfirmed() {
        if (!::rootView.isInitialized) return
        val widget = omnibarWidget() ?: return
        widget.onChatDeleteConfirmed()
    }

    override fun onChatDeleteCancelled() {
        if (!::rootView.isInitialized) return
        val widget = omnibarWidget() ?: return
        widget.onChatDeleteCancelled()
    }

    override fun handleDuckAiVoiceResult(query: String) {
        if (query.isBlank()) return
        val widget = omnibarWidget()
        if (widget != null) {
            widget.nextDuckAiEntryPoint = DuckChatEntryPoint.ADDRESS_BAR_PROMPT
            submittingVoicePrompt = true
            try {
                if (!widget.isChatTabSelected()) {
                    widget.selectChatTab()
                }
                widget.submitMessage(query)
            } finally {
                submittingVoicePrompt = false
                widget.nextDuckAiEntryPoint = DuckChatEntryPoint.ADDRESS_BAR_PROMPT
            }
        } else {
            duckChat.openDuckChatWithAutoPrompt(query, DuckChatEntryPoint.ADDRESS_BAR_PROMPT, voice = true)
        }
    }

    override fun hideNativeInput(animate: Boolean, isNavigation: Boolean): Boolean {
        if (!::rootView.isInitialized) return false

        val widgetView = rootView.findViewById<View?>(R.id.inputModeRoot)
            ?: return false
        keyboardWait?.invoke()
        if (isExiting && animate) return !omnibarController.isDuckAiMode()
        var exitFrom: PointF? = null
        if (animate && cardPlacement.isBottom && widgetView.isAttachedToWindow && omnibarController.isNewTabMode()) {
            exitFrom = layOutAtTheTopForExit(widgetView)
        } else if (animate && cardPlacement.isBottom) {
            // Back at the top first, so the close below is the same morph into the address bar as any other close.
            if (widgetView.isAttachedToWindow) {
                isExiting = true
                applyCardPlacement(widgetView, InputCardPlacement.ADDRESS_BAR, animate = true) {
                    isExiting = false
                    hideNativeInput(animate = true, isNavigation = isNavigation)
                }
                return !omnibarController.isDuckAiMode()
            }
            applyCardPlacement(widgetView, InputCardPlacement.ADDRESS_BAR, animate = false)
        }
        isExiting = true

        // Clear focus before hiding the IME. In SEARCH_ONLY mode the input field still holds focus
        // when the widget is dismissed, and a focused, attached EditText remains the IME target —
        // the window re-requests the keyboard after the hide. Dropping focus first removes the
        // target so the hide sticks. In SEARCH_AND_DUCK_AI the field has already lost focus, so
        // this is a no-op there.
        if (exitFrom != null && isImeVisible()) {
            (rootView.context as? Activity)?.window?.let { WindowCompat.getInsetsController(it, rootView).hide(WindowInsetsCompat.Type.ime()) }
        }
        widgetFrom(widgetView)?.clearInputFocus()

        if (isNavigation) {
            widgetFrom(widgetView)?.let { widget ->
                widget.saveLastUsedTogglePosition(isChat = widget.isChatTabSelected())
            }
        }

        rootView.findViewById<View?>(R.id.autoCompleteSuggestionsList)?.gone()
        rootView.findViewById<View?>(R.id.focusedView)?.gone()

        // Reveal the browser behind the closing widget so the exit animation plays over the
        // live page instead of the NTP background that showNtp swapped in.
        if (omnibarController.isBrowserMode()) {
            hideNtp()
        }

        // Roll the autocomplete cache back to the omnibar's text so in-widget typing is
        // dismissed. Skip on navigation paths: submit/voice-result/etc. leave the cache to
        // follow the destination, not the pre-submit omnibar state.
        if (!isNavigation) {
            lastCallbacks?.restoreOmnibarAutocomplete?.invoke(omnibarController.getText())
        }

        // Bottom omnibar: slide the nav bar out with the close (visual-only — exit owns reflow /
        // isWidgetAnimating, so no begin/endNavBarSlide). Top omnibar: leave the bar in place for
        // the exit morph so the card morphs back to the omnibar while the buttons stay put
        // (removed with the widget in removeWidget) — sliding it would steal that animation.
        if (navBarShown == true && navBarIsBottom) {
            slideNavBarOutWithClose(animate = animate)
        }

        // When the inline buttons are showing, closing should not "slide".
        // If the card is full-width, it morphs back to the omnibar.
        if (!animate || (inlineNavButtonsShown && !navBarInteractionLatched)) {
            animator.cancelAnimation()
            // Match animated exit: suspend LayoutTransition before resetting offsets so CHANGING
            // can't leave a leftover NTP gap (e.g. live switch to Search-only while UTI is open on
            // bottom omnibar with a nav-bar top inset).
            layoutCoordinator.suspendContentReflow()
            layoutCoordinator.updateNavBarInset(0)
            layoutCoordinator.resetContentOffsetToBase()
            finishHide(widgetView)
            return !omnibarController.isDuckAiMode()
        }

        val card = widgetView.findViewById<View?>(R.id.inputModeWidgetCard)
        val omnibarCard = omnibarController.getCardView()

        val isBottom = widgetFrom(widgetView)?.isWidgetBottom() ?: false
        // The root keeps its height until removeWidget, so its opaque background would mask the content
        // the exit has already reflowed back up, leaving it cut until the fade ends.
        val rootBackground = widgetView.background
        widgetView.background = null
        if (!omnibarController.isDuckAiMode() && card != null && omnibarCard != null && omnibarCard.width > 0) {
            layoutCoordinator.setWidgetAnimating(true)
            // Bottom: nav bar may already be sliding out on its own timeline. Top: bar stays put —
            // this exit only morphs the input card back to the omnibar. Suspend the content-reflow
            // transition so the per-frame content offset driven by onWidgetAnimationFrame is instant;
            // otherwise it animates on the transition's own clock and the reset-to-base races, leaving
            // stale top padding.
            layoutCoordinator.suspendContentReflow()
            widgetFrom(widgetView)?.setFooterSuppressed(true)
            val onUpdate = { _: Float -> layoutCoordinator.onWidgetAnimationFrame(card) }
            val onCancel = {
                if (rootView.findViewById<View?>(R.id.inputModeRoot) === widgetView) {
                    isExiting = false
                    widgetView.background = rootBackground
                    widgetFrom(widgetView)?.setFooterSuppressed(false)
                    layoutCoordinator.setWidgetAnimating(false)
                    layoutCoordinator.resumeContentReflow()
                    showPageHiddenForTravel(fade = false)
                }
            }
            val onComplete = {
                // Reset content under the still-suspended reflow and keep isWidgetAnimating true
                // until removeWidget calls onWidgetRemoved: clearing the animating flag here lets layout
                // listeners re-apply the exit-end inset during the fade and race that reset,
                // which is what left intermittent leftover space under the omnibar.
                layoutCoordinator.resetContentOffsetToBase()
                showPageHiddenForTravel(fade = true)
                onHide(widgetView)
            }
            if (exitFrom != null) {
                animator.animateExitFrom(card, widgetView, omnibarCard, exitFrom, onUpdate, onCancel, onComplete)
            } else {
                animator.animateExit(card, widgetView, omnibarCard, isBottom, onUpdate, onCancel, onComplete)
            }
        } else {
            onHide(widgetView)
        }

        return !omnibarController.isDuckAiMode()
    }

    private fun onHide(widgetView: View) {
        if (rootView.findViewById<View?>(R.id.inputModeRoot) !== widgetView) return
        omnibarController.restore()
        omnibarController.show()

        val widgetCard = widgetView.findViewById<View?>(R.id.inputModeWidgetCard)
        if (widgetCard != null) {
            (widgetCard as? MaterialCardView)?.cardElevation = 0f
            widgetCard.animate()
                .alpha(0f)
                .setDuration(FADE_OUT_DURATION_MS)
                .withEndAction {
                    widgetCard.alpha = 1f
                    finishHide(widgetView)
                }
                .start()
        } else {
            finishHide(widgetView)
        }
    }

    private fun finishHide(widgetView: View) {
        if (rootView.findViewById<View?>(R.id.inputModeRoot) !== widgetView) return
        removeWidget()
        omnibarController.restore()
        omnibarController.show()
    }

    override fun onKeyboardVisibilityChanged(isVisible: Boolean) {
        if (!::rootView.isInitialized) return
        if (isExiting) return
        val widget = omnibarWidget() ?: return
        val widgetRoot = widgetRoot

        if (omnibarController.isDuckAiMode()) {
            widget.setToggleVisible(isVisible)
        }

        if (isVisible) {
            isPickingImage = false
            onKeyboardShown(widgetRoot)
        } else {
            onKeyboardHidden(widget)
        }
        // Nav bar visibility is decoupled from the keyboard: it's decided at open (empty → shown) and only
        // hidden on the first keystroke. Toggling the keyboard neither shows nor hides it.
    }

    private fun onKeyboardShown(widgetRoot: View?) {
        if (omnibarController.isSplitMode()) return
        if (omnibarController.isDuckAiMode()) {
            if (isLandscape()) {
                omnibarController.hide()
                duckAiToolbarHidden = true
            }
            return
        }
        omnibarController.hide()
        widgetRoot?.translationZ = 0f
    }

    private fun onKeyboardHidden(widget: NativeInputWidget) {
        if (widget.isModelMenuVisible) return
        if (isPickingImage) return
        if (omnibarController.isDuckAiMode()) {
            if (duckAiToolbarHidden) {
                omnibarController.show()
                omnibarController.hideBackground()
                duckAiToolbarHidden = false
            }
            if (!isExternalKeyboardConnected()) {
                updateWidgetFocus(widget)
            }
        }
    }

    private fun isExternalKeyboardConnected(): Boolean =
        rootView.resources.configuration.keyboard != Configuration.KEYBOARD_NOKEYS

    private fun isLandscape(): Boolean =
        rootView.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    private fun updateWidgetFocus(widget: NativeInputWidget) {
        val focusedView = rootView.findFocus()
        val focusWithinWidget = focusedView != null && isDescendantOf(widget.asView(), focusedView)
        if (widget.hasInputFocus() || !focusWithinWidget) {
            widget.clearInputFocus()
        } else {
            widget.requestInputFocus()
        }
    }

    private fun isDescendantOf(
        ancestor: View,
        view: View,
    ): Boolean {
        var current: View? = view
        while (current != null) {
            if (current === ancestor) return true
            current = current.parent as? View
        }
        return false
    }

    override fun showNativeInput(
        tabId: String,
        layoutInflater: LayoutInflater,
        lifecycleOwner: LifecycleOwner,
        tabs: LiveData<List<TabEntity>>,
        currentTabUrl: Flow<String?>,
        query: String,
        callbacks: NativeInputCallbacks,
        initialInputMode: InputMode?,
        launch: DuckChatLaunch,
        textSelection: String?,
        files: List<Uri>,
        openedByUserTap: Boolean,
    ) {
        if (!::rootView.isInitialized) return

        // When native chat input is disabled, Duck.ai renders its own web input — don't overlay
        // the native widget. Remove any widget left over from a previous (non-Duck.ai) state.
        if (omnibarController.isDuckAiMode() && !isNativeChatInputEnabled) {
            removeWidget()
            return
        }

        if (omnibarController.isDuckAiMode() && omnibarWidget() != null) return

        animator.cancelAnimation()
        isExiting = false
        if (omnibarController.isDuckAiMode()) {
            omnibarController.forceToTop()
        }
        removeWidget()
        // Assign after removeWidget — removeWidget clears lastCallbacks to drop references
        // to the previous widget's closures.
        lastCallbacks = callbacks
        isNtpToggleAnimationEnabled = duckAiNtpToggleAnimationFeature.self().isEnabled()
        bottomPlacementEnterInsertsNewline = isNtpToggleAnimationEnabled && duckAiNtpToggleAnimationFeature.enterInsertsNewline().isEnabled()
        if (omnibarController.isDuckAiMode()) {
            omnibarController.show()
            omnibarController.hideBackground()
        }
        val isBottom = omnibarController.isDuckAiMode() || omnibarController.isOmnibarBottom()
        val widgetView = createWidgetView(layoutInflater, isBottom)
        val prefillText = query.ifEmpty { omnibarController.getText() }
        // The nav bar is a first-focus affordance for the empty browser input. It belongs to browser input
        // only (Duck.ai / contextual never show it), is gated behind the nativeInputNavBar flag and the
        // Search & Duck.ai mode, and is only created when the field opens empty or over a page ([opensWithNavBar]).
        // Fresh session, so the interaction latch resets.
        navBarInteractionLatched = false
        val createNavBar = shouldCreateNavBar(isNavBarFeatureEnabled, omnibarController.isDuckAiMode(), inputModeCapability) &&
            opensWithNavBar(
                openedEmpty = prefillText.isEmpty(),
                isOverPage = omnibarController.isBrowserMode(),
                isTopAddressBar = !omnibarController.isOmnibarBottom() && !omnibarController.isSplitMode(),
                isNtpToggleAnimationEnabled = isNtpToggleAnimationEnabled,
            )
        val navBarView = if (createNavBar) createNavBarView(layoutInflater) else null
        // Inline Fire/Tabs/Menu buttons are the search-only counterpart to the nav-bar strip: shown when
        // the browser input opens empty in search-only mode.
        val showInlineNavButtons = shouldShowInlineNavButtons(
            isDuckAiMode = omnibarController.isDuckAiMode(),
            inputMode = inputModeCapability,
            openedEmpty = prefillText.isEmpty(),
            interactionLatched = false,
        )
        inlineNavButtonsShown = showInlineNavButtons
        bindWidget(widgetView, lifecycleOwner, tabs, currentTabUrl, callbacks, isBottom, showInlineNavButtons)
        if (navBarView != null) bindNavBar(navBarView, widgetView, lifecycleOwner, tabs, callbacks)
        if (!omnibarController.isDuckAiMode() && prefillText.isNotEmpty()) {
            // Restore the cache before setting text — triggerAutocomplete preserves the
            // current searchResults, so a stale cache (post-submit reset, or overwritten by
            // a previous in-widget query) would otherwise flash the list empty.
            val cacheRestored = callbacks.restoreOmnibarAutocomplete(prefillText)
            widgetFrom(widgetView)?.apply {
                setTextInCode(this, prefillText)
                selectAllText()
            }
            // hideNativeInput hid the list directly without touching autoCompleteViewState,
            // so renderIfChanged skips re-showing on reopen. Surface it manually when the
            // cache is for the current prefill; otherwise leave it hidden so a different
            // query's stale items don't flash.
            if (cacheRestored) {
                rootView.findViewById<RecyclerView?>(R.id.autoCompleteSuggestionsList)?.let { list ->
                    if ((list.adapter?.itemCount ?: 0) > 0) {
                        list.show()
                    }
                }
            }
        }
        bindUrlCaching(widgetView)
        bindCardPlacement(widgetView)
        val isNewTab = query.isEmpty() && omnibarController.getText().isEmpty()
        attachWidget(
            widgetView,
            navBarView,
            isBottom,
            tabId,
            launch,
            textSelection,
            files,
            opensOnDuckAi = opensOnDuckAi(initialInputMode, isNewTab),
            openedByUserTap = openedByUserTap,
            lifecycleOwner = lifecycleOwner,
        )
        // Bottom omnibar: slide the nav bar in with open. Top omnibar: snap the bar so the enter
        // morph can run from the omnibar while the buttons appear without animating — a concurrent
        // top slide fights that morph (and was only needed for bottom chrome).
        applyNavBarVisibility(
            show = navBarShouldBeVisible(),
            animate = isBottom,
            // Enter morph (when started) owns isWidgetAnimating until it completes; clearing it when
            // an open slide finishes first would re-enable layout listeners mid-enter.
            clearAnimatingOnComplete = !pendingEnterOwnsAnimating,
            // Never ride the widget during open — bottom never does; top must stay planted for morph.
            moveWidgetWithBar = false,
        )
        syncBackArrowToNavBar()
        if (omnibarController.isDuckAiMode()) {
            // Image generation and shared attachments focus the input themselves; arming on attach would let the
            // non-new-chat path close that keyboard again.
            bindTabInputFocus(
                widgetView,
                lifecycleOwner,
                currentTabUrl,
                armOnAttach = launch !is DuckChatLaunch.ImageGeneration && textSelection == null && files.isEmpty(),
            )
        }
        lifecycleOwner.lifecycleScope.launch {
            if (currentTabUrl.firstOrNull()?.toUri()?.isDuckAiSettingsUrl(duckChat) == true) {
                widgetView.gone()
            } else if (widgetRoot === widgetView && omnibarController.isDuckAiMode()) {
                val cardContext = widgetView.findViewById<View?>(R.id.inputModeWidgetCard)?.context ?: return@launch
                val hints = newChatHintsRenderer.create(cardContext, tabId)
                if (hints != null && widgetRoot === widgetView && !isExiting) {
                    layoutCoordinator.configureNewChatHints(widgetView, hints)
                    rootView.addView(hints)
                    newChatHintsView = hints
                }
            }
        }
        applyInitialTabSelection(widgetView, isNewTab, initialInputMode)
        if (omnibarController.isDuckAiMode()) {
            widgetFrom(widgetView)?.setToggleVisible(false)
        } else {
            showNtp()
        }
        val landscape = rootView.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        nativeInputEventListener.onNativeInputShown(landscape = landscape)
    }

    private fun bindTabInputFocus(
        widgetView: View,
        lifecycleOwner: LifecycleOwner,
        currentTabUrl: Flow<String?>,
        armOnAttach: Boolean,
    ) {
        widgetView.doOnAttach {
            if (widgetRoot !== widgetView) return@doOnAttach
            if (armOnAttach && tabVisibility.value) requestTabInputFocus()
            var previousUrl: String? = null
            var previousUrlType: DuckAiChatUrlType? = null
            inputFocusJob += combine(
                currentTabUrl.onEach { url ->
                    val urlType = classifyDuckAiChatUrl(url, duckChat)
                    inputFocusUrlType = urlType
                    val isFirstUrl = previousUrlType == null
                    if (armOnAttach || !isFirstUrl) {
                        when (urlType) {
                            DuckAiChatUrlType.NewChat -> when (previousUrlType) {
                                DuckAiChatUrlType.ExistingChat, DuckAiChatUrlType.NotDuckAi -> inputFocusPending.value = true
                                DuckAiChatUrlType.PromptInProgress -> consumeInputFocusRequest()
                                else -> Unit
                            }
                            DuckAiChatUrlType.ExistingChat -> {
                                if (tabVisibility.value &&
                                    (previousUrlType != urlType || extractDuckAiChatId(previousUrl) != extractDuckAiChatId(url))
                                ) {
                                    inputFocusPending.value = true
                                }
                            }
                            DuckAiChatUrlType.PromptInProgress, DuckAiChatUrlType.OtherDuckAiPage -> {
                                if (tabVisibility.value && previousUrl != url) inputFocusPending.value = true
                            }
                            DuckAiChatUrlType.NotDuckAi -> consumeInputFocusRequest()
                        }
                    }
                    previousUrl = url
                    previousUrlType = urlType
                },
                inputFocusPending,
                tabVisibility,
                inputViewReady(widgetView),
            ) { url, pending, tabVisible, viewState ->
                url to (pending && tabVisible && viewState.isReady)
            }.onEach { (url, ready) ->
                if (!ready || url.isNullOrBlank()) return@onEach
                widgetView.post {
                    if (
                        widgetRoot !== widgetView || !tabVisibility.value || !widgetView.isShown ||
                        !widgetView.hasWindowFocus() || !omnibarController.isDuckAiMode()
                    ) {
                        return@post
                    }
                    val widget = widgetFrom(widgetView) ?: return@post
                    val urlType = inputFocusUrlType
                    if (urlType == DuckAiChatUrlType.NotDuckAi) return@post
                    if (urlType != DuckAiChatUrlType.NewChat) {
                        if (!consumeInputFocusRequest()) return@post
                        rootView.hideKeyboard()
                        widget.clearInputFocus()
                        rootView.findViewById<View>(R.id.focusDummy)?.requestFocus()
                        return@post
                    }
                    if (!canAutoFocus(widget)) return@post
                    if (!consumeInputFocusRequest()) return@post
                    if (widget.hasInputFocus() && isImeVisible()) return@post
                    if (isExternalKeyboardConnected()) {
                        widget.requestInputFocus()
                    } else {
                        widget.focusInput(rootView.context as? Activity)
                    }
                }
            }.launchIn(lifecycleOwner.lifecycleScope)
        }
    }

    // canAutoFocus is part of the state so a request that bailed (keyboard up, other input focused) is
    // retried once that clears, while unchanged layout passes stay deduplicated. It is only computed while a
    // request is pending, since it would otherwise run on every layout pass.
    private data class InputViewState(val isReady: Boolean, val canAutoFocus: Boolean)

    private fun inputViewReady(view: View): Flow<InputViewState> = callbackFlow {
        var observer: ViewTreeObserver? = null
        fun publish() {
            val widget = widgetFrom(view)
            trySend(
                InputViewState(
                    isReady = view.isAttachedToWindow && view.isShown && view.hasWindowFocus(),
                    canAutoFocus = inputFocusPending.value && widget != null && canAutoFocus(widget),
                ),
            )
        }
        val focusListener = ViewTreeObserver.OnWindowFocusChangeListener { publish() }
        val inputFocusListener = ViewTreeObserver.OnGlobalFocusChangeListener { _, newFocus ->
            val widget = widgetFrom(view)
            if (
                newFocus != null && widgetRoot === view && tabVisibility.value && view.isShown && view.hasWindowFocus() &&
                widget != null && inputFocusUrlType == DuckAiChatUrlType.NewChat && hasConflictingInputFocus(widget)
            ) {
                consumeInputFocusRequest()
            }
            publish()
        }
        val layoutListener = ViewTreeObserver.OnGlobalLayoutListener { publish() }
        fun unbind() {
            observer?.takeIf { it.isAlive }?.let {
                it.removeOnWindowFocusChangeListener(focusListener)
                it.removeOnGlobalFocusChangeListener(inputFocusListener)
                it.removeOnGlobalLayoutListener(layoutListener)
            }
            observer = null
        }
        fun bind() {
            unbind()
            observer = view.viewTreeObserver.also {
                it.addOnWindowFocusChangeListener(focusListener)
                it.addOnGlobalFocusChangeListener(inputFocusListener)
                it.addOnGlobalLayoutListener(layoutListener)
            }
            publish()
        }
        val attachListener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = bind()
            override fun onViewDetachedFromWindow(v: View) {
                unbind()
                trySend(InputViewState(isReady = false, canAutoFocus = false))
            }
        }
        view.addOnAttachStateChangeListener(attachListener)
        if (view.isAttachedToWindow) bind() else trySend(InputViewState(isReady = false, canAutoFocus = false))
        awaitClose {
            view.removeOnAttachStateChangeListener(attachListener)
            unbind()
        }
    }.distinctUntilChanged()

    private fun canAutoFocus(widget: NativeInputWidget): Boolean =
        !hasConflictingInputFocus(widget) && (widget.hasInputFocus() || !isImeVisible())

    private fun isImeVisible(): Boolean =
        ViewCompat.getRootWindowInsets(rootView)?.isVisible(WindowInsetsCompat.Type.ime()) == true

    private fun hasConflictingInputFocus(widget: NativeInputWidget): Boolean {
        if (widget.hasInputFocus()) return false
        val focused = rootView.rootView.findFocus() ?: return false
        return focused.onCheckIsTextEditor()
    }

    private fun bindSearchCallbacks(
        widgetView: View,
        callbacks: NativeInputCallbacks,
    ) {
        val widget = widgetFrom(widgetView) ?: return
        widget.duckAiEntryPointResolver = callbacks.duckAiEntryPointResolver
        val onSearchTextChanged: (String) -> Unit = { text ->
            if (omnibarController.isDuckAiMode() && text.isBlank()) {
                callbacks.onClearAutocomplete()
            } else {
                callbacks.onSearchTextChanged(text)
            }
        }
        widget.bindInputEvents(
            onSearchTextChanged = onSearchTextChanged,
            // Fires on every keystroke regardless of the selected tab (search text routes to
            // onSearchTextChanged, chat text to onChatTextChanged), so this is the tab-agnostic signal
            // that latches the nav bar off on the user's first input.
            onInputTextEmptyChanged = ::onInputTextEmptyChanged,
            onSearchSubmitted = { query ->
                consumeInputFocusRequest()
                nativeInputEventListener.onSearchSubmitted(query)
                hideNativeInput(isNavigation = true)
                callbacks.onSearchSubmitted(query)
            },
            onChatSubmitted = { query ->
                consumeInputFocusRequest()
                if (omnibarController.isDuckAiMode()) {
                    // Already in a Duck.ai chat — every submission, URL or not, is a chat prompt
                    // that reaches the Duck.ai webview.
                    widget.saveLastUsedTogglePosition(isChat = true)
                    val imagesJson = widget.getImageAttachmentsJson()
                    val filesJson = widget.getFileAttachmentsJson()
                    val selectionsJson = widget.getTextSelectionsJson()
                    val pastedJson = widget.getPastedTextsJson()
                    widget.text = ""
                    widget.clearAttachments()
                    callbacks.onDuckAiChatSubmitted(
                        query,
                        widget.getSelectedModelId(),
                        widget.getResolvedReasoningEffort(),
                        widget.getSelectedTool(),
                        imagesJson,
                        filesJson,
                        selectionsJson,
                        pastedJson,
                    )
                    widget.clearSelectedTool()
                    widget.onPromptSubmitted()
                    nativeInputEventListener.onChatPromptSubmitted()
                } else if (queryUrlPredictor.isUrl(query)) {
                    // Not in a Duck.ai chat (e.g. on the NTP with the Duck.ai toggle selected): a
                    // URL is an address, so navigate to it exactly like Search mode rather than
                    // opening the Duck.ai contextual sheet.
                    hideNativeInput(isNavigation = true)
                    callbacks.onSearchSubmitted(query)
                } else {
                    widget.saveLastUsedTogglePosition(isChat = true)
                    widget.storePendingPrompt(query)
                    // Before the widget is removed below, so the footer can attribute the prompt to the card that was up.
                    widget.onPromptSubmitted()
                    animator.cancelAnimation()
                    rootView.findViewById<View?>(R.id.autoCompleteSuggestionsList)?.gone()
                    rootView.findViewById<View?>(R.id.focusedView)?.gone()
                    isExiting = true
                    omnibarController.restore()
                    omnibarController.show()
                    removeWidget()
                    // Only tear down the NTP layer if we were over the browser. Under fullscreen
                    // mode the host opens the chat in a new tab (or reuses the NTP tab); under
                    // legacy mode the URL is intercepted by SpecialUrlDetector and opens an
                    // overlay fragment without webview navigation. Either way the underlying
                    // view must stay visible while we hand off.
                    if (omnibarController.isBrowserMode()) {
                        hideNtp()
                    }
                    isExiting = false
                    nativeInputEventListener.onChatPromptSubmitted()
                    val entryPoint = widget.nextDuckAiEntryPoint
                    widget.nextDuckAiEntryPoint = DuckChatEntryPoint.ADDRESS_BAR_PROMPT
                    callbacks.onDuckAiQuerySubmitted(query, entryPoint, submittingVoicePrompt)
                }
            },
        )
        widget.onChangeModelSubmitted = { modelId -> callbacks.onChangeModelSubmitted(modelId) }
        widget.onStartUsingWeeklyLimit = { callbacks.onStartUsingWeeklyLimit() }
        widget.onDefaultModelSettingsRequested = { callbacks.onDefaultModelSettingsRequested() }
        widget.onBack = {
            hideNativeInput()
        }
        val previousOnChatSelected = widget.onChatSelected
        widget.onChatSelected = { animate ->
            callbacks.onClearAutocomplete()
            previousOnChatSelected?.invoke(animate)
        }
        // Clearing the field must not dismiss the focused view: onClearAutocomplete re-triggers
        // autocomplete with hasFocus=false and hides the focused view, so on a browser tab it would
        // wipe the favourites the empty+focused state should show. The clear's own text change already
        // re-renders the correct empty state (favourites), so no extra handling is needed here.
    }

    /**
     * Follows the Search/Duck.ai toggle with the card ([inputCardPlacement]). A tap slides the card across; a selection
     * made in code (the default toggle position, an input mode target) places it without animating.
     */
    private fun bindCardPlacement(widgetView: View) {
        if (omnibarController.isDuckAiMode()) return
        val widget = widgetFrom(widgetView) ?: return
        // Placed before the rest of the chain runs, so the chat suggestions it shows already see the new placement.
        val previousOnSearchSelected = widget.onSearchSelected
        widget.onSearchSelected = { animate ->
            placeCard(widgetView, isDuckAiSelected = false, animate = animate)
            previousOnSearchSelected?.invoke(animate)
        }
        val previousOnChatSelected = widget.onChatSelected
        widget.onChatSelected = { animate ->
            placeCard(widgetView, isDuckAiSelected = true, animate = animate)
            previousOnChatSelected?.invoke(animate)
        }
    }

    private fun placeCard(widgetView: View, isDuckAiSelected: Boolean, animate: Boolean) {
        if (widgetRoot !== widgetView || isExiting) return
        val placement = cardPlacementFor(isDuckAiSelected)
        if (pendingEnterOwnsAnimating || isEnterHeldForPlacement) {
            cardPlacementAfterEnter = placement
            return
        }
        cardPlacementAfterEnter = null
        if (placement != cardPlacement) applyCardPlacement(widgetView, placement, animate)
    }

    private fun cardPlacementFor(isDuckAiSelected: Boolean): InputCardPlacement = inputCardPlacement(
        isFeatureEnabled = isNtpToggleAnimationEnabled,
        isTopAddressBar = !omnibarController.isOmnibarBottom() && !omnibarController.isSplitMode(),
        // On the New Tab Page, or over a page, where the input shows the New Tab Page too; a Duck.ai chat's input is its
        // own composer.
        isOverNewTabPage = omnibarController.isNewTabMode() || omnibarController.isBrowserMode(),
        inputMode = inputModeCapability,
        isDuckAiSelected = isDuckAiSelected,
    )

    private fun pendingCardPlacement(): InputCardPlacement = cardPlacementAfterEnter ?: cardPlacement

    /**
     * Whether the input opens on Duck.ai, mirroring [applyInitialTabSelection]: null when the widget will apply the
     * stored default toggle position, which only the stored setting can tell.
     */
    private fun opensOnDuckAi(initialInputMode: InputMode?, isNewTab: Boolean): Boolean? = when (initialInputMode) {
        InputMode.DUCK_AI -> true
        InputMode.SEARCH -> false
        null -> if (omnibarController.isDuckAiMode() || !isNewTab) false else null
    }

    /**
     * Opens the card where its opening toggle puts it. At the top it morphs out of the address bar. At the composer it
     * appears there once the keyboard has settled when the code opened it; when the user tapped the address bar, the bar
     * grows into the card on its way down to its place above the keyboard, in one movement.
     */
    private fun beginEnter(
        widgetView: View,
        isBottom: Boolean,
        opensOnDuckAi: Boolean?,
        openedByUserTap: Boolean,
        lifecycleOwner: LifecycleOwner,
    ) {
        val canOpenAtComposer = cardPlacementFor(isDuckAiSelected = true) == InputCardPlacement.DUCK_AI_COMPOSER
        when {
            !canOpenAtComposer || opensOnDuckAi == false -> {
                if (omnibarController.isBrowserMode() && opensOnDuckAi == false) widgetFrom(widgetView)?.selectSearchTab()
                startEnter(widgetView, isBottom)
            }
            opensOnDuckAi == true -> openAtComposer(widgetView)
            else -> holdEnterUntilToggleKnown(widgetView, isBottom, openedByUserTap, lifecycleOwner)
        }
    }

    private fun startEnter(widgetView: View, isBottom: Boolean) {
        val enterStarted = startEnterAnimation(widgetView, isBottom)
        if (!enterStarted) {
            animator.applyLayoutTransitions(widgetView, isBottom)
            onEnterComplete(widgetView)
        }
        // Stash so showNativeInput can avoid clearing isWidgetAnimating when the open slide
        // finishes before the enter morph.
        pendingEnterOwnsAnimating = enterStarted
    }

    private fun openAtComposer(widgetView: View) {
        applyCardPlacement(widgetView, InputCardPlacement.DUCK_AI_COMPOSER, animate = false)
        animator.applyLayoutTransitions(widgetView, true)
        hideUntilKeyboardSettles(widgetView)
        onEnterComplete(widgetView)
    }

    private fun hideUntilKeyboardSettles(widgetView: View) {
        val card = widgetView.findViewById<View?>(R.id.inputModeWidgetCard) ?: return
        if (isImeVisible()) return
        val hidden = listOfNotNull(card, rootView.findViewById<View?>(R.id.newTabContainerScrollView))
        hidden.forEach { it.alpha = 0f }
        lateinit var reveal: () -> Unit
        val revealWithoutKeyboard = Runnable { reveal() }
        val callback = object : WindowInsetsAnimationCompat.Callback(WindowInsetsAnimationCompat.Callback.DISPATCH_MODE_CONTINUE_ON_SUBTREE) {
            override fun onProgress(insets: WindowInsetsCompat, runningAnimations: MutableList<WindowInsetsAnimationCompat>) = insets

            override fun onEnd(animation: WindowInsetsAnimationCompat) {
                if (animation.isIme()) card.doOnPreDraw { reveal() }
            }
        }
        reveal = {
            if (keyboardWait != null) {
                keyboardWait = null
                ViewCompat.setWindowInsetsAnimationCallback(card, null)
                rootView.removeCallbacks(revealWithoutKeyboard)
                hidden.forEach { it.alpha = 1f }
            }
        }
        keyboardWait = reveal
        ViewCompat.setWindowInsetsAnimationCallback(card, callback)
        rootView.postDelayed(revealWithoutKeyboard, KEYBOARD_WAIT_LIMIT_MS)
    }

    private fun WindowInsetsAnimationCompat.isIme(): Boolean = typeMask and WindowInsetsCompat.Type.ime() != 0

    // The widget applies the stored default only after it attaches and its state emits, by which time a morph to the
    // top would already be on screen. Reading the same setting here first lets the card show up in the right place.
    private fun holdEnterUntilToggleKnown(widgetView: View, isBottom: Boolean, openedByUserTap: Boolean, lifecycleOwner: LifecycleOwner) {
        val card = widgetView.findViewById<View?>(R.id.inputModeWidgetCard) ?: return startEnter(widgetView, isBottom)
        card.visibility = View.INVISIBLE
        isEnterHeldForPlacement = true
        openingPlacementJob += lifecycleOwner.lifecycleScope.launch {
            val selection = runCatching { duckChatInputModeState.getInitialToggleSelection() }
                .getOrDefault(NativeInputState.ToggleSelection.SEARCH)
            if (widgetRoot !== widgetView || !isEnterHeldForPlacement) return@launch
            isEnterHeldForPlacement = false
            card.visibility = View.VISIBLE
            when {
                selection != NativeInputState.ToggleSelection.DUCK_AI -> startEnter(widgetView, isBottom)
                openedByUserTap -> travelToComposer(widgetView)
                else -> openAtComposer(widgetView)
            }
        }
    }

    private fun travelToComposer(widgetView: View) {
        val keyboardLift = if (isImeVisible()) 0 else rememberedKeyboardLift()
        if (keyboardLift == null) return openAtComposer(widgetView)
        widgetFrom(widgetView)?.selectChatTab()
        if (cardPlacement != InputCardPlacement.DUCK_AI_COMPOSER) {
            applyCardPlacement(widgetView, InputCardPlacement.DUCK_AI_COMPOSER, animate = false)
        }
        val travelStarted = startTravelToComposer(widgetView, keyboardLift)
        pendingEnterOwnsAnimating = travelStarted
        if (!travelStarted) {
            animator.applyLayoutTransitions(widgetView, true)
            hideUntilKeyboardSettles(widgetView)
            onEnterComplete(widgetView)
        }
    }

    private fun startTravelToComposer(widgetView: View, keyboardLift: Int): Boolean {
        if (inlineNavButtonsShown) return false
        val widgetCard = widgetView.findViewById<View?>(R.id.inputModeWidgetCard) ?: return false
        val omnibarCard = omnibarController.getCardView() ?: return false
        widgetFrom(widgetView)?.apply {
            beginEnterAnimationPreview(false, inputModeCapability)
            requestInputFocus()
        }
        (widgetCard as? ViewGroup)?.let(TransitionManager::endTransitions)
        val margins = animator.init(widgetCard, omnibarCard, omnibarCard.width, omnibarCard.height, true) ?: return false
        val page = rootView.findViewById<View?>(R.id.newTabContainerScrollView)
        page?.let { ViewFade.snap(it, 0f) }
        pageHiddenForTravel = page
        val rootHeightBeforeKeyboard = rootView.height
        val keyboardDeadline = SystemClock.uptimeMillis() + KEYBOARD_WAIT_LIMIT_MS
        var keyboardFraction: Float? = null
        ViewCompat.setWindowInsetsAnimationCallback(
            widgetCard,
            object : WindowInsetsAnimationCompat.Callback(WindowInsetsAnimationCompat.Callback.DISPATCH_MODE_CONTINUE_ON_SUBTREE) {
                override fun onPrepare(animation: WindowInsetsAnimationCompat) {
                    if (animation.isIme() && keyboardFraction == null) keyboardFraction = 0f
                }

                override fun onProgress(insets: WindowInsetsCompat, runningAnimations: MutableList<WindowInsetsAnimationCompat>): WindowInsetsCompat {
                    runningAnimations.firstOrNull { it.isIme() }?.let { keyboardFraction = it.interpolatedFraction }
                    return insets
                }

                override fun onEnd(animation: WindowInsetsAnimationCompat) {
                    if (animation.isIme()) keyboardFraction = 1f
                }
            },
        )
        val stopFollowingKeyboard = { ViewCompat.setWindowInsetsAnimationCallback(widgetCard, null) }
        layoutCoordinator.setWidgetAnimating(true)
        animator.animateEnterToRest(
            widgetCard = widgetCard,
            omnibarCard = omnibarCard,
            margins = margins,
            pendingLift = {
                val keyboardResized = rootView.height < rootHeightBeforeKeyboard
                if (keyboardResized || SystemClock.uptimeMillis() > keyboardDeadline) 0f else keyboardLift.toFloat()
            },
            keyboard = {
                val fraction = keyboardFraction
                when {
                    keyboardLift == 0 -> KeyboardMotion.Absent
                    fraction != null -> KeyboardMotion.Rising(fraction)
                    SystemClock.uptimeMillis() > keyboardDeadline -> KeyboardMotion.Absent
                    else -> KeyboardMotion.Awaited
                }
            },
            onStart = {
                if (navBarRoot != null) omnibarController.hide()
                widgetFrom(widgetView)?.focusInput(rootView.context as? Activity)
            },
            onCancel = {
                stopFollowingKeyboard()
                applyDeferredRootBackground(widgetView)
                pendingEnterOwnsAnimating = false
                layoutCoordinator.setWidgetAnimating(false)
                showPageHiddenForTravel(fade = false)
                widgetFrom(widgetView)?.endEnterAnimationPreview()
            },
            onComplete = {
                stopFollowingKeyboard()
                pendingEnterOwnsAnimating = false
                layoutCoordinator.setWidgetAnimating(false)
                onEnterComplete(widgetView)
                showPageHiddenForTravel(fade = true)
            },
        )
        return true
    }

    private fun showPageHiddenForTravel(fade: Boolean) {
        val page = pageHiddenForTravel ?: return
        pageHiddenForTravel = null
        if (fade) ViewFade.fadeTo(page, alpha = 1f, durationMs = FADE_IN_MS) else ViewFade.snap(page, 1f)
    }

    private fun rememberKeyboardLift() {
        val insets = ViewCompat.getRootWindowInsets(rootView) ?: return
        if (!insets.isVisible(WindowInsetsCompat.Type.ime())) return
        val keyboard = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
        val bars = insets.getInsets(WindowInsetsCompat.Type.navigationBars() or WindowInsetsCompat.Type.displayCutout()).bottom
        val window = rootView.rootView
        keyboardLiftStore.remember(window.width, window.height, maxOf(0, keyboard - bars))
    }

    private fun rememberedKeyboardLift(): Int? {
        val window = rootView.rootView
        return keyboardLiftStore.liftFor(window.width, window.height)
    }

    /** Re-lays the open input for [placement], the way [attachWidget] lays it out for that position. */
    private fun applyCardPlacement(
        widgetView: View,
        placement: InputCardPlacement,
        animate: Boolean,
        onSettled: () -> Unit = {},
    ) {
        val card = widgetView.findViewById<View?>(R.id.inputModeWidgetCard) ?: return
        cardPlacement = placement
        if (placement.anchorsNewTabPageToCard && omnibarController.isBrowserMode() && !showsNewTabPageContentOverPage) {
            showsNewTabPageContentOverPage = true
            lastCallbacks?.showNewTabPageContentOverPage?.invoke()
        } else if (!placement.anchorsNewTabPageToCard) {
            hideNewTabPageContentOverPage()
        }
        cardPlacementChanges.value = InputCardPlacementChange(placement, animate)
        applyNavBarActions()
        // Read while the card still has its top surface, whose shadow padding sets the gap the top layout shows.
        val topCardShadowGap = if (placement.isBottom) card.paddingBottom else 0
        layoutCoordinator.anchorNewTabPageToCard(placement.anchorsNewTabPageToCard, animate, topCardShadowGap)
        val startY = card.screenY()
        val isBottom = placement.isBottom
        // The nav bar stays at the top: with the card at the bottom it must slide on its own, as with a bottom omnibar.
        navBarIsBottom = isBottom
        // Before the card's translation below, which depends on whether the bar is up. The card's own slide carries it to
        // its new place, so the bar moves on its own. At open and on close the input's enter and exit own the bar.
        if (navBarShown != null && !isExiting) {
            applyNavBarVisibility(show = navBarShouldBeVisible(), animate = animate, moveWidgetWithBar = false)
            syncBackArrowToNavBar()
        }
        widgetView.layoutParams = layoutCoordinator.buildWidgetLayoutParams(isBottom, topInsetPx = navBarHeightPx)
        // Back at the top, the card rides up into the space of a nav bar that already slid away.
        widgetView.translationY = if (!isBottom && navBarRoot != null && navBarShown != true) -navBarHeightPx.toFloat() else 0f
        layoutCoordinator.applyForcedBottomTranslation(widgetView, isBottom)
        applyPositionChrome(widgetView, isBottom)
        widgetFrom(widgetView)?.apply {
            setOmnibarPosition(isBottom)
            // Unless Enter is to insert a newline down there, the card only looks like the chat composer and the field
            // keeps the address bar's keyboard setup. Left set on the way back up, where it has no effect, so a state
            // still saying "bottom" can't flip Enter.
            if (isBottom && !bottomPlacementEnterInsertsNewline) setBottomPlacementIsVisualOnly(true)
            setWidgetPosition(isBottom)
            // At the bottom the keyboard would take the first back and drop the card to the screen edge; back closes
            // the input there, as the input's own back arrow does.
            setBackBeforeKeyboardHandler(if (isBottom) ::closeOnSystemBackBeforeKeyboard else null)
        }
        // The floating new-line button sits at the bottom end, over where the moved card's controls now are.
        floatingSubmitContainer?.isVisible = !isBottom
        layoutCoordinator.moveAutocompleteLayout(widgetView, isBottom)
        layoutCoordinator.moveContentOffset(widgetView, isBottom)
        if (animate) {
            widgetView.doOnPreDraw {
                if (widgetRoot === widgetView) {
                    animator.animateCardSlide(card, startY - (card.screenY() - card.translationY)) {
                        if (widgetRoot === widgetView) onSettled()
                    }
                }
            }
        } else {
            onSettled()
        }
    }

    private fun layOutAtTheTopForExit(widgetView: View): PointF? {
        val card = widgetView.findViewById<View?>(R.id.inputModeWidgetCard) ?: return null
        val from = PointF(
            IntArray(2).also { card.getLocationInWindow(it) }[0] + card.paddingLeft.toFloat(),
            exactWindowTop(card) + card.paddingTop,
        )
        isExiting = true
        applyCardPlacement(widgetView, InputCardPlacement.ADDRESS_BAR, animate = false)
        rootView.findViewById<View?>(R.id.newTabContainerScrollView)?.let { page ->
            ViewFade.snap(page, 0f)
            pageHiddenForTravel = page
        }
        return from
    }

    // Still the system back, so it reports the same back interaction as one the activity hands the tab with the keyboard down.
    private fun closeOnSystemBackBeforeKeyboard(): Boolean = hideNativeInput().also { closed ->
        if (closed) lastCallbacks?.onSystemBackClosedInput?.invoke()
    }

    // Swapped at once, not animated, when the placement changes: the bar is not part of the card's slide.
    private fun applyNavBarActions() {
        val navBar = navBarRoot ?: return
        applyInputNavBarActions(navBar, inputNavBarActions(cardPlacement))
    }

    private fun hideNewTabPageContentOverPage() {
        if (!showsNewTabPageContentOverPage) return
        showsNewTabPageContentOverPage = false
        lastCallbacks?.hideNewTabPageContentOverPage?.invoke()
    }

    // The widget's ViewModel belongs to the fragment and outlives this widget, so a bottom position left in it would be
    // the first state the next widget renders, before that widget's configure() lands.
    private fun resetCardToAddressBar(widgetView: View) {
        widgetFrom(widgetView)?.apply {
            setWidgetPosition(false)
            setBackBeforeKeyboardHandler(null)
        }
        layoutCoordinator.applyForcedBottomTranslation(widgetView, false)
    }

    private fun View.screenY(): Float = IntArray(2).also { getLocationOnScreen(it) }[1].toFloat()

    private fun showNtp() {
        rootView.findViewById<View?>(R.id.browserLayout)?.gone()
        rootView.findViewById<View?>(R.id.includeNewBrowserTab)?.show()
        rootView.findViewById<View?>(R.id.newTabContainerLayout)?.show()
    }

    private fun hideNtp() {
        rootView.findViewById<View?>(R.id.includeNewBrowserTab)?.gone()
        rootView.findViewById<View?>(R.id.newTabContainerLayout)?.gone()
        rootView.findViewById<View?>(R.id.browserLayout)?.show()
        rootView.findViewById<View?>(R.id.webViewContainer)?.show()
    }

    private fun removeWidget(): Boolean {
        inputFocusJob.cancel()
        openingPlacementJob.cancel()
        isEnterHeldForPlacement = false
        consumeInputFocusRequest()
        inputFocusUrlType = DuckAiChatUrlType.NotDuckAi
        newChatHintsView?.let(rootView::removeView)
        newChatHintsView = null
        animator.cancelAnimation()
        var removed = false
        rootView.findViewById<View?>(R.id.inputModeRoot)?.let {
            if (cardPlacement.isBottom) resetCardToAddressBar(it)
            rootView.removeView(it)
            layoutCoordinator.onWidgetRemoved()
            removed = true
        }
        rootView.findViewById<View?>(R.id.inputModeWidgetNavLayout)?.let {
            rootView.removeView(it)
            navBarRoot = null
        }
        navBarShown = null
        pendingEnterOwnsAnimating = false
        navBarTabCountObserver?.let { existing -> navBarTabCountLiveData?.removeObserver(existing) }
        navBarTabCountObserver = null
        navBarTabCountLiveData = null
        floatingSubmitContainer?.let { container ->
            val parent = container.parent as? ViewGroup
            if (parent?.isInLayout == true) parent.post { parent.removeView(container) } else parent?.removeView(container)
            floatingSubmitContainer = null
        }
        if (removed) widgetRoot = null
        cardPlacement = InputCardPlacement.ADDRESS_BAR
        // Before the callbacks are dropped below, so the page gets its New Tab Page layer back as it was.
        hideNewTabPageContentOverPage()
        if (cardPlacementChanges.value.placement != InputCardPlacement.ADDRESS_BAR) {
            cardPlacementChanges.value = InputCardPlacementChange(InputCardPlacement.ADDRESS_BAR, animate = false)
            layoutCoordinator.anchorNewTabPageToCard(anchored = false, animate = false)
        }
        cardPlacementAfterEnter = null
        showPageHiddenForTravel(fade = false)
        keyboardWait?.invoke()
        deferredRootBackground = null
        savedTopNtpStrokeVisibility?.let { vis ->
            rootView.findViewById<View?>(R.id.topNtpOutlineStroke)?.visibility = vis
            savedTopNtpStrokeVisibility = null
        }
        duckAiToolbarHidden = false
        cachedUrl = null
        // Drop Fragment-scoped callback closures so they don't outlive the widget.
        lastCallbacks = null
        isExiting = false
        return removed
    }

    private fun createWidgetView(layoutInflater: LayoutInflater, isBottom: Boolean): View {
        val view = layoutInflater.inflate(R.layout.input_mode_widget_card_view, rootView, false)
        widgetFrom(view)?.setOmnibarPosition(isBottom)
        applyPositionChrome(view, isBottom)
        return view
    }

    /**
     * One layout serves both positions; the per-position placement that used to live in the two wrapper
     * XMLs is set here from [isBottom]: the row's side paddings, the card's resting margins, the inline nav
     * buttons' gravity and margins. The card's surface is set before attachment,
     * since attaching starts state collection before configure runs. Its shape and horizontal insets stay
     * state-driven (the card's applyOmnibarShape); the leading fire is gated on bottom by the widget itself.
     */
    private fun applyPositionChrome(view: View, isBottom: Boolean) {
        val card = view.findViewById<View>(R.id.inputModeWidgetCard) ?: return
        val buttons = view.findViewById<View>(R.id.inlineNavButtonsContainer) ?: return
        // The card sits in the row LinearLayout, nested inside the footer dock, so reach it via the card
        // rather than the root's first child (which is the dock).
        val row = card.parent as View
        val res = view.resources
        val keyline1 = res.getDimensionPixelSize(com.duckduckgo.mobile.android.R.dimen.keyline_1)
        val keyline2 = res.getDimensionPixelSize(com.duckduckgo.mobile.android.R.dimen.keyline_2)
        // Each branch sets every value either branch touches, so an input that moved between positions while open ends
        // up exactly like one opened there; for a freshly inflated wrapper the extra values are the layout's own zeros.
        if (isBottom) {
            row.setPaddingRelative(keyline2, 0, keyline1, 0)
            card.updateLayoutParams<MarginLayoutParams> {
                topMargin = keyline2
                bottomMargin = keyline2
            }
            buttons.updateLayoutParams<LinearLayout.LayoutParams> {
                gravity = Gravity.BOTTOM
                marginStart = (-8f).toPx().toInt()
                marginEnd = 0
                topMargin = 0
                bottomMargin = (-2f).toPx().toInt()
            }
        } else {
            row.setPaddingRelative(0, 0, 0, 0)
            card.updateLayoutParams<MarginLayoutParams> {
                topMargin = (-9f).toPx().toInt()
                bottomMargin = 0
            }
            buttons.updateLayoutParams<LinearLayout.LayoutParams> {
                gravity = Gravity.TOP
                marginStart = (-12f).toPx().toInt()
                marginEnd = keyline1
                topMargin = (-2f).toPx().toInt()
                bottomMargin = 0
            }
        }
    }

    private fun createNavBarView(layoutInflater: LayoutInflater): View {
        return layoutInflater.inflate(R.layout.input_mode_widget_nav_bar, rootView, false)
    }

    private fun bindNavBar(
        navBarView: View,
        widgetView: View,
        lifecycleOwner: LifecycleOwner,
        tabs: LiveData<List<TabEntity>>,
        callbacks: NativeInputCallbacks,
    ) {
        bindInputModeNavBar(
            navBarView = navBarView,
            // Route through the widget's Back handler so it drops focus (IME hide sticks), closes, and
            // fires the same back-button pixel — telemetry stays consistent whether the user taps this
            // nav bar back (empty field) or the toggle-row back (with text).
            onBack = { widgetFrom(widgetView)?.onBackPressed() },
            onFire = callbacks.onFireButtonPressed,
            onTabs = callbacks.onTabSwitcherPressed,
            onBrowserMenu = callbacks.onBrowserMenuPressed,
            onChats = callbacks.onChatsPressed,
        )
        navBarView.findViewById<TabSwitcherButton?>(R.id.inputModeWidgetNavTabs)?.let { tabsButton ->
            bindNavBarTabCount(tabsButton, lifecycleOwner, tabs)
        }
    }

    /**
     * The fragment's viewLifecycleOwner is reused across show/hide cycles, so the previous observer is
     * removed before re-observing — otherwise each cycle stacks an observer that keeps updating a
     * detached button. Shared by the nav-bar strip and the
     * search-only inline buttons.
     */
    private fun bindNavBarTabCount(
        tabsButton: TabSwitcherButton,
        lifecycleOwner: LifecycleOwner,
        tabs: LiveData<List<TabEntity>>,
    ) {
        navBarTabCountObserver?.let { existing -> navBarTabCountLiveData?.removeObserver(existing) }
        val tabCount = tabs.map { it.size }
        val observer = Observer<Int> { count -> tabsButton.count = count }
        navBarTabCountLiveData = tabCount
        navBarTabCountObserver = observer
        tabCount.observe(lifecycleOwner, observer)
        tabsButton.count = tabCount.value ?: 0
    }

    private fun bindWidget(
        widgetView: View,
        lifecycleOwner: LifecycleOwner,
        tabs: LiveData<List<TabEntity>>,
        currentTabUrl: Flow<String?>,
        callbacks: NativeInputCallbacks,
        isBottom: Boolean,
        showInlineNavButtons: Boolean,
    ) {
        widgetFrom(widgetView)?.apply {
            onStopTapped = callbacks.onStopTapped
            onInputFocusChanged = callbacks.onInputFocusChanged
            onFireButtonTapped = callbacks.onFireButtonPressed
            onCustomizeResponsesClicked = callbacks.onCustomizeResponsesClicked
            onAttachmentChooserStateChanged = { showing -> isPickingImage = showing }
            bindAttachmentCallbacks(
                onCameraCaptureRequested = callbacks.onCameraCaptureRequested,
                onFilePickerRequested = callbacks.onFilePickerRequested,
            )
            onPaidTierChanged = { isPaid, isSubscriptionEligible ->
                val tier = when {
                    isPaid -> DuckAiTier.Paid
                    isSubscriptionEligible -> DuckAiTier.Free
                    else -> DuckAiTier.FreeNoUpgrade
                }
                omnibarController.updateTierTitle(
                    tier,
                    onUpgradeClicked = {
                        fireChatHeaderUpgradeTapped(tier)
                        launchPurchase()
                    },
                    onUpgradeShown = { fireFreeLabelShown() },
                )
            }
            if (!isBottom) {
                setFloatingSubmitContainer(createFloatingSubmitContainer())
            }
            // Per-tab chatId (null on new chats) published into NativeInputState for
            // consumers (reasoning picker, submission) to resolve per-chat state.
            val chatIdFlow = currentTabUrl.map { extractDuckAiChatId(it) }
                .distinctUntilChanged()
                .flatMapLatest { chatId ->
                    if (chatId == null || !duckAiChatStore.hasMigrated()) {
                        flowOf(chatId)
                    } else {
                        duckAiChatStore.getChatsFlow().map { chats -> chatId.takeIf { chats.any { it.chatId == chatId && !it.isVoice } } }
                    }
                }
                .distinctUntilChanged()
            // Picker tied to whether the current tab is a Duck.ai page that already has a chatId (existing chat) or new chat.
            bindModelPickerEnabledSource(chatIdFlow.map { it == null })
            chatIdFlow
                .onEach {
                    isOnNewDuckAiChat = it == null
                    updateVoiceButtons(this)
                }
                .launchIn(lifecycleOwner.lifecycleScope)
            bindChatIdSource(chatIdFlow)
            bindCurrentUrlSource(currentTabUrl)
            bindInteractionLockSource(interactionLockSource)
            bindDuckAiFireButtonHighlightSource(duckAiFireButtonHighlightSource)
        }
        bindSearchCallbacks(widgetView, callbacks)
        bindAutocompleteVisibility(widgetView)
        bindChatSuggestions(widgetView, lifecycleOwner, callbacks)
        bindSearchTabAutocompleteClearing(widgetView, callbacks.onClearAutocomplete)
        bindVoiceButtons(widgetView, callbacks)
        bindInlineNavButtons(widgetView, lifecycleOwner, tabs, callbacks, showInlineNavButtons)
    }

    private fun bindVoiceButtons(
        widgetView: View,
        callbacks: NativeInputCallbacks,
    ) {
        val widget = widgetFrom(widgetView) ?: return
        updateVoiceButtons(widget)
        val previousOnSearchSelected = widget.onSearchSelected
        widget.onSearchSelected = { animate ->
            updateVoiceButtons(widget)
            previousOnSearchSelected?.invoke(animate)
        }
        val previousOnChatSelected = widget.onChatSelected
        widget.onChatSelected = { animate ->
            updateVoiceButtons(widget)
            previousOnChatSelected?.invoke(animate)
        }
        widget.onVoiceSearchClick = {
            callbacks.onVoiceSearchPressed(widget.isChatTabSelected())
        }
        widget.onVoiceChatClick = {
            hideNativeInput(animate = false)
            val entryPoint = widget.nextDuckAiEntryPoint
            widget.nextDuckAiEntryPoint = DuckChatEntryPoint.ADDRESS_BAR_PROMPT
            duckChat.openVoiceDuckChat(entryPoint)
        }
    }

    private fun updateVoiceButtons(widget: NativeInputWidget) {
        val state = computeVoiceButtonAvailability(
            isOnActiveDuckChat = omnibarController.isDuckAiMode(),
            isNewDuckAiChat = isOnNewDuckAiChat,
            isVoiceSearchDeviceAvailable = voiceSearchAvailability.isVoiceSearchAvailable,
            isVoiceSearchDuckAiEnabled = duckAiFeatureState.showVoiceSearchToggle.value,
            isVoiceChatEntryEnabled = duckAiFeatureState.showVoiceChatEntry.value,
            isDuckAiTabSelected = widget.isChatTabSelected(),
        )
        widget.setVoiceSearchAvailable(state.voiceSearchAvailable)
        widget.setVoiceChatAvailable(state.voiceChatAvailable)
    }

    private fun bindSearchTabAutocompleteClearing(
        widgetView: View,
        onClearAutocomplete: () -> Unit,
    ) {
        val widget = widgetFrom(widgetView) ?: return
        val previousOnSearchSelected = widget.onSearchSelected
        widget.onSearchSelected = handler@{ animate ->
            if (widget.text.isBlank()) {
                onClearAutocomplete()
                if (omnibarController.isDuckAiMode()) {
                    return@handler
                }
            }
            previousOnSearchSelected?.invoke(animate)
        }
    }

    internal fun bindUrlCaching(widgetView: View) {
        if (omnibarController.isDuckAiMode()) return
        val widget = widgetFrom(widgetView) ?: return
        val text = widget.text

        val onChatSelected = widget.onChatSelected
        widget.onChatSelected = { animate ->
            val isDirty = widget.text != text
            if (!isDirty) cacheUrl(widget)
            onChatSelected?.invoke(animate)
        }

        val onSearchSelected = widget.onSearchSelected
        widget.onSearchSelected = { animate ->
            restoreUrl(widget)
            onSearchSelected?.invoke(animate)
        }
    }

    private fun cacheUrl(widget: NativeInputWidget) {
        val text = widget.text
        if (text.isNotBlank() && queryUrlPredictor.isUrl(text)) {
            cachedUrl = text
            widget.text = ""
        }
    }

    private fun setTextInCode(widget: NativeInputWidget, value: String) {
        isSettingTextInCode = true
        try {
            widget.text = value
        } finally {
            isSettingTextInCode = false
        }
    }

    private fun restoreUrl(widget: NativeInputWidget) {
        cachedUrl?.takeIf { widget.text.isEmpty() }?.let { url ->
            setTextInCode(widget, url)
            widget.selectAllText()
        }
        cachedUrl = null
    }

    private fun applyInitialTabSelection(widgetView: View, isNewTab: Boolean, initialInputMode: InputMode?) {
        val widget = widgetFrom(widgetView) ?: return
        when (initialInputMode) {
            InputMode.DUCK_AI -> widget.selectChatTab()
            InputMode.SEARCH -> widget.selectSearchTab()
            null -> if (omnibarController.isDuckAiMode()) {
                widget.selectChatTab()
            } else if (isNewTab) {
                widget.applyDefaultTogglePosition()
            }
        }
    }

    private fun bindAutocompleteVisibility(widgetView: View) {
        if (!omnibarController.isDuckAiMode()) return
        val widget = widgetFrom(widgetView) ?: return
        val autoCompleteList =
            rootView.findViewById<RecyclerView?>(R.id.autoCompleteSuggestionsList) ?: return
        val focusedView = rootView.findViewById<View?>(R.id.focusedView)
        val previousOnChatSelected = widget.onChatSelected
        widget.onChatSelected = { animate ->
            previousOnChatSelected?.invoke(animate)
            autoCompleteList.gone()
            focusedView?.gone()
        }
    }

    /** Current on-screen visibility the nav bar should have: still browser + flag + Search & Duck.ai (so a
     *  live mode/flag change hides it) and not yet latched off by the user's first keystroke. */
    private fun navBarShouldBeVisible(): Boolean =
        shouldCreateNavBar(isNavBarFeatureEnabled, omnibarController.isDuckAiMode(), inputModeCapability) &&
            shouldShowNavBar(
                isBrowserContext = navBarRoot != null,
                interactionLatched = navBarInteractionLatched,
                keepsNavBarWhileTyping = cardPlacement.keepsNavBarWhileTyping,
            )

    /** Re-applies the nav bar visibility for the current input state; no-op when no bar is attached. */
    private fun refreshNavBarVisibility() {
        if (navBarRoot == null) return
        applyNavBarVisibility(show = navBarShouldBeVisible(), animate = true)
        syncBackArrowToNavBar()
    }

    /** The toggle-row back arrow is the inverse of the nav bar: it fills in as the back affordance only
     *  while the nav bar is hidden, so exactly one back arrow shows at a time. */
    private fun syncBackArrowToNavBar() {
        omnibarWidget()?.setNavBarVisible(navBarShown == true)
    }

    /** On the user's first keystroke (empty to non-empty), latches the nav bar off for the rest of this input session and slide it out. */
    private fun onInputTextEmptyChanged(isEmpty: Boolean) {
        if (isEmpty || navBarInteractionLatched || isSettingTextInCode) return
        navBarInteractionLatched = true
        if (navBarRoot != null) {
            refreshNavBarVisibility()
        } else if (inlineNavButtonsShown) {
            retractInlineButtons()
        }
    }

    /** Slides the search-only inline Fire/Tabs/Menu buttons out, widening the field into the freed space. */
    private fun retractInlineButtons() {
        val container = rootView.findViewById<View?>(R.id.inlineNavButtonsContainer) ?: return
        beginInlineButtonsMorph(container)
        container.gone()
    }

    /**
     * Split-mode first focus: the reverse of [retractInlineButtons]. The card opens at the omnibar's
     * full width (buttons GONE) and then contracts as the buttons fade in, so the native input looks
     * like it took over the omnibar before retracting to reveal them.
     */
    private fun revealInlineButtons(container: View) {
        beginInlineButtonsMorph(container)
        container.show()
    }

    /** ChangeBounds + Fade on the card/buttons row. Matches the open/close morph duration so the
     *  reveal/retract feels consistent with the field opening and closing. */
    private fun beginInlineButtonsMorph(container: View) {
        (container.parent as? ViewGroup)?.let { parent ->
            TransitionManager.beginDelayedTransition(
                parent,
                TransitionSet().apply {
                    ordering = TransitionSet.ORDERING_TOGETHER
                    addTransition(ChangeBounds())
                    addTransition(Fade())
                    duration = RealNativeInputAnimator.ANIMATION_DURATION_MS
                },
            )
        }
    }

    /**
     * Wires the inline Fire/Tabs/Menu buttons that live OUTSIDE the input card (search-only only).
     * The buttons sit on the plain background beside the card like the legacy omnibar rather than on the card.
     */
    private fun bindInlineNavButtons(
        widgetView: View,
        lifecycleOwner: LifecycleOwner,
        tabs: LiveData<List<TabEntity>>,
        callbacks: NativeInputCallbacks,
        show: Boolean,
    ) {
        val container = widgetView.findViewById<View?>(R.id.inlineNavButtonsContainer) ?: return
        if (show && omnibarController.isSplitMode()) {
            // Split mode: the omnibar was full-width, so start hidden (the card fills the row) and reveal
            // the buttons with a contraction once the widget is laid out.
            container.gone()
            widgetView.post { revealInlineButtons(container) }
        } else {
            container.visibility = if (show) View.VISIBLE else View.GONE
        }
        widgetView.findViewById<View?>(R.id.inputModeWidgetNavFire)?.setOnClickListener { callbacks.onFireButtonPressed() }
        widgetView.findViewById<View?>(R.id.inputModeWidgetNavMenu)?.setOnClickListener { callbacks.onBrowserMenuPressed() }
        widgetView.findViewById<TabSwitcherButton?>(R.id.inputModeWidgetNavTabs)?.let { tabsButton ->
            tabsButton.setOnClickListener { callbacks.onTabSwitcherPressed() }
            bindNavBarTabCount(tabsButton, lifecycleOwner, tabs)
        }
    }

    /**
     * Shows/hides the persistent nav bar. No-op when there is no bar (non-browser context) or the bar
     * is already in the target state. On change it slides the bar and reflows content to clear or
     * reclaim the bar strip. In top mode, mid-session toggles also translate the widget with the bar
     * unless [moveWidgetWithBar] is false (enter/exit morph — card must stay put relative to omnibar).
     *
     * @param clearAnimatingOnComplete when true (default), clears [NativeInputLayoutCoordinator]'s
     * animating flag after the slide — correct for mid-session toggles. Pass false when the slide
     * runs alongside enter/exit, which already owns that flag.
     * @param moveWidgetWithBar top mid-session only. Bottom mode never moves the widget with the bar.
     */
    private fun applyNavBarVisibility(
        show: Boolean,
        animate: Boolean,
        clearAnimatingOnComplete: Boolean = true,
        moveWidgetWithBar: Boolean = !navBarIsBottom,
    ) {
        val navBar = navBarRoot ?: return
        val widget = widgetRoot ?: return
        if (!shouldAnimateNavBar(navBarShown, show)) return
        navBarShown = show
        val navBarInset = if (show) navBarHeightPx else 0
        if (!animate) {
            animator.animateNavBarVisibility(
                navBarView = navBar,
                widgetView = widget,
                isBottom = navBarIsBottom,
                heightPx = navBarHeightPx,
                show = show,
                animate = false,
                moveWidgetWithBar = moveWidgetWithBar,
                onComplete = { layoutCoordinator.updateNavBarInset(navBarInset) },
            )
            return
        }
        // When the open slide shares the session with enter, skip begin/endNavBarSlide: enter already
        // owns isWidgetAnimating, and endNavBarSlide's resume would clear the LayoutTransition that
        // onEnterComplete just assigned. Mid-session toggles (default) take full ownership.
        if (clearAnimatingOnComplete) {
            layoutCoordinator.beginNavBarSlide()
        }
        animator.animateNavBarVisibility(
            navBarView = navBar,
            widgetView = widget,
            isBottom = navBarIsBottom,
            heightPx = navBarHeightPx,
            show = show,
            animate = true,
            moveWidgetWithBar = moveWidgetWithBar,
            onFrame = { onScreenPx -> layoutCoordinator.updateNavBarInset(onScreenPx) },
            onComplete = {
                layoutCoordinator.updateNavBarInset(navBarInset)
                if (clearAnimatingOnComplete) {
                    layoutCoordinator.endNavBarSlide()
                    layoutCoordinator.setWidgetAnimating(false)
                }
            },
        )
    }

    /**
     * Hides the nav bar as UTI closes. Unlike [applyNavBarVisibility], this does not take ownership of
     * content reflow — the exit morph already suspends it and resets padding on complete. Calling
     * [NativeInputLayoutCoordinator.endNavBarSlide] here would resume reflow mid-exit.
     *
     * Never moves the widget with the bar: exit morph needs the card planted so it can morph back to
     * the omnibar while the buttons slide away alone. Still drives [NativeInputLayoutCoordinator.updateNavBarInset]
     * each frame so NTP/browser content tracks the sliding bar instead of keeping the full inset until
     * exit's reset-to-base.
     */
    private fun slideNavBarOutWithClose(animate: Boolean) {
        val navBar = navBarRoot ?: return
        val widget = widgetRoot ?: return
        if (!shouldAnimateNavBar(navBarShown, targetShown = false)) return
        navBarShown = false
        animator.animateNavBarVisibility(
            navBarView = navBar,
            widgetView = widget,
            isBottom = navBarIsBottom,
            heightPx = navBarHeightPx,
            show = false,
            animate = animate,
            moveWidgetWithBar = false,
            onFrame = { onScreenPx -> layoutCoordinator.updateNavBarInset(onScreenPx) },
            onComplete = { layoutCoordinator.updateNavBarInset(0) },
        )
    }

    private fun attachWidget(
        widgetView: View,
        navBarView: View?,
        isBottom: Boolean,
        tabId: String,
        launch: DuckChatLaunch,
        textSelection: String?,
        files: List<Uri>,
        opensOnDuckAi: Boolean?,
        openedByUserTap: Boolean,
        lifecycleOwner: LifecycleOwner,
    ) {
        // Inflated from a ?attr/actionBarSize height, so layoutParams carries the resolved nav bar height.
        val navBarHeightPx = navBarView?.layoutParams?.height?.takeIf { it > 0 } ?: 0
        this.navBarHeightPx = navBarHeightPx
        this.navBarIsBottom = isBottom
        if (navBarView != null) {
            rootView.addView(navBarView, layoutCoordinator.buildNavBarLayoutParams(navBarHeightPx))
            // Start off-screen so the first apply can slide the bar in (or snap it) instead of
            // flashing it at rest for a frame. -height matches animateNavBarVisibility's hiddenY.
            navBarView.translationY = -navBarHeightPx.toFloat()
            // Bottom omnibar only: the autocomplete list overlaps the top strip and would draw over the
            // bar (e.g. the Duck.ai tab's suggestions), so float it above via translationZ. Suppress the
            // shadow the raised Z would otherwise cast, we only want the draw order, not the elevation.
            // Top omnibar has no such overlap, leave it flat.
            if (isBottom) {
                navBarView.translationZ = WIDGET_ELEVATION_DP.toPx()
                suppressShadow(navBarView)
            }
        }
        // Top mode offsets the widget below the nav bar so it isn't overlapped; bottom mode is unaffected.
        // Do not translate the widget off-screen with the bar: enter morph needs it planted so the card
        // can grow from the omnibar while only the bar (buttons) slides in.
        rootView.addView(widgetView, layoutCoordinator.buildWidgetLayoutParams(isBottom, topInsetPx = navBarHeightPx))
        widgetRoot = widgetView
        navBarRoot = navBarView
        applyNavBarActions()

        widgetFrom(widgetView)?.apply {
            setWidgetRootView(widgetView)
            configure(
                tabId = tabId,
                isDuckAiMode = omnibarController.isDuckAiMode(),
                isBottom = isBottom,
                launch = launch,
            )
            if (textSelection != null || files.isNotEmpty()) addAttachments(tabId, textSelection, files)
        }

        applyWindowChrome(widgetView, isBottom)

        beginEnter(widgetView, isBottom, opensOnDuckAi, openedByUserTap, lifecycleOwner)

        if (launch is DuckChatLaunch.ImageGeneration || textSelection != null || files.isNotEmpty()) {
            widgetView.doOnAttach {
                if (widgetRoot === widgetView) {
                    widgetFrom(widgetView)?.focusInput(rootView.context as? Activity)
                }
            }
        }
    }

    override fun applyLaunch(tabId: String, launch: DuckChatLaunch) {
        val widget = omnibarWidget() ?: return
        widget.configure(tabId = tabId, isDuckAiMode = true, isBottom = widget.isWidgetBottom(), launch = launch)
        if (launch is DuckChatLaunch.ImageGeneration) widget.focusInput(rootView.context as? Activity)
    }

    override fun setInteractionLock(lock: InteractionLock) {
        interactionLockSource.value = lock
    }

    override fun setDuckAiFireButtonHighlighted(highlighted: Boolean) {
        duckAiFireButtonHighlightSource.value = highlighted
    }

    override fun setDuckAiTierVisible(visible: Boolean) {
        if (::omnibarController.isInitialized) omnibarController.setTierVisible(visible)
    }

    override fun onKeyboardAnimationChanged(isAnimating: Boolean) {
        if (::layoutCoordinator.isInitialized) layoutCoordinator.setImeAnimating(isAnimating)
    }

    private fun suppressShadow(view: View) {
        view.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) {
                outline.setRect(0, 0, v.width, v.height)
                outline.alpha = 0f
            }
        }
    }

    private fun applyWindowChrome(widgetView: View, isBottom: Boolean) {
        widgetView.translationZ = WIDGET_ELEVATION_DP.toPx()
        // The root's opaque background gives it an outline to cast from, so its elevation draws a band
        // along the widget's edges that reads as a divider. Keep the z-order, drop the shadow; the
        // card inside still carries its own.
        suppressShadow(widgetView)
        // The stroke separates a top omnibar from the content below it. While the input is open the
        // content scrolls under the input instead, so the stroke reads as a divider cutting it off.
        rootView.findViewById<View?>(R.id.topNtpOutlineStroke)?.let {
            if (savedTopNtpStrokeVisibility == null) savedTopNtpStrokeVisibility = it.visibility
            it.gone()
        }
        if (isBottom) {
            rootView.findViewById<View?>(R.id.navigationBar)?.gone()
            rootView.findViewById<View?>(R.id.bottomBrowserOutlineStroke)?.gone()
            // With the input's nav bar at the top, this one just draws a hairline under the bar.
            rootView.findViewById<View?>(R.id.topBrowserOutlineStroke)?.gone()
            if (omnibarController.isBrowserMode()) {
                widgetView.setBackgroundColor(
                    widgetView.context.getColorFromAttr(com.duckduckgo.mobile.android.R.attr.daxColorBackground),
                )
            } else if (omnibarController.isDuckAiMode()) {
                widgetView.setBackgroundColor(
                    widgetView.context.getColorFromAttr(
                        com.duckduckgo.mobile.android.R.attr.daxColorDuckAiBackground,
                    ),
                )
            }
        }
        // The root is at full height from the moment it attaches, so painting it now would mask the
        // content while the card is still morphing out of the omnibar. Hold it until the morph lands.
        deferredRootBackground = widgetView.background
        widgetView.background = null
        layoutCoordinator.configureAutocompleteLayout(widgetView, isBottom)
        layoutCoordinator.configureContentOffset(widgetView, isBottom)
        // An input that opened at the composer already pinned itself to the bottom; this must not undo that.
        widgetView.post {
            layoutCoordinator.applyForcedBottomTranslation(widgetView, isBottom || (widgetRoot === widgetView && cardPlacement.isBottom))
        }
    }

    private fun startEnterAnimation(widgetView: View, isBottom: Boolean): Boolean {
        if (omnibarController.isDuckAiMode()) return false
        if (inlineNavButtonsShown) return false
        val widgetCard = widgetView.findViewById<View?>(R.id.inputModeWidgetCard) ?: return false
        val omnibarCard = omnibarController.getCardView() ?: return false
        // Apply focused-state layout so the widget is measured at its final size; otherwise
        // padding/bottom-row/toggle-row visibility land after the 200ms enter as a second step.
        widgetFrom(widgetView)?.beginEnterAnimationPreview(isBottom, inputModeCapability)
        val margins = animator.init(widgetCard, omnibarCard, omnibarCard.width, omnibarCard.height, isBottom)
            ?: return false

        layoutCoordinator.setWidgetAnimating(true)
        animator.animateEnter(
            widgetCard = widgetCard,
            omnibarCard = omnibarCard,
            widgetView = widgetView,
            margins = margins,
            onUpdate = { layoutCoordinator.onWidgetAnimationFrame(widgetCard) },
            // Once the morph has the omnibar's screen position, hide it immediately when a nav bar
            // is replacing the chrome — otherwise the omnibar sits on top of the bar for the whole
            // enter and pops away at the end (the flicker).
            onStart = {
                if (navBarRoot != null) {
                    omnibarController.hide()
                }
            },
            onCancel = {
                applyDeferredRootBackground(widgetView)
                pendingEnterOwnsAnimating = false
                layoutCoordinator.setWidgetAnimating(false)
                widgetFrom(widgetView)?.let { widget ->
                    widget.endEnterAnimationPreview()
                    if (widget.isWidgetBottom()) {
                        widget.clearInputFocus()
                    }
                }
            },
            onComplete = {
                pendingEnterOwnsAnimating = false
                layoutCoordinator.setWidgetAnimating(false)
                onEnterComplete(widgetView)
            },
        )
        return true
    }

    private fun applyDeferredRootBackground(widgetView: View) {
        deferredRootBackground?.let {
            widgetView.background = it
            deferredRootBackground = null
        }
    }

    private fun onEnterComplete(widgetView: View) {
        applyDeferredRootBackground(widgetView)
        layoutCoordinator.enableContentLayoutTransition()
        if (omnibarController.isDuckAiMode()) return
        cardPlacementAfterEnter?.let { placement ->
            cardPlacementAfterEnter = null
            if (placement != cardPlacement) applyCardPlacement(widgetView, placement, animate = false)
        }
        if (widgetView.isAttachedToWindow) {
            completeEnter(widgetView)
            return
        }
        // The enter finished while the widget was transiently detached — e.g. the ViewPager re-attaches
        // fragments when a new tab is created. Raising the IME now could target whatever tab is in front,
        // so defer the focus until this widget re-attaches. Hide the omnibar immediately so the tab can't
        // settle with both the omnibar and the widget visible, and finish focus on re-attach (guarded so a
        // since-replaced widget is a no-op).
        omnibarController.hide()
        widgetView.doOnAttach {
            if (widgetRoot === widgetView && !omnibarController.isDuckAiMode()) {
                completeEnter(widgetView)
            }
        }
    }

    private fun completeEnter(widgetView: View) {
        omnibarController.hide()
        widgetFrom(widgetView)?.apply {
            focusInput(rootView.context as? Activity)
            endEnterAnimationPreview()
        }
    }

    private fun bindChatSuggestions(
        widgetView: View,
        lifecycleOwner: LifecycleOwner,
        callbacks: NativeInputCallbacks,
    ) {
        if (omnibarController.isDuckAiMode()) return
        val widget = widgetFrom(widgetView) ?: return
        val autoCompleteList =
            rootView.findViewById<RecyclerView?>(R.id.autoCompleteSuggestionsList) ?: return
        val focusedView = rootView.findViewById<View?>(R.id.focusedView)
        var adapter: RecyclerView.Adapter<*>? = null
        widget.bindChatSuggestions(
            lifecycleOwner = lifecycleOwner,
            onChatSuggestionSelected = { query ->
                hideNativeInput(animate = false, isNavigation = true)
                callbacks.onChatSuggestionSelected(query)
            },
            onChatUrlSuggestionClicked = { suggestion ->
                hideNativeInput(isNavigation = true)
                callbacks.onChatUrlSuggestionClicked(suggestion)
            },
            onSearchForQuerySubmitted = { query ->
                hideNativeInput(isNavigation = true)
                callbacks.onSearchSubmitted(query)
            },
            onChatHistoryShortcutClicked = {
                hideNativeInput(isNavigation = true)
                callbacks.onChatHistoryShortcutClicked()
            },
            onChatSuggestionDelete = { chatUrl ->
                callbacks.onChatSuggestionDelete(chatUrl)
            },
            onShowSuggestions = show@{ chatAdapter ->
                if (!pendingCardPlacement().showsChatSuggestions) {
                    adapter?.let { if (autoCompleteList.adapter !== it) autoCompleteList.adapter = it }
                    autoCompleteList.gone()
                    focusedView?.gone()
                    return@show
                }
                if (autoCompleteList.adapter === chatAdapter) {
                    // Force a fresh layout pass so the adapter behaviour
                    // doesn't leave the user scrolled to a stale position when
                    // URL items appear at position 0.
                    autoCompleteList.swapAdapter(chatAdapter, true)
                } else {
                    adapter = adapter ?: autoCompleteList.adapter
                    autoCompleteList.adapter = chatAdapter
                    autoCompleteList.itemAnimator = null
                }
                autoCompleteList.show()
                focusedView?.gone()
            },
            onClearSuggestions = { hideList ->
                adapter?.let { adapter ->
                    if (autoCompleteList.adapter != adapter) {
                        autoCompleteList.adapter = adapter
                    }
                }
                if (hideList) {
                    autoCompleteList.gone()
                    focusedView?.gone()
                }
            },
        )
    }

    private fun createFloatingSubmitContainer(): ViewGroup {
        val activity = rootView.context as? Activity ?: return FrameLayout(rootView.context)
        val contentView = activity.findViewById<FrameLayout>(android.R.id.content)
        return FrameLayout(rootView.context).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                gravity = Gravity.BOTTOM or Gravity.END
                marginEnd = 6f.toPx(rootView.context).toInt()
                bottomMargin = 4f.toPx(rootView.context).toInt()
            }
            elevation = WIDGET_ELEVATION_DP.toPx()
        }.also {
            contentView.addView(it)
            // The container hangs off android.R.id.content, which no longer resizes for the keyboard now that
            // the browser is edge-to-edge, so it needs the IME (and nav bar) inset applied as bottom margin.
            edgeToEdgeHandler.applyNavigationBarInsetsAsMargin(it)
            floatingSubmitContainer = it
        }
    }

    private fun launchPurchase() {
        globalActivityStarter.start(
            rootView.context,
            SubscriptionPurchase(origin = PURCHASE_ORIGIN, featurePage = DUCK_AI_FEATURE_PAGE),
        )
    }

    /**
     * Fired when the user taps the "Upgrade" pill in the Duck.ai omnibar header. The pill is only shown
     * for [DuckAiTier.Free] (subscription inactive), so this is the chat-header upgrade entry point.
     */
    internal fun fireChatHeaderUpgradeTapped(tier: DuckAiTier) {
        val userTier = if (tier is DuckAiTier.Paid) "plus" else "free"
        pixel.fire(
            AppPixelName.AI_CHAT_UNIFIED_INPUT_CHAT_HEADER_UPGRADE_TAPPED,
            mapOf("user_tier" to userTier, "origin" to PURCHASE_ORIGIN),
        )
    }

    /**
     * Invoked by the omnibar controller when the upgradeable free pill becomes visible.
     */
    private fun fireFreeLabelShown() {
        pixel.fire(AppPixelName.AI_CHAT_UNIFIED_INPUT_FREE_LABEL_SHOWN, mapOf("origin" to PURCHASE_ORIGIN))
    }

    /** True if [rawUrl] points at an in-progress Duck.ai chat (Duck.ai URL with a non-blank `chatID`). */
    internal fun isExistingDuckAiChat(rawUrl: String?): Boolean = extractDuckAiChatId(rawUrl) != null

    /** Returns the `chatID` query param if [rawUrl] is a Duck.ai chat URL, else `null`. */
    internal fun extractDuckAiChatId(rawUrl: String?): String? {
        if (rawUrl.isNullOrBlank()) return null
        val uri = runCatching { rawUrl.toUri() }.getOrNull() ?: return null
        return uri.toChatIdOrNull(duckChat)
    }

    companion object {
        private const val WIDGET_ELEVATION_DP = 8f
        private const val KEYBOARD_WAIT_LIMIT_MS = 1_000L
        private const val FADE_OUT_DURATION_MS = 150L
        private const val DUCK_AI_FEATURE_PAGE = "duckai"
        private const val PURCHASE_ORIGIN = "funnel_duckai_android__freelabel"
    }
}

/**
 * Wires the persistent input-mode nav bar's controls to their actions. Pure view wiring (findViewById +
 * setOnClickListener) kept out of the manager so it can be unit-tested without the full attach path.
 */
internal fun bindInputModeNavBar(
    navBarView: View,
    onBack: () -> Unit,
    onFire: () -> Unit,
    onTabs: () -> Unit,
    onBrowserMenu: () -> Unit,
    onChats: () -> Unit = {},
) {
    navBarView.findViewById<View?>(R.id.inputModeWidgetNavBack)?.setOnClickListener { onBack() }
    navBarView.findViewById<View?>(R.id.inputModeWidgetNavChats)?.setOnClickListener { onChats() }
    navBarView.findViewById<View?>(R.id.inputModeWidgetNavFire)?.setOnClickListener { onFire() }
    navBarView.findViewById<View?>(R.id.inputModeWidgetNavTabs)?.setOnClickListener { onTabs() }
    navBarView.findViewById<View?>(R.id.inputModeWidgetNavMenu)?.setOnClickListener { onBrowserMenu() }
}

internal fun applyInputNavBarActions(navBarView: View, actions: InputNavBarActions) {
    navBarView.findViewById<View?>(R.id.inputModeWidgetNavChats)?.isVisible = actions.showsChats
    navBarView.findViewById<View?>(R.id.inputModeWidgetNavFire)?.isVisible = actions.showsFire
    navBarView.findViewById<View?>(R.id.inputModeWidgetNavMenu)?.isVisible = actions.showsMenu
}

internal data class VoiceButtonAvailability(
    val voiceSearchAvailable: Boolean,
    val voiceChatAvailable: Boolean,
)

/**
 * Pure decision logic for which voice entry points the unified input should expose.
 *
 * Rules:
 * - On an active Duck.ai chat page, voice chat is offered only on a new chat (voice can't resume an
 *   existing text chat yet). Voice search is offered only if both the device supports it and the
 *   Duck.ai voice-search flag is on.
 * - Otherwise (NTP / search omnibar with the Search↔Duck.ai toggle):
 *   - Search tab: voice search if device-available.
 *   - Duck.ai tab: voice search if device-available AND [isVoiceSearchDuckAiEnabled]; voice chat
 *     if [isVoiceChatEntryEnabled]. The two are independent now that they occupy separate slots
 *     (in-field microphone vs. bottom-row chip).
 */
internal fun computeVoiceButtonAvailability(
    isOnActiveDuckChat: Boolean,
    isNewDuckAiChat: Boolean,
    isVoiceSearchDeviceAvailable: Boolean,
    isVoiceSearchDuckAiEnabled: Boolean,
    isVoiceChatEntryEnabled: Boolean,
    isDuckAiTabSelected: Boolean,
): VoiceButtonAvailability {
    if (isOnActiveDuckChat) {
        return VoiceButtonAvailability(
            voiceSearchAvailable = isVoiceSearchDeviceAvailable && isVoiceSearchDuckAiEnabled,
            voiceChatAvailable = isNewDuckAiChat && isVoiceChatEntryEnabled,
        )
    }
    return VoiceButtonAvailability(
        voiceSearchAvailable = isVoiceSearchDeviceAvailable && (!isDuckAiTabSelected || isVoiceSearchDuckAiEnabled),
        voiceChatAvailable = isDuckAiTabSelected && isVoiceChatEntryEnabled,
    )
}

/**
 * Whether to create the nav bar for this input session. It's a browser-input affordance gated behind the
 * [nativeInputNavBar][com.duckduckgo.duckchat.impl.feature.DuckChatFeature.nativeInputNavBar] flag and the
 * Search & Duck.ai input mode: search-only users, Duck.ai/contextual input, or a disabled flag never get it.
 * The caller additionally only creates it per [opensWithNavBar]. Once created, on-screen visibility is decided by
 * [shouldShowNavBar].
 */
internal fun shouldCreateNavBar(featureEnabled: Boolean, isDuckAiMode: Boolean, inputMode: NativeInputState.InputMode): Boolean =
    featureEnabled && !isDuckAiMode && inputMode == NativeInputState.InputMode.SEARCH_AND_DUCK_AI

internal fun opensWithNavBar(
    openedEmpty: Boolean,
    isOverPage: Boolean,
    isTopAddressBar: Boolean,
    isNtpToggleAnimationEnabled: Boolean,
): Boolean = openedEmpty || (isOverPage && isTopAddressBar && isNtpToggleAnimationEnabled)

/**
 * Whether the inline Fire/Tabs/Menu buttons should show for the current search-only browser input
 * session. Only search-only browser input shows them: Duck.ai keeps its own controls and Search &
 * Duck.ai uses the nav-bar strip. The widget is only shown in search-only when the feature flag is on
 */
internal fun shouldShowInlineNavButtons(
    isDuckAiMode: Boolean,
    inputMode: NativeInputState.InputMode,
    openedEmpty: Boolean,
    interactionLatched: Boolean,
): Boolean =
    !isDuckAiMode && inputMode == NativeInputState.InputMode.SEARCH_ONLY && openedEmpty && !interactionLatched

/**
 * Whether the input-mode nav bar should currently be on screen. It's shown for a browser-input session that
 * opened empty and stays shown until the user's first keystroke latches it off — the keyboard state does not
 * affect it, and once latched clearing the text won't bring it back. [keepsNavBarWhileTyping] keeps it up past that
 * keystroke for as long as it holds. Duck.ai and contextual input never show it.
 */
internal fun shouldShowNavBar(
    isBrowserContext: Boolean,
    interactionLatched: Boolean,
    keepsNavBarWhileTyping: Boolean = false,
): Boolean = isBrowserContext && (!interactionLatched || keepsNavBarWhileTyping)

/**
 * Whether a visibility change is needed. [currentShown] is null before the first apply, which always
 * applies; otherwise apply only when the target differs — this makes repeated same-state callbacks
 * (e.g. the prefill-driven emptiness callback) no-ops.
 */
internal fun shouldAnimateNavBar(currentShown: Boolean?, targetShown: Boolean): Boolean =
    currentShown != targetShown

internal fun Uri.isDuckAiSettingsUrl(duckChat: DuckChat): Boolean =
    duckChat.isDuckChatUrl(this) && getQueryParameter("settings") == "open"

internal enum class DuckAiChatUrlType { NewChat, ExistingChat, PromptInProgress, OtherDuckAiPage, NotDuckAi }

internal fun classifyDuckAiChatUrl(rawUrl: String?, duckChat: DuckChat): DuckAiChatUrlType {
    if (rawUrl.isNullOrBlank()) return DuckAiChatUrlType.NotDuckAi
    val uri = runCatching { rawUrl.toUri() }.getOrNull() ?: return DuckAiChatUrlType.NotDuckAi
    if (!duckChat.isDuckChatUrl(uri)) return DuckAiChatUrlType.NotDuckAi
    val path = uri.path.orEmpty().trimEnd('/')
    return when {
        uri.toChatIdOrNull(duckChat) != null -> DuckAiChatUrlType.ExistingChat
        uri.getQueryParameter("prompt") == "1" -> DuckAiChatUrlType.PromptInProgress
        (path.isEmpty() || path == "/chat") && uri.getQueryParameter("mode") != "voice-mode" &&
            !uri.isDuckAiSettingsUrl(duckChat) -> DuckAiChatUrlType.NewChat
        else -> DuckAiChatUrlType.OtherDuckAiPage
    }
}
