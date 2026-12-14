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

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UnderlyingNetworkProviderTest {

    @Test
    fun whenNoCandidatesThenNull() {
        assertNull(selectUnderlyingNetwork(emptyList()))
    }

    @Test
    fun whenOnlyUnvalidatedThenNull() {
        assertNull(selectUnderlyingNetwork(listOf(NetworkCandidate(1, Transport.WIFI, validated = false))))
    }

    @Test
    fun whenWifiAndCellularValidatedThenWifi() {
        val selected = selectUnderlyingNetwork(
            listOf(
                NetworkCandidate(1, Transport.CELLULAR, validated = true),
                NetworkCandidate(2, Transport.WIFI, validated = true),
            ),
        )

        assertEquals(2L, selected?.handle)
    }

    @Test
    fun whenEthernetWifiCellularThenEthernet() {
        val selected = selectUnderlyingNetwork(
            listOf(
                NetworkCandidate(1, Transport.CELLULAR, validated = true),
                NetworkCandidate(2, Transport.WIFI, validated = true),
                NetworkCandidate(3, Transport.ETHERNET, validated = true),
            ),
        )

        assertEquals(3L, selected?.handle)
    }

    @Test
    fun whenWifiUnvalidatedAndCellularValidatedThenCellular() {
        val selected = selectUnderlyingNetwork(
            listOf(
                NetworkCandidate(1, Transport.CELLULAR, validated = true),
                NetworkCandidate(2, Transport.WIFI, validated = false),
            ),
        )

        assertEquals(1L, selected?.handle)
    }

    @Test
    fun whenOnlyOtherValidatedThenOther() {
        assertEquals(4L, selectUnderlyingNetwork(listOf(NetworkCandidate(4, Transport.OTHER, validated = true)))?.handle)
    }
}
