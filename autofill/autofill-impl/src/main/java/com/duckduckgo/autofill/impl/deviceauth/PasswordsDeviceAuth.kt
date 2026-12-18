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
import com.duckduckgo.autofill.impl.R
import com.duckduckgo.deviceauth.api.AuthScope
import com.duckduckgo.deviceauth.api.AuthScopeConfigurationPlugin
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Request
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.VerifyText
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.sync.api.SYNC_AUTH_SCOPE_ID
import dev.zacsweers.metro.ContributesIntoSet
import javax.inject.Inject
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

internal val PASSWORDS_AUTH_SCOPE = AuthScope(PASSWORDS_AUTH_SCOPE_ID)
internal val IN_APP_AUTOFILL_AUTH_SCOPE = AuthScope(IN_APP_AUTOFILL_AUTH_SCOPE_ID)
internal val EXTERNAL_AUTOFILL_AUTH_SCOPE = AuthScope("external-autofill")
private val SYNC_AUTH_SCOPE = AuthScope(SYNC_AUTH_SCOPE_ID)

val PASSWORDS_ACCESS_REQUEST = Request(VerifyText(title = R.string.biometric_prompt_title, message = R.string.autofill_auth_text_for_access))

val DELETE_ALL_PASSWORDS_REQUEST = Request(
    VerifyText(title = R.string.autofill_title_text_for_delete_all, message = R.string.autofill_auth_text_for_delete_all),
)

@ContributesIntoSet(AppScope::class)
class PasswordsAuthScopeConfigurationPlugin @Inject constructor() : AuthScopeConfigurationPlugin {
    override val configuration = AuthScope.Configuration(
        scope = PASSWORDS_AUTH_SCOPE,
        trustedScopes = mapOf(SYNC_AUTH_SCOPE to 15.seconds, IN_APP_AUTOFILL_AUTH_SCOPE to 15.seconds),
    )
}

@ContributesIntoSet(AppScope::class)
class InAppAutofillAuthScopeConfigurationPlugin @Inject constructor() : AuthScopeConfigurationPlugin {
    override val configuration = AuthScope.Configuration(
        scope = IN_APP_AUTOFILL_AUTH_SCOPE,
        trustedScopes = mapOf(PASSWORDS_AUTH_SCOPE to 15.seconds, SYNC_AUTH_SCOPE to 15.seconds),
    )
}

@ContributesIntoSet(AppScope::class)
class ExternalAutofillAuthScopeConfigurationPlugin @Inject constructor() : AuthScopeConfigurationPlugin {
    override val configuration = AuthScope.Configuration(
        scope = EXTERNAL_AUTOFILL_AUTH_SCOPE,
        maxAge = 3.minutes,
        maxAgeAfterBackground = 3.minutes,
        maxAgeAfterRestart = 3.minutes,
    )
}
