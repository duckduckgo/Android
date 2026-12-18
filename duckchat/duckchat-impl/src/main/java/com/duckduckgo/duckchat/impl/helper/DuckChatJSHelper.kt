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

package com.duckduckgo.duckchat.impl.helper

import androidx.annotation.VisibleForTesting
import com.duckduckgo.app.browser.DuckDuckGoUrlDetector
import com.duckduckgo.app.browser.favicon.FaviconManager
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.tabs.model.DuckAiTabSessionRepository
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.browser.api.install.AppInstall
import com.duckduckgo.browser.api.wideevents.BrowserInteractionsPlugin
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.browsermode.api.FireMode
import com.duckduckgo.browsermode.api.RegularMode
import com.duckduckgo.common.ui.view.encodeBitmapToBase64
import com.duckduckgo.common.utils.ConflatedJob
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.common.utils.plugins.PluginPoint
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.duckchat.api.DuckAiPdfMetadata
import com.duckduckgo.duckchat.api.DuckAiSessionCallback
import com.duckduckgo.duckchat.api.DuckAiSessionExitTrigger
import com.duckduckgo.duckchat.api.DuckAiTermsConsent
import com.duckduckgo.duckchat.api.DuckChatEntryPoint
import com.duckduckgo.duckchat.api.nativeinput.NativeInputStateProvider
import com.duckduckgo.duckchat.api.nativeinput.NativeInputStatePublisher
import com.duckduckgo.duckchat.impl.ChatState
import com.duckduckgo.duckchat.impl.ChatState.HIDE
import com.duckduckgo.duckchat.impl.ChatState.SHOW
import com.duckduckgo.duckchat.impl.DuckChatInternal
import com.duckduckgo.duckchat.impl.EditPromptRequest
import com.duckduckgo.duckchat.impl.ModelTier
import com.duckduckgo.duckchat.impl.ReportMetric
import com.duckduckgo.duckchat.impl.ReportMetric.USER_DID_SUBMIT_FIRST_PROMPT
import com.duckduckgo.duckchat.impl.ReportMetric.USER_DID_SUBMIT_PROMPT
import com.duckduckgo.duckchat.impl.clienttools.ClientToolsExecutor
import com.duckduckgo.duckchat.impl.contextual.PdfPageContextResolver
import com.duckduckgo.duckchat.impl.feature.DuckAiChatHistoryFeature
import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import com.duckduckgo.duckchat.impl.feature.maxHistoryCount
import com.duckduckgo.duckchat.impl.feature.recentDaysCutoff
import com.duckduckgo.duckchat.impl.history.OpenChatRequestStore
import com.duckduckgo.duckchat.impl.messaging.sync.isSyncable
import com.duckduckgo.duckchat.impl.models.AIChatAttachmentUsage
import com.duckduckgo.duckchat.impl.models.Tool
import com.duckduckgo.duckchat.impl.nativeinput.ChatStateStore
import com.duckduckgo.duckchat.impl.nativeinput.NewChatHintsUsage
import com.duckduckgo.duckchat.impl.pendingresponse.DuckAiPendingResponseTracker
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelSurface
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixels
import com.duckduckgo.duckchat.impl.responseready.ResponseReadyNotificationsUserSettings
import com.duckduckgo.duckchat.impl.store.DuckChatDataStore
import com.duckduckgo.duckchat.impl.ui.nativeinput.attachment.LimitsHandler
import com.duckduckgo.duckchat.impl.ui.nativeinput.edit.SubmittedFile
import com.duckduckgo.duckchat.impl.ui.nativeinput.edit.SubmittedImage
import com.duckduckgo.duckchat.impl.ui.nativeinput.suggestions.reader.selectChatSuggestions
import com.duckduckgo.duckchat.impl.voice.VoiceSessionStateManager
import com.duckduckgo.duckchat.impl.wideevents.DuckAiEntryWideEvent
import com.duckduckgo.duckchat.impl.wideevents.DuckAiResponseWaitWideEvent
import com.duckduckgo.duckchat.store.impl.DuckAiChatStore
import com.duckduckgo.duckchat.store.impl.DuckAiUserDefaultModelSetting
import com.duckduckgo.js.messaging.api.JsCallbackData
import com.duckduckgo.js.messaging.api.SubscriptionEventData
import com.duckduckgo.subscriptions.api.Subscriptions
import dev.zacsweers.metro.ContributesBinding
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import logcat.logcat
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicReference
import java.util.regex.Pattern
import javax.inject.Inject
import com.duckduckgo.duckchat.api.PageContextTrigger as Trigger
import com.duckduckgo.duckchat.impl.responseready.ResponseReadyNotificationsUserSettings.State as ResponseNotificationsState

interface DuckChatJSHelper {
    suspend fun processJsCallbackMessage(
        featureName: String,
        method: String,
        id: String?,
        data: JSONObject?,
        mode: Mode = Mode.FULL,
        pageContext: String = "",
        tabId: String = "",
        browserMode: BrowserMode = BrowserMode.REGULAR,
        pageUrl: String? = null,
        allowAutomaticPageContextAttachment: Boolean = true,
    ): JsCallbackData?

    fun onNativeAction(action: NativeAction): SubscriptionEventData

    /**
     * Opens each chat picked in the Chats list for [tabId] in that tab's Duck.ai page, by sending `submitOpenChatAction`
     * through [push]. When the page can't open it or doesn't answer in time (e.g. an older page), calls [loadUrl] with the
     * chat's URL so the tab loads it instead. Suspends until cancelled.
     */
    suspend fun handleOpenChatRequests(
        tabId: String,
        push: suspend (SubscriptionEventData) -> Unit,
        loadUrl: (String) -> Unit,
    )

    suspend fun enrichPageContextIfPossible(
        tabId: String,
        pageContext: String,
    ): String

    fun storeTabContextPromptEvent(
        prompt: String,
        pageContexts: List<JSONObject>,
    )

    fun clearTabContextPromptEvent()

    /**
     * Settles client tool calls of the chat in [tabId], hosted in the contextual sheet when [contextual], still waiting for permission as
     * `cancelled`; call when its chat page goes away.
     */
    fun cancelPendingClientToolCalls(
        tabId: String,
        contextual: Boolean,
    )

    fun consumeTabContextPromptOnHandoff(
        method: String,
        browserMode: BrowserMode,
    ): SubscriptionEventData?
}

enum class Mode {
    FULL,
    CONTEXTUAL,
}

/** The page's answer to `submitOpenChatAction`. */
enum class OpenChatOutcome {
    OPENED,
    NOT_FOUND,
    FAILED,
}

