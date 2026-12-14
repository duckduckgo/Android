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
import android.os.Process
import androidx.annotation.RequiresApi
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesBinding
import logcat.logcat
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import javax.inject.Inject

data class BypassSettings(val tunnelDns: Boolean, val routePolicy: BypassRoutePolicy)

interface BypassProxyServer {
    fun start(): Int
    fun stop()
}

fun interface BypassProxyServerFactory {
    fun create(settings: () -> BypassSettings): BypassProxyServer
}

private const val LOOPBACK_ADDRESS = "127.0.0.1"
private const val ACCEPT_BACKLOG = 50
private const val HEAD_READ_TIMEOUT_MS = 10_000
private const val MAX_HEAD_BYTES = 16 * 1024
private const val HEAD_TERMINATOR = 0x0D0A0D0A
private const val COPY_BUFFER_BYTES = 16 * 1024
private const val ESTABLISHED_RESPONSE = "HTTP/1.1 200 Connection Established\r\n\r\n"
private const val BAD_REQUEST_RESPONSE = "HTTP/1.1 400 Bad Request\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
private const val BAD_GATEWAY_RESPONSE = "HTTP/1.1 502 Bad Gateway\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"

private data class ProxyTarget(val kind: String, val host: String, val port: Int, val headForUpstream: String?)

