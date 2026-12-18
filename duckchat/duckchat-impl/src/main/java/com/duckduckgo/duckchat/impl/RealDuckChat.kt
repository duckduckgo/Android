/*
 * Copyright (c) 2025 DuckDuckGo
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

package com.duckduckgo.duckchat.impl

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.di.IsMainProcess
import com.duckduckgo.app.tabs.BrowserNav
import com.duckduckgo.app.tabs.DuckChatLaunch
import com.duckduckgo.app.tabs.model.DuckAiTabSessionRepository
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.common.utils.AppUrl
import com.duckduckgo.common.utils.AppUrl.ParamKey.QUERY
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.cookies.api.CookieManagerProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.duckchat.api.DuckAiFeatureState
import com.duckduckgo.duckchat.api.DuckAiHostProvider
import com.duckduckgo.duckchat.api.DuckChat
import com.duckduckgo.duckchat.api.DuckChatEntryPoint
import com.duckduckgo.duckchat.api.DuckChatInputModeState
import com.duckduckgo.duckchat.api.DuckChatSettingsNoParams
import com.duckduckgo.duckchat.api.InputMode
import com.duckduckgo.duckchat.api.nativeinput.NativeInputState
import com.duckduckgo.duckchat.impl.clienttools.settings.BrowserAccessSettingsActivity
import com.duckduckgo.duckchat.impl.feature.AIChatImageUploadFeature
import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import com.duckduckgo.duckchat.impl.models.DuckAiModelManager
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixels
import com.duckduckgo.duckchat.impl.pixel.toPixelValue
import com.duckduckgo.duckchat.impl.repository.AddressBarPickerAttributionRepository
import com.duckduckgo.duckchat.impl.repository.DuckChatFeatureRepository
import com.duckduckgo.duckchat.impl.store.DefaultTogglePosition
import com.duckduckgo.duckchat.impl.ui.nativeinput.suggestions.ChatSuggestionsStore
import com.duckduckgo.duckchat.impl.voice.VoiceSessionStateManager
import com.duckduckgo.duckchat.impl.wideevents.DuckAiEntryWideEvent
import com.duckduckgo.navigation.api.GlobalActivityStarter
import com.duckduckgo.privacy.config.api.PrivacyConfigCallbackPlugin
import com.duckduckgo.sync.api.DeviceSyncState
import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.Moshi
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import logcat.logcat
import okhttp3.HttpUrl.Companion.toHttpUrl
import javax.inject.Inject

data class EditPromptRequest(
    val sessionId: String,
    val tabId: String,
    val contextual: Boolean,
)

interface DuckChatInternal : DuckChat {
    /**
     * Set user setting to determine whether DuckChat should be enabled or disabled.
     */
    suspend fun setEnableDuckChatUserSetting(enabled: Boolean)

    /**
     * Set user setting to determine whether DuckChat should be shown in browser menu.
     */
    suspend fun setShowInBrowserMenuUserSetting(showDuckChat: Boolean)

    /**
     * Set user setting to determine whether DuckChat should be shown in address bar.
     */
    suspend fun setShowInAddressBarUserSetting(showDuckChat: Boolean)

    /**
     * Set user setting to determine whether the Input Mode toggle should be shown on the voice search screen.
     */
    suspend fun setShowInVoiceSearchUserSetting(showToggle: Boolean)

    /**
     * Set user setting to determine whether the voice chat entry point should be shown.
     */
    suspend fun setShowInVoiceChatUserSetting(showToggle: Boolean)

    /**
     * Set user setting to determine whether DuckChat should automatically update the page context in Contextual Mode
     */
    suspend fun setAutomaticPageContextUserSetting(isEnabled: Boolean)

    /**
     * Sets the user's preferred default toggle position.
     */
    suspend fun setDefaultTogglePosition(position: DefaultTogglePosition)

    /**
     * Observes the user's preferred default toggle position.
     */
    fun observeDefaultTogglePosition(): Flow<DefaultTogglePosition>

    /**
     * Saves the last used toggle position. Called on submission from the input screen.
     */
    suspend fun saveLastUsedTogglePosition(position: String)

    /**
     * Observes the last used toggle position.
     */
    fun observeLastUsedTogglePosition(): Flow<String?>

    /**
     * Updates the live input-mode selection. Called by [NativeInputModeWidget] when its tab
     * selection changes, and on attach/detach to keep [DuckChatInputModeState.displayedMode]
     * in sync with the actual widget state.
     */
    fun setSelectedMode(mode: InputMode)

    /**
     * Updates the live input query. Called by [NativeInputModeWidget] as the user types (on either tab) and
     * on attach/detach, to keep [DuckChatInputModeState.inputQuery] in sync with the shared input field.
     */
    fun setInputQuery(query: String)

    /**
     * Observes whether DuckChat is user enabled or disabled.
     */
    fun observeEnableDuckChatUserSetting(): Flow<Boolean>

    /**
     * Observes whether DuckChat should be shown in browser menu based on user settings only.
     */
    fun observeShowInBrowserMenuUserSetting(): Flow<Boolean>

    /**
     * Observes whether DuckChat should be shown in address bar based on user settings only.
     */
    fun observeShowInAddressBarUserSetting(): Flow<Boolean>

    /**
     * Observes whether the Input Mode toggle should be shown on the voice search screen based on user settings only.
     */
    fun observeShowInVoiceSearchUserSetting(): Flow<Boolean>

    /**
     * Observes whether the voice chat entry point should be shown based on user settings only.
     */
    fun observeShowInVoiceChatUserSetting(): Flow<Boolean>

    /**
     * Opens DuckChat settings.
     */
    fun openDuckChatSettings()

    /** Opens the Browser Access settings, where the user manages each browser tool's permission. */
    fun openBrowserAccessSettings()

    /**
     * Closes DuckChat.
     */
    fun closeDuckChat()

    /**
     * Opens DuckChat with a new session.
     */
    fun openNewDuckChatSession(entryPoint: DuckChatEntryPoint)

    /** Single source of truth for the URL that opens a Duck.ai voice chat. */
    fun getVoiceDuckChatUrl(): String

    /** Opens Duck.ai from [entryPoint] like [openDuckChat], with the tab's next new chat starting on [overrideModelId]. */
    fun openDuckChat(entryPoint: DuckChatEntryPoint, overrideModelId: String?)

    /** Single source of truth for the Duck.ai chat URL shape. */
    fun buildChatUrl(chatId: String): String

    /**
     * Same URL as [buildChatUrl] but never reads or consumes the pending address bar picker attribution.
     * For surfaces that render URLs without the user opening them.
     */
    fun buildChatUrlWithoutAttribution(chatId: String): String

    /**
     * Calls onClose when a close event is emitted.
     */
    fun observeCloseEvent(
        lifecycleOwner: LifecycleOwner,
        onClose: () -> Unit,
    )

    /**
     * Returns whether address bar entry point is enabled or not.
     */
    fun isAddressBarEntryPointEnabled(): Boolean

    /**
     * Returns whether voice search entry point is enabled or not.
     */
    fun isVoiceSearchEntryPointEnabled(): Boolean

    /**
     * Returns whether DuckChat is user enabled or not.
     */
    fun isDuckChatUserEnabled(): Boolean

    /**
     * Requests the native model picker to open for [tabId].
     */
    fun requestShowModelPicker(tabId: String)

    /**
     * Events asking the native input to open the model picker.
     */
    val showModelPickerEvents: Flow<String>

    /**
     * Asks the native input on [EditPromptRequest.tabId] to open the edit screen for a pending session.
     */
    fun requestEditPrompt(request: EditPromptRequest)

    /**
     * Events asking the native input to open the edit screen.
     */
    val editPromptRequests: Flow<EditPromptRequest>

    /**
     * Returns whether "Ask Duck.ai" should be shown in the system share sheet.
     */
    val showShareSheetAction: StateFlow<Boolean>

    /**
     * Returns whether image upload is enabled or not.
     */
    fun isImageUploadEnabled(): Boolean

    /**
     * Returns whether standalone migration is supported.
     */
    fun isStandaloneMigrationEnabled(): Boolean

    /**
     * Returns the time a Duck Chat session should be kept alive
     */
    fun keepSessionIntervalInMinutes(): Int

    /**
     * Returns whether dedicated Duck.ai input screen feature is available (its feature flag is enabled).
     */
    fun isInputScreenFeatureAvailable(): Boolean

    /**
     * Returns whether dedicated Duck.ai full screen mode is enabled (its feature flag is enabled).
     */
    fun isDuckChatFullScreenModeEnabled(): Boolean

    /**
     * Returns whether dedicated Duck.ai contextual mode is enabled (its feature flag is enabled).
     */
    fun isDuckChatContextualModeEnabled(): Boolean

    /**
     * Returns whether the All Chats entry is shown in the Duck.ai address bar menu. Only
     * meaningful when contextual mode is also enabled.
     */
    fun isContextualMenuAllChatsEnabled(): Boolean

    /**
     * Returns the side the Search/Duck.ai toggle is defaulted to.
     */
    fun resolvedTogglePosition(): NativeInputState.ToggleSelection

    /**
     * Checks whether DuckChat is enabled based on remote config flag.
     */
    fun isDuckChatFeatureEnabled(): Boolean

    /**
     * Returns whether chat sync feature is enabled.
     */
    fun isChatSyncFeatureEnabled(): Boolean

    /**
     * Returns whether Duck.ai in contextual mode should auto attach context (its feature flag is enabled and user setting is enabled).
     */
    fun isAutomaticContextAttachmentEnabled(): Boolean

    /**
     * Returns whether Duck.ai native storage is available and enabled/ready to use
     */
    fun isNativeStorageEnabled(): Boolean

    /**
     * Returns whether the Duck.ai native chat input integration is enabled.
     * True only when the [nativeChatInput] toggle is enabled (and the widget is not suppressed).
     */
    fun isNativeChatInputEnabled(): Boolean

    /**
     * Returns whether the Duck.ai contextual sheet's INPUT mode should use the native unified input.
     * True only when [isNativeChatInputEnabled] is true AND the [contextualNativeInput] toggle is on.
     */
    fun isContextualNativeInputEnabled(): Boolean

    /**
     * True when editing a sent prompt is handled by the native input. Requires the native chat input.
     */
    fun isNativePromptEditingEnabled(): Boolean

    /**
     * Returns whether Duck.ai in contextual mode should attach more than one content
     */
    fun areMultipleContentAttachmentsEnabled(): Boolean

    /**
     * This method takes a [url] and returns `true` or `false`.
     * @return `true` if the given [url] can be handled in the duck ai webview and `false` otherwise.
     */
    fun canHandleOnAiWebView(url: String): Boolean

    /**
     * Returns the Duck.ai URL that opens with the settings panel open at the chats section.
     */
    fun getDuckChatChatsSettingsUrl(): String
}

