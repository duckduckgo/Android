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

package com.duckduckgo.duckchat.impl.ui.nativeinput.views

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.text.Editable
import android.text.InputType
import android.text.Spanned
import android.text.style.CharacterStyle
import android.text.style.ImageSpan
import android.text.style.ParagraphStyle
import android.text.style.URLSpan
import android.transition.AutoTransition
import android.transition.TransitionManager
import android.util.AttributeSet
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.ValueCallback
import android.widget.EditText
import android.widget.FrameLayout
import androidx.annotation.StringRes
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.doOnAttach
import androidx.core.view.doOnNextLayout
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.widget.doAfterTextChanged
import androidx.core.widget.doOnTextChanged
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.findViewTreeViewModelStoreOwner
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import com.duckduckgo.app.browser.favicon.FaviconManager
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.tabs.DuckChatLaunch
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteSuggestion
import com.duckduckgo.browser.ui.PulseAnimation
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.store.AppBrandDesignUpdateToggles
import com.duckduckgo.common.ui.view.addBottomShadow
import com.duckduckgo.common.ui.view.bindIncognitoKeyboard
import com.duckduckgo.common.ui.view.setIncognitoKeyboardEnabled
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.common.utils.ViewViewModelFactory
import com.duckduckgo.common.utils.extensions.showKeyboard
import com.duckduckgo.di.android.support.AndroidSupportInjection
import com.duckduckgo.di.scopes.ViewScope
import com.duckduckgo.duckchat.api.DuckChatEntryPoint
import com.duckduckgo.duckchat.api.InputMode
import com.duckduckgo.duckchat.api.nativeinput.NativeInputState
import com.duckduckgo.duckchat.api.nativeinput.NativeInputState.InteractionLock
import com.duckduckgo.duckchat.api.nativeinput.NativeInputStateProvider
import com.duckduckgo.duckchat.impl.ChatState
import com.duckduckgo.duckchat.impl.DuckChatConstants.DUCK_AI_FEATURE_PAGE
import com.duckduckgo.duckchat.impl.DuckChatInternal
import com.duckduckgo.duckchat.impl.R
import com.duckduckgo.duckchat.impl.helper.PendingNativeFile
import com.duckduckgo.duckchat.impl.helper.PendingNativeImage
import com.duckduckgo.duckchat.impl.models.ReasoningMode
import com.duckduckgo.duckchat.impl.nativeinput.NativeInputHost
import com.duckduckgo.duckchat.impl.nativeinput.footer.NativeInputFooterCoordinator
import com.duckduckgo.duckchat.impl.nativeinput.footer.NativeInputFooterDockLayout
import com.duckduckgo.duckchat.impl.nativeinput.footer.NativeInputFooterDraft
import com.duckduckgo.duckchat.impl.nativeinput.footer.NativeInputFooterHost
import com.duckduckgo.duckchat.impl.nativeinput.footer.NativeInputFooterView
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName
import com.duckduckgo.duckchat.impl.pixel.InputSubmitMethod
import com.duckduckgo.duckchat.impl.pixel.inputScreenPixelsModeParam
import com.duckduckgo.duckchat.impl.store.DefaultTogglePosition
import com.duckduckgo.duckchat.impl.ui.AttachmentViewModel
import com.duckduckgo.duckchat.impl.ui.NativeInputModeWidgetViewModel
import com.duckduckgo.duckchat.impl.ui.nativeinput.attachment.PageContextAttachment
import com.duckduckgo.duckchat.impl.ui.nativeinput.edit.EditPromptScreenParams
import com.duckduckgo.duckchat.impl.ui.nativeinput.edit.SubmittedFile
import com.duckduckgo.duckchat.impl.ui.nativeinput.edit.SubmittedImage
import com.duckduckgo.navigation.api.GlobalActivityStarter
import com.duckduckgo.settings.api.IncognitoKeyboard
import com.duckduckgo.subscriptions.api.SubscriptionScreens.SubscriptionPurchase
import com.google.android.material.card.MaterialCardView
import com.google.android.material.tabs.TabLayout
import dev.zacsweers.metro.HasMemberInjections
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.withIndex
import kotlinx.coroutines.launch
import logcat.logcat
import org.json.JSONArray
import javax.inject.Inject

interface NativeInputWidget {

    var text: String
    var onBack: (() -> Unit)?

    /** [animate] is true when the user tapped the toggle, false when the selection was made in code. */
    var onSearchSelected: ((animate: Boolean) -> Unit)?

    /** [animate] is true when the user tapped the toggle, false when the selection was made in code. */
    var onChatSelected: ((animate: Boolean) -> Unit)?
    var onClearTextTapped: (() -> Unit)?
    var onFireButtonTapped: (() -> Unit)?
    var onStopTapped: (() -> Unit)?

    /** Fired when the input field gains or loses focus (→ submitNativeInputFocused). */
    var onInputFocusChanged: ((focused: Boolean) -> Unit)?
    var onVoiceSearchClick: (() -> Unit)?
    var onVoiceChatClick: (() -> Unit)?
    var onImageClick: (() -> Unit)?
    var onPaidTierChanged: ((isPaid: Boolean, isSubscriptionEligible: Boolean) -> Unit)?
    var onAttachmentChooserStateChanged: ((Boolean) -> Unit)?

    /** Fired when the user picks a model in the model-change flow (→ submitChangeModelAction). */
    var onChangeModelSubmitted: ((modelId: String) -> Unit)?

    /** Fired when the user asks to start using the weekly allowance (→ submitStartUsingWeeklyLimitAction). */
    var onStartUsingWeeklyLimit: (() -> Unit)?

    /** Fired when a footer asks the page to open the default model setting (→ submitOpenSettingsAction on the Default AI Model picker). */
    var onDefaultModelSettingsRequested: (() -> Unit)?

    var onCustomizeResponsesClicked: (() -> Unit)?
    val isModelMenuVisible: Boolean

    var duckAiEntryPointResolver: ((DuckChatEntryPoint) -> DuckChatEntryPoint)?

    /** The entry point reported when Duck.ai is opened or a prompt is submitted. */
    var nextDuckAiEntryPoint: DuckChatEntryPoint

    fun onBackPressed()
    fun focusInput(activity: Activity?)
    fun hasInputFocus(): Boolean
    fun clearInputFocus()
    fun requestInputFocus()
    fun beginEnterAnimationPreview(isBottom: Boolean, inputMode: NativeInputState.InputMode)
    fun endEnterAnimationPreview()
    fun selectAllText()
    fun selectChatTab()
    fun selectSearchTab()
    fun applyDefaultTogglePosition()
    fun saveLastUsedTogglePosition(isChat: Boolean)
    fun isChatTabSelected(): Boolean
    fun setVoiceSearchAvailable(available: Boolean)
    fun setVoiceChatAvailable(available: Boolean)
    fun submitMessage(message: String?)
    fun setToggleVisible(visible: Boolean)

    /**
     * Lets the host take a back press while the keyboard is up, before the keyboard closes on it. [handler] returns true
     * when it handled the press. Null, the default, leaves back to the keyboard as usual.
     */
    fun setBackBeforeKeyboardHandler(handler: (() -> Boolean)?)

    /** Whether the input nav bar is currently on screen. The toggle-row back arrow fills in as the back
     *  affordance only while the nav bar (which carries its own back arrow) is hidden. */
    fun setNavBarVisible(visible: Boolean)
    fun setFloatingSubmitContainer(container: ViewGroup)
    fun getSelectedModelId(): String?
    fun getResolvedReasoningEffort(): String?
    fun getSelectedTool(): String?
    fun clearSelectedTool()
    fun onPromptSubmitted()

    /** Block all interaction with the widget's controls and dim them, or restore. */
    fun setInteractionLocked(locked: Boolean)

    /**
     * Binds a reactive source of "should the model picker be enabled?"
     */
    fun bindModelPickerEnabledSource(source: Flow<Boolean>)
    fun getImageAttachmentsJson(): JSONArray?
    fun getFileAttachmentsJson(): JSONArray?
    fun clearAttachments()
    fun setPageContext(title: String, url: String, mimeType: String = "")
    fun clearPageContext()
    fun getPageContext(): PageContextAttachment?
    fun setContextualAttachmentActions(
        onAskAboutPage: () -> Unit,
        onPageContextRemoved: () -> Unit,
    )
    fun storePendingPrompt(query: String)
    fun configure(tabId: String, isDuckAiMode: Boolean, isBottom: Boolean, launch: DuckChatLaunch = DuckChatLaunch.Open())
    fun setOmnibarPosition(isBottom: Boolean)
    fun configureContextual(tabId: String)
    fun configureForEdit(sessionId: String)
    fun setFooterSuppressed(suppressed: Boolean)
    fun adoptEditAttachments(images: List<SubmittedImage>, files: List<SubmittedFile>, pastedTexts: List<String>)
    fun isWidgetBottom(): Boolean
    fun setWidgetPosition(isBottom: Boolean)

    /**
     * Marks a bottom position as a placement the host only shows (the New Tab Page input hanging at the Duck.ai
     * composer's place), so the field keeps the keyboard setup of the address bar it belongs to: Enter submits. False,
     * the default, keeps a real bottom address bar's setup, where Enter inserts a newline.
     */
    fun setBottomPlacementIsVisualOnly(visualOnly: Boolean)
    fun setWidgetRootView(view: View)

    fun getTextSelectionsJson(): JSONArray?
    fun getPastedTextsJson(): JSONArray?
    fun addAttachments(tabId: String, textSelection: String?, files: List<Uri>)

    /**
     * Binds a reactive source of the active chat id for this tab.
     * The widget forwards changes into the [NativeInputState] so observers can react.
     */
    fun bindChatIdSource(source: Flow<String?>)

    /** Binds a reactive source of the underlying tab's current URL. */
    fun bindCurrentUrlSource(source: Flow<String?>)

    /** Binds a reactive source for the onboarding interaction lock (see [InteractionLock]). */
    fun bindInteractionLockSource(source: Flow<InteractionLock>)

    /** Binds a reactive source for emphasising the leading fire button (rendered only in Duck.ai mode). */
    fun bindDuckAiFireButtonHighlightSource(source: Flow<Boolean>)

    fun bindAttachmentCallbacks(
        onCameraCaptureRequested: (ValueCallback<Array<Uri>>) -> Unit,
        onFilePickerRequested: (ValueCallback<Array<Uri>>, List<String>) -> Unit,
    )

    fun bindInputEvents(
        onSearchTextChanged: (String) -> Unit,
        onSearchSubmitted: (String) -> Unit,
        onChatSubmitted: (String) -> Unit,
        onInputTextEmptyChanged: (isEmpty: Boolean) -> Unit = {},
    )

    fun bindChatSuggestions(
        lifecycleOwner: LifecycleOwner,
        onChatSuggestionSelected: (String) -> Unit,
        onChatUrlSuggestionClicked: (AutoCompleteSuggestion) -> Unit,
        onSearchForQuerySubmitted: (String) -> Unit,
        onChatHistoryShortcutClicked: () -> Unit,
        onShowSuggestions: (RecyclerView.Adapter<*>) -> Unit,
        onClearSuggestions: (Boolean) -> Unit,
        onChatSuggestionDelete: (chatUrl: String) -> Unit = {},
    )

    /**
     * Re-fetches the chat-history suggestions for the current query from the source of truth.
     * No-op when the chat suggestions aren't currently active (binding not created / chat tab not selected).
     */
    fun refreshChatSuggestions()

    /** The user confirmed deleting a recent chat from the chat-autocomplete fire dialog. */
    fun onChatDeleteConfirmed()

    /** The user cancelled deleting a recent chat from the chat-autocomplete fire dialog. */
    fun onChatDeleteCancelled()

    fun asView(): View
}

