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

package com.duckduckgo.webscriptlets.impl

import com.squareup.moshi.Json

/**
 * A config rule that calls the bundle's [scriptlet] function with [args] on matching hosts.
 *
 * The bundle checks each rule against the page's host again before running it.
 * Ensure [appliesTo] matches hosts the same way as the bundle's runner.
 */
data class WebScriptletRule(
    @field:Json(name = "scriptlet")
    val scriptlet: String,
    @field:Json(name = "args")
    val args: List<Any?>? = null,
    @field:Json(name = "domains")
    val domains: List<String>,
    @field:Json(name = "excludeDomains")
    val excludeDomains: List<String>? = null,
) {
    fun appliesTo(host: String): Boolean =
        domains.any { host.matchesDomain(it) } && excludeDomains.orEmpty().none { host.matchesDomain(it) }
}

private fun String.matchesDomain(domain: String): Boolean =
    domain == ALL_DOMAINS || this == domain || endsWith(".$domain")

private const val ALL_DOMAINS = "*"
