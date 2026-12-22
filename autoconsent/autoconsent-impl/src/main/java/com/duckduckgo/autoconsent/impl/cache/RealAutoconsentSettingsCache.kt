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
import com.duckduckgo.di.scopes.AppScope
import com.squareup.moshi.JsonReader
import com.squareup.moshi.Moshi
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import logcat.logcat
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
        val settingsAdapter = moshi.adapter(AutoconsentSettings::class.java)
        settings = settingsAdapter.fromJson(settingsJson)
        remoteDefaults = parseRemoteDefaults(settingsJson)
        hash = settingsJson.hashCode()
    }

    private fun parseRemoteDefaults(settingsJson: String): Map<String, Any?>? {
        return try {
            val reader = JsonReader.of(Buffer().writeUtf8(settingsJson))
            val result = LinkedHashMap<String, Any?>()
            reader.beginObject()
            while (reader.hasNext()) {
                val name = reader.nextName()
                if (name == COMPACT_RULE_LIST) {
                    // Skip the rules: they are large and sent to the content script separately
                    reader.skipValue()
                } else {
                    result[name] = reader.readJsonValue()
                }
            }
            reader.endObject()
            result
        } catch (e: Exception) {
            logcat { "Could not parse autoconsent remote settings: ${e.localizedMessage}" }
            null
        }
    }

    override fun getHash(): Int {
        return hash
    }

    companion object {
        private const val COMPACT_RULE_LIST = "compactRuleList"
    }
}
