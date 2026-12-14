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

import android.content.Context
import android.net.ConnectivityManager
import android.net.ConnectivityManager.NetworkCallback
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import logcat.LogPriority.WARN
import logcat.logcat
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

enum class Transport { ETHERNET, WIFI, CELLULAR, OTHER }

data class NetworkCandidate(val handle: Long, val transport: Transport, val validated: Boolean)

data class UnderlyingNetwork(val network: Network, val transport: Transport)

private val TRANSPORT_PREFERENCE = listOf(Transport.ETHERNET, Transport.WIFI, Transport.CELLULAR, Transport.OTHER)

fun selectUnderlyingNetwork(candidates: Collection<NetworkCandidate>): NetworkCandidate? {
    return candidates.filter { it.validated }.minByOrNull { TRANSPORT_PREFERENCE.indexOf(it.transport) }
}

interface UnderlyingNetworkProvider {
    fun start()

    fun stop()

    fun current(): UnderlyingNetwork?
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class RealUnderlyingNetworkProvider @Inject constructor(
    private val context: Context,
) : UnderlyingNetworkProvider {

    private val networks = ConcurrentHashMap<Long, Pair<Network, NetworkCandidate>>()
    private var callback: NetworkCallback? = null

    private val connectivityManager: ConnectivityManager
        get() = context.getSystemService(ConnectivityManager::class.java)

    @Synchronized
    override fun start() {
        if (callback != null) return
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        val networkCallback = object : NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                if (networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return
                networks[network.networkHandle] = network to NetworkCandidate(
                    handle = network.networkHandle,
                    transport = networkCapabilities.transport(),
                    validated = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
                )
            }

            override fun onLost(network: Network) {
                networks.remove(network.networkHandle)
            }
        }
        runCatching { connectivityManager.registerNetworkCallback(request, networkCallback) }
            .onSuccess { callback = networkCallback }
            .onFailure { logcat(WARN) { "PIR-VPN-BYPASS: failed to track underlying networks: $it" } }
    }

    @Synchronized
    override fun stop() {
        val networkCallback = callback ?: return
        runCatching { connectivityManager.unregisterNetworkCallback(networkCallback) }
        callback = null
        networks.clear()
    }

    override fun current(): UnderlyingNetwork? {
        val snapshot = networks.values.toList()
        val selected = selectUnderlyingNetwork(snapshot.map { it.second }) ?: return null
        return snapshot.firstOrNull { it.second.handle == selected.handle }?.let { UnderlyingNetwork(it.first, it.second.transport) }
    }

    private fun NetworkCapabilities.transport(): Transport = when {
        hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> Transport.ETHERNET
        hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> Transport.WIFI
        hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> Transport.CELLULAR
        else -> Transport.OTHER
    }
}
