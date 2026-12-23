/*
 * Copyright (c) 2025 DuckDuckGo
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

package com.duckduckgo.autoconsent.impl.cache

import com.duckduckgo.autoconsent.impl.adapters.JSONObjectAdapter
import com.duckduckgo.autoconsent.impl.remoteconfig.AutoconsentFeatureModels.AutoconsentSettings
import com.duckduckgo.autoconsent.impl.remoteconfig.AutoconsentFeatureModels.CompactRules
import com.duckduckgo.di.scopes.AppScope
import com.squareup.moshi.JsonReader
import com.squareup.moshi.Moshi
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import okio.Buffer
import javax.inject.Inject

interface AutoconsentSettingsCache {
    fun getSettings(): AutoconsentSettings?

    // Raw remote settings without compactRuleList, passed to the content script as is
    fun getRemoteDefaults(): Map<String, Any?>?

    fun updateSettings(settingsJson: String)
    fun getHash(): Int
}

@ContributesBinding(
    scope = AppScope::class,
    binding = binding<AutoconsentSettingsCache>(),
)
@SingleIn(AppScope::class)
class RealAutoconsentSettingsCache @Inject constructor() : AutoconsentSettingsCache {

    private var hash = 0
    private var settings: AutoconsentSettings? = null
    private var remoteDefaults: Map<String, Any?>? = null

    override fun getSettings(): AutoconsentSettings? {
        return settings
    }

    override fun getRemoteDefaults(): Map<String, Any?>? {
        return remoteDefaults
    }

    override fun updateSettings(settingsJson: String) {
        val moshi = Moshi.Builder().add(JSONObjectAdapter()).build()
        val rulesAdapter = moshi.adapter(CompactRules::class.java)
        var rules: CompactRules? = null
        val otherSettings = LinkedHashMap<String, Any?>()

        // Read the JSON only once, because the rules are large
        val reader = JsonReader.of(Buffer().writeUtf8(settingsJson))
        reader.beginObject()
        while (reader.hasNext()) {
            val name = reader.nextName()
            if (name == COMPACT_RULE_LIST) {
                rules = rulesAdapter.fromJson(reader)
            } else {
                otherSettings[name] = reader.readJsonValue()
            }
        }
        reader.endObject()

        val disabledCmps = (otherSettings[DISABLED_CMPS] as? List<*>)?.filterIsInstance<String>().orEmpty()
        settings = rules?.let { AutoconsentSettings(disabledCMPs = disabledCmps, compactRuleList = it) }
        remoteDefaults = otherSettings
        hash = settingsJson.hashCode()
    }

    override fun getHash(): Int {
        return hash
    }

    companion object {
        private const val COMPACT_RULE_LIST = "compactRuleList"
        private const val DISABLED_CMPS = "disabledCMPs"
    }
}
