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

package com.duckduckgo.duckchat.impl.store

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.duckchat.impl.contextual.ContextualEntryPromptStore
import com.duckduckgo.duckchat.impl.di.DuckChat
import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

interface DuckChatContextualDataStore {
    suspend fun persistTabChatUrl(tabId: String, url: String)
    suspend fun getTabChatUrl(tabId: String): String?
    suspend fun persistTabClosedTimestamp(tabId: String, timestampMs: Long)
    suspend fun getTabClosedTimestamp(tabId: String): Long?
    fun clearTabChatUrl(tabId: String)
    fun clearTabClosedTimestamp(tabId: String)
    fun clearTab(tabId: String)

    /** Returns once the entries are removed from disk. */
    suspend fun clearTabs(tabIds: Collection<String>)

    /** Returns once the entries are removed from disk. */
    suspend fun clearAll()
}

@ContributesBinding(AppScope::class)
@SingleIn(AppScope::class)
class RealDuckChatContextualDataStore @Inject constructor(
    @DuckChat private val store: DataStore<Preferences>,
    @AppCoroutineScope private val coroutineScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
    moshi: Moshi,
    private val contextualEntryPromptStore: ContextualEntryPromptStore,
) : DuckChatContextualDataStore {

    private object Keys {
        val TAB_CHAT_URLS = stringPreferencesKey(name = "DUCK_CHAT_CONTEXTUAL_TAB_URLS")
        val TAB_CLOSE_TIMESTAMPS = stringPreferencesKey(name = "DUCK_CHAT_CONTEXTUAL_TAB_CLOSE_TIMESTAMPS")
    }

    private val mapAdapter: JsonAdapter<Map<String, String>> =
        moshi.adapter(
            Types.newParameterizedType(
                Map::class.java,
                String::class.java,
                String::class.java,
            ),
        )

    private val timestampMapAdapter: JsonAdapter<Map<String, Long>> =
        moshi.adapter(
            Types.newParameterizedType(
                Map::class.java,
                String::class.java,
                Long::class.javaObjectType,
            ),
        )

    override suspend fun persistTabChatUrl(tabId: String, url: String) {
        withContext(dispatchers.io()) {
            store.edit { prefs ->
                val updated =
                    load(prefs[Keys.TAB_CHAT_URLS])
                        .toMutableMap()
                        .apply { this[tabId] = url }
                prefs[Keys.TAB_CHAT_URLS] = mapAdapter.toJson(updated)
            }
        }
    }

    override suspend fun getTabChatUrl(tabId: String): String? {
        return withContext(dispatchers.io()) {
            val prefs = store.data.firstOrNull()
            load(prefs?.get(Keys.TAB_CHAT_URLS))[tabId]
        }
    }

    override suspend fun persistTabClosedTimestamp(tabId: String, timestampMs: Long) {
        withContext(dispatchers.io()) {
            store.edit { prefs ->
                val updated =
                    loadTimestamps(prefs[Keys.TAB_CLOSE_TIMESTAMPS])
                        .toMutableMap()
                        .apply { this[tabId] = timestampMs }
                prefs[Keys.TAB_CLOSE_TIMESTAMPS] = timestampMapAdapter.toJson(updated)
            }
        }
    }

    override suspend fun getTabClosedTimestamp(tabId: String): Long? {
        return withContext(dispatchers.io()) {
            val prefs = store.data.firstOrNull()
            loadTimestamps(prefs?.get(Keys.TAB_CLOSE_TIMESTAMPS))[tabId]
        }
    }

    override fun clearTabChatUrl(tabId: String) {
        // A tab's contextual chat state includes any pending entry-dialog prompt parked for it, so drop
        // that too (covers tab deletion and fire, which both route through here).
        contextualEntryPromptStore.clear(tabId)
        coroutineScope.launch(dispatchers.io()) {
            store.edit { prefs ->
                val updated =
                    load(prefs[Keys.TAB_CHAT_URLS])
                        .toMutableMap()
                        .apply { remove(tabId) }
                prefs[Keys.TAB_CHAT_URLS] = mapAdapter.toJson(updated)
            }
        }
    }

    override fun clearTabClosedTimestamp(tabId: String) {
        coroutineScope.launch(dispatchers.io()) {
            store.edit { prefs ->
                val updated =
                    loadTimestamps(prefs[Keys.TAB_CLOSE_TIMESTAMPS])
                        .toMutableMap()
                        .apply { remove(tabId) }
                prefs[Keys.TAB_CLOSE_TIMESTAMPS] = timestampMapAdapter.toJson(updated)
            }
        }
    }

    override fun clearTab(tabId: String) {
        contextualEntryPromptStore.clear(tabId)
        coroutineScope.launch(dispatchers.io()) { removeTabs(listOf(tabId)) }
    }

    override suspend fun clearTabs(tabIds: Collection<String>) {
        if (tabIds.isEmpty()) return
        tabIds.forEach(contextualEntryPromptStore::clear)
        withContext(dispatchers.io()) { removeTabs(tabIds) }
    }

    override suspend fun clearAll() {
        contextualEntryPromptStore.clearAll()
        withContext(dispatchers.io()) {
            store.edit { prefs ->
                prefs.remove(Keys.TAB_CHAT_URLS)
                prefs.remove(Keys.TAB_CLOSE_TIMESTAMPS)
            }
        }
    }

    private suspend fun removeTabs(tabIds: Collection<String>) {
        store.edit { prefs ->
            prefs[Keys.TAB_CHAT_URLS] = mapAdapter.toJson(load(prefs[Keys.TAB_CHAT_URLS]) - tabIds.toSet())
            prefs[Keys.TAB_CLOSE_TIMESTAMPS] = timestampMapAdapter.toJson(loadTimestamps(prefs[Keys.TAB_CLOSE_TIMESTAMPS]) - tabIds.toSet())
        }
    }

    private fun load(raw: String?): Map<String, String> {
        return raw?.let { runCatching { mapAdapter.fromJson(it) }.getOrNull() } ?: emptyMap()
    }

    private fun loadTimestamps(raw: String?): Map<String, Long> {
        return raw?.let { runCatching { timestampMapAdapter.fromJson(it) }.getOrNull() } ?: emptyMap()
    }
}
