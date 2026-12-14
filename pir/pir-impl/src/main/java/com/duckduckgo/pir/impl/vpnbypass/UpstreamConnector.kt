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

import android.net.Network
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.Locale

data class UpstreamConnection(val socket: Socket, val via: String, val dns: String)

fun interface UpstreamConnector {
    @Throws(IOException::class)
    fun connect(host: String, port: Int, route: UpstreamRoute, tunnelDns: Boolean): UpstreamConnection
}

private const val UPSTREAM_CONNECT_TIMEOUT_MS = 5_000

class NetworkUpstreamConnector(
    private val underlyingNetworkProvider: UnderlyingNetworkProvider,
) : UpstreamConnector {

    override fun connect(host: String, port: Int, route: UpstreamRoute, tunnelDns: Boolean): UpstreamConnection {
        return when (route) {
            UpstreamRoute.TUNNEL -> UpstreamConnection(
                socket = connectToFirstReachable(InetAddress.getAllByName(host), port, network = null),
                via = "tunnel",
                dns = "tunnel",
            )
            UpstreamRoute.BYPASS -> {
                val underlying = underlyingNetworkProvider.current() ?: throw IOException("no underlying network")
                val addresses = if (tunnelDns) InetAddress.getAllByName(host) else underlying.network.getAllByName(host)
                UpstreamConnection(
                    socket = connectToFirstReachable(addresses, port, underlying.network),
                    via = underlying.transport.name.lowercase(Locale.ROOT),
                    dns = if (tunnelDns) "tunnel" else "underlying",
                )
            }
        }
    }

    private fun connectToFirstReachable(addresses: Array<InetAddress>, port: Int, network: Network?): Socket {
        var lastError: IOException? = null
        for (address in addresses) {
            val socket = Socket()
            try {
                network?.bindSocket(socket)
                socket.connect(InetSocketAddress(address, port), UPSTREAM_CONNECT_TIMEOUT_MS)
                return socket
            } catch (e: IOException) {
                runCatching { socket.close() }
                lastError = e
            }
        }
        throw lastError ?: IOException("no addresses to connect to")
    }
}