@HasMemberInjections
@InjectWith(ViewScope::class)
class NativeInputModeWidget @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0,
) : ConstraintLayout(context, attrs, defStyle), NativeInputWidget, NativeInputHost, NativeInputFooterHost {

    @Inject
    lateinit var pixel: Pixel

    @Inject
    lateinit var duckChatInternal: DuckChatInternal

    @Inject
    lateinit var viewModelFactory: ViewViewModelFactory

    private val viewModel: NativeInputModeWidgetViewModel by lazy {
        ViewModelProvider(findViewTreeViewModelStoreOwner()!!, viewModelFactory)[NativeInputModeWidgetViewModel::class.java]
    }

    @Inject
    lateinit var dispatchers: DispatcherProvider

    @Inject
    lateinit var chatSuggestionsBinder: NativeInputChatSuggestionsBinder

    @Inject
    lateinit var footerCoordinator: NativeInputFooterCoordinator

    @Inject
    lateinit var nativeInputStateProvider: NativeInputStateProvider

    @Inject
    lateinit var browserMode: BrowserMode

    @Inject
    lateinit var incognitoKeyboard: IncognitoKeyboard

    @Inject
    lateinit var appBrandDesignUpdateToggles: AppBrandDesignUpdateToggles

    @Inject
    lateinit var faviconManager: FaviconManager

    @Inject
    lateinit var globalActivityStarter: GlobalActivityStarter

    private var activeTabId: String? = null

    private var newLineButton: NewLineButtonView? = null
    private var floatingSubmitContainer: ViewGroup? = null
    private var chatStateJob: Job? = null
    private var chatSuggestionsSettingJob: Job? = null
    private var chatSuggestionsJob: Job? = null
    private var tierJob: Job? = null
    private var nativeInputStateJob: Job? = null
    private var pluginsJob: Job? = null
    private var modelPickerEnabledJob: Job? = null
    private var modelPickerEnabledSource: Flow<Boolean>? = null
    private var chatIdJob: Job? = null
    private var chatIdSource: Flow<String?>? = null
    private var currentUrlJob: Job? = null
    private var currentUrlSource: Flow<String?>? = null
    private var interactionLockJob: Job? = null
    private var interactionLockSource: Flow<InteractionLock>? = null
    private var duckAiFireButtonHighlightJob: Job? = null
    private var duckAiFireButtonHighlightSource: Flow<Boolean>? = null
    private var pulseAnimation: PulseAnimation? = null
    private var editPromptJob: Job? = null
    private var chatSuggestionsUserEnabled: Boolean = true
    private var isStreaming: Boolean = false
    private var attachmentLimitExceeded: Boolean = false
    private var hasStandaloneAttachments: Boolean = false
    private var hasUploadAttachments: Boolean = false

    // Set by the manager; the toggle-row back arrow is the inverse of this (fills in while the nav bar is hidden).
    private var navBarVisible: Boolean = false
    private var nativeInputState: NativeInputState? = null
    private var chatSuggestionsBinding: NativeInputChatSuggestionsBinder.Binding? = null

    // Outlives a single suggestions presentation (survives clear() on tab switches); handed to chat-item
    // plugins so they can collect into their adapters. Cancelled in tearDownChatSuggestions().
    private var chatItemPluginScope: CoroutineScope? = null
    private var onShowSuggestions: ((RecyclerView.Adapter<*>) -> Unit)? = null
    private var onClearSuggestions: ((Boolean) -> Unit)? = null

    // Re-runs the chat-suggestions fetch for the current query. Set in bindChatSuggestions, cleared in tearDownChatSuggestions.
    private var refreshChatSuggestionsAction: (() -> Unit)? = null
    private var voiceSearchAvailable: Boolean = false
    private var voiceChatAvailable: Boolean = false
    private var termsRequired: Boolean = false
    private var widgetRoot: View? = null
    private var footerHost: NativeInputFooterView? = null
    override var onStopTapped: (() -> Unit)? = null
    override var onInputFocusChanged: ((focused: Boolean) -> Unit)? = null
    override var onChangeModelSubmitted: ((modelId: String) -> Unit)? = null
    override var onStartUsingWeeklyLimit: (() -> Unit)? = null
    override var onDefaultModelSettingsRequested: (() -> Unit)? = null
    override var onCustomizeResponsesClicked: (() -> Unit)? = null
    override var onImageClick: (() -> Unit)? = null
    override var onVoiceSearchClick: (() -> Unit)? = null
    override var onVoiceChatClick: (() -> Unit)? = null

    // Wrapper installed on the host buttons so the unified-input voice pixel fires exactly once per
    // tap, before delegating to whatever external [onVoiceChatClick] is currently set. Reads the
    // field at invocation time so re-assigning the external callback keeps working.
    private val voiceChatClickWithPixel: () -> Unit = {
        viewModel.fireVoiceTapped()
        onVoiceChatClick?.invoke()
    }

    private val voiceSearchClickWithPixel: () -> Unit = {
        if (isChatTabSelected()) {
            viewModel.fireVoiceSearchTapped()
        }
        onVoiceSearchClick?.invoke()
    }
    override var onPaidTierChanged: ((isPaid: Boolean, isSubscriptionEligible: Boolean) -> Unit)? = null
        set(value) {
            field = value
            if (value != null && isAttachedToWindow) observeTier()
        }
    override var onAttachmentChooserStateChanged: ((Boolean) -> Unit)? = null
    override var isModelMenuVisible: Boolean = false
        private set

    private var cameraCaptureCallback: ((ValueCallback<Array<Uri>>) -> Unit)? = null
    private var filePickerCallback: ((ValueCallback<Array<Uri>>, List<String>) -> Unit)? = null
    private var askAboutPageAction: (() -> Unit)? = null
    private var pageContextRemovedAction: (() -> Unit)? = null
    private var pendingPageContext: PageContextAttachment? = null
    private var pendingAttachmentsTabId: String? = null
    private var pendingTextSelection: String? = null
    private var pendingFiles: List<Uri> = emptyList()

    // adoptEditAttachments() can be called (from EditPromptActivity.onCreate) before the widget is
    // attached, when the attachment ViewModel cannot be resolved yet, so the values are held here and
    // applied by applyPendingAttachmentState().
    private var pendingAdoptedImages: List<SubmittedImage> = emptyList()
    private var pendingAdoptedFiles: List<SubmittedFile> = emptyList()
    private var pendingAdoptedPastedTexts: List<String> = emptyList()

    // True when this widget instance hosts the contextual sheet. Set in configureContextual();
    // never reset. Used to prevent the shared per-tab NativeInputStateProvider from leaking
    // BROWSER-state mutations from the main widget into the contextual UI: both widgets
    // observe the same `tabId` slot, so the contextual widget can briefly receive a state
    // with inputContext=BROWSER and toggleVisible=true/false that would otherwise show the
    // toggle row and reset the parent card's corners.
    private var isContextualWidget: Boolean = false
    private var isContextualEntry: Boolean = false

    // True when this widget instance is hosting the fullscreen edit-message surface, configured
    // via configureForEdit() against a synthetic per-tab state key rather than a real tab.
    private var isEditWidget: Boolean = false

    // Held during the enter animation so padding/bottom-row compute as if focused; without
    // it they'd flip from 4dp→8dp after focusInput and look like a second step.
    private var previewEnterFocus = false

    // The attachment plugin's ViewModel, shared through this widget's ViewModelStoreOwner. Submission
    // needs the staged attachments, and reading them from the ViewModel keeps the widget out of the
    // plugin's view.
    private val attachmentViewModel: AttachmentViewModel?
        get() = if (::viewModelFactory.isInitialized) {
            findViewTreeViewModelStoreOwner()?.let { owner ->
                ViewModelProvider(owner, viewModelFactory)[AttachmentViewModel::class.java]
            }
        } else {
            null
        }

    val inputField: EditText
    private val inputModeWidgetBack: View
    private val inputModeWidgetUnifiedBack: View
    private val inputModeSwitch: TabLayout
    private val inputModeWidgetCard: MaterialCardView
    private val inputModeWidgetLayout: View

    override var onBack: (() -> Unit)? = null
    var onSearchSent: ((String) -> Unit)? = null
    var onChatSent: ((String) -> Unit)? = null
    override var duckAiEntryPointResolver: ((DuckChatEntryPoint) -> DuckChatEntryPoint)? = null
    override var nextDuckAiEntryPoint: DuckChatEntryPoint = DuckChatEntryPoint.ADDRESS_BAR_PROMPT
        get() = duckAiEntryPointResolver?.invoke(field) ?: field
    override var onSearchSelected: ((animate: Boolean) -> Unit)? = null
    override var onChatSelected: ((animate: Boolean) -> Unit)? = null
    var onSearchTextChanged: ((String) -> Unit)? = null
    var onChatTextChanged: ((String) -> Unit)? = null
    var onInputTextEmptyChanged: ((isEmpty: Boolean) -> Unit)? = null
    override var onFireButtonTapped: (() -> Unit)? = null
    override var onClearTextTapped: (() -> Unit)? = null

    override var text: String
        get() = inputField.text.toString()
        set(value) {
            // URL restore when the Search tab is picked should work even while the composer is blocked.
            nativeInputBlock.runUnblocked { inputField.setText(value) }
            inputField.setSelection(inputField.length())
        }

    // Installed in onAttachedToWindow (after DI) and removed in onDetachedFromWindow, so we
    // never have to guard against pre-DI invocation.
    private val duckChatTabSelectedListener =
        object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                // Same rationale as the attach/detach guards: this listener only pushes shared
                // browser-wide omnibar state, which the edit widget (editing an unrelated message)
                // must not touch.
                if (isEditWidget) return
                val mode = if (tab.position == 0) InputMode.SEARCH else InputMode.DUCK_AI
                duckChatInternal.setSelectedMode(mode)
                // inputQuery tracks the shared input field, not the selected tab — the field is shared
                // between Search and Chat, so the query is the same on both. Don't reset to "" on the
                // Search tab: a chat-tab item driven by inputQuery would then go stale while Search is
                // active and flash on switch-back. displayedMode carries the tab; inputQuery the text.
                duckChatInternal.setInputQuery(currentInputQuery())
            }
            override fun onTabUnselected(tab: TabLayout.Tab?) {}
            override fun onTabReselected(tab: TabLayout.Tab?) {}
        }

    // Declared last: the configure* calls below touch the properties above, and Kotlin runs
    // initializers in declaration order.
    init {
        LayoutInflater.from(context).inflate(R.layout.view_native_input_mode_switch_widget, this, true)

        inputField = findViewById(R.id.inputField)
        inputModeWidgetBack = findViewById(R.id.inputModeWidgetBack)
        inputModeWidgetUnifiedBack = findViewById(R.id.inputModeUnifiedBack)
        inputModeSwitch = findViewById(R.id.inputModeSwitch)
        inputModeWidgetCard = findViewById(R.id.inputModeWidgetCard)
        inputModeWidgetLayout = findViewById(R.id.inputModeWidgetLayout)

        configureClickListeners()
        configureInputBehavior()
        configureTabBehavior()
        applyModeSpecificInputBehaviour(isSearchTab = true)
        inputField.bindIncognitoKeyboard { isIncognitoKeyboardEnabled() }
        configureShadow()
    }

    private fun configureClickListeners() {
        inputModeWidgetBack.setOnClickListener { onBackPressed() }
        inputModeWidgetUnifiedBack.setOnClickListener { onBackPressed() }
    }

    private fun configureInputBehavior() =
        with(inputField) {
            setHorizontallyScrolling(true)

            doOnTextChanged { text, _, _, _ ->
                val liveQuery = inputField.text.getTextToSubmit()?.toString().orEmpty()
                // Keep inputQuery in sync with the shared input field on every keystroke, regardless of
                // the active tab, so a chat-tab item driven by it settles while the Search tab is
                // active and is already correct when the Chat tab re-renders (no flash on switch-back).
                // Guard on attach: duckChatInternal is injected in onAttachedToWindow, but the field can
                // be set before then (e.g. omnibar prefill); onAttachedToWindow publishes the initial
                // query, so nothing is lost by skipping the pre-attach changes here.
                if (isAttachedToWindow && !isEditWidget) {
                    duckChatInternal.setInputQuery(liveQuery)
                }
                when (inputModeSwitch.selectedTabPosition) {
                    0 -> onSearchTextChanged?.invoke(liveQuery)
                    1 -> onChatTextChanged?.invoke(liveQuery)
                }

                val isNullOrEmpty = text.isNullOrEmpty()
                onInputTextEmptyChanged?.invoke(isNullOrEmpty)
            }

            doAfterTextChanged { text ->
                text?.let { removeFormatting(text) }
            }
        }

    private fun removeFormatting(text: Editable) {
        val spans =
            buildList<Any> {
                addAll(text.getSpans(0, text.length, CharacterStyle::class.java))
                addAll(text.getSpans(0, text.length, ParagraphStyle::class.java))
                addAll(text.getSpans(0, text.length, URLSpan::class.java))
                addAll(text.getSpans(0, text.length, ImageSpan::class.java))
            }.filter { span ->
                (text.getSpanFlags(span) and Spanned.SPAN_COMPOSING) == 0
            }

        if (spans.isNotEmpty()) {
            spans.forEach(text::removeSpan)
            // Remove trailing newlines
            text.delete(text.indexOfLast { it != '\n' } + 1, text.length)
        }
    }

    private fun configureTabBehavior() {
        inputModeSwitch.addOnTabSelectedListener(
            object : TabLayout.OnTabSelectedListener {
                override fun onTabSelected(tab: TabLayout.Tab) {
                    val isSearchTab = tab.position == 0
                    applyModeSpecificInputBehaviour(isSearchTab = isSearchTab)
                    val userTapped = !selectingTabInCode && !syncingTabFromState
                    when (tab.position) {
                        0 -> onSearchSelected?.invoke(userTapped)
                        1 -> onChatSelected?.invoke(userTapped)
                    }
                }

                override fun onTabUnselected(tab: TabLayout.Tab?) {}

                override fun onTabReselected(tab: TabLayout.Tab?) {}
            },
        )
    }

    private fun applyModeSpecificInputBehaviour(isSearchTab: Boolean) {
        inputField.apply {
            if (isSearchTab) {
                hint = context.getString(R.string.input_screen_search_hint)
                imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_ACTION_GO
                setIncognitoKeyboardEnabled(isIncognitoKeyboardEnabled())
                setRawInputType(
                    InputType.TYPE_CLASS_TEXT or
                        InputType.TYPE_TEXT_VARIATION_URI or
                        InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
                )
                minLines = 1
                maxLines = 1
                setHorizontallyScrolling(true)
            } else {
                setHorizontallyScrolling(true)
                applyChatInputType()
                minLines = CHAT_MIN_LINES
                maxLines = CHAT_MIN_LINES
            }
            post {
                // The line count changes between modes, and an unfocused field never scrolls its cursor back into
                // view, so it would keep the old mode's vertical offset and draw its text under the toggle.
                scrollTo(scrollX, 0)
                requestLayout()
            }
        }
        (context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).restartInput(inputField)
    }

    // init configures the input before injection, so it keeps the incognito keyboard until the input field attaches and reads it again.
    private fun isIncognitoKeyboardEnabled(): Boolean {
        if (!::incognitoKeyboard.isInitialized || !::browserMode.isInitialized) return true
        return incognitoKeyboard.shouldRequestIncognitoKeyboard(browserMode)
    }

    private fun configureShadow() {
        if (Build.VERSION.SDK_INT >= 28) {
            inputModeWidgetCard.addBottomShadow()
        }
    }

    private fun currentInputQuery(): String = inputField.text.getTextToSubmit()?.toString().orEmpty()

    private fun CharSequence.getTextToSubmit(): CharSequence? {
        val text = this.trim()
        return text.ifBlank { null }
    }

    override fun onBackPressed() {
        onBack?.invoke()
        val params = inputScreenPixelsModeParam(isSearchMode = inputModeSwitch.selectedTabPosition == 0)
        pixel.fire(DuckChatPixelName.DUCK_CHAT_EXPERIMENTAL_OMNIBAR_BACK_BUTTON_PRESSED, parameters = params)
    }

    override fun clearInputFocus() {
        inputField.clearFocus()
    }

    override fun selectAllText() {
        inputField.selectAll()
    }

    override fun isChatTabSelected(): Boolean = inputModeSwitch.selectedTabPosition == 1

    fun submitAsChat(): Boolean {
        val textToSubmit = inputField.text.getTextToSubmit()?.toString() ?: return false
        onChatSent?.invoke(textToSubmit)
        inputField.clearFocus()
        return true
    }

    fun printNewLine() {
        if (nativeInputBlock.isBlocked) return
        val currentText = inputField.text.toString()
        val selectionStart = inputField.selectionStart
        val selectionEnd = inputField.selectionEnd
        val newText = currentText.substring(0, selectionStart) + "\n" + currentText.substring(selectionEnd)
        text = newText
        inputField.setSelection(selectionStart + 1)
    }

    override fun onAttachedToWindow() {
        AndroidSupportInjection.inject(this)
        super.onAttachedToWindow()
        inputModeSwitch.addOnTabSelectedListener(duckChatTabSelectedListener)
        if (!isEditWidget) {
            // The edit widget's mode/query are the message being edited, not the shared browser-wide
            // omnibar state that this drives (NewTabPageView, wide-event data): pushing it here would
            // stomp whatever the real omnibar widget legitimately has showing underneath.
            val mode = if (inputModeSwitch.selectedTabPosition == 0) InputMode.SEARCH else InputMode.DUCK_AI
            duckChatInternal.setSelectedMode(mode)
            duckChatInternal.setInputQuery(currentInputQuery())
        }
        setupPlugins()
        viewModel.setFooterInputFocused(inputField.hasFocus())
        bindFooter()
        applyPendingAttachmentState()
        observeModelPickerEnabledSource()
        observeChatIdSource()
        observeCurrentUrlSource()
        observeInteractionLockSource()
        observeDuckAiFireButtonHighlightSource()
        applyNativeStyling()
        observeChatState()
        observeChatSuggestionsEnabled()
        observeNativeInputState()
        observeEditPromptRequests()
        bindLeadingFireButtonClick()
        if (onPaidTierChanged != null) observeTier()
    }

    /**
     * The leading fire menu lives as a sibling of this widget in the bottom omnibar
     * (see input_mode_widget_card_view.xml), so the widget wires its click to [onFireButtonTapped].
     */
    private fun bindLeadingFireButtonClick() {
        leadingFireButtonView()?.setOnClickListener { onFireButtonTapped?.invoke() }
    }

    /**
     * Walk up the view hierarchy looking for the leading fire menu. The button is a
     * sibling-of-an-ancestor rather than a direct sibling of this widget — in the bottom-bar
     * layout it lives outside the MaterialCardView that wraps this widget — so a single
     * `parent.findViewById` isn't enough.
     */
    private fun leadingFireButtonView(): View? {
        var current: android.view.ViewParent? = parent
        while (current is ViewGroup) {
            current.findViewById<View?>(R.id.inputFieldFireIconMenu)?.let { return it }
            current = current.parent
        }
        return null
    }

    private fun currentPluginContext(): NativeInputState.InputContext =
        if (isContextualWidget) {
            NativeInputState.InputContext.DUCK_AI_CONTEXTUAL
        } else {
            nativeInputState?.inputContext ?: NativeInputState.InputContext.BROWSER
        }

    private fun setupPlugins() {
        pluginsJob?.cancel()
        val scope = findViewTreeLifecycleOwner()?.lifecycleScope ?: return
        pluginsJob = scope.launch {
            launch { viewModel.termsRequired.collect(::onTermsRequiredChanged) }
            launch {
                viewModel.plugins.collect { plugins ->
                    val pluginContext = currentPluginContext()
                    for (plugin in plugins) {
                        // A plugin declares which input contexts it renders in; skip it on the others. This
                        // replaces the old per-container skip (e.g. start-chat has no place in the contextual
                        // sheet). Edit-surface suppression stays per-view via NativeInputHost.isEditSurface().
                        if (pluginContext !in plugin.supportedContexts) continue
                        val container = findViewById<FrameLayout?>(plugin.containerId) ?: continue
                        val pluginView = plugin.createView(context, this@NativeInputModeWidget)
                        container.removeAllViews()
                        container.addView(pluginView)
                        if (plugin.containerId != R.id.startChatContainer) {
                            container.isVisible = isChatTabSelected() && !isEditWidget
                        }
                    }
                }
            }
        }
    }

    override fun bindAttachmentCallbacks(
        onCameraCaptureRequested: (ValueCallback<Array<Uri>>) -> Unit,
        onFilePickerRequested: (ValueCallback<Array<Uri>>, List<String>) -> Unit,
    ) {
        cameraCaptureCallback = onCameraCaptureRequested
        filePickerCallback = onFilePickerRequested
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE) viewModel.onInputWindowShown() else viewModel.onInputWindowHidden()
    }

    override fun onDetachedFromWindow() {
        inputModeSwitch.removeOnTabSelectedListener(duckChatTabSelectedListener)
        if (!isEditWidget) {
            // See the matching guard in onAttachedToWindow: the edit widget must not reset the shared
            // browser-wide omnibar state, or it would blank out whatever the real omnibar has showing.
            duckChatInternal.setSelectedMode(InputMode.SEARCH)
            duckChatInternal.setInputQuery("")
        }
        viewModel.setFooterInputFocused(false)
        footerHost?.unbind()
        super.onDetachedFromWindow()
        chatStateJob?.cancel()
        chatStateJob = null
        chatSuggestionsSettingJob?.cancel()
        chatSuggestionsSettingJob = null
        tierJob?.cancel()
        tierJob = null
        nativeInputStateJob?.cancel()
        nativeInputStateJob = null
        pluginsJob?.cancel()
        pluginsJob = null
        modelPickerEnabledJob?.cancel()
        modelPickerEnabledJob = null
        chatIdJob?.cancel()
        chatIdJob = null
        currentUrlJob?.cancel()
        currentUrlJob = null
        interactionLockJob?.cancel()
        interactionLockJob = null
        duckAiFireButtonHighlightJob?.cancel()
        duckAiFireButtonHighlightJob = null
        pulseAnimation?.stop()
        editPromptJob?.cancel()
        editPromptJob = null
        widgetRoot = null
        newLineButton = null
        tearDownChatSuggestions()
    }

    override fun setWidgetRootView(view: View) {
        widgetRoot = view
    }

    private fun observeChatState() {
        var isFocussed = false

        chatStateJob?.cancel()
        chatStateJob = viewModel.chatState
            .withIndex()
            .onEach { (index, state) ->
                setChatStreaming(state == ChatState.STREAMING || state == ChatState.LOADING)
                // The state current at (re)subscription can have changed while the widget was off screen, so it
                // still resyncs streaming. Only later changes hide or show the input.
                if (index == 0) return@onEach
                when (state) {
                    ChatState.HIDE -> {
                        isFocussed = hasInputFocus()
                        hideKeyboard()
                        clearInputFocus()
                        widgetRoot?.visibility = GONE
                    }
                    ChatState.SHOW -> {
                        widgetRoot?.visibility = VISIBLE
                        if (isFocussed) {
                            requestInputFocus()
                            showKeyboard()
                        }
                    }
                    else -> {}
                }
            }
            .launchIn(findViewTreeLifecycleOwner()?.lifecycleScope ?: return)
    }

    private fun isSearchMode() = !isChatTabSelected()

    private fun applyNativeStyling() {
        setBackgroundColor(Color.TRANSPARENT)
        hideInputFieldBackground()
        removeMargins()
        applyTrailingButtonMargin()
        configureMainButtonsVisibility()
        configureBottomRowFocusVisibility()
        hookEditorActionPixels()
        inputField.doOnTextChanged { _, _, _, _ ->
            // Only publish once attached: the ViewModel is resolved from the view tree, and the host
            // can set text before the widget is added (e.g. omnibar prefill). configure() re-pushes a
            // snapshot on attach, so the pre-attach value is not lost.
            if (isAttachedToWindow) viewModel.setHasText(inputField.text?.isNotEmpty() == true)
            updateNewLineButtonVisibility()
        }
    }

    /**
     * Re-wraps the IME editor-action listener (originally set by the base class in init) to also
     * fire the omnibar keyboard-go pixel. The submit path is unchanged: we call [submitMessage] and
     * return true exactly when the base class would (IME_ACTION_GO, or a hardware Enter when the
     * widget submits on hardware Enter), so downstream behaviour is not affected. keyboard_go fires
     * for both submit triggers, matching the base. (floating_return is the new-line button, wired in
     * setFloatingSubmitContainer, not a keyboard event.)
     */
    private fun hookEditorActionPixels() {
        inputField.setOnEditorActionListener { _, actionId, keyEvent ->
            if (nativeInputBlock.isBlocked) return@setOnEditorActionListener true
            val isHardwareEnter =
                (keyEvent?.keyCode == KeyEvent.KEYCODE_ENTER || keyEvent?.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER) &&
                    keyEvent.action == KeyEvent.ACTION_DOWN

            if (actionId == EditorInfo.IME_ACTION_GO || (isHardwareEnter && shouldSubmitOnHardwareEnter())) {
                submitMessage(message = null, submitMethod = InputSubmitMethod.ENTER)
                viewModel.fireKeyboardGoPressed(isSearchMode())
                true
            } else {
                false
            }
        }
    }

    private fun configureBottomRowFocusVisibility() {
        updateBottomRowVisibility()
        applyVerticalPaddingForFocus()
        inputField.onFocusChangeListener = View.OnFocusChangeListener { _, hasFocus ->
            viewModel.setFooterInputFocused(hasFocus)
            onInputFocusChanged?.invoke(hasFocus)
            // Toggle visibility is intentionally NOT updated here: it's owned by applyState
            // (state-driven) and by NativeInputManager.setToggleVisible (keyboard-visibility
            // driven on duck.ai). Re-evaluating it from the focus listener would race with
            // setToggleVisible — e.g. re-show the toggle after the keyboard has been dismissed.
            // Only animate on focus-gain — focus-loss pairs with an instant setToggleVisible hide,
            // and animating the padding shrink afterwards looks like a two-step collapse.
            if (hasFocus) {
                beginFocusTransition()
                reassertContextualPluginVisibility()
            } else if (isDuckAiPageContext()) {
                hideKeyboard()
            }
            updateBottomRowVisibility()
            applyVerticalPaddingForFocus()
            nativeInputState?.let { updateFireButtonVisibility(it) }
        }
    }

    private fun beginFocusTransition() {
        val root = parent as? ViewGroup ?: return
        TransitionManager.beginDelayedTransition(
            root,
            AutoTransition().apply { duration = FOCUS_TRANSITION_DURATION_MS },
        )
    }

    private fun updateBottomRowVisibility() {
        val bottomRow = findViewById<View?>(R.id.inputModeWidgetBottomRow) ?: return
        val suppress = nativeInputState?.shouldSuppressBottomRow() == true
        val visible = isChatTabSelected() &&
            (inputField.hasFocus() || previewEnterFocus || isEditWidget) &&
            !isStreaming &&
            !suppress
        bottomRow.visibility = if (visible) VISIBLE else GONE
    }

    /**
     * In the contextual sheet the widget is reused across the sheet being hidden and shown again;
     * on reopen the bottom-row plugin containers can end up hidden (their visibility is set once when
     * plugins first load and isn't restored on reuse). Re-assert them here, from the focus path so the
     * change rides the focus layout transition and re-measures. Scoped to the contextual widget so the
     * omnibar is untouched. The model picker is gated on its enabled state so it stays hidden mid-chat.
     */
    private fun reassertContextualPluginVisibility() {
        if (!isContextualWidget) return
        val onChatTab = isChatTabSelected()
        findViewById<View?>(R.id.attachButtonContainer)?.isVisible = onChatTab
        findViewById<View?>(R.id.optionsButtonContainer)?.isVisible = onChatTab
        findViewById<View?>(R.id.modelPickerContainer)?.isVisible = onChatTab && viewModel.modelPickerEnabled.value
    }

    private fun updateToggleVisibilityForState() {
        if (isDuckAiPageContext()) return
        applyToggleVisibility(nativeInputState?.toggleVisible ?: false)
    }

    private fun applyToggleVisibility(visible: Boolean) {
        // Contextual sheet always hides the toggle row, regardless of what state the per-tab
        // store emits — the main widget can publish toggleVisible=true for the same tabId.
        // Edit mode has no mode switch at all.
        val effective = visible && !isContextualWidget && !isEditWidget
        findViewById<View?>(R.id.inputModeSwitchRow)?.visibility = if (effective) VISIBLE else GONE
    }

    private fun applyVerticalPaddingForFocus() {
        val expanded = usesExpandedVerticalPadding(
            state = nativeInputState,
            isFocused = inputField.hasFocus() || previewEnterFocus,
        )
        val verticalPadAttr = if (expanded) {
            com.duckduckgo.mobile.android.R.dimen.keyline_2
        } else {
            com.duckduckgo.mobile.android.R.dimen.keyline_1
        }
        val verticalPad = resources.getDimensionPixelSize(verticalPadAttr)
        setPadding(paddingLeft, verticalPad, paddingRight, verticalPad)
    }

    private fun isDuckAiPageContext(): Boolean = nativeInputState?.let {
        it.inputContext == NativeInputState.InputContext.DUCK_AI ||
            it.inputContext == NativeInputState.InputContext.DUCK_AI_CONTEXTUAL
    } ?: false

    override fun setVoiceSearchAvailable(available: Boolean) {
        voiceSearchAvailable = available
        // The host binds voice availability before the widget is attached; publish only once attached
        // (configure() re-pushes a snapshot on attach). The ViewModel is resolved from the view tree.
        if (isAttachedToWindow) viewModel.setVoiceSearchAvailable(available)
    }

    override fun setVoiceChatAvailable(available: Boolean) {
        voiceChatAvailable = available
        if (isAttachedToWindow) viewModel.setVoiceChatAvailable(available)
    }

    private fun updateNewLineButtonVisibility() {
        val isBrowserContext = nativeInputState?.inputContext == NativeInputState.InputContext.BROWSER
        val hasText = inputField.text.isNotBlank()
        val visible = (isBrowserContext || isEditWidget) && isChatTabSelected() && hasText && !isStreaming && !attachmentLimitExceeded
        // Only the top-bar floating row hosts the new-line button. Bottom-bar mode has no
        // on-screen new-line; carriage return there is the IME enter key while on a Duck.ai
        // page (see `applyChatInputType`: IME_ACTION_NONE + TYPE_TEXT_FLAG_MULTI_LINE).
        newLineButton?.setNewLineVisible(visible)
    }

    private fun applyState(incomingState: NativeInputState) {
        // The contextual sheet is always a Duck.ai chat surface, but the shared per-tab state store can
        // carry a browser/search state written by the main omnibar widget (e.g. for search-only users).
        // Force the Duck.ai context/toggle here so the contextual widget never renders that search state,
        // which would otherwise flip the tab off "chat" (hiding the chat-tab controls).
        val state = if (isContextualWidget) {
            incomingState.copy(
                inputContext = NativeInputState.InputContext.DUCK_AI_CONTEXTUAL,
                toggleSelection = NativeInputState.ToggleSelection.DUCK_AI,
            )
        } else {
            incomingState
        }
        val previousState = nativeInputState
        val firstStateEmission = previousState == null
        val contextChanged = previousState?.inputContext != state.inputContext
        // Only a position change that changes what Enter does needs the keyboard set up again.
        val bottomEnterBehaviour = usesBottomEnterBehaviour(state.isBottom, bottomPlacementIsVisualOnly)
        val positionChanged = appliedBottomEnterBehaviour != bottomEnterBehaviour
        appliedBottomEnterBehaviour = bottomEnterBehaviour
        // chatId flips from null to non-null when a chat is created; the hint depends on it
        // (see `applyChatInputType`), so re-apply the input type to swap the placeholder.
        val chatIdChanged = previousState?.chatId != state.chatId
        nativeInputState = state
        setToggleMatchParent()
        updateToggleVisibility(inputModeSwitch, state)
        updateBackButtons(state)
        updateFireButtonVisibility(state)
        updateDuckAiFireButtonHighlight(state)
        setInteractionLocked(state.interactionLock != InteractionLock.Unlocked)
        updateBottomRowVisibility()
        applyVerticalPaddingForFocus()
        updateNewLineButtonVisibility()
        applyOmnibarShape()
        if (!isChatTabSelected()) {
            val searchOnly = state.inputMode == NativeInputState.InputMode.SEARCH_ONLY &&
                state.inputContext == NativeInputState.InputContext.BROWSER
            // Search-only browser input uses the shorter "Search" placeholder.
            val searchHint = if (searchOnly) R.string.input_screen_search_only_hint else R.string.input_screen_search_hint
            inputField.hint = context.getString(searchHint)
        }
        // Re-apply chat input type whenever the inputs to `applyChatInputType` (context, position,
        // chatId) change, or on the first emission. This corrects stale IME setup from a tab listener
        // that fired before the state-flow caught up.
        if ((firstStateEmission || contextChanged || positionChanged || chatIdChanged) && isChatTabSelected()) {
            inputField.applyChatInputType()
            (context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).restartInput(inputField)
        }
    }

    private fun updateSelectedTab(toggle: TabLayout, state: NativeInputState) {
        val target = when (val sync = toggleSelectionSync.onState(state)) {
            is ToggleSync.KeepPick -> {
                viewModel.setToggleSelection(sync.selection)
                return
            }
            is ToggleSync.Follow -> sync.selection
        }
        val targetIndex = if (target == NativeInputState.ToggleSelection.DUCK_AI) 1 else 0
        if (toggle.selectedTabPosition != targetIndex) {
            syncingTabFromState = true
            try {
                toggle.getTabAt(targetIndex)?.select()
            } finally {
                syncingTabFromState = false
            }
        }
    }

    // A selection copied from state must not be written back to it. The state can be a stale replay from this tab's
    // previous input (a new widget reads it before configure()'s reset lands), and writing it back would make that
    // stale selection win over the reset and over an explicit pick.
    private var syncingTabFromState = false

    private val toggleSelectionSync = ToggleSelectionSync()

    private fun updateToggleVisibility(toggle: TabLayout, state: NativeInputState) {
        // Always sync the TabLayout selection to state.toggleSelection so a tab switch (which
        // resets the stored selection via configure()) doesn't leave the previous tab's position
        // showing. updateSelectedTab is a no-op when current and target match.
        updateSelectedTab(toggle, state)
        updateToggleVisibilityForState()
    }

    private fun updateBackButtons(state: NativeInputState) {
        inputModeWidgetBack.visibility =
            if (state.shouldShowToggleRowBack(navBarVisible, isEditing = isEditWidget)) VISIBLE else GONE
        inputModeWidgetUnifiedBack.visibility =
            if (state.shouldShowCardRowBack(isEditing = isEditWidget)) VISIBLE else GONE
        inputModeWidgetBack.setBackgroundResource(
            com.duckduckgo.mobile.android.R.drawable.selectable_circular_container_ripple,
        )
    }

    /**
     * In a fullscreen Duck.ai chat the fire button sits in the bottom omnibar layout
     * (sibling to this widget, see input_mode_widget_card_view.xml).
     *
     * The leading fire is additionally hidden while the input field has focus — the user is
     * typing and the chrome around the input should yield space to the keyboard / input area.
     */
    private fun updateFireButtonVisibility(state: NativeInputState) {
        // The leading fire lives only in the bottom omnibar's layout row; the unified wrapper now carries
        // the view in both positions, so gate on position to keep it bottom-only as before.
        val showLeading = isWidgetBottom() && state.shouldShowLeadingFireButton(isEditing = isEditWidget) && !inputField.hasFocus()
        leadingFireButtonView()?.visibility = if (showLeading) VISIBLE else GONE
    }

    // Onboarding rendering for the leading (Duck.ai) fire button. The lock/dim comes from interactionLock; the
    // pulse is driven independently by duckAiFireButtonHighlighted.
    // Locked -> dimmed/disabled; LockedExceptDuckAiFireButton / Unlocked -> interactive. Pulse iff highlighted.
    private fun updateDuckAiFireButtonHighlight(state: NativeInputState) {
        val fireMenu = leadingFireButtonView() ?: return
        val fireIcon = fireMenu.findViewById<View?>(R.id.inputFieldFireIconImageview)
        val fireButtonLocked = state.interactionLock == InteractionLock.Locked
        fireMenu.isEnabled = !fireButtonLocked
        // The whole-widget dim from setInteractionLocked can't reach this view, because it lives in a sibling layout
        fireMenu.alpha = if (fireButtonLocked) LOCKED_FIRE_ALPHA else 1f
        when {
            !state.duckAiFireButtonHighlighted || !fireMenu.isVisible || fireIcon == null -> pulseAnimation?.stop()
            fireIcon.height > 0 -> ensurePulseAnimation(fireIcon)?.playOn(fireIcon)
            else -> fireIcon.doOnNextLayout { nativeInputState?.let { updateDuckAiFireButtonHighlight(it) } }
        }
    }

    private fun ensurePulseAnimation(view: View): PulseAnimation? {
        if (pulseAnimation == null) pulseAnimation = view.findViewTreeLifecycleOwner()?.let { PulseAnimation(it) }
        return pulseAnimation
    }

    private fun removeMargins() {
        // Keeps the text aligned with the bottom row icon glyphs
        inputField.updateLayoutParams<MarginLayoutParams> {
            marginStart = resources.getDimensionPixelSize(R.dimen.nativeInputFieldStartMargin)
        }
        findViewById<FrameLayout?>(R.id.attachButtonContainer)?.updateLayoutParams<MarginLayoutParams> {
            marginStart = 0
        }
    }

    private fun applyTrailingButtonMargin() {
        inputModeWidgetLayout.updateLayoutParams<MarginLayoutParams> {
            marginEnd = resources.getDimensionPixelSize(R.dimen.nativeInputModeWidgetMarginHorizontal)
        }
    }

    private fun hideInputFieldBackground() {
        findViewById<View?>(R.id.backgroundLayer)?.setBackgroundColor(Color.TRANSPARENT)
        inputModeWidgetCard.apply {
            setCardBackgroundColor(Color.TRANSPARENT)
            strokeWidth = 0
            cardElevation = 0f
            elevation = 0f
            outlineProvider = null
        }
    }

    private fun setToggleMatchParent() {
        // The toggle now lives inside the card's vertical LinearLayout with match_parent
        // width and 8dp horizontal margins, so it fills the card width automatically.
        inputModeSwitch.tabMode = TabLayout.MODE_FIXED
        inputModeSwitch.tabGravity = TabLayout.GRAVITY_FILL
    }

    private fun configureMainButtonsVisibility() {
        applyTabUi()
        inputModeSwitch.addOnTabSelectedListener(
            object : TabLayout.OnTabSelectedListener {
                override fun onTabSelected(tab: TabLayout.Tab) {
                    applyTabUi()
                    // Only fire mode_switched when the toggle is visible (i.e. user-driven); programmatic
                    // tab changes via applyState / selectChatTab / selectSearchTab run while toggleVisible
                    // is false and must not fire the pixel. This mirrors pushToggleSelectionIfUserDriven().
                    if (nativeInputState?.toggleVisible == true) {
                        val directionToSearch = tab.position == 0
                        val hadText = inputField.text?.isNotBlank() == true
                        viewModel.fireModeSwitched(directionToSearch, hadText)
                    }
                    pushToggleSelectionIfUserDriven()
                    refreshTabDependentButtons()
                }
                override fun onTabUnselected(tab: TabLayout.Tab) {}
                override fun onTabReselected(tab: TabLayout.Tab) {
                    applyTabUi()
                    pushToggleSelectionIfUserDriven()
                    refreshTabDependentButtons()
                }
            },
        )
    }

    // send and new-line both gate on `isChatTabSelected()`. Voice buttons re-evaluate on tab
    // change via NativeInputManager's `onSearchSelected`/`onChatSelected` hooks (which call
    // `setVoice*Available`), but send and new-line have no such external trigger, so without
    // this their visibility stays stale across tab switches.
    private fun refreshTabDependentButtons() {
        updateNewLineButtonVisibility()
    }

    // Only propagate the TabLayout selection into NativeInputState when the toggle row is actually
    // visible — i.e. the change came from a user tap. Programmatic selections from paths like
    // applyDefaultTogglePosition() can run for SEARCH_ONLY users (toggle hidden); pushing those
    // would make the chat-tab selection sticky in state and prevent updateSelectedTab() from
    // reverting it to the context-derived default when applyState() next fires.
    private fun pushToggleSelectionIfUserDriven() {
        if (syncingTabFromState) return
        val selection = if (isChatTabSelected()) {
            NativeInputState.ToggleSelection.DUCK_AI
        } else {
            NativeInputState.ToggleSelection.SEARCH
        }
        toggleSelectionSync.selectionToStore(selection, nativeInputState)?.let(viewModel::setToggleSelection)
    }

    private fun EditText.applyChatInputType() {
        // Placeholder depends on whether a chat already exists (see `NativeInputState.chatHintRes`):
        // a fresh Duck.ai page starts a new chat and gets "Ask anything privately…" until a chat is
        // created and `chatId` is populated, at which point it becomes "Reply…".
        hint = context.getString((nativeInputState ?: NativeInputState.zero()).chatHintRes())
        // Enter inserts a newline when we're on a Duck.ai chat page (existing behavior) or when
        // the widget sits in bottom-bar position with the Duck.ai toggle selected. Bottom-bar
        // mode has no on-screen new-line button, so the IME enter key is the only carriage-
        // return affordance there. We read position from `isWidgetBottom()` (state-driven), and
        // `applyState` re-fires this on the first state emission / position change so a stale
        // value at tab-selection time gets corrected via `restartInput`.
        val newLineOnEnter = newLineOnEnter(
            isDuckAiPage = isDuckAiPageContext(),
            usesBottomEnterBehaviour = usesBottomEnterBehaviour(),
            termsBlockSubmit = termsAreBlockingKeyboardSubmit(),
        )
        imeOptions = chatImeOptions(newLineOnEnter)
        setIncognitoKeyboardEnabled(isIncognitoKeyboardEnabled())
        setRawInputType(chatInputType(newLineOnEnter))
        setHorizontallyScrolling(false)
    }

    private fun shouldSubmitOnHardwareEnter(): Boolean =
        !(
            isChatTabSelected() &&
                newLineOnEnter(isDuckAiPageContext(), usesBottomEnterBehaviour(), termsAreBlockingKeyboardSubmit())
            )

    // The edit surface never shows Ask, so it keeps submitting from the keyboard.
    private fun termsAreBlockingKeyboardSubmit(): Boolean = termsRequired && !isEditWidget

    private fun onTermsRequiredChanged(required: Boolean) {
        if (termsRequired == required) return
        termsRequired = required
        if (!isChatTabSelected()) return
        inputField.applyChatInputType()
        (context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).restartInput(inputField)
    }

    override fun submitMessage(message: String?) = submitMessage(message, InputSubmitMethod.OTHER)

    private fun submitMessage(
        message: String?,
        submitMethod: InputSubmitMethod,
    ) {
        if (message == null && isChatTabSelected() && attachmentLimitExceeded) {
            logcat { "submitMessage: suppressed - attachment limit exceeded" }
            return
        }
        // Capture text presence before any clearFocus / submission mutates the field.
        val hasText = !(message ?: inputField.text?.toString()).isNullOrBlank()
        if (message == null && inputField.text.isNullOrBlank() && hasStandaloneAttachments && isChatTabSelected()) {
            fireSubmissionPixels(hasText = hasText, submitMethod = submitMethod)
            onChatSent?.invoke("")
            inputField.clearFocus()
        } else {
            // super routes to onChatSent (chat tab) or onSearchSent (search tab) only when there is
            // non-blank text. Fire the chat-submission pixels only for the chat-tab + has-text case so
            // we never fire for a search submit nor for a no-op blank submit.
            if (isChatTabSelected() && hasText) {
                fireSubmissionPixels(hasText = true, submitMethod = submitMethod)
            }
            // Routes to onChatSent (chat tab) or onSearchSent (search tab), and only when there is
            // non-blank text to submit.
            val text = message?.also { text = it } ?: inputField.text
            val textToSubmit = text.getTextToSubmit()?.toString()
            if (textToSubmit != null) {
                if (inputModeSwitch.selectedTabPosition == 0) {
                    viewModel.fireOmnibarQuerySubmitted(textToSubmit)
                    onSearchSent?.invoke(textToSubmit)
                } else {
                    onChatSent?.invoke(textToSubmit)
                }
                inputField.clearFocus()
            }
        }
        hideKeyboard()
    }

    private fun fireSubmissionPixels(
        hasText: Boolean,
        submitMethod: InputSubmitMethod,
    ) {
        val hasImageAttachment = attachmentViewModel?.getImageAttachments()?.isNotEmpty() == true
        val hasFileAttachment = attachmentViewModel?.getFileAttachments()?.isNotEmpty() == true
        viewModel.fireSubmissionPixels(
            hasText = hasText,
            hasImageAttachment = hasImageAttachment,
            hasFileAttachment = hasFileAttachment,
            addressBarEntryPoint = nextDuckAiEntryPoint,
            submitMethod = submitMethod,
            isContextualEntry = isContextualEntry,
        )
        // Fires alongside prompt_submitted, but only when the input is in a Duck.ai chat context
        // (a prompt sent from within an active chat) — not omnibar submissions that start a new chat.
        if (isDuckAiPageContext()) {
            viewModel.fireSentPromptInChat()
        }
    }

    override fun focusInput(activity: Activity?) {
        inputField.requestFocus()
        if (activity != null) activity.showKeyboard(inputField) else showKeyboard()
    }

    override fun hasInputFocus(): Boolean = inputField.hasFocus()

    override fun requestInputFocus() {
        if (!inputField.hasFocus()) {
            inputField.requestFocus()
        }
    }

    override fun beginEnterAnimationPreview(isBottom: Boolean, inputMode: NativeInputState.InputMode) {
        doOnAttach {
            if (inputField.hasFocus()) return@doOnAttach
            if (nativeInputState == null) {
                // Apply the synchronously-readable per-tab state so toggle-row visibility etc.
                // are in their final positions before the enter animation measures the widget.
                // Falling back to NativeInputState.zero() defaults toggle visible, which causes
                // a measure-then-snap jump on tabs whose real state hides the toggle (e.g.
                // SEARCH_ONLY or DUCK_AI_CONTEXTUAL). Fall back to a position-only seed only
                // if the state provider hasn't been injected yet.
                val publishedState = activeTabId
                    ?.takeIf { ::nativeInputStateProvider.isInitialized }
                    ?.let { nativeInputStateProvider.stateForTab(it).value }
                applyState(
                    (publishedState ?: NativeInputState.zero()).copy(
                        inputMode = inputMode,
                        inputPosition = if (isBottom) NativeInputState.InputPosition.BOTTOM else NativeInputState.InputPosition.TOP,
                    ),
                )
            }
            previewEnterFocus = true
            updateBottomRowVisibility()
            applyVerticalPaddingForFocus()
            // Bottom omnibar only: trigger the IME slide-up now so it overlaps the enter animation —
            // the activity shrinks (and the widget's bottom-anchored FrameLayout slides up) alongside
            // the widget's expansion instead of pushing it up afterwards as a second step. Top omnibar
            // keyboard position is independent of the widget, so its show stays deferred to focusInput
            // in onEnterComplete.
            //
            // Side effect to be aware of: Activity.showKeyboard() calls inputField.requestFocus()
            // under the hood, so the input field gains focus here — ~200ms earlier than in top mode
            // (where focus is set in onEnterComplete via focusInput). The onFocusChangeListener will
            // therefore fire synchronously inside showKeyboard(). The asymmetry is intentional, but
            // it does mean any cancel path has to undo focus + IME for bottom mode (see the manager's
            // animateEnter.onCancel).
            if (isWidgetBottom()) {
                showKeyboard()
            }
        }
    }

    override fun endEnterAnimationPreview() {
        if (!previewEnterFocus) return
        previewEnterFocus = false
        updateBottomRowVisibility()
        applyVerticalPaddingForFocus()
    }

    fun hideKeyboard() {
        (context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
            ?.hideSoftInputFromWindow(windowToken, 0)
    }

    fun showKeyboard() {
        (context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
            ?.showSoftInput(inputField, InputMethodManager.SHOW_IMPLICIT)
    }

    override fun selectChatTab() {
        defaultTogglePositionRequest++
        selectTab(1)
    }

    override fun selectSearchTab() {
        defaultTogglePositionRequest++
        if (inputModeSwitch.selectedTabPosition == 0) pushToggleSelectionIfUserDriven() else selectTab(0)
    }

    private fun selectTab(position: Int) {
        if (inputModeSwitch.selectedTabPosition != position) {
            selectingTabInCode = true
            try {
                inputModeSwitch.getTabAt(position)?.select()
            } finally {
                selectingTabInCode = false
            }
        }
    }

    // Lets the host tell a selection made in code from a tap on the toggle, so it can place the input without animating.
    private var selectingTabInCode = false

    // The default lands only once the widget is attached and its state has emitted, which can be after the host has
    // already picked a tab, for example on a hidden tab that comes into view. An explicit pick bumps this so the
    // late default doesn't override it.
    private var defaultTogglePositionRequest = 0

    override fun applyDefaultTogglePosition() {
        val request = ++defaultTogglePositionRequest
        doOnAttach {
            findViewTreeLifecycleOwner()?.lifecycleScope?.launch {
                // Wait for the first state emission so we know whether the toggle row is even shown.
                // For SEARCH_ONLY users (input-screen setting off) the toggle is hidden, and flipping
                // selectedTabPosition to 1 would leak chat-tab UI (plugin containers, chat styling)
                // into the search-only experience.
                val state = viewModel.state.firstOrNull() ?: return@launch
                if (!state.toggleVisible) return@launch
                if (request != defaultTogglePositionRequest) return@launch
                if (viewModel.resolvedTogglePosition() == NativeInputState.ToggleSelection.DUCK_AI) {
                    selectTab(1)
                }
            }
        }
    }

    override fun saveLastUsedTogglePosition(isChat: Boolean) {
        val position = if (isChat) DefaultTogglePosition.DUCK_AI else DefaultTogglePosition.SEARCH
        doOnAttach {
            findViewTreeLifecycleOwner()?.lifecycleScope?.launch(dispatchers.io()) {
                viewModel.saveLastUsedTogglePosition(position.name)
            }
        }
    }

    override fun setBackBeforeKeyboardHandler(handler: (() -> Boolean)?) {
        (inputField as? NativeInputEditText)?.onBackBeforeKeyboard = handler
    }

    override fun setToggleVisible(visible: Boolean) {
        val isVisible = visible && (nativeInputState?.toggleVisible ?: false)
        suspendLayoutTransitions {
            applyToggleVisibility(isVisible)
        }
    }

    override fun setNavBarVisible(visible: Boolean) {
        if (navBarVisible == visible) return
        navBarVisible = visible
        nativeInputState?.let { updateBackButtons(it) }
    }

    private inline fun suspendLayoutTransitions(block: () -> Unit) {
        val ancestors = generateSequence(this as ViewGroup) { it.parent as? ViewGroup }
            .take(3)
            .toList()
        val saved = ancestors.map { it.layoutTransition }
        ancestors.forEach { it.layoutTransition = null }
        block()
        ancestors.zip(saved).forEach { (vg, lt) -> vg.layoutTransition = lt }
    }

    override fun getSelectedModelId(): String? = viewModel.getSelectedModelId()

    override fun getResolvedReasoningEffort(): String? = viewModel.getResolvedReasoningEffort()

    override fun getSelectedTool(): String? = viewModel.getSelectedTool()

    override fun clearSelectedTool() {
        viewModel.setSelectedTool(null)
    }

    override fun onPromptSubmitted() {
        viewModel.onPromptSubmitted()
    }

    override fun bindModelPickerEnabledSource(source: Flow<Boolean>) {
        modelPickerEnabledSource = source
        if (isAttachedToWindow) observeModelPickerEnabledSource()
    }

    private fun observeModelPickerEnabledSource() {
        val source = modelPickerEnabledSource ?: return
        val scope = findViewTreeLifecycleOwner()?.lifecycleScope ?: return
        modelPickerEnabledJob?.cancel()
        modelPickerEnabledJob = source
            .distinctUntilChanged()
            .onEach { viewModel.setModelPickerEnabled(it) }
            .launchIn(scope)
    }

    override fun bindChatIdSource(source: Flow<String?>) {
        chatIdSource = source
        if (isAttachedToWindow) observeChatIdSource()
    }

    private fun observeChatIdSource() {
        val source = chatIdSource ?: return
        val scope = findViewTreeLifecycleOwner()?.lifecycleScope ?: return
        chatIdJob?.cancel()
        chatIdJob = source
            .distinctUntilChanged()
            .onEach { viewModel.setActiveChatId(it) }
            .launchIn(scope)
    }

    override fun bindCurrentUrlSource(source: Flow<String?>) {
        currentUrlSource = source
        if (isAttachedToWindow) observeCurrentUrlSource()
    }

    private fun observeCurrentUrlSource() {
        val source = currentUrlSource ?: return
        val scope = findViewTreeLifecycleOwner()?.lifecycleScope ?: return
        currentUrlJob?.cancel()
        currentUrlJob = source
            .distinctUntilChanged()
            .onEach { viewModel.setActiveTabUrl(it) }
            .launchIn(scope)
    }

    override fun bindInteractionLockSource(source: Flow<InteractionLock>) {
        interactionLockSource = source
        if (isAttachedToWindow) observeInteractionLockSource()
    }

    private fun observeInteractionLockSource() {
        val source = interactionLockSource ?: return
        val scope = findViewTreeLifecycleOwner()?.lifecycleScope ?: return
        interactionLockJob?.cancel()
        interactionLockJob = source
            .distinctUntilChanged()
            .onEach { viewModel.setInteractionLock(it) }
            .launchIn(scope)
    }

    override fun bindDuckAiFireButtonHighlightSource(source: Flow<Boolean>) {
        duckAiFireButtonHighlightSource = source
        if (isAttachedToWindow) observeDuckAiFireButtonHighlightSource()
    }

    private fun observeDuckAiFireButtonHighlightSource() {
        val source = duckAiFireButtonHighlightSource ?: return
        val scope = findViewTreeLifecycleOwner()?.lifecycleScope ?: return
        duckAiFireButtonHighlightJob?.cancel()
        duckAiFireButtonHighlightJob = source
            .distinctUntilChanged()
            .onEach { viewModel.setDuckAiFireButtonHighlighted(it) }
            .launchIn(scope)
    }

    override fun getImageAttachmentsJson(): JSONArray? = attachmentViewModel?.getImageAttachmentsJson()

    override fun getFileAttachmentsJson(): JSONArray? = attachmentViewModel?.getFileAttachmentsJson()

    override fun setPageContext(title: String, url: String, mimeType: String) {
        val attachment = PageContextAttachment(title = title, url = url, tabId = activeTabId, mimeType = mimeType)
        pendingPageContext = attachment
        attachmentViewModel?.setPageContext(attachment)
    }

    override fun clearPageContext() {
        pendingPageContext = null
        attachmentViewModel?.removePageContext()
    }

    override fun getPageContext(): PageContextAttachment? = attachmentViewModel?.getPageContext()

    override fun getTextSelectionsJson(): JSONArray? = attachmentViewModel?.getTextSelectionsJson()

    override fun getPastedTextsJson(): JSONArray? = attachmentViewModel?.getPastedTextsJson()

    override fun addAttachments(tabId: String, textSelection: String?, files: List<Uri>) {
        val viewModel = attachmentViewModel
        if (viewModel == null) {
            pendingAttachmentsTabId = tabId
            pendingTextSelection = textSelection
            pendingFiles = files
            return
        }
        pendingTextSelection = null
        pendingFiles = emptyList()
        viewModel.addAttachments(tabId, textSelection, files)
    }

    override fun setContextualAttachmentActions(
        onAskAboutPage: () -> Unit,
        onPageContextRemoved: () -> Unit,
    ) {
        askAboutPageAction = onAskAboutPage
        pageContextRemovedAction = onPageContextRemoved
    }

    override fun clearAttachments() {
        attachmentViewModel?.clearAttachments()
    }

    override fun storePendingPrompt(query: String) {
        val images = attachmentViewModel?.getImageAttachments()?.map {
            PendingNativeImage(base64Data = it.base64Data, format = it.format)
        } ?: emptyList()
        val files = attachmentViewModel?.getFileAttachments()?.map {
            PendingNativeFile(base64Data = it.base64Data, fileName = it.fileName, mimeType = it.mimeType)
        } ?: emptyList()
        val pastedTexts = attachmentViewModel?.getPastedTexts()?.map { it.content } ?: emptyList()
        // Only the Duck.ai tab shows the ToS footer. A chat sent from elsewhere (the search-only address bar) has not
        // shown the terms, so it must not accept them.
        viewModel.storePendingPrompt(
            query,
            getSelectedModelId(),
            getResolvedReasoningEffort(),
            getSelectedTool(),
            images,
            files,
            pastedTexts,
            carriesTermsConsent = isChatTabSelected(),
        )
        attachmentViewModel?.clearAttachmentsForNewChat()
        viewModel.setSelectedTool(null)
    }

    // Re-push the widget-held gating values after configure() has set the active tab, so values known
    // before configuration are not lost and a stale hasText cannot leak into the next tab (the widget
    // instance is shared across tabs).
    private fun publishGatingSnapshot() {
        viewModel.setHasText(inputField.text?.isNotEmpty() == true)
        viewModel.setAttachmentState(
            hasAttachments = hasStandaloneAttachments,
            hasUploadAttachments = hasUploadAttachments,
            limitExceeded = attachmentLimitExceeded,
        )
        viewModel.setVoiceSearchAvailable(voiceSearchAvailable)
        viewModel.setVoiceChatAvailable(voiceChatAvailable)
    }

    override fun setOmnibarPosition(isBottom: Boolean) {
        (parent as? NativeInputLayout)?.setOmnibarPosition(isBottom)
        // Restyling the card resets this widget's padding to the surface default; once there is state, the
        // state-driven vertical padding is ours to keep, or an input that moved while open would end up shorter.
        if (nativeInputState != null) applyVerticalPaddingForFocus()
    }

    override fun configure(tabId: String, isDuckAiMode: Boolean, isBottom: Boolean, launch: DuckChatLaunch) {
        activeTabId = tabId
        setOmnibarPosition(isBottom)
        doOnAttach {
            toggleSelectionSync.reset()
            viewModel.configure(tabId, isDuckAiMode, isBottom, launch)
            publishGatingSnapshot()
            if (isDuckAiMode) selectChatTab()
            if (shouldLaunchCameraCapture(isDuckAiMode, launch, viewModel.supportsImageUpload())) launchCameraCapture()
        }
    }

    // Same sink the attach menu's "Take photo" feeds, reached through the ViewModel the attachment plugin shares,
    // so the launch needs no attachment view to exist yet.
    private fun launchCameraCapture() {
        requestCameraCapture { uris ->
            val images = uris?.toList().orEmpty()
            if (images.isNotEmpty()) attachmentViewModel?.onImagesPicked(images, AttachmentViewModel.ImageSource.CAMERA)
        }
    }

    /** Whether the contextual sheet shows its entry input, where a prompt starts a new chat, rather than a running chat. */
    fun setContextualEntry(isEntry: Boolean) {
        isContextualEntry = isEntry
    }

    override fun configureContextual(tabId: String) {
        activeTabId = tabId
        isContextualWidget = true
        doOnAttach {
            viewModel.configureContextual(tabId)
            attachmentViewModel?.bindTextSelections(tabId)
            publishGatingSnapshot()
            selectChatTab()
        }
    }

    override fun configureForEdit(sessionId: String) {
        isEditWidget = true
        // The edit widget publishes to a synthetic session-scoped key (not the browser tab id) so it
        // never clobbers the omnibar's per-tab state. tabId() must return that same key so the control
        // plugins read the edit session's state via stateForTab.
        activeTabId = NativeInputModeWidgetViewModel.editStateKey(sessionId)
        doOnAttach {
            viewModel.configureForEdit(sessionId)
            publishGatingSnapshot()
            selectChatTab()
        }
    }

    override fun setFooterSuppressed(suppressed: Boolean) {
        footerHost?.setExitAnimationRunning(suppressed)
    }

    private fun bindFooter() {
        val scope = findViewTreeLifecycleOwner()?.lifecycleScope ?: return
        footerHost = findFooterHost()
        footerHost?.bind(scope, footerCoordinator.state(context, viewModel.footerContext, this), ::setFooterInputBlocked)
    }

    /** The footer host is a sibling of this widget's card inside the nearest [NativeInputFooterDockLayout]. */
    private fun findFooterHost(): NativeInputFooterView? {
        var ancestor = parent
        while (ancestor != null && ancestor !is NativeInputFooterDockLayout) {
            ancestor = ancestor.parent
        }
        val dock = ancestor as? NativeInputFooterDockLayout ?: return null
        return (0 until dock.childCount)
            .map(dock::getChildAt)
            .filterIsInstance<NativeInputFooterView>()
            .firstOrNull()
    }

    override fun adoptEditAttachments(
        images: List<SubmittedImage>,
        files: List<SubmittedFile>,
        pastedTexts: List<String>,
    ) {
        pendingAdoptedImages = images
        pendingAdoptedFiles = files
        pendingAdoptedPastedTexts = pastedTexts
        attachmentViewModel?.adopt(images, files, pastedTexts)
    }

    /**
     * setPageContext / adoptEditAttachments can be called before this widget is attached, when the
     * ViewModel cannot be resolved yet. Replay whatever was stashed once it can.
     */
    private fun applyPendingAttachmentState() {
        val viewModel = attachmentViewModel ?: return
        pendingPageContext?.let { viewModel.setPageContext(it) }
        pendingAttachmentsTabId?.let { tabId ->
            if (pendingTextSelection != null || pendingFiles.isNotEmpty()) addAttachments(tabId, pendingTextSelection, pendingFiles)
        }
        if (hasPendingAdoptedAttachments(pendingAdoptedImages, pendingAdoptedFiles, pendingAdoptedPastedTexts)) {
            viewModel.adopt(pendingAdoptedImages, pendingAdoptedFiles, pendingAdoptedPastedTexts)
        }
    }

    override fun isWidgetBottom(): Boolean = nativeInputState?.isBottom ?: false

    // Set before the position it qualifies, so the state carrying that position already finds it.
    private var bottomPlacementIsVisualOnly = false

    // Whether the last applied state put Enter in its bottom (newline) behaviour; null before any state.
    private var appliedBottomEnterBehaviour: Boolean? = null

    override fun setBottomPlacementIsVisualOnly(visualOnly: Boolean) {
        bottomPlacementIsVisualOnly = visualOnly
    }

    private fun usesBottomEnterBehaviour(): Boolean = usesBottomEnterBehaviour(isWidgetBottom(), bottomPlacementIsVisualOnly)

    override fun setWidgetPosition(isBottom: Boolean) {
        doOnAttach {
            viewModel.setWidgetPosition(isBottom)
        }
    }

    private fun applyOmnibarShape() {
        val state = nativeInputState ?: return
        (parent as? NativeInputLayout)?.applyOmnibarShape(state, appBrandDesignUpdateToggles.addressBar().isEnabled())
    }

    override fun bindInputEvents(
        onSearchTextChanged: (String) -> Unit,
        onSearchSubmitted: (String) -> Unit,
        onChatSubmitted: (String) -> Unit,
        onInputTextEmptyChanged: (isEmpty: Boolean) -> Unit,
    ) {
        this.onSearchTextChanged = onSearchTextChanged
        this.onSearchSelected = { _ ->
            onSearchTextChanged(text)
        }
        this.onSearchSent = onSearchSubmitted
        this.onChatSent = onChatSubmitted
        this.onInputTextEmptyChanged = onInputTextEmptyChanged
    }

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
        this.onClearSuggestions = onClearSuggestions

        // Lazy: bindChatSuggestions runs before attach, so @Inject fields and the ViewModel
        // aren't ready yet. The binding is created at attach (see onAttachedToWindow) or on the
        // first showSuggestions(), whichever comes first — both run post-attach.
        fun ensureBinding(): NativeInputChatSuggestionsBinder.Binding {
            return chatSuggestionsBinding ?: chatSuggestionsBinder.create(
                onChatSuggestionSelected = { suggestion ->
                    viewModel.fireChatHistorySelectedPixel(suggestion.pinned)
                    onChatSuggestionSelected(viewModel.buildChatSuggestionUrl(suggestion))
                },
                onChatSuggestionDeleteClicked = { suggestion ->
                    viewModel.fireRecentChatDeleteButtonTappedPixel()
                    onChatSuggestionDelete(viewModel.buildChatSuggestionUrl(suggestion))
                },
                onChatUrlSuggestionClicked = { suggestion ->
                    viewModel.fireChatUrlSuggestionPixel(suggestion)
                    onChatUrlSuggestionClicked(suggestion)
                },
                onChatUrlSuggestionDeleteClicked = { suggestion ->
                    viewModel.onDeleteChatUrlSuggestion(suggestion) { refreshChatSuggestions() }
                },
                onSearchForQuerySubmitted = { query ->
                    viewModel.fireDuckAiSearchForQuerySubmittedPixel()
                    onSearchForQuerySubmitted(query)
                },
                onChatHistoryShortcutClicked = onChatHistoryShortcutClicked,
            ).also { binding ->
                chatSuggestionsBinding = binding
                val owner = findViewTreeLifecycleOwner()
                if (owner != null) {
                    val pluginScope = CoroutineScope(SupervisorJob() + dispatchers.main())
                    chatItemPluginScope = pluginScope
                    owner.lifecycleScope.launch {
                        binding.loadPluginItems(context, pluginScope, browserMode)
                    }
                }
            }
        }

        fun showSuggestions(query: String) {
            fetchChatTabSuggestions(lifecycleOwner, query, ensureBinding())
        }

        // Allow an external re-fetch (e.g. after a chat delete completes) using the current query.
        this.refreshChatSuggestionsAction = { showSuggestions(text) }

        val previousOnSearchSelected = this.onSearchSelected
        this.onSearchSelected = { animate ->
            hideChatSuggestions(hideList = false)
            previousOnSearchSelected?.invoke(animate)
        }

        val previousOnChatSelected = this.onChatSelected
        this.onChatSelected = { animate ->
            previousOnChatSelected?.invoke(animate)
            // Show the chat list adapter synchronously so the async chat-history fetch doesn't leave
            // a gap. On NTP the focusedView never covers the page (browserShowing=false), so the gap
            // exposes the NTP logo. The list's match_parent overlay background covers it even with
            // zero items; real chat history populates when the WebView-backed fetch returns. Only
            // cover when there will be content to show (see [shouldShowChatSuggestionsCoverOnSelect]);
            // covering an empty result and then clearing it produces a visible flash.
            val recentChatsExpected = chatSuggestionsUserEnabled && viewModel.hadRecentChats()
            if (shouldShowChatSuggestionsCoverOnSelect(inputText = text, recentChatsExpected = recentChatsExpected)) {
                onShowSuggestions(ensureBinding().adapter)
            }
            showSuggestions(text)
        }

        this.onChatTextChanged = { text ->
            showSuggestions(text)
        }

        // Load plugins at attach (or now, if already attached) rather than on the first Chat-tab show,
        // so they're live regardless of the selected tab and their rows exist before the Chat tab first
        // renders (otherwise a late insert flashes). ensureBinding() is idempotent.
        doOnAttach { ensureBinding() }
    }

    private fun tearDownChatSuggestions() {
        hideChatSuggestions(hideList = true)
        chatItemPluginScope?.cancel()
        chatItemPluginScope = null
        chatSuggestionsBinding = null
        onShowSuggestions = null
        onClearSuggestions = null
        refreshChatSuggestionsAction = null
    }

    override fun refreshChatSuggestions() {
        if (chatSuggestionsBinding == null || !isChatTabSelected()) return
        refreshChatSuggestionsAction?.invoke()
    }

    override fun onChatDeleteConfirmed() {
        viewModel.fireRecentChatDeleteConfirmedPixel()
    }

    override fun onChatDeleteCancelled() {
        viewModel.fireRecentChatDeleteCancelledPixel()
    }

    override fun asView(): View = this

    private fun observeChatSuggestionsEnabled() {
        chatSuggestionsSettingJob?.cancel()
        chatSuggestionsSettingJob = viewModel.chatSuggestionsUserEnabled
            .onEach { enabled -> chatSuggestionsUserEnabled = enabled }
            .launchIn(findViewTreeLifecycleOwner()?.lifecycleScope ?: return)
    }

    // The edit screen hosts its own instance of this widget (see configureForEdit); that instance
    // must not re-open itself when the FE asks the original tab's widget to launch the edit screen.
    private fun observeEditPromptRequests() {
        if (isEditWidget) return
        editPromptJob?.cancel()
        val scope = findViewTreeLifecycleOwner()?.lifecycleScope ?: return
        editPromptJob = viewModel.editPromptRequests
            .onEach { request ->
                globalActivityStarter.start(context, EditPromptScreenParams(sessionId = request.sessionId))
            }
            .launchIn(scope)
    }

    private fun observeNativeInputState() {
        nativeInputStateJob?.cancel()
        val lifecycleOwner = findViewTreeLifecycleOwner() ?: return
        // Use viewModel.state for the widget's own UI rather than the provider: the provider's
        // per-tab StateFlow is seeded with NativeInputState.zero() so a subscriber that attaches
        // before the widget VM has published the real state would briefly receive the placeholder
        // (SEARCH_AND_DUCK_AI by default) and render the wrong UI for users in SEARCH_ONLY mode.
        // viewModel.state combines activeTabId.filterNotNull() and only emits real values.
        nativeInputStateJob = viewModel.state
            .onEach(::applyState)
            .launchIn(lifecycleOwner.lifecycleScope)
    }

    private fun observeTier() {
        tierJob?.cancel()
        tierJob = combine(viewModel.isPaidTier, viewModel.isSubscriptionEligible) { isPaid, isEligible ->
            isPaid to isEligible
        }
            .onEach { (isPaid, isEligible) -> onPaidTierChanged?.invoke(isPaid, isEligible) }
            .launchIn(findViewTreeLifecycleOwner()?.lifecycleScope ?: return)
    }

    private fun fetchChatTabSuggestions(
        lifecycleOwner: LifecycleOwner,
        query: String,
        binding: NativeInputChatSuggestionsBinder.Binding,
    ) {
        chatSuggestionsJob?.cancel()
        chatSuggestionsJob = lifecycleOwner.lifecycleScope.launch {
            val result = viewModel.fetchChatTabSuggestions(query, chatSuggestionsUserEnabled)
            // Defer the adapter swap until the chat history arrives, so the RecyclerView
            // lays out from position 0 with chat history on top and avoids repositioning.
            binding.submit(
                suggestions = result,
                query = query,
                isHistoryAvailable = viewModel.isHistoryAvailable.value,
                onCommit = { hasContent ->
                    if (hasContent) {
                        onShowSuggestions?.invoke(binding.adapter)
                    } else {
                        onClearSuggestions?.invoke(true)
                    }
                },
            )
        }
    }

    private fun hideChatSuggestions(hideList: Boolean) {
        chatSuggestionsJob?.cancel()
        chatSuggestionsBinding?.clear()
        viewModel.cancelChatSuggestions()
        onClearSuggestions?.invoke(hideList)
    }

    private fun setChatStreaming(streaming: Boolean) {
        isStreaming = streaming
        if (!streaming) {
            applyTabUi()
        }
        updateBottomRowVisibility()
        updateNewLineButtonVisibility()
    }

    private fun applyTabUi() {
        val isChatTab = inputModeSwitch.selectedTabPosition == 1
        if (isChatTab) {
            inputField.minLines = 1
            inputField.maxLines = MAX_LINES
        }
        updateNewLineButtonVisibility()
        updateBottomRowVisibility()
    }

    override fun setFloatingSubmitContainer(container: ViewGroup) {
        floatingSubmitContainer = container
        if (newLineButton == null) {
            val view = NewLineButtonView(context).apply {
                onNewLineClicked = {
                    printNewLine()
                    viewModel.fireFloatingReturnPressed()
                }
                setNewLineVisible(false)
            }
            container.addView(view)
            newLineButton = view
        }
        updateNewLineButtonVisibility()
    }

    override fun submit() {
        // in Duck.ai mode we treat this as submitting prompts.
        // In non-Duck.ai mode we treat this as starting a chat with or without a prompt.
        // submitAsChat() returns true only when there is text to submit (a real prompt
        // submission), so an empty start-new-chat does not fire the submission pixels.
        if (submitAsChat()) {
            fireSubmissionPixels(hasText = true, submitMethod = InputSubmitMethod.BUTTON)
        } else {
            viewModel.openNewChat()
        }
    }

    override fun isInputEmpty(): Boolean = inputField.text.getTextToSubmit() == null

    override fun tabId(): String? = activeTabId

    override fun stop() {
        // Single chokepoint for every stop affordance (the streaming-plugin button routes here via
        // host.stop(), and the input-screen stop button calls stop() too), so the pixel fires once.
        viewModel.fireStopGenerationTapped()
        onStopTapped?.invoke()
    }

    override fun clearInput() {
        inputField.text.clear()
        inputField.setSelection(0)
        inputField.scrollTo(0, 0)
        onClearTextTapped?.invoke()
        viewModel.fireClearPressed(isSearchMode())
    }

    override fun onSubmitClicked() {
        submitMessage(message = null, submitMethod = InputSubmitMethod.BUTTON)
        viewModel.fireFloatingSubmitPressed(isSearchMode())
    }

    override fun onVoiceSearchClicked() {
        voiceSearchClickWithPixel()
    }

    override fun onVoiceChatClicked() {
        voiceChatClickWithPixel()
    }

    override fun showAttachmentChooser(showing: Boolean) {
        onAttachmentChooserStateChanged?.invoke(showing)
    }

    override fun attachmentChanged(
        hasStandaloneAttachments: Boolean,
        hasUploadAttachments: Boolean,
        limitExceeded: Boolean,
        supportsUpload: Boolean,
    ) {
        attachmentLimitExceeded = limitExceeded
        this.hasStandaloneAttachments = hasStandaloneAttachments
        this.hasUploadAttachments = hasUploadAttachments
        if (isAttachedToWindow) {
            viewModel.setAttachmentState(
                hasAttachments = hasStandaloneAttachments,
                hasUploadAttachments = hasUploadAttachments,
                limitExceeded = limitExceeded,
            )
        }
        updateNewLineButtonVisibility()
    }

    override fun modelMenuShown() {
        isModelMenuVisible = true
    }

    override fun modelMenuDismissed(hasPendingRecoverySelection: Boolean) {
        isModelMenuVisible = false
        // FE recovery: dismissing without picking a model reverts the change window so the chip hides
        // again (nothing changed). A selection keeps the chip until submit.
        if (!hasPendingRecoverySelection) viewModel.exitModelChangeMode()
    }

    override fun changeModelSubmitted(modelId: String) {
        onChangeModelSubmitted?.invoke(modelId)
    }

    override fun pickNewChatModel(modelId: String) {
        viewModel.pickNewChatModel(modelId)
    }

    override fun pickNewChatReasoningMode(mode: ReasoningMode) {
        viewModel.pickNewChatReasoningMode(mode)
    }

    override fun requestCameraCapture(callback: ValueCallback<Array<Uri>>) {
        cameraCaptureCallback?.invoke(callback)
    }

    override fun requestFilePicker(callback: ValueCallback<Array<Uri>>, mimeTypes: List<String>) {
        filePickerCallback?.invoke(callback, mimeTypes)
    }

    override fun askAboutPage() {
        askAboutPageAction?.invoke()
    }

    override fun pageContextRemoved() {
        pageContextRemovedAction?.invoke()
    }

    override fun isEditSurface(): Boolean = isEditWidget

    override fun isContextualSurface(): Boolean = isContextualWidget

    override fun toolSelected(tool: String?) {
        viewModel.setSelectedTool(tool)
    }

    override fun customizeResponsesClicked() {
        onCustomizeResponsesClicked?.invoke()
    }

    override fun showModelPicker(showing: Boolean) {
        findViewById<FrameLayout?>(R.id.modelPickerContainer)?.isVisible = showing
    }

    override fun showReasoningPicker(showing: Boolean) {
        findViewById<FrameLayout?>(R.id.reasoningModePickerContainer)?.isVisible = showing
    }

    private var interactionLocked = false
    private var existingInteractionLocked = false
    private var lockDimsWholeWidget = false
    private val nativeInputBlock = NativeInputBlock(
        widget = this,
        inputField = inputField,
        dimmedRowIds = listOf(R.id.inputModeWidgetCardContent, R.id.inputModeWidgetBottomRow),
        toggleRowId = R.id.inputModeSwitchRow,
        dimAlpha = LOCKED_ALPHA,
    )

    // Dims only this (transparent) widget, never the parent card surface, so the bar stays
    // colour-uniform with the page. Touch interception covers the plugin containers too.
    override fun setInteractionLocked(locked: Boolean) {
        existingInteractionLocked = locked
        updateInteractionLock()
    }

    override fun draft(): NativeInputFooterDraft = NativeInputFooterDraft(
        hasImages = attachmentViewModel?.getImageAttachments()?.isNotEmpty() == true,
        fileMimeTypes = attachmentViewModel?.getFileAttachments()?.map { it.mimeType }.orEmpty(),
        selectedTool = viewModel.getSelectedTool(),
    )

    override fun selectModel(modelId: String) {
        viewModel.selectModelById(modelId)
        if (viewModel.hasActiveChat()) onChangeModelSubmitted?.invoke(modelId)
    }

    override fun startUsingWeeklyLimit() {
        onStartUsingWeeklyLimit?.invoke()
    }

    override fun openDefaultModelSettings() {
        onDefaultModelSettingsRequested?.invoke()
    }

    override fun openSubscriptionPurchase(origin: String) {
        globalActivityStarter.start(context, SubscriptionPurchase(origin = origin, featurePage = DUCK_AI_FEATURE_PAGE))
    }

    internal val isInputBlocked: Boolean
        get() = nativeInputBlock.isBlocked

    internal fun setFooterInputBlocked(blocked: Boolean) {
        nativeInputBlock.set(blocked)
        updateInteractionLock()
    }

    private fun updateInteractionLock() {
        val locked = existingInteractionLocked || nativeInputBlock.isBlocked
        val wholeWidget = existingInteractionLocked
        if (interactionLocked == locked && lockDimsWholeWidget == wholeWidget) return
        interactionLocked = locked
        lockDimsWholeWidget = wholeWidget
        alpha = if (locked && wholeWidget) LOCKED_ALPHA else 1f
        nativeInputBlock.setRowsDimmed(locked && !wholeWidget)
        if (locked && wholeWidget) {
            clearInputFocus()
        }
    }

    override fun onInterceptTouchEvent(ev: MotionEvent?): Boolean {
        if (!interactionLocked) return super.onInterceptTouchEvent(ev)
        if (!lockDimsWholeWidget && ev != null && nativeInputBlock.allowsTouch(ev)) return super.onInterceptTouchEvent(ev)
        return true
    }

    // An intercepted tap must also be consumed here, otherwise it would pass to whatever sits behind the widget
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent?): Boolean = interactionLocked || super.onTouchEvent(event)

    companion object {
        private const val MAX_LINES = 5
        private const val CHAT_MIN_LINES = 2
        private const val FOCUS_TRANSITION_DURATION_MS = 100L
        private const val LOCKED_ALPHA = 0.4f
        private const val LOCKED_FIRE_ALPHA = 0.4f
    }
}

