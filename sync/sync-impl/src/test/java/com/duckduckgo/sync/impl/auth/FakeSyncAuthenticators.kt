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
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Event
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Request
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Response
import com.duckduckgo.sync.impl.pixels.SyncPixels.AuthenticationSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first

class FakeSyncAuthenticators(
    private val authenticator: FakeSyncAuthenticator = FakeSyncAuthenticator(),
) : SyncAuthenticators {
    private val _ownerScopes = mutableListOf<CoroutineScope>()
    val ownerScopes: List<CoroutineScope> get() = _ownerScopes.toList()

    override fun newAuthenticator(ownerScope: CoroutineScope): SyncAuthenticator {
        _ownerScopes += ownerScope
        return authenticator
    }
}

class FakeSyncAuthenticator : SyncAuthenticator {
    var response: Response = Response.Allowed.UserVerified
    var events: List<Event> = emptyList()

    private val _requests = mutableListOf<Request>()
    val requests: List<Request> get() = _requests.toList()

    private val _sources = mutableListOf<AuthenticationSource>()
    val sources: List<AuthenticationSource> get() = _sources.toList()

    private val _requiresNewVerification = mutableListOf<Boolean>()
    val requiresNewVerification: List<Boolean> get() = _requiresNewVerification.toList()

    private val isResponseSuspended = MutableStateFlow(false)

    fun suspendResponse() {
        isResponseSuspended.value = true
    }

    fun resumeResponse() {
        isResponseSuspended.value = false
    }

    override suspend fun authenticate(
        source: AuthenticationSource,
        request: Request,
        onEvent: (Event) -> Unit,
    ): Response = respond(source, request, requireNewVerification = false, onEvent)

    override suspend fun requireAuthentication(
        source: AuthenticationSource,
        request: Request,
        onEvent: (Event) -> Unit,
    ): Response = respond(source, request, requireNewVerification = true, onEvent)

    private suspend fun respond(
        source: AuthenticationSource,
        request: Request,
        requireNewVerification: Boolean,
        onEvent: (Event) -> Unit,
    ): Response {
        _sources += source
        _requiresNewVerification += requireNewVerification
        _requests += request
        isResponseSuspended.first { !it }
        events.forEach(onEvent)
        return response
    }

    override fun showPromptsIn(activity: FragmentActivity, lifecycleOwner: LifecycleOwner) = Unit
}
