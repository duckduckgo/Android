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

package com.duckduckgo.subscriptions.impl.failedpayment

import android.content.SharedPreferences
import androidx.core.content.edit
import com.duckduckgo.data.store.api.SharedPreferencesProvider
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.SingleIn
import java.time.LocalDate
import javax.inject.Inject

@SingleIn(AppScope::class)
class FailedPaymentMessageStore @Inject constructor(
    private val sharedPreferencesProvider: SharedPreferencesProvider,
) {
    private val preferences: SharedPreferences by lazy {
        sharedPreferencesProvider.getSharedPreferences(FILENAME)
    }

    var firstSeenDay: LocalDate?
        get() = getLongOrNull(KEY_FIRST_SEEN_EPOCH_DAY)?.let { epochDay -> LocalDate.ofEpochDay(epochDay) }
        set(value) = putLongOrRemove(key = KEY_FIRST_SEEN_EPOCH_DAY, value = value?.toEpochDay())

    var lastRequestTimeMillis: Long?
        get() = getLongOrNull(KEY_LAST_REQUEST_TIME_MILLIS)
        set(value) = putLongOrRemove(key = KEY_LAST_REQUEST_TIME_MILLIS, value = value)

    var lastSyncTimeMillis: Long?
        get() = getLongOrNull(KEY_LAST_SYNC_TIME_MILLIS)
        set(value) = putLongOrRemove(key = KEY_LAST_SYNC_TIME_MILLIS, value = value)

    fun clear() {
        preferences.edit { clear() }
    }

    private fun getLongOrNull(key: String): Long? {
        return if (preferences.contains(key)) preferences.getLong(key, 0L) else null
    }

    private fun putLongOrRemove(key: String, value: Long?) {
        preferences.edit {
            if (value != null) {
                putLong(key, value)
            } else {
                remove(key)
            }
        }
    }

    private companion object {
        const val FILENAME = "com.duckduckgo.subscriptions.failed.payment.message"
        const val KEY_FIRST_SEEN_EPOCH_DAY = "KEY_FIRST_SEEN_EPOCH_DAY"
        const val KEY_LAST_REQUEST_TIME_MILLIS = "KEY_LAST_REQUEST_TIME_MILLIS"
        const val KEY_LAST_SYNC_TIME_MILLIS = "KEY_LAST_SYNC_TIME_MILLIS"
    }
}
