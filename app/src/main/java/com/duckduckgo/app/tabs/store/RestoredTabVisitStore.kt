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

package com.duckduckgo.app.tabs.store

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesBinding
import kotlinx.coroutines.flow.firstOrNull
import java.time.LocalDateTime
import java.time.format.DateTimeParseException
import javax.inject.Inject

interface RestoredTabVisitStore {
    suspend fun visits(): Map<String, RestoredTabVisit>
    suspend fun update(transform: (Map<String, RestoredTabVisit>) -> Map<String, RestoredTabVisit>)
}

data class RestoredTabVisit(
    val lastVisitedAt: LocalDateTime?,
    val restoredAt: LocalDateTime,
    val priorRestoreAt: LocalDateTime?,
) {
    fun matches(activityTime: LocalDateTime?): Boolean =
        activityTime != null && (activityTime == restoredAt || activityTime == priorRestoreAt)
}

private val Context.restoredTabVisitDataStore by preferencesDataStore(name = "restored_tab_visits")

@ContributesBinding(AppScope::class)
class RealRestoredTabVisitStore @Inject constructor(
    private val context: Context,
) : RestoredTabVisitStore {

    override suspend fun visits(): Map<String, RestoredTabVisit> {
        val preferences = context.restoredTabVisitDataStore.data.firstOrNull() ?: return emptyMap()
        return preferences.decodeVisits()
    }

    override suspend fun update(transform: (Map<String, RestoredTabVisit>) -> Map<String, RestoredTabVisit>) {
        context.restoredTabVisitDataStore.edit { preferences ->
            val visits = transform(preferences.decodeVisits())
            preferences.clear()
            visits.forEach { (tabId, visit) ->
                preferences[stringPreferencesKey(tabId)] = listOf(visit.restoredAt, visit.priorRestoreAt, visit.lastVisitedAt)
                    .joinToString("|") { it?.toString().orEmpty() }
            }
        }
    }

    private fun Preferences.decodeVisits(): Map<String, RestoredTabVisit> {
        return asMap().mapNotNull { (key, value) ->
            val fields = (value as? String)?.split('|', limit = 3) ?: return@mapNotNull null
            if (fields.size != 3) return@mapNotNull null
            try {
                key.name to RestoredTabVisit(
                    restoredAt = LocalDateTime.parse(fields[0]),
                    priorRestoreAt = fields[1].takeIf(String::isNotEmpty)?.let(LocalDateTime::parse),
                    lastVisitedAt = fields[2].takeIf(String::isNotEmpty)?.let(LocalDateTime::parse),
                )
            } catch (_: DateTimeParseException) {
                null
            }
        }.toMap()
    }
}
