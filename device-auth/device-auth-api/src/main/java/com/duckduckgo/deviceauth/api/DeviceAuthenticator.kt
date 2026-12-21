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

import androidx.annotation.StringRes
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.LifecycleOwner
import kotlin.time.Duration

/**
 * One owner's authenticator for one [AuthScope]. Get one from [DeviceSecurity.newAuthenticator].
 *
 * Verifications are shared by every authenticator of the scope. Suppression affects only this authenticator.
 *
 * A call that must prompt the user suspends until the user answers. The prompt shows only in the UI given to
 * [showPromptsIn]. Calls from all authenticators run one at a time, so a call waits while another authenticator's
 * prompt is showing. Cancel the calling coroutine to dismiss the prompt.
 *
 * Builds can turn off the authentication requirement. In those builds, calls return
 * [Response.Allowed.NotRequiredForBuild] without a prompt.
 */
interface DeviceAuthenticator {
    /**
     * Returns [Response.Allowed.VerificationReused] if an earlier verification satisfies the scope's
     * [AuthScope.Configuration]. Otherwise, prompts the user to verify.
     *
     * If the device has no secure screen lock, this returns [Response.NotEnrolled]. It first shows the enrollment
     * prompt if [Request.enrollText] is not null, and waits until the user closes it.
     *
     * If the verification prompt ends without a verification ([Response.Canceled.ByUser] or [Response.Failed]), every
     * scope's earlier verifications are discarded and every authenticator's suppressions end, because the person
     * holding the device may not be its owner.
     *
     * @param onEvent receives the [Event]s of this call, for example to send telemetry.
     */
    suspend fun authenticate(
        request: Request,
        onEvent: (Event) -> Unit = {},
    ): Response

    /**
     * Prompts the user to verify, even if an earlier verification would satisfy the scope's [AuthScope.Configuration]
     * and even while a [suppression][suppressAuthentication] is active. Use this before an action that must rely only
     * on a fresh verification.
     *
     * The prompt discards the scope's earlier verification when it starts. From then on, the scope reuses no
     * verification made before the prompt, its own or one from a trusted scope, even if the user cancels. If the prompt
     * ends without a verification, every scope's earlier verifications are discarded and every authenticator's
     * suppressions end, as in [authenticate]. Otherwise, this behaves like [authenticate].
     */
    suspend fun requireAuthentication(
        request: Request,
        onEvent: (Event) -> Unit = {},
    ): Response

    /**
     * Starts a suppression. While it is active, this authenticator's [authenticate] calls return
     * [Response.Allowed.AuthenticationSuppressed] without a prompt. [requireAuthentication] calls still prompt. Other
     * authenticators, including other authenticators of the same [AuthScope], are not affected.
     *
     * Use this while a flow that the user already started, such as an import from another app, works with the scope's
     * data and must not interrupt the user. A call suppressed before its prompt shows records no verification and
     * discards none.
     *
     * [authenticate] calls of this authenticator already in progress when the suppression starts, including one whose
     * prompt is showing, return [Response.Allowed.AuthenticationSuppressed] and dismiss their prompt. A dismissed
     * verification prompt has already discarded the scope's earlier verification. A showing [requireAuthentication]
     * prompt stays.
     *
     * The suppression ends at the first of: a call to [Suppression.end], [maxDuration] passing, the end of the
     * authenticator's owner scope, the device locking, or a verification prompt of any authenticator ending without a
     * verification. Going to the background does not end it. Suppressions of this authenticator may overlap. Each one
     * ends only through its own [Suppression], and the authenticator stays suppressed until all of them have ended.
     *
     * If the authenticator's owner scope has already ended, this returns a suppression that has already ended.
     *
     * @throws IllegalArgumentException if [maxDuration] is not positive.
     */
    fun suppressAuthentication(maxDuration: Duration): Suppression

    /**
     * Shows the prompts of this authenticator in [activity] while [lifecycleOwner] is at least started. A later call
     * replaces the earlier one, so the prompts show only in the UI given last.
     *
     * When [lifecycleOwner] is destroyed, the authenticator dismisses its prompt and the request stays pending. Call
     * this again, for example from a recreated activity, to show the prompt again.
     */
    fun showPromptsIn(activity: FragmentActivity, lifecycleOwner: LifecycleOwner = activity)

    /** A suppression started by [suppressAuthentication]. */
    interface Suppression {
        /** Ends this suppression. Calling it again, or after the suppression has ended on its own, does nothing. */
        fun end()
    }

