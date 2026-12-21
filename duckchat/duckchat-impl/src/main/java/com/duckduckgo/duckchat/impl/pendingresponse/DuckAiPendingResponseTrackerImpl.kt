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

package com.duckduckgo.duckchat.impl.pendingresponse

import androidx.core.net.toUri
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.browser.api.BrowserLifecycleObserver
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.browsermode.api.FireMode
import com.duckduckgo.common.utils.AppUrl.ParamKey.QUERY
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.dataclearing.api.plugin.ClearableData
import com.duckduckgo.dataclearing.api.plugin.DataClearingPlugin
import com.duckduckgo.dataclearing.api.settings.DataClearingSettings
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.duckchat.api.DuckChat
import com.duckduckgo.duckchat.api.toChatIdOrNull
import com.duckduckgo.duckchat.impl.RealDuckChat
import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import com.duckduckgo.duckchat.impl.models.Tool
import com.duckduckgo.duckchat.impl.pendingresponse.PendingResponse.ScreenChange
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixels
import com.duckduckgo.duckchat.impl.responding.DuckAiRespondingServiceController
import com.duckduckgo.duckchat.impl.responseready.DuckAiResponseReadyMonitor
import com.duckduckgo.duckchat.impl.responseready.DuckAiResponseReadyNotifier
import com.duckduckgo.duckchat.impl.responseready.PageSignal
import com.duckduckgo.duckchat.impl.responseready.PageSignals
import com.duckduckgo.duckchat.impl.responseready.ResponseReadyNotificationsUserSettings
import com.duckduckgo.duckchat.impl.responseready.ResponseReadyNotificationsUserSettings.State
import com.duckduckgo.duckchat.impl.responseready.WaitResult
import com.duckduckgo.duckchat.impl.responseready.responseReadyRemoteSettings
import com.duckduckgo.duckchat.impl.voice.VoiceSessionStateManager
import com.duckduckgo.duckchat.store.impl.DuckAiNativeStorageDeletionListener
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import logcat.logcat
import javax.inject.Inject

