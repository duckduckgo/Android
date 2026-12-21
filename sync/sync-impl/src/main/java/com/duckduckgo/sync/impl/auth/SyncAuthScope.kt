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

package com.duckduckgo.sync.impl.auth

import com.duckduckgo.autofill.api.IN_APP_AUTOFILL_AUTH_SCOPE_ID
import com.duckduckgo.autofill.api.PASSWORDS_AUTH_SCOPE_ID
import com.duckduckgo.deviceauth.api.AuthScope
import com.duckduckgo.deviceauth.api.AuthScopeConfigurationPlugin
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.EnrollText
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Request
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.VerifyText
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.sync.api.SYNC_AUTH_SCOPE_ID
import com.duckduckgo.sync.impl.R
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.binding
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

val SyncAuthScope = AuthScope(SYNC_AUTH_SCOPE_ID)

@ContributesIntoSet(AppScope::class, binding = binding<AuthScopeConfigurationPlugin>())
class SyncAuthScopeConfigurationPlugin @Inject constructor() : AuthScopeConfigurationPlugin {
    override val configuration = AuthScope.Configuration(
        scope = SyncAuthScope,
        trustedScopes = mapOf(
            AuthScope(PASSWORDS_AUTH_SCOPE_ID) to 15.seconds,
            AuthScope(IN_APP_AUTOFILL_AUTH_SCOPE_ID) to 15.seconds,
        ),
    )
}

val SyncAuthRequest = Request(
    verifyText = VerifyText(
        title = R.string.sync_biometric_prompt_title,
        message = R.string.sync_auth_text_for_access,
    ),
    enrollText = EnrollText(
        title = R.string.sync_simplified_settings_require_passcode_dialog_title,
        message = R.string.sync_simplified_settings_require_passcode_dialog_body,
        cta = R.string.sync_simplified_settings_require_passcode_dialog_primary_button,
    ),
)
