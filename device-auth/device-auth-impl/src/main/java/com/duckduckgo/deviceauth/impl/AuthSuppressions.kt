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

import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Suppression
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.selects.select
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration
import kotlin.time.TimeSource

/** The suppressions of every authenticator. Each suppression belongs to one owner, and [endAll] ends all of them. */
internal class AuthSuppressions(private val timeSource: TimeSource.WithComparableMarks) {
    private val active = MutableStateFlow<Set<Token>>(emptySet())

    fun start(owner: Any, maxDuration: Duration): Suppression {
        return Token(owner, timeSource.markNow() + maxDuration).also { token -> active.update { it + token } }
    }

    fun endAll() {
        active.value = emptySet()
    }

    /** Returns null, after canceling [block], if a suppression of [owner] is or becomes active before [block] completes. */
    suspend fun <T : Any> unlessSuppressed(owner: Any, block: suspend () -> T): T? {
        // Expiry is checked when a call starts, against the clock that keeps counting while the device sleeps.
        active.update { tokens -> tokens.filterTo(mutableSetOf()) { !it.expiresAt.hasPassedNow() } }
        if (active.value.any { it.owner === owner }) return null
        return coroutineScope {
            val work = async { block() }
            val suppression = async { active.first { tokens -> tokens.any { it.owner === owner } } }
            select {
                work.onAwait { it }
                suppression.onAwait { null }
            }.also {
                work.cancel()
                suppression.cancel()
            }
        }
    }

    private inner class Token(val owner: Any, val expiresAt: ComparableTimeMark) : Suppression {
        override fun end() {
            active.update { it - this }
        }
    }
}