/**
 * Chat input placeholder. A chat only exists once it has been created, which [NativeInputState.chatId]
 * tells us, so "Reply…" is shown only then. Being on a Duck.ai page is not sufficient — a fresh Duck.ai
 * page starts a new chat, which gets the "Ask anything privately…" prompt until the first message.
 */
@StringRes
internal fun NativeInputState.chatHintRes(): Int =
    if (chatId != null) R.string.native_input_chat_duck_mode_hint else R.string.native_input_chat_hint

// The nav bar carries its own back arrow, so this one fills in as the back affordance only while the nav
// bar is hidden — the two are never visible at once (browser only; this arrow never renders in Duck.ai /
// contextual, where toggleVisible is false).
internal fun NativeInputState.shouldShowToggleRowBack(
    isNavBarVisible: Boolean,
    isEditing: Boolean = false,
): Boolean = !isEditing && toggleVisible && inputContext == NativeInputState.InputContext.BROWSER && !isNavBarVisible

/**
 * Whether Enter inserts a newline in the chat field rather than submitting: on a Duck.ai chat page, in a real bottom
 * address bar (no on-screen newline button there), or while the terms block submitting from the keyboard. A bottom
 * placement the host only shows ([NativeInputWidget.setBottomPlacementIsVisualOnly]) keeps Enter submitting.
 */
