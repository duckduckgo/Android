/*
 * Copyright (c) 2019 DuckDuckGo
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

package com.duckduckgo.app.trackerdetection

import android.net.Uri
import com.duckduckgo.app.browser.UriString.Companion.host
import com.duckduckgo.app.trackerdetection.model.Action.BLOCK
import com.duckduckgo.app.trackerdetection.model.Action.IGNORE
import com.duckduckgo.app.trackerdetection.model.Rule
import com.duckduckgo.app.trackerdetection.model.TdsTracker
import com.duckduckgo.url.DaxDomain
import com.duckduckgo.url.DaxUrl
import logcat.logcat

class TdsClient(
    override val name: Client.ClientName,
    trackers: List<TdsTracker>,
    private val urlToTypeMapper: UrlToTypeMapper,
    private val domainResolver: (String) -> DaxDomain?,
) : Client {

    private val compiledTrackerByDomain: Map<DaxDomain, CompiledTracker> = trackers.mapNotNull { tracker ->
        val domain = domainResolver(tracker.domain.value) ?: return@mapNotNull null
        domain to CompiledTracker(
            tracker = tracker,
            rules = tracker.rules.mapNotNull { rule ->
                runCatching { ".*${rule.rule}.*".toRegex() }
                    .onFailure { logcat { "TDS rule failed to compile, skipping: ${rule.rule} (${it.message})" } }
                    .getOrNull()
                    ?.let { regex ->
                        CompiledRule(
                            rule = rule,
                            regex = regex,
                            optionDomains = rule.options?.domains?.mapNotNull(domainResolver),
                            exceptionDomains = rule.exceptions?.domains?.mapNotNull(domainResolver),
                        )
                    }
            },
        )
    }.toMap()

    override fun matches(
        url: String,
        documentUrl: Uri,
        requestHeaders: Map<String, String>,
    ): Client.Result = result(host(url)?.let(domainResolver), { url }, requestHeaders) { documentUrl.host?.let(domainResolver) }

    override fun matches(
        url: Uri,
        documentUrl: Uri,
        requestHeaders: Map<String, String>,
    ): Client.Result = result(url.host?.let(domainResolver), { url.toString() }, requestHeaders) { documentUrl.host?.let(domainResolver) }

    override fun matches(
        url: String,
        requestDomain: DaxDomain?,
        document: DaxUrl,
        requestHeaders: Map<String, String>,
    ): Client.Result = result(requestDomain, { url }, requestHeaders) { document.domain }

    override fun matches(
        url: Uri,
        requestDomain: DaxDomain?,
        document: DaxUrl,
        requestHeaders: Map<String, String>,
    ): Client.Result = result(requestDomain, { url.toString() }, requestHeaders) { document.domain }

    private inline fun result(
        requestDomain: DaxDomain?,
        url: () -> String,
        requestHeaders: Map<String, String>,
        noinline documentDomain: () -> DaxDomain?,
    ): Client.Result {
        val compiled = findCompiledTracker(requestDomain) ?: return Client.Result.NO_MATCH
        val matches = matchesTrackerEntry(compiled, url(), documentDomain, requestHeaders)
        return Client.Result(
            matches = matches.shouldBlock,
            entityName = compiled.tracker.ownerName,
            categories = compiled.tracker.categories,
            surrogate = matches.surrogate,
            isATracker = matches.isATracker,
        )
    }

    private fun findCompiledTracker(requestDomain: DaxDomain?): CompiledTracker? {
        var candidate = requestDomain
        while (candidate != null) {
            compiledTrackerByDomain[candidate]?.let { return it }
            candidate = candidate.parent()
        }
        return null
    }

    private fun matchesTrackerEntry(
        compiled: CompiledTracker,
        url: String,
        resolveDocumentDomain: () -> DaxDomain?,
        requestHeaders: Map<String, String>,
    ): MatchedResult {
        // The request type depends only on (url, requestHeaders), so it is invariant across rules. Computing it once.
        var type: String? = null
        var typeResolved = false
        // Resolved at most once per request, and only if a matching rule restricts by domain.
        val documentDomain by lazy(LazyThreadSafetyMode.NONE, resolveDocumentDomain)
        compiled.rules.forEach { compiledRule ->
            val rule = compiledRule.rule
            if (url.matches(compiledRule.regex)) {
                if (!typeResolved) {
                    type = urlToTypeMapper.map(url, requestHeaders)
                    typeResolved = true
                }

                val options = rule.options
                if (options != null) {
                    if (!matchedDomainAndTypes(options.domains, compiledRule.optionDomains, options.types, { documentDomain }, type)) {
                        // Continue to the next rule instead
                        return@forEach
                    }
                }

                val exceptions = rule.exceptions
                if (exceptions != null) {
                    if (matchedDomainAndTypes(exceptions.domains, compiledRule.exceptionDomains, exceptions.types, { documentDomain }, type)) {
                        return MatchedResult(shouldBlock = false, isATracker = true)
                    }
                }

                if (rule.action == IGNORE) {
                    return MatchedResult(shouldBlock = false, isATracker = true)
                }

                if (rule.surrogate?.isNotEmpty() == true) {
                    return MatchedResult(shouldBlock = true, surrogate = rule.surrogate, isATracker = true)
                }
                // Null means no action which we should default to block
                if (rule.action == BLOCK || rule.action == null) {
                    return MatchedResult(shouldBlock = true, isATracker = true)
                }
            }
        }

        return MatchedResult(shouldBlock = (compiled.tracker.defaultAction == BLOCK), isATracker = true)
    }

    /** [ruleDomains] drives the null/empty semantics; [resolvedDomains] is the same list pre-resolved for matching. */
    private inline fun matchedDomainAndTypes(
        ruleDomains: List<String>?,
        resolvedDomains: List<DaxDomain>?,
        ruleTypes: List<String>?,
        documentDomain: () -> DaxDomain?,
        type: String?,
    ): Boolean {
        val matchesDomain = ruleDomains?.let {
            val document = documentDomain() ?: return@let false
            resolvedDomains.orEmpty().any { it.sameOrSubdomain(document) }
        }
        val matchesType = ruleTypes?.contains(type)

        return when {
            ruleTypes.isNullOrEmpty() && matchesDomain == true -> {
                true
            }
            ruleDomains.isNullOrEmpty() && matchesType == true -> {
                true
            }
            matchesDomain == true && matchesType == true -> {
                true
            }
            else -> false
        }
    }

    private data class CompiledRule(
        val rule: Rule,
        val regex: Regex,
        val optionDomains: List<DaxDomain>?,
        val exceptionDomains: List<DaxDomain>?,
    )

    private data class CompiledTracker(
        val tracker: TdsTracker,
        val rules: List<CompiledRule>,
    )

    private data class MatchedResult(
        val shouldBlock: Boolean,
        val isATracker: Boolean,
        val surrogate: String? = null,
    )
}
