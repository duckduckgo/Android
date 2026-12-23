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

import com.duckduckgo.agesignals.impl.AgeSignalsOutcome.Failed
import com.duckduckgo.agesignals.impl.AgeSignalsOutcome.NotApplicable
import kotlin.time.Duration.Companion.days

internal object AgeSignalsRecheckPolicy {
    /**
     * The launch check never runs again once a final outcome or a final failure is stored. After [NotApplicable] it waits
     * 30 days, because a region can start requiring age signals without the user moving. Anything else runs again.
     */
    fun shouldCheck(lastOutcome: LastOutcome?, lastFailure: LastFailure?, now: Long): Boolean {
        if (lastOutcome?.outcome?.isFinal == true) return false
        if (lastFailure != null && Failed(lastFailure.step, lastFailure.error).isFinal) return false
        if (lastOutcome?.outcome == NotApplicable && now - lastOutcome.outcomeAt < NOT_APPLICABLE_RECHECK_MILLIS) return false
        return true
    }

    private val NOT_APPLICABLE_RECHECK_MILLIS = 30.days.inWholeMilliseconds
}
