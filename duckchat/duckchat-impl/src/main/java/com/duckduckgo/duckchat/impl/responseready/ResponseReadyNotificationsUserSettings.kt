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
     * The last known [isEnabled] value, for readers that can't suspend. It is refreshed when the app opens, on every [isEnabled]
     * call and on every write.
     */
    val enabled: StateFlow<Boolean>

    /** Whether the setting can be offered. It doesn't check Chat History. With history off, the setting shows as disabled. */
    suspend fun isAvailable(): Boolean

    /** True only when the user turned it on and the app can post notifications. */
    suspend fun isEnabled(): Boolean

    /**
     * Turning the setting on runs the permission flow when the app can't post notifications yet. It stores the setting as on only if
     * the app can post afterwards. It returns when that flow ends, which may be after the user comes back from system settings.
     * Turning the setting off also removes posted response-ready notifications. Returns the resulting [isEnabled].
     */
    suspend fun setEnabled(enabled: Boolean): Boolean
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
        appCoroutineScope.launch { isEnabled() }
    }

    override fun onOpen(isFreshLaunch: Boolean) {
        appCoroutineScope.launch { isEnabled() }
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

    override suspend fun isEnabled(): Boolean = withContext(dispatchers.io()) {
        (duckChatFeatureRepository.isResponseNotificationsUserEnabled() && permission.canPost()).also { _enabled.value = it }
    }

    // Runs in the app scope so the write completes even if the caller goes away while it runs.
    override suspend fun setEnabled(enabled: Boolean): Boolean = appCoroutineScope.async(dispatchers.io()) {
        val write = writes.incrementAndGet()
        if (enabled) {
            if (!permission.canPost()) permissionBroker.runPermissionFlow()
            // A write that came while the permission flow ran, such as Chat History turning off, wins.
            if (writes.get() == write) duckChatFeatureRepository.setResponseNotificationsUserEnabled(permission.canPost())
        } else {
            duckChatFeatureRepository.setResponseNotificationsUserEnabled(false)
            // Set before cancelling, so the tracker posts nothing after the cancel.
            _enabled.value = false
            runCatching { notifier.cancelAll(browserMode = null) }
        }
        isEnabled()
    }.await()
}
