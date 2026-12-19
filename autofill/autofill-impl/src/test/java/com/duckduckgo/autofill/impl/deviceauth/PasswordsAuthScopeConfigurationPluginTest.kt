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

package com.duckduckgo.autofill.impl.deviceauth

import com.duckduckgo.autofill.api.IN_APP_AUTOFILL_AUTH_SCOPE_ID
import com.duckduckgo.autofill.api.PASSWORDS_AUTH_SCOPE_ID
import com.duckduckgo.deviceauth.api.AuthScope
import com.duckduckgo.sync.api.SYNC_AUTH_SCOPE_ID
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class PasswordsAuthScopeConfigurationPluginTest {
    @Test
    fun `passwords reuses its own, Sync and in-app autofill verifications for 15 seconds and never after background or restart`() {
        val expected = AuthScope.Configuration(
            scope = AuthScope(PASSWORDS_AUTH_SCOPE_ID),
            trustedScopes = mapOf(AuthScope(SYNC_AUTH_SCOPE_ID) to 15.seconds, AuthScope(IN_APP_AUTOFILL_AUTH_SCOPE_ID) to 15.seconds),
            maxAge = 15.seconds,
            maxAgeWhileHeld = 15.seconds,
            maxAgeAfterBackground = Duration.ZERO,
            maxAgeAfterRestart = Duration.ZERO,
        )

        assertEquals(expected, PasswordsAuthScopeConfigurationPlugin().configuration)
    }

    @Test
    fun `in-app autofill reuses its own, Passwords and Sync verifications for 15 seconds and never after background or restart`() {
        val expected = AuthScope.Configuration(
            scope = AuthScope(IN_APP_AUTOFILL_AUTH_SCOPE_ID),
            trustedScopes = mapOf(AuthScope(PASSWORDS_AUTH_SCOPE_ID) to 15.seconds, AuthScope(SYNC_AUTH_SCOPE_ID) to 15.seconds),
            maxAge = 15.seconds,
            maxAgeWhileHeld = 15.seconds,
            maxAgeAfterBackground = Duration.ZERO,
            maxAgeAfterRestart = Duration.ZERO,
        )

        assertEquals(expected, InAppAutofillAuthScopeConfigurationPlugin().configuration)
    }

    @Test
    fun `external autofill trusts no other scope`() {
        val expected = AuthScope.Configuration(
            scope = AuthScope("external-autofill"),
            trustedScopes = emptyMap(),
            maxAge = 3.minutes,
            maxAgeAfterBackground = 3.minutes,
            maxAgeAfterRestart = 3.minutes,
        )

        assertEquals(expected, ExternalAutofillAuthScopeConfigurationPlugin().configuration)
    }
}
