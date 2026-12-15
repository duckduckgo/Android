/*
 * Copyright (c) 2024 DuckDuckGo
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

package com.duckduckgo.networkprotection.impl.autoexclude

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.common.utils.extensions.registerExportedReceiver
import com.duckduckgo.di.scopes.VpnScope
import com.duckduckgo.mobile.android.app.tracking.AppTrackingProtection
import com.duckduckgo.mobile.android.vpn.VpnFeaturesRegistry
import com.duckduckgo.mobile.android.vpn.VpnRestartTrigger
import com.duckduckgo.mobile.android.vpn.service.VpnServiceCallbacks
import com.duckduckgo.mobile.android.vpn.state.VpnStateMonitor.VpnStopReason
import com.duckduckgo.networkprotection.api.NetworkProtectionState
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import logcat.logcat
import javax.inject.Inject

@SingleIn(VpnScope::class)
@ContributesIntoSet(
    scope = VpnScope::class,
    binding = binding<VpnServiceCallbacks>(),
)
class NewAppBroadcastReceiver @Inject constructor(
    private val applicationContext: Context,
    @AppCoroutineScope private var coroutineScope: CoroutineScope,
    private val dispatcherProvider: DispatcherProvider,
    private val networkProtectionState: NetworkProtectionState,
    private val appTrackingProtection: AppTrackingProtection,
    private val vpnFeaturesRegistry: VpnFeaturesRegistry,
    private val packageManager: PackageManager,
) : BroadcastReceiver(), VpnServiceCallbacks {
    @Volatile
    private var excludedAppsInTunnel: Set<String> = emptySet()
    private var refreshJob: Job? = null

    override fun onReceive(
        context: Context?,
        intent: Intent?,
    ) {
        when (intent?.action) {
            Intent.ACTION_PACKAGE_ADDED -> intent.data?.schemeSpecificPart?.let {
                // The tunnel resolves excluded apps to UIDs at establish and an update keeps the UID, so an app installed at establish stays
                // excluded. A replacing add can also arrive for an app the tunnel never resolved, such as an unarchived app, so that one restarts.
                if (intent.getBooleanExtra(Intent.EXTRA_REPLACING, false) && it in excludedAppsInTunnel) {
                    logcat { "Package $it was updated, skipping vpn restart" }
                    return
                }
                coroutineScope.launch(dispatcherProvider.io()) {
                    restartVpn(it)
                }
            }
            // An archived or uninstalled app may not be excluded by the next tunnel, so its later replacing add must restart
            Intent.ACTION_PACKAGE_REMOVED -> intent.data?.schemeSpecificPart?.let {
                if (!intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) excludedAppsInTunnel = excludedAppsInTunnel - it
            }
        }
    }

    private suspend fun restartVpn(packageName: String) {
        if (networkProtectionState.isEnabled() && networkProtectionState.getExcludedApps().contains(packageName)) {
            logcat { "Newly installed package $packageName is in NetP exclusion list, disabling/re-enabling vpn" }
            vpnFeaturesRegistry.requestReconfiguration(VpnRestartTrigger.NEW_APP)
        } else if (appTrackingProtection.isEnabled() && appTrackingProtection.getExcludedApps().contains(packageName)) {
            logcat { "Newly installed package $packageName is in AppTP exclusion list, disabling/re-enabling vpn" }
            vpnFeaturesRegistry.requestReconfiguration(VpnRestartTrigger.NEW_APP)
        } else {
            logcat { "Newly installed package $packageName not in any exclusion list" }
        }
    }

    private fun refreshExcludedAppsInTunnel(callbacksScope: CoroutineScope) {
        refreshJob?.cancel()
        // Until the new snapshot lands, a replacing add restarts the VPN, which is the safe direction
        excludedAppsInTunnel = emptySet()
        refreshJob = callbacksScope.launch(dispatcherProvider.io()) {
            val excludedApps = buildSet {
                if (networkProtectionState.isEnabled()) addAll(networkProtectionState.getExcludedApps())
                if (appTrackingProtection.isEnabled()) addAll(appTrackingProtection.getExcludedApps())
            }
            // VpnService.Builder.addDisallowedApplication resolves names this way, and the tunnel skips packages it can't resolve
            val resolvedApps = excludedApps.filterTo(mutableSetOf()) { packageName ->
                try {
                    packageManager.getApplicationInfo(packageName, 0)
                    true
                } catch (e: PackageManager.NameNotFoundException) {
                    false
                }
            }
            ensureActive()
            excludedAppsInTunnel = resolvedApps
        }
    }

    override fun onVpnStarted(coroutineScope: CoroutineScope) {
        logcat { "Auto exclude receiver started" }
        refreshExcludedAppsInTunnel(coroutineScope)
        kotlin.runCatching { applicationContext.unregisterReceiver(this) }

        IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addDataScheme("package")
        }.run {
            applicationContext.registerExportedReceiver(this@NewAppBroadcastReceiver, this)
        }
    }

    override fun onVpnReconfigured(coroutineScope: CoroutineScope) {
        refreshExcludedAppsInTunnel(coroutineScope)
    }

    override fun onVpnStopped(
        coroutineScope: CoroutineScope,
        vpnStopReason: VpnStopReason,
    ) {
        logcat { "Auto exclude receiver stopped" }
        refreshJob?.cancel()
        excludedAppsInTunnel = emptySet()
        kotlin.runCatching { applicationContext.unregisterReceiver(this) }
    }
}
