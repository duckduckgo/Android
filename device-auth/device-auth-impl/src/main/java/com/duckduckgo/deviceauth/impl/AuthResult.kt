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

package com.duckduckgo.deviceauth.impl

import androidx.biometric.BiometricPrompt
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.FailureReason

internal sealed class AuthResult {
    data object Success : AuthResult()

    data object UserCanceled : AuthResult()

    data class Error(val reason: FailureReason, val message: String) : AuthResult()
}

internal fun biometricErrorResult(errorCode: Int, errString: CharSequence): AuthResult {
    val reason = when (errorCode) {
        BiometricPrompt.ERROR_USER_CANCELED -> return AuthResult.UserCanceled
        BiometricPrompt.ERROR_NEGATIVE_BUTTON -> FailureReason.NegativeButton
        BiometricPrompt.ERROR_CANCELED -> FailureReason.SystemCanceled
        BiometricPrompt.ERROR_LOCKOUT -> FailureReason.Lockout
        BiometricPrompt.ERROR_LOCKOUT_PERMANENT -> FailureReason.LockoutPermanent
        BiometricPrompt.ERROR_NO_BIOMETRICS -> FailureReason.NoBiometrics
        BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL -> FailureReason.NoDeviceCredential
        BiometricPrompt.ERROR_HW_UNAVAILABLE -> FailureReason.HwUnavailable
        BiometricPrompt.ERROR_HW_NOT_PRESENT -> FailureReason.HwNotPresent
        BiometricPrompt.ERROR_UNABLE_TO_PROCESS -> FailureReason.UnableToProcess
        BiometricPrompt.ERROR_TIMEOUT -> FailureReason.Timeout
        BiometricPrompt.ERROR_NO_SPACE -> FailureReason.NoSpace
        BiometricPrompt.ERROR_VENDOR -> FailureReason.Vendor
        BiometricPrompt.ERROR_SECURITY_UPDATE_REQUIRED -> FailureReason.SecurityUpdateRequired
        else -> FailureReason.Other
    }
    return AuthResult.Error(reason, errString.toString())
}
