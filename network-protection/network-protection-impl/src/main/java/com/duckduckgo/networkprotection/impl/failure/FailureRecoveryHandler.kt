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

package com.duckduckgo.networkprotection.impl.failure

import com.duckduckgo.common.utils.ConflatedJob
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.VpnScope
import com.duckduckgo.mobile.android.vpn.VpnFeaturesRegistry
import com.duckduckgo.mobile.android.vpn.VpnRestartTrigger
import com.duckduckgo.networkprotection.impl.CurrentTimeProvider
import com.duckduckgo.networkprotection.impl.NetPVpnFeature
import com.duckduckgo.networkprotection.impl.VpnRemoteFeatures
import com.duckduckgo.networkprotection.impl.WgProtocol
import com.duckduckgo.networkprotection.impl.configuration.MultihopEntryExclusionStore
import com.duckduckgo.networkprotection.impl.configuration.MultihopEntryPickStore
import com.duckduckgo.networkprotection.impl.configuration.WgServerDebugProvider
import com.duckduckgo.networkprotection.impl.configuration.WgTunnel
import com.duckduckgo.networkprotection.impl.configuration.WgTunnelConfig
import com.duckduckgo.networkprotection.impl.configuration.asServerDetails
import com.duckduckgo.networkprotection.impl.configuration.normalizeMultihopCityKey
import com.duckduckgo.networkprotection.impl.configuration.pruneExpiredExclusions
import com.duckduckgo.networkprotection.impl.pixels.NetworkProtectionPixels
import com.duckduckgo.networkprotection.impl.pixels.WireguardHandshakeMonitor
import com.duckduckgo.networkprotection.impl.portprobing.PortProbingCoordinator
import dev.zacsweers.metro.ContributesIntoSet
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import logcat.LogPriority.ERROR
import logcat.asLog
import logcat.logcat
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

internal sealed interface HopFailure {
    data object Entry : HopFailure
    data object Exit : HopFailure
}