internal fun newLineOnEnter(isDuckAiPage: Boolean, usesBottomEnterBehaviour: Boolean, termsBlockSubmit: Boolean): Boolean =
    isDuckAiPage || usesBottomEnterBehaviour || termsBlockSubmit

/** A bottom position gives Enter its bottom-bar (newline) behaviour unless the host only shows the input down there. */
internal fun usesBottomEnterBehaviour(isBottom: Boolean, bottomPlacementIsVisualOnly: Boolean): Boolean =
    isBottom && !bottomPlacementIsVisualOnly

/** The chat field's IME options, before the incognito-keyboard flag: Enter submits (Go) unless it inserts a newline. */
internal fun chatImeOptions(newLineOnEnter: Boolean): Int =
    EditorInfo.IME_FLAG_NO_EXTRACT_UI or if (newLineOnEnter) EditorInfo.IME_ACTION_NONE else EditorInfo.IME_ACTION_GO

/** The chat field's input type: single line when Enter submits, multi-line when it inserts a newline. */
internal fun chatInputType(newLineOnEnter: Boolean): Int {
    val base = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_AUTO_CORRECT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
    return if (newLineOnEnter) base or InputType.TYPE_TEXT_FLAG_MULTI_LINE else base
}

internal fun NativeInputState.shouldShowCardRowBack(isEditing: Boolean = false): Boolean =
    !isEditing && !toggleVisible && inputContext == NativeInputState.InputContext.BROWSER