enum class ChatState(
    val value: String,
) {
    START_STREAM_NEW_PROMPT("start_stream:new_prompt"),
    LOADING("loading"),
    STREAMING("streaming"),
    ERROR("error"),
    READY("ready"),
    BLOCKED("blocked"),
    HIDE("hide"),
    SHOW("show"),
    ;

    companion object {
        fun fromValue(v: String?): ChatState? = entries.firstOrNull { it.value == v }
    }
}

enum class ReportMetric(
    val metric: String,
) {
    USER_DID_SUBMIT_PROMPT("userDidSubmitPrompt"),
    USER_DID_SUBMIT_FIRST_PROMPT("userDidSubmitFirstPrompt"),
    USER_DID_OPEN_HISTORY("userDidOpenHistory"),
    USER_DID_SELECT_FIRST_HISTORY_ITEM("userDidSelectFirstHistoryItem"),
    USER_DID_CREATE_NEW_CHAT("userDidCreateNewChat"),
    USER_DID_TAP_KEYBOARD_RETURN_KEY("userDidTapKeyboardReturnKey"),
    USER_DID_ACCEPT_TERMS_AND_CONDITIONS("userDidAcceptTermsAndConditions"),

    // Subscription-funnel impression/click events from the Duck.ai website (FE).
    USER_DID_VIEW_AI_SIDEBAR_UPGRADE_BUTTON("userDidViewAiSidebarUpgradeButton"),
    USER_DID_CLICK_AI_SIDEBAR_UPGRADE_BUTTON("userDidClickAiSidebarUpgradeButton"),
    USER_DID_VIEW_ACTIVATE_SUBSCRIPTION_BANNER("userDidViewActivateSubscriptionBanner"),
    USER_DID_CLICK_ACTIVATE_SUBSCRIPTION_BUTTON("userDidClickActivateSubscriptionButton"),
    USER_DID_VIEW_FREE_PLAN_BADGE("userDidViewFreePlanBadge"),
    USER_DID_CLICK_FREE_PLAN_UPGRADE_BUTTON("userDidClickFreePlanUpgradeButton"),
    USER_DID_VIEW_FREE_LIMIT_MESSAGE("userDidViewFreeLimitMessage"),
    USER_DID_CLICK_FREE_LIMIT_SUBSCRIBE_LINK("userDidClickFreeLimitSubscribeLink"),
    USER_DID_VIEW_IMAGE_GENERATION_LIMIT_MESSAGE("userDidViewImageGenerationLimitMessage"),
    USER_DID_CLICK_IMAGE_GENERATION_LIMIT_SUBSCRIBE_BUTTON("userDidClickImageGenerationLimitSubscribeButton"),
    USER_DID_VIEW_PLUS_LIMIT_MESSAGE("userDidViewPlusLimitMessage"),
    USER_DID_CLICK_PLUS_LIMIT_UPGRADE_LINK("userDidClickPlusLimitUpgradeLink"),
    USER_DID_VIEW_PROMOTION_CARD("userDidViewPromotionCard"),
    USER_DID_CLICK_PROMOTION_CARD_BUTTON("userDidClickPromotionCardButton"),
    USER_DID_VIEW_SETTINGS_SUBSCRIBE_BUTTON("userDidViewSettingsSubscribeButton"),
    USER_DID_CLICK_SETTINGS_SUBSCRIBE_BUTTON("userDidClickSettingsSubscribeButton"),
    USER_DID_VIEW_VOICE_CHAT_DURATION_LIMIT_MODAL("userDidViewVoiceChatDurationLimitModal"),
    USER_DID_CLICK_VOICE_CHAT_DURATION_LIMIT_MODAL_SUBSCRIBE_BUTTON("userDidClickVoiceChatDurationLimitModalSubscribeButton"),
    USER_DID_VIEW_VOICE_CHAT_LIMIT_MODAL("userDidViewVoiceChatLimitModal"),
    USER_DID_CLICK_VOICE_CHAT_LIMIT_MODAL_SUBSCRIBE_BUTTON("userDidClickVoiceChatLimitModalSubscribeButton"),
    USER_DID_VIEW_PRO_UPGRADE_DISCLAIMER_BANNER("userDidViewProUpgradeDisclaimerBanner"),
    USER_DID_CLICK_PRO_UPGRADE_DISCLAIMER_BANNER_BUTTON("userDidClickProUpgradeDisclaimerBannerButton"),

    // Subscribe / upgrade modal events. FE sends the funnel entry point as `source`, which forms the origin.
    USER_DID_OPEN_SUBSCRIBE_MODAL("userDidOpenSubscribeModal"),
    USER_DID_CLICK_SUBSCRIBE_ON_SUBSCRIBE_MODAL("userDidClickSubscribeOnSubscribeModal"),
    USER_DID_CLICK_ACTIVATE_ON_SUBSCRIBE_MODAL("userDidClickActivateOnSubscribeModal"),
    USER_DID_OPEN_UPGRADE_TO_PRO_MODAL("userDidOpenUpgradeToProModal"),
    USER_DID_CLICK_UPGRADE_ON_UPGRADE_TO_PRO_MODAL("userDidClickUpgradeOnUpgradeToProModal"),
    ;

    companion object {
        fun fromValue(v: String?): ReportMetric? = ReportMetric.entries.firstOrNull { it.metric == v }
    }
}

