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

package com.duckduckgo.pir.impl.common

import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.pir.impl.PirRemoteFeatures
import com.duckduckgo.pir.impl.common.BrokerStepsParser.BrokerStep
import com.duckduckgo.pir.impl.models.ProfileQuery
import com.duckduckgo.pir.impl.scripts.models.BrokerAction.Click
import com.duckduckgo.pir.impl.scripts.models.BrokerAction.Expectation
import com.duckduckgo.pir.impl.scripts.models.BrokerAction.FillForm
import com.duckduckgo.pir.impl.scripts.models.BrokerAction.SolveCaptcha
import dev.zacsweers.metro.ContributesBinding
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import logcat.logcat
import java.util.concurrent.ConcurrentLinkedDeque
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject

/**
 * Distributes work across a pool of [PirActionsRunner]s.
 *
 * The default scheduling is a shared queue: each runner pulls the next available step until the
 * queue drains, so a runner that finishes a cheap step takes more work instead of idling while
 * others still have steps. Steps are dequeued most-expensive-first, which stops a long step from
 * being picked up last and setting the wall-clock on its own, but round-robin across parent brokers, so
 * that no set of concurrently running steps belongs to a single one.
 */
interface PirWorkDistributor {
    /**
     * Executes every (profile, step) pair in [work] across [runners]; order is not preserved.
     *
     * @param runners the caller's runner list. A caller stops the run by stopping its runners and removing them from this
     * list; a run pausing after a renderer death then stays suspended, as a stopped step does, instead of resuming.
     * @param onStepCompleted invoked once per completed step, whichever runner executed it
     */
    suspend fun executeAll(
        runners: List<PirActionsRunner>,
        work: List<Pair<ProfileQuery, BrokerStep>>,
        onStepCompleted: suspend () -> Unit = {},
        onRendererGone: suspend (didCrash: Boolean) -> Unit = {},
    )
}

