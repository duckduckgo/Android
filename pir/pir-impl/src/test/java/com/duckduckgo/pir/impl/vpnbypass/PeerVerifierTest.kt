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
import org.junit.Before
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket

class PeerVerifierTest {

    private lateinit var server: ServerSocket
    private lateinit var client: Socket
    private lateinit var accepted: Socket

    @Before
    fun setUp() {
        server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        client = Socket("127.0.0.1", server.localPort)
        accepted = server.accept()
    }

    @After
    fun tearDown() {
        client.close()
        accepted.close()
        server.close()
    }

    @Test
    fun peerCheckLooksUpTheClientSideOfTheConnection() {
        val verifier = ConnectionOwnerPeerVerifier(
            ownerUidLookup = { _, local, remote ->
                if (local == client.localSocketAddress && remote == accepted.localSocketAddress) OWN_UID else OTHER_UID
            },
            ownUid = OWN_UID,
            tcpProtocol = TCP,
        )

        assertEquals(PeerCheck.OWN_APP, verifier.check(accepted))
    }

    @Test
    fun otherUidIsOtherApp() {
        val verifier = ConnectionOwnerPeerVerifier({ _, _, _ -> OTHER_UID }, OWN_UID, TCP)

        assertEquals(PeerCheck.OTHER_APP, verifier.check(accepted))
    }

    @Test
    fun invalidUidIsOtherApp() {
        val verifier = ConnectionOwnerPeerVerifier({ _, _, _ -> -1 }, OWN_UID, TCP)

        assertEquals(PeerCheck.OTHER_APP, verifier.check(accepted))
    }

    @Test
    fun securityExceptionIsUnavailable() {
        val verifier = ConnectionOwnerPeerVerifier({ _, _, _ -> throw SecurityException("not the VPN owner") }, OWN_UID, TCP)

        assertEquals(PeerCheck.UNAVAILABLE, verifier.check(accepted))
    }

    @Test
    fun lookupUsesConfiguredTcpProtocol() {
        var capturedProtocol = -1
        val verifier = ConnectionOwnerPeerVerifier(
            ownerUidLookup = { protocol, _, _ ->
                capturedProtocol = protocol
                OWN_UID
            },
            ownUid = OWN_UID,
            tcpProtocol = TCP,
        )

        verifier.check(accepted)

        assertEquals(TCP, capturedProtocol)
    }

    private companion object {
        const val OWN_UID = 10_123
        const val OTHER_UID = 10_456
        const val TCP = 6
    }
}
