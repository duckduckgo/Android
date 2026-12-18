/*
 * Copyright (c) 2024 DuckDuckGo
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

package com.duckduckgo.malicioussiteprotection.impl

import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.di.IsMainProcess
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.appbuildconfig.api.BuildFlavor.FDROID
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.privacy.config.api.PrivacyConfigCallbackPlugin
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.json.JSONException
import org.json.JSONObject
import javax.inject.Inject

interface MaliciousSiteProtectionRCFeature {
    fun isFeatureEnabled(): Boolean
    fun scamProtectionEnabled(): Boolean
    fun stripWWWPrefix(): Boolean
    fun isCachingEnabled(): Boolean
    fun readUpdateSettings(): UpdateSettings?

    data class UpdateSettings(
        val scamProtection: Boolean,
        val filterIntervalMinutes: Long,
        val hashPrefixIntervalMinutes: Long,
    )
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class, binding = binding<MaliciousSiteProtectionRCFeature>())
@ContributesIntoSet(AppScope::class, binding = binding<PrivacyConfigCallbackPlugin>())
class RealMaliciousSiteProtectionRCFeature @Inject constructor(
    private val dispatchers: DispatcherProvider,
    private val maliciousSiteProtectionFeature: MaliciousSiteProtectionFeature,
    private val appBuildConfig: AppBuildConfig,
    @IsMainProcess private val isMainProcess: Boolean,
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
) : MaliciousSiteProtectionRCFeature, PrivacyConfigCallbackPlugin {
    private var isFeatureEnabled = false
    private var scamProtection = false
    private var shouldStripWWWPrefix = false
    private var enableCaching = false

    init {
        if (isMainProcess) {
            loadToMemory()
        }
    }

    override fun onPrivacyConfigDownloaded() {
        loadToMemory()
    }

    override fun readUpdateSettings(): MaliciousSiteProtectionRCFeature.UpdateSettings? {
        // The configuration callback can run before the in-memory flags have been refreshed.
        if (!isProtectionEnabled() || !maliciousSiteProtectionFeature.canUpdateDatasets().isEnabled()) return null
        val settings = try {
            maliciousSiteProtectionFeature.self().getSettings()?.let { JSONObject(it) } ?: JSONObject()
        } catch (_: JSONException) {
            JSONObject()
        }
        return MaliciousSiteProtectionRCFeature.UpdateSettings(
            scamProtection = maliciousSiteProtectionFeature.scamProtection().isEnabled(),
            filterIntervalMinutes = settings.optLong("filterSetUpdateFrequency", 720L),
            hashPrefixIntervalMinutes = settings.optLong("hashPrefixUpdateFrequency", 20L),
        )
    }

    private fun isProtectionEnabled(): Boolean {
        // MSP is disabled in F-Droid builds, as we can't download datasets
        return maliciousSiteProtectionFeature.self().isEnabled() &&
            maliciousSiteProtectionFeature.visibleAndOnByDefault().isEnabled() && appBuildConfig.flavor != FDROID
    }

    override fun isFeatureEnabled(): Boolean {
        return isFeatureEnabled
    }

    override fun scamProtectionEnabled(): Boolean {
        return scamProtection
    }

    override fun stripWWWPrefix(): Boolean {
        return shouldStripWWWPrefix
    }

    override fun isCachingEnabled(): Boolean {
        return enableCaching
    }

    private fun loadToMemory() {
        appCoroutineScope.launch(dispatchers.io()) {
            isFeatureEnabled = isProtectionEnabled()
            scamProtection = isFeatureEnabled && maliciousSiteProtectionFeature.scamProtection().isEnabled()
            shouldStripWWWPrefix = maliciousSiteProtectionFeature.stripWWWPrefix().isEnabled()
            enableCaching = maliciousSiteProtectionFeature.enableCaching().isEnabled()
        }
    }
}
