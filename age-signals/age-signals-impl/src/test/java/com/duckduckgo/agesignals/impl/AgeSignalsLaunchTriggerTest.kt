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

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Bundle
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.duckduckgo.agesignals.impl.AgeSignalsOutcome.Failed
import com.duckduckgo.agesignals.impl.AgeSignalsOutcome.NotApplicable
import com.duckduckgo.agesignals.impl.AgeSignalsOutcome.NotShared
import com.duckduckgo.agesignals.impl.AgeSignalsOutcome.Shared
import com.duckduckgo.agesignals.impl.AgeSignalsOutcome.UnknownStatus
import com.duckduckgo.agesignals.impl.AgeSignalsOutcome.VerificationRequired
import com.duckduckgo.agesignals.impl.AgeSignalsPixelName.CHECK
import com.duckduckgo.agesignals.impl.AgeSignalsPixelName.FIRST_RESULT
import com.duckduckgo.agesignals.impl.AgeSignalsPixelName.PROMPT_SHOWN
import com.duckduckgo.agesignals.impl.AgeSignalsPixelName.SHARED
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.statistics.pixels.Pixel.PixelParameter.PETAL
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Count
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Unique
import com.duckduckgo.app.statistics.pixels.Pixel.PixelValues.PETAL_RANDOMIZE
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.utils.CurrentTimeProvider
import com.duckduckgo.customtabs.api.CustomTabDetector
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle
import com.google.android.play.agesignals.AgeSharingConsentWrapperActivity
import com.google.android.play.agesignals.AgeSignalsAccessResult
import com.google.android.play.agesignals.AgeSignalsManager
import com.google.android.play.agesignals.AgeSignalsResult
import com.google.android.play.agesignals.ApplicableAgeFeaturesResult
import com.google.android.play.agesignals.model.AgeRangeSource
import com.google.android.play.agesignals.model.AgeSignalsStatus
import com.google.android.play.agesignals.model.ApplicableAgeFeature
import com.google.android.play.agesignals.testing.FakeAgeSignalsManager
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.kotlin.any
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.verifyNoMoreInteractions
import java.io.IOException
import java.time.LocalDateTime
import kotlin.time.Duration.Companion.days

