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

package com.duckduckgo.settings.impl.promo

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.settings.api.promo.SettingsPromoId
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import kotlinx.coroutines.flow.firstOrNull
import javax.inject.Inject
import javax.inject.Qualifier

enum class EndReason { ACTED_ON, DISMISSED, EXPIRED, INELIGIBLE }

sealed interface PromoRecord {
    data object NotStarted : PromoRecord

    data class Live(
        val startedAtMillis: Long,
        val impressions: Int,
        val menuButtonDotCleared: Boolean,
        val settingsDotCleared: Boolean,
    ) : PromoRecord

    data class Ended(val reason: EndReason, val endedAtMillis: Long) : PromoRecord
}

/** Persists one [PromoRecord] per promo. It is deliberately not cleared by the Fire Button. */
class SettingsPromoStore @Inject constructor(
    @SettingsPromoDataStore private val dataStore: DataStore<Preferences>,
) {

    suspend fun records(): Map<SettingsPromoId, PromoRecord> {
        val preferences = dataStore.data.firstOrNull() ?: emptyPreferences()
        return SettingsPromoId.entries.associateWith { Keys(it).read(preferences) }
    }

    suspend fun write(id: SettingsPromoId, record: PromoRecord) {
        dataStore.edit { Keys(id).write(it, record) }
    }

    suspend fun clear() {
        dataStore.edit { it.clear() }
    }

    private class Keys(id: SettingsPromoId) {
        private val startedAt = longPreferencesKey("${id.wireValue}.started_at")
        private val impressions = intPreferencesKey("${id.wireValue}.impressions")
        private val menuButtonDotCleared = booleanPreferencesKey("${id.wireValue}.menu_button_dot_cleared")
        private val settingsDotCleared = booleanPreferencesKey("${id.wireValue}.settings_dot_cleared")
        private val endReason = stringPreferencesKey("${id.wireValue}.end_reason")
        private val endedAt = longPreferencesKey("${id.wireValue}.ended_at")

        fun read(preferences: Preferences): PromoRecord {
            val reason = EndReason.entries.firstOrNull { it.name == preferences[endReason] }
            val endedAtMillis = preferences[endedAt]
            if (reason != null && endedAtMillis != null) return PromoRecord.Ended(reason, endedAtMillis)

            val startedAtMillis = preferences[startedAt] ?: return PromoRecord.NotStarted
            return PromoRecord.Live(
                startedAtMillis = startedAtMillis,
                impressions = preferences[impressions] ?: 0,
                menuButtonDotCleared = preferences[menuButtonDotCleared] ?: false,
                settingsDotCleared = preferences[settingsDotCleared] ?: false,
            )
        }

        fun write(preferences: MutablePreferences, record: PromoRecord) {
            listOf(startedAt, impressions, menuButtonDotCleared, settingsDotCleared, endReason, endedAt).forEach { preferences.remove(it) }
            when (record) {
                PromoRecord.NotStarted -> Unit
                is PromoRecord.Live -> {
                    preferences[startedAt] = record.startedAtMillis
                    preferences[impressions] = record.impressions
                    preferences[menuButtonDotCleared] = record.menuButtonDotCleared
                    preferences[settingsDotCleared] = record.settingsDotCleared
                }
                is PromoRecord.Ended -> {
                    preferences[endReason] = record.reason.name
                    preferences[endedAt] = record.endedAtMillis
                }
            }
        }
    }
}

@ContributesTo(AppScope::class)
@BindingContainer
object SettingsPromoDataStoreModule {
    private val Context.settingsPromoDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings_promo")

    @Provides
    @SettingsPromoDataStore
    fun provideSettingsPromoDataStore(context: Context): DataStore<Preferences> = context.settingsPromoDataStore
}

@Qualifier
annotation class SettingsPromoDataStore
