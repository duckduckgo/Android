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

package com.duckduckgo.deviceauth.test

import com.duckduckgo.deviceauth.api.AuthScope
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Response
import com.duckduckgo.deviceauth.api.DeviceSecurity
import kotlinx.coroutines.CoroutineScope
import java.util.concurrent.CopyOnWriteArrayList

/**
 * A [DeviceSecurity] for tests. The capability checks return [screenLockSet] and [authenticationRequired], and
 * [newAuthenticator] returns a new [FakeDeviceAuthenticator] each time.
 *
 * Like the real one, a call of any of its authenticators that answers [Response.Canceled.ByUser] or [Response.Failed]
 * ends the suppressions of all of them.
 */
class FakeDeviceSecurity(
    var screenLockSet: Boolean = true,
    var authenticationRequired: Boolean = true,
) : DeviceSecurity {
    private val created = CopyOnWriteArrayList<FakeDeviceAuthenticator>()

    /** Every authenticator that [newAuthenticator] returned, oldest first, each with its [FakeDeviceAuthenticator.authScope]. */
    val authenticators: List<FakeDeviceAuthenticator> get() = created.toList()

    override fun newAuthenticator(authScope: AuthScope, ownerScope: CoroutineScope): FakeDeviceAuthenticator =
        FakeDeviceAuthenticator(authScope, ownerScope, ::endAllSuppressions).also(created::add)

    /** Locks the device: ends the suppressions of every authenticator this returned. */
    fun lockDevice() = endAllSuppressions()

    private fun endAllSuppressions() {
        created.forEach(FakeDeviceAuthenticator::endSuppressions)
    }

    override fun isScreenLockSet(): Boolean = screenLockSet

    override fun isAuthenticationRequired(): Boolean = authenticationRequired
}
