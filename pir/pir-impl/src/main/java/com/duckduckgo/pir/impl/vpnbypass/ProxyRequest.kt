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

import java.util.Locale

sealed interface ProxyRequest {
    data class Connect(val host: String, val port: Int) : ProxyRequest
    data class Forward(val host: String, val port: Int, val head: String) : ProxyRequest
    data class Invalid(val reason: String) : ProxyRequest
}

private const val CRLF = "\r\n"
private const val CONNECT_METHOD = "CONNECT"
private const val HTTP_SCHEME = "http://"
private const val DEFAULT_HTTP_PORT = 80
private const val MAX_PORT_DIGITS = 5
private val VALID_PORTS = 1..65535
private val DROPPED_HEADERS = setOf("proxy-connection", "connection", "proxy-authorization")

private data class Authority(val host: String, val port: Int?)

fun parseProxyRequest(head: String): ProxyRequest {
    val lines = head.split(CRLF)
    val parts = lines.first().split(' ')
    if (parts.size != 3 || parts.any { it.isEmpty() } || !parts[2].startsWith("HTTP/1.")) {
        return ProxyRequest.Invalid("malformed request line")
    }
    val (method, target, version) = parts
    if (method == CONNECT_METHOD) {
        val authority = parseAuthority(target) ?: return ProxyRequest.Invalid("malformed CONNECT target")
        val port = authority.port ?: return ProxyRequest.Invalid("CONNECT target without port")
        return ProxyRequest.Connect(authority.host, port)
    }
    if (!target.startsWith(HTTP_SCHEME, ignoreCase = true)) {
        return ProxyRequest.Invalid("request target is not absolute http")
    }
    val afterScheme = target.substring(HTTP_SCHEME.length)
    val pathStart = afterScheme.indexOfAny(charArrayOf('/', '?'))
    val authorityText = if (pathStart < 0) afterScheme else afterScheme.substring(0, pathStart)
    val pathAndQuery = if (pathStart < 0) "/" else afterScheme.substring(pathStart)
    val path = if (pathAndQuery.startsWith("?")) "/$pathAndQuery" else pathAndQuery
    val authority = parseAuthority(authorityText) ?: return ProxyRequest.Invalid("malformed host")

    val headerLines = lines.drop(1).takeWhile { it.isNotEmpty() }
    if (headerLines.any { !it.contains(':') }) return ProxyRequest.Invalid("malformed header")
    val keptHeaders = headerLines.filterNot { it.substringBefore(':').trim().lowercase(Locale.ROOT) in DROPPED_HEADERS }
    val rewritten = buildString {
        append("$method $path $version").append(CRLF)
        keptHeaders.forEach { append(it).append(CRLF) }
        append("Connection: close").append(CRLF)
        append(CRLF)
    }
    return ProxyRequest.Forward(authority.host, authority.port ?: DEFAULT_HTTP_PORT, rewritten)
}

private fun parseAuthority(authority: String): Authority? {
    if (authority.isEmpty() || authority.contains('@')) return null
    val host: String
    val portText: String?
    if (authority.startsWith("[")) {
        val close = authority.indexOf(']')
        if (close < 0) return null
        host = authority.substring(1, close)
        val afterHost = authority.substring(close + 1)
        portText = when {
            afterHost.isEmpty() -> null
            afterHost.startsWith(":") -> afterHost.substring(1)
            else -> return null
        }
    } else {
        val colon = authority.indexOf(':')
        if (colon >= 0 && authority.lastIndexOf(':') != colon) return null
        host = if (colon < 0) authority else authority.substring(0, colon)
        portText = if (colon < 0) null else authority.substring(colon + 1)
    }
    if (host.isEmpty()) return null
    val port = portText?.let { parsePort(it) ?: return null }
    return Authority(host, port)
}

private fun parsePort(text: String): Int? {
    if (text.isEmpty() || text.length > MAX_PORT_DIGITS || !text.all { it in '0'..'9' }) return null
    return text.toInt().takeIf { it in VALID_PORTS }
}
