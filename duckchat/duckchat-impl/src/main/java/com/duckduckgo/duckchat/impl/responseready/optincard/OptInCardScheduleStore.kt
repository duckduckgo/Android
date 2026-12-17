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

package com.duckduckgo.duckchat.impl.responseready.optincard

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import com.duckduckgo.duckchat.impl.di.DuckChat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import logcat.LogPriority.WARN
import logcat.logcat
import java.io.IOException
import javax.inject.Inject

class OptInCardScheduleStore @Inject constructor(
    @DuckChat private val store: DataStore<Preferences>,
) {
    val schedule: Flow<OptInCardSchedule> = store.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .map { it.toSchedule() }

    /** Replaces the stored schedule with [transform] of it, in one atomic edit. A failed write is logged and dropped. */
    suspend fun update(transform: (OptInCardSchedule) -> OptInCardSchedule) {
        try {
            store.edit { preferences ->
                val next = transform(preferences.toSchedule())
                preferences[SHOWN_COUNT] = next.shownCount
                preferences[COOLDOWN_STARTED_AT] = next.cooldownStartedAt
                preferences[LONG_RESPONSES_SINCE_COOLDOWN] = next.longResponsesSinceCooldown
            }
        } catch (e: IOException) {
            logcat(WARN) { "Duck.ai opt-in card: schedule write failed: ${e.message}" }
        }
    }

    private fun Preferences.toSchedule() = OptInCardSchedule(
        shownCount = this[SHOWN_COUNT] ?: 0,
        cooldownStartedAt = this[COOLDOWN_STARTED_AT] ?: 0,
        longResponsesSinceCooldown = this[LONG_RESPONSES_SINCE_COOLDOWN] ?: 0,
    )

    private companion object {
        val SHOWN_COUNT = intPreferencesKey("DUCK_AI_OPT_IN_CARD_SHOWN_COUNT")
        val COOLDOWN_STARTED_AT = longPreferencesKey("DUCK_AI_OPT_IN_CARD_COOLDOWN_STARTED_AT")
        val LONG_RESPONSES_SINCE_COOLDOWN = intPreferencesKey("DUCK_AI_OPT_IN_CARD_LONG_RESPONSES_SINCE_COOLDOWN")
    }
}
