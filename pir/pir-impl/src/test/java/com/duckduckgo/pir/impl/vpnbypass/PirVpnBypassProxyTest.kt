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

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.ConnectException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

class PirVpnBypassProxyTest {

    private val peerVerifier = FakePeerVerifier()
    private val echoServer = EchoServer()
    private val upstreamConnector = FakeUpstreamConnector(echoServer)

    @Volatile
    private var settings = BypassSettings(tunnelDns = false, routePolicy = BypassRoutePolicy.ALL)

    private val proxy = PirVpnBypassProxy(peerVerifier, upstreamConnector) { settings }

    @After
    fun tearDown() {
        proxy.stop()
        echoServer.close()
    }

    @Test
    fun connectFromOwnAppTunnelsBytesBothWays() {
        connectClient().use { client ->
            client.send("CONNECT example.com:443 HTTP/1.1\r\nHost: example.com:443\r\n\r\n")

            assertEquals(ESTABLISHED, client.readExactly(ESTABLISHED.length))
            client.send("ping")
            assertEquals("ping", client.readExactly(4))
        }
        assertEquals(listOf(UpstreamCall("example.com", 443, UpstreamRoute.BYPASS, tunnelDns = false)), upstreamConnector.calls)
    }

    @Test
    fun connectFromOtherAppIsClosedWithoutResponse() {
        peerVerifier.result = PeerCheck.OTHER_APP

        connectClient().use { client ->
            client.send("CONNECT example.com:443 HTTP/1.1\r\n\r\n")

            assertEquals("", client.readUntilClosed())
        }
        assertTrue(upstreamConnector.calls.isEmpty())
    }

    @Test
    fun connectWhenPeerCheckUnavailableIsClosedWithoutResponse() {
        peerVerifier.result = PeerCheck.UNAVAILABLE

        connectClient().use { client ->
            client.send("CONNECT example.com:443 HTTP/1.1\r\n\r\n")

            assertEquals("", client.readUntilClosed())
        }
        assertTrue(upstreamConnector.calls.isEmpty())
    }

    @Test
    fun connectWhenUpstreamFailsReturns502() {
        upstreamConnector.fail = true

        connectClient().use { client ->
            client.send("CONNECT example.com:443 HTTP/1.1\r\n\r\n")

            assertEquals("HTTP/1.1 502 Bad Gateway\r\nContent-Length: 0\r\nConnection: close\r\n\r\n", client.readUntilClosed())
        }
    }

    @Test
    fun invalidRequestReturns400() {
        connectClient().use { client ->
            client.send("GET /a HTTP/1.1\r\n\r\n")

            assertEquals(BAD_REQUEST, client.readUntilClosed())
        }
        assertTrue(upstreamConnector.calls.isEmpty())
    }

    @Test
    fun forwardSendsRewrittenHeadUpstream() {
        val expectedHead = "GET / HTTP/1.1\r\nHost: example.com\r\nConnection: close\r\n\r\n"

        connectClient().use { client ->
            client.send("GET http://example.com/ HTTP/1.1\r\nHost: example.com\r\n\r\n")

            assertEquals(expectedHead, client.readExactly(expectedHead.length))
        }
        assertEquals(listOf(UpstreamCall("example.com", 80, UpstreamRoute.BYPASS, tunnelDns = false)), upstreamConnector.calls)
    }

    @Test
    fun bodyBytesSentWithHeadAreNotLost() {
        val expected = "POST / HTTP/1.1\r\nContent-Length: 4\r\nConnection: close\r\n\r\nbody"

        connectClient().use { client ->
            client.send("POST http://example.com/ HTTP/1.1\r\nContent-Length: 4\r\n\r\nbody")

            assertEquals(expected, client.readExactly(expected.length))
        }
    }

    @Test
    fun brokerHostsOnlyRoutesThirdPartyThroughTunnel() {
        settings = BypassSettings(tunnelDns = false, routePolicy = BypassRoutePolicy(brokerHostsOnly = true, brokerHosts = setOf("spokeo.com")))

        connectClient().use { client ->
            client.send("CONNECT challenges.cloudflare.com:443 HTTP/1.1\r\n\r\n")

            assertEquals(ESTABLISHED, client.readExactly(ESTABLISHED.length))
        }
        assertEquals(UpstreamRoute.TUNNEL, upstreamConnector.calls.single().route)
    }

    @Test
    fun tunnelDnsSettingIsPassedToConnector() {
        settings = BypassSettings(tunnelDns = true, routePolicy = BypassRoutePolicy.ALL)

        connectClient().use { client ->
            client.send("CONNECT example.com:443 HTTP/1.1\r\n\r\n")

            assertEquals(ESTABLISHED, client.readExactly(ESTABLISHED.length))
        }
        assertTrue(upstreamConnector.calls.single().tunnelDns)
    }

