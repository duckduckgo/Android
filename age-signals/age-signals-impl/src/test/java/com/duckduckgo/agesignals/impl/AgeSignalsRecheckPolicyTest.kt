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

import com.duckduckgo.agesignals.impl.AgeSignalsOutcome.NotApplicable
import com.duckduckgo.agesignals.impl.AgeSignalsOutcome.NotShared
import com.duckduckgo.agesignals.impl.AgeSignalsOutcome.Shared
import com.duckduckgo.agesignals.impl.AgeSignalsOutcome.UnknownStatus
import com.duckduckgo.agesignals.impl.AgeSignalsOutcome.VerificationRequired
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.days

class AgeSignalsRecheckPolicyTest {

    @Test
    fun whenNothingIsStoredThenTheCheckRuns() {
        assertTrue(AgeSignalsRecheckPolicy.shouldCheck(null, null, NOW))
    }

    @Test
    fun whenAFinalOutcomeIsStoredThenTheCheckNeverRunsAgain() {
        listOf(Shared, NotShared).forEach { outcome ->
            assertFalse("$outcome", AgeSignalsRecheckPolicy.shouldCheck(LastOutcome(outcome, 0), null, NOW))
        }
    }

    @Test
    fun whenAFinalOutcomeIsFollowedByAFailureThenTheCheckStillNeverRunsAgain() {
        val failure = LastFailure(Step.CHECK_SIGNALS, AgeSignalsError.NETWORK_ERROR, NOW)

        assertFalse(AgeSignalsRecheckPolicy.shouldCheck(LastOutcome(Shared, 0), failure, NOW))
    }

    @Test
    fun whenAnOutcomeThatRetriesEveryLaunchIsStoredThenTheCheckRuns() {
        listOf(VerificationRequired, UnknownStatus, AgeSignalsOutcome.NoSignal).forEach { outcome ->
            assertTrue("$outcome", AgeSignalsRecheckPolicy.shouldCheck(LastOutcome(outcome, NOW), null, NOW))
        }
    }

    @Test
    fun whenNotApplicableIsYoungerThan30DaysThenTheCheckDoesNotRun() {
        val storedAt = NOW - 30.days.inWholeMilliseconds + 1

        assertFalse(AgeSignalsRecheckPolicy.shouldCheck(LastOutcome(NotApplicable, storedAt), null, NOW))
    }

    @Test
    fun whenNotApplicableIs30DaysOldThenTheCheckRuns() {
        val storedAt = NOW - 30.days.inWholeMilliseconds

        assertTrue(AgeSignalsRecheckPolicy.shouldCheck(LastOutcome(NotApplicable, storedAt), null, NOW))
    }

    @Test
    fun whenAppNotOwnedOrDeviceNotSupportedIsStoredThenTheCheckNeverRunsAgain() {
        listOf(AgeSignalsError.APP_NOT_OWNED, AgeSignalsError.DEVICE_NOT_SUPPORTED).forEach { error ->
            val failure = LastFailure(Step.CHECK_SIGNALS, error, 0)

            assertFalse("$error", AgeSignalsRecheckPolicy.shouldCheck(LastOutcome(VerificationRequired, NOW), failure, NOW))
        }
    }

    @Test
    fun whenAnyOtherFailureIsStoredThenTheCheckRuns() {
        val finalErrors = setOf(AgeSignalsError.APP_NOT_OWNED, AgeSignalsError.DEVICE_NOT_SUPPORTED)
        (AgeSignalsError.entries - finalErrors).forEach { error ->
            val failure = LastFailure(Step.APPLICABLE_FEATURES, error, NOW)

            assertTrue("$error", AgeSignalsRecheckPolicy.shouldCheck(null, failure, NOW))
        }
    }

    private companion object {
        val NOW = 100.days.inWholeMilliseconds
    }
}
