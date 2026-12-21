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

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.lifecycle.LifecycleOwner
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.utils.plugins.PluginPoint
import com.duckduckgo.customtabs.api.CustomTabDetector
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.promptscoordinator.api.ModalEvaluator
import com.duckduckgo.promptscoordinator.api.ModalTrigger
import com.duckduckgo.promptscoordinator.api.PromptExposureReporter
import com.duckduckgo.promptscoordinator.api.PromptType
import com.duckduckgo.promptscoordinator.api.PromptsCoordinator
import com.duckduckgo.promptscoordinator.impl.store.ModalEvaluatorCompletionStore
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever
import org.robolectric.Robolectric
import org.robolectric.android.controller.ActivityController
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class ModalEvaluatorCoordinatorTest {

    @get:Rule
    var coroutinesTestRule = CoroutineTestRule()

    private val mockCompletionStore: ModalEvaluatorCompletionStore = mock()
    private val mockPluginPoint: PluginPoint<ModalEvaluator> = mock()
    private val mockLifecycleOwner: LifecycleOwner = mock()
    private val mockPromptsCoordinator: PromptsCoordinator = mock()
    private val mockPromptExposureReporter: PromptExposureReporter = mock()
    private val mockCustomTabDetector: CustomTabDetector = mock()
    private val mockYouTubeShortcutExperimentMetrics: YouTubeShortcutExperimentMetrics = mock()
    private val application: Application = ApplicationProvider.getApplicationContext()
    private val clock = FakeCurrentTimeProvider()
    private val arrivalClassifier = ForegroundArrivalClassifier(clock)
    private val feature = FakeFeatureToggleFactory.create(PromptsCoordinatorFeature::class.java)
    private lateinit var activity: ActivityController<ComponentActivity>

    private lateinit var testee: ModalEvaluatorCoordinator

    @Before
    fun setUp() = runTest {
        // Default: prompts-coordinator kill-switch disabled → legacy 24h window behaviour.
        whenever(mockPromptsCoordinator.isEnabled()).thenReturn(false)
        testee = ModalEvaluatorCoordinator(
            appCoroutineScope = coroutinesTestRule.testScope,
            modalEvaluatorPluginPoint = mockPluginPoint,
            completionStore = mockCompletionStore,
            promptsCoordinator = mockPromptsCoordinator,
            dispatchers = coroutinesTestRule.testDispatcherProvider,
            promptExposureReporter = mockPromptExposureReporter,
            customTabDetector = mockCustomTabDetector,
            foregroundArrivalClassifier = arrivalClassifier,
            promptsCoordinatorFeature = feature,
            youTubeShortcutExperimentMetrics = mockYouTubeShortcutExperimentMetrics,
        )
        application.registerActivityLifecycleCallbacks(arrivalClassifier)
    }

    @After
    fun tearDown() {
        application.unregisterActivityLifecycleCallbacks(arrivalClassifier)
    }

    @Test
    fun whenAppForegroundedAndBlockedBy24HourWindowThenNoEvaluatorsAreCalled() = runTest {
        whenever(mockCompletionStore.isBlockedBy24HourWindow()).thenReturn(true)
        val mockEvaluator = createMockEvaluator("test", 1)
        whenever(mockPluginPoint.getPlugins()).thenReturn(listOf(mockEvaluator))

        bringAppToForeground()

        verify(mockEvaluator, never()).evaluate()
        verify(mockCompletionStore, never()).recordCompletion()
    }

    @Test
    fun whenAppForegroundedWhileInCustomTabThenNoEvaluatorsAreCalledAndNothingIsClaimed() = runTest {
        whenever(mockPromptsCoordinator.isEnabled()).thenReturn(true)
        whenever(mockCustomTabDetector.isCustomTab()).thenReturn(true)
        val mockEvaluator = createMockEvaluator("test", 1, ModalEvaluator.EvaluationResult.ModalShown)
        whenever(mockPluginPoint.getPlugins()).thenReturn(listOf(mockEvaluator))

        bringAppToForeground()

        verify(mockEvaluator, never()).evaluate()
        verify(mockPromptsCoordinator, never()).tryClaim(PromptType.MODAL)
        verify(mockCompletionStore, never()).recordCompletion()
    }

    @Test
    fun whenAppForegroundedAndNotBlockedThenEvaluatorsAreCalled() = runTest {
        whenever(mockCompletionStore.isBlockedBy24HourWindow()).thenReturn(false)
        val mockEvaluator = createMockEvaluator("test", 1, ModalEvaluator.EvaluationResult.Skipped)
        whenever(mockPluginPoint.getPlugins()).thenReturn(listOf(mockEvaluator))

        bringAppToForeground()

        verify(mockEvaluator).evaluate()
    }

    @Test
    fun whenEvaluatorCompletesWithActionThenCompletionIsRecordedAndNoMoreEvaluatorsCalled() = runTest {
        whenever(mockCompletionStore.isBlockedBy24HourWindow()).thenReturn(false)
        val evaluator1 = createMockEvaluator("first", 1, ModalEvaluator.EvaluationResult.ModalShown)
        val evaluator2 = createMockEvaluator("second", 2, ModalEvaluator.EvaluationResult.Skipped)
        whenever(mockPluginPoint.getPlugins()).thenReturn(listOf(evaluator1, evaluator2))

        bringAppToForeground()

        verify(evaluator1).evaluate()
        verify(evaluator2, never()).evaluate()
        verify(mockCompletionStore).recordCompletion()
    }

    @Test
    fun whenModalShownWithCoordinatorDisabledThenExposureIsReportedWithTheEvaluatorId() = runTest {
        whenever(mockCompletionStore.isBlockedBy24HourWindow()).thenReturn(false)
        val skipped = createMockEvaluator("first", 1, ModalEvaluator.EvaluationResult.Skipped)
        val shown = createMockEvaluator("second", 2, ModalEvaluator.EvaluationResult.ModalShown)
        whenever(mockPluginPoint.getPlugins()).thenReturn(listOf(skipped, shown))

        bringAppToForeground()

        verify(mockPromptExposureReporter).reportPromptShown("second")
        verifyNoMoreInteractions(mockPromptExposureReporter)
    }

    @Test
    fun whenModalShownWithCoordinatorEnabledThenExposureIsReported() = runTest {
        whenever(mockPromptsCoordinator.isEnabled()).thenReturn(true)
        whenever(mockPromptsCoordinator.tryClaim(PromptType.MODAL)).thenReturn(true)
        val shown = createMockEvaluator("shown", 1, ModalEvaluator.EvaluationResult.ModalShown)
        whenever(mockPluginPoint.getPlugins()).thenReturn(listOf(shown))

        bringAppToForeground()

        verify(mockPromptExposureReporter).reportPromptShown("shown")
    }

    @Test
    fun whenModalShownThenPromptShownMetricIsSent() = runTest {
        whenever(mockCompletionStore.isBlockedBy24HourWindow()).thenReturn(false)
        val shown = createMockEvaluator("shown", 1, ModalEvaluator.EvaluationResult.ModalShown)
        whenever(mockPluginPoint.getPlugins()).thenReturn(listOf(shown))

        bringAppToForeground()

        verify(mockYouTubeShortcutExperimentMetrics).onPromptShown()
    }

    @Test
    fun whenNoModalShownThenPromptShownMetricIsNotSent() = runTest {
        whenever(mockCompletionStore.isBlockedBy24HourWindow()).thenReturn(false)
        val skipped = createMockEvaluator("skipped", 1, ModalEvaluator.EvaluationResult.Skipped)
        whenever(mockPluginPoint.getPlugins()).thenReturn(listOf(skipped))

        bringAppToForeground()

        verify(mockYouTubeShortcutExperimentMetrics, never()).onPromptShown()
    }

    @Test
    fun whenNoModalShownThenNoExposureIsReported() = runTest {
        whenever(mockCompletionStore.isBlockedBy24HourWindow()).thenReturn(false)
        val skipped = createMockEvaluator("skipped", 1, ModalEvaluator.EvaluationResult.Skipped)
        whenever(mockPluginPoint.getPlugins()).thenReturn(listOf(skipped))

        bringAppToForeground()

        verifyNoInteractions(mockPromptExposureReporter)
    }

    @Test
    fun whenEvaluatorIsSkippedThenNextEvaluatorIsCalled() = runTest {
        whenever(mockCompletionStore.isBlockedBy24HourWindow()).thenReturn(false)
        val evaluator1 = createMockEvaluator("first", 1, ModalEvaluator.EvaluationResult.Skipped)
        val evaluator2 = createMockEvaluator("second", 2, ModalEvaluator.EvaluationResult.ModalShown)
        whenever(mockPluginPoint.getPlugins()).thenReturn(listOf(evaluator1, evaluator2))

        bringAppToForeground()

        verify(evaluator1).evaluate()
        verify(evaluator2).evaluate()
        verify(mockCompletionStore).recordCompletion()
    }

    @Test
    fun whenAllEvaluatorsAreSkippedThenNoCompletionIsRecorded() = runTest {
        whenever(mockCompletionStore.isBlockedBy24HourWindow()).thenReturn(false)
        val evaluator1 = createMockEvaluator("first", 1, ModalEvaluator.EvaluationResult.Skipped)
        val evaluator2 = createMockEvaluator("second", 2, ModalEvaluator.EvaluationResult.Skipped)
        whenever(mockPluginPoint.getPlugins()).thenReturn(listOf(evaluator1, evaluator2))

        bringAppToForeground()

        verify(evaluator1).evaluate()
        verify(evaluator2).evaluate()
        verify(mockCompletionStore, never()).recordCompletion()
    }

    @Test
    fun whenEvaluatorsHaveDifferentPrioritiesThenTheyAreEvaluatedInPriorityOrder() = runTest {
        whenever(mockCompletionStore.isBlockedBy24HourWindow()).thenReturn(false)
        val lowPriorityEvaluator = createMockEvaluator("low", 10, ModalEvaluator.EvaluationResult.Skipped)
        val highPriorityEvaluator = createMockEvaluator("high", 1, ModalEvaluator.EvaluationResult.Skipped)
        val midPriorityEvaluator = createMockEvaluator("mid", 5, ModalEvaluator.EvaluationResult.ModalShown)

        // Return in unsorted order
        whenever(mockPluginPoint.getPlugins()).thenReturn(
            listOf(lowPriorityEvaluator, midPriorityEvaluator, highPriorityEvaluator),
        )

        bringAppToForeground()

        // High priority (1) should be evaluated first
        verify(highPriorityEvaluator).evaluate()
        // Mid priority (5) should be evaluated second and complete
        verify(midPriorityEvaluator).evaluate()
        // Low priority (10) should not be evaluated because mid completed
        verify(lowPriorityEvaluator, never()).evaluate()
        verify(mockCompletionStore).recordCompletion()
    }

    @Test
    fun whenNoEvaluatorsAvailableThenNoErrorOccurs() = runTest {
        whenever(mockCompletionStore.isBlockedBy24HourWindow()).thenReturn(false)
        whenever(mockPluginPoint.getPlugins()).thenReturn(emptyList())

        bringAppToForeground()

        verify(mockCompletionStore, never()).recordCompletion()
    }

    @Test
    fun whenMultipleEvaluatorsHaveSamePriorityThenBothAreEvaluatedInOrder() = runTest {
        whenever(mockCompletionStore.isBlockedBy24HourWindow()).thenReturn(false)
        val evaluator1 = createMockEvaluator("first", 1, ModalEvaluator.EvaluationResult.Skipped)
        val evaluator2 = createMockEvaluator("second", 1, ModalEvaluator.EvaluationResult.ModalShown)
        whenever(mockPluginPoint.getPlugins()).thenReturn(listOf(evaluator1, evaluator2))

        bringAppToForeground()

        verify(evaluator1).evaluate()
        verify(evaluator2).evaluate()
        verify(mockCompletionStore).recordCompletion()
    }

    @Test
    fun whenAppForegroundedThenOnlyAppResumeEvaluatorsAreCalled() = runTest {
        whenever(mockCompletionStore.isBlockedBy24HourWindow()).thenReturn(false)
        val appResumeEvaluator = createMockEvaluator("resume", 1, ModalEvaluator.EvaluationResult.Skipped, ModalTrigger.APP_RESUME)
        val ntpEvaluator = createMockEvaluator("ntp", 2, ModalEvaluator.EvaluationResult.Skipped, ModalTrigger.NTP_RENDER)
        whenever(mockPluginPoint.getPlugins()).thenReturn(listOf(appResumeEvaluator, ntpEvaluator))

        bringAppToForeground()

        verify(appResumeEvaluator).evaluate()
        verify(ntpEvaluator, never()).evaluate()
    }

    @Test
    fun whenNewTabPageShownThenOnlyNtpRenderEvaluatorsAreCalled() = runTest {
        whenever(mockCompletionStore.isBlockedBy24HourWindow()).thenReturn(false)
        val appResumeEvaluator = createMockEvaluator("resume", 1, ModalEvaluator.EvaluationResult.Skipped, ModalTrigger.APP_RESUME)
        val ntpEvaluator = createMockEvaluator("ntp", 2, ModalEvaluator.EvaluationResult.Skipped, ModalTrigger.NTP_RENDER)
        whenever(mockPluginPoint.getPlugins()).thenReturn(listOf(appResumeEvaluator, ntpEvaluator))
        openActivity(launcherIntent())

        testee.onNewTabPageShown()
        coroutinesTestRule.testScope.testScheduler.advanceUntilIdle()

        verify(ntpEvaluator).evaluate()
        verify(appResumeEvaluator, never()).evaluate()
    }

    @Test
    fun whenNewTabPageShownAndBlockedBy24HourWindowThenNoEvaluatorsAreCalled() = runTest {
        whenever(mockCompletionStore.isBlockedBy24HourWindow()).thenReturn(true)
        val ntpEvaluator = createMockEvaluator("ntp", 1, ModalEvaluator.EvaluationResult.ModalShown, ModalTrigger.NTP_RENDER)
        whenever(mockPluginPoint.getPlugins()).thenReturn(listOf(ntpEvaluator))
        openActivity(launcherIntent())

        testee.onNewTabPageShown()
        coroutinesTestRule.testScope.testScheduler.advanceUntilIdle()

        verify(ntpEvaluator, never()).evaluate()
        verify(mockCompletionStore, never()).recordCompletion()
    }

    @Test
    fun whenPromptsCoordinatorEnabledAndClaimRefusedThenNoEvaluatorsAreCalled() = runTest {
        whenever(mockPromptsCoordinator.isEnabled()).thenReturn(true)
        whenever(mockPromptsCoordinator.tryClaim(PromptType.MODAL)).thenReturn(false)
        val mockEvaluator = createMockEvaluator("test", 1)
        whenever(mockPluginPoint.getPlugins()).thenReturn(listOf(mockEvaluator))

        bringAppToForeground()

        verify(mockEvaluator, never()).evaluate()
        verify(mockCompletionStore, never()).recordCompletion()
        // The internal 24h window must not be consulted while the prompts-coordinator owns gating.
        verify(mockCompletionStore, never()).isBlockedBy24HourWindow()
    }

    @Test
    fun whenPromptsCoordinatorEnabledAndClaimGrantedThenInternal24HourWindowIsSkipped() = runTest {
        whenever(mockPromptsCoordinator.isEnabled()).thenReturn(true)
        whenever(mockPromptsCoordinator.tryClaim(PromptType.MODAL)).thenReturn(true)
        val mockEvaluator = createMockEvaluator("test", 1, ModalEvaluator.EvaluationResult.ModalShown)
        whenever(mockPluginPoint.getPlugins()).thenReturn(listOf(mockEvaluator))

        bringAppToForeground()

        verify(mockCompletionStore, never()).isBlockedBy24HourWindow()
        verify(mockEvaluator).evaluate()
        // Timestamps keep recording regardless of the flag so kill-switch flips stay seamless.
        verify(mockCompletionStore).recordCompletion()
        // Showing is terminal, so the gap is stamped here rather than at dismissal.
        verify(mockPromptsCoordinator).onClaimDone(PromptType.MODAL)
        verify(mockPromptsCoordinator, never()).onClaimCancelled(PromptType.MODAL)
    }

    @Test
    fun whenPromptsCoordinatorEnabledAndAllEvaluatorsSkipThenClaimIsCancelled() = runTest {
        whenever(mockPromptsCoordinator.isEnabled()).thenReturn(true)
        whenever(mockPromptsCoordinator.tryClaim(PromptType.MODAL)).thenReturn(true)
        val evaluator = createMockEvaluator("test", 1, ModalEvaluator.EvaluationResult.Skipped)
        whenever(mockPluginPoint.getPlugins()).thenReturn(listOf(evaluator))

        bringAppToForeground()

        verify(evaluator).evaluate()
        verify(mockPromptsCoordinator).onClaimCancelled(PromptType.MODAL)
        verify(mockCompletionStore, never()).recordCompletion()
    }

    @Test
    fun whenPromptsCoordinatorDisabledThenClaimIsNeverAttempted() = runTest {
        whenever(mockPromptsCoordinator.isEnabled()).thenReturn(false)
        whenever(mockCompletionStore.isBlockedBy24HourWindow()).thenReturn(false)
        val evaluator = createMockEvaluator("test", 1, ModalEvaluator.EvaluationResult.ModalShown)
        whenever(mockPluginPoint.getPlugins()).thenReturn(listOf(evaluator))

        bringAppToForeground()

        verify(mockPromptsCoordinator, never()).tryClaim(PromptType.MODAL)
        verify(mockCompletionStore).isBlockedBy24HourWindow()
        verify(mockCompletionStore).recordCompletion()
    }

    @Test
    fun whenEvaluatorThrowsThenTheModalClaimIsStillReleased() = runTest {
        whenever(mockPromptsCoordinator.isEnabled()).thenReturn(true)
        whenever(mockPromptsCoordinator.tryClaim(PromptType.MODAL)).thenReturn(true)
        val throwing = createMockEvaluator("throwing", 1)
        whenever(throwing.evaluate()).thenThrow(IllegalStateException("plugin blew up"))
        whenever(mockPluginPoint.getPlugins()).thenReturn(listOf(throwing))

        bringAppToForeground()

        // Evaluators are third-party plugin code: a throw must not strand the surface, which would
        // silently block every prompt for the rest of the process.
        verify(mockPromptsCoordinator).onClaimCancelled(PromptType.MODAL)
        verify(mockPromptsCoordinator, never()).onClaimDone(PromptType.MODAL)
    }

    @Test
    fun whenAppResumesWithoutLeavingTheForegroundThenEvaluatorsAreNotCalledAgain() = runTest {
        whenever(mockCompletionStore.isBlockedBy24HourWindow()).thenReturn(false)
        val mockEvaluator = createMockEvaluator("test", 1, ModalEvaluator.EvaluationResult.Skipped)
        whenever(mockPluginPoint.getPlugins()).thenReturn(listOf(mockEvaluator))
        bringAppToForeground()

        // A system dialog over the app, such as a runtime permission request, pauses it without stopping it.
        testee.onPause(mockLifecycleOwner)
        testee.onResume(mockLifecycleOwner)
        coroutinesTestRule.testScope.testScheduler.advanceUntilIdle()

        verify(mockEvaluator, times(1)).evaluate()
    }

    @Test
    fun whenAppReturnsFromTheBackgroundThenEvaluatorsAreCalledAgain() = runTest {
        whenever(mockCompletionStore.isBlockedBy24HourWindow()).thenReturn(false)
        val mockEvaluator = createMockEvaluator("test", 1, ModalEvaluator.EvaluationResult.Skipped)
        whenever(mockPluginPoint.getPlugins()).thenReturn(listOf(mockEvaluator))
        bringAppToForeground()

        leaveApp()
        returnToApp()

        verify(mockEvaluator, times(2)).evaluate()
    }

    @Test
    fun whenOpenedWithALinkThenNoEvaluatorIsCalledAndNothingIsClaimed() = runTest {
        whenever(mockPromptsCoordinator.isEnabled()).thenReturn(true)
        whenever(mockPromptsCoordinator.tryClaim(PromptType.MODAL)).thenReturn(true)
        val evaluator = createMockEvaluator("test", 1, ModalEvaluator.EvaluationResult.ModalShown)
        whenever(mockPluginPoint.getPlugins()).thenReturn(listOf(evaluator))

        bringAppToForeground(linkIntent())

        verify(evaluator, never()).evaluate()
        verify(mockPromptsCoordinator, never()).tryClaim(PromptType.MODAL)
        verify(mockCompletionStore, never()).recordCompletion()
    }

    @Test
    fun whenAppReturnsWithAnIntentDeliveredAfterTheProcessStartedThenNoEvaluatorIsCalled() = runTest {
        whenever(mockPromptsCoordinator.isEnabled()).thenReturn(true)
        whenever(mockPromptsCoordinator.tryClaim(PromptType.MODAL)).thenReturn(true)
        val evaluator = createMockEvaluator("test", 1, ModalEvaluator.EvaluationResult.Skipped)
        whenever(mockPluginPoint.getPlugins()).thenReturn(listOf(evaluator))
        bringAppToForeground()

        leaveApp()
        returnToApp(newIntent = linkIntent())

        verify(evaluator, times(1)).evaluate()
        verify(mockPromptsCoordinator, times(1)).tryClaim(PromptType.MODAL)
    }

    @Test
    fun whenAppLeavesTheForegroundBeforeTheArrivalSettlesThenNoEvaluatorIsCalled() = runTest {
        whenever(mockCompletionStore.isBlockedBy24HourWindow()).thenReturn(false)
        val evaluator = createMockEvaluator("test", 1, ModalEvaluator.EvaluationResult.Skipped)
        whenever(mockPluginPoint.getPlugins()).thenReturn(listOf(evaluator))

        testee.onStart(mockLifecycleOwner)
        coroutinesTestRule.testScope.testScheduler.advanceUntilIdle()
        stopProcess()
        coroutinesTestRule.testScope.testScheduler.advanceUntilIdle()

        verify(evaluator, never()).evaluate()
    }

    @Test
    fun whenSkippingOnIntentLaunchIsDisabledThenEvaluatorsAreCalledForALink() = runTest {
        feature.skipPromptsOnIntentLaunch().setRawStoredState(Toggle.State(false))
        whenever(mockCompletionStore.isBlockedBy24HourWindow()).thenReturn(false)
        val evaluator = createMockEvaluator("test", 1, ModalEvaluator.EvaluationResult.Skipped)
        whenever(mockPluginPoint.getPlugins()).thenReturn(listOf(evaluator))

        bringAppToForeground(linkIntent())

        verify(evaluator).evaluate()
    }

    @Test
    fun whenBothArrivalSkipsAreDisabledThenEvaluatorsAreCalledWithoutWaitingForTheArrival() = runTest {
        feature.skipPromptsOnIntentLaunch().setRawStoredState(Toggle.State(false))
        feature.skipPromptsOnQuickReturn().setRawStoredState(Toggle.State(false))
        whenever(mockCompletionStore.isBlockedBy24HourWindow()).thenReturn(false)
        val evaluator = createMockEvaluator("test", 1, ModalEvaluator.EvaluationResult.Skipped)
        whenever(mockPluginPoint.getPlugins()).thenReturn(listOf(evaluator))

        testee.onStart(mockLifecycleOwner)
        coroutinesTestRule.testScope.testScheduler.advanceUntilIdle()

        verify(evaluator).evaluate()
    }

    @Test
    fun whenAppReturnsWithinThirtyMinutesThenNoEvaluatorIsCalledAndNothingIsClaimed() = runTest {
        whenever(mockPromptsCoordinator.isEnabled()).thenReturn(true)
        whenever(mockPromptsCoordinator.tryClaim(PromptType.MODAL)).thenReturn(true)
        val evaluator = createMockEvaluator("test", 1, ModalEvaluator.EvaluationResult.Skipped)
        whenever(mockPluginPoint.getPlugins()).thenReturn(listOf(evaluator))
        bringAppToForeground()

        leaveApp()
        returnToApp(timeAwayMillis = TimeUnit.MINUTES.toMillis(29))

        verify(evaluator, times(1)).evaluate()
        verify(mockPromptsCoordinator, times(1)).tryClaim(PromptType.MODAL)
    }

    @Test
    fun whenAppReturnsAfterThirtyMinutesThenEvaluatorsAreCalled() = runTest {
        whenever(mockCompletionStore.isBlockedBy24HourWindow()).thenReturn(false)
        val evaluator = createMockEvaluator("test", 1, ModalEvaluator.EvaluationResult.Skipped)
        whenever(mockPluginPoint.getPlugins()).thenReturn(listOf(evaluator))
        bringAppToForeground()

        leaveApp()
        returnToApp(timeAwayMillis = TimeUnit.MINUTES.toMillis(30))

        verify(evaluator, times(2)).evaluate()
    }

    @Test
    fun whenRemoteConfigSetsAShorterMinimumTimeAwayThenItIsUsed() = runTest {
        feature.skipPromptsOnQuickReturn().setRawStoredState(Toggle.State(enable = true, settings = """{"minTimeAwaySeconds": 30}"""))
        whenever(mockCompletionStore.isBlockedBy24HourWindow()).thenReturn(false)
        val evaluator = createMockEvaluator("test", 1, ModalEvaluator.EvaluationResult.Skipped)
        whenever(mockPluginPoint.getPlugins()).thenReturn(listOf(evaluator))
        bringAppToForeground()

        leaveApp()
        returnToApp(timeAwayMillis = TimeUnit.MINUTES.toMillis(1))

        verify(evaluator, times(2)).evaluate()
    }

    @Test
    fun whenSkippingOnQuickReturnIsDisabledThenEvaluatorsAreCalledOnAQuickReturn() = runTest {
        feature.skipPromptsOnQuickReturn().setRawStoredState(Toggle.State(false))
        whenever(mockCompletionStore.isBlockedBy24HourWindow()).thenReturn(false)
        val evaluator = createMockEvaluator("test", 1, ModalEvaluator.EvaluationResult.Skipped)
        whenever(mockPluginPoint.getPlugins()).thenReturn(listOf(evaluator))
        bringAppToForeground()

        leaveApp()
        returnToApp(timeAwayMillis = 0)

        verify(evaluator, times(2)).evaluate()
    }

    @Test
    fun whenNewTabPageShownAfterAQuickReturnThenNoEvaluatorIsCalled() = runTest {
        whenever(mockCompletionStore.isBlockedBy24HourWindow()).thenReturn(false)
        val ntpEvaluator = createMockEvaluator("ntp", 1, ModalEvaluator.EvaluationResult.Skipped, ModalTrigger.NTP_RENDER)
        whenever(mockPluginPoint.getPlugins()).thenReturn(listOf(ntpEvaluator))
        bringAppToForeground()
        leaveApp()
        returnToApp(timeAwayMillis = TimeUnit.SECONDS.toMillis(30))

        testee.onNewTabPageShown()
        coroutinesTestRule.testScope.testScheduler.advanceUntilIdle()

        verify(ntpEvaluator, never()).evaluate()
    }

    @Test
    fun whenNewTabPageShownAfterOpeningWithALinkThenNoEvaluatorIsCalled() = runTest {
        whenever(mockCompletionStore.isBlockedBy24HourWindow()).thenReturn(false)
        val ntpEvaluator = createMockEvaluator("ntp", 1, ModalEvaluator.EvaluationResult.ModalShown, ModalTrigger.NTP_RENDER)
        whenever(mockPluginPoint.getPlugins()).thenReturn(listOf(ntpEvaluator))
        openActivity(linkIntent())

        testee.onNewTabPageShown()
        coroutinesTestRule.testScope.testScheduler.advanceUntilIdle()

        verify(ntpEvaluator, never()).evaluate()
    }

    private fun openActivity(intent: Intent) {
        activity = Robolectric.buildActivity(ComponentActivity::class.java, intent).create().start().resume()
    }

    private fun bringAppToForeground(intent: Intent = launcherIntent()) {
        openActivity(intent)
        testee.onStart(mockLifecycleOwner)
        testee.onResume(mockLifecycleOwner)
        coroutinesTestRule.testScope.testScheduler.advanceUntilIdle()
    }

    private fun returnToApp(
        newIntent: Intent? = null,
        timeAwayMillis: Long = TimeUnit.MINUTES.toMillis(60),
    ) {
        clock.elapsedRealtimeMillis += timeAwayMillis
        activity.start()
        testee.onStart(mockLifecycleOwner)
        coroutinesTestRule.testScope.testScheduler.advanceUntilIdle()
        newIntent?.let { activity.newIntent(it) }
        activity.resume()
        testee.onResume(mockLifecycleOwner)
        coroutinesTestRule.testScope.testScheduler.advanceUntilIdle()
    }

    private fun leaveApp() {
        activity.pause().stop()
        testee.onPause(mockLifecycleOwner)
        stopProcess()
    }

    private fun stopProcess() {
        arrivalClassifier.onStop(mockLifecycleOwner)
        testee.onStop(mockLifecycleOwner)
    }

    private fun launcherIntent() = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)

    private fun linkIntent() = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))

    private suspend fun createMockEvaluator(
        id: String,
        priority: Int,
        result: ModalEvaluator.EvaluationResult = ModalEvaluator.EvaluationResult.Skipped,
        trigger: ModalTrigger = ModalTrigger.APP_RESUME,
    ): ModalEvaluator {
        return mock<ModalEvaluator>().apply {
            whenever(this.evaluatorId).thenReturn(id)
            whenever(this.priority).thenReturn(priority)
            whenever(this.trigger).thenReturn(trigger)
            whenever(this.evaluate()).thenReturn(result)
        }
    }
}
