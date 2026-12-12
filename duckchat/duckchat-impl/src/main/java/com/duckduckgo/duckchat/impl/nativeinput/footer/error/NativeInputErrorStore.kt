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

package com.duckduckgo.duckchat.impl.nativeinput.footer.error

import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

/** An error for the native input footer. [key] names what raised it, so its owner can replace or clear it. */
data class NativeInputError(
    val key: String,
    val message: String,
    val lifetime: Lifetime,
) {
    enum class Lifetime {
        /** Something staged can't be sent. Applies until its owner clears it. */
        PERSISTENT,

        /** Something the user tried didn't work. Clears itself after [TEMPORARY_ERROR_DURATION]. */
        TEMPORARY,
    }
}

val TEMPORARY_ERROR_DURATION = 6.seconds

/** Where an error shows. The contextual sheet shares its tab's id with the address bar input but stages its own attachments. */
data class NativeInputErrorScope(
    val tabId: String,
    val contextual: Boolean,
)

/** The errors that apply to each tab, per [NativeInputErrorScope]. Only one shows at a time: the newest, and a replaced one returns once it's on top again. */
interface NativeInputErrorStore {
    /** The error to show in [scope], or null when none applies. */
    fun shown(scope: NativeInputErrorScope): Flow<NativeInputError?>

    /** Makes [error] the newest in [scope], replacing any earlier error with the same key. */
    fun show(scope: NativeInputErrorScope, error: NativeInputError)

    fun clear(scope: NativeInputErrorScope, key: String)
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class RealNativeInputErrorStore @Inject constructor(
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
) : NativeInputErrorStore {

    // Oldest first. A scope with no errors has no entry, so closed tabs leave nothing behind.
    private val errors = MutableStateFlow<Map<NativeInputErrorScope, List<NativeInputError>>>(emptyMap())
    private val expiries = mutableMapOf<Pair<NativeInputErrorScope, String>, Job>()

    override fun shown(scope: NativeInputErrorScope): Flow<NativeInputError?> =
        errors.map { it[scope]?.lastOrNull() }.distinctUntilChanged()

    override fun show(scope: NativeInputErrorScope, error: NativeInputError) {
        synchronized(expiries) {
            expiries.remove(scope to error.key)?.cancel()
            errors.update { all -> all + (scope to all[scope].orEmpty().filterNot { it.key == error.key } + error) }
            if (error.lifetime == NativeInputError.Lifetime.TEMPORARY) {
                expiries[scope to error.key] = appCoroutineScope.launch {
                    delay(TEMPORARY_ERROR_DURATION)
                    synchronized(expiries) {
                        // A replacement that raced this expiry owns the key now.
                        if (expiries[scope to error.key] == coroutineContext.job) {
                            expiries.remove(scope to error.key)
                            remove(scope, error.key)
                        }
                    }
                }
            }
        }
    }

    override fun clear(scope: NativeInputErrorScope, key: String) {
        synchronized(expiries) {
            expiries.remove(scope to key)?.cancel()
            remove(scope, key)
        }
    }

    private fun remove(scope: NativeInputErrorScope, key: String) {
        errors.update { all ->
            val remaining = all[scope].orEmpty().filterNot { it.key == key }
            if (remaining.isEmpty()) all - scope else all + (scope to remaining)
        }
    }
}
