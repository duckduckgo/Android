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

import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.LifecycleOwner
import com.duckduckgo.deviceauth.api.AuthScope
import com.duckduckgo.deviceauth.api.DeviceAuthenticator
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.EnrollText
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Event
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.FailureReason
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Request
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Response
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Suppression
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.VerifyText
import com.duckduckgo.deviceauth.impl.VerificationCache.CompletedVerification
import com.duckduckgo.deviceauth.impl.VerificationCache.VerificationAttempt
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration

internal class RealDeviceAuthenticator(
    private val configuration: AuthScope.Configuration,
    private val ownerJob: Job,
    private val isAuthRequired: Boolean,
    private val screenLock: ScreenLock,
    private val promptBinder: PromptBinder,
    private val verification: VerificationCache,
    private val promptMutex: Mutex,
    private val suppressions: AuthSuppressions,
) : DeviceAuthenticator {
    private val mutablePrompt = MutableStateFlow<Prompt?>(null)
    val prompt: StateFlow<Prompt?> = mutablePrompt.asStateFlow()
    private var promptBinding: Job? = null

    override suspend fun authenticate(request: Request, onEvent: (Event) -> Unit): Response =
        authenticate(request, onEvent, allowOrdinaryReuse = true)

    override suspend fun requireAuthentication(request: Request, onEvent: (Event) -> Unit): Response =
        authenticate(request, onEvent, allowOrdinaryReuse = false)

    override fun suppressAuthentication(maxDuration: Duration): Suppression {
        require(maxDuration.isPositive()) { "maxDuration must be positive" }
        if (!ownerJob.isActive) return EndedSuppression
        return suppressions.start(owner = this, maxDuration)
    }

    override fun showPromptsIn(activity: FragmentActivity, lifecycleOwner: LifecycleOwner) {
        promptBinding?.cancel()
        promptBinding = promptBinder.bind(activity, prompt, lifecycleOwner)
    }

    private suspend fun authenticate(
        request: Request,
        onEvent: (Event) -> Unit,
        allowOrdinaryReuse: Boolean,
    ): Response = withOwner {
        when {
            !isAuthRequired -> Response.Allowed.NotRequiredForBuild
            !allowOrdinaryReuse -> promptUnlessReusable(request, onEvent, allowOrdinaryReuse = false)
            else -> suppressions.unlessSuppressed(owner = this) {
                promptUnlessReusable(request, onEvent, allowOrdinaryReuse = true)
            } ?: Response.Allowed.AuthenticationSuppressed
        }
    }

    private suspend fun promptUnlessReusable(
        request: Request,
        onEvent: (Event) -> Unit,
        allowOrdinaryReuse: Boolean,
    ): Response = promptMutex.withLock {
        verification.awaitRestore()
        when {
            !screenLock.isSet() -> showEnrollment(request, onEvent)
            allowOrdinaryReuse && verification.reuse(configuration, holder = ownerJob) -> Response.Allowed.VerificationReused
            else -> showVerification(request, onEvent, isRequired = !allowOrdinaryReuse)
        }
    }

    private suspend fun showEnrollment(request: Request, onEvent: (Event) -> Unit): Response {
        request.enrollText?.let { text ->
            onEvent(Event.EnrollmentNeeded)
            showPrompt { result ->
                PendingEnroll(text, onEvent, result)
            }
        }
        return Response.NotEnrolled
    }

    private suspend fun showVerification(request: Request, onEvent: (Event) -> Unit, isRequired: Boolean): Response {
        val attempt = verification.beginVerification(configuration.scope, isRequired) ?: return Response.Canceled.ByLifecycle
        val result = showPrompt { result ->
            PendingVerify(request.verifyText, { onEvent(Event.VerificationShown) }, result, attempt)
        }
        // The person holding the device may not be its owner, even if the caller stopped waiting for the answer.
        if (result is VerifyResult.Canceled || result is VerifyResult.Error) verification.discardAll()
        currentCoroutineContext().ensureActive()
        ownerJob.ensureActive()
        return when (result) {
            is VerifyResult.Verified ->
                if (verification.recordVerification(configuration.scope, result.completed, holder = ownerJob)) {
                    Response.Allowed.UserVerified
                } else {
                    Response.Canceled.ByLifecycle
                }
            VerifyResult.Invalidated -> Response.Canceled.ByLifecycle
            VerifyResult.Canceled -> Response.Canceled.ByUser
            is VerifyResult.Error -> Response.Failed(result.reason, result.message)
        }
    }

    private suspend fun <T> showPrompt(create: (CompletableDeferred<T>) -> Prompt): T {
        val result = CompletableDeferred<T>()
        return try {
            mutablePrompt.value = create(result)
            result.await()
        } finally {
            result.cancel()
            mutablePrompt.value = null
        }
    }

    private suspend fun <T> withOwner(block: suspend () -> T): T = coroutineScope {
        ownerJob.ensureActive()
        val operation = async(start = CoroutineStart.LAZY) { block() }
        val ownerLink = Job(ownerJob)
        val ownerCompletion = ownerLink.invokeOnCompletion { operation.cancel() }
        try {
            operation.await()
        } finally {
            ownerCompletion.dispose()
            ownerLink.complete()
        }
    }

    private inner class PendingVerify(
        override val text: VerifyText,
        notifyShown: () -> Unit,
        private val result: CompletableDeferred<VerifyResult>,
        private val attempt: VerificationAttempt,
    ) : ShownOnce(notifyShown), Prompt.Verify {
        override fun onVerified() {
            val completed = verification.completeVerification(attempt)
            result.complete(if (completed == null) VerifyResult.Invalidated else VerifyResult.Verified(completed))
        }

        override fun onCanceled() {
            result.complete(VerifyResult.Canceled)
        }

        override fun onError(reason: FailureReason, message: String) {
            result.complete(VerifyResult.Error(reason, message))
        }
    }

    private class PendingEnroll(
        override val text: EnrollText,
        private val onEvent: (Event) -> Unit,
        private val result: CompletableDeferred<Unit>,
    ) : ShownOnce({ onEvent(Event.EnrollmentShown) }), Prompt.Enroll {
        override fun onSettingsRequested() {
            if (result.isActive) onEvent(Event.EnrollmentSettingsRequested)
        }

        override fun onClosed() {
            result.complete(Unit)
        }
    }

    private abstract class ShownOnce(private val notifyShown: () -> Unit) {
        private val shown = AtomicBoolean()

        fun onShown() {
            if (shown.compareAndSet(false, true)) notifyShown()
        }
    }

    private object EndedSuppression : Suppression {
        override fun end() = Unit
    }

    private sealed interface VerifyResult {
        data class Verified(val completed: CompletedVerification) : VerifyResult

        data object Invalidated : VerifyResult

        data object Canceled : VerifyResult

        data class Error(val reason: FailureReason, val message: String) : VerifyResult
    }
}