@ContributesIntoSet(VpnScope::class)
class FailureRecoveryHandler @Inject constructor(
    private val vpnFeaturesRegistry: VpnFeaturesRegistry,
    private val wgTunnel: WgTunnel,
    private val wgTunnelConfig: WgTunnelConfig,
    private val currentTimeProvider: CurrentTimeProvider,
    private val networkProtectionPixels: NetworkProtectionPixels,
    private val dispatcherProvider: DispatcherProvider,
    private val vpnRemoteFeatures: VpnRemoteFeatures,
    private val portProbingCoordinator: PortProbingCoordinator,
    private val wgProtocol: WgProtocol,
    private val wgServerDebugProvider: WgServerDebugProvider,
    private val multihopEntryPickStore: MultihopEntryPickStore,
    private val multihopEntryExclusionStore: MultihopEntryExclusionStore,
) : WireguardHandshakeMonitor.Listener {

    private var failureRecoveryInProgress = AtomicBoolean(false)
    private val multihopRecoveryMutex = Mutex()
    private val job = ConflatedJob()

    private enum class MultihopRecoveryStep {
        SWITCHED,
        STAY_BLOCKED,
    }

    override suspend fun onTunnelFailure(
        coroutineScope: CoroutineScope,
        lastHandshakeEpocSeconds: Long,
    ) {
        val nowSeconds = currentTimeProvider.getTimeInEpochSeconds()
        val diff = nowSeconds - lastHandshakeEpocSeconds
        if (diff.seconds.inWholeMinutes >= FAILURE_RECOVERY_THRESHOLD_MINUTES && !failureRecoveryInProgress.get()) {
            logcat { "Failure recovery: starting recovery" }
            failureRecoveryInProgress.set(true)
            job += coroutineScope.launch(dispatcherProvider.io()) {
                var waitingForExclusionExpiry = false
                try {
                    incrementalPeriodicChecks {
                        val shouldContinue = attemptRecovery(waitingForExclusionExpiry) { waiting ->
                            waitingForExclusionExpiry = waiting
                        }
                        shouldContinue
                    }
                } finally {
                    failureRecoveryInProgress.set(false)
                }
            }
        } else {
            if (failureRecoveryInProgress.get()) {
                logcat { "Failure recovery: Recovery already in progress. Do nothing" }
            } else {
                logcat { "Failure recovery: time since lastHandshakeEpocSeconds is not within failure recovery threshold" }
            }
        }
    }

    override suspend fun onTunnelFailureRecovered(coroutineScope: CoroutineScope) {
        logcat { "Failure recovery: tunnel recovered, cancelling recovery" }
        job.cancel()
        wgTunnel.markTunnelHealthy()
        failureRecoveryInProgress.set(false)

        if (wgServerDebugProvider.isMultihopEnabled()) {
            multihopRecoveryMutex.withLock {
                val hadEntryFailure = multihopEntryExclusionStore.consecutiveFailedEntryCities.isNotEmpty() ||
                    wgServerDebugProvider.isMultihopUnavailable()
                if (hadEntryFailure) {
                    multihopEntryExclusionStore.consecutiveFailedEntryCities = emptySet()
                    wgServerDebugProvider.onMultihopAvailabilityChanged(available = true)
                    logcat { "Multihop recovery: entry recovered" }
                }
            }
        }
    }

    private suspend fun incrementalPeriodicChecks(
        times: Int = 140, // Adding a cap of around 12 hours - ideally a device should recover around that time.
        initialDelay: Long = 30_000, // 30 seconds
        maxDelay: Long = 300_000, // 5 minutes
        factor: Double = 2.0,
        block: suspend () -> Boolean,
    ) {
        var currentDelay = initialDelay
        repeat(times) {
            val shouldContinue = try {
                if (failureRecoveryInProgress.get()) {
                    block()
                } else {
                    return@incrementalPeriodicChecks
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                // you can log an error here and/or make a more finer-grained
                // analysis of the cause to see if retry is needed
                true
            }
            if (!shouldContinue) {
                return@incrementalPeriodicChecks
            }
            delay(currentDelay)
            currentDelay = (currentDelay * factor).toLong().coerceAtMost(maxDelay)
        }
    }

    private suspend fun attemptRecovery(
        waitingForExclusionExpiry: Boolean,
        setWaitingForExclusionExpiry: (Boolean) -> Unit,
    ): Boolean {
        logcat { "Failure recovery: attemptRecovery" }

        if (vpnFeaturesRegistry.isFeatureRegistered(NetPVpnFeature.NETP_VPN)) {
            if (wgServerDebugProvider.isMultihopEnabled()) {
                val hopFailure = classifyHopFailure(
                    nowEpochSeconds = currentTimeProvider.getTimeInEpochSeconds(),
                    entryLastHandshakeEpochSeconds = wgProtocol.getEntryLastHandshakeEpochSeconds(),
                )
                if (hopFailure is HopFailure.Entry) {
                    val step = attemptMultihopEntryRecovery(waitingForExclusionExpiry)
                    setWaitingForExclusionExpiry(step == MultihopRecoveryStep.STAY_BLOCKED)
                    return step == MultihopRecoveryStep.STAY_BLOCKED
                }
            }

            attemptExitRecovery()
        } else {
            logcat { "Failure recovery: Ignore attempted recovery due to VPN being off" }
        }

        return true
    }

    private suspend fun attemptMultihopEntryRecovery(
        waitingForExclusionExpiry: Boolean,
    ): MultihopRecoveryStep = multihopRecoveryMutex.withLock {
        currentCoroutineContext().ensureActive()
        val nowMillis = currentTimeProvider.getTimeInMillis()
        val exclusions = pruneExpiredExclusions(multihopEntryExclusionStore.excludedEntryCities, nowMillis).toMutableMap()
        val consecutiveFailed = multihopEntryExclusionStore.consecutiveFailedEntryCities
            .filterTo(mutableSetOf()) { it in exclusions.keys }

        if (waitingForExclusionExpiry) {
            multihopEntryExclusionStore.excludedEntryCities = exclusions
            multihopEntryExclusionStore.consecutiveFailedEntryCities = consecutiveFailed
            if (consecutiveFailed.size < MAX_CONSECUTIVE_ENTRY_FAILURES && hasAvailablePoolCity(exclusions.keys)) {
                multihopEntryPickStore.multihopEntryPick = null
                logcat { "Multihop recovery: retrying entry selection after exclusion expiry" }
                vpnFeaturesRegistry.requestReconfiguration(VpnRestartTrigger.FAILURE_RECOVERY)
                return@withLock MultihopRecoveryStep.SWITCHED
            }
            return@withLock MultihopRecoveryStep.STAY_BLOCKED
        }

        val entryLocation = wgTunnelConfig.getMultihopEntryLocation()?.takeIf { it.isNotBlank() }
        val failedEntryKey = multihopEntryExclusionStore.currentEntryCityKey
            ?.takeIf { it.isNotBlank() }
            ?: entryLocation?.let(::normalizeMultihopCityKey)
            ?: "unknown"
        val failedEntryDisplay = entryLocation ?: failedEntryKey

        exclusions.putIfAbsent(failedEntryKey, nowMillis)
        consecutiveFailed.add(failedEntryKey)
        multihopEntryExclusionStore.excludedEntryCities = exclusions
        multihopEntryExclusionStore.consecutiveFailedEntryCities = consecutiveFailed
        multihopEntryPickStore.multihopEntryPick = null

        val exhausted = consecutiveFailed.size >= MAX_CONSECUTIVE_ENTRY_FAILURES || !hasAvailablePoolCity(exclusions.keys)
        if (exhausted) {
            wgServerDebugProvider.onMultihopAvailabilityChanged(available = false)
            logcat { "Multihop recovery: no entry available, staying blocked" }
            return@withLock MultihopRecoveryStep.STAY_BLOCKED
        }

        logcat { "Multihop recovery: entry $failedEntryDisplay failed (${consecutiveFailed.size}/$MAX_CONSECUTIVE_ENTRY_FAILURES), switching entry" }
        vpnFeaturesRegistry.requestReconfiguration(VpnRestartTrigger.FAILURE_RECOVERY)
        return@withLock MultihopRecoveryStep.SWITCHED
    }

    private fun hasAvailablePoolCity(excludedKeys: Set<String>): Boolean {
        val poolCities = multihopEntryExclusionStore.multihopEntryPoolCities
        return poolCities.isEmpty() || poolCities.any { normalizeMultihopCityKey(it) !in excludedKeys }
    }

    private suspend fun attemptExitRecovery(): Result<Unit> {
        networkProtectionPixels.reportFailureRecoveryStarted()
        wgTunnel.markTunnelUnhealthy()
        val (currentServer, currentTunAddresses) = with(wgTunnelConfig.getWgConfig()) {
            this?.asServerDetails()?.serverName to this?.`interface`?.addresses.orEmpty()
        }

        // Create a new config using the same key
        val config = wgTunnel.createWgConfig()
            .onFailure {
                networkProtectionPixels.reportFailureRecoveryFailed()
                logcat(ERROR) { "Failure recovery: Failed registering the new key:  ${it.asLog()}" }
            }.getOrElse {
                return Result.failure(it)
            }

        logcat { "Failure recovery: current server: $currentServer config server: ${config.asServerDetails().serverName}" }
        if (config.asServerDetails().serverName != currentServer || !config.`interface`.addresses.containsAll(currentTunAddresses)) {
            logcat { "Failure recovery: Restarting VPN to connect to new server" }
            // Store the created config since it contains a new server
            networkProtectionPixels.reportFailureRecoveryCompletedWithServerUnhealthy()
            if (!config.`interface`.addresses.containsAll(currentTunAddresses)) {
                networkProtectionPixels.reportFailureRecoveryCompletedWithDifferentTunnelAddress()
            }

            wgTunnel.markTunnelHealthy()
            wgTunnelConfig.setWgConfig(config)
            vpnFeaturesRegistry.requestReconfiguration(VpnRestartTrigger.FAILURE_RECOVERY)
        } else {
            networkProtectionPixels.reportFailureRecoveryCompletedWithServerHealthy()
            if (vpnRemoteFeatures.endpointPortFallback().isEnabled()) {
                if (shouldTryDifferentPort()) {
                    logcat { "Failure recovery: different port responded, restarting VPN" }
                    wgTunnel.markTunnelHealthy()
                    vpnFeaturesRegistry.requestReconfiguration(VpnRestartTrigger.FAILURE_RECOVERY)
                } else {
                    logcat { "Failure recovery: no different port responded, server is healthy" }
                }
            } else {
                // Ignore created config, new keypair should eventually be ignored by the controller
                logcat { "Failure recovery: server is healthy, nothing to do." }
            }
        }

        return Result.success(Unit)
    }

    private suspend fun shouldTryDifferentPort(): Boolean {
        val result = portProbingCoordinator.probeAndSelect()
            ?: return false.also { logcat { "Failure recovery: not enough ports to probe" } }

        // The restart re-runs probing in WgVpnNetworkStack.onPrepareVpn, which applies the new port
        return if (result.shouldSwitchPort) {
            logcat { "Failure recovery: current port is unreachable, port ${result.selectedPort} responded" }
            true
        } else {
            logcat { "Failure recovery: current port is reachable or no port responded" }
            false
        }
    }

    companion object {
        // WG handshakes happen every 2min, If we missed 7+ handshakes, we start the failure recovery
        private const val FAILURE_RECOVERY_THRESHOLD_MINUTES = 15
        internal const val MAX_CONSECUTIVE_ENTRY_FAILURES = 3

        internal fun classifyHopFailure(
            nowEpochSeconds: Long,
            entryLastHandshakeEpochSeconds: Long?,
        ): HopFailure {
            if (entryLastHandshakeEpochSeconds == null || entryLastHandshakeEpochSeconds <= 0L) {
                return HopFailure.Entry
            }
            val diffSeconds = nowEpochSeconds - entryLastHandshakeEpochSeconds
            return if (diffSeconds.seconds.inWholeMinutes >= FAILURE_RECOVERY_THRESHOLD_MINUTES) {
                HopFailure.Entry
            } else {
                HopFailure.Exit
            }
        }
    }
}