@SuppressLint("DenyListedApi")
class AgeSignalsLaunchTriggerTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val feature = FakeFeatureToggleFactory.create(AgeSignalsFeature::class.java)
    private val checker = FakeChecker()
    private val pixel: Pixel = mock()
    private val customTabDetector = FakeCustomTabDetector()
    private val timeProvider = FixedTimeProvider()
    private lateinit var store: AgeSignalsStore
    private lateinit var trigger: AgeSignalsLaunchTrigger

    @Before
    fun setUp() {
        feature.self().setRawStoredState(Toggle.State(enable = true))
        val dataStore = PreferenceDataStoreFactory.create(
            scope = coroutineRule.testScope,
            produceFile = { tempFolder.newFile("age_signals.preferences_pb") },
        )
        store = RealAgeSignalsStore(dataStore, coroutineRule.testDispatcherProvider, timeProvider)
        trigger = newTrigger(checker)
    }

    private val uncaught = mutableListOf<Throwable>()
    private val crashReportingScope = CoroutineScope(coroutineRule.testDispatcher + CoroutineExceptionHandler { _, e -> uncaught += e })

    private fun newTrigger(
        checker: AgeSignalsChecker,
        store: AgeSignalsStore = this.store,
        scope: CoroutineScope = coroutineRule.testScope,
    ) = AgeSignalsLaunchTrigger(
        feature,
        checker,
        store,
        AgeSignalsPixels(pixel),
        scope,
        coroutineRule.testDispatcherProvider,
        customTabDetector,
        timeProvider,
    )

    @Test
    fun whenTwoActivitiesResumeThenTheCheckRunsOnce() {
        trigger.onActivityResumed(mock<Activity>())
        trigger.onActivityResumed(mock<Activity>())

        assertEquals(1, checker.runs)
    }

    @Test
    fun whenTheToggleIsOffThenTheCheckDoesNotRun() {
        feature.self().setRawStoredState(Toggle.State(enable = false))

        trigger.onActivityResumed(mock<Activity>())

        assertEquals(0, checker.runs)
    }

    @Test
    fun whenTheAppStartsInACustomTabThenTheCheckDoesNotRun() {
        customTabDetector.setCustomTab(true)

        trigger.onActivityResumed(mock<Activity>())

        assertEquals(0, checker.runs)
    }

    @Test
    fun whenTheAppStartsInACustomTabThenALaterResumeInTheSameProcessDoesNotRunTheCheck() {
        customTabDetector.setCustomTab(true)
        trigger.onActivityResumed(mock<Activity>())

        customTabDetector.setCustomTab(false)
        trigger.onActivityResumed(mock<Activity>())

        assertEquals(0, checker.runs)
    }

    @Test
    fun whenAFinalOutcomeIsStoredThenTheCheckDoesNotRun() = runTest {
        listOf(Shared, NotShared).forEach { outcome ->
            val checker = FakeChecker()
            store.record(outcome)

            newTrigger(checker).onActivityResumed(mock<Activity>())

            assertEquals("$outcome", 0, checker.runs)
        }
    }

    @Test
    fun whenAFinalFailureIsStoredThenTheCheckDoesNotRun() = runTest {
        store.record(Failed(Step.CHECK_SIGNALS, AgeSignalsError.APP_NOT_OWNED))

        trigger.onActivityResumed(mock<Activity>())

        assertEquals(0, checker.runs)
    }

    @Test
    fun whenNotApplicableWasStoredLessThan30DaysAgoThenTheCheckDoesNotRun() = runTest {
        store.record(NotApplicable)
        timeProvider.now = NOW + 29.days.inWholeMilliseconds

        trigger.onActivityResumed(mock<Activity>())

        assertEquals(0, checker.runs)
    }

    @Test
    fun whenNotApplicableWasStored30DaysAgoThenTheCheckRuns() = runTest {
        store.record(NotApplicable)
        timeProvider.now = NOW + 30.days.inWholeMilliseconds

        trigger.onActivityResumed(mock<Activity>())

        assertEquals(1, checker.runs)
    }

    @Test
    fun whenANonFinalOutcomeIsStoredThenTheCheckRuns() = runTest {
        listOf(VerificationRequired, UnknownStatus, AgeSignalsOutcome.NoSignal).forEach { outcome ->
            val checker = FakeChecker()
            store.record(outcome)

            newTrigger(checker).onActivityResumed(mock<Activity>())

            assertEquals("$outcome", 1, checker.runs)
        }
    }

    @Test
    fun whenOnlyAFailureIsStoredThenTheCheckRuns() = runTest {
        store.record(Failed(Step.REQUEST_ACCESS, AgeSignalsError.NETWORK_ERROR))

        trigger.onActivityResumed(mock<Activity>())

        assertEquals(1, checker.runs)
    }

    @Test
    fun whenNothingIsStoredThenTheCheckRuns() {
        trigger.onActivityResumed(mock<Activity>())

        assertEquals(1, checker.runs)
    }

    @Test
    fun whenTheActivityIsRecreatedThenTheCheckDoesNotRunAgain() {
        val first = mock<Activity>()
        trigger.onActivityResumed(first)
        trigger.onActivityPaused(first)
        trigger.onActivityDestroyed(first)

        trigger.onActivityResumed(mock<Activity>())

        assertEquals(1, checker.runs)
    }

    @Test
    fun whenTheCheckAsksForTheActivityThenItGetsTheOneResumedNow() {
        val first = mock<Activity>()
        val second = mock<Activity>()
        trigger.onActivityResumed(first)

        trigger.onActivityPaused(first)
        trigger.onActivityResumed(second)

        assertSame(second, checker.currentActivity!!())
    }

    @Test
    fun whenNoActivityIsResumedThenTheCheckGetsNoActivity() {
        val activity = mock<Activity>()
        trigger.onActivityResumed(activity)

        trigger.onActivityPaused(activity)

        assertNull(checker.currentActivity!!())
    }

    @Test
    fun whenAnotherActivityPausesThenTheResumedOneIsStillSupplied() {
        val resumed = mock<Activity>()
        trigger.onActivityResumed(resumed)

        trigger.onActivityPaused(mock<Activity>())

        assertSame(resumed, checker.currentActivity!!())
    }

    @Test
    fun whenTheConsentActivityOpensThenThePromptIsRecorded() = runTest {
        trigger.onActivityResumed(mock<Activity>())

        trigger.onActivityCreated(mock<AgeSharingConsentWrapperActivity>(), null)

        assertEquals(NOW, store.lastPromptShownAt())
    }

    @Test
    fun whenTheConsentActivityOpensWithTheToggleOffThenThePromptIsStillRecorded() = runTest {
        feature.self().setRawStoredState(Toggle.State(enable = false))

        trigger.onActivityCreated(mock<AgeSharingConsentWrapperActivity>(), null)

        assertEquals(NOW, store.lastPromptShownAt())
    }

    @Test
    fun whenTheConsentActivityIsRecreatedOrResumedThenNoPromptIsRecorded() = runTest {
        val consent = mock<AgeSharingConsentWrapperActivity>()

        trigger.onActivityCreated(consent, Bundle())
        trigger.onActivityResumed(consent)

        assertNull(store.lastPromptShownAt())
        verify(pixel, never()).fire(eq(PROMPT_SHOWN), any(), any(), any())
    }

    @Test
    fun whenOtherActivitiesOpenThenNoPromptIsRecorded() = runTest {
        trigger.onActivityCreated(mock<Activity>(), null)
        trigger.onActivityResumed(mock<Activity>())

        assertNull(store.lastPromptShownAt())
    }

    @Test
    fun whenTheLaunchRunReturnsSharedThenTheCheckFirstResultAndSharedPixelsFire() {
        checker.outcome = Shared

        trigger.onActivityResumed(mock<Activity>())

        verify(pixel).fire(eq(CHECK), eq(mapOf("result" to "success", PETAL to PETAL_RANDOMIZE)), any(), eq(Count))
        verify(pixel).fire(
            eq(FIRST_RESULT),
            eq(mapOf("result" to "shared", "access_requested" to "true", PETAL to PETAL_RANDOMIZE)),
            any(),
            eq(Unique()),
        )
        verify(pixel).fire(eq(SHARED), eq(mapOf(PETAL to PETAL_RANDOMIZE)), any(), eq(Unique()))
        verifyNoMoreInteractions(pixel)
    }

    @Test
    fun whenRequestAccessIsOffThenTheFirstResultPixelSaysAccessWasNotRequested() {
        feature.requestAccess().setRawStoredState(Toggle.State(enable = false))
        checker.outcome = VerificationRequired

        trigger.onActivityResumed(mock<Activity>())

        verify(pixel).fire(
            eq(FIRST_RESULT),
            eq(mapOf("result" to "verification_required", "access_requested" to "false", PETAL to PETAL_RANDOMIZE)),
            any(),
            eq(Unique()),
        )
    }

    @Test
    fun whenTheRecheckPolicySkipsTheCheckThenNoPixelFires() = runTest {
        store.record(NotApplicable)

        trigger.onActivityResumed(mock<Activity>())

        verifyNoInteractions(pixel)
    }

    @Test
    fun whenTheLaunchRunRecordsAFailureThenTheCheckPixelReportsTheErrorCode() {
        checker.outcome = Failed(Step.REQUEST_ACCESS, AgeSignalsError.TIMEOUT)

        trigger.onActivityResumed(mock<Activity>())

        verifyCheckPixel(mapOf("result" to "failure", "error_code" to "timeout", PETAL to PETAL_RANDOMIZE))
    }

    @Test
    fun whenTheLaunchRunHasNoActivityThenTheCheckPixelReportsActivityGone() {
        checker.outcome = Failed(Step.REQUEST_ACCESS, AgeSignalsError.ACTIVITY_GONE)

        trigger.onActivityResumed(mock<Activity>())

        verifyCheckPixel(mapOf("result" to "failure", "error_code" to "activity_gone", PETAL to PETAL_RANDOMIZE))
    }

    @Test
    fun whenTheAppStartsInACustomTabThenNoPixelFires() {
        customTabDetector.setCustomTab(true)

        trigger.onActivityResumed(mock<Activity>())

        verifyNoInteractions(pixel)
    }

    @Test
    fun whenTheToggleIsOffThenNoPixelFires() {
        feature.self().setRawStoredState(Toggle.State(enable = false))

        trigger.onActivityResumed(mock<Activity>())

        verifyNoInteractions(pixel)
    }

    @Test
    fun whenTheCheckerRunsOutsideTheLaunchTriggerThenNoPixelFires() = runTest {
        val realChecker = RealAgeSignalsChecker({ sharedManager() }, store, { true })

        val outcome = realChecker.check { mock<Activity>() }

        assertEquals(Shared, outcome)
        verifyNoInteractions(pixel)
    }

    @Test
    fun whenTheCheckThrowsThenTheLaunchDoesNotCrashAndNoPixelFires() {
        val throwing = object : AgeSignalsChecker {
            override suspend fun check(currentActivity: () -> Activity?): AgeSignalsOutcome = throw IOException("boom")
        }

        newTrigger(throwing, scope = crashReportingScope).onActivityResumed(mock<Activity>())

        assertEquals(emptyList<Throwable>(), uncaught)
        verifyNoInteractions(pixel)
    }

    @Test
    fun whenTheStoreThrowsThenNeitherTheCheckNorThePromptCrashesTheLaunch() {
        val failingStore: AgeSignalsStore = mock {
            onBlocking { lastOutcome() } doAnswer { throw IOException("boom") }
            onBlocking { recordPromptShown() } doAnswer { throw IOException("boom") }
        }
        val trigger = newTrigger(checker, failingStore, crashReportingScope)

        trigger.onActivityResumed(mock<Activity>())
        trigger.onActivityCreated(mock<AgeSharingConsentWrapperActivity>(), null)

        assertEquals(emptyList<Throwable>(), uncaught)
        assertEquals(0, checker.runs)
        verifyNoInteractions(pixel)
    }

    private fun sharedManager(): AgeSignalsManager = FakeAgeSignalsManager().apply {
        setNextApplicableAgeFeaturesResult(
            ApplicableAgeFeaturesResult.builder().setFeatures(setOf(ApplicableAgeFeature.MANDATORY_SHARING)).build(),
        )
        setNextAgeSignalsAccessResult(AgeSignalsAccessResult.builder().setAgeSignalsStatus(AgeSignalsStatus.SHARED).build())
        setNextAgeSignalsResult(AgeSignalsResult.builder().setAgeRangeSource(AgeRangeSource.TIER_A).build())
    }

    @Test
    fun whenTheConsentActivityOpensThenThePromptPixelFiresOnce() {
        feature.self().setRawStoredState(Toggle.State(enable = false))

        trigger.onActivityCreated(mock<AgeSharingConsentWrapperActivity>(), null)

        verify(pixel).fire(eq(PROMPT_SHOWN), eq(mapOf(PETAL to PETAL_RANDOMIZE)), any(), eq(Count))
        verifyNoMoreInteractions(pixel)
    }

    private fun verifyCheckPixel(parameters: Map<String, String>) {
        verify(pixel).fire(eq(CHECK), eq(parameters), any(), eq(Count))
        verifyNoMoreInteractions(pixel)
    }

    private class FakeChecker : AgeSignalsChecker {
        var runs = 0
        var currentActivity: (() -> Activity?)? = null
        var outcome: AgeSignalsOutcome = Shared

        override suspend fun check(currentActivity: () -> Activity?): AgeSignalsOutcome {
            runs++
            this.currentActivity = currentActivity
            return outcome
        }
    }

    private class FakeCustomTabDetector : CustomTabDetector {
        private var customTab = false
        override fun isCustomTab(): Boolean = customTab
        override fun setCustomTab(value: Boolean) {
            customTab = value
        }
    }

    private class FixedTimeProvider : CurrentTimeProvider {
        var now = NOW
        override fun currentTimeMillis(): Long = now
        override fun elapsedRealtime(): Long = now
        override fun localDateTimeNow(): LocalDateTime = LocalDateTime.MIN
    }

    private companion object {
        const val NOW = 5_000L
    }
}
