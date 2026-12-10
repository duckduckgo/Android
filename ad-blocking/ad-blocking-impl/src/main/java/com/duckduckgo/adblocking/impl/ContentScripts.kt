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

package com.duckduckgo.adblocking.impl

import android.net.Uri
import com.duckduckgo.app.browser.Domain
import com.duckduckgo.app.browser.UriString
import com.duckduckgo.common.utils.isHttpOrHttps
import com.squareup.moshi.Json
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import logcat.LogPriority.WARN
import logcat.asLog
import logcat.logcat

internal const val EXTENSION_MANIFEST_NAME = "extension-manifest.json"

private val CONTENT_SCRIPT_FILE = Regex("scriptlets/(main|isolated)/[a-z0-9-]+\\.js")

enum class ContentScriptGroup {
    AD_BLOCKING,
    ALL_USERS,
}

/**
 * An entry of `content_scripts` in the extension's `extension-manifest.json`. [js] lists the scriptlet files to run,
 * in order, on pages that [appliesTo]. An exclusion wins over a match.
 */
data class ContentScript(
    val group: ContentScriptGroup,
    val js: List<String>,
    val matches: List<MatchPattern>,
    val excludeMatches: List<MatchPattern>,
) {
    fun appliesTo(uri: Uri): Boolean = matches.any { it.matches(uri) } && excludeMatches.none { it.matches(uri) }
}

/**
 * The extension match pattern forms that `extension-manifest.json` uses. [parse] returns null for any other pattern, so
 * it never matches.
 */
sealed interface MatchPattern {
    fun matches(uri: Uri): Boolean

    data object AllUrls : MatchPattern {
        override fun matches(uri: Uri): Boolean = uri.isHttpOrHttps
    }

    data class Host(val host: String) : MatchPattern {
        override fun matches(uri: Uri): Boolean = uri.isHttpOrHttps && uri.host.equals(host, ignoreCase = true)
    }

    data class HostAndSubdomains(val domain: Domain) : MatchPattern {
        override fun matches(uri: Uri): Boolean = uri.isHttpOrHttps && UriString.sameOrSubdomain(uri, domain)
    }

    companion object {
        private val HOST_PATTERN = Regex("\\*://(\\*\\.)?([a-z0-9-]+(?:\\.[a-z0-9-]+)*)/\\*")

        fun parse(pattern: String): MatchPattern? {
            if (pattern == "<all_urls>") return AllUrls
            val match = HOST_PATTERN.matchEntire(pattern) ?: return null
            val (subdomainWildcard, host) = match.destructured
            return if (subdomainWildcard.isEmpty()) Host(host) else HostAndSubdomains(Domain(host))
        }
    }
}

internal data class ExtensionManifestJson(
    @Json(name = "content_scripts")
    val contentScripts: List<Any?>?,
)

internal data class ContentScriptJson(
    @Json(name = "group")
    val group: String?,
    @Json(name = "js")
    val js: List<String?>?,
    @Json(name = "matches")
    val matches: List<String?>?,
    @Json(name = "exclude_matches")
    val excludeMatches: List<String?>?,
)

/**
 * Parses the `content_scripts` of `extension-manifest.json`, dropping each entry that's malformed or in a group we
 * don't know, so one bad entry doesn't stop the others from running. Keys other than `group`, `js`, `matches` and
 * `exclude_matches` are ignored. Returns null when the file can't be read or has no `content_scripts` list.
 */
internal object ContentScriptsParser {

    private val moshi by lazy { Moshi.Builder().add(KotlinJsonAdapterFactory()).build() }
    private val fileAdapter by lazy { moshi.adapter(ExtensionManifestJson::class.java) }
    private val entryAdapter by lazy { moshi.adapter(ContentScriptJson::class.java) }

    fun parse(json: String): List<ContentScript>? {
        val entries = runCatching { fileAdapter.fromJson(json)?.contentScripts }
            .onFailure { logcat(WARN) { "failed to parse $EXTENSION_MANIFEST_NAME: ${it.asLog()}" } }
            .getOrNull()
            ?: return null
        return entries.mapNotNull { entry ->
            runCatching { entryAdapter.fromJsonValue(entry) }
                .onFailure { logcat(WARN) { "dropping malformed $EXTENSION_MANIFEST_NAME entry: ${it.asLog()}" } }
                .getOrNull()
                ?.toContentScript()
        }
    }

    private fun ContentScriptJson.toContentScript(): ContentScript? {
        val group = when (group) {
            "adBlocking" -> ContentScriptGroup.AD_BLOCKING
            "allUsers" -> ContentScriptGroup.ALL_USERS
            else -> return null
        }
        val files = js?.filterNotNull()
            ?.takeIf { it.isNotEmpty() && it.size == js.size && it.all(CONTENT_SCRIPT_FILE::matches) }
            ?: return null
        return ContentScript(
            group = group,
            js = files,
            matches = matches.orEmpty().filterNotNull().mapNotNull(MatchPattern::parse),
            excludeMatches = excludeMatches.orEmpty().filterNotNull().mapNotNull(MatchPattern::parse),
        )
    }
}
