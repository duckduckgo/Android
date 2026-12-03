/*
 * Copyright (c) 2021 DuckDuckGo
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

package com.duckduckgo.privacy.config.store.features.trackerallowlist

import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.privacy.config.store.AllowlistRuleEntity
import com.duckduckgo.privacy.config.store.PrivacyConfigDatabase
import com.duckduckgo.privacy.config.store.TrackerAllowlistEntity
import com.duckduckgo.url.DaxDomain
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import logcat.logcat

interface TrackerAllowlistRepository {
    fun updateAll(exceptions: List<TrackerAllowlistEntity>)
    fun loadToMemory()
    val rulesByDomain: Map<String, List<CompiledRule>>

    /** [rulesByDomain] keyed by resolved domain, for callers that already hold the request's [DaxDomain]. */
    val rulesByDaxDomain: Map<DaxDomain, List<CompiledRule>>
}

data class CompiledRule(
    val rule: AllowlistRuleEntity,
    val regex: Regex?,
    /** [rule]'s domains resolved once at load; `<all>` and unresolvable entries are not included. */
    val domains: List<DaxDomain> = emptyList(),
)

class RealTrackerAllowlistRepository(
    database: PrivacyConfigDatabase,
    coroutineScope: CoroutineScope,
    dispatcherProvider: DispatcherProvider,
    isMainProcess: Boolean,
    private val domainResolver: (String) -> DaxDomain?,
) : TrackerAllowlistRepository {

    private val trackerAllowlistDao: TrackerAllowlistDao = database.trackerAllowlistDao()

    @Volatile
    override var rulesByDomain: Map<String, List<CompiledRule>> = emptyMap()
        private set

    @Volatile
    override var rulesByDaxDomain: Map<DaxDomain, List<CompiledRule>> = emptyMap()
        private set

    init {
        coroutineScope.launch(dispatcherProvider.io()) {
            if (isMainProcess) {
                loadToMemory()
            }
        }
    }

    override fun updateAll(exceptions: List<TrackerAllowlistEntity>) {
        trackerAllowlistDao.updateAll(exceptions)
        loadToMemory()
    }

    override fun loadToMemory() {
        val byHost = buildRulesByDomain(trackerAllowlistDao.getAll(), domainResolver)
        rulesByDaxDomain = HashMap<DaxDomain, List<CompiledRule>>(byHost.size).apply {
            byHost.forEach { (host, rules) -> domainResolver(host)?.let { merge(it, rules) { existing, new -> existing + new } } }
        }
        rulesByDomain = byHost
    }
}

fun buildRulesByDomain(
    exceptions: List<TrackerAllowlistEntity>,
    domainResolver: (String) -> DaxDomain?,
): Map<String, List<CompiledRule>> {
    val map = HashMap<String, List<CompiledRule>>(exceptions.size)
    exceptions.forEach { entity ->
        // Keys are www-stripped to match UriString.host(), which strips a leading "www." via
        // Uri.baseHost. Lookups always arrive www-stripped, so entities stored as "www.foo.com"
        // must live at key "foo.com" or they'd never be hit.
        val key = entity.domain.removePrefix("www.")
        val compiledRules = entity.rules.map { rule ->
            val regex = runCatching { ".*${rule.rule}.*".toRegex() }
                .onFailure { logcat(tag = "TrackerAllowlistRepository") { "Rule failed to compile, skipping: ${rule.rule} (${it.message})" } }
                .getOrNull()
            CompiledRule(rule = rule, regex = regex, domains = rule.domains.filter { it != ALL_DOMAINS }.mapNotNull(domainResolver))
        }
        map.merge(key, compiledRules) { existing, new -> existing + new }
    }
    return map
}

const val ALL_DOMAINS = "<all>"
