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
import kotlinx.coroutines.CoroutineScope

/**
 * Asks the user to verify their identity with the device's screen lock before they open an [AuthScope].
 *
 * Call [newAuthenticator] to get a [DeviceAuthenticator] for a scope, and call
 * [showPromptsIn][DeviceAuthenticator.showPromptsIn] so that its prompts can show in an activity.
 */
interface DeviceSecurity {
    /**
     * Returns a new authenticator that authenticates in [authScope]. Each call returns an independent authenticator.
     *
     * The authenticator lives as long as [ownerScope]. When [ownerScope] is canceled, the authenticator cancels its
     * calls in progress, later [authenticate][DeviceAuthenticator.authenticate] and
     * [requireAuthentication][DeviceAuthenticator.requireAuthentication] calls throw
     * [kotlinx.coroutines.CancellationException], and [suppressAuthentication][DeviceAuthenticator.suppressAuthentication]
     * returns a suppression that has already ended.
     *
     * @throws IllegalArgumentException if [ownerScope] has no [kotlinx.coroutines.Job].
     */
    fun newAuthenticator(authScope: AuthScope, ownerScope: CoroutineScope): DeviceAuthenticator

    /**
     * Returns true if the device has a secure screen lock that can verify the user. This is a strong biometric or
     * a device credential, such as a PIN, pattern, or password.
     */
    fun isScreenLockSet(): Boolean

    /**
     * Returns true if calls in this build must verify the user. If false, every call returns
     * [Response.Allowed.NotRequiredForBuild] without a prompt.
     */
    fun isAuthenticationRequired(): Boolean
}