internal fun usesExpandedVerticalPadding(
    state: NativeInputState?,
    isFocused: Boolean,
): Boolean = when (state?.inputContext) {
    null -> false
    NativeInputState.InputContext.BROWSER -> state.toggleVisible
    NativeInputState.InputContext.DUCK_AI,
    NativeInputState.InputContext.DUCK_AI_CONTEXTUAL,
    -> isFocused
}

/**
 * Whether to synchronously show the chat-suggestions list (an opaque overlay) when the Duck.ai tab is
 * selected, to cover the NTP logo while the async chat-history fetch runs.
 *
 * Cover only when content will actually appear, otherwise the just-shown overlay is cleared ~200ms
 * later when the fetch returns nothing — a visible flash of the list and of the NTP logo it briefly
 * covered. Content appears when there is input text (the "Search for [query]" row at minimum), or
 * when an empty query is expected to yield recent chats ([recentChatsExpected], cached from the
 * previous empty-query fetch — see NativeInputModeWidgetViewModel.hadRecentChats).
 */
internal fun shouldShowChatSuggestionsCoverOnSelect(
    inputText: String,
    recentChatsExpected: Boolean,
): Boolean = inputText.isNotEmpty() || recentChatsExpected

/** Fire button placed inside the input field card at the leading edge — only in a fullscreen Duck.ai chat. */
internal fun NativeInputState.shouldShowLeadingFireButton(isEditing: Boolean = false): Boolean =
    !isEditing && inputContext == NativeInputState.InputContext.DUCK_AI

