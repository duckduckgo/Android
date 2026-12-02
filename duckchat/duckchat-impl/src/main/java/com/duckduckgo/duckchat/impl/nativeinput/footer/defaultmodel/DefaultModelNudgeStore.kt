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
import androidx.datastore.preferences.core.stringPreferencesKey
import com.duckduckgo.duckchat.impl.di.DuckChat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import logcat.LogPriority.WARN
import logcat.logcat
import java.io.IOException
import javax.inject.Inject

/**
 * [streakChats] counts consecutive sent chats on [streakModelId]. The nudge is due when a new chat picks that model
 * again: after one such chat the first time, after two once a nudge has been shown.
 */
data class DefaultModelNudgeState(
    val streakModelId: String? = null,
    val streakChats: Int = 0,
    val nudgesShown: Int = 0,
    val dismissals: Int = 0,
    val settingsOpened: Boolean = false,
) {
    val isRetired: Boolean
        get() = settingsOpened || dismissals >= DISMISSALS_BEFORE_RETIRING

    fun isDueFor(modelId: String?): Boolean {
        if (isRetired || modelId == null || modelId != streakModelId) return false
        val chatsNeeded = if (nudgesShown == 0) FIRST_NUDGE_CHATS else RECURRING_NUDGE_CHATS
        return streakChats >= chatsNeeded
    }

    private companion object {
        const val FIRST_NUDGE_CHATS = 1
        const val RECURRING_NUDGE_CHATS = 2
        const val DISMISSALS_BEFORE_RETIRING = 2
    }
}

class DefaultModelNudgeStore @Inject constructor(
    @DuckChat private val store: DataStore<Preferences>,
) {
    val state: Flow<DefaultModelNudgeState> = store.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .map { preferences ->
            DefaultModelNudgeState(
                streakModelId = preferences[STREAK_MODEL],
                streakChats = preferences[STREAK_CHATS] ?: 0,
                nudgesShown = preferences[NUDGES_SHOWN] ?: 0,
                dismissals = preferences[DISMISSALS] ?: 0,
                settingsOpened = preferences[SETTINGS_OPENED] ?: false,
            )
        }
        .distinctUntilChanged()

    /** A chat was sent on [nonDefaultModelId], or on the default model when null, which ends the streak. */
    suspend fun recordSentChat(nonDefaultModelId: String?) {
        editIgnoringIoFailure { preferences ->
            when {
                nonDefaultModelId == null -> preferences.resetStreak()
                preferences[STREAK_MODEL] == nonDefaultModelId -> preferences[STREAK_CHATS] = (preferences[STREAK_CHATS] ?: 0) + 1
                else -> {
                    preferences[STREAK_MODEL] = nonDefaultModelId
                    preferences[STREAK_CHATS] = 1
                }
            }
        }
    }

    suspend fun recordNudgeShown() {
        editIgnoringIoFailure { preferences ->
            preferences[NUDGES_SHOWN] = (preferences[NUDGES_SHOWN] ?: 0) + 1
            preferences.resetStreak()
        }
    }

    suspend fun recordDismissal() {
        editIgnoringIoFailure { preferences -> preferences[DISMISSALS] = (preferences[DISMISSALS] ?: 0) + 1 }
    }

    suspend fun recordSettingsOpened() {
        editIgnoringIoFailure { preferences -> preferences[SETTINGS_OPENED] = true }
    }

    private fun MutablePreferences.resetStreak() {
        remove(STREAK_MODEL)
        this[STREAK_CHATS] = 0
    }

    private suspend fun editIgnoringIoFailure(transform: (MutablePreferences) -> Unit) {
        try {
            store.edit(transform)
        } catch (e: IOException) {
            logcat(WARN) { "Duck.ai default model nudge: write failed: ${e.message}" }
        }
    }

    private companion object {
        val STREAK_MODEL = stringPreferencesKey("DUCK_AI_DEFAULT_MODEL_NUDGE_STREAK_MODEL")
        val STREAK_CHATS = intPreferencesKey("DUCK_AI_DEFAULT_MODEL_NUDGE_STREAK_CHATS")
        val NUDGES_SHOWN = intPreferencesKey("DUCK_AI_DEFAULT_MODEL_NUDGE_NUDGES_SHOWN")
        val DISMISSALS = intPreferencesKey("DUCK_AI_DEFAULT_MODEL_NUDGE_DISMISSALS")
        val SETTINGS_OPENED = booleanPreferencesKey("DUCK_AI_DEFAULT_MODEL_NUDGE_SETTINGS_OPENED")
    }
}
