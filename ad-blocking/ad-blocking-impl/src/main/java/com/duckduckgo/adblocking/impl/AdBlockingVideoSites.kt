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

import androidx.core.net.toUri
import androidx.lifecycle.LifecycleOwner
import com.duckduckgo.adblocking.impl.remoteconfig.AdBlockingExtensionFeature
import com.duckduckgo.app.browser.Domain
import com.duckduckgo.app.browser.UriString
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.lifecycle.MainProcessLifecycleObserver
import com.duckduckgo.app.privacy.db.UserAllowListRepository
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.privacy.config.api.PrivacyConfigCallbackPlugin
import com.duckduckgo.privacy.config.api.UnprotectedTemporary
import com.squareup.moshi.Json
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import logcat.LogPriority.WARN
import logcat.asLog
import logcat.logcat
import javax.inject.Inject

/**
 * Returns whether the ad blocking scriptlets should be injected on a video site. Unlike YouTube,
 * the sites in the `videoSites` sub-feature follow the Protections toggle.
 */
interface AdBlockingVideoSites {
    fun shouldInject(url: String?): Boolean
}

data class VideoSitesSettings(
    @field:Json(name = "domains")
    val domains: List<String?>,
)

@SingleIn(AppScope::class)
@ContributesBinding(scope = AppScope::class, binding = binding<AdBlockingVideoSites>())
@ContributesIntoSet(scope = AppScope::class, binding = binding<PrivacyConfigCallbackPlugin>())
@ContributesIntoSet(scope = AppScope::class, binding = binding<MainProcessLifecycleObserver>())
class RealAdBlockingVideoSites @Inject constructor(
    private val feature: AdBlockingExtensionFeature,
    private val userAllowListRepository: UserAllowListRepository,
    private val unprotectedTemporary: UnprotectedTemporary,
    @AppCoroutineScope private val appScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
) : AdBlockingVideoSites, PrivacyConfigCallbackPlugin, MainProcessLifecycleObserver {

    private val settingsAdapter by lazy {
        Moshi.Builder().add(KotlinJsonAdapterFactory()).build().adapter(VideoSitesSettings::class.java)
    }

    @Volatile
    private var domains: List<Domain> = emptyList()
    private val refreshMutex = Mutex()

    override fun onCreate(owner: LifecycleOwner) {
        refresh()
    }

    override fun onPrivacyConfigDownloaded() {
        refresh()
    }

    override fun shouldInject(url: String?): Boolean {
        if (url == null) return false
        val uri = url.toUri()
        if (domains.none { UriString.sameOrSubdomain(uri, it) }) return false
        return !userAllowListRepository.isUrlInUserAllowList(url) && !unprotectedTemporary.isAnException(url)
    }

    private fun refresh() {
        appScope.launch(dispatchers.io()) {
            refreshMutex.withLock { domains = loadDomains() }
        }
    }

    private fun loadDomains(): List<Domain> {
        val toggle = feature.videoSites()
        if (!toggle.isEnabled()) return emptyList()
        val json = toggle.getSettings() ?: return emptyList()
        return runCatching { settingsAdapter.fromJson(json)?.domains.orEmpty().filterNotNull().map(::Domain) }
            .onFailure { logcat(WARN) { "failed to parse videoSites settings: ${it.asLog()}" } }
            .getOrDefault(emptyList())
    }
}
