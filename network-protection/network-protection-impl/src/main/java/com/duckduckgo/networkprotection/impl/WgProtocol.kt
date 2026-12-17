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

import android.util.Log
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.di.scopes.VpnScope
import com.duckduckgo.mobile.android.vpn.service.VpnSocketProtector
import com.wireguard.android.backend.GoBackend
import com.wireguard.config.Config
import com.wireguard.crypto.Key
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import logcat.LogPriority.ERROR
import logcat.LogPriority.VERBOSE
import logcat.asLog
import logcat.logcat
import javax.inject.Inject

interface WgProtocol {
    fun startWg(
        tunFd: Int,
        configString: String,
    ): Result<Unit>

    /**
     * Starts a two-hop tunnel: the TUN traffic is encrypted for [hops] exit and then wrapped again for its entry.
     * Statistics keep describing the exit device.
     */
    fun startMultihopWg(
        tunFd: Int,
        hops: MultihopConfig,
    ): Result<Unit>

    fun stopWg(): Result<Unit>
    fun getStatistics(): NetworkProtectionStatistics

    /** Returns the outer (entry) hop's last handshake epoch seconds, or null when single-hop or unavailable. */
    fun getEntryLastHandshakeEpochSeconds(): Long? = null
}

/** The two WireGuard configs of a multihop tunnel. Traffic leaves the internet through [exit], reached through [entry]. */
data class MultihopConfig(
    val entry: Config,
    val exit: Config,
)

/** The entry device's interface addresses in the form the native multihop call expects: bare IPs, comma separated. */
internal fun MultihopConfig.entryAddresses(): String = entry.`interface`.addresses.joinToString(",") { it.address.hostAddress!! }

internal fun String.parseWgLastHandshakeEpochSeconds(): Long =
    lineSequence()
        .firstOrNull { it.startsWith("last_handshake_time_sec=") }
        ?.substringAfter('=')
        ?.toLongOrNull()
        ?: 0L

@ContributesBinding(VpnScope::class)
@SingleIn(VpnScope::class)
class RealWgProtocol @Inject constructor(
    private val goBackend: GoBackend,
    private val appBuildConfig: AppBuildConfig,
    private val socketProtector: () -> VpnSocketProtector,
) : WgProtocol {
    private var wgTunnel: Int = -1

    override fun startWg(
        tunFd: Int,
        configString: String,
    ): Result<Unit> {
        return runCatching {
            safelyStartWg(tunFd, configString)
        }.getOrDefault(Result.failure(java.lang.IllegalStateException("Wireguard failed to start")))
    }

    private fun safelyStartWg(
        tunFd: Int,
        configString: String,
    ): Result<Unit> {
        wgTunnel = goBackend.wgTurnOn(INTERFACE_NAME, tunFd, configString, logLevel(), appBuildConfig.sdkInt)
        return protectSocketsOrFail()
    }

    override fun startMultihopWg(
        tunFd: Int,
        hops: MultihopConfig,
    ): Result<Unit> {
        return runCatching {
            wgTunnel = goBackend.wgTurnOnMultihop(
                INTERFACE_NAME,
                tunFd,
                hops.entry.toWgUserspaceString(),
                hops.entryAddresses(),
                MULTIHOP_OUTER_MTU,
                hops.exit.toWgUserspaceString(),
                logLevel(),
                appBuildConfig.sdkInt,
            )
            protectSocketsOrFail()
        }.getOrElse {
            logcat(ERROR) { "Multihop Wireguard failed to start: ${it.asLog()}" }
            Result.failure(java.lang.IllegalStateException("Multihop Wireguard failed to start"))
        }
    }

    private fun logLevel(): Int = if (appBuildConfig.isDebug) Log.VERBOSE else Log.ASSERT

    private fun protectSocketsOrFail(): Result<Unit> {
        return if (wgTunnel < 0) {
            logcat(ERROR) { "Wireguard tunnel failed to start: check config / tunFd" }
            Result.failure(java.lang.IllegalStateException("Wireguard failed to connect to backend"))
        } else {
            logcat { "Protecting V4 and V6 wg-sockets" }
            socketProtector().protect(goBackend.wgGetSocketV4(wgTunnel))
            socketProtector().protect(goBackend.wgGetSocketV6(wgTunnel))
            Result.success(Unit)
        }
    }

    override fun stopWg(): Result<Unit> {
        return runCatching {
            safeStopWg()
        }.getOrDefault(Result.failure(java.lang.IllegalStateException("Wireguard failed to stop")))
    }

    private fun safeStopWg(): Result<Unit> {
        if (wgTunnel != -1) {
            goBackend.wgTurnOff(wgTunnel)
            wgTunnel = -1
        }
        return Result.success(Unit)
    }

    override fun getStatistics(): NetworkProtectionStatistics =
        runCatching {
            goBackend.wgGetConfig(wgTunnel)?.toNetworkProtectionStatistics()
        }.getOrNull() ?: NetworkProtectionStatistics()

    override fun getEntryLastHandshakeEpochSeconds(): Long? =
        runCatching {
            goBackend.wgGetOuterConfig(wgTunnel)?.parseWgLastHandshakeEpochSeconds()
        }.getOrNull()

    private fun String.toNetworkProtectionStatistics(): NetworkProtectionStatistics {
        logcat { "Full config $this" }
        var rx = 0L
        var tx = 0L
        var serverIP = ""
        var publicKey = ""
        var lastHandshakeEpochSeconds = 0L
        this.lines().forEach {
            if (it.startsWith("public_key=")) {
                publicKey = Key.fromHex(it.substring(11)).toBase64()
            } else if (it.startsWith("rx_bytes=")) {
                rx = try {
                    it.substring(9).toLong()
                } catch (ignored: NumberFormatException) {
                    0
                }
            } else if (it.startsWith("tx_bytes=")) {
                tx = try {
                    it.substring(9).toLong()
                } catch (ignored: NumberFormatException) {
                    0
                }
            } else if (it.startsWith("endpoint=")) {
                serverIP = it.substring(9)
            } else if (it.startsWith("last_handshake_time_sec=")) {
                lastHandshakeEpochSeconds = it.substringAfter('=').toLong()
            }
        }
        return NetworkProtectionStatistics(
            publicKey = publicKey,
            serverIP = serverIP,
            receivedBytes = rx,
            transmittedBytes = tx,
            lastHandshakeEpochSeconds = lastHandshakeEpochSeconds,
        )
    }

    companion object {
        private const val INTERFACE_NAME = "ddg-wireguard"

        // The outer device carries the inner device's 1280-byte packets plus WireGuard overhead (80 bytes over IPv6)
        private const val MULTIHOP_OUTER_MTU = 1360
    }
}
