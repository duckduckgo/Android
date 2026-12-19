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

package com.duckduckgo.deviceauth.impl

import android.content.SharedPreferences
import androidx.core.content.edit
import com.duckduckgo.deviceauth.api.AuthScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlin.time.Duration
import kotlin.time.Duration.Companion.nanoseconds

/**
 * Runs every read, write and delete on [serialDispatcher], in the order they were requested.
 */
internal class SavedVerifications(
    preferences: Lazy<SharedPreferences>,
    private val coroutineScope: CoroutineScope,
    private val serialDispatcher: CoroutineDispatcher,
) {
    private val preferences by preferences

    fun read(onRead: (Map<AuthScope, Duration>) -> Unit): Job = coroutineScope.async(serialDispatcher) {
        val saved = preferences.all.entries
            .mapNotNull { (scopeId, sinceBoot) -> (sinceBoot as? Long)?.let { AuthScope(scopeId) to it.nanoseconds } }
            .toMap()
        onRead(saved)
    }

    fun write(scope: AuthScope, verifiedSinceBoot: Duration) {
        coroutineScope.launch(serialDispatcher) { preferences.edit { putLong(scope.id, verifiedSinceBoot.inWholeNanoseconds) } }
    }

    fun delete(scope: AuthScope) {
        coroutineScope.launch(serialDispatcher) {
            if (preferences.contains(scope.id)) preferences.edit { remove(scope.id) }
        }
    }

    companion object {
        const val FILE_NAME = "com.duckduckgo.deviceauth.verifications"
    }
}
