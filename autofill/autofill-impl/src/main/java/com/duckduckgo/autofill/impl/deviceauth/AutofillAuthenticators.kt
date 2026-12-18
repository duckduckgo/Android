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

import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.autofill.impl.pixel.AutofillPixelNames.AUTOFILL_DEVICE_AUTH_ERROR_HARDWARE_UNAVAILABLE
import com.duckduckgo.deviceauth.api.DeviceAuthenticator
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Event
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.FailureReason
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Request
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Response
import com.duckduckgo.deviceauth.api.DeviceSecurity
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesBinding
import kotlinx.coroutines.CoroutineScope
import javax.inject.Inject

interface AutofillAuthenticators {
    fun newPasswordsAuthenticator(ownerScope: CoroutineScope): DeviceAuthenticator

    fun newInAppAutofillAuthenticator(ownerScope: CoroutineScope): DeviceAuthenticator

    fun newProviderAuthenticator(ownerScope: CoroutineScope): DeviceAuthenticator
}

@ContributesBinding(AppScope::class)
class RealAutofillAuthenticators @Inject constructor(
    private val deviceSecurity: DeviceSecurity,
    private val pixel: Pixel,
    private val appBuildConfig: AppBuildConfig,
) : AutofillAuthenticators {

    override fun newPasswordsAuthenticator(ownerScope: CoroutineScope): DeviceAuthenticator =
        ReportingAuthenticator(deviceSecurity.newAuthenticator(PASSWORDS_AUTH_SCOPE, ownerScope))

    override fun newInAppAutofillAuthenticator(ownerScope: CoroutineScope): DeviceAuthenticator =
        ReportingAuthenticator(deviceSecurity.newAuthenticator(IN_APP_AUTOFILL_AUTH_SCOPE, ownerScope))

    override fun newProviderAuthenticator(ownerScope: CoroutineScope): DeviceAuthenticator =
        ReportingAuthenticator(deviceSecurity.newAuthenticator(EXTERNAL_AUTOFILL_AUTH_SCOPE, ownerScope))

    private fun reportMissingHardware(response: Response) {
        if (response is Response.Failed && response.reason == FailureReason.HwNotPresent) {
            val params = mapOf("manufacturer" to appBuildConfig.manufacturer, "model" to appBuildConfig.model)
            pixel.fire(AUTOFILL_DEVICE_AUTH_ERROR_HARDWARE_UNAVAILABLE, parameters = params, type = PixelType.Unique())
        }
    }

    private inner class ReportingAuthenticator(private val delegate: DeviceAuthenticator) : DeviceAuthenticator by delegate {
        override suspend fun authenticate(request: Request, onEvent: (Event) -> Unit): Response =
            delegate.authenticate(request, onEvent).also(::reportMissingHardware)

        override suspend fun requireAuthentication(request: Request, onEvent: (Event) -> Unit): Response =
            delegate.requireAuthentication(request, onEvent).also(::reportMissingHardware)
    }
}
