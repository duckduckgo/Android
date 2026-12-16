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

package com.duckduckgo.duckchat.impl.responseready

import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.browser.api.BrowserLifecycleObserver
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import com.duckduckgo.duckchat.impl.repository.DuckChatFeatureRepository
import com.duckduckgo.duckchat.impl.responseready.ResponseReadyNotificationsUserSettings.State
import com.duckduckgo.privacy.config.api.PrivacyConfigCallbackPlugin
import com.duckduckgo.sync.api.DeviceSyncState
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject

/** The user's choice to get a notification when a Duck.ai response they left is ready. Off until the user turns it on. */
interface ResponseReadyNotificationsUserSettings {
    /**
     * Whether the setting is offered and whether it is on. Updates on every write, on remote config and Duck.ai or Chat History
     * changes, and when the app opens, which is when a change made in system settings shows up.
     */
    val state: StateFlow<State>

    /**
     * Runs the permission flow when the app can't post notifications yet, and stores the setting as on only if the app can post
     * afterwards. Returns when that flow ends, which may be after the user comes back from system settings. Returns whether [state]
     * is [State.ON] afterwards.
     */
    suspend fun tryEnable(): Boolean

    /** Stores the setting as off and removes posted response-ready notifications. */
    suspend fun disable()

    enum class State {
        /** Not offered: a feature flag is off, the user turned Duck.ai off, or Duck.ai sync is off. */
        HIDDEN,

        /** Offered, but Chat History is off, so the setting can't be on. */
        NEEDS_CHAT_HISTORY,

        OFF,

        /** The user turned it on and the app can post notifications. */
        ON,
    }
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class, binding = binding<ResponseReadyNotificationsUserSettings>())
@ContributesIntoSet(AppScope::class, binding = binding<BrowserLifecycleObserver>())
@ContributesIntoSet(AppScope::class, binding = binding<PrivacyConfigCallbackPlugin>())
class ResponseReadyNotificationsUserSettingsImpl @Inject constructor(
    private val duckChatFeature: Lazy<DuckChatFeature>,
    private val duckChatFeatureRepository: DuckChatFeatureRepository,
    private val deviceSyncState: DeviceSyncState,
    private val permission: ResponseReadyNotificationPermission,
    private val permissionBroker: ResponseNotificationsPermissionBroker,
    private val notifier: DuckAiResponseReadyNotifier,
    private val dispatchers: DispatcherProvider,
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
) : ResponseReadyNotificationsUserSettings, BrowserLifecycleObserver, PrivacyConfigCallbackPlugin {

    private val writes = AtomicInteger()

    @Volatile
    private var userChoice = false

    @Volatile
    private var isAvailable = false

    @Volatile
    private var isHistoryEnabled = false

    private val _state = MutableStateFlow(State.HIDDEN)
    override val state: StateFlow<State> = _state.asStateFlow()

    init {
        appCoroutineScope.launch(dispatchers.io()) {
            val write = writes.get()
            val stored = duckChatFeatureRepository.isResponseNotificationsUserEnabled()
            if (writes.get() == write) userChoice = stored
            update()
        }
        duckChatFeatureRepository.observeDuckChatUserEnabled()
            .onEach { refreshAvailability() }
            .launchIn(appCoroutineScope)
        // Turning Chat History off turns the setting off, and turning history back on doesn't restore it.
        duckChatFeatureRepository.observeAIChatHistoryEnabled()
            .onEach { enabled ->
                val turnedOff = isHistoryEnabled && !enabled
                isHistoryEnabled = enabled
                if (turnedOff) disable() else update()
            }
            .launchIn(appCoroutineScope)
    }

    // Synchronous, so a tab resuming right after sees the new value.
    override fun onOpen(isFreshLaunch: Boolean) {
        update()
    }

    override fun onPrivacyConfigDownloaded() = Unit

    // Called once the new feature flags are stored, so they can be read here.
    override fun onPrivacyConfigPersisted() {
        appCoroutineScope.launch { refreshAvailability() }
    }

    // Writes run in the app scope so they complete even if the caller goes away while they run.
    override suspend fun tryEnable(): Boolean = appCoroutineScope.async(dispatchers.io()) {
        val write = writes.incrementAndGet()
        if (!permission.canPost()) permissionBroker.runPermissionFlow()
        // A write that came while the permission flow ran, such as Chat History turning off, wins.
        if (writes.get() == write) store(permission.canPost())
        update() == State.ON
    }.await()

    override suspend fun disable() = appCoroutineScope.async(dispatchers.io()) {
        writes.incrementAndGet()
        store(false)
        // Updated before cancelling, so the tracker posts nothing after the cancel.
        update()
        runCatching { notifier.cancelAll(browserMode = null) }
        Unit
    }.await()

    private suspend fun store(enabled: Boolean) {
        duckChatFeatureRepository.setResponseNotificationsUserEnabled(enabled)
        userChoice = enabled
    }

    // Toggles are read directly, not through RealDuckChat's caches, which can lag behind a remote config change.
    // Without Duck.ai sync the page never reports Chat History changes, so the setting couldn't follow them.
    private suspend fun refreshAvailability() {
        isAvailable = withContext(dispatchers.io()) {
            val feature = duckChatFeature.value
            feature.self().isEnabled() &&
                feature.nativeChatInput().isEnabled() &&
                feature.nativeDuckAiSidebar().isEnabled() &&
                feature.useNativeStorageChatData().isEnabled() &&
                feature.duckAiNativeStorage().isEnabled() &&
                duckChatFeatureRepository.isDuckChatUserEnabled() &&
                feature.responseReadyNotifications().isEnabled() &&
                deviceSyncState.isDuckChatSyncFeatureEnabled()
        }
        update()
    }

    // Synchronized so that the last caller, which sees every earlier field write, sets the final value.
    @Synchronized
    private fun update(): State {
        val newState = when {
            !isAvailable -> State.HIDDEN
            !isHistoryEnabled -> State.NEEDS_CHAT_HISTORY
            userChoice && permission.canPost() -> State.ON
            else -> State.OFF
        }
        _state.value = newState
        return newState
    }
}
