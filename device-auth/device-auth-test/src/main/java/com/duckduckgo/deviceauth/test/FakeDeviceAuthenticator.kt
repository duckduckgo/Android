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

import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.LifecycleOwner
import com.duckduckgo.deviceauth.api.AuthScope
import com.duckduckgo.deviceauth.api.DeviceAuthenticator
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Event
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Request
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Response
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Suppression
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Duration

/**
 * A [DeviceAuthenticator] for tests that answers every call with [response], as if the user had answered a prompt.
 *
 * It has no reuse, configuration, clock, or queueing, and never decides on its own to return
 * [Response.Allowed.NotRequiredForBuild] or [Response.NotEnrolled]. Script those as [response].
 *
 * Suppression follows the [DeviceAuthenticator] contract. While a [suppressAuthentication] suppression is active,
 * [authenticate] returns [Response.Allowed.AuthenticationSuppressed] and records nothing, and an [authenticate] call
 * held by [holdResponse] returns it as soon as a suppression starts. [requireAuthentication] is not affected. A
 * suppression ends through [Suppression.end], after `maxDuration` on the owner scope's clock, or when the owner scope
 * ends. Suppressions apply only to this authenticator.
 *
 * A call that answers [Response.Canceled.ByUser] or [Response.Failed] ends every suppression of this authenticator, and
 * of every other authenticator of the [FakeDeviceSecurity] that created it. [FakeDeviceSecurity.lockDevice] ends them too.
 *
 * Calls live as long as [ownerScope]: after it is canceled, calls in progress and later calls throw [CancellationException],
 * and [suppressAuthentication] returns a suppression that has already ended.
 *
 * @throws IllegalArgumentException if [ownerScope] has no [Job].
 */
class FakeDeviceAuthenticator internal constructor(
    /** The scope this authenticator was created for. */
    val authScope: AuthScope,
    private val ownerScope: CoroutineScope,
    private val onEndedWithoutVerification: () -> Unit,
) : DeviceAuthenticator {
    constructor(authScope: AuthScope, ownerScope: CoroutineScope) : this(authScope, ownerScope, {})

    /** One call to [authenticate] or [requireAuthentication]. [required] is true for [requireAuthentication]. */
    data class Call(val request: Request, val required: Boolean)

    /** What every call returns. Read when the call answers, so it can change while a call is held. */
    @Volatile
    var response: Response = Response.Allowed.UserVerified

    /** Sent to each recorded call's `onEvent`, in order, before the call answers. */
    @Volatile
    var events: List<Event> = emptyList()

    private val ownerJob: Job = requireNotNull(ownerScope.coroutineContext[Job]) { "ownerScope must have a Job" }
    private val recordedCalls = CopyOnWriteArrayList<Call>()
    private val held = MutableStateFlow(false)
    private val suppressions = MutableStateFlow<Set<Suppression>>(emptySet())

    /** Every call that showed a prompt, oldest first. Suppressed [authenticate] calls are not recorded. */
    val calls: List<Call> get() = recordedCalls.toList()

    /** True while a suppression of this authenticator is active. */
    val isSuppressed: Boolean get() = suppressions.value.isNotEmpty()

    /** Makes calls wait to answer until [releaseResponse]. */
    fun holdResponse() {
        held.value = true
    }

    /** Lets the held calls, and later ones, answer with [response]. */
    fun releaseResponse() {
        held.value = false
    }

    override suspend fun authenticate(request: Request, onEvent: (Event) -> Unit): Response =
        answer(Call(request, required = false), onEvent)

    override suspend fun requireAuthentication(request: Request, onEvent: (Event) -> Unit): Response =
        answer(Call(request, required = true), onEvent)

    override fun suppressAuthentication(maxDuration: Duration): Suppression {
        require(maxDuration.isPositive()) { "maxDuration must be positive" }
        val suppression = FakeSuppression()
        if (!ownerJob.isActive) return suppression
        suppressions.update { it + suppression }
        suppression.timer = ownerScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                delay(maxDuration)
            } finally {
                suppression.end()
            }
        }
        return suppression
    }

    override fun showPromptsIn(activity: FragmentActivity, lifecycleOwner: LifecycleOwner) = Unit

    private suspend fun answer(call: Call, onEvent: (Event) -> Unit): Response {
        ownerJob.ensureActive()
        if (!call.required && isSuppressed) return Response.Allowed.AuthenticationSuppressed
        recordedCalls += call
        events.forEach(onEvent)
        return whileOwnerActive {
            val answers = combine(held, suppressions) { isHeld, active ->
                when {
                    !call.required && active.isNotEmpty() -> Response.Allowed.AuthenticationSuppressed
                    isHeld -> null
                    else -> response
                }
            }
            checkNotNull(answers.filterNotNull().firstOrNull()) { "A combination of state flows never completes" }
        }.also { answer ->
            if (answer is Response.Canceled.ByUser || answer is Response.Failed) {
                endSuppressions()
                onEndedWithoutVerification()
            }
        }
    }

    internal fun endSuppressions() {
        suppressions.value.forEach(Suppression::end)
    }

    private suspend fun <T> whileOwnerActive(block: suspend () -> T): T = coroutineScope {
        val ownerEnded = ownerJob.invokeOnCompletion { cause ->
            this@coroutineScope.cancel(CancellationException("The owner scope ended", cause))
        }
        try {
            block()
        } finally {
            ownerEnded.dispose()
        }
    }

    private inner class FakeSuppression : Suppression {
        var timer: Job? = null

        override fun end() {
            suppressions.update { it - this }
            timer?.cancel()
        }
    }
}
