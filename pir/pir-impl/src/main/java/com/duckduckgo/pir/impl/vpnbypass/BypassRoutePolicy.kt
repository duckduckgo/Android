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

enum class UpstreamRoute { BYPASS, TUNNEL }

class BypassRoutePolicy(
    private val brokerHostsOnly: Boolean,
    brokerHosts: Set<String>,
) {
    private val normalizedBrokerHosts: Set<String> = brokerHosts.mapNotNull { normalizeBrokerHost(it) }.toSet()

    fun routeFor(host: String): UpstreamRoute {
        if (!brokerHostsOnly) return UpstreamRoute.BYPASS
        val normalized = normalizeBrokerHost(host) ?: return UpstreamRoute.TUNNEL
        val isBrokerHost = normalizedBrokerHosts.any { normalized == it || normalized.endsWith(".$it") }
        return if (isBrokerHost) UpstreamRoute.BYPASS else UpstreamRoute.TUNNEL
    }

    companion object {
        val ALL = BypassRoutePolicy(brokerHostsOnly = false, brokerHosts = emptySet())
    }
}

fun normalizeBrokerHost(urlOrDomain: String): String? {
    var host = urlOrDomain.trim()
    val schemeEnd = host.indexOf("://")
    if (schemeEnd >= 0) host = host.substring(schemeEnd + 3)
    host = host.substringBefore('/').substringBefore('?').substringBefore('#').substringAfterLast('@')
    host = when {
        host.startsWith("[") -> host.removePrefix("[").substringBefore(']')
        host.count { it == ':' } > 1 -> host
        else -> host.substringBefore(':')
    }
    host = host.lowercase(Locale.ROOT).trimEnd('.').removePrefix("www.")
    return host.ifEmpty { null }
}
