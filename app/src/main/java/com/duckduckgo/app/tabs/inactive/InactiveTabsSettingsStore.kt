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

package com.duckduckgo.app.tabs.inactive

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/** How long a tab stays unused before it moves to Inactive Tabs. */
enum class MoveThreshold(val days: Int?, val pixelValue: String) {
    NEVER(null, "never"),
    DAYS_7(7, "7_days"),
    DAYS_14(14, "14_days"),
    DAYS_21(21, "21_days"),
}

/** How long a tab stays unused before it is closed automatically. */
enum class CloseThreshold(val days: Int?, val pixelValue: String) {
    NEVER(null, "never"),
    DAYS_50(50, "50_days"),
    DAYS_90(90, "90_days"),
}

interface InactiveTabsSettingsStore {
    val moveThreshold: Flow<MoveThreshold>
    val closeThreshold: Flow<CloseThreshold>
    val firstTimeTipShown: Flow<Boolean>
    val autoCloseCardDismissed: Flow<Boolean>
    val autoCloseReminderShown: Flow<Boolean>

    /** Setting [MoveThreshold.NEVER] also resets the close threshold to [CloseThreshold.NEVER]. */
    suspend fun setMoveThreshold(threshold: MoveThreshold)
    suspend fun setCloseThreshold(threshold: CloseThreshold)
    suspend fun setFirstTimeTipShown()
    suspend fun setAutoCloseCardDismissed()
    suspend fun setAutoCloseReminderShown()
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class InactiveTabsPrefsDataStore @Inject constructor(
    @InactiveTabsPrefs private val store: DataStore<Preferences>,
) : InactiveTabsSettingsStore {

    override val moveThreshold: Flow<MoveThreshold> = observe { preferences ->
        MoveThreshold.entries.firstOrNull { it.name == preferences[KEY_MOVE_THRESHOLD] } ?: MoveThreshold.DAYS_21
    }

    override val closeThreshold: Flow<CloseThreshold> = observe { preferences ->
        CloseThreshold.entries.firstOrNull { it.name == preferences[KEY_CLOSE_THRESHOLD] } ?: CloseThreshold.NEVER
    }

    override val firstTimeTipShown: Flow<Boolean> = observe { it[KEY_FIRST_TIME_TIP_SHOWN] ?: false }

    override val autoCloseCardDismissed: Flow<Boolean> = observe { it[KEY_AUTO_CLOSE_CARD_DISMISSED] ?: false }

    override val autoCloseReminderShown: Flow<Boolean> = observe { it[KEY_AUTO_CLOSE_REMINDER_SHOWN] ?: false }

    override suspend fun setMoveThreshold(threshold: MoveThreshold) {
        store.edit { preferences ->
            preferences[KEY_MOVE_THRESHOLD] = threshold.name
            if (threshold == MoveThreshold.NEVER) preferences[KEY_CLOSE_THRESHOLD] = CloseThreshold.NEVER.name
        }
    }

    override suspend fun setCloseThreshold(threshold: CloseThreshold) {
        store.edit { it[KEY_CLOSE_THRESHOLD] = threshold.name }
    }

    override suspend fun setFirstTimeTipShown() {
        store.edit { it[KEY_FIRST_TIME_TIP_SHOWN] = true }
    }

    override suspend fun setAutoCloseCardDismissed() {
        store.edit { it[KEY_AUTO_CLOSE_CARD_DISMISSED] = true }
    }

    override suspend fun setAutoCloseReminderShown() {
        store.edit { it[KEY_AUTO_CLOSE_REMINDER_SHOWN] = true }
    }

    private fun <T> observe(read: (Preferences) -> T): Flow<T> = store.data.map { read(it) }.distinctUntilChanged()

    private companion object {
        val KEY_MOVE_THRESHOLD = stringPreferencesKey("move_threshold")
        val KEY_CLOSE_THRESHOLD = stringPreferencesKey("close_threshold")
        val KEY_FIRST_TIME_TIP_SHOWN = booleanPreferencesKey("first_time_tip_shown")
        val KEY_AUTO_CLOSE_CARD_DISMISSED = booleanPreferencesKey("auto_close_card_dismissed")
        val KEY_AUTO_CLOSE_REMINDER_SHOWN = booleanPreferencesKey("auto_close_reminder_shown")
    }
}
