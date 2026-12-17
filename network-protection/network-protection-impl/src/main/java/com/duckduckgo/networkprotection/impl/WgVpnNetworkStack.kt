/*
 * Copyright (c) 2022 DuckDuckGo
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

package com.duckduckgo.networkprotection.impl

import android.os.ParcelFileDescriptor
import com.duckduckgo.anrs.api.CrashLogger
import com.duckduckgo.anrs.api.CrashLogger.Crash
import com.duckduckgo.di.scopes.VpnScope
import com.duckduckgo.mobile.android.vpn.network.DnsProvider
import com.duckduckgo.mobile.android.vpn.network.VpnNetworkStack
import com.duckduckgo.mobile.android.vpn.network.VpnNetworkStack.VpnTunnelConfig
import com.duckduckgo.mobile.android.vpn.state.VpnStateMonitor.VpnStopReason
import com.duckduckgo.mobile.android.vpn.state.VpnStateMonitor.VpnStopReason.RESTART
import com.duckduckgo.mobile.android.vpn.state.VpnStateMonitor.VpnStopReason.SELF_STOP
import com.duckduckgo.networkprotection.impl.config.NetPDefaultConfigProvider
import com.duckduckgo.networkprotection.impl.configuration.WgServerDebugProvider
import com.duckduckgo.networkprotection.impl.configuration.WgTunnel
import com.duckduckgo.networkprotection.impl.configuration.WgTunnelConfig
import com.duckduckgo.networkprotection.impl.configuration.asServerDetails
import com.duckduckgo.networkprotection.impl.configuration.computeBlockMalwareDnsOrSame
import com.duckduckgo.networkprotection.impl.pixels.NetworkProtectionPixels
import com.duckduckgo.networkprotection.impl.portprobing.PortProbingCoordinator
import com.duckduckgo.networkprotection.impl.portprobing.currentEndpointPort
import com.duckduckgo.networkprotection.impl.portprobing.replacingEndpointPort
import com.duckduckgo.networkprotection.impl.settings.NetPSettingsLocalConfig
import com.duckduckgo.networkprotection.impl.store.NetworkProtectionRepository
import com.wireguard.config.Config
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import logcat.LogPriority.ERROR
import logcat.asLog
import logcat.logcat
import javax.inject.Inject

@ContributesIntoSet(
    scope = VpnScope::class,
    binding = binding<VpnNetworkStack>(),
)
@SingleIn(VpnScope::class)
class WgVpnNetworkStack @Inject constructor(
    private val wgProtocol: Lazy<WgProtocol>,
    private val wgTunnelLazy: Lazy<WgTunnel>,
    private val wgTunnelConfigLazy: Lazy<WgTunnelConfig>,
    private val networkProtectionRepository: Lazy<NetworkProtectionRepository>,
    private val netPDefaultConfigProvider: NetPDefaultConfigProvider,
    private val currentTimeProvider: CurrentTimeProvider,
    private val netpPixels: Lazy<NetworkProtectionPixels>,
    private val dnsProvider: DnsProvider,
    private val crashLogger: CrashLogger,
    private val netPSettingsLocalConfig: NetPSettingsLocalConfig,
    private val vpnRemoteFeatures: VpnRemoteFeatures,
    private val portProbingCoordinator: Lazy<PortProbingCoordinator>,
    private val wgServerDebugProvider: WgServerDebugProvider,
) : VpnNetworkStack {
    private var tunnel: Tunnel? = null

    /** The exit config drives the TUN in both cases; multihop adds an entry hop in front of it. */
    private sealed interface Tunnel {
        data class SingleHop(val config: Config) : Tunnel
        data class Multihop(val hops: MultihopConfig) : Tunnel
    }

    override val name: String = NetPVpnFeature.NETP_VPN.featureName

    // Registration with the controller is not excluded from the NetP tunnel, so it would go through the running tunnel
    override val needsNetworkToPrepare: Boolean = true

    override fun onCreateVpn(): Result<Unit> = Result.success(Unit)

    override suspend fun onPrepareVpn(): Result<VpnTunnelConfig> {
        return try {
            netpPixels.value.reportEnableAttempt()

            val isMultihop = wgServerDebugProvider.isMultihopEnabled()
            var exitConfig = wgTunnelLazy.value.createAndSetWgConfig()
                .onFailure { netpPixels.value.reportErrorInRegistration() }
                .getOrThrow()
            logcat { "Wireguard configuration:\n$exitConfig" }

            exitConfig = if (vpnRemoteFeatures.endpointPortFallback().isEnabled() && !isMultihop) {
                probeAndSelectPort(exitConfig)
            } else {
                withServerDefaultPort(exitConfig)
            }
            wgTunnelConfigLazy.value.setTunnelActivePort(exitConfig.currentEndpointPort())

            val previousMultihop = tunnel as? Tunnel.Multihop
            tunnel = if (isMultihop) {
                logcat { "Multihop: enabled, port probing skipped" }
                val exitServerName = exitConfig.peers.first().name.orEmpty()
                val entryResult = wgTunnelLazy.value.createMultihopEntryConfig(exitServerName)
                val entryConfig = entryResult.getOrElse { error ->
                    if (previousMultihop != null) {
                        logcat { "Multihop: entry registration failed during restart, staying blocked" }
                        wgServerDebugProvider.onMultihopAvailabilityChanged(available = false)
                        previousMultihop.hops.entry
                    } else {
                        netpPixels.value.reportErrorInRegistration()
                        throw error
                    }
                }
                logcat { "Multihop: entry ${entryConfig.peers.first().name} -> exit $exitServerName" }
                Tunnel.Multihop(MultihopConfig(entry = entryConfig, exit = exitConfig))
            } else {
                if (wgServerDebugProvider.isMultihopUnavailable()) {
                    wgServerDebugProvider.onMultihopAvailabilityChanged(available = true)
                }
                Tunnel.SingleHop(exitConfig)
            }
            wgTunnelConfigLazy.value.setMultihopEntryLocation((tunnel as? Tunnel.Multihop)?.hops?.entry?.asServerDetails()?.location)

            val privateDns = dnsProvider.getPrivateDns()
            val dns = if (netPSettingsLocalConfig.blockMalware().isEnabled() && vpnRemoteFeatures.allowDnsBlockMalware().isEnabled()) {
                // if the user has configured "block malware" we calculate the malware DNS from the DDG default DNS(s)
                exitConfig.`interface`.dnsServers.map { it.computeBlockMalwareDnsOrSame() }.toSet()
            } else {
                exitConfig.`interface`.dnsServers
            }
            Result.success(
                VpnTunnelConfig(
                    mtu = exitConfig.`interface`.mtu ?: 1280,
                    addresses = exitConfig.`interface`.addresses.associate { Pair(it.address, it.mask) },
                    // when Android private DNS are set, we return DO NOT configure any DNS.
                    // why? no use intercepting encrypted DNS traffic, plus we can't configure any DNS that doesn't support DoT, otherwise Android
                    // will enforce DoT and will stop passing any DNS traffic, resulting in no DNS resolution == connectivity is killed
                    dns = if (privateDns.isEmpty()) dns else emptySet(),
                    customDns = if (privateDns.isEmpty()) netPDefaultConfigProvider.fallbackDns() else emptySet(),
                    routes = exitConfig.`interface`.routes.associate { it.address.hostAddress!! to it.mask },
                    appExclusionList = exitConfig.`interface`.excludedApplications,
                ),
            ).also { logcat { "Returning VPN configuration: ${it.getOrNull()}" } }
        } catch (e: Throwable) {
            logcat(ERROR) { "onPrepareVpn failed due to ${e.asLog()}" }
            crashLogger.logCrash(Crash("vpn_on_prepare_error", e))
            Result.failure(e)
        }.onFailure {
            netpPixels.value.reportEnableAttemptFailure()
        }
    }

    private suspend fun probeAndSelectPort(config: Config): Config = runCatching {
        val result = portProbingCoordinator.value.probeAndSelect()
            ?: return config.also { logcat { "Port probing: skipping (not enough ports)" } }

        if (result.selectedPort != config.currentEndpointPort()) {
            logcat { "Port probing: switching to ${result.selectedPort}" }
            if (result.selectedPort != wgTunnelConfigLazy.value.getServerDefaultPort()) {
                netpPixels.value.reportSwitchedToFallbackPort()
            }
            config.replacingEndpointPort(result.selectedPort)
        } else {
            logcat { "Port probing: keeping port ${result.selectedPort}" }
            config
        }
    }.getOrElse {
        logcat(ERROR) { "Port probing failed, keeping current port: ${it.asLog()}" }
        config
    }

    private fun withServerDefaultPort(config: Config): Config {
        val defaultPort = wgTunnelConfigLazy.value.getServerDefaultPort()
        return if (defaultPort > 0 && defaultPort != config.currentEndpointPort()) {
            logcat { "Port probing disabled: switching to server default port $defaultPort" }
            config.replacingEndpointPort(defaultPort)
        } else {
            config
        }
    }

    override fun onStartVpn(tunfd: ParcelFileDescriptor): Result<Unit> {
        logcat { "onStartVpn called." }
        return turnOnNative(tunfd.detachFd())
            .onSuccess { netpPixels.value.reportEnableAttemptSuccess() }
            .onFailure { netpPixels.value.reportEnableAttemptFailure() }
    }

    override fun onStopVpn(reason: VpnStopReason): Result<Unit> {
        logcat { "onStopVpn called." }
        return turnOffNative(reason)
    }

    override fun onDestroyVpn(): Result<Unit> {
        logcat { "onDestroyVpn called." }
        return Result.success(Unit)
    }

    private fun turnOnNative(tunfd: Int): Result<Unit> {
        val result = when (val tunnel = tunnel) {
            null -> {
                netpPixels.value.reportErrorWgInvalidState()
                return Result.failure(java.lang.IllegalStateException("Tunnel data not available when attempting to start wg."))
            }
            is Tunnel.SingleHop -> wgProtocol.value.startWg(
                tunfd,
                tunnel.config.toWgUserspaceString().also {
                    logcat { "WgUserspace config: $it" }
                },
            )
            is Tunnel.Multihop -> wgProtocol.value.startMultihopWg(tunfd, tunnel.hops)
        }
        return if (result.isFailure) {
            logcat(ERROR) { "Failed to turnOnNative due to ${result.exceptionOrNull()}" }
            netpPixels.value.reportErrorWgBackendCantStart()
            result
        } else {
            logcat { "Completed turnOnNative" }

            // Only update if enabledTimeInMillis has been reset
            if (networkProtectionRepository.value.enabledTimeInMillis == -1L) {
                networkProtectionRepository.value.enabledTimeInMillis = currentTimeProvider.getTimeInMillis()
            }
            Result.success(Unit)
        }
    }

    private fun turnOffNative(reason: VpnStopReason): Result<Unit> {
        logcat { "turnOffNative wg" }

        logcat { "Started turnOffNative" }
        kotlin.runCatching {
            wgProtocol.value.stopWg()
        }.onFailure {
            logcat(ERROR) { "WG network: ${it.asLog()}" }
        }
        logcat { "Completed turnOffNative" }

        if (reason != RESTART) {
            logcat { "Deleting wireguard config..." }
            tunnel = null
            wgTunnelConfigLazy.value.clearWgConfig()
        }

        // Only update if enabledTimeInMillis stop has been initiated by the user
        if (reason is SELF_STOP && reason.snoozedTriggerAtMillis == 0L) {
            networkProtectionRepository.value.enabledTimeInMillis = -1
        }
        return Result.success(Unit)
    }
}
