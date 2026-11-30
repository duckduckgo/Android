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
package com.duckduckgo.duckchat.impl.nativeinput.footer.defaultmodel

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import com.duckduckgo.duckchat.impl.di.DuckChat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import logcat.LogPriority.WARN
import logcat.logcat
import java.io.IOException
import javax.inject.Inject

data class DefaultModelNudgeState(
    val nonDefaultPicks: Int,
    val shown: Boolean,
) {
    val isDue: Boolean
        get() = !shown && nonDefaultPicks >= PICKS_BEFORE_NUDGE

    private companion object {
        const val PICKS_BEFORE_NUDGE = 2
    }
}

class DefaultModelNudgeStore @Inject constructor(
    @DuckChat private val store: DataStore<Preferences>,
) {
    val state: Flow<DefaultModelNudgeState> = store.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .map { preferences ->
            DefaultModelNudgeState(
                nonDefaultPicks = preferences[DUCK_AI_DEFAULT_MODEL_NUDGE_PICKS] ?: 0,
                shown = preferences[DUCK_AI_DEFAULT_MODEL_NUDGE_SHOWN] ?: false,
            )
        }
        .distinctUntilChanged()

    suspend fun recordNonDefaultPick() {
        editIgnoringIoFailure { preferences ->
            preferences[DUCK_AI_DEFAULT_MODEL_NUDGE_PICKS] = (preferences[DUCK_AI_DEFAULT_MODEL_NUDGE_PICKS] ?: 0) + 1
        }
    }

    suspend fun markShown() {
        editIgnoringIoFailure { preferences -> preferences[DUCK_AI_DEFAULT_MODEL_NUDGE_SHOWN] = true }
    }

    private suspend fun editIgnoringIoFailure(transform: (MutablePreferences) -> Unit) {
        try {
            store.edit(transform)
        } catch (e: IOException) {
            logcat(WARN) { "Duck.ai default model nudge: write failed: ${e.message}" }
        }
    }

    private companion object {
        val DUCK_AI_DEFAULT_MODEL_NUDGE_PICKS = intPreferencesKey("DUCK_AI_DEFAULT_MODEL_NUDGE_PICKS")
        val DUCK_AI_DEFAULT_MODEL_NUDGE_SHOWN = booleanPreferencesKey("DUCK_AI_DEFAULT_MODEL_NUDGE_SHOWN")
    }
}
