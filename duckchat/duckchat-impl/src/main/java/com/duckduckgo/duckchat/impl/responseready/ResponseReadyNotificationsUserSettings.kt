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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject

/** The user's choice to get a notification when a Duck.ai response they left is ready. Off until the user turns it on. */
interface ResponseReadyNotificationsUserSettings {
    /**
     * True when the user turned the setting on and the app can post notifications. Re-read when the app opens, on [refresh] and after
     * every write.
     */
    val enabled: StateFlow<Boolean>

    /** Whether the setting can be offered. It doesn't check Chat History. With history off, the setting shows as disabled. */
    suspend fun isAvailable(): Boolean

    /** Re-reads the stored choice and whether the app can post, updates [enabled] and returns its new value. */
    suspend fun refresh(): Boolean

    /**
     * Runs the permission flow when the app can't post notifications yet, and stores the setting as on only if the app can post
     * afterwards. Returns when that flow ends, which may be after the user comes back from system settings. Returns the new [enabled].
     */
    suspend fun tryEnable(): Boolean

    /** Stores the setting as off and removes posted response-ready notifications. */
    suspend fun disable()
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class, binding = binding<ResponseReadyNotificationsUserSettings>())
@ContributesIntoSet(AppScope::class, binding = binding<BrowserLifecycleObserver>())
class ResponseReadyNotificationsUserSettingsImpl @Inject constructor(
    private val duckChatFeature: Lazy<DuckChatFeature>,
    private val duckChatFeatureRepository: DuckChatFeatureRepository,
    private val deviceSyncState: DeviceSyncState,
    private val permission: ResponseReadyNotificationPermission,
    private val permissionBroker: ResponseNotificationsPermissionBroker,
    private val notifier: DuckAiResponseReadyNotifier,
    private val dispatchers: DispatcherProvider,
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
) : ResponseReadyNotificationsUserSettings, BrowserLifecycleObserver {

    private val writes = AtomicInteger()
    private val _enabled = MutableStateFlow(false)
    override val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    init {
        appCoroutineScope.launch { refresh() }
    }

    override fun onOpen(isFreshLaunch: Boolean) {
        appCoroutineScope.launch { refresh() }
    }

    // Toggles are read directly, not through RealDuckChat's caches, which can lag behind a remote config change.
    // Without Duck.ai sync the page never reports Chat History changes, so the setting couldn't follow them.
    override suspend fun isAvailable(): Boolean = withContext(dispatchers.io()) {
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

    override suspend fun refresh(): Boolean = withContext(dispatchers.io()) {
        (duckChatFeatureRepository.isResponseNotificationsUserEnabled() && permission.canPost()).also { _enabled.value = it }
    }

    // Writes run in the app scope so they complete even if the caller goes away while they run.
    override suspend fun tryEnable(): Boolean = appCoroutineScope.async(dispatchers.io()) {
        val write = writes.incrementAndGet()
        if (!permission.canPost()) permissionBroker.runPermissionFlow()
        // A write that came while the permission flow ran, such as Chat History turning off, wins.
        if (writes.get() == write) duckChatFeatureRepository.setResponseNotificationsUserEnabled(permission.canPost())
        refresh()
    }.await()

    override suspend fun disable() = appCoroutineScope.async(dispatchers.io()) {
        writes.incrementAndGet()
        duckChatFeatureRepository.setResponseNotificationsUserEnabled(false)
        // Set before cancelling, so the tracker posts nothing after the cancel.
        _enabled.value = false
        runCatching { notifier.cancelAll(browserMode = null) }
        Unit
    }.await()
}