/**
 * Every call is queued on one [Channel] and handled by a single consumer, so inputs are applied in the order they were sent and
 * the state below is never touched concurrently. Active response wait [Job]s run in a thread pool and their results are reported
 * back through the channel, so they are handled in order with other state calls.
 */
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class, binding = binding<DuckAiPendingResponseTracker>())
@ContributesBinding(AppScope::class, binding = binding<DuckAiNativeStorageDeletionListener>())
@ContributesIntoSet(AppScope::class, binding = binding<BrowserLifecycleObserver>())
@ContributesIntoSet(AppScope::class, binding = binding<DataClearingPlugin>())
class DuckAiPendingResponseTrackerImpl @Inject constructor(
    private val duckChat: DuckChat,
    private val duckChatFeature: Lazy<DuckChatFeature>,
    @param:FireMode private val fireTabRepository: Lazy<TabRepository>,
    private val voiceSessionStateManager: VoiceSessionStateManager,
    private val dataClearingSettings: DataClearingSettings,
    private val userSettings: ResponseReadyNotificationsUserSettings,
    private val readyMonitor: DuckAiResponseReadyMonitor,
    private val notifier: DuckAiResponseReadyNotifier,
    private val serviceController: DuckAiRespondingServiceController,
    private val pixels: Lazy<DuckChatPixels>,
    private val dispatchers: DispatcherProvider,
    @AppCoroutineScope appCoroutineScope: CoroutineScope,
) : DuckAiPendingResponseTracker,
    BrowserLifecycleObserver,
    DataClearingPlugin,
    DuckAiNativeStorageDeletionListener {

    private val coroutineScope = CoroutineScope(appCoroutineScope.coroutineContext + dispatchers.io().limitedParallelism(1))
    private val channel = Channel<Action>(capacity = Channel.UNLIMITED)

    private val responses = mutableListOf<TrackedPendingResponse>()
    private val chatVisibility = DuckAiChatVisibility(duckChat)
    private var keepAlive = false
    private var nextResponseId = 0L

    private val _onScreenResponse = MutableStateFlow<OnScreenResponse?>(null)
    override val onScreenResponse: StateFlow<OnScreenResponse?> = _onScreenResponse.asStateFlow()

    init {
        userSettings.state
            .onEach { channel.send(Action.NotificationsSettingChanged) }
            .launchIn(coroutineScope)

        userSettings.state
            .map { it == State.ON }
            .distinctUntilChanged()
            .dropWhile { isOn -> !isOn } // Skips the startup states, so notifications from an earlier process stay.
            .filter { isOn -> !isOn } // Each remaining false means the setting turned off.
            .onEach { channel.send(Action.NotificationsTurnedOff) } // Goes through the queue, so the cancel runs after any post in progress.
            .launchIn(coroutineScope)

        coroutineScope.launch {
            for (action in channel) {
                try {
                    logOnFailure(source = { "Handling ${action::class.simpleName}" }) {
                        processAction(action)
                    }
                    updateKeepAlive()
                    updateOnScreenResponse()
                } finally {
                    if (action is Action.ClearChats) action.cleared.complete(Unit)
                }
            }
        }
    }

    override fun onNativePromptSubmitted(tabId: String, browserMode: BrowserMode, selectedTool: Tool?) {
        channel.trySend(Action.NativePromptSubmitted(tabId, browserMode, isImageGeneration = selectedTool == Tool.IMAGE_GENERATION))
    }

    override fun onResponseState(tabId: String, status: String, browserMode: BrowserMode) {
        channel.trySend(Action.ResponseState(tabId, status, browserMode))
    }

    override fun onStopTapped(tabId: String) {
        channel.trySend(Action.StopTapped(tabId))
    }

    fun onLaunchLandingResolved(tabId: String?, url: String?) {
        channel.trySend(Action.ChatVisibility(ChatVisibilityEvent.LaunchLandingResolved(tabId, url)))
    }

    fun onDuckAiPageVisible(tabId: String, url: String) {
        channel.trySend(Action.ChatVisibility(ChatVisibilityEvent.DuckAiPageVisible(tabId, url)))
        // The page reports [onNativePromptSubmitted] for an address-bar prompt only once it has loaded,
        // which can be too late to start the service after the user leaves.
        // If the prompt is in the URL, we treat it as submitted right away and start tracking the response.
        if (isPromptHandoverWithQuery(url)) {
            channel.trySend(Action.PromptHandoverVisible(tabId))
        }
    }

    private fun isPromptHandoverWithQuery(url: String): Boolean {
        val uri = url.toUri()
        return RealDuckChat.isPromptHandoverUrl(uri) && !uri.getQueryParameter(QUERY).isNullOrBlank()
    }

    fun onSelectedTabChanged(tabId: String?, url: String?) {
        channel.trySend(Action.ChatVisibility(ChatVisibilityEvent.SelectedTabChanged(tabId, url)))
    }

    override fun onOpen(isFreshLaunch: Boolean) {
        channel.trySend(Action.ChatVisibility(ChatVisibilityEvent.AppOpened))
    }

    override fun onClose() {
        channel.trySend(Action.ChatVisibility(ChatVisibilityEvent.AppClosed))
    }

    // Returns once the cleared responses' waits and notifications are cancelled, since a Fire clear can kill the process right after.
    override suspend fun onClearData(types: Set<ClearableData>) {
        val cleared = CompletableDeferred<Unit>()
        channel.send(Action.ClearChats(types, cleared))
        cleared.await()
    }

    override fun onChatDeleted(chatId: String, browserMode: BrowserMode) {
        channel.trySend(Action.DeletedChats(chatId, browserMode))
    }

    override fun onAllChatsDeleted(browserMode: BrowserMode) {
        channel.trySend(Action.DeletedChats(chatId = null, browserMode = browserMode))
    }

    private suspend fun processAction(action: Action) {
        // Notifications are cancelled even while tracking is off or the response is no longer tracked, such as after a process restart.
        // Chat visibility is tracked even while the feature is off, so turning it on starts from the real screen state.
        when (action) {
            is Action.ChatVisibility -> {
                chatVisibility.update(action.event)
                cancelNotificationForChatOnScreen()
            }
            is Action.ClearChats -> action.types.forEach { cancelNotificationsClearedBy(it) }
            is Action.DeletedChats -> action.chatId?.let { cancelNotification(it) } ?: cancelAllNotifications(action.browserMode)
            is Action.NotificationsTurnedOff -> cancelAllNotifications(browserMode = null)
            else -> Unit
        }
        if (!isTrackingEnabled()) return dropAllResponses()
        when (action) {
            is Action.ChatVisibility -> reconcileOnScreen()
            is Action.NativePromptSubmitted -> startResponse(action.tabId, action.browserMode, action.isImageGeneration)
            is Action.PromptHandoverVisible -> startResponse(action.tabId, browserModeOf(action.tabId), isImageGeneration = null)
            is Action.ResponseState -> applyResponseState(action.tabId, action.status, action.browserMode)
            is Action.StopTapped -> responses.firstOrNull { it.isOnScreenIn(action.tabId) }?.done = true
            is Action.ClearChats -> action.types.forEach { abort(responses.clearedBy(it, duckChat)) }
            is Action.DeletedChats -> abort(responses.deletedBy(action.chatId, action.browserMode))
            is Action.ChatIdFound -> if (action.response.wait === action.wait) action.response.onChatIdFound(action.chatId)
            is Action.WaitFinished -> onWaitFinished(action)
            is Action.NotificationsSettingChanged -> onNotificationsSettingChanged()
            is Action.NotificationsTurnedOff -> Unit
        }
    }

    // Responses stay tracked while the setting is off, so a response the user left still notifies if the setting is turned on before it finishes.
    private fun onNotificationsSettingChanged() {
        for (response in responses) {
            when {
                !notifies(response) -> stopWait(response)
                response.away && !response.done && response.wait == null -> startWait(response)
            }
        }
    }

    private fun abort(aborted: List<TrackedPendingResponse>) {
        aborted.forEach { response ->
            responses.remove(response)
            if (response.away) stopWait(response)
        }
    }

    private suspend fun dropAllResponses() {
        responses.filter { it.away }.forEach { cancelNotification(it) }
        abort(responses.toList())
    }

    private suspend fun cancelNotificationForChatOnScreen() {
        chatVisibility.onScreen()?.chatId?.let { cancelNotification(it) }
    }

    private suspend fun cancelNotificationsClearedBy(type: ClearableData) {
        when (type) {
            is ClearableData.DuckChats.All -> cancelAllNotifications(browserMode = null)
            is ClearableData.DuckChats.AllForMode -> cancelAllNotifications(type.mode)
            is ClearableData.DuckChats.SelectedForMode -> {
                type.chatUrls.mapNotNull { it.toUri().toChatIdOrNull(duckChat) }.toSet().forEach { cancelNotification(it) }
            }
            else -> Unit
        }
    }

    private suspend fun cancelNotification(chatId: String) {
        logOnFailure(source = { "Duck.ai response ready cancellation" }) {
            notifier.cancel(chatId)
        }
    }

    /** A null [browserMode] cancels the notifications of every mode. */
    private suspend fun cancelAllNotifications(browserMode: BrowserMode?) {
        logOnFailure(source = { "Duck.ai response ready cancellation" }) {
            notifier.cancelAll(browserMode)
        }
    }

    private suspend fun browserModeOf(tabId: String): BrowserMode =
        if (fireTabRepository.value.getTab(tabId) != null) BrowserMode.FIRE else BrowserMode.REGULAR

    /** A null [isImageGeneration] means the caller doesn't know the selected tool, so a matched response keeps its own. */
    private suspend fun startResponse(tabId: String, browserMode: BrowserMode, isImageGeneration: Boolean?): TrackedPendingResponse {
        // An address-bar prompt is reported on each page load and again when the page picks it up. This deduplicates them.
        responses.firstOrNull {
            it.tabId == tabId && !it.done && !it.chatSwitchedAway && it.awaitingFirstProgressStatus
        }?.let { existing ->
            isImageGeneration?.let { existing.isImageGeneration = it }
            return existing
        }
        abort(responses.filter { it.isOnScreenIn(tabId) })
        val response = TrackedPendingResponse(
            id = nextResponseId++,
            tabId = tabId,
            browserMode = browserMode,
            canNotify = canNotify(tabId, browserMode),
        )
        response.isImageGeneration = isImageGeneration == true
        response.updateOnScreen(chatVisibility.onScreen())
        responses += response
        // A prompt from the address bar reaches the page only once it loads, which can be after the app was backgrounded or the tab switched.
        if (!chatVisibility.isAppOpen || chatVisibility.selectedTabId != tabId) {
            leave(response)
        }
        return response
    }

    private fun reconcileOnScreen() {
        val screen = chatVisibility.onScreen()
        for (response in responses.toList()) {
            when (response.updateOnScreen(screen)) {
                ScreenChange.ENTERED -> if (response.away) {
                    response.away = false
                    stopWait(response)
                    if (response.done) responses.remove(response)
                }
                ScreenChange.EXITED -> if (response.done) {
                    responses.remove(response)
                } else {
                    leave(response)
                }
                null -> Unit
            }
        }
    }

    private suspend fun applyResponseState(tabId: String, rawStatus: String, browserMode: BrowserMode) {
        val status = PendingResponseStatus.from(rawStatus)
        val response = responses.describedByStatusFrom(tabId)?.takeUnless { it.isRestartedOnScreen(status) }
            ?: startPageInitiatedResponse(tabId, status, browserMode)
            ?: return

        when {
            status == PendingResponseStatus.Ready && response.awaitingFirstProgressStatus -> return
            status.isProgress -> {
                response.awaitingFirstProgressStatus = false
                response.done = false
            }
            status.isTerminal -> response.done = true
        }
        val signal = response.pageSignals.onStatus(status)
        response.wait?.signals?.trySend(signal)
    }

    // A new stream for a finished response on screen, such as a regenerate or an edit, is a new response.
    private fun TrackedPendingResponse.isRestartedOnScreen(status: PendingResponseStatus): Boolean =
        onScreen && done && status is PendingResponseStatus.StartStream && !status.isReconnection

    private suspend fun startPageInitiatedResponse(
        tabId: String,
        status: PendingResponseStatus,
        browserMode: BrowserMode,
    ): TrackedPendingResponse? {
        // The page starts streams on its own too, such as an edit or a retry.
        // A reconnection recovers a stream that may already be finished, so it never starts tracking.
        return if (status is PendingResponseStatus.StartStream && !status.isReconnection) {
            startResponse(tabId, browserMode, isImageGeneration = null)
        } else {
            null
        }
    }

    private fun leave(response: TrackedPendingResponse) {
        response.away = true
        if (notifies(response)) startWait(response)
    }

    private fun startWait(response: TrackedPendingResponse) {
        response.wait?.job?.cancel()
        val wait = Wait()
        val tabId = response.tabId
        val chatId = response.chatId
        val settings = duckChatFeature.value.responseReadyRemoteSettings()
        wait.job = coroutineScope.launch(dispatchers.io()) {
            val result = readyMonitor.await(tabId, chatId, wait.signals, settings) { foundChatId ->
                channel.send(Action.ChatIdFound(response, wait, chatId = foundChatId))
            }
            channel.send(Action.WaitFinished(response, wait, result))
        }
        response.wait = wait
    }

    private suspend fun onWaitFinished(action: Action.WaitFinished) {
        val response = action.response
        // A stopped or replaced wait's result is ignored.
        if (response.wait !== action.wait) return
        response.wait = null
        when (action.result) {
            WaitResult.Ready -> {
                // The wait can end from the stored response while the paused page never reports a terminal status.
                response.done = true
                notifyReady(response)
            }
            WaitResult.TimedOut -> {
                logcat(tag = TAG) { "Duck.ai response wait timed out" }
                pixels.value.reportResponseReadyWaitTimedOut()
            }
            WaitResult.Stopped -> Unit
        }
    }

    private suspend fun notifyReady(response: TrackedPendingResponse) {
        if (!notifies(response)) return
        val chatId = response.chatId
        if (chatId == null) {
            logcat(tag = TAG) { "Duck.ai response ready before its chat ID was known; not notifying" }
            return
        }
        logOnFailure(source = { "Duck.ai response ready notification" }) {
            notifier.notifyReady(response.tabId, chatId, response.browserMode)
        }
    }

    private fun stopWait(response: TrackedPendingResponse) {
        response.wait?.job?.cancel()
        response.wait = null
    }

    private suspend fun cancelNotification(response: TrackedPendingResponse) {
        val chatId = response.chatId
        if (response.canNotify && chatId != null) cancelNotification(chatId)
    }

    private fun updateKeepAlive() {
        val enabled = responses.any { it.wait != null || (notifies(it) && !it.done && !it.away) }
        if (enabled == keepAlive) return
        keepAlive = enabled
        serviceController.setKeepAliveOnLeave(enabled)
    }

    private fun updateOnScreenResponse() {
        _onScreenResponse.value = responses.firstOrNull { it.onScreen }?.let {
            OnScreenResponse(
                id = it.id,
                tabId = it.tabId,
                chatId = it.chatId,
                browserMode = it.browserMode,
                isImageGeneration = it.isImageGeneration,
                canNotify = it.canNotify,
                done = it.done,
            )
        }
    }

    private suspend inline fun logOnFailure(source: () -> String, block: () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            logcat(tag = TAG) { "${source()} failed: ${e::class.simpleName}" }
        }
    }

    private fun isTrackingEnabled(): Boolean = userSettings.state.value.let { it == State.OFF || it == State.ON }

    // Reads the current setting, not the change action, so a wait that finishes before the change action is handled doesn't notify.
    private fun notifies(response: TrackedPendingResponse): Boolean = response.canNotify && userSettings.state.value == State.ON

    // Automatic clearing of chats means the user expects no trace of a chat once they leave, so it is treated like Fire mode.
    private suspend fun canNotify(tabId: String, browserMode: BrowserMode): Boolean {
        return browserMode == BrowserMode.REGULAR &&
            !voiceSessionStateManager.isVoiceSessionActive(tabId) &&
            dataClearingSettings.automaticallyCleared().firstOrNull().orEmpty().none { it is ClearableData.DuckChats }
    }

    private sealed class Action {
        data class NativePromptSubmitted(val tabId: String, val browserMode: BrowserMode, val isImageGeneration: Boolean) : Action()
        data class PromptHandoverVisible(val tabId: String) : Action()
        data class ResponseState(val tabId: String, val status: String, val browserMode: BrowserMode) : Action()
        data class StopTapped(val tabId: String) : Action()
        data class ChatVisibility(val event: ChatVisibilityEvent) : Action()
        data class ClearChats(val types: Set<ClearableData>, val cleared: CompletableDeferred<Unit>) : Action()

        /** A null [chatId] means every chat in that mode. */
        data class DeletedChats(val chatId: String?, val browserMode: BrowserMode) : Action()

        class ChatIdFound(val response: TrackedPendingResponse, val wait: Wait, val chatId: String) : Action()
        class WaitFinished(val response: TrackedPendingResponse, val wait: Wait, val result: WaitResult) : Action()
        data object NotificationsSettingChanged : Action()
        data object NotificationsTurnedOff : Action()
    }

    private class TrackedPendingResponse(
        val id: Long,
        tabId: String,
        browserMode: BrowserMode,
        /**
         * Whether a ready notification can apply to this response, read once when the response starts. Every use also checks the
         * user's notification setting. While true, the app stays alive as the response generates on screen.
         */
        val canNotify: Boolean,
    ) : PendingResponse(tabId, browserMode) {
        /** Set from the tool of the native prompt that started it. Page-initiated starts, such as edits and retries, carry no tool. */
        var isImageGeneration = false

        /** True from when the user leaves it while generating until they are back on its chat. */
        var away = false

        /**
         * True once the page reports a terminal status, the user taps stop or a wait finds the response ready. A done response is dropped
         * once it leaves or returns.
         */
        var done = false

        /**
         * True until the page reports progress. A new chat page opened for a prompt sent from the address bar reports 'ready' once it
         * loads, before streaming the response, so that 'ready' is ignored.
         */
        var awaitingFirstProgressStatus = true

        /** Fed every status, on screen or away, so a wait started later still knows a `start_stream` it did not see. */
        val pageSignals = PageSignals()

        /** Non-null while the user is away and a wait runs for it. */
        var wait: Wait? = null

        /** Takes the chat ID a wait read from the tab URL while the chat was off screen, so clearing or deleting that chat finds it. */
        fun onChatIdFound(chatId: String) {
            if (this.chatId == null) this.chatId = chatId
        }
    }

    /** A running wait, and the page signals it reads while the user is away. */
    private class Wait {
        val signals = Channel<PageSignal>(capacity = Channel.UNLIMITED)
        lateinit var job: Job
    }

    private companion object {
        const val TAG = "DuckAiPendingResponse"
    }
}
