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

package com.duckduckgo.pir.impl.vpnbypass

import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.networkprotection.api.NetworkProtectionState
import com.duckduckgo.pir.impl.PirRemoteFeatures
import com.duckduckgo.pir.impl.store.PirRepository
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import logcat.logcat
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

interface PirVpnBypass {
    suspend fun prepareForStep()
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class RealPirVpnBypass @Inject constructor(
    private val pirRemoteFeatures: PirRemoteFeatures,
    private val networkProtectionState: NetworkProtectionState,
    private val webViewProxyOverride: WebViewProxyOverride,
    private val proxyServerFactory: BypassProxyServerFactory,
    private val underlyingNetworkProvider: UnderlyingNetworkProvider,
    private val pirRepository: PirRepository,
    private val platformSupport: PirVpnBypassPlatformSupport,
) : PirVpnBypass {

    private val mutex = Mutex()

    @Volatile
    private var currentSettings = BypassSettings(tunnelDns = false, routePolicy = BypassRoutePolicy.ALL)
    private var proxy: BypassProxyServer? = null
    private var appliedPort: Int? = null
    private var overrideMayBeSet = false
    private var lastStepLog: String? = null

    override suspend fun prepareForStep() {
        mutex.withLock {
            val inactiveReason = inactiveReason()
            if (inactiveReason == null) activate() else deactivate(inactiveReason)
        }
    }

    private suspend fun inactiveReason(): String? = when {
        !pirRemoteFeatures.vpnBypass().isEnabled() -> "toggle"
        !platformSupport.isSupported() -> "unsupported"
        !isVpnRunning() -> "vpn_off"
        else -> null
    }

    private suspend fun isVpnRunning(): Boolean {
        return try {
            networkProtectionState.isRunning()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
    }

    private suspend fun activate() {
        try {
            val brokerHostsOnly = pirRemoteFeatures.vpnBypassBrokerHostsOnly().isEnabled()
            val settings = BypassSettings(
                tunnelDns = pirRemoteFeatures.vpnBypassTunnelDns().isEnabled(),
                routePolicy = if (brokerHostsOnly) BypassRoutePolicy(brokerHostsOnly = true, brokerHosts = brokerHosts()) else BypassRoutePolicy.ALL,
            )
            currentSettings = settings
            underlyingNetworkProvider.start()
            val server = proxy ?: proxyServerFactory.create { currentSettings }.also { proxy = it }
            val port = server.start()
            if (appliedPort != port) {
                appliedPort = null
                overrideMayBeSet = true
                webViewProxyOverride.set(port)
                appliedPort = port
            }
            logStep("mode=bypass port=$port tunnelDns=${settings.tunnelDns} brokerHostsOnly=$brokerHostsOnly")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            tearDown(clearOverride = true)
            logStep("mode=off reason=error error=${e.javaClass.simpleName}")
        }
    }

    private suspend fun deactivate(reason: String) {
        tearDown(clearOverride = overrideMayBeSet)
        logStep("mode=off reason=$reason")
    }

    private suspend fun tearDown(clearOverride: Boolean) {
        if (clearOverride) {
            try {
                webViewProxyOverride.clear()
                overrideMayBeSet = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat { "PIR-VPN-BYPASS: clearing the WebView proxy failed error=${e.javaClass.simpleName}" }
            }
        }
        appliedPort = null
        proxy?.stop()
        underlyingNetworkProvider.stop()
    }

    private suspend fun brokerHosts(): Set<String> {
        val brokerUrls = pirRepository.getAllBrokerObjects().map { it.url }
        val optOutUrls = pirRepository.getAllBrokerOptOutUrls().values.filterNotNull()
        return (brokerUrls + optOutUrls).mapNotNull { normalizeBrokerHost(it) }.toSet()
    }

    private fun logStep(details: String) {
        val line = "PIR-VPN-BYPASS: step $details"
        if (line == lastStepLog) return
        lastStepLog = line
        logcat { line }
    }
}
