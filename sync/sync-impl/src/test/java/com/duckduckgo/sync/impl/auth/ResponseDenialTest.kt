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
import com.duckduckgo.sync.impl.auth.Denial.Reason
import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import com.google.testing.junit.testparameterinjector.TestParameterValuesProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(TestParameterInjector::class)
class ResponseDenialTest {

    @Test
    fun `when user is allowed then there is no denial`(
        @TestParameter(valuesProvider = AllowedResponsesProvider::class) allowed: Response.Allowed,
    ) {
        assertNull(allowed.denial)
    }

    @Test
    fun `when user dismisses verification then denial is canceled by the user`() {
        assertEquals(Denial(Reason.Canceled, "user_canceled"), Response.Canceled.ByUser.denial)
    }

    @Test
    fun `when device locks during verification then denial is canceled by the system`() {
        assertEquals(Denial(Reason.Canceled, "system_canceled"), Response.Canceled.ByLifecycle.denial)
    }

    @Test
    fun `when device has no screen lock then denial is unavailable with no screen lock`() {
        assertEquals(Denial(Reason.Unavailable, "no_screen_lock"), Response.NotEnrolled.denial)
    }

    @Test
    fun `failure reasons keep their telemetry values`() {
        val expected = mapOf(
            FailureReason.NegativeButton to "negative_button",
            FailureReason.SystemCanceled to "system_canceled",
            FailureReason.Lockout to "lockout",
            FailureReason.LockoutPermanent to "lockout_permanent",
            FailureReason.NoBiometrics to "no_biometrics",
            FailureReason.NoDeviceCredential to "no_device_credential",
            FailureReason.HwUnavailable to "hw_unavailable",
            FailureReason.HwNotPresent to "hw_not_present",
            FailureReason.UnableToProcess to "unable_to_process",
            FailureReason.Timeout to "timeout",
            FailureReason.NoSpace to "no_space",
            FailureReason.Vendor to "vendor",
            FailureReason.SecurityUpdateRequired to "security_update_required",
            FailureReason.Other to "other",
        )

        assertEquals(expected, FailureReason.entries.associateWith { it.value })
    }

    @Test
    fun `when verification fails with a cancel error then denial is canceled`(
        @TestParameter(valuesProvider = CancelingFailureReasonsProvider::class) failureReason: FailureReason,
    ) {
        assertEquals(Denial(Reason.Canceled, failureReason.value), Response.Failed(failureReason, "error").denial)
    }

    @Test
    fun `when verification fails with a lockout or missing credential then denial is unavailable`(
        @TestParameter(valuesProvider = UnavailableFailureReasonsProvider::class) failureReason: FailureReason,
    ) {
        assertEquals(Denial(Reason.Unavailable, failureReason.value), Response.Failed(failureReason, "error").denial)
    }

    @Test
    fun `when verification fails with any other error then denial is error`(
        @TestParameter(valuesProvider = ErrorFailureReasonsProvider::class) failureReason: FailureReason,
    ) {
        assertEquals(Denial(Reason.Error, failureReason.value), Response.Failed(failureReason, "error").denial)
    }

    private class AllowedResponsesProvider : TestParameterValuesProvider() {
        override fun provideValues(context: Context) = listOf(
            Response.Allowed.UserVerified,
            Response.Allowed.VerificationReused,
            Response.Allowed.NotRequiredForBuild,
            Response.Allowed.AuthenticationSuppressed,
        )
    }

    private class CancelingFailureReasonsProvider : TestParameterValuesProvider() {
        override fun provideValues(context: Context) = CANCELING_FAILURE_REASONS.toList()
    }

    private class UnavailableFailureReasonsProvider : TestParameterValuesProvider() {
        override fun provideValues(context: Context) = UNAVAILABLE_FAILURE_REASONS.toList()
    }

    private class ErrorFailureReasonsProvider : TestParameterValuesProvider() {
        override fun provideValues(context: Context) = FailureReason.entries - CANCELING_FAILURE_REASONS - UNAVAILABLE_FAILURE_REASONS
    }

    private companion object {
        val CANCELING_FAILURE_REASONS = setOf(FailureReason.NegativeButton, FailureReason.SystemCanceled)
        val UNAVAILABLE_FAILURE_REASONS = setOf(
            FailureReason.Lockout,
            FailureReason.LockoutPermanent,
            FailureReason.NoBiometrics,
            FailureReason.NoDeviceCredential,
        )
    }
}