    /** The text of the prompts that a call may show. */
    data class Request(
        /** Shown if the device has a secure screen lock. */
        val verifyText: VerifyText,
        /** Shown if the device has no secure screen lock. If null, such a device gets no prompt. */
        val enrollText: EnrollText? = null,
    )

    /** The text of the system prompt that asks the user to verify. */
    data class VerifyText(
        /** The prompt's title. */
        @StringRes val title: Int,
        /** The prompt's message, shown below [title]. */
        @StringRes val message: Int,
    )

    /** The text of the dialog that asks the user to set up a screen lock. */
    data class EnrollText(
        /** The dialog's title. */
        @StringRes val title: Int,
        /** The dialog's body, explaining why a screen lock is needed. */
        @StringRes val message: Int,
        /** The label of the button that opens the system settings. */
        @StringRes val cta: Int,
    )

    /** Something that happened while a call was in progress. */
    sealed interface Event {
        /** The device has no secure screen lock, and the call is about to show the enrollment prompt. */
        data object EnrollmentNeeded : Event

        /** The enrollment prompt is showing. Sent at most once for each prompt. */
        data object EnrollmentShown : Event

        /** The user tapped the enrollment prompt's button, and the app opened the system settings. */
        data object EnrollmentSettingsRequested : Event

        /** The verification prompt is showing. Sent at most once for each prompt. */
        data object VerificationShown : Event
    }

    /** The outcome of a call. */
    sealed interface Response {
        /** The user may open the scope. */
        sealed interface Allowed : Response {
            /** The user verified in a prompt that this call showed. */
            data object UserVerified : Allowed

            /** An earlier verification satisfied the policies, and the call showed no prompt. */
            data object VerificationReused : Allowed

            /** This build turns off the authentication requirement. */
            data object NotRequiredForBuild : Allowed

            /**
             * A [suppression][suppressAuthentication] of this authenticator was active, and an [authenticate] call
             * showed no prompt. The user did not verify, and nothing this call allowed can be reused after the
             * suppression ends. [requireAuthentication] never returns this.
             */
            data object AuthenticationSuppressed : Allowed
        }

        /** The call ended without a verification. */
        sealed interface Canceled : Response {
            /**
             * The user dismissed the prompt. Every scope's earlier verifications are discarded and every suppression
             * ends.
             */
            data object ByUser : Canceled

            /** The device locked before the verification completed. */
            data object ByLifecycle : Canceled
        }

        /** The device has no secure screen lock. */
        data object NotEnrolled : Response

        /**
         * The system prompt reported an error. Every scope's earlier verifications are discarded and every suppression
         * ends.
         */
        data class Failed(
            /** Why the prompt failed. */
            val reason: FailureReason,
            /** The system's localized description of the error, suitable to show to the user. */
            val message: String,
        ) : Response
    }

    /**
     * Why the system prompt failed. Each value matches a `BiometricPrompt` `ERROR_*` code. [value] is a stable
     * identifier, safe to send in telemetry.
     */
    enum class FailureReason(val value: String) {
        /** The user tapped the prompt's negative button. */
        NegativeButton("negative_button"),

        /** The system canceled the prompt, for example because the sensor became unavailable. */
        SystemCanceled("system_canceled"),

        /** Too many failed attempts. Biometrics are locked for a while. */
        Lockout("lockout"),

        /** Too many failed attempts. Biometrics are locked until the user unlocks with a device credential. */
        LockoutPermanent("lockout_permanent"),

        /** The user has not enrolled any biometric. */
        NoBiometrics("no_biometrics"),

        /** The device has no PIN, pattern, or password. */
        NoDeviceCredential("no_device_credential"),

        /** The biometric hardware is unavailable right now. */
        HwUnavailable("hw_unavailable"),

        /** The device has no biometric hardware. */
        HwNotPresent("hw_not_present"),

        /** The sensor could not process the current image. */
        UnableToProcess("unable_to_process"),

        /** The prompt was open for too long. */
        Timeout("timeout"),

        /** The device does not have enough storage to complete the operation. */
        NoSpace("no_space"),

        /** A vendor-specific error. */
        Vendor("vendor"),

        /** A security vulnerability was found, and biometrics are disabled until a security update. */
        SecurityUpdateRequired("security_update_required"),

        /** An error code that this API does not know. */
        Other("other"),
    }
}
