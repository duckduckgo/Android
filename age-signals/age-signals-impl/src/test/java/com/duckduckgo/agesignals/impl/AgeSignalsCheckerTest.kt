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
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.duckduckgo.agesignals.impl.AgeSignalsError.APP_NOT_OWNED
import com.duckduckgo.agesignals.impl.AgeSignalsError.INTERNAL_ERROR
import com.duckduckgo.agesignals.impl.AgeSignalsError.NETWORK_ERROR
import com.duckduckgo.agesignals.impl.AgeSignalsOutcome.Failed
import com.duckduckgo.agesignals.impl.AgeSignalsOutcome.NoSignal
import com.duckduckgo.agesignals.impl.AgeSignalsOutcome.NotApplicable
import com.duckduckgo.agesignals.impl.AgeSignalsOutcome.NotShared
import com.duckduckgo.agesignals.impl.AgeSignalsOutcome.Shared
import com.duckduckgo.agesignals.impl.AgeSignalsOutcome.UnknownStatus
import com.duckduckgo.agesignals.impl.AgeSignalsOutcome.VerificationRequired
import com.duckduckgo.agesignals.impl.Step.APPLICABLE_FEATURES
import com.duckduckgo.agesignals.impl.Step.CHECK_SIGNALS
import com.duckduckgo.agesignals.impl.Step.REQUEST_ACCESS
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.utils.CurrentTimeProvider
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.TaskCompletionSource
import com.google.android.gms.tasks.Tasks
import com.google.android.play.agesignals.AgeSignalsAccessRequest
import com.google.android.play.agesignals.AgeSignalsAccessResult
import com.google.android.play.agesignals.AgeSignalsException
import com.google.android.play.agesignals.AgeSignalsManager
import com.google.android.play.agesignals.AgeSignalsRequest
import com.google.android.play.agesignals.AgeSignalsResult
import com.google.android.play.agesignals.ApplicableAgeFeaturesRequest
import com.google.android.play.agesignals.ApplicableAgeFeaturesResult
import com.google.android.play.agesignals.model.AgeRangeSource
import com.google.android.play.agesignals.model.AgeSignalsStatus
import com.google.android.play.agesignals.model.ApplicableAgeFeature
import com.google.android.play.agesignals.testing.FakeAgeSignalsManager
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import java.io.File
import java.time.LocalDateTime
import kotlin.time.Duration.Companion.minutes

class AgeSignalsCheckerTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val activity: Activity = mock()
    private var manager: AgeSignalsManager = playManager()
    private lateinit var store: AgeSignalsStore
    private lateinit var checker: RealAgeSignalsChecker
    private var accessRequestEnabled = true

    @Before
    fun setUp() {
        val dataStore = PreferenceDataStoreFactory.create(
            scope = coroutineRule.testScope,
            produceFile = { File(tempFolder.newFolder(), "age_signals.preferences_pb") },
        )
        store = RealAgeSignalsStore(dataStore, coroutineRule.testDispatcherProvider, FakeTimeProvider())
        checker = RealAgeSignalsChecker({ manager }, store, { accessRequestEnabled })
    }

    @Test
    fun whenSharingIsNotMandatoryThenNotApplicableIsRecordedWithoutRequestingAccess() = runTest {
        val recording = use(RecordingManager(playManager(mandatorySharing = false)))

        checker.check { activity }

        assertEquals(FEATURES_ONLY, recording.calls)
        assertEquals(NotApplicable, store.lastOutcome()?.outcome)
        assertNull(store.lastFailure())
    }

    @Test
    fun whenAccessIsNotSharedThenItsStatusIsRecordedWithoutCheckingSignals() = runTest {
        mapOf(
            AgeSignalsStatus.NOT_SHARED to NotShared,
            AgeSignalsStatus.VERIFICATION_REQUIRED to VerificationRequired,
            AgeSignalsStatus.UNSPECIFIED to UnknownStatus,
        ).forEach { (status, outcome) ->
            val recording = use(RecordingManager(playManager(accessStatus = status)))

            checker.check { activity }

            assertEquals("$status", UP_TO_ACCESS, recording.calls)
            assertEquals("$status", outcome, store.lastOutcome()?.outcome)
        }
    }

    @Test
    fun whenAccessIsSharedThenSignalsAreCheckedAndSharedIsRecorded() = runTest {
        val recording = use(RecordingManager(playManager()))

        val returned = checker.check { activity }

        assertEquals(Shared, returned)
        assertEquals(ALL_CALLS, recording.calls)
        assertEquals(Shared, store.lastOutcome()?.outcome)
        assertNull(store.lastFailure())
    }

    @Test
    fun whenAccessIsRequestedThenTheRequestCarriesTheActivity() = runTest {
        val recording = use(RecordingManager(playManager()))

        checker.check { activity }

        assertSame(activity, recording.accessRequestActivity)
    }

    @Test
    fun whenAStepFailsThenTheFailureIsRecordedAndTheLastOutcomeIsKept() = runTest {
        listOf(
            APPLICABLE_FEATURES to APP_NOT_OWNED,
            REQUEST_ACCESS to NETWORK_ERROR,
            CHECK_SIGNALS to INTERNAL_ERROR,
        ).forEach { (step, error) ->
            manager = playManager(failure = step to error)

            val returned = checker.check { activity }

            assertEquals("$step", Failed(step, error), returned)
            assertEquals("$step", step to error, store.lastFailure()?.let { it.step to it.error })
            assertNull("$step", store.lastOutcome())
        }
    }

    @Test
    fun whenNoActivityIsAvailableToRequestAccessThenTheRunFailsWithActivityGoneAndAccessIsNotRequested() = runTest {
        val recording = use(RecordingManager(playManager()))

        val returned = checker.check { null }

        assertEquals(Failed(REQUEST_ACCESS, AgeSignalsError.ACTIVITY_GONE), returned)
        assertEquals(FEATURES_ONLY, recording.calls)
        assertNull(store.lastOutcome())
        assertEquals(LastFailure(REQUEST_ACCESS, AgeSignalsError.ACTIVITY_GONE, 1_000), store.lastFailure())
    }

    @Test
    fun whenTheActivityIsFinishingOrDestroyedThenTheRunFailsWithActivityGoneAndAccessIsNotRequested() = runTest {
        val finishing: Activity = mock { on { isFinishing } doReturn true }
        val destroyed: Activity = mock { on { isDestroyed } doReturn true }

        listOf(finishing, destroyed).forEach { activity ->
            val recording = use(RecordingManager(playManager()))

            checker.check { activity }

            assertEquals(FEATURES_ONLY, recording.calls)
            assertNull(store.lastOutcome())
            assertEquals(LastFailure(REQUEST_ACCESS, AgeSignalsError.ACTIVITY_GONE, 1_000), store.lastFailure())
        }
    }

    @Test
    fun whenTheActivityIsReadThenItIsReadOnlyOnceSharingIsKnownToBeMandatory() = runTest {
        var reads = 0
        use(playManager(mandatorySharing = false))
        checker.check { activity.also { reads++ } }
        assertEquals(0, reads)

        use(playManager())
        checker.check { activity.also { reads++ } }
        assertEquals(1, reads)
    }

    @Test
    fun whenAPlayCallOtherThanTheAccessRequestNeverAnswersThenTheRunRecordsATimeoutAtThatStep() = runTest {
        listOf(APPLICABLE_FEATURES, CHECK_SIGNALS).forEach { step ->
            use(HangingManager(step, playManager()))

            checker.check { activity }

            assertEquals("$step", LastFailure(step, AgeSignalsError.TIMEOUT, 1_000), store.lastFailure())
            assertNull("$step", store.lastOutcome())
        }
    }

    @Test
    fun whenTheUserTakesLongToAnswerTheConsentScreenThenTheAccessRequestKeepsWaitingAndRecordsTheAnswer() = runTest {
        val pendingAccess = TaskCompletionSource<AgeSignalsAccessResult>()
        use(
            object : AgeSignalsManager by playManager() {
                override fun requestAgeSignalsAccess(request: AgeSignalsAccessRequest): Task<AgeSignalsAccessResult> = pendingAccess.task
            },
        )

        val check = launch { checker.check { activity } }
        advanceTimeBy(10.minutes)
        assertFalse(check.isCompleted)
        assertNull(store.lastFailure())

        pendingAccess.setResult(AgeSignalsAccessResult.builder().setAgeSignalsStatus(AgeSignalsStatus.NOT_SHARED).build())
        runCurrent()
        assertTrue(check.isCompleted)
        assertEquals(NotShared, store.lastOutcome()?.outcome)
    }

    @Test
    fun whenAPlayCallTimesOutThenALaterCheckStillRuns() = runTest {
        use(HangingManager(APPLICABLE_FEATURES, playManager()))
        checker.check { activity }

        use(playManager(mandatorySharing = false))
        checker.check { activity }

        assertEquals(NotApplicable, store.lastOutcome()?.outcome)
    }

    @Test
    fun whenTwoChecksRunConcurrentlyThenTheSecondStartsAfterTheFirstEnds() = runTest {
        val pendingManager = use(PendingFeaturesManager(playManager()))

        val first = launch { checker.check { activity } }
        val second = launch { checker.check { activity } }
        runCurrent()
        assertEquals(1, pendingManager.pending.size)

        pendingManager.pending[0].setResult(NOT_MANDATORY)
        runCurrent()
        assertTrue(first.isCompleted)
        assertEquals(2, pendingManager.pending.size)

        pendingManager.pending[1].setResult(NOT_MANDATORY)
        runCurrent()
        assertTrue(second.isCompleted)
        assertEquals(NotApplicable, store.lastOutcome()?.outcome)
    }

    @Test
    fun whenAccessRequestIsDisabledThenSignalsAreCheckedWithoutRequestingAccessAndSharedIsRecorded() = runTest {
        accessRequestEnabled = false
        val recording = use(RecordingManager(playManager(accessStatus = AgeSignalsStatus.NOT_SHARED)))

        val returned = checker.check { null }

        assertEquals(Shared, returned)
        assertEquals(FEATURES_THEN_CHECK, recording.calls)
        assertEquals(Shared, store.lastOutcome()?.outcome)
    }

    @Test
    fun whenTheSignalsResultIsEmptyThenNoSignalIsRecordedWithOrWithoutTheAccessRequest() = runTest {
        listOf(true, false).forEach { requestAccess ->
            accessRequestEnabled = requestAccess
            use(playManager(signals = EMPTY_SIGNALS))

            val returned = checker.check { activity }

            assertEquals("requestAccess=$requestAccess", NoSignal, returned)
            assertEquals("requestAccess=$requestAccess", NoSignal, store.lastOutcome()?.outcome)
        }
    }

    @Test
    fun whenAccessRequestIsDisabledAndSharingIsNotMandatoryThenOnlyFeaturesAreQueried() = runTest {
        accessRequestEnabled = false
        val recording = use(RecordingManager(playManager(mandatorySharing = false)))

        checker.check { activity }

        assertEquals(FEATURES_ONLY, recording.calls)
        assertEquals(NotApplicable, store.lastOutcome()?.outcome)
    }

    @Test
    fun whenAccessRequestIsDisabledAndTheCheckFailsThenTheFailureIsRecordedAtTheCheckStep() = runTest {
        accessRequestEnabled = false
        use(playManager(failure = CHECK_SIGNALS to NETWORK_ERROR))

        val returned = checker.check { activity }

        assertEquals(Failed(CHECK_SIGNALS, NETWORK_ERROR), returned)
        assertNull(store.lastOutcome())
    }

    @Test
    fun whenAPlayTaskFailsWithAnotherExceptionThenAnUnknownFailureIsRecordedAtThatStep() = runTest {
        use(
            object : AgeSignalsManager by playManager() {
                override fun getApplicableAgeFeatures(request: ApplicableAgeFeaturesRequest): Task<ApplicableAgeFeaturesResult> =
                    Tasks.forException(IllegalStateException("boom"))
            },
        )

        val returned = checker.check { activity }

        assertEquals(Failed(APPLICABLE_FEATURES, AgeSignalsError.UNKNOWN), returned)
        assertEquals(APPLICABLE_FEATURES to AgeSignalsError.UNKNOWN, store.lastFailure()?.let { it.step to it.error })
        assertNull(store.lastOutcome())
    }

    @Test
    fun whenAPlayCallThrowsDirectlyThenAnUnknownFailureIsRecordedAtThatStep() = runTest {
        use(
            object : AgeSignalsManager by playManager() {
                override fun requestAgeSignalsAccess(request: AgeSignalsAccessRequest): Task<AgeSignalsAccessResult> =
                    throw SecurityException("boom")
            },
        )

        val returned = checker.check { activity }

        assertEquals(Failed(REQUEST_ACCESS, AgeSignalsError.UNKNOWN), returned)
    }

    private fun <T : AgeSignalsManager> use(manager: T): T = manager.also { this.manager = it }

    private fun playManager(
        mandatorySharing: Boolean = true,
        accessStatus: Int = AgeSignalsStatus.SHARED,
        failure: Pair<Step, AgeSignalsError>? = null,
        signals: AgeSignalsResult = WITH_SIGNAL,
    ): AgeSignalsManager = FakeAgeSignalsManager().apply {
        fun exceptionAt(step: Step) = failure?.takeIf { it.first == step }?.let { AgeSignalsException(requireNotNull(it.second.code)) }

        val features = if (mandatorySharing) setOf(ApplicableAgeFeature.MANDATORY_SHARING) else emptySet()
        exceptionAt(APPLICABLE_FEATURES)?.let { setNextApplicableAgeFeaturesException(it) }
            ?: setNextApplicableAgeFeaturesResult(ApplicableAgeFeaturesResult.builder().setFeatures(features).build())
        exceptionAt(REQUEST_ACCESS)?.let { setNextRequestAgeSignalsAccessException(it) }
            ?: setNextAgeSignalsAccessResult(AgeSignalsAccessResult.builder().setAgeSignalsStatus(accessStatus).build())
        exceptionAt(CHECK_SIGNALS)?.let { setNextAgeSignalsException(it) }
            ?: setNextAgeSignalsResult(signals)
    }

    private enum class Call { GET_APPLICABLE_FEATURES, REQUEST_ACCESS, CHECK_SIGNALS }

    private class RecordingManager(private val delegate: AgeSignalsManager) : AgeSignalsManager {
        val calls = mutableListOf<Call>()
        var accessRequestActivity: Activity? = null

        override fun getApplicableAgeFeatures(request: ApplicableAgeFeaturesRequest): Task<ApplicableAgeFeaturesResult> {
            calls += Call.GET_APPLICABLE_FEATURES
            return delegate.getApplicableAgeFeatures(request)
        }

        override fun requestAgeSignalsAccess(request: AgeSignalsAccessRequest): Task<AgeSignalsAccessResult> {
            calls += Call.REQUEST_ACCESS
            accessRequestActivity = request.activity()
            return delegate.requestAgeSignalsAccess(request)
        }

        override fun checkAgeSignals(request: AgeSignalsRequest): Task<AgeSignalsResult> {
            calls += Call.CHECK_SIGNALS
            return delegate.checkAgeSignals(request)
        }
    }

    private class HangingManager(private val hangAt: Step, private val delegate: AgeSignalsManager) : AgeSignalsManager {
        override fun getApplicableAgeFeatures(request: ApplicableAgeFeaturesRequest): Task<ApplicableAgeFeaturesResult> =
            if (hangAt == APPLICABLE_FEATURES) {
                TaskCompletionSource<ApplicableAgeFeaturesResult>().task
            } else {
                delegate.getApplicableAgeFeatures(
                    request,
                )
            }

        override fun requestAgeSignalsAccess(request: AgeSignalsAccessRequest): Task<AgeSignalsAccessResult> =
            if (hangAt == REQUEST_ACCESS) TaskCompletionSource<AgeSignalsAccessResult>().task else delegate.requestAgeSignalsAccess(request)

        override fun checkAgeSignals(request: AgeSignalsRequest): Task<AgeSignalsResult> =
            if (hangAt == CHECK_SIGNALS) TaskCompletionSource<AgeSignalsResult>().task else delegate.checkAgeSignals(request)
    }

    private class PendingFeaturesManager(delegate: AgeSignalsManager) : AgeSignalsManager by delegate {
        val pending = mutableListOf<TaskCompletionSource<ApplicableAgeFeaturesResult>>()

        override fun getApplicableAgeFeatures(request: ApplicableAgeFeaturesRequest): Task<ApplicableAgeFeaturesResult> =
            TaskCompletionSource<ApplicableAgeFeaturesResult>().also { pending += it }.task
    }

    private class FakeTimeProvider : CurrentTimeProvider {
        override fun currentTimeMillis(): Long = 1_000
        override fun elapsedRealtime(): Long = 1_000
        override fun localDateTimeNow(): LocalDateTime = LocalDateTime.MIN
    }

    private companion object {
        val FEATURES_ONLY = listOf(Call.GET_APPLICABLE_FEATURES)
        val UP_TO_ACCESS = listOf(Call.GET_APPLICABLE_FEATURES, Call.REQUEST_ACCESS)
        val FEATURES_THEN_CHECK = listOf(Call.GET_APPLICABLE_FEATURES, Call.CHECK_SIGNALS)
        val ALL_CALLS = listOf(Call.GET_APPLICABLE_FEATURES, Call.REQUEST_ACCESS, Call.CHECK_SIGNALS)
        val WITH_SIGNAL: AgeSignalsResult = AgeSignalsResult.builder().setAgeRangeSource(AgeRangeSource.TIER_A).build()
        val EMPTY_SIGNALS: AgeSignalsResult = AgeSignalsResult.builder().build()
        val NOT_MANDATORY: ApplicableAgeFeaturesResult = ApplicableAgeFeaturesResult.builder().setFeatures(emptySet()).build()
    }
}