class PirVpnBypassProxy(
    private val peerVerifier: PeerVerifier,
    private val upstreamConnector: UpstreamConnector,
    private val settings: () -> BypassSettings,
) : BypassProxyServer {

    private val openSockets: MutableSet<Socket> = ConcurrentHashMap.newKeySet()
    private var serverSocket: ServerSocket? = null
    private var executor: ExecutorService? = null

    @Synchronized
    override fun start(): Int {
        serverSocket?.takeUnless { it.isClosed }?.let { return it.localPort }
        val server = ServerSocket(0, ACCEPT_BACKLOG, InetAddress.getByName(LOOPBACK_ADDRESS))
        val pool = Executors.newCachedThreadPool { runnable -> Thread(runnable, "pir-vpn-bypass").apply { isDaemon = true } }
        serverSocket = server
        executor = pool
        pool.execute { acceptLoop(server, pool) }
        logcat { "PIR-VPN-BYPASS: proxy listening on $LOOPBACK_ADDRESS:${server.localPort}" }
        return server.localPort
    }

    @Synchronized
    override fun stop() {
        serverSocket?.let { runCatching { it.close() } }
        serverSocket = null
        openSockets.forEach { close(it) }
        executor?.shutdownNow()
        executor = null
    }

    private fun acceptLoop(server: ServerSocket, pool: ExecutorService) {
        while (!server.isClosed) {
            val client = try {
                server.accept()
            } catch (e: IOException) {
                break
            }
            openSockets += client
            if (server.isClosed) {
                close(client)
                break
            }
            try {
                pool.execute { handleSafely(client, pool) }
            } catch (e: RejectedExecutionException) {
                close(client)
                break
            }
        }
    }

    private fun handleSafely(client: Socket, pool: ExecutorService) {
        try {
            handle(client, pool)
        } catch (e: Exception) {
            logConnection(kind = "-", target = "-", result = "error error=${e.javaClass.simpleName}")
            close(client)
        }
    }

    private fun handle(client: Socket, pool: ExecutorService) {
        val peerCheck = peerVerifier.check(client)
        if (peerCheck != PeerCheck.OWN_APP) {
            logConnection(kind = "-", target = "-", result = "rejected peer=$peerCheck")
            close(client)
            return
        }

        val clientInput = BufferedInputStream(client.getInputStream())
        val head = try {
            client.soTimeout = HEAD_READ_TIMEOUT_MS
            readHead(clientInput)
        } catch (e: IOException) {
            null
        }
        val target = when (val request = head?.let { parseProxyRequest(it) }) {
            is ProxyRequest.Connect -> ProxyTarget("CONNECT", request.host, request.port, headForUpstream = null)
            is ProxyRequest.Forward -> ProxyTarget("FORWARD", request.host, request.port, headForUpstream = request.head)
            is ProxyRequest.Invalid, null -> {
                logConnection(kind = "-", target = "-", result = "bad_request")
                respondAndClose(client, BAD_REQUEST_RESPONSE)
                return
            }
        }
        val hostAndPort = "${target.host}:${target.port}"

        val currentSettings = settings()
        val route = currentSettings.routePolicy.routeFor(target.host)
        val upstream = try {
            upstreamConnector.connect(target.host, target.port, route, currentSettings.tunnelDns)
        } catch (e: Exception) {
            logConnection(target.kind, hostAndPort, route = route.name, result = "upstream_error error=${e.javaClass.simpleName}")
            respondAndClose(client, BAD_GATEWAY_RESPONSE)
            return
        }
        val upstreamSocket = upstream.socket
        openSockets += upstreamSocket
        val upstreamLocal = upstreamSocket.localSocketAddress

        try {
            if (target.headForUpstream == null) {
                client.getOutputStream().writeAndFlush(ESTABLISHED_RESPONSE)
            } else {
                upstreamSocket.getOutputStream().writeAndFlush(target.headForUpstream)
            }
            client.soTimeout = 0
        } catch (e: IOException) {
            logConnection(target.kind, hostAndPort, route.name, upstream.via, upstream.dns, upstreamLocal, "client_error")
            close(client)
            close(upstreamSocket)
            return
        }
        logConnection(target.kind, hostAndPort, route.name, upstream.via, upstream.dns, upstreamLocal, "ok")
        relay(clientInput, client, upstreamSocket, pool)
    }

    private fun relay(clientInput: InputStream, client: Socket, upstream: Socket, pool: ExecutorService) {
        val closeBoth = {
            close(client)
            close(upstream)
        }
        try {
            pool.execute {
                copy(from = { clientInput }, to = { upstream.getOutputStream() })
                closeBoth()
            }
        } catch (e: RejectedExecutionException) {
            closeBoth()
            return
        }
        copy(from = { upstream.getInputStream() }, to = { client.getOutputStream() })
        closeBoth()
    }

    private fun copy(from: () -> InputStream, to: () -> OutputStream) {
        try {
            val input = from()
            val output = to()
            val buffer = ByteArray(COPY_BUFFER_BYTES)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                output.write(buffer, 0, read)
                output.flush()
            }
        } catch (e: IOException) {
            return
        }
    }

    private fun readHead(input: InputStream): String? {
        val head = ByteArrayOutputStream()
        var lastFourBytes = 0
        while (head.size() < MAX_HEAD_BYTES) {
            val byte = input.read()
            if (byte < 0) return null
            head.write(byte)
            lastFourBytes = (lastFourBytes shl 8) or byte
            if (lastFourBytes == HEAD_TERMINATOR) return head.toString(Charsets.ISO_8859_1.name())
        }
        return null
    }

    private fun respondAndClose(client: Socket, response: String) {
        runCatching { client.getOutputStream().writeAndFlush(response) }
        close(client)
    }

    private fun close(socket: Socket) {
        openSockets -= socket
        runCatching { socket.close() }
    }

    private fun OutputStream.writeAndFlush(text: String) {
        write(text.toByteArray(Charsets.ISO_8859_1))
        flush()
    }

    private fun logConnection(
        kind: String,
        target: String,
        route: String = "-",
        via: String = "-",
        dns: String = "-",
        local: Any? = "-",
        result: String,
    ) {
        logcat { "PIR-VPN-BYPASS: $kind $target route=$route via=$via dns=$dns local=$local result=$result" }
    }
}

@ContributesBinding(AppScope::class)
class RealBypassProxyServerFactory @Inject constructor(
    private val context: Context,
    private val underlyingNetworkProvider: UnderlyingNetworkProvider,
) : BypassProxyServerFactory {

    @RequiresApi(29)
    override fun create(settings: () -> BypassSettings): BypassProxyServer {
        val connectivityManager = context.getSystemService(ConnectivityManager::class.java)
        return PirVpnBypassProxy(
            peerVerifier = ConnectionOwnerPeerVerifier(connectivityManager::getConnectionOwnerUid, Process.myUid()),
            upstreamConnector = NetworkUpstreamConnector(underlyingNetworkProvider),
            settings = settings,
        )
    }
}