/**
 * The bottom row hosts chat-mode tools (attachments, options, reasoning, model picker).
 * In search-only mode opened from the browser address bar, those tools should never appear —
 * even if a stale `toggleSelection=DUCK_AI` from a prior interaction makes `isChatTabSelected()` true.
 */
internal fun NativeInputState.shouldSuppressBottomRow(): Boolean =
    inputMode == NativeInputState.InputMode.SEARCH_ONLY &&
        inputContext == NativeInputState.InputContext.BROWSER

/**
 * Bottom-row controls (model / reasoning / options / attachment) are shown only on the Duck.ai
 * chat tab and only when no chat is streaming. While streaming, the bottom row stays visible for
 * the stop button but these controls are hidden.
 */
internal fun shouldShowInputControls(
    onChatTab: Boolean,
    isStreaming: Boolean,
): Boolean = onChatTab && !isStreaming

/**
 * Whether a pending [NativeInputModeWidget.adoptEditAttachments] call still needs to be applied to
 * the [AttachmentView] plugin once it exists. Derived purely from the pending lists so it is
 * unit-testable without Robolectric.
 */
internal fun hasPendingAdoptedAttachments(
    pendingImages: List<SubmittedImage>,
    pendingFiles: List<SubmittedFile>,
    pendingPastedTexts: List<String>,
): Boolean = pendingImages.isNotEmpty() || pendingFiles.isNotEmpty() || pendingPastedTexts.isNotEmpty()

internal fun shouldLaunchCameraCapture(
    isDuckAiMode: Boolean,
    launch: DuckChatLaunch,
    supportsImageUpload: Boolean,
): Boolean = isDuckAiMode && launch is DuckChatLaunch.CameraCapture && supportsImageUpload

/**
 * Plugin controls (model picker, reasoning picker, options, attach button) are shown only on
 * the Duck.ai chat tab and only when no chat is streaming. Derived purely from [NativeInputState]
 * so it is unit-testable without Robolectric.
 */
internal fun NativeInputState.shouldShowPluginControls(isEditing: Boolean = false): Boolean =
    !isEditing && toggleSelection == NativeInputState.ToggleSelection.DUCK_AI && !isChatStreaming
