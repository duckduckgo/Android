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

import android.system.OsConstants
import java.net.InetSocketAddress
import java.net.Socket

enum class PeerCheck { OWN_APP, OTHER_APP, UNAVAILABLE }

fun interface PeerVerifier {
    fun check(client: Socket): PeerCheck
}

class ConnectionOwnerPeerVerifier(
    private val ownerUidLookup: (Int, InetSocketAddress, InetSocketAddress) -> Int,
    private val ownUid: Int,
    private val tcpProtocol: Int = OsConstants.IPPROTO_TCP,
) : PeerVerifier {

    override fun check(client: Socket): PeerCheck {
        return try {
            val clientSideAddress = client.remoteSocketAddress as InetSocketAddress
            val proxySideAddress = client.localSocketAddress as InetSocketAddress
            val ownerUid = ownerUidLookup(tcpProtocol, clientSideAddress, proxySideAddress)
            if (ownerUid == ownUid) PeerCheck.OWN_APP else PeerCheck.OTHER_APP
        } catch (e: Exception) {
            PeerCheck.UNAVAILABLE
        }
    }
}