@ContributesBinding(AppScope::class)
class RealPirWorkDistributor @Inject constructor(
    private val pirRemoteFeatures: PirRemoteFeatures,
    private val gatedActionDelayProvider: PirGatedActionDelayProvider,
) : PirWorkDistributor {

    override suspend fun executeAll(
        runners: List<PirActionsRunner>,
        work: List<Pair<ProfileQuery, BrokerStep>>,
        onStepCompleted: suspend () -> Unit,
        onRendererGone: suspend (didCrash: Boolean) -> Unit,
    ) {
        if (work.isEmpty() || runners.isEmpty()) {
            logcat { "PIR-DISTRIBUTOR: Nothing to distribute (work=${work.size}, runners=${runners.size})" }
            return
        }

        if (pirRemoteFeatures.workQueueScheduling().isEnabled()) {
            if (pirRemoteFeatures.rendererGoneRecovery().isEnabled()) {
                executeQueuedWithRecovery(runners, work, onStepCompleted, onRendererGone)
            } else {
                executeQueued(runners, work, onStepCompleted)
            }
        } else {
            executeStaticallyPartitioned(runners, work, onStepCompleted)
        }
    }

    private suspend fun executeQueued(
        runners: List<PirActionsRunner>,
        work: List<Pair<ProfileQuery, BrokerStep>>,
        onStepCompleted: suspend () -> Unit,
    ) {
        val queue = ConcurrentLinkedQueue(work.orderedForDispatch(pushDelays()))

        val workers = minOf(runners.size, work.size)
        logcat { "PIR-DISTRIBUTOR: Distributing ${work.size} steps across $workers runners" }

        coroutineScope {
            runners.take(workers).map { runner ->
                async {
                    try {
                        while (true) {
                            val (profileQuery, brokerStep) = queue.poll() ?: break
                            runner.execute(profileQuery, brokerStep)
                            onStepCompleted()
                        }
                    } finally {
                        runner.stop()
                    }
                }
            }.awaitAll()
        }
    }

    private suspend fun executeQueuedWithRecovery(
        runners: List<PirActionsRunner>,
        work: List<Pair<ProfileQuery, BrokerStep>>,
        onStepCompleted: suspend () -> Unit,
        onRendererGone: suspend (didCrash: Boolean) -> Unit,
    ) {
        val runnerPool = runners.toList()
        val queue = ConcurrentLinkedDeque(work.orderedForDispatch(pushDelays()))
        val completedSteps = AtomicInteger(0)
        var completedStepsAtLastRendererDeath: Int? = null
        var recoveries = 0

        while (true) {
            try {
                drainQueue(runnerPool, queue, completedSteps, onStepCompleted)
                return
            } catch (e: PirRendererGoneException) {
                val completed = completedSteps.get()
                if (completed == completedStepsAtLastRendererDeath || recoveries == MAX_RENDERER_GONE_RECOVERIES) {
                    throw e
                }
                completedStepsAtLastRendererDeath = completed
                recoveries++
                logcat { "PIR-DISTRIBUTOR: Renderer gone (didCrash=${e.didCrash}), ${queue.size} steps resume in ${RENDERER_GONE_RESUME_DELAY_MS}ms" }
                onRendererGone(e.didCrash)
                delay(RENDERER_GONE_RESUME_DELAY_MS)
                if (runners != runnerPool) {
                    logcat { "PIR-DISTRIBUTOR: Run stopped during the renderer-gone pause, not resuming" }
                    awaitCancellation()
                }
            }
        }
    }

    private suspend fun drainQueue(
        runners: List<PirActionsRunner>,
        queue: ConcurrentLinkedDeque<Pair<ProfileQuery, BrokerStep>>,
        completedSteps: AtomicInteger,
        onStepCompleted: suspend () -> Unit,
    ) {
        val workers = minOf(runners.size, queue.size)
        logcat { "PIR-DISTRIBUTOR: Distributing ${queue.size} steps across $workers runners" }

        coroutineScope {
            runners.take(workers).map { runner ->
                async {
                    try {
                        while (true) {
                            val next = queue.pollFirst() ?: break
                            try {
                                runner.execute(next.first, next.second)
                            } catch (e: Throwable) {
                                queue.offerFirst(next)
                                throw e
                            }
                            completedSteps.incrementAndGet()
                            onStepCompleted()
                        }
                    } finally {
                        runner.stop()
                    }
                }
            }.awaitAll()
        }
    }

    private suspend fun executeStaticallyPartitioned(
        runners: List<PirActionsRunner>,
        work: List<Pair<ProfileQuery, BrokerStep>>,
        onStepCompleted: suspend () -> Unit,
    ) {
        val parts = work.splitIntoParts(runners.size)
        logcat { "PIR-DISTRIBUTOR: Statically distributing ${work.size} steps across ${parts.size} runners" }

        coroutineScope {
            parts.mapIndexed { index, partSteps ->
                async {
                    try {
                        partSteps.forEach { (profileQuery, brokerStep) ->
                            runners[index].execute(profileQuery, brokerStep)
                            onStepCompleted()
                        }
                    } finally {
                        runners[index].stop()
                    }
                }
            }.awaitAll()
        }
    }

    /**
     * Orders steps so that consecutive queue slots belong to different parent brokers as running multiple child brokers
     * with same actions in parallel can cause resource starvation issues with anti-bot challenges, which in turn causes timeouts,
     * so the scan reports no matches for sites that do hold records.
     */
    private suspend fun pushDelays() = PushDelays(
        gatedActionMs = gatedActionDelayProvider.getGatedActionDelayMs(),
        optOutFillFormMs = gatedActionDelayProvider.getOptOutFillFormDelayMs(),
    )

    private fun List<Pair<ProfileQuery, BrokerStep>>.orderedForDispatch(pushDelays: PushDelays): List<Pair<ProfileQuery, BrokerStep>> {
        val perParentBroker = groupBy { (_, brokerStep) -> brokerStep.parentBroker() }
            .values
            .map { steps -> steps.sortedByDescending { (_, brokerStep) -> brokerStep.estimatedCostMs(pushDelays) } }
            .sortedByDescending { steps -> steps.first().second.estimatedCostMs(pushDelays) }

        val deepest = perParentBroker.maxOfOrNull { it.size } ?: 0
        return (0 until deepest).flatMap { index ->
            perParentBroker.mapNotNull { it.getOrNull(index) }
        }
    }

    private fun BrokerStep.parentBroker(): String = broker.parent ?: broker.url

    private fun BrokerStep.estimatedCostMs(pushDelays: PushDelays): Long =
        step.actions.count { it is Click || it is Expectation } * pushDelays.gatedActionMs +
            step.actions.count { it is FillForm } * pushDelays.optOutFillFormMs +
            step.actions.count { it is SolveCaptcha } * CAPTCHA_SOLVE_COST_MS +
            step.actions.size * ACTION_BASE_COST_MS

    private data class PushDelays(val gatedActionMs: Long, val optOutFillFormMs: Long)

    companion object {
        private const val ACTION_BASE_COST_MS = 1_000L
        private const val RENDERER_GONE_RESUME_DELAY_MS = 15_000L
        private const val MAX_RENDERER_GONE_RECOVERIES = 3

        // Estimated cost SolveCaptcha actions since the latency is network- and service-dependent.
        private const val CAPTCHA_SOLVE_COST_MS = 15_000L
    }
}
