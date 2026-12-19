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

import com.duckduckgo.deviceauth.api.DeviceAuthenticator.FailureReason
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Response

data class Denial(val reason: Reason, val subReason: String) {
    enum class Reason {
        Canceled,
        Unavailable,
        Error,
    }
}

val Response.denial: Denial?
    get() = when (this) {
        is Response.Allowed -> null
        Response.Canceled.ByUser -> Denial(Denial.Reason.Canceled, subReason = SUB_REASON_USER_CANCELED)
        Response.Canceled.ByLifecycle -> FailureReason.SystemCanceled.toDenial()
        Response.NotEnrolled -> Denial(Denial.Reason.Unavailable, subReason = SUB_REASON_NO_SCREEN_LOCK)
        is Response.Failed -> reason.toDenial()
    }

private fun FailureReason.toDenial(): Denial {
    val reason = when (this) {
        FailureReason.NegativeButton,
        FailureReason.SystemCanceled,
        -> Denial.Reason.Canceled

        FailureReason.Lockout,
        FailureReason.LockoutPermanent,
        FailureReason.NoBiometrics,
        FailureReason.NoDeviceCredential,
        -> Denial.Reason.Unavailable

        FailureReason.HwUnavailable,
        FailureReason.HwNotPresent,
        FailureReason.UnableToProcess,
        FailureReason.Timeout,
        FailureReason.NoSpace,
        FailureReason.Vendor,
        FailureReason.SecurityUpdateRequired,
        FailureReason.Other,
        -> Denial.Reason.Error
    }
    return Denial(reason, subReason = value)
}

private const val SUB_REASON_USER_CANCELED = "user_canceled"
private const val SUB_REASON_NO_SCREEN_LOCK = "no_screen_lock"