enum class ModelTier(val model: String) {
    FREE("free"),
    PLUS("plus"),
    PRO("pro"),
    INTERNAL("internal"),
    UNKNOWN("unknown"),
    ;

    companion object {
        fun fromValue(v: String?): ModelTier? = entries.firstOrNull { it.model.equals(v, ignoreCase = true) }
    }
}

// Funnel entry point supplied by the FE as `source` on the subscribe/upgrade modal events. Parsed from
// the raw value and falls back to [UNKNOWN].
enum class SubscriptionFunnelSource(val value: String) {
    MODEL_PICKER("modelpicker"),
    REASONING_PICKER("reasoningpicker"),
    REASONING_DROPDOWN("reasoningdropdown"),
    AI_SIDEBAR("aisidebar"),
    ACTIVATE_SUBSCRIPTION("activatesubscription"),
    FREE_LABEL("freelabel"),
    FREE_LIMIT("freelimit"),
    IMAGE_GENERATION_LIMIT("imagegenerationlimit"),
    PLUS_LIMIT("pluslimit"),
    PROMOTION_CARD("promotioncard"),
    SETTINGS("settings"),
    SWITCH_MODEL("switchmodel"),
    VOICE_CHAT_DURATION_LIMIT("voicechatdurationlimit"),
    VOICE_CHAT_LIMIT("voicechatlimit"),
    DISCLAIMER_BANNER("disclaimerbanner"),
    UNKNOWN("unknown"),
    ;

    val origin: String get() = "funnel_duckai_android__$value"

    companion object {
        fun fromValue(v: String?): SubscriptionFunnelSource = entries.firstOrNull { it.value == v } ?: UNKNOWN
    }
}

