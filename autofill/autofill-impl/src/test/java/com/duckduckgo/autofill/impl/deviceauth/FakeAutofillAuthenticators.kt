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

import com.duckduckgo.deviceauth.api.AuthScope
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Response
import com.duckduckgo.deviceauth.test.FakeDeviceAuthenticator
import com.duckduckgo.deviceauth.test.FakeDeviceSecurity
import kotlinx.coroutines.CoroutineScope

class FakeAutofillAuthenticators : AutofillAuthenticators {
    private val deviceSecurity = FakeDeviceSecurity()

    var response: Response = Response.Allowed.UserVerified

    var holdResponses: Boolean = false

    val passwordsAuthenticators: List<FakeDeviceAuthenticator>
        get() = deviceSecurity.authenticators.filter { it.authScope == PASSWORDS_AUTH_SCOPE }

    val inAppAutofillAuthenticators: List<FakeDeviceAuthenticator>
        get() = deviceSecurity.authenticators.filter { it.authScope == IN_APP_AUTOFILL_AUTH_SCOPE }

    override fun newPasswordsAuthenticator(ownerScope: CoroutineScope): FakeDeviceAuthenticator = newAuthenticator(PASSWORDS_AUTH_SCOPE, ownerScope)

    override fun newInAppAutofillAuthenticator(ownerScope: CoroutineScope): FakeDeviceAuthenticator =
        newAuthenticator(IN_APP_AUTOFILL_AUTH_SCOPE, ownerScope)

    override fun newProviderAuthenticator(ownerScope: CoroutineScope): FakeDeviceAuthenticator =
        newAuthenticator(EXTERNAL_AUTOFILL_AUTH_SCOPE, ownerScope)

    private fun newAuthenticator(scope: AuthScope, ownerScope: CoroutineScope): FakeDeviceAuthenticator =
        deviceSecurity.newAuthenticator(scope, ownerScope).also {
            it.response = response
            if (holdResponses) it.holdResponse()
        }
}
