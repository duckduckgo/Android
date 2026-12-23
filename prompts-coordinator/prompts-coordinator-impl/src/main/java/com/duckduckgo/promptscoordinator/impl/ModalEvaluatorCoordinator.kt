/*
 * Copyright (c) 2025 DuckDuckGo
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

package com.duckduckgo.promptscoordinator.impl

import androidx.lifecycle.LifecycleOwner
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.lifecycle.MainProcessLifecycleObserver
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.common.utils.plugins.PluginPoint
import com.duckduckgo.customtabs.api.CustomTabDetector
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.promptscoordinator.api.ModalEvaluator
import com.duckduckgo.promptscoordinator.api.ModalTrigger
import com.duckduckgo.promptscoordinator.api.NewTabPageModalTrigger
import com.duckduckgo.promptscoordinator.api.PromptExposureReporter
import com.duckduckgo.promptscoordinator.api.PromptType
import com.duckduckgo.promptscoordinator.api.PromptsCoordinator
import com.duckduckgo.promptscoordinator.impl.store.ModalEvaluatorCompletionStore
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import logcat.logcat
import org.json.JSONObject
import javax.inject.Inject

/**
 * Coordinates evaluation of modal evaluators with priority ordering and 24-hour blocking.
 *
 * Key behaviors:
 * - A pass only considers evaluators declaring the [ModalTrigger] that started it
 * - No pass runs in a foreground arrival that came with an intent (see [ForegroundArrivalClassifier])
 * - No pass runs in a foreground arrival that came back soon after the app left
 * - Evaluators are sorted by priority (lowest number = highest priority)
 * - Only one evaluator runs per coordinated pass
 * - Evaluators blocked by 24-hour window are skipped entirely (evaluate() not called)
 * - When evaluation completes (with or without action), timestamp is recorded
 */
