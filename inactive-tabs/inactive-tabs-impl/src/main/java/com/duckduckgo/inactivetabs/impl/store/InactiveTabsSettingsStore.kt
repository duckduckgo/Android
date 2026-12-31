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

package com.duckduckgo.inactivetabs.impl.store

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.inactivetabs.impl.InactiveTabsCloseThreshold
import com.duckduckgo.inactivetabs.impl.InactiveTabsThreshold
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.update
import java.io.IOException
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

interface InactiveTabsSettingsStore {
    val threshold: Flow<InactiveTabsThreshold>

    val thresholdSnapshots: Flow<InactiveTabsThresholdSnapshot>

    val writeRevision: Int

    val closeThreshold: Flow<InactiveTabsCloseThreshold>

    val isFirstTimeTipShown: Flow<Boolean>

    /** True from the moment a value is set until it is stored or has failed. After that, a new collection of the flows above has the result. */
    val hasPendingWrites: Flow<Boolean>

    /** [InactiveTabsThreshold.NEVER] also resets [closeThreshold], because there are no inactive tabs left to close. */
    suspend fun setThreshold(threshold: InactiveTabsThreshold)

    /** Does nothing while [threshold] is [InactiveTabsThreshold.NEVER], so a late choice can't undo its reset. */
    suspend fun setCloseThreshold(closeThreshold: InactiveTabsCloseThreshold)

    suspend fun setFirstTimeTipShown()
}

data class InactiveTabsThresholdSnapshot(
    val threshold: InactiveTabsThreshold,
    val writeRevision: Int,
)

@OptIn(ExperimentalCoroutinesApi::class)
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class RealInactiveTabsSettingsStore @Inject constructor(
    @InactiveTabsPreferences private val store: DataStore<Preferences>,
) : InactiveTabsSettingsStore {

    private val pendingWrites = MutableStateFlow(0)
    private val finishedWrites = MutableStateFlow(0)

    // Selecting and adding tabs waits for the threshold, so an unreadable file must not fail them.
    // A failed read ends DataStore's flow, and the app collects it only once, so it is read again later and right after each write.
    private val preferenceSnapshots = finishedWrites.flatMapLatest { revision ->
        store.data.retryWhen { error, attempt ->
            if (error !is IOException) return@retryWhen false
            emit(emptyPreferences())
            delay(minOf(attempt + 1, MAX_RETRY_DELAY_SECONDS).seconds)
            true
        }.map { preferences -> revision to preferences }
    }

    private val preferences: Flow<Preferences> = preferenceSnapshots.map { (_, preferences) -> preferences }

    override val writeRevision: Int
        get() = finishedWrites.value

    override val thresholdSnapshots: Flow<InactiveTabsThresholdSnapshot> = preferenceSnapshots
        .map { (revision, preferences) ->
            val threshold = InactiveTabsThreshold.entries.find { it.name == preferences[KEY_THRESHOLD] } ?: InactiveTabsThreshold.DEFAULT
            InactiveTabsThresholdSnapshot(threshold, revision)
        }
        .distinctUntilChanged()

    override val threshold: Flow<InactiveTabsThreshold> = thresholdSnapshots
        .map { it.threshold }
        .distinctUntilChanged()

    override val closeThreshold: Flow<InactiveTabsCloseThreshold> = preferences
        .map { prefs -> InactiveTabsCloseThreshold.entries.find { it.name == prefs[KEY_CLOSE_THRESHOLD] } ?: InactiveTabsCloseThreshold.DEFAULT }
        .distinctUntilChanged()

    override val isFirstTimeTipShown: Flow<Boolean> = preferences
        .map { it[KEY_FIRST_TIME_TIP_SHOWN] ?: false }
        .distinctUntilChanged()

    override val hasPendingWrites: Flow<Boolean> = pendingWrites.map { it > 0 }.distinctUntilChanged()

    override suspend fun setThreshold(threshold: InactiveTabsThreshold) {
        write {
            it[KEY_THRESHOLD] = threshold.name
            if (threshold == InactiveTabsThreshold.NEVER) it.remove(KEY_CLOSE_THRESHOLD)
        }
    }

    override suspend fun setCloseThreshold(closeThreshold: InactiveTabsCloseThreshold) {
        write {
            if (it[KEY_THRESHOLD] != InactiveTabsThreshold.NEVER.name) it[KEY_CLOSE_THRESHOLD] = closeThreshold.name
        }
    }

    override suspend fun setFirstTimeTipShown() {
        write { it[KEY_FIRST_TIME_TIP_SHOWN] = true }
    }

    private suspend fun write(change: (MutablePreferences) -> Unit) {
        pendingWrites.update { it + 1 }
        try {
            store.edit { change(it) }
            finishedWrites.update { it + 1 }
        } finally {
            pendingWrites.update { it - 1 }
        }
    }

    private companion object {
        const val MAX_RETRY_DELAY_SECONDS = 60L

        val KEY_THRESHOLD = stringPreferencesKey("THRESHOLD")
        val KEY_CLOSE_THRESHOLD = stringPreferencesKey("CLOSE_THRESHOLD")
        val KEY_FIRST_TIME_TIP_SHOWN = booleanPreferencesKey("FIRST_TIME_TIP_SHOWN")
    }
}
