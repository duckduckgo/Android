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

package com.duckduckgo.networkprotection.impl

import org.junit.Assert.assertEquals
import org.junit.Test

class RealWgProtocolTest {

    @Test
    fun whenOuterConfigHasLastHandshakeThenParseEpochSeconds() {
        val uapi = """
            public_key=0000000000000000000000000000000000000000000000000000000000000000
            last_handshake_time_sec=1700000123
            rx_bytes=128
        """.trimIndent()

        assertEquals(1700000123L, uapi.parseWgLastHandshakeEpochSeconds())
    }

    @Test
    fun whenOuterConfigHasZeroHandshakeThenParseZero() {
        val uapi = "last_handshake_time_sec=0\nrx_bytes=0"

        assertEquals(0L, uapi.parseWgLastHandshakeEpochSeconds())
    }

    @Test
    fun whenOuterConfigHasNoHandshakeLineThenParseZero() {
        val uapi = "rx_bytes=0\ntx_bytes=0"

        assertEquals(0L, uapi.parseWgLastHandshakeEpochSeconds())
    }
}