@ContributesIntoSet(
    scope = AppScope::class,
    binding = binding<MainProcessLifecycleObserver>(),
)
@ContributesBinding(
    scope = AppScope::class,
    binding = binding<NewTabPageModalTrigger>(),
)
@SingleIn(AppScope::class)
class ModalEvaluatorCoordinator @Inject constructor(
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
    private val modalEvaluatorPluginPoint: PluginPoint<ModalEvaluator>,
    private val completionStore: ModalEvaluatorCompletionStore,
    private val promptsCoordinator: PromptsCoordinator,
    private val dispatchers: DispatcherProvider,
    private val promptExposureReporter: PromptExposureReporter,
    private val customTabDetector: CustomTabDetector,
    private val foregroundArrivalClassifier: ForegroundArrivalClassifier,
    private val promptsCoordinatorFeature: PromptsCoordinatorFeature,
    private val youTubeShortcutExperimentMetrics: YouTubeShortcutExperimentMetrics,
) : MainProcessLifecycleObserver, NewTabPageModalTrigger {

    private val evaluationMutex = Mutex()

    // Not onResume: the process also resumes when a system dialog that only paused the app (a runtime permission request) goes away.
    override fun onStart(owner: LifecycleOwner) {
        coordinateEvaluation(ModalTrigger.APP_RESUME)
    }

    override fun onNewTabPageShown() {
        coordinateEvaluation(ModalTrigger.NTP_RENDER)
    }

    private fun coordinateEvaluation(trigger: ModalTrigger) {
        // Read on the calling thread so the pass is tied to the arrival that triggered it, not to whichever is current once it runs.
        val arrivalId = foregroundArrivalClassifier.arrival.value.id
        appCoroutineScope.launch(dispatchers.io()) {
            if (!canArrivalShowPrompts(arrivalId)) {
                logcat { "ModalEvaluatorCoordinator: Evaluation skipped for trigger $trigger" }
                return@launch
            }
            evaluate(trigger)
        }
    }

    /**
     * Waits for the arrival to settle, since a warm intent is delivered after the process has started.
     * An arrival that ended before it settled is skipped too, since the app has already left the foreground.
     */
    private suspend fun canArrivalShowPrompts(arrivalId: Int): Boolean {
        val skipIntentLaunches = promptsCoordinatorFeature.skipPromptsOnIntentLaunch().isEnabled()
        val minTimeAwayMillis = minTimeAwayMillis()
        if (!skipIntentLaunches && minTimeAwayMillis == null) return true

        val arrival = foregroundArrivalClassifier.arrival.first { it.id != arrivalId || it is Arrival.Settled }
        if (arrival !is Arrival.Settled || arrival.id != arrivalId) return false
        if (skipIntentLaunches && !arrival.canShowPrompts) return false
        val timeAwayMillis = arrival.timeAwayMillis
        return minTimeAwayMillis == null || timeAwayMillis == null || timeAwayMillis >= minTimeAwayMillis
    }

    private fun minTimeAwayMillis(): Long? {
        val toggle = promptsCoordinatorFeature.skipPromptsOnQuickReturn()
        if (!toggle.isEnabled()) return null
        val seconds = runCatching { toggle.getSettings()?.let { JSONObject(it).optLong(MIN_TIME_AWAY_SECONDS_KEY, -1) } }
            .getOrNull()
            ?.takeIf { it >= 0 }
            ?: DEFAULT_MIN_TIME_AWAY_SECONDS
        return seconds * 1000
    }

    private suspend fun evaluate(trigger: ModalTrigger) = evaluationMutex.withLock {
        logcat { "ModalEvaluatorCoordinator: Starting coordinated evaluation for trigger $trigger" }

        if (customTabDetector.isCustomTab()) {
            logcat { "ModalEvaluatorCoordinator: Evaluation skipped, a custom tab is showing" }
            return@withLock
        }

        var claimHeld = false
        val promptsCoordinatorEnabled = promptsCoordinator.isEnabled()
        if (promptsCoordinatorEnabled) {
            // The coordinator's gap subsumes the internal modal↔modal window, kept below as the
            // kill-switch fallback.
            if (!promptsCoordinator.tryClaim(PromptType.MODAL)) {
                logcat { "ModalEvaluatorCoordinator: Evaluation is blocked by the prompts coordinator" }
                return@withLock
            }
            claimHeld = true
        } else if (completionStore.isBlockedBy24HourWindow()) {
            logcat { "ModalEvaluatorCoordinator: Evaluation is blocked by 24-hour window" }
            return@withLock
        }

        // Everything past the claim runs inside the try: evaluators are plugin code from other teams,
        // and a throw anywhere here would otherwise strand the surface for the rest of the process.
        try {
            val evaluators = modalEvaluatorPluginPoint.getPlugins()
                .filter { it.trigger == trigger }
                .sortedBy { it.priority }
            logcat { "ModalEvaluatorCoordinator: Found ${evaluators.size} evaluators for trigger $trigger" }

            for (evaluator in evaluators) {
                logcat { "ModalEvaluatorCoordinator: Evaluating '${evaluator.evaluatorId}' (priority ${evaluator.priority})" }

                when (evaluator.evaluate()) {
                    is ModalEvaluator.EvaluationResult.ModalShown -> {
                        logcat {
                            "ModalEvaluatorCoordinator: Evaluator '${evaluator.evaluatorId}' " +
                                "completed and modal shown, record timestamp and stop"
                        }
                        // Recorded either way so kill-switch flips stay seamless.
                        completionStore.recordCompletion()
                        promptExposureReporter.reportPromptShown(evaluator.evaluatorId)
                        youTubeShortcutExperimentMetrics.onPromptShown()
                        promptsCoordinator.onClaimDone(PromptType.MODAL)
                        claimHeld = false
                        return@withLock
                    }
                    is ModalEvaluator.EvaluationResult.Skipped -> {
                        logcat { "ModalEvaluatorCoordinator: Evaluator '${evaluator.evaluatorId}' skipped, continue to next" }
                    }
                }
            }
        } finally {
            // Nothing is stamped: a pass that showed nothing is no evidence a prompt reached the user.
            if (claimHeld) promptsCoordinator.onClaimCancelled(PromptType.MODAL)
        }

        logcat { "ModalEvaluatorCoordinator: Coordination complete for trigger $trigger, no action taken" }
    }

    private companion object {
        const val MIN_TIME_AWAY_SECONDS_KEY = "minTimeAwaySeconds"
        const val DEFAULT_MIN_TIME_AWAY_SECONDS = 1800L
    }
}
