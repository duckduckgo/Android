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

import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.LifecycleOwner
import com.duckduckgo.deviceauth.api.DeviceAuthenticator
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Event
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Request
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Response
import com.duckduckgo.deviceauth.api.DeviceSecurity
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.sync.impl.pixels.SyncPixels
import com.duckduckgo.sync.impl.pixels.SyncPixels.AuthenticationResult
import com.duckduckgo.sync.impl.pixels.SyncPixels.AuthenticationSource
import com.duckduckgo.sync.impl.wideevents.SyncSetupWideEvent
import dev.zacsweers.metro.ContributesBinding
import kotlinx.coroutines.CoroutineScope
import javax.inject.Inject

interface SyncAuthenticators {
    fun newAuthenticator(ownerScope: CoroutineScope): SyncAuthenticator
}

interface SyncAuthenticator {
    /** Authenticates in Sync's scope with [DeviceAuthenticator.authenticate] and reports the outcome for [source]. */
    suspend fun authenticate(
        source: AuthenticationSource,
        request: Request = SyncAuthRequest,
        onEvent: (Event) -> Unit = {},
    ): Response

    /**
     * Authenticates in Sync's scope with [DeviceAuthenticator.requireAuthentication], so the user is prompted even if an
     * earlier verification, in Sync or in a scope Sync trusts, would otherwise be reused. Reports the outcome for [source].
     */
    suspend fun requireAuthentication(
        source: AuthenticationSource,
        request: Request = SyncAuthRequest,
        onEvent: (Event) -> Unit = {},
    ): Response

    fun showPromptsIn(activity: FragmentActivity, lifecycleOwner: LifecycleOwner = activity)
}

@ContributesBinding(AppScope::class)
class RealSyncAuthenticators @Inject constructor(
    private val deviceSecurity: DeviceSecurity,
    private val syncPixels: SyncPixels,
    private val syncSetupWideEvent: SyncSetupWideEvent,
) : SyncAuthenticators {
    override fun newAuthenticator(ownerScope: CoroutineScope): SyncAuthenticator = RealSyncAuthenticator(
        authenticator = deviceSecurity.newAuthenticator(SyncAuthScope, ownerScope),
        syncPixels = syncPixels,
        syncSetupWideEvent = syncSetupWideEvent,
    )
}

private class RealSyncAuthenticator(
    private val authenticator: DeviceAuthenticator,
    private val syncPixels: SyncPixels,
    private val syncSetupWideEvent: SyncSetupWideEvent,
) : SyncAuthenticator {
    override suspend fun authenticate(
        source: AuthenticationSource,
        request: Request,
        onEvent: (Event) -> Unit,
    ): Response = track(source, onEvent) { trackedOnEvent -> authenticator.authenticate(request, trackedOnEvent) }

    override suspend fun requireAuthentication(
        source: AuthenticationSource,
        request: Request,
        onEvent: (Event) -> Unit,
    ): Response = track(source, onEvent) { trackedOnEvent -> authenticator.requireAuthentication(request, trackedOnEvent) }

    private suspend fun track(
        source: AuthenticationSource,
        onEvent: (Event) -> Unit,
        authenticate: suspend (onEvent: (Event) -> Unit) -> Response,
    ): Response {
        val response = authenticate { event ->
            if (event == Event.VerificationShown) {
                syncSetupWideEvent.onUnifiedDeviceAuthShown()
            }
            onEvent(event)
        }
        response.toPixelResult()?.let { result ->
            syncPixels.fireSetupAuthenticationResult(result, source)
        }
        syncSetupWideEvent.onUnifiedDeviceAuthFinished(response)
        return response
    }

    override fun showPromptsIn(activity: FragmentActivity, lifecycleOwner: LifecycleOwner) {
        authenticator.showPromptsIn(activity, lifecycleOwner)
    }

    private fun Response.toPixelResult(): AuthenticationResult? = when (this) {
        Response.Allowed.UserVerified -> AuthenticationResult.SUCCEEDED
        Response.Canceled.ByUser -> AuthenticationResult.CANCELLED
        Response.Canceled.ByLifecycle, is Response.Failed -> AuthenticationResult.FAILED
        Response.NotEnrolled -> AuthenticationResult.UNCONFIGURED
        Response.Allowed.VerificationReused, Response.Allowed.NotRequiredForBuild, Response.Allowed.AuthenticationSuppressed -> null
    }
}