data class DuckChatSettingJson(
    val aiChatURL: String?,
    val aiChatBangs: List<String>?,
    val aiChatBangRegex: String?,
    val addressBarEntryPoint: Boolean,
    val sessionTimeoutMinutes: Int,
)

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class, binding = binding<DuckChat>())
@ContributesBinding(AppScope::class, binding = binding<DuckAiFeatureState>())
@ContributesBinding(AppScope::class, binding = binding<DuckChatInternal>())
@ContributesBinding(AppScope::class, binding = binding<DuckChatInputModeState>())
@ContributesIntoSet(AppScope::class, binding = binding<PrivacyConfigCallbackPlugin>())
class RealDuckChat @Inject constructor(
    private val duckChatFeatureRepository: DuckChatFeatureRepository,
    private val addressBarPickerAttributionRepository: AddressBarPickerAttributionRepository,
    private val duckChatFeature: DuckChatFeature,
    private val moshi: Moshi,
    private val dispatchers: DispatcherProvider,
    private val globalActivityStarter: GlobalActivityStarter,
    private val context: Context,
    @IsMainProcess private val isMainProcess: Boolean,
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
    private val duckChatPixels: Lazy<DuckChatPixels>,
    private val imageUploadFeature: AIChatImageUploadFeature,
    private val browserNav: BrowserNav,
    private val deviceSyncState: DeviceSyncState,
    private val cookiesManager: CookieManagerProvider,
    private val duckAiHostProvider: DuckAiHostProvider,
    private val appBuildConfig: AppBuildConfig,
    private val voiceSessionStateManager: VoiceSessionStateManager,
    private val chatSuggestionsStore: ChatSuggestionsStore,
    private val duckAiTabSessionRepository: DuckAiTabSessionRepository,
    private val duckAiModelManager: DuckAiModelManager,
    private val entryWideEvent: Lazy<DuckAiEntryWideEvent>,
) : DuckChatInternal,
    DuckAiFeatureState,
    DuckChatInputModeState,
    PrivacyConfigCallbackPlugin {
    private val closeChatFlow = MutableSharedFlow<Unit>(replay = 0)
    private val _showSettings = MutableStateFlow(false)
    private val _showPopupMenuShortcut = MutableStateFlow(false)
    private val _showOmnibarShortcutOnNtpAndOnFocus = MutableStateFlow(false)
    private val _showOmnibarShortcutInAllStates = MutableStateFlow(false)
    private val _showClearDuckAIChatHistory = MutableStateFlow(true)

    private val _showModelPickerEvents = MutableSharedFlow<String>(extraBufferCapacity = 1)
    private val _editPromptRequests = MutableSharedFlow<EditPromptRequest>(extraBufferCapacity = 1)
    private val _nativeDuckAiSidebar = MutableStateFlow(false)
    private val _nativeChatInputEnabled = MutableStateFlow(false)
    private val _nativeInputNavBarEnabled = MutableStateFlow(false)
    private val _showVoiceSearchToggle = MutableStateFlow(false)
    private val _showVoiceChatEntry = MutableStateFlow(false)
    private val _showContextualMode = MutableStateFlow(false)
    private val _showTextSelectionAction = MutableStateFlow(false)
    private val _showShareSheetAction = MutableStateFlow(false)
    private val _allowDuckAiAsDigitalAssistant = MutableStateFlow(false)
    private val _displayedMode = MutableStateFlow(InputMode.SEARCH)
    private val _inputQuery = MutableStateFlow("")
    private val _inputModeCapability = MutableStateFlow(NativeInputState.InputMode.SEARCH_ONLY)

    private val jsonAdapter: JsonAdapter<DuckChatSettingJson> by lazy {
        moshi.adapter(DuckChatSettingJson::class.java)
    }

    private var isDuckChatFeatureEnabled = false
    private var isDuckAiInBrowserEnabled = false
    private var duckAiInputScreen = false
    private var isDuckChatUserEnabled = false
    private var isChatSyncFeatureEnabled = false
    private var duckChatLink = DUCK_CHAT_WEB_LINK
    private var bangRegex: Regex? = null
    private var isAddressBarEntryPointEnabled: Boolean = false
    private var isVoiceSearchEntryPointEnabled: Boolean = false
    private var isImageUploadEnabled: Boolean = false
    private var isStandaloneMigrationEnabled: Boolean = false
    private var keepSessionAliveInMinutes: Int = DEFAULT_SESSION_ALIVE
    private var clearChatHistory: Boolean = true
    private var isContextualModeEnabled: Boolean = false
    private var contextualMenuAllChatsEnabled: Boolean = false
    private var isAutomaticContextAttachmentEnabled: Boolean = false
    private var duckAiNativeStorage: Boolean = false
    private var areMultipleContentAttachmentsEnabled: Boolean = false
    private var isNativeChatInputEnabled: Boolean = false
    private var isContextualNativeInputEnabled: Boolean = false
    private var isNativePromptEditingEnabled: Boolean = false

    init {
        if (isMainProcess) {
            cacheConfig()
        }
    }

    override fun onPrivacyConfigDownloaded() {
        cacheConfig()
    }

    override suspend fun setEnableDuckChatUserSetting(enabled: Boolean) {
        duckChatFeatureRepository.setDuckChatUserEnabled(enabled)
        cacheUserSettings()
    }

    override suspend fun setInputScreenUserSetting(enabled: Boolean) {
        duckChatFeatureRepository.setInputScreenUserSetting(enabled)
        cacheUserSettings()
    }

    override suspend fun isInputScreenEverEnabled(): Boolean = duckChatFeatureRepository.isInputScreenEverEnabled()

    override suspend fun setCosmeticInputScreenUserSetting(enabled: Boolean) {
        duckChatFeatureRepository.setCosmeticInputScreenUserSetting(enabled)
    }

    override suspend fun setShowInBrowserMenuUserSetting(showDuckChat: Boolean) =
        withContext(dispatchers.io()) {
            duckChatFeatureRepository.setShowInBrowserMenu(showDuckChat)
            cacheUserSettings()
        }

    override suspend fun setShowInAddressBarUserSetting(showDuckChat: Boolean) =
        withContext(dispatchers.io()) {
            duckChatFeatureRepository.setShowInAddressBar(showDuckChat)
            cacheUserSettings()
        }

    override suspend fun setShowInVoiceSearchUserSetting(showToggle: Boolean) =
        withContext(dispatchers.io()) {
            duckChatFeatureRepository.setShowInVoiceSearch(showToggle)
            cacheUserSettings()
        }

    override suspend fun setShowInVoiceChatUserSetting(showToggle: Boolean) =
        withContext(dispatchers.io()) {
            duckChatFeatureRepository.setShowInVoiceChat(showToggle)
            cacheUserSettings()
        }

    override suspend fun setAutomaticPageContextUserSetting(isEnabled: Boolean) {
        withContext(dispatchers.io()) {
            duckChatFeatureRepository.setAutomaticPageContextAttachment(isEnabled)
            cacheUserSettings()
        }
    }

    override fun isEnabled(): Boolean = isDuckChatFeatureEnabled && isDuckChatUserEnabled

    override fun isInputScreenFeatureAvailable(): Boolean = duckAiInputScreen

    override fun isDuckChatFeatureEnabled(): Boolean = isDuckChatFeatureEnabled

    override fun isChatSyncFeatureEnabled(): Boolean = isChatSyncFeatureEnabled

    // Fullscreen mode is now the only Duck.ai tab experience (the fragment-overlay alternative is
    // gone), so this tracks Duck.ai feature availability rather than the retired rollout flag.
    override fun isDuckChatFullScreenModeEnabled(): Boolean = isDuckChatFeatureEnabled

    override fun isDuckChatContextualModeEnabled(): Boolean = isContextualModeEnabled

    override fun isContextualMenuAllChatsEnabled(): Boolean = contextualMenuAllChatsEnabled

    override fun isAutomaticContextAttachmentEnabled(): Boolean = isAutomaticContextAttachmentEnabled
    override fun isNativeStorageEnabled(): Boolean = duckAiNativeStorage

    override fun isNativeChatInputEnabled(): Boolean = isNativeChatInputEnabled

    override fun isContextualNativeInputEnabled(): Boolean = isContextualNativeInputEnabled

    override fun isNativePromptEditingEnabled(): Boolean = isNativePromptEditingEnabled

    override fun areMultipleContentAttachmentsEnabled(): Boolean = areMultipleContentAttachmentsEnabled

    override fun observeEnableDuckChatUserSetting(): Flow<Boolean> = duckChatFeatureRepository.observeDuckChatUserEnabled()

    override fun observeInputScreenUserSettingEnabled(): Flow<Boolean> = duckChatFeatureRepository.observeInputScreenUserSettingEnabled()

    override fun observeCosmeticInputScreenUserSettingEnabled(): Flow<Boolean?> =
        duckChatFeatureRepository.observeCosmeticInputScreenUserSettingEnabled()

    override fun observeAutomaticContextAttachmentUserSettingEnabled(): Flow<Boolean> =
        duckChatFeatureRepository.observeAutomaticContextAttachmentUserSettingEnabled()

    override fun observeNativeChatInputEnabled(): Flow<Boolean> = _nativeChatInputEnabled.asStateFlow()

    override fun observeNativeInputNavBarEnabled(): Flow<Boolean> = _nativeInputNavBarEnabled.asStateFlow()

    override fun observeShowInBrowserMenuUserSetting(): Flow<Boolean> = duckChatFeatureRepository.observeShowInBrowserMenu()

    override fun observeShowInAddressBarUserSetting(): Flow<Boolean> = duckChatFeatureRepository.observeShowInAddressBar()

    override fun observeShowInVoiceSearchUserSetting(): Flow<Boolean> = duckChatFeatureRepository.observeShowInVoiceSearch()

    override fun observeShowInVoiceChatUserSetting(): Flow<Boolean> = duckChatFeatureRepository.observeShowInVoiceChat()

    override fun openDuckChatSettings() {
        val intent = globalActivityStarter.startIntent(context, DuckChatSettingsNoParams)
        intent?.flags = Intent.FLAG_ACTIVITY_NEW_TASK
        context.startActivity(intent)
        appCoroutineScope.launch {
            closeChatFlow.emit(Unit)
        }
    }

    // Unlike openDuckChatSettings this leaves the chat open, so Back returns to the conversation that asked.
    override fun openBrowserAccessSettings() {
        context.startActivity(Intent(context, BrowserAccessSettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    override fun closeDuckChat() {
        browserNav.closeDuckChat(context).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
            context.startActivity(this)
        }
    }

    override fun observeCloseEvent(
        lifecycleOwner: LifecycleOwner,
        onClose: () -> Unit,
    ) {
        lifecycleOwner.lifecycleScope.launch {
            lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                closeChatFlow.collect {
                    onClose()
                }
            }
        }
    }

    override fun canHandleOnAiWebView(url: String): Boolean {
        return runCatching { url.toHttpUrl().host == duckAiHostProvider.getHost() || url == REVOKE_URL }.getOrElse { false }
    }

    override fun isAddressBarEntryPointEnabled(): Boolean = isAddressBarEntryPointEnabled
    override fun isVoiceSearchEntryPointEnabled(): Boolean = isVoiceSearchEntryPointEnabled

    override fun isDuckChatUserEnabled(): Boolean = isDuckChatUserEnabled

    override fun requestShowModelPicker(tabId: String) {
        _showModelPickerEvents.tryEmit(tabId)
    }

    override val showModelPickerEvents: Flow<String> = _showModelPickerEvents.asSharedFlow()

    override fun requestEditPrompt(request: EditPromptRequest) {
        _editPromptRequests.tryEmit(request)
    }

    override val editPromptRequests: Flow<EditPromptRequest> = _editPromptRequests.asSharedFlow()

    override val showSettings: StateFlow<Boolean> = _showSettings.asStateFlow()

    override val showPopupMenuShortcut: StateFlow<Boolean> = _showPopupMenuShortcut.asStateFlow()

    override val showOmnibarShortcutOnNtpAndOnFocus: StateFlow<Boolean> = _showOmnibarShortcutOnNtpAndOnFocus.asStateFlow()

    override val showOmnibarShortcutInAllStates: StateFlow<Boolean> = _showOmnibarShortcutInAllStates.asStateFlow()

    override val showClearDuckAIChatHistory: StateFlow<Boolean> = _showClearDuckAIChatHistory.asStateFlow()

    override val showVoiceSearchToggle: StateFlow<Boolean> = _showVoiceSearchToggle.asStateFlow()

    override val showVoiceChatEntry: StateFlow<Boolean> = _showVoiceChatEntry.asStateFlow()

    override val showContextualMode: StateFlow<Boolean> = _showContextualMode.asStateFlow()

    override val showTextSelectionAction: StateFlow<Boolean> = _showTextSelectionAction.asStateFlow()

    override val showShareSheetAction: StateFlow<Boolean> = _showShareSheetAction.asStateFlow()

    override val allowDuckAiAsDigitalAssistant: StateFlow<Boolean> = _allowDuckAiAsDigitalAssistant.asStateFlow()

    override val nativeDuckAiSidebar: StateFlow<Boolean> = _nativeDuckAiSidebar.asStateFlow()

    override fun isImageUploadEnabled(): Boolean = isImageUploadEnabled

    override fun isStandaloneMigrationEnabled(): Boolean = isStandaloneMigrationEnabled

    override fun keepSessionIntervalInMinutes() = keepSessionAliveInMinutes

    override fun openDuckChat(entryPoint: DuckChatEntryPoint) {
        openDuckChat(entryPoint, overrideModelId = null)
    }

    override fun openDuckChat(entryPoint: DuckChatEntryPoint, overrideModelId: String?) {
        logcat { "Duck.ai: openDuckChat" }
        reportDuckChatEntry(entryPoint, opensNewTab = true, hasPrompt = false)
        openDuckChat(emptyMap(), launch = DuckChatLaunch.Open(overrideModelId = overrideModelId))
    }

    override fun openDuckChatWithAutoPrompt(query: String, entryPoint: DuckChatEntryPoint, voice: Boolean) {
        logcat { "Duck.ai: openDuckChatWithAutoPrompt query $query" }
        reportDuckChatEntry(entryPoint, opensNewTab = true, hasPrompt = stripBang(query).isNotEmpty(), voice = voice)
        val parameters = addChatParameters(query, autoPrompt = true, sidebar = false)
        openDuckChat(parameters, forceNewSession = true)
    }

    override suspend fun onAddressBarPickerDuckAiSelected() {
        addressBarPickerAttributionRepository.onPickerDuckAiSelected()
    }

    override fun openDuckChatImageGeneration(entryPoint: DuckChatEntryPoint) {
        logcat { "Duck.ai: openDuckChatImageGeneration" }
        appCoroutineScope.launch(dispatchers.io()) {
            // Only force image generation once an image-capable model is selected, otherwise the tool
            // would be unavailable. The new tab this opens consumes the flag when its input configures.
            val launch = if (duckAiModelManager.ensureImageCapableModelSelected()) DuckChatLaunch.ImageGeneration() else DuckChatLaunch.Open()
            withContext(dispatchers.main()) {
                reportDuckChatEntry(entryPoint, opensNewTab = true, hasPrompt = false)
                openDuckChat(emptyMap(), forceNewSession = true, launch = launch)
            }
        }
    }

    override fun openDuckChatWithPrefill(query: String, entryPoint: DuckChatEntryPoint) {
        logcat { "Duck.ai: openDuckChatWithPrefill query $query" }
        reportDuckChatEntry(entryPoint, opensNewTab = true, hasPrompt = false)
        val parameters = addChatParameters(query, autoPrompt = false, sidebar = false)
        openDuckChat(parameters, forceNewSession = true)
    }

    override fun getDuckChatUrl(
        query: String,
        autoPrompt: Boolean,
        sidebar: Boolean,
    ): String {
        val parameters = addChatParameters(query, autoPrompt = autoPrompt, sidebar = sidebar) + nativeChatInputParameters()
        return appendParameters(parameters, getDuckChatLink())
    }

    override fun getDuckChatSettingsUrl(): String = resolveDuckAiUrl(DUCK_CHAT_SETTINGS_WEB_LINK)

    override fun getDuckChatChatsSettingsUrl(): String = resolveDuckAiUrl(DUCK_CHAT_CHATS_SETTINGS_WEB_LINK)

    private fun addChatParameters(
        query: String,
        autoPrompt: Boolean,
        sidebar: Boolean,
    ): Map<String, String> {
        val hasDuckChatBang = isDuckChatBang(query.toUri())
        val cleanedQuery = stripBang(query)
        return mutableMapOf<String, String>().apply {
            if (cleanedQuery.isNotEmpty()) {
                put(QUERY, cleanedQuery)
                if (hasDuckChatBang) {
                    put(BANG_QUERY_NAME, BANG_QUERY_VALUE)
                }
                if (autoPrompt) {
                    put(PROMPT_QUERY_NAME, PROMPT_QUERY_VALUE)
                }
            }
            if (sidebar) {
                put(PLACEMENT_QUERY_NAME, PLACEMENT_QUERY_VALUE)
            }
        }
    }

    private fun stripBang(query: String): String {
        val bangPattern = Regex("!\\w+")
        return query.replace(bangPattern, "").trim()
    }

    override fun openVoiceDuckChat(entryPoint: DuckChatEntryPoint) {
        logcat { "Duck.ai: openVoiceDuckChat" }
        reportDuckChatEntry(entryPoint, opensNewTab = true, hasPrompt = false, voice = true)
        openDuckChatUrl(getVoiceDuckChatUrl(), forceNewSession = true)
    }

    override fun getVoiceDuckChatUrl(): String =
        appendParameters(mapOf(MODE_QUERY_NAME to VOICE_MODE_QUERY_VALUE) + nativeChatInputParameters(), getDuckChatLink())

    override fun openNewDuckChatSession(entryPoint: DuckChatEntryPoint) {
        reportDuckChatEntry(entryPoint, opensNewTab = true, hasPrompt = false)
        openDuckChat(emptyMap(), forceNewSession = true)
    }

    override fun reportDuckChatEntry(
        entryPoint: DuckChatEntryPoint,
        opensNewTab: Boolean,
        hasPrompt: Boolean,
        voice: Boolean,
    ) {
        entryWideEvent.value.onEntry(entryPoint, hasPrompt, opensNewTab, voice)
        // Lets the tab that ends up hosting this entry attribute itself once it's created/navigated,
        // so a later prompt submission in it can carry this same entry point as its `source`.
        duckAiTabSessionRepository.setPendingEntryPointSource(entryPoint.toPixelValue())
        duckChatPixels.value.sendDuckChatEntryPixel(
            entryPoint = entryPoint,
            opensNewTab = opensNewTab,
            hasPrompt = hasPrompt,
            duckAiEnabled = isEnabled(),
            inputScreenEnabled = inputModeCapability.value == NativeInputState.InputMode.SEARCH_AND_DUCK_AI,
            voice = voice,
        )
    }

    private fun openDuckChat(
        parameters: Map<String, String>,
        forceNewSession: Boolean = false,
        launch: DuckChatLaunch = DuckChatLaunch.Open(),
    ) {
        openDuckChatUrl(appendParameters(parameters + nativeChatInputParameters(), getDuckChatLink()), forceNewSession, launch)
    }

    private fun openDuckChatUrl(
        url: String,
        forceNewSession: Boolean = false,
        launch: DuckChatLaunch = DuckChatLaunch.Open(),
    ) {
        appCoroutineScope.launch(dispatchers.io()) {
            val hasSessionActive =
                when {
                    forceNewSession -> false
                    else -> hasActiveSession()
                }

            withContext(dispatchers.main()) {
                logcat { "Duck.ai: restoring Duck.ai session $url hasSessionActive $hasSessionActive" }
                openDuckChatSession(url, hasSessionActive, launch)
            }
        }
    }

    private fun openDuckChatSession(
        url: String,
        hasSessionActive: Boolean,
        launch: DuckChatLaunch = DuckChatLaunch.Open(),
    ) {
        // if a new query was submitted we force a new session
        // we want to lose the context of the previous one if the user wanted a new query from outside Duck.ai
        browserNav
            .openDuckChat(context, duckChatUrl = url, hasSessionActive = hasSessionActive, launch = launch)
            .apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
                context.startActivity(this)
            }
    }

    private fun getDuckChatLink(): String = resolveDuckAiUrl(duckChatLink)

    /** Resolves [link] against the configured Duck.ai host by swapping its authority (e.g. for internal/staging overrides). */
    private fun resolveDuckAiUrl(link: String): String =
        link.toUri().buildUpon().authority(duckAiHostProvider.getHost()).build().toString()

    private fun nativeChatInputParameters(consumeAttribution: Boolean = true): Map<String, String> {
        if (!isNativeChatInputEnabled) return emptyMap()
        val params = mutableMapOf(NATIVE_INPUT_QUERY_NAME to NATIVE_INPUT_QUERY_VALUE)
        if (consumeAttribution && addressBarPickerAttributionRepository.consumeAttributionToPicker()) {
            params[ORIGIN_QUERY_NAME] = ORIGIN_VALUE_ADDRESS_BAR_PICKER
        }
        return params
    }

    private fun appendParameters(
        parameters: Map<String, String>,
        url: String,
    ): String {
        if (parameters.isEmpty()) return url
        return runCatching {
            val uri = url.toUri()
            uri
                .buildUpon()
                .apply {
                    clearQuery()
                    parameters.forEach { (key, value) ->
                        appendQueryParameter(key, value)
                    }
                    uri.queryParameterNames
                        .filterNot { it in parameters.keys }
                        .forEach { appendQueryParameter(it, uri.getQueryParameter(it)) }
                }.build()
                .toString()
        }.getOrElse {
            logcat { "Duck.ai: parameters $url" }
            url
        }
    }

    override fun isDuckChatUrl(uri: Uri): Boolean {
        if (!isDuckChatFeatureEnabled) return false

        if (isDuckChatBang(uri)) return true

        if (uri.host == duckAiHostProvider.getHost() || uri.toString() == duckAiHostProvider.getHost()) return true
        if (uri.host != DUCKDUCKGO_HOST) return false

        return runCatching {
            val queryParameters = uri.queryParameterNames
            queryParameters.contains(CHAT_QUERY_NAME) && uri.getQueryParameter(CHAT_QUERY_NAME) == CHAT_QUERY_VALUE
        }.getOrDefault(false)
    }

    private fun isDuckChatBang(uri: Uri): Boolean = bangRegex?.containsMatchIn(uri.toString()) == true

    override suspend fun wasOpenedBefore(): Boolean = duckChatFeatureRepository.wasOpenedBefore()

    override suspend fun isStandaloneMigrationCompleted(): Boolean {
        val cookieManager = cookiesManager.forMode(BrowserMode.REGULAR)
        val ddgCookies = cookieManager?.getCookie(AppUrl.Url.COOKIES)?.split(";").orEmpty()
        val isMigrationCompleted = ddgCookies.contains("migration_status_dev_01=migrated_dev_01")
        return isMigrationCompleted
    }

    override suspend fun setChatSuggestionsUserSetting(enabled: Boolean) {
        duckChatFeatureRepository.setChatSuggestionsUserSetting(enabled)
    }

    override fun observeChatSuggestionsUserSettingEnabled(): Flow<Boolean> =
        duckChatFeatureRepository.observeChatSuggestionsUserSettingEnabled()

    override fun isVoiceChatSessionActive(tabId: String): Boolean = voiceSessionStateManager.isVoiceSessionActive(tabId)

    override val activeVoiceChatSessions: Flow<Set<String>> get() = voiceSessionStateManager.activeVoiceSessions

    override fun observeTriggerVoiceChatSessionEnd(): Flow<String> = voiceSessionStateManager.observeTriggerVoiceSessionEnd()

    override fun endVoiceChatSession(tabId: String) = voiceSessionStateManager.triggerVoiceSessionEnd(tabId)

    override suspend fun isChatHistoryAvailable(): Boolean = withContext(dispatchers.io()) {
        isEnabled() &&
            duckChatFeature.useNativeStorageChatData().isEnabled()
    }

    override suspend fun hasUserEnabledChatHistory(): Boolean {
        return duckChatFeatureRepository.isAIChatHistoryEnabled()
    }

    override fun observeHasChatSuggestions(): Flow<Boolean> {
        return chatSuggestionsStore.hasChatSuggestions
    }

    override fun buildChatUrl(chatId: String): String {
        return appendParameters(mapOf(CHAT_ID_QUERY_NAME to chatId) + nativeChatInputParameters(), getDuckChatLink())
    }

    override fun buildChatUrlWithoutAttribution(chatId: String): String {
        return appendParameters(mapOf(CHAT_ID_QUERY_NAME to chatId) + nativeChatInputParameters(consumeAttribution = false), getDuckChatLink())
    }

    override suspend fun setDefaultTogglePosition(position: DefaultTogglePosition) {
        duckChatFeatureRepository.setDefaultTogglePosition(position.name)
    }

    override fun observeDefaultTogglePosition(): Flow<DefaultTogglePosition> =
        duckChatFeatureRepository.observeDefaultTogglePosition()
            .map { DefaultTogglePosition.fromName(it) }

    override suspend fun saveLastUsedTogglePosition(position: String) {
        duckChatFeatureRepository.setLastUsedTogglePosition(position)
    }

    override fun resolvedTogglePosition(): NativeInputState.ToggleSelection = toggleSelectionFor(
        defaultPosition = duckChatFeatureRepository.observeDefaultTogglePosition().value,
    ) { duckChatFeatureRepository.observeLastUsedTogglePosition().value }

    override suspend fun getInitialToggleSelection(): NativeInputState.ToggleSelection = withContext(dispatchers.io()) {
        toggleSelectionFor(
            defaultPosition = duckChatFeatureRepository.getDefaultTogglePosition(),
        ) { duckChatFeatureRepository.getLastUsedTogglePosition() }
    }

    private inline fun toggleSelectionFor(defaultPosition: String?, lastUsedPosition: () -> String?): NativeInputState.ToggleSelection {
        val default = DefaultTogglePosition.fromName(defaultPosition)
        val configured = if (default == DefaultTogglePosition.LAST_USED) DefaultTogglePosition.fromName(lastUsedPosition()) else default
        return when (configured) {
            DefaultTogglePosition.DUCK_AI -> NativeInputState.ToggleSelection.DUCK_AI
            else -> NativeInputState.ToggleSelection.SEARCH
        }
    }

    override suspend fun getSelectedInputMode(): NativeInputState.InputMode = withContext(dispatchers.io()) {
        if (duckChatFeatureRepository.isDuckChatUserEnabled() && duckChatFeatureRepository.isInputScreenUserSettingEnabled()) {
            NativeInputState.InputMode.SEARCH_AND_DUCK_AI
        } else {
            NativeInputState.InputMode.SEARCH_ONLY
        }
    }

    override fun observeLastUsedTogglePosition(): Flow<String?> =
        duckChatFeatureRepository.observeLastUsedTogglePosition()

    override val displayedMode: StateFlow<InputMode> = _displayedMode.asStateFlow()

    override fun setSelectedMode(mode: InputMode) {
        _displayedMode.value = mode
    }

    override val inputQuery: StateFlow<String> = _inputQuery.asStateFlow()

    override fun setInputQuery(query: String) {
        _inputQuery.value = query
    }

    override val inputModeCapability: StateFlow<NativeInputState.InputMode> = _inputModeCapability.asStateFlow()

    private suspend fun hasActiveSession(): Boolean {
        val now = System.currentTimeMillis()
        val lastSession = duckChatFeatureRepository.lastSessionTimestamp()
        logcat { "Duck.ai lastSessionTimestamp $lastSession" }

        val timeDifference = (now - lastSession) / 60000L
        logcat { "Duck.ai difference in minutes between now and last session is $timeDifference sessionTimeout $keepSessionAliveInMinutes" }

        return timeDifference <= keepSessionAliveInMinutes
    }

    private fun cacheConfig() {
        appCoroutineScope.launch(dispatchers.io()) {
            val featureEnabled = duckChatFeature.self().isEnabled()
            duckAiNativeStorage = duckChatFeature.duckAiNativeStorage().isEnabled()
            isDuckChatFeatureEnabled = featureEnabled
            _showSettings.value = featureEnabled
            isDuckAiInBrowserEnabled = duckChatFeature.duckAiButtonInBrowser().isEnabled()
            duckAiInputScreen = duckChatFeature.duckAiInputScreen().isEnabled()
            clearChatHistory = duckChatFeature.clearHistory().isEnabled()
            isChatSyncFeatureEnabled = deviceSyncState.isDuckChatSyncFeatureEnabled()

            val settingsString = duckChatFeature.self().getSettings()
            val settingsJson =
                settingsString?.let {
                    runCatching { jsonAdapter.fromJson(it) }.getOrNull()
                }

            duckChatLink = settingsJson?.aiChatURL ?: DUCK_CHAT_WEB_LINK
            logcat { "Duck.ai: duckChatLink $duckChatLink" }

            settingsJson
                ?.aiChatBangs
                ?.takeIf { it.isNotEmpty() }
                ?.let { bangs ->
                    val bangAlternation = bangs.joinToString("|") { it }
                    bangRegex = settingsJson.aiChatBangRegex?.replace("{bangs}", bangAlternation)?.toRegex()
                }
            isAddressBarEntryPointEnabled = settingsJson?.addressBarEntryPoint ?: false
            isVoiceSearchEntryPointEnabled = duckChatFeature.duckAiVoiceSearch().isEnabled()
            _allowDuckAiAsDigitalAssistant.emit(featureEnabled && duckChatFeature.digitalAssistantDuckAi().isEnabled())
            isImageUploadEnabled = imageUploadFeature.self().isEnabled()
            isStandaloneMigrationEnabled = duckChatFeature.standaloneMigration().isEnabled()
            _nativeDuckAiSidebar.value = duckChatFeature.nativeDuckAiSidebar().isEnabled()

            keepSessionAliveInMinutes = settingsJson?.sessionTimeoutMinutes ?: DEFAULT_SESSION_ALIVE

            cacheUserSettings()
        }
    }

    private suspend fun cacheUserSettings() =
        withContext(dispatchers.io()) {
            isDuckChatUserEnabled = duckChatFeatureRepository.isDuckChatUserEnabled()

            isNativeChatInputEnabled = duckChatFeature.nativeChatInput().isEnabled()
            _nativeChatInputEnabled.value = isNativeChatInputEnabled
            // Contextual native INPUT mode is gated by nativeChatInput AND the contextualNativeInput flag.
            // Read synchronously via isContextualNativeInputEnabled() — no flow needed (static per session).
            isContextualNativeInputEnabled = isNativeChatInputEnabled && duckChatFeature.contextualNativeInput().isEnabled()
            isNativePromptEditingEnabled = isNativeChatInputEnabled && duckChatFeature.nativePromptEditing().isEnabled()
            _nativeInputNavBarEnabled.value = duckChatFeature.nativeInputNavBar().isEnabled()
            val inputScreenUserSettingEnabled = duckChatFeatureRepository.isInputScreenUserSettingEnabled()

            // Mirrors NativeInputModeWidgetViewModel.getInputMode: the address bar offers the
            // Search↔Duck.ai toggle only when Duck.ai is on (feature + user) and the address-bar
            // Duck.ai setting is on; otherwise it is search-only.
            _inputModeCapability.value = if (isDuckChatFeatureEnabled && isDuckChatUserEnabled && inputScreenUserSettingEnabled) {
                NativeInputState.InputMode.SEARCH_AND_DUCK_AI
            } else {
                NativeInputState.InputMode.SEARCH_ONLY
            }

            val showInBrowserMenu =
                duckChatFeatureRepository.shouldShowInBrowserMenu() &&
                    isDuckChatFeatureEnabled && isDuckChatUserEnabled
            _showPopupMenuShortcut.emit(showInBrowserMenu)

            val showInAddressBar =
                duckChatFeatureRepository.shouldShowInAddressBar() &&
                    isDuckChatFeatureEnabled && isDuckChatUserEnabled && isAddressBarEntryPointEnabled
            _showOmnibarShortcutOnNtpAndOnFocus.emit(showInAddressBar)

            val showOmnibarShortcutInAllStates = showInAddressBar && isDuckAiInBrowserEnabled
            _showOmnibarShortcutInAllStates.emit(showOmnibarShortcutInAllStates)

            val showClearChatHistory = clearChatHistory
            _showClearDuckAIChatHistory.emit(showClearChatHistory)

            val showVoiceSearchToggle =
                duckChatFeatureRepository.shouldShowInVoiceSearch() &&
                    isDuckChatFeatureEnabled && isDuckChatUserEnabled && isVoiceSearchEntryPointEnabled
            _showVoiceSearchToggle.emit(showVoiceSearchToggle)

            val showVoiceChatEntry =
                duckChatFeatureRepository.shouldShowInVoiceChat() &&
                    isDuckChatFeatureEnabled && isDuckChatUserEnabled
            _showVoiceChatEntry.emit(showVoiceChatEntry)

            val isContextualModeKillSwitch = duckChatFeature.contextualModeKillSwitch().isEnabled()

            val showContextualMode = (isDuckChatFeatureEnabled && isDuckChatUserEnabled && isStandaloneMigrationCompleted()) || (
                isDuckChatFeatureEnabled && isDuckChatUserEnabled && duckChatFeature.contextualMode().isEnabled()
                )

            isContextualModeEnabled = showContextualMode && isContextualModeKillSwitch
            _showContextualMode.emit(isContextualModeEnabled)

            contextualMenuAllChatsEnabled = isContextualModeEnabled && duckChatFeature.contextualMenuAllChats().isEnabled()

            _showTextSelectionAction.emit(isContextualModeEnabled && isContextualNativeInputEnabled)

            _showShareSheetAction.emit(
                isDuckChatFeatureEnabled &&
                    isDuckChatUserEnabled &&
                    isNativeChatInputEnabled &&
                    duckChatFeature.duckAiShareSheetAction().isEnabled(),
            )

            isAutomaticContextAttachmentEnabled = isContextualModeEnabled &&
                duckChatFeature.automaticContextAttachment()
                    .isEnabled() && duckChatFeatureRepository.isAutomaticPageContextAttachmentUserSettingEnabled()

            areMultipleContentAttachmentsEnabled = isContextualModeEnabled && duckChatFeature.supportsMultipleContexts().isEnabled()

            if (duckChatFeatureRepository.getDefaultTogglePosition() == null) {
                val default = if (appBuildConfig.isNewInstall()) DefaultTogglePosition.LAST_USED else DefaultTogglePosition.SEARCH
                duckChatFeatureRepository.setDefaultTogglePosition(default.name)
            }
        }

    companion object {
        private const val DUCK_CHAT_WEB_LINK = "https://duck.ai/chat?duckai=5"
        private const val DUCK_CHAT_SETTINGS_WEB_LINK = "https://duck.ai?settings=open"
        private const val DUCK_CHAT_CHATS_SETTINGS_WEB_LINK = "https://duck.ai?settings=open&section=chats"
        private const val DUCKDUCKGO_HOST = "duckduckgo.com"
        private const val CHAT_QUERY_NAME = "ia"
        private const val CHAT_QUERY_VALUE = "chat"
        private const val CHAT_ID_QUERY_NAME = "chatID"
        private const val PROMPT_QUERY_NAME = "prompt"
        private const val PROMPT_QUERY_VALUE = "1"
        private const val PLACEMENT_QUERY_NAME = "placement"
        private const val PLACEMENT_QUERY_VALUE = "sidebar"
        private const val BANG_QUERY_NAME = "bang"
        private const val BANG_QUERY_VALUE = "true"
        private const val MODE_QUERY_NAME = "mode"
        private const val VOICE_MODE_QUERY_VALUE = "voice-mode"
        private const val NATIVE_INPUT_QUERY_NAME = "native-input"
        private const val NATIVE_INPUT_QUERY_VALUE = "true"
        private const val DEFAULT_SESSION_ALIVE = 60
        private const val REVOKE_URL = "https://duckduckgo.com/revoke-duckai-access"
        private const val ORIGIN_QUERY_NAME = "origin"
        private const val ORIGIN_VALUE_ADDRESS_BAR_PICKER = "funnel_addressbar_android__aitoggle"

        internal fun isVoiceModeUrl(uri: Uri): Boolean = uri.getQueryParameter(MODE_QUERY_NAME) == VOICE_MODE_QUERY_VALUE

        internal fun isPromptHandoverUrl(uri: Uri): Boolean = uri.getQueryParameter(PROMPT_QUERY_NAME) == PROMPT_QUERY_VALUE
    }
}
