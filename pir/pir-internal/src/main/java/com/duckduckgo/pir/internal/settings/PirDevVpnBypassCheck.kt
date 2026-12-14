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

package com.duckduckgo.pir.internal.settings

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.pir.impl.vpnbypass.UnderlyingNetwork
import com.duckduckgo.pir.impl.vpnbypass.UnderlyingNetworkProvider
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import logcat.logcat
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import javax.inject.Inject

class PirDevVpnBypassCheck @Inject constructor(
    private val context: Context,
    private val underlyingNetworkProvider: UnderlyingNetworkProvider,
    private val dispatcherProvider: DispatcherProvider,
) {

    private enum class Location { VPN, UNDERLYING, UNKNOWN }

    suspend fun run(): List<String> = withContext(dispatcherProvider.io()) {
        val connectivityManager = context.getSystemService(ConnectivityManager::class.java)
        val vpnNetwork = connectivityManager.findVpnNetwork()
        val vpnAddresses = vpnNetwork?.let { connectivityManager.linkAddressesOf(it) }.orEmpty()

        underlyingNetworkProvider.start()
        val underlying = awaitUnderlyingNetwork()
        val underlyingAddresses = underlying?.let { connectivityManager.linkAddressesOf(it.network) }.orEmpty()

        fun locate(address: InetAddress): Location = when (address) {
            in underlyingAddresses -> Location.UNDERLYING
            in vpnAddresses -> Location.VPN
            else -> Location.UNKNOWN
        }

        val (unboundLine, unboundLocation) = probe("unbound", network = null, ::locate)
        val (boundLine, boundLocation) = if (underlying == null) {
            "bound error=none: no underlying network" to null
        } else {
            probe("bound", underlying.network, ::locate)
        }
        val gate = if (boundLocation == Location.UNDERLYING && unboundLocation == Location.VPN) "PASS" else "FAIL"

        listOf(
            "sdk=${Build.VERSION.SDK_INT} vpnNetwork=${if (vpnNetwork != null) "present" else "none"}",
            "vpnAddresses=${vpnAddresses.map { it.hostAddress }}",
            "underlying=${underlying?.transport ?: "none"} underlyingAddresses=${underlyingAddresses.map { it.hostAddress }}",
            unboundLine,
            boundLine,
            "G0=$gate",
        ).onEach { logcat { "PIR-VPN-BYPASS-CHECK: $it" } }
    }

    private suspend fun awaitUnderlyingNetwork(): UnderlyingNetwork? {
        repeat(UNDERLYING_POLL_ATTEMPTS) {
            underlyingNetworkProvider.current()?.let { return it }
            delay(UNDERLYING_POLL_INTERVAL_MS)
        }
        return underlyingNetworkProvider.current()
    }

    private fun probe(
        label: String,
        network: Network?,
        locate: (InetAddress) -> Location,
    ): Pair<String, Location?> {
        return runCatching {
            val addresses = network?.getAllByName(PROBE_HOST) ?: InetAddress.getAllByName(PROBE_HOST)
            connectFirst(addresses, network).use { socket ->
                val location = locate(socket.localAddress)
                "$label local=${socket.localAddress.hostAddress} on=$location" to location
            }
        }.getOrElse { "$label error=${it.javaClass.simpleName}: ${it.message}" to null }
    }

    private fun connectFirst(addresses: Array<InetAddress>, network: Network?): Socket {
        var lastError: IOException = IOException("no addresses for $PROBE_HOST")
        for (address in addresses) {
            val socket = Socket()
            try {
                network?.bindSocket(socket)
                socket.connect(InetSocketAddress(address, PROBE_PORT), CONNECT_TIMEOUT_MS)
                return socket
            } catch (e: IOException) {
                socket.close()
                lastError = e
            }
        }
        throw lastError
    }

    @Suppress("DEPRECATION")
    private fun ConnectivityManager.findVpnNetwork(): Network? =
        allNetworks.firstOrNull { getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true }

    private fun ConnectivityManager.linkAddressesOf(network: Network): Set<InetAddress> =
        getLinkProperties(network)?.linkAddresses?.map { it.address }?.toSet().orEmpty()

    private companion object {
        const val PROBE_HOST = "duckduckgo.com"
        const val PROBE_PORT = 443
        const val CONNECT_TIMEOUT_MS = 5_000
        const val UNDERLYING_POLL_ATTEMPTS = 20
        const val UNDERLYING_POLL_INTERVAL_MS = 100L
    }
}
