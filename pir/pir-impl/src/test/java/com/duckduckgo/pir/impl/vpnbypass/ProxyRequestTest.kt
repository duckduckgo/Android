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
import org.junit.Assert.assertTrue
import org.junit.Test

class ProxyRequestTest {

    @Test
    fun connectWithHostAndPortParsesToConnect() {
        assertEquals(
            ProxyRequest.Connect("example.com", 443),
            parseProxyRequest("CONNECT example.com:443 HTTP/1.1\r\nHost: example.com:443\r\n\r\n"),
        )
    }

    @Test
    fun connectWithBracketedIpv6ParsesHostWithoutBrackets() {
        assertEquals(
            ProxyRequest.Connect("2001:db8::1", 443),
            parseProxyRequest("CONNECT [2001:db8::1]:443 HTTP/1.1\r\n\r\n"),
        )
    }

    @Test
    fun connectWithoutPortIsInvalid() {
        assertTrue(parseProxyRequest("CONNECT example.com HTTP/1.1\r\n\r\n") is ProxyRequest.Invalid)
    }

    @Test
    fun connectWithPortOutOfRangeIsInvalid() {
        assertTrue(parseProxyRequest("CONNECT example.com:0 HTTP/1.1\r\n\r\n") is ProxyRequest.Invalid)
        assertTrue(parseProxyRequest("CONNECT example.com:70000 HTTP/1.1\r\n\r\n") is ProxyRequest.Invalid)
    }

    @Test
    fun absoluteHttpGetRewritesToOriginFormAndForcesClose() {
        assertEquals(
            ProxyRequest.Forward("example.com", 80, "GET /a?b=1 HTTP/1.1\r\nHost: example.com\r\nAccept: */*\r\nConnection: close\r\n\r\n"),
            parseProxyRequest(
                "GET http://example.com/a?b=1 HTTP/1.1\r\nHost: example.com\r\nProxy-Connection: keep-alive\r\n" +
                    "connection: keep-alive\r\nAccept: */*\r\n\r\n",
            ),
        )
    }

    @Test
    fun absoluteHttpWithPortAndNoPathUsesSlash() {
        assertEquals(
            ProxyRequest.Forward("example.com", 8080, "GET / HTTP/1.1\r\nConnection: close\r\n\r\n"),
            parseProxyRequest("GET http://example.com:8080 HTTP/1.1\r\n\r\n"),
        )
    }

    @Test
    fun proxyAuthorizationHeaderIsDropped() {
        assertEquals(
            ProxyRequest.Forward("example.com", 80, "GET / HTTP/1.1\r\nConnection: close\r\n\r\n"),
            parseProxyRequest("GET http://example.com/ HTTP/1.1\r\nProxy-Authorization: Basic abc\r\n\r\n"),
        )
    }

    @Test
    fun originFormRequestIsInvalid() {
        assertTrue(parseProxyRequest("GET /a HTTP/1.1\r\n\r\n") is ProxyRequest.Invalid)
    }

    @Test
    fun httpsAbsoluteFormIsInvalid() {
        assertTrue(parseProxyRequest("GET https://example.com/ HTTP/1.1\r\n\r\n") is ProxyRequest.Invalid)
    }

    @Test
    fun malformedRequestLineIsInvalid() {
        assertTrue(parseProxyRequest("garbage\r\n\r\n") is ProxyRequest.Invalid)
    }
}
