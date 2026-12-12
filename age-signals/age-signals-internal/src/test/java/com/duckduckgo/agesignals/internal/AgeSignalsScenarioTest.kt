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

package com.duckduckgo.agesignals.internal

import android.app.Activity
import com.duckduckgo.agesignals.impl.AgeSignalsError.APP_NOT_OWNED
import com.duckduckgo.agesignals.impl.AgeSignalsError.INTERNAL_ERROR
import com.duckduckgo.agesignals.impl.AgeSignalsError.NETWORK_ERROR
import com.duckduckgo.agesignals.impl.AgeSignalsFlow
import com.duckduckgo.agesignals.impl.AgeSignalsOutcome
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
import com.duckduckgo.agesignals.internal.AgeSignalsScenario.APP_NOT_OWNED_AT_ACCESS
import com.duckduckgo.agesignals.internal.AgeSignalsScenario.APP_NOT_OWNED_AT_CHECK
import com.duckduckgo.agesignals.internal.AgeSignalsScenario.APP_NOT_OWNED_AT_FEATURES
import com.duckduckgo.agesignals.internal.AgeSignalsScenario.INTERNAL_ERROR_AT_ACCESS
import com.duckduckgo.agesignals.internal.AgeSignalsScenario.INTERNAL_ERROR_AT_CHECK
import com.duckduckgo.agesignals.internal.AgeSignalsScenario.INTERNAL_ERROR_AT_FEATURES
import com.duckduckgo.agesignals.internal.AgeSignalsScenario.NETWORK_ERROR_AT_ACCESS
import com.duckduckgo.agesignals.internal.AgeSignalsScenario.NETWORK_ERROR_AT_CHECK
import com.duckduckgo.agesignals.internal.AgeSignalsScenario.NETWORK_ERROR_AT_FEATURES
import com.duckduckgo.agesignals.internal.AgeSignalsScenario.NOT_APPLICABLE
import com.duckduckgo.agesignals.internal.AgeSignalsScenario.NOT_SHARED
import com.duckduckgo.agesignals.internal.AgeSignalsScenario.SHARED
import com.duckduckgo.agesignals.internal.AgeSignalsScenario.SHARED_EMPTY_RESULT
import com.duckduckgo.agesignals.internal.AgeSignalsScenario.UNKNOWN_STATUS
import com.duckduckgo.agesignals.internal.AgeSignalsScenario.VERIFICATION_REQUIRED
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.mockito.kotlin.mock

class AgeSignalsScenarioTest {

    private val activity: Activity = mock()

    @Test
    fun whenEachFakeScenarioRunsThroughTheFlowThenItReturnsItsExpectedOutcome() = runTest {
        val expected: Map<AgeSignalsScenario, AgeSignalsOutcome> = mapOf(
            NOT_APPLICABLE to NotApplicable,
            NOT_SHARED to NotShared,
            VERIFICATION_REQUIRED to VerificationRequired,
            SHARED to Shared,
            SHARED_EMPTY_RESULT to NoSignal,
            UNKNOWN_STATUS to UnknownStatus,
            APP_NOT_OWNED_AT_FEATURES to Failed(APPLICABLE_FEATURES, APP_NOT_OWNED),
            NETWORK_ERROR_AT_FEATURES to Failed(APPLICABLE_FEATURES, NETWORK_ERROR),
            INTERNAL_ERROR_AT_FEATURES to Failed(APPLICABLE_FEATURES, INTERNAL_ERROR),
            APP_NOT_OWNED_AT_ACCESS to Failed(REQUEST_ACCESS, APP_NOT_OWNED),
            NETWORK_ERROR_AT_ACCESS to Failed(REQUEST_ACCESS, NETWORK_ERROR),
            INTERNAL_ERROR_AT_ACCESS to Failed(REQUEST_ACCESS, INTERNAL_ERROR),
            APP_NOT_OWNED_AT_CHECK to Failed(CHECK_SIGNALS, APP_NOT_OWNED),
            NETWORK_ERROR_AT_CHECK to Failed(CHECK_SIGNALS, NETWORK_ERROR),
            INTERNAL_ERROR_AT_CHECK to Failed(CHECK_SIGNALS, INTERNAL_ERROR),
        )
        assertEquals((AgeSignalsScenario.entries - AgeSignalsScenario.REAL_PLAY).toSet(), expected.keys)

        expected.forEach { (scenario, outcome) ->
            assertEquals("$scenario", outcome, AgeSignalsFlow.run(scenario.fake!!.toFakeManager()) { activity })
        }
    }
}
