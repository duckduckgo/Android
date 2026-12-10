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

package com.duckduckgo.agesignals.impl

import android.app.Activity
import android.content.Context
import com.duckduckgo.agesignals.impl.AgeSignalsOutcome.Failed
import com.duckduckgo.agesignals.impl.AgeSignalsOutcome.NotApplicable
import com.duckduckgo.agesignals.impl.AgeSignalsOutcome.NotShared
import com.duckduckgo.agesignals.impl.AgeSignalsOutcome.Shared
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import com.google.android.gms.tasks.Task
import com.google.android.play.agesignals.AgeSignalsAccessRequest
import com.google.android.play.agesignals.AgeSignalsException
import com.google.android.play.agesignals.AgeSignalsManager
import com.google.android.play.agesignals.AgeSignalsManagerFactory
import com.google.android.play.agesignals.AgeSignalsRequest
import com.google.android.play.agesignals.ApplicableAgeFeaturesRequest
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import logcat.LogPriority.VERBOSE
import logcat.LogPriority.WARN
import logcat.asLog
import logcat.logcat
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

interface AgeSignalsChecker {
    /**
     * Runs the gated Play Age Signals flow and records its outcome. Concurrent calls run one after another.
     *
     * @return the outcome this run recorded, or null when it recorded nothing.
     */
    suspend fun check(currentActivity: () -> Activity?): AgeSignalsOutcome?
}

@ContributesBinding(AppScope::class)
@SingleIn(AppScope::class)
class RealAgeSignalsChecker internal constructor(
    private val createManager: () -> AgeSignalsManager,
    private val store: AgeSignalsStore,
    private val isAccessRequestEnabled: suspend () -> Boolean,
) : AgeSignalsChecker {

    @Inject
    constructor(
        context: Context,
        store: AgeSignalsStore,
        feature: AgeSignalsFeature,
        dispatchers: DispatcherProvider,
    ) : this(
        { AgeSignalsManagerFactory.create(context) },
        store,
        { withContext(dispatchers.io()) { feature.requestAccess().isEnabled() } },
    )

    private val mutex = Mutex()

    override suspend fun check(currentActivity: () -> Activity?): AgeSignalsOutcome? = mutex.withLock {
        val outcome = AgeSignalsFlow.run(createManager(), isAccessRequestEnabled(), currentActivity)
        if (outcome == null) {
            logcat(VERBOSE) { "Age signals: no live Activity to request access, nothing recorded" }
        } else {
            logcat(VERBOSE) { "Age signals outcome: $outcome" }
            store.record(outcome)
        }
        outcome
    }
}

object AgeSignalsFlow {
    /**
     * Runs the gated Play Age Signals flow against [manager] and returns its outcome without recording it, or null when
     * [currentActivity] gives no live Activity to request access with. Each Play call fails with a timeout after 60 seconds, except
     * the access request, which waits for as long as the user takes to answer Play's consent screen.
     * Any other exception becomes a failure with an unknown error.
     *
     * The signals check counts as [Shared] only when its result carries a signal, and as [NotShared] when it is empty.
     * Without [requestAccess], the access step is skipped and the signals check runs directly.
     */
    suspend fun run(
        manager: AgeSignalsManager,
        requestAccess: Boolean = true,
        currentActivity: () -> Activity?,
    ): AgeSignalsOutcome? {
        var step = Step.APPLICABLE_FEATURES
        return try {
            val features = manager.getApplicableAgeFeatures(ApplicableAgeFeaturesRequest.builder().build()).awaitOrTimeout()
            if (!AgeSignalsParser.isSharingMandatory(features)) return NotApplicable

            if (requestAccess) {
                step = Step.REQUEST_ACCESS
                val activity = currentActivity()?.takeUnless { it.isFinishing || it.isDestroyed } ?: return null
                val accessRequest = AgeSignalsAccessRequest.builder().setActivity(activity).build()
                val access = AgeSignalsParser.parseAccess(manager.requestAgeSignalsAccess(accessRequest).await())
                if (access != Shared) return access
            }

            step = Step.CHECK_SIGNALS
            val signals = manager.checkAgeSignals(AgeSignalsRequest.builder().build()).awaitOrTimeout()
            if (AgeSignalsParser.hasSignal(signals)) Shared else NotShared
        } catch (e: AgeSignalsException) {
            AgeSignalsParser.parseFailure(step, e)
        } catch (e: TimeoutCancellationException) {
            Failed(step, AgeSignalsError.TIMEOUT)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(WARN) { "Age signals: unexpected failure at $step: ${e.asLog()}" }
            Failed(step, AgeSignalsError.UNKNOWN)
        }
    }

    private suspend fun <T> Task<T>.awaitOrTimeout(): T = withTimeout(PLAY_CALL_TIMEOUT) { await() }

    private val PLAY_CALL_TIMEOUT = 60.seconds
}
