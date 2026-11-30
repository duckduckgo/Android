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
import androidx.lifecycle.LifecycleOwner
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.lifecycle.MainProcessLifecycleObserver
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.browsermode.api.BrowserModeDataProvider
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.duckchat.impl.contextual.ContextualEntryPromptStore
import com.duckduckgo.duckchat.impl.di.DuckChat
import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import logcat.LogPriority.WARN
import logcat.logcat
import javax.inject.Inject

interface DuckChatContextualDataStore {
    suspend fun persistTabChatUrl(tabId: String, url: String)
    suspend fun getTabChatUrl(tabId: String): String?
    suspend fun persistTabClosedTimestamp(tabId: String, timestampMs: Long)
    suspend fun getTabClosedTimestamp(tabId: String): Long?
    fun clearTabChatUrl(tabId: String)
    suspend fun clearTabState(tabIds: Collection<String>)

    /** Returns once the entries are removed from disk. */
    suspend fun clearAll()
}

@ContributesBinding(AppScope::class, binding = binding<DuckChatContextualDataStore>())
@ContributesIntoSet(AppScope::class, binding = binding<MainProcessLifecycleObserver>())
@SingleIn(AppScope::class)
class RealDuckChatContextualDataStore @Inject constructor(
    @DuckChat private val store: DataStore<Preferences>,
    @AppCoroutineScope private val coroutineScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
    moshi: Moshi,
    private val contextualEntryPromptStore: ContextualEntryPromptStore,
    private val tabRepositoryProvider: Lazy<BrowserModeDataProvider<TabRepository>>,
) : DuckChatContextualDataStore, MainProcessLifecycleObserver {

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
                if (!tabExists(tabId)) return@edit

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
                if (!tabExists(tabId)) return@edit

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

    override suspend fun clearTabState(tabIds: Collection<String>) {
        if (tabIds.isEmpty()) return

        tabIds.forEach(contextualEntryPromptStore::clear)
        withContext(dispatchers.io()) {
            store.edit { prefs ->
                val urls = load(prefs[Keys.TAB_CHAT_URLS])
                val remainingUrls = urls - tabIds
                if (remainingUrls != urls) {
                    prefs[Keys.TAB_CHAT_URLS] = mapAdapter.toJson(remainingUrls)
                }

                val timestamps = loadTimestamps(prefs[Keys.TAB_CLOSE_TIMESTAMPS])
                val remainingTimestamps = timestamps - tabIds
                if (remainingTimestamps != timestamps) {
                    prefs[Keys.TAB_CLOSE_TIMESTAMPS] = timestampMapAdapter.toJson(remainingTimestamps)
                }
            }
        }
    }

    override fun onCreate(owner: LifecycleOwner) {
        coroutineScope.launch(dispatchers.io()) {
            try {
                val prefs = store.data.firstOrNull() ?: return@launch
                val storedTabIds = load(prefs[Keys.TAB_CHAT_URLS]).keys + loadTimestamps(prefs[Keys.TAB_CLOSE_TIMESTAMPS]).keys
                clearTabState(storedTabIds.filterNot { tabExists(it) })
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                logcat(WARN) { "Could not remove orphaned contextual chat state" }
            }
        }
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

    // Writes check inside the DataStore edit so a delayed callback cannot race past cleanup for a deleted tab.
    private suspend fun tabExists(tabId: String): Boolean {
        val repositories = tabRepositoryProvider.value
        return BrowserMode.entries.any { repositories.forMode(it).getTab(tabId) != null }
    }

    private fun load(raw: String?): Map<String, String> {
        return raw?.let { runCatching { mapAdapter.fromJson(it) }.getOrNull() } ?: emptyMap()
    }

    private fun loadTimestamps(raw: String?): Map<String, Long> {
        return raw?.let { runCatching { timestampMapAdapter.fromJson(it) }.getOrNull() } ?: emptyMap()
    }
}
