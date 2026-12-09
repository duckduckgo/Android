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

package com.duckduckgo.pagetranslation.impl.session

import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.tabs.model.AggregateTabProvider
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

/**
 * The sites each tab has shown the translation banner on. It outlives the tab's fragment, so a tab offers the banner once per
 * site for as long as the tab is open.
 */
interface BannerSites {
    fun contains(tabId: String, site: String): Boolean

    fun add(tabId: String, site: String)
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class RealBannerSites @Inject constructor(
    @AppCoroutineScope appScope: CoroutineScope,
    tabs: AggregateTabProvider,
) : BannerSites {
    private val sites = ConcurrentHashMap<String, MutableSet<String>>()

    init {
        tabs.observe()
            .onEach { open -> sites.keys.retainAll(open.mapTo(HashSet()) { it.tabId }) }
            .launchIn(appScope)
    }

    override fun contains(tabId: String, site: String): Boolean = sites[tabId]?.contains(site) == true

    override fun add(tabId: String, site: String) {
        sites.getOrPut(tabId) { ConcurrentHashMap.newKeySet() }.add(site)
    }
}
