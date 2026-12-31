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

package com.duckduckgo.deviceauth.api

import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Response
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * A part of the app that the user must verify device authentication to open, such as saved passwords. Authenticators,
 * configurations, and earlier verifications are keyed by scope. Two scopes with the same [id] are the same scope.
 */
data class AuthScope(val id: String) {
    /**
     * Rules for when an earlier verification lets [scope] skip a new prompt. Every age is counted from the moment of
     * the verification.
     *
     * A verification in [scope] itself is held while at least one authenticator of [scope] that obtained it is alive.
     * An authenticator obtains the verification when one of its calls returns [Response.Allowed.UserVerified] or
     * [Response.Allowed.VerificationReused], and stays alive until its owner scope ends, in the foreground or not. A
     * held verification is reused while it is younger than [maxAgeWhileHeld]. Otherwise it is reused while it is
     * younger than [maxAge], or than [maxAgeWhileHeld] if that is shorter.
     *
     * After the app goes to the background, a verification also expires once [maxAgeAfterBackground] has passed
     * since the first background.
     *
     * With a positive [maxAgeAfterRestart], a verification in [scope] is saved on the device and survives the app's
     * process being stopped. After a restart it is reused only while younger than both [maxAge] and
     * [maxAgeAfterRestart], and other scopes never reuse it. A device restart discards it. A device lock while the
     * app's process is not running goes unnoticed, so the saved verification can still be reused within that window.
     *
     * Locking the device discards every verification, and so does a prompt that ends without a verification.
     *
     * [trustedScopes] maps other scopes to the maximum age of their verifications that [scope] accepts. A
     * verification in one of these scopes is reused only if the app has not gone to the background since.
     *
     * [Duration.ZERO] turns off the matching reuse, and [Duration.INFINITE] removes the matching limit. The defaults
     * reuse a verification for 15 seconds, held or not, and never after the app goes to the background or restarts.
     *
     * @throws IllegalArgumentException if a duration is negative, or if [scope] is one of the [trustedScopes].
     */
    data class Configuration(
        val scope: AuthScope,
        val maxAge: Duration = DEFAULT_MAX_AGE,
        val maxAgeWhileHeld: Duration = maxAge,
        val maxAgeAfterBackground: Duration = Duration.ZERO,
        val maxAgeAfterRestart: Duration = Duration.ZERO,
        val trustedScopes: Map<AuthScope, Duration> = emptyMap(),
    ) {
        init {
            require(scope !in trustedScopes) { "A scope can't list itself in trustedScopes, use maxAge" }
            require(trustedScopes.values.none { it.isNegative() }) { "trustedScopes durations must be zero or positive" }
            require(!maxAge.isNegative()) { "maxAge must be zero or positive" }
            require(!maxAgeWhileHeld.isNegative()) { "maxAgeWhileHeld must be zero or positive" }
            require(!maxAgeAfterBackground.isNegative()) { "maxAgeAfterBackground must be zero or positive" }
            require(!maxAgeAfterRestart.isNegative()) { "maxAgeAfterRestart must be zero or positive" }
        }
    }
}

private val DEFAULT_MAX_AGE = 15.seconds
