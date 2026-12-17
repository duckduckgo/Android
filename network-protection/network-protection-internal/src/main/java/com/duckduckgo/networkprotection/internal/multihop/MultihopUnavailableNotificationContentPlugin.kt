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

package com.duckduckgo.networkprotection.internal.multihop

import android.content.res.Resources
import android.text.SpannableStringBuilder
import com.duckduckgo.di.scopes.VpnScope
import com.duckduckgo.mobile.android.vpn.service.VpnEnabledNotificationContentPlugin
import com.duckduckgo.mobile.android.vpn.service.VpnEnabledNotificationContentPlugin.NotificationActions
import com.duckduckgo.mobile.android.vpn.service.VpnEnabledNotificationContentPlugin.VpnEnabledNotificationContent
import com.duckduckgo.mobile.android.vpn.service.VpnEnabledNotificationContentPlugin.VpnEnabledNotificationPriority
import com.duckduckgo.mobile.android.vpn.service.VpnServiceCallbacks
import com.duckduckgo.mobile.android.vpn.state.VpnStateMonitor.VpnStopReason
import com.duckduckgo.mobile.android.vpn.state.VpnStateMonitor.VpnStopReason.RESTART
import com.duckduckgo.networkprotection.api.NetworkProtectionState
import com.duckduckgo.networkprotection.impl.notification.NetPEnabledNotificationContentPlugin
import com.duckduckgo.networkprotection.internal.R
import com.duckduckgo.networkprotection.internal.network.NetPInternalMultihopStore
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import javax.inject.Inject

@ContributesIntoSet(
    scope = VpnScope::class,
    binding = binding<VpnEnabledNotificationContentPlugin>(),
)
@ContributesIntoSet(
    scope = VpnScope::class,
    binding = binding<VpnServiceCallbacks>(),
)
@SingleIn(VpnScope::class)
class MultihopUnavailableNotificationContentPlugin @Inject constructor(
    private val resources: Resources,
    private val networkProtectionState: NetworkProtectionState,
    private val multihopStore: NetPInternalMultihopStore,
    netPIntentProvider: NetPEnabledNotificationContentPlugin.IntentProvider,
) : VpnEnabledNotificationContentPlugin, VpnServiceCallbacks {

    private val onPressIntent by lazy { netPIntentProvider.getOnPressNotificationIntent() }

    override val uuid: String = "3f9a7d2b-6e8c-4c3e-9a4e-8c62d0f62b19"

    override fun getInitialContent(): VpnEnabledNotificationContent? {
        return if (isActive()) {
            VpnEnabledNotificationContent(
                title = resources.getString(R.string.netpMultihopUnavailableNotificationTitle),
                text = SpannableStringBuilder(resources.getString(R.string.netpMultihopUnavailableNotificationText)),
                onNotificationPressIntent = onPressIntent,
                notificationActions = NotificationActions.VPNActions,
                deleteIntent = null,
            )
        } else {
            null
        }
    }

    override fun getUpdatedContent(): Flow<VpnEnabledNotificationContent?> = flowOf(getInitialContent())

    override fun getPriority(): VpnEnabledNotificationPriority = VpnEnabledNotificationPriority.VERY_HIGH

    override fun isActive(): Boolean =
        runBlocking { networkProtectionState.isEnabled() } && multihopStore.isEnabled && multihopStore.unavailableSinceMillis != null

    override fun activeStateChanged(): Flow<Unit> = multihopStore.availabilityUpdates()

    override fun onVpnStarted(coroutineScope: CoroutineScope) {
        // Clear any stale unavailable flag left by a prior process kill or reboot on a fresh start
        multihopStore.unavailableSinceMillis = null
    }

    override fun onVpnStartFailed(coroutineScope: CoroutineScope) {
        multihopStore.unavailableSinceMillis = null
    }

    override fun onVpnStopped(
        coroutineScope: CoroutineScope,
        vpnStopReason: VpnStopReason,
    ) {
        if (vpnStopReason != RESTART) {
            multihopStore.unavailableSinceMillis = null
        }
    }
}
