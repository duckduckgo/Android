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

package com.duckduckgo.networkprotection.internal.network

import android.content.SharedPreferences
import androidx.core.content.edit
import com.duckduckgo.data.store.api.SharedPreferencesProvider
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import javax.inject.Inject

/**
 * Internal-only settings for the client-side multihop proof of concept.
 * Multiprocess preferences, because the settings screen and adb receiver write them while the VPN process reads them.
 */
@SingleIn(AppScope::class)
class NetPInternalMultihopStore @Inject constructor(
    private val sharedPreferencesProvider: SharedPreferencesProvider,
) {
    private val preferences: SharedPreferences by lazy {
        sharedPreferencesProvider.getSharedPreferences(FILENAME, multiprocess = true, migrate = false)
    }

    private val availabilityUpdates = MutableSharedFlow<Unit>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    var isEnabled: Boolean
        get() = preferences.getBoolean(KEY_ENABLED, false)
        set(value) {
            preferences.edit(commit = true) { putBoolean(KEY_ENABLED, value) }
            availabilityUpdates.tryEmit(Unit)
        }

    /** null means the closest server other than the exit. */
    var entryServerName: String?
        get() = preferences.getString(KEY_ENTRY_SERVER, null)
        set(value) = preferences.edit(commit = true) {
            if (value.isNullOrBlank()) remove(KEY_ENTRY_SERVER) else putString(KEY_ENTRY_SERVER, value)
        }

    /** Epoch millis when multihop entered the fail-closed unavailable state, or null when available. */
    var unavailableSinceMillis: Long?
        get() = preferences.getLong(KEY_UNAVAILABLE_SINCE_MILLIS, -1L).takeIf { it >= 0L }
        set(value) {
            val previous = unavailableSinceMillis
            preferences.edit(commit = true) {
                if (value == null) remove(KEY_UNAVAILABLE_SINCE_MILLIS) else putLong(KEY_UNAVAILABLE_SINCE_MILLIS, value)
            }
            if ((previous == null) != (value == null)) {
                availabilityUpdates.tryEmit(Unit)
            }
        }

    fun availabilityUpdates(): Flow<Unit> = availabilityUpdates.asSharedFlow()

    companion object {
        private const val FILENAME = "com.duckduckgo.netp.internal.multihop.v1"
        private const val KEY_ENABLED = "KEY_ENABLED"
        private const val KEY_ENTRY_SERVER = "KEY_ENTRY_SERVER"
        private const val KEY_UNAVAILABLE_SINCE_MILLIS = "KEY_UNAVAILABLE_SINCE_MILLIS"
    }
}