    @Test
    fun oversizedHeadIsRejectedWithoutUpstream() {
        connectClient().use { client ->
            client.send("GET http://example.com/ HTTP/1.1\r\nX-Pad: " + "a".repeat(17 * 1024))

            val response = client.readUntilClosed()
            assertTrue(response.isEmpty() || response == BAD_REQUEST)
        }
        assertTrue(upstreamConnector.calls.isEmpty())
    }

    @Test(expected = ConnectException::class)
    fun startTwiceReturnsSamePortAndStopClosesListener() {
        val port = proxy.start()
        assertEquals(port, proxy.start())

        proxy.stop()

        Socket("127.0.0.1", port).close()
    }

    @Test
    fun stopRacingTunnelTeardownNeverThrows() {
        repeat(STOP_RACE_ATTEMPTS) {
            connectClient().use { client ->
                client.send("CONNECT example.com:443 HTTP/1.1\r\nHost: example.com:443\r\n\r\n")
                assertEquals(ESTABLISHED, client.readExactly(ESTABLISHED.length))
            }
            proxy.stop()
        }
    }

    @Test
    fun socketClosedByStopAfterPeerCheckDoesNotEscapeProxyThread() {
        val uncaught = CopyOnWriteArrayList<Throwable>()
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, throwable -> uncaught += throwable }
        try {
            peerVerifier.onCheck = { it.close() }

            connectClient().use { client -> assertEquals("", client.readUntilClosed()) }
            repeat(UNCAUGHT_POLL_ATTEMPTS) { if (uncaught.isEmpty()) Thread.sleep(UNCAUGHT_POLL_INTERVAL_MS) }
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(previousHandler)
        }
        assertTrue("uncaught on proxy thread: $uncaught", uncaught.isEmpty())
    }

    private fun connectClient(): Socket = Socket("127.0.0.1", proxy.start()).apply { soTimeout = READ_TIMEOUT_MS }

    private fun Socket.send(text: String) {
        getOutputStream().apply {
            write(text.toByteArray(Charsets.ISO_8859_1))
            flush()
        }
    }

    private fun Socket.readExactly(length: Int): String {
        val buffer = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val read = getInputStream().read(buffer, offset, length - offset)
            if (read < 0) break
            offset += read
        }
        return String(buffer, 0, offset, Charsets.ISO_8859_1)
    }

    private fun Socket.readUntilClosed(): String {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(1024)
        val input = getInputStream()
        val readNext: () -> Int = {
            try {
                input.read(buffer)
            } catch (reset: SocketException) {
                -1
            }
        }
        var read = readNext()
        while (read >= 0) {
            output.write(buffer, 0, read)
            read = readNext()
        }
        return output.toString(Charsets.ISO_8859_1.name())
    }

    private data class UpstreamCall(val host: String, val port: Int, val route: UpstreamRoute, val tunnelDns: Boolean)

    private class FakePeerVerifier : PeerVerifier {
        @Volatile
        var result: PeerCheck = PeerCheck.OWN_APP

        @Volatile
        var onCheck: (Socket) -> Unit = {}

        override fun check(client: Socket): PeerCheck {
            onCheck(client)
            return result
        }
    }

    private class FakeUpstreamConnector(private val echoServer: EchoServer) : UpstreamConnector {
        val calls = CopyOnWriteArrayList<UpstreamCall>()

        @Volatile
        var fail = false

        override fun connect(host: String, port: Int, route: UpstreamRoute, tunnelDns: Boolean): UpstreamConnection {
            calls += UpstreamCall(host, port, route, tunnelDns)
            if (fail) throw IOException("upstream unreachable")
            return UpstreamConnection(Socket("127.0.0.1", echoServer.port), via = "wifi", dns = "underlying")
        }
    }

    private class EchoServer : AutoCloseable {
        private val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        private val sockets = CopyOnWriteArrayList<Socket>()
        val port: Int = server.localPort

        init {
            thread(isDaemon = true) {
                while (!server.isClosed) {
                    val socket = runCatching { server.accept() }.getOrNull() ?: break
                    sockets += socket
                    thread(isDaemon = true) { runCatching { socket.getInputStream().copyTo(socket.getOutputStream()) } }
                }
            }
        }

        override fun close() {
            server.close()
            sockets.forEach { runCatching { it.close() } }
        }
    }

    private companion object {
        const val ESTABLISHED = "HTTP/1.1 200 Connection Established\r\n\r\n"
        const val BAD_REQUEST = "HTTP/1.1 400 Bad Request\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
        const val READ_TIMEOUT_MS = 5_000
        const val STOP_RACE_ATTEMPTS = 500
        const val UNCAUGHT_POLL_ATTEMPTS = 20
        const val UNCAUGHT_POLL_INTERVAL_MS = 50L
    }
}