enum class NativeAction {
    NEW_CHAT,
    SIDEBAR,
    DUCK_AI_SETTINGS,
    DUCK_AI_MODEL_SELECTION_SETTINGS,
    END_VOICE_SESSION,
    CUSTOMIZE_RESPONSES,
}

@ContributesBinding(AppScope::class)
class RealDuckChatJSHelper @Inject constructor(
    private val duckChat: DuckChatInternal,
    private val duckChatPixels: DuckChatPixels,
    private val dataStore: DuckChatDataStore,
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
    private val dispatcherProvider: DispatcherProvider,
    private val pendingTabContextStore: PendingTabContextStore,
    private val pendingNativePromptStore: PendingNativePromptStore,
    private val faviconManager: FaviconManager,
    private val duckChatFeature: DuckChatFeature,
    private val voiceSessionStateManager: VoiceSessionStateManager,
    private val limitsHandler: LimitsHandler,
    private val nativeInputStatePublisher: NativeInputStatePublisher,
    private val nativeInputStateProvider: NativeInputStateProvider,
    private val appInstall: AppInstall,
    private val appBuildConfig: AppBuildConfig,
    private val subscriptions: Subscriptions,
    private val editPromptSessionStore: EditPromptSessionStore,
    private val browserInteractionsPlugins: PluginPoint<BrowserInteractionsPlugin>,
    private val duckAiSessionCallback: DuckAiSessionCallback,
    private val entryWideEvent: Lazy<DuckAiEntryWideEvent>,
    @RegularMode private val regularChatStore: DuckAiChatStore,
    @FireMode private val fireChatStore: DuckAiChatStore,
    private val duckAiChatHistoryFeature: DuckAiChatHistoryFeature,
    private val termsConsent: DuckAiTermsConsent,
    private val pdfPageContextResolver: PdfPageContextResolver,
    private val chatStateStore: ChatStateStore,
    private val responseWaitWideEvent: DuckAiResponseWaitWideEvent,
    private val pendingResponseTracker: DuckAiPendingResponseTracker,
    private val duckDuckGoUrlDetector: DuckDuckGoUrlDetector,
    private val tabSessions: DuckAiTabSessionRepository,
    private val newChatHintsUsage: NewChatHintsUsage,
    private val clientToolsExecutor: ClientToolsExecutor,
    private val userDefaultModelSetting: DuckAiUserDefaultModelSetting,
    private val responseNotificationsUserSettings: ResponseReadyNotificationsUserSettings,
    private val openChatRequestStore: OpenChatRequestStore,
) : DuckChatJSHelper {

    private val registerOpenedJob = ConflatedJob()
    private val activeEditSessionId = AtomicReference<String?>(null)
    private val pendingOpenChat = AtomicReference<PendingOpenChat?>(null)

    override suspend fun processJsCallbackMessage(
        featureName: String,
        method: String,
        id: String?,
        data: JSONObject?,
        mode: Mode,
        pageContext: String,
        tabId: String,
        browserMode: BrowserMode,
        pageUrl: String?,
        allowAutomaticPageContextAttachment: Boolean,
    ): JsCallbackData? {
        fun registerDuckChatIsOpenDebounced(windowMs: Long = 500L) {
            // we debounced because METHOD_GET_AI_CHAT_NATIVE_HANDOFF_DATA can be called more than once
            // in some cases, eg. when opening duck.ai with query already
            registerOpenedJob += appCoroutineScope.launch(dispatcherProvider.io()) {
                delay(windowMs)
                duckChatPixels.reportOpen()
            }
        }

        return when (method) {
            METHOD_GET_AI_CHAT_NATIVE_HANDOFF_DATA ->
                id?.let {
                    getAIChatNativeHandoffData(featureName, method, it)
                }.also {
                    if (voiceSessionStateManager.isVoiceSessionActive(tabId)) {
                        // NOTE: Force end native chat state if duck ai chat has been refreshed with an active voice session
                        voiceSessionStateManager.onVoiceSessionEnded(tabId)
                    }
                    registerDuckChatIsOpenDebounced()
                }

            METHOD_GET_AI_CHAT_NATIVE_CONFIG_VALUES ->
                id?.let {
                    getAIChatNativeConfigValues(featureName, method, it, mode, browserMode, pageUrl)
                }

            METHOD_GET_AI_CHATS ->
                id?.let {
                    getAIChats(featureName, method, it, data, browserMode)
                }

            METHOD_GET_AI_CHAT_NATIVE_PROMPT ->
                id?.let {
                    getAIChatNativePrompt(featureName, method, it, mode, tabId, browserMode)
                }

            METHOD_OPEN_AI_CHAT -> {
                val payload = extractPayload(data)
                dataStore.updateUserPreferences(payload)
                val entryPoint = when {
                    mode == Mode.CONTEXTUAL -> DuckChatEntryPoint.CONTEXTUAL_CHAT
                    pageUrl?.let(duckDuckGoUrlDetector::isDuckDuckGoQueryUrl) == true -> DuckChatEntryPoint.SERP
                    else -> DuckChatEntryPoint.DIRECT_URL
                }
                duckChat.openNewDuckChatSession(entryPoint)
                null
            }

            METHOD_CLOSE_AI_CHAT -> {
                if (mode == Mode.FULL && tabId.isNotEmpty()) {
                    duckAiSessionCallback.onExitIntent(tabId, DuckAiSessionExitTrigger.BACK_OR_CLOSE)
                }
                duckChat.closeDuckChat()
                null
            }

            METHOD_OPEN_AI_CHAT_SETTINGS -> {
                // An unknown section falls back to the settings top, as the web expects.
                when (data?.optString(SECTION)) {
                    SECTION_BROWSER_PERMISSIONS -> duckChat.openBrowserAccessSettings()
                    else -> duckChat.openDuckChatSettings()
                }
                null
            }

            METHOD_RESPONSE_STATE -> {
                if (tabId.isNotEmpty()) {
                    ChatState
                        .fromValue(data?.optString("status"))
                        ?.let { status -> chatStateStore.update(chatStateKey(tabId, mode), status) }
                }
                if (mode == Mode.FULL && tabId.isNotEmpty()) {
                    val status = data?.optString("status").orEmpty()
                    responseWaitWideEvent.onResponseState(tabId, status)
                    pendingResponseTracker.onResponseState(tabId, status, browserMode)
                }
                data?.optJSONObject("attachments")?.let { attachments ->
                    val usage = AIChatAttachmentUsage(
                        imagesUsed = attachments.optInt("imagesUsed", 0),
                        filesUsed = attachments.optInt("filesUsed", 0),
                        fileSizeBytesUsed = attachments.optLong("fileSizeBytesUsed", 0L),
                    )
                    limitsHandler.setConversationImagesUsed(usage.imagesUsed)
                    limitsHandler.setConversationFilesUsed(usage.filesUsed, usage.fileSizeBytesUsed)
                }
                null
            }

            METHOD_HIDE_CHAT_INPUT -> {
                if (tabId.isNotEmpty()) chatStateStore.update(chatStateKey(tabId, mode), HIDE)
                null
            }

            METHOD_SHOW_CHAT_INPUT -> {
                if (tabId.isNotEmpty()) chatStateStore.update(chatStateKey(tabId, mode), SHOW)
                null
            }
            METHOD_DISABLE_CHAT_INPUT -> {
                // submitEnabled is per-tab state and we have the tabId here, so we write it directly via
                // the publisher. The widget VM reads it from NativeInputState.
                if (tabId.isNotEmpty()) nativeInputStatePublisher.update(tabId) { it.copy(submitEnabled = false) }
                null
            }

            METHOD_ENABLE_CHAT_INPUT -> {
                if (tabId.isNotEmpty()) nativeInputStatePublisher.update(tabId) { it.copy(submitEnabled = true) }
                null
            }

            METHOD_SHOW_MODEL_PICKER -> {
                if (tabId.isNotEmpty()) {
                    duckChat.requestShowModelPicker(tabId)
                    val surface = DuckChatPixelSurface.from(nativeInputStateProvider.stateForTab(tabId).value.inputContext)
                    duckChatPixels.fireShowModelPicker(surface)
                }
                null
            }

            METHOD_OPEN_KEYBOARD ->
                id?.let {
                    val selector = extractOpenKeyboardSelector(data) ?: DEFAULT_SELECTOR
                    getOpenKeyboardResponse(featureName, method, it, selector)
                }

            METHOD_EXECUTE_CLIENT_TOOL ->
                id?.let {
                    val reply = clientToolsExecutor.execute(data, pageUrl, tabId, browserMode, contextual = mode == Mode.CONTEXTUAL)
                    JsCallbackData(reply, featureName, method, it)
                }

            METHOD_EDIT_PROMPT ->
                id?.let { editPrompt(featureName, method, it, data, mode, tabId) }

            METHOD_GET_RESPONSE_NOTIFICATIONS_STATE ->
                id?.let {
                    responseNotificationsReply(
                        featureName,
                        method,
                        it,
                        responseNotificationsUserSettings.state.value == ResponseNotificationsState.ON,
                    )
                }

            // The reply stays open while the permission flow runs, which may include a visit to system settings.
            METHOD_SET_RESPONSE_NOTIFICATIONS_ENABLED ->
                id?.let {
                    val requested = data?.opt(RESPONSE_NOTIFICATIONS_ENABLED) as? Boolean
                    val enabled = when (requested) {
                        true -> responseNotificationsUserSettings.tryEnable()
                        false -> responseNotificationsUserSettings.disable().let { false }
                        null -> responseNotificationsUserSettings.state.value == ResponseNotificationsState.ON
                    }
                    responseNotificationsReply(featureName, method, it, enabled)
                }

            METHOD_CANCEL_EDIT -> {
                activeEditSessionId.get()?.let { editPromptSessionStore.resolve(it, EditPromptResult.Cancelled) }
                null
            }

            METHOD_AI_CHAT_PROMO_VISIBILITY -> {
                val isVisible = data?.opt("visible") as? Boolean
                if (mode == Mode.FULL && tabId.isNotEmpty() && isVisible != null) {
                    newChatHintsUsage.onPromoVisibilityChanged(tabId, isVisible)
                }
                null
            }

            REPORT_METRIC -> {
                val reportMetric = ReportMetric.fromValue(data?.optString("metricName"))
                val modelTier = ModelTier.fromValue(data?.optString("modelTier"))
                val source = data?.optString("source")?.takeIf { it.isNotBlank() }

                reportMetric?.let {
                    val isPrompt = it == USER_DID_SUBMIT_PROMPT || it == USER_DID_SUBMIT_FIRST_PROMPT
                    val entrySource = if (isPrompt) {
                        if (mode == Mode.CONTEXTUAL) "contextual_chat" else tabSessions.getEntryPointSource(tabId)
                    } else {
                        source
                    }
                    duckChatPixels.sendReportMetricPixel(it, browserMode, modelTier, entrySource)
                    if (isPrompt) {
                        browserInteractionsPlugins.getPlugins().forEach { plugin -> plugin.onAiPromptSubmitted(entrySource) }
                        if (mode == Mode.FULL && tabId.isNotEmpty()) {
                            duckAiSessionCallback.onPromptSubmitted(tabId)
                        } else if (mode == Mode.CONTEXTUAL && tabId.isNotEmpty()) {
                            entryWideEvent.value.onPromptSubmitted(tabId)
                        }
                    }
                    if (it == ReportMetric.USER_DID_CREATE_NEW_CHAT && mode == Mode.FULL && tabId.isNotEmpty()) {
                        duckAiSessionCallback.onNewChatCreated(tabId)
                    }
                }
                null
            }

            METHOD_GET_PAGE_CONTEXT -> {
                id?.let {
                    val reason = data?.optString(REASON) ?: REASON_USER_ACTION
                    if (pdfPageContextResolver.isEnabled()) {
                        val includeData = reason == REASON_USER_ACTION ||
                            (reason == REASON_INIT && allowAutomaticPageContextAttachment && duckChat.isAutomaticContextAttachmentEnabled())
                        val resolved = pdfPageContextResolver.resolve(
                            tabId,
                            pageContext.takeIf { it.isNotEmpty() },
                            includeData,
                            if (reason == REASON_USER_ACTION) Trigger.USER_REQUEST else Trigger.AUTO,
                        )
                        if (resolved == null || resolved is PdfPageContextResolver.Result.Pdf) {
                            if (resolved is PdfPageContextResolver.Result.Pdf && reason == REASON_USER_ACTION && resolved.data != null) {
                                duckChatPixels.reportContextualPageContextManuallyAttachedFrontend()
                            }
                            return when {
                                resolved == null -> getEmptyPageContextResponse(featureName, method, it, reason)
                                // A too-large PDF still goes back as metadata, as on macOS, so the web composer can say why.
                                reason == REASON_USER_ACTION && resolved.document.availability == DuckAiPdfMetadata.Availability.UNAVAILABLE ->
                                    getEmptyPageContextResponse(featureName, method, it, reason)
                                else -> getPageContextResponse(featureName, method, it, resolved.toJson())
                            }
                        }
                    }
                    if (pageContext.isNotEmpty()) {
                        when (reason) {
                            REASON_USER_ACTION -> {
                                val context = runCatching { JSONObject(pageContext) }.getOrNull()
                                if (context == null) {
                                    getEmptyPageContextResponse(featureName, method, it, reason)
                                } else {
                                    duckChatPixels.reportContextualPageContextManuallyAttachedFrontend()
                                    getPageContextResponse(featureName, method, it, context)
                                }
                            }

                            REASON_INIT -> {
                                if (duckChat.isAutomaticContextAttachmentEnabled()) {
                                    getPageContextResponse(featureName, method, it, JSONObject(pageContext))
                                } else {
                                    getEmptyPageContextResponse(featureName, method, it)
                                }
                            }

                            else -> {
                                getEmptyPageContextResponse(featureName, method, it)
                            }
                        }
                    } else {
                        logcat { "Duck.ai Contextual: page context is empty, can't add it" }
                        getEmptyPageContextResponse(featureName, method, it, reason)
                    }
                }
            }

            METHOD_TOGGLE_PAGE_CONTEXT -> {
                val isEnabled = data?.optBoolean(ENABLED)
                if (isEnabled != null) {
                    if (!isEnabled) {
                        duckChatPixels.reportContextualPageContextRemovedFrontend()
                    }
                }
                null
            }

            METHOD_VOICE_SESSION_STARTED -> {
                voiceSessionStateManager.onVoiceSessionStarted(tabId)
                duckChatPixels.reportVoiceSessionStarted()
                null
            }

            METHOD_VOICE_SESSION_ENDED -> {
                voiceSessionStateManager.onVoiceSessionEnded(tabId)
                null
            }

            METHOD_OPEN_CHAT_ACTION_HANDLED -> {
                onOpenChatActionHandled(data)
                null
            }

            else -> {
                logcat { "Duck.ai: JS method $method" }
                null
            }
        }
    }

    override fun onNativeAction(action: NativeAction): SubscriptionEventData {
        val subscriptionName = when (action) {
            NativeAction.NEW_CHAT -> SUBSCRIPTION_NEW_CHAT
            NativeAction.SIDEBAR -> SUBSCRIPTION_TOGGLE_SIDEBAR
            NativeAction.DUCK_AI_SETTINGS -> SUBSCRIPTION_DUCK_AI_SETTINGS
            NativeAction.DUCK_AI_MODEL_SELECTION_SETTINGS -> SUBSCRIPTION_DUCK_AI_SETTINGS
            NativeAction.END_VOICE_SESSION -> SUBSCRIPTION_END_VOICE_SESSION
            NativeAction.CUSTOMIZE_RESPONSES -> SUBSCRIPTION_CUSTOMIZE_RESPONSES
        }

        val params = when (action) {
            NativeAction.DUCK_AI_MODEL_SELECTION_SETTINGS -> JSONObject()
                .put(SETTINGS_SECTION, SETTINGS_SECTION_CHATS)
                .put(SETTINGS_ACTION, SETTINGS_ACTION_OPEN_DEFAULT_MODEL_PICKER)
            else -> JSONObject()
        }

        return SubscriptionEventData(
            DUCK_CHAT_FEATURE_NAME,
            subscriptionName,
            params,
        )
    }

    // collectLatest: a newer pick cancels an older one still waiting, so the older never falls back.
    override suspend fun handleOpenChatRequests(
        tabId: String,
        push: suspend (SubscriptionEventData) -> Unit,
        loadUrl: (String) -> Unit,
    ) {
        openChatRequestStore.requestsFor(tabId).collectLatest { request ->
            if (openChat(request.chatId, push) == OpenChatOutcome.OPENED) {
                // No page load may follow (e.g. the chat was already open), so claim the pick's entry point here.
                withContext(dispatcherProvider.io()) {
                    tabSessions.tryClaimEntryPointSource(tabId, request.fallbackUrl)
                }
            } else {
                loadUrl(request.fallbackUrl)
            }
        }
    }

    /**
     * Asks the Duck.ai page to open [chatId] in place by sending `submitOpenChatAction` through [push], superseding
     * an earlier open still waiting for its answer.
     *
     * @return the page's answer, or null when superseded or the page doesn't answer in time (e.g. an older page).
     */
    @VisibleForTesting
    internal suspend fun openChat(
        chatId: String,
        push: suspend (SubscriptionEventData) -> Unit,
    ): OpenChatOutcome? {
        val pending = PendingOpenChat(chatId)
        pendingOpenChat.getAndSet(pending)?.reply?.complete(null)
        return try {
            push(SubscriptionEventData(DUCK_CHAT_FEATURE_NAME, SUBSCRIPTION_OPEN_CHAT, JSONObject().put(OPEN_CHAT_CHAT_ID, chatId)))
            withTimeoutOrNull(OPEN_CHAT_REPLY_TIMEOUT_MS) { pending.reply.await() }
        } finally {
            pendingOpenChat.compareAndSet(pending, null)
        }
    }

    private fun onOpenChatActionHandled(data: JSONObject?) {
        val chatId = data?.optString(OPEN_CHAT_CHAT_ID) ?: return
        val pending = pendingOpenChat.get()?.takeIf { it.chatId == chatId } ?: return
        val outcome = when (data.optString(OPEN_CHAT_STATUS)) {
            OPEN_CHAT_STATUS_OPENED -> OpenChatOutcome.OPENED
            OPEN_CHAT_STATUS_NOT_FOUND -> OpenChatOutcome.NOT_FOUND
            else -> OpenChatOutcome.FAILED
        }
        pending.reply.complete(outcome)
    }

    private class PendingOpenChat(val chatId: String) {
        val reply = CompletableDeferred<OpenChatOutcome?>()
    }

    override suspend fun enrichPageContextIfPossible(
        tabId: String,
        pageContext: String,
    ): String {
        val json = JSONObject(pageContext)
        val url = json.optString("url").takeIf { it.isNotBlank() }
        if (url != null) {
            val favicon = faviconManager.loadFromDisk(tabId, url)
            if (favicon != null) {
                val faviconBase64 = favicon.encodeBitmapToBase64()
                json.put(
                    "favicon",
                    JSONArray().put(
                        JSONObject().apply {
                            put("href", faviconBase64)
                            put("rel", "icon")
                        },
                    ),
                )
            }
        }
        return json.toString()
    }

    override fun storeTabContextPromptEvent(
        prompt: String,
        pageContexts: List<JSONObject>,
    ) {
        if (!duckChatFeature.chatTabAttachments().isEnabled()) return
        pendingTabContextStore.store(prompt, pageContexts)
    }

    override fun clearTabContextPromptEvent() {
        if (!duckChatFeature.chatTabAttachments().isEnabled()) return
        pendingTabContextStore.clear()
    }

    override fun cancelPendingClientToolCalls(
        tabId: String,
        contextual: Boolean,
    ) {
        clientToolsExecutor.cancelPendingCalls(tabId, contextual)
    }

    override fun consumeTabContextPromptOnHandoff(
        method: String,
        browserMode: BrowserMode,
    ): SubscriptionEventData? {
        if (!duckChatFeature.chatTabAttachments().isEnabled()) return null
        if (method != METHOD_GET_AI_CHAT_NATIVE_HANDOFF_DATA) return null
        val pending = pendingTabContextStore.consume() ?: return null

        val params = JSONObject().apply {
            put(PLATFORM, ANDROID)
            termsConsent.carry(this, browserMode)
            put("tool", "query")
            put(
                "query",
                JSONObject().apply {
                    put("prompt", pending.prompt)
                    put("autoSubmit", true)
                },
            )
            // TODO: Switch to "pageContexts" array once C-S-S and frontend support multiple contexts
            // put(
            //     "pageContexts",
            //     JSONArray().apply {
            //         pending.pageContexts.forEach { put(it) }
            //     },
            // )
            pending.pageContexts.firstOrNull()?.let { put("pageContext", it) }
        }

        return SubscriptionEventData(
            featureName = DUCK_CHAT_FEATURE_NAME,
            subscriptionName = SUBSCRIPTION_SUBMIT_NATIVE_PROMPT,
            params = params,
        )
    }

    private fun getAIChatNativeHandoffData(
        featureName: String,
        method: String,
        id: String,
    ): JsCallbackData {
        val jsonPayload =
            JSONObject().apply {
                put(PLATFORM, ANDROID)
                put(IS_HANDOFF_ENABLED, duckChat.isDuckChatFeatureEnabled())
                put(AI_CHAT_PAYLOAD, runBlocking { dataStore.fetchAndClearUserPreferences() })
            }
        return JsCallbackData(jsonPayload, featureName, method, id)
    }

    private suspend fun getAIChatNativeConfigValues(
        featureName: String,
        method: String,
        id: String,
        mode: Mode,
        browserMode: BrowserMode,
        pageUrl: String?,
    ): JsCallbackData {
        val supportsSubscription = withContext(dispatcherProvider.io()) {
            runCatching {
                subscriptions.isEligible()
            }.getOrElse {
                logcat { "DuckChat-Sync: failed to resolve purchase eligibility, defaulting to not eligible: ${it.message}" }
                false
            }
        }
        val (supportsNativeUsageWarnings, supportsDefaultModelSetting) = withContext(dispatcherProvider.io()) {
            val usageWarnings = browserMode != BrowserMode.FIRE &&
                duckChat.isNativeChatInputEnabled() &&
                duckChat.isNativeStorageEnabled()
            val defaultModelSetting = browserMode == BrowserMode.REGULAR && userDefaultModelSetting.isUserDefaultEnabled()
            usageWarnings to defaultModelSetting
        }
        val supportsHomePageChatSuggestions = supportsHomePageChatSuggestions(browserMode)
        val supportsResponseNotifications = responseNotificationsUserSettings.state.value != ResponseNotificationsState.HIDDEN
        val jsonPayload =
            JSONObject().apply {
                put(PLATFORM, ANDROID)
                put(IS_HANDOFF_ENABLED, duckChat.isDuckChatFeatureEnabled())
                put(SUPPORTS_CLOSING_AI_CHAT, true)
                put(SUPPORTS_OPENING_SETTINGS, true)
                put(SUPPORTS_NATIVE_CHAT_INPUT, duckChat.isNativeChatInputEnabled())
                put(SUPPORTS_NATIVE_PROMPT, duckChat.isNativeChatInputEnabled())
                put(SUPPORTS_NATIVE_PROMPT_EDITING, duckChat.isNativePromptEditingEnabled())
                put(SUPPORTS_CHAT_ID_RESTORATION, duckChat.isDuckChatFullScreenModeEnabled())
                put(SUPPORTS_IMAGE_UPLOAD, duckChat.isImageUploadEnabled())
                put(SUPPORTS_STANDALONE_MIGRATION, duckChat.isStandaloneMigrationEnabled())
                put(SUPPORTS_CANONICAL_CHAT_FORMAT, true)
                put(SUPPORTS_CHAT_FULLSCREEN_MODE, duckChat.isDuckChatFullScreenModeEnabled() && mode == Mode.FULL)
                put(SUPPORTS_CHAT_CONTEXTUAL_MODE, duckChat.isDuckChatContextualModeEnabled() && mode == Mode.CONTEXTUAL)
                put(SUPPORTS_CHAT_SYNC, duckChat.isChatSyncFeatureEnabled() && browserMode.isSyncable)
                put(SUPPORTS_PAGE_CONTEXT, duckChat.isDuckChatContextualModeEnabled() && mode == Mode.CONTEXTUAL)
                put(SUPPORTS_NATIVE_STORAGE, duckChat.isNativeStorageEnabled())
                put(SUPPORTS_NATIVE_USAGE_WARNINGS, supportsNativeUsageWarnings)
                if (supportsDefaultModelSetting) put(SUPPORTS_DEFAULT_MODEL_SETTING, true)
                put(
                    SUPPORTS_MULTIPLE_PAGE_CONTEXT,
                    duckChat.isDuckChatContextualModeEnabled() &&
                        duckChat.areMultipleContentAttachmentsEnabled(),
                )
                put(SUPPORTS_SUGGESTIONS, duckChat.isDuckChatContextualModeEnabled() && mode == Mode.CONTEXTUAL)
                put(SUPPORTS_SUBSCRIPTION, supportsSubscription)
                put(SUPPORTS_HOMEPAGE_CHAT_SUGGESTIONS, supportsHomePageChatSuggestions)
                put(SUPPORTS_BONUS_OFFER, duckChatFeature.duckAiPromoCampaigns().isEnabled())
                put(SUPPORTS_PROMO_CARDS, duckChatFeature.duckAiPromoCards().isEnabled())
                put(SUPPORTS_RESPONSE_NOTIFICATIONS, supportsResponseNotifications)
                // Omitted rather than false when off, matching iOS.
                if (duckChatFeature.unifiedToggleInputSimplifiedPromptBox().isEnabled()) {
                    put(SUPPORTS_CUSTOMIZE_RESPONSES_IN_SETTINGS, true)
                }
                put(INSTALL_TYPE, if (appBuildConfig.isAppReinstall()) INSTALL_TYPE_RETURNING else INSTALL_TYPE_NEW)
                getInstallAgeBucket()?.let { put(INSTALL_AGE, it) }
                clientToolsExecutor.clientToolsConfig(pageUrl, browserMode)?.let { put(CLIENT_TOOLS, it) }
            }.also { logcat { "DuckChat-Sync: getAIChatNativeConfigValues $it" } }
        return JsCallbackData(jsonPayload, featureName, method, id)
    }

    private fun chatStoreFor(browserMode: BrowserMode): DuckAiChatStore = when (browserMode) {
        BrowserMode.REGULAR -> regularChatStore
        BrowserMode.FIRE -> fireChatStore
    }

    private suspend fun supportsHomePageChatSuggestions(browserMode: BrowserMode): Boolean = withContext(dispatcherProvider.io()) {
        duckChatFeature.homepageChatSuggestions().isEnabled() &&
            duckChat.isNativeStorageEnabled() &&
            duckChatFeature.useNativeStorageChatData().isEnabled() &&
            chatStoreFor(browserMode).hasMigrated()
    }

    /**
     * Applies the same selection as the omnibar chat suggestions ([selectChatSuggestions]), capped at the homepage's
     * `maxChats` or the remote `maxHistoryCount` when it doesn't send one. Never returns message content.
     */
    private suspend fun getAIChats(
        featureName: String,
        method: String,
        id: String,
        data: JSONObject?,
        browserMode: BrowserMode,
    ): JsCallbackData {
        val chats = JSONArray()
        if (supportsHomePageChatSuggestions(browserMode)) {
            val query = data?.optString(GET_AI_CHATS_QUERY).orEmpty().trim()
            val maxChats = if (data?.has(GET_AI_CHATS_MAX_CHATS) == true) {
                data.optInt(GET_AI_CHATS_MAX_CHATS).coerceIn(1, MAX_CHATS_LIMIT)
            } else {
                duckAiChatHistoryFeature.maxHistoryCount()
            }
            withContext(dispatcherProvider.io()) {
                runCatching { chatStoreFor(browserMode).getChats() }
                    .onFailure { logcat { "Duck.ai: getAIChats failed to read chats: ${it.message}" } }
                    .getOrDefault(emptyList())
            }.selectChatSuggestions(
                query = query,
                maxSuggestions = maxChats,
                recentDaysCutoff = duckAiChatHistoryFeature.recentDaysCutoff(),
            ).forEach { chat ->
                chats.put(
                    JSONObject().apply {
                        put("chatId", chat.chatId)
                        put("title", chat.title)
                        put("pinned", chat.pinned)
                        put("lastEdit", chat.lastEdit.ifEmpty { null } ?: JSONObject.NULL)
                        put("model", chat.model.ifEmpty { null } ?: JSONObject.NULL)
                    },
                )
            }
        }
        return JsCallbackData(JSONObject().put(GET_AI_CHATS_CHATS, chats), featureName, method, id)
    }

    // Bucketed install age for the Duck.ai prompt pixel; null when there's no valid age (timestamp
    // not recorded yet or in the future), so the caller omits the param instead of sending a
    // misleading bucket.
    private suspend fun getInstallAgeBucket(): Int? =
        when (appInstall.getInstallAge()?.inWholeDays) {
            null -> null
            0L -> 0
            in 1L..7L -> 1
            in 8L..14L -> 2
            in 15L..21L -> 3
            in 22L..28L -> 4
            else -> 5
        }

    private fun getAIChatNativePrompt(
        featureName: String,
        method: String,
        id: String,
        mode: Mode,
        tabId: String,
        browserMode: BrowserMode,
    ): JsCallbackData {
        val pending = pendingNativePromptStore.consume()
        if (pending != null && mode == Mode.FULL && tabId.isNotEmpty()) {
            responseWaitWideEvent.onNativePromptSubmitted(tabId, browserMode, pending.reasoningEffort, pending.selectedTool)
            pendingResponseTracker.onNativePromptSubmitted(tabId, browserMode, pending.selectedTool?.let { Tool.from(it) })
        }
        val jsonPayload = JSONObject().apply {
            put(PLATFORM, ANDROID)
            if (pending != null) {
                if (pending.carriesTermsConsent) termsConsent.carry(this, browserMode)
                put("tool", "query")
                put(
                    "query",
                    JSONObject().apply {
                        put("prompt", pending.prompt)
                        put("autoSubmit", true)
                        if (pending.modelId != null) {
                            put("modelId", pending.modelId)
                        }
                        if (pending.reasoningEffort != null) {
                            put("reasoningEffort", pending.reasoningEffort)
                        }
                        if (pending.selectedTool != null) {
                            put("toolChoice", JSONArray().apply { put(pending.selectedTool) })
                        }
                        if (pending.images.isNotEmpty()) {
                            put(
                                "images",
                                JSONArray().apply {
                                    pending.images.forEach { image ->
                                        put(
                                            JSONObject().apply {
                                                put("data", image.base64Data)
                                                put("format", image.format)
                                            },
                                        )
                                    }
                                },
                            )
                        }
                        if (pending.files.isNotEmpty()) {
                            put(
                                "files",
                                JSONArray().apply {
                                    pending.files.forEach { file ->
                                        put(
                                            JSONObject().apply {
                                                put("data", file.base64Data)
                                                put("fileName", file.fileName)
                                                put("mimeType", file.mimeType)
                                            },
                                        )
                                    }
                                },
                            )
                        }
                        if (pending.pastedTexts.isNotEmpty()) {
                            put(TEXT_PASTED, pending.pastedTexts.toPastedTextsJsonArray())
                        }
                    },
                )
            }
        }
        return JsCallbackData(jsonPayload, featureName, method, id)
    }

    /**
     * Suspends until the edit screen resolves: the reply to this request *is* the submission, so the
     * frontend applies the edit through its existing path. The FE owns the timeout and falls back to
     * `cancelEdit`.
     */
    private fun responseNotificationsReply(featureName: String, method: String, id: String, enabled: Boolean): JsCallbackData =
        JsCallbackData(JSONObject().put(RESPONSE_NOTIFICATIONS_ENABLED, enabled), featureName, method, id)

    private suspend fun editPrompt(
        featureName: String,
        method: String,
        id: String,
        data: JSONObject?,
        mode: Mode,
        tabId: String,
    ): JsCallbackData {
        val payload = EditPromptPayload(
            prompt = data?.optString(EDIT_PROMPT) ?: "",
            images = data?.optJSONArray(EDIT_IMAGES).toSubmittedImages(),
            files = data?.optJSONArray(EDIT_FILES).toSubmittedFiles(),
            pastedTexts = data?.optJSONArray(TEXT_PASTED).toPastedTexts(),
        )
        val sessionId = editPromptSessionStore.open(payload)
        activeEditSessionId.set(sessionId)
        duckChat.requestEditPrompt(
            EditPromptRequest(sessionId = sessionId, tabId = tabId, contextual = mode == Mode.CONTEXTUAL),
        )
        val result = withTimeoutOrNull(EDIT_SESSION_TIMEOUT_MS) { editPromptSessionStore.await(sessionId) }
        if (result == null) {
            // Nobody claimed the session in time: force it closed so it doesn't hold its (possibly
            // multi-MB) attachments in the store forever.
            editPromptSessionStore.clear(sessionId)
        }
        // Only clears if still our session: a newer editPrompt may have already claimed the slot.
        activeEditSessionId.compareAndSet(sessionId, null)
        val params = when (result) {
            null -> JSONObject().apply { put(EDIT_CANCELLED, true) }
            is EditPromptResult.Submitted -> JSONObject().apply {
                put(EDIT_PROMPT, result.prompt)
                put(EDIT_IMAGES, result.images.toSubmittedImagesJsonArray())
                put(EDIT_FILES, result.files.toSubmittedFilesJsonArray())
                put(TEXT_PASTED, result.pastedTexts.toPastedTextsJsonArray())
            }
            EditPromptResult.Cancelled -> JSONObject().apply { put(EDIT_CANCELLED, true) }
        }
        return JsCallbackData(params, featureName, method, id)
    }

    private fun JSONArray?.toSubmittedImages(): List<SubmittedImage> {
        val array = this ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            array.optJSONObject(index)?.let {
                SubmittedImage(data = it.optString("data"), format = it.optString("format"))
            }
        }
    }

    private fun JSONArray?.toSubmittedFiles(): List<SubmittedFile> {
        val array = this ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            array.optJSONObject(index)?.let {
                SubmittedFile(
                    data = it.optString("data"),
                    fileName = it.optString("fileName"),
                    mimeType = it.optString("mimeType"),
                )
            }
        }
    }

    private fun JSONArray?.toPastedTexts(): List<String> {
        val array = this ?: return emptyList()
        return (0 until array.length()).mapNotNull { index -> array.optJSONObject(index)?.opt("content") as? String }
    }

    private fun List<String>.toPastedTextsJsonArray(): JSONArray = JSONArray().also { array ->
        forEach { array.put(JSONObject().put("content", it)) }
    }

    private fun List<SubmittedImage>.toSubmittedImagesJsonArray(): JSONArray = JSONArray().also { array ->
        forEach { image ->
            array.put(
                JSONObject().apply {
                    put("data", image.data)
                    put("format", image.format)
                },
            )
        }
    }

    private fun List<SubmittedFile>.toSubmittedFilesJsonArray(): JSONArray = JSONArray().also { array ->
        forEach { file ->
            array.put(
                JSONObject().apply {
                    put("data", file.data)
                    put("fileName", file.fileName)
                    put("mimeType", file.mimeType)
                },
            )
        }
    }

    private fun getEmptyPageContextResponse(
        featureName: String,
        method: String,
        id: String,
        reason: String? = null,
    ): JsCallbackData {
        val params = JSONObject().apply {
            put(PAGE_CONTEXT, JSONObject.NULL)
            // Automatic requests with no page are normal; only a user's request has failed.
            if (reason == REASON_USER_ACTION) put(PAGE_CONTEXT_ERROR, PAGE_CONTEXT_ERROR_UNAVAILABLE)
        }
        return JsCallbackData(params, featureName, method, id)
    }

    private suspend fun getPageContextResponse(
        featureName: String,
        method: String,
        id: String,
        pageContext: JSONObject,
    ): JsCallbackData {
        val params =
            JSONObject().apply {
                put(
                    PAGE_CONTEXT,
                    pageContext,
                )
            }

        return JsCallbackData(params, featureName, method, id)
    }

    private fun getOpenKeyboardResponse(
        featureName: String,
        method: String,
        id: String,
        selector: String,
    ): JsCallbackData {
        val jsonPayload =
            JSONObject().apply {
                val jsCall = "document.getElementsByName('$selector')[0]?.focus();"
                put(SELECTOR, jsCall)
                put(SUCCESS, true)
                put(ERROR, "")
            }
        return JsCallbackData(jsonPayload, featureName, method, id)
    }

    private fun chatStateKey(tabId: String, mode: Mode): String =
        if (mode == Mode.CONTEXTUAL) ChatStateStore.contextualKey(tabId) else tabId

    private fun extractPayload(data: JSONObject?): String? =
        data
            ?.takeIf {
                it.opt(AI_CHAT_PAYLOAD) != JSONObject.NULL
            }?.optString(AI_CHAT_PAYLOAD)

    private fun extractOpenKeyboardSelector(data: JSONObject?): String? {
        val fullSelector =
            data
                ?.takeIf {
                    it.opt(METHOD_OPEN_KEYBOARD_PAYLOAD) != JSONObject.NULL
                }?.optString(METHOD_OPEN_KEYBOARD_PAYLOAD)
        return fullSelector?.let {
            val pattern = Pattern.compile("""\[name="([^"]*)"\]""")
            val matcher = pattern.matcher(it)
            if (matcher.find()) {
                matcher.group(1)
            } else {
                null
            }
        }
    }

    companion object {
        const val DUCK_CHAT_FEATURE_NAME = "aiChat"
        const val METHOD_GET_AI_CHAT_NATIVE_HANDOFF_DATA = "getAIChatNativeHandoffData"
        const val METHOD_GET_AI_CHAT_NATIVE_CONFIG_VALUES = "getAIChatNativeConfigValues"
        private const val METHOD_GET_AI_CHAT_NATIVE_PROMPT = "getAIChatNativePrompt"
        private const val METHOD_OPEN_AI_CHAT = "openAIChat"
        const val METHOD_CLOSE_AI_CHAT = "closeAIChat"
        private const val METHOD_OPEN_AI_CHAT_SETTINGS = "openAIChatSettings"
        private const val SECTION = "section"
        private const val SECTION_BROWSER_PERMISSIONS = "browserPermissions"
        private const val METHOD_RESPONSE_STATE = "responseState"
        private const val METHOD_HIDE_CHAT_INPUT = "hideChatInput"
        private const val METHOD_SHOW_CHAT_INPUT = "showChatInput"
        private const val METHOD_DISABLE_CHAT_INPUT = "disableChatInput"
        private const val METHOD_ENABLE_CHAT_INPUT = "enableChatInput"
        private const val METHOD_SHOW_MODEL_PICKER = "showModelPicker"
        const val METHOD_GET_PAGE_CONTEXT = "getAIChatPageContext"
        const val METHOD_OPEN_KEYBOARD = "openKeyboard"
        private const val METHOD_GET_AI_CHATS = "getAIChats"
        private const val GET_AI_CHATS_QUERY = "query"
        private const val GET_AI_CHATS_MAX_CHATS = "maxChats"
        private const val GET_AI_CHATS_CHATS = "chats"
        private const val MAX_CHATS_LIMIT = 20
        private const val METHOD_EDIT_PROMPT = "editPrompt"
        private const val METHOD_EXECUTE_CLIENT_TOOL = "executeClientTool"
        private const val METHOD_CANCEL_EDIT = "cancelEdit"
        private const val METHOD_AI_CHAT_PROMO_VISIBILITY = "aiChatPromoVisibility"
        private const val METHOD_GET_RESPONSE_NOTIFICATIONS_STATE = "getResponseNotificationsState"
        private const val METHOD_SET_RESPONSE_NOTIFICATIONS_ENABLED = "setResponseNotificationsEnabled"
        private const val RESPONSE_NOTIFICATIONS_ENABLED = "enabled"

        // Backstop only: the FE owns the primary timeout and sends cancelEdit if it fires. This is long
        // enough to never interrupt a real edit, just to reclaim a session abandoned before the FE's own
        // timeout could run (e.g. process death mid-edit).
        const val EDIT_SESSION_TIMEOUT_MS = 10 * 60 * 1000L
        private const val EDIT_PROMPT = "prompt"
        private const val EDIT_IMAGES = "images"
        private const val EDIT_FILES = "files"
        private const val TEXT_PASTED = "textPasted"
        private const val EDIT_CANCELLED = "cancelled"
        private const val METHOD_TOGGLE_PAGE_CONTEXT = "togglePageContextTelemetry"
        private const val METHOD_VOICE_SESSION_STARTED = "voiceSessionStarted"
        private const val METHOD_VOICE_SESSION_ENDED = "voiceSessionEnded"
        private const val METHOD_OPEN_CHAT_ACTION_HANDLED = "openChatActionHandled"
        private const val OPEN_CHAT_CHAT_ID = "chatId"
        private const val OPEN_CHAT_STATUS = "status"
        private const val OPEN_CHAT_STATUS_OPENED = "opened"
        private const val OPEN_CHAT_STATUS_NOT_FOUND = "notFound"
        const val OPEN_CHAT_REPLY_TIMEOUT_MS = 1_500L
        private const val AI_CHAT_PAYLOAD = "aiChatPayload"
        private const val METHOD_OPEN_KEYBOARD_PAYLOAD = "selector"
        private const val IS_HANDOFF_ENABLED = "isAIChatHandoffEnabled"
        private const val PAGE_CONTEXT = "pageContext"
        private const val PAGE_CONTEXT_ERROR = "pageContextError"
        private const val PAGE_CONTEXT_ERROR_UNAVAILABLE = "unavailable"
        private const val SUPPORTS_CLOSING_AI_CHAT = "supportsClosingAIChat"
        private const val SUPPORTS_OPENING_SETTINGS = "supportsOpeningSettings"
        private const val SUPPORTS_NATIVE_CHAT_INPUT = "supportsNativeChatInput"
        private const val SUPPORTS_NATIVE_PROMPT = "supportsNativePrompt"
        private const val SUPPORTS_NATIVE_PROMPT_EDITING = "supportsNativePromptEditing"
        private const val SUPPORTS_IMAGE_UPLOAD = "supportsImageUpload"
        private const val SUPPORTS_CHAT_ID_RESTORATION = "supportsURLChatIDRestoration"
        private const val SUPPORTS_STANDALONE_MIGRATION = "supportsStandaloneMigration"
        private const val SUPPORTS_CANONICAL_CHAT_FORMAT = "supportsCanonicalChatFormat"
        private const val SUPPORTS_CHAT_FULLSCREEN_MODE = "supportsAIChatFullMode"
        private const val SUPPORTS_CHAT_CONTEXTUAL_MODE = "supportsAIChatContextualMode"
        private const val SUPPORTS_CHAT_SYNC = "supportsAIChatSync"
        private const val SUPPORTS_PAGE_CONTEXT = "supportsPageContext"
        private const val SUPPORTS_SUGGESTIONS = "supportsSuggestions"
        private const val SUPPORTS_MULTIPLE_PAGE_CONTEXT = "supportsMultipleContexts"
        private const val SUPPORTS_NATIVE_STORAGE = "supportsNativeStorage"
        private const val SUPPORTS_CUSTOMIZE_RESPONSES_IN_SETTINGS = "supportsCustomizeResponsesInSettings"
        private const val SUPPORTS_NATIVE_USAGE_WARNINGS = "supportsNativeUsageWarnings"
        private const val SUPPORTS_DEFAULT_MODEL_SETTING = "supportsDefaultModelSetting"
        private const val SUPPORTS_SUBSCRIPTION = "supportsSubscription"
        private const val SUPPORTS_HOMEPAGE_CHAT_SUGGESTIONS = "supportsHomePageChatSuggestions"
        private const val SUPPORTS_BONUS_OFFER = "supportsBonusOffer"
        private const val SUPPORTS_PROMO_CARDS = "supportsPromoCards"
        private const val SUPPORTS_RESPONSE_NOTIFICATIONS = "supportsResponseNotifications"
        private const val INSTALL_TYPE = "installType"
        private const val INSTALL_TYPE_NEW = "new"
        private const val INSTALL_TYPE_RETURNING = "returning"
        private const val INSTALL_AGE = "installAge"
        private const val CLIENT_TOOLS = "clientTools"
        private const val REPORT_METRIC = "reportMetric"
        private const val PLATFORM = "platform"
        private const val ANDROID = "android"
        const val REASON = "reason"
        const val REASON_USER_ACTION = "userAction"
        private const val REASON_INIT = "init"
        private const val ENABLED = "enabled"
        const val SELECTOR = "selector"
        private const val DEFAULT_SELECTOR = "'user-prompt'"
        private const val SUCCESS = "success"
        private const val ERROR = "error"
        private const val SUBSCRIPTION_NEW_CHAT = "submitNewChatAction"
        private const val SUBSCRIPTION_OPEN_CHAT = "submitOpenChatAction"
        private const val SUBSCRIPTION_TOGGLE_SIDEBAR = "submitToggleSidebarAction"
        private const val SUBSCRIPTION_DUCK_AI_SETTINGS = "submitOpenSettingsAction"
        private const val SETTINGS_SECTION = "section"
        private const val SETTINGS_SECTION_CHATS = "chats"
        private const val SETTINGS_ACTION = "action"
        private const val SETTINGS_ACTION_OPEN_DEFAULT_MODEL_PICKER = "openDefaultModelPicker"
        private const val SUBSCRIPTION_SUBMIT_NATIVE_PROMPT = "submitAIChatNativePrompt"
        private const val SUBSCRIPTION_END_VOICE_SESSION = "endVoiceSession"
        private const val SUBSCRIPTION_CUSTOMIZE_RESPONSES = "submitCustomizeResponsesAction"
    }
}
