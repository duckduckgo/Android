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
import com.duckduckgo.agesignals.impl.AgeSignalsOutcome.NoSignal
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
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Unique
import com.duckduckgo.app.statistics.pixels.Pixel.PixelValues.PETAL_RANDOMIZE
import javax.inject.Inject

enum class AgeSignalsPixelName(override val pixelName: String) : Pixel.PixelName {
    CHECK("m_age_signals_check"),
    PROMPT_SHOWN("m_age_signals_prompt_shown"),
    FIRST_RESULT("m_age_signals_first_result"),
    SHARED("m_age_signals_shared"),
}

class AgeSignalsPixels @Inject constructor(
    private val pixel: Pixel,
) {

    fun fireCheck(outcome: AgeSignalsOutcome) {
        val result = when (outcome) {
            is Failed -> mapOf(PARAM_RESULT to FAILURE, PARAM_ERROR_CODE to outcome.error.pixelValue)
            UnknownStatus -> mapOf(PARAM_RESULT to FAILURE, PARAM_ERROR_CODE to UNKNOWN_STATUS)
            else -> mapOf(PARAM_RESULT to SUCCESS)
        }
        pixel.fire(CHECK, result + RANDOMIZED_TIMESTAMP)
    }

    fun fireFirstResult(outcome: AgeSignalsOutcome, accessRequested: Boolean) {
        val result = when (outcome) {
            VerificationRequired -> "verification_required"
            NoSignal -> "no_signal"
            Shared -> "shared"
            NotShared -> "not_shared"
            NotApplicable, UnknownStatus, is Failed -> null
        } ?: return
        val parameters = mapOf(PARAM_RESULT to result, PARAM_ACCESS_REQUESTED to accessRequested.toString())
        pixel.fire(FIRST_RESULT, parameters + RANDOMIZED_TIMESTAMP, type = Unique())
        if (outcome == Shared) pixel.fire(SHARED, RANDOMIZED_TIMESTAMP, type = Unique())
    }

    fun firePromptShown() {
        pixel.fire(PROMPT_SHOWN, RANDOMIZED_TIMESTAMP)
    }

    companion object {
        const val PARAM_RESULT = "result"
        const val PARAM_ERROR_CODE = "error_code"
        const val PARAM_ACCESS_REQUESTED = "access_requested"
        const val SUCCESS = "success"
        const val FAILURE = "failure"
        const val UNKNOWN_STATUS = "unknown_status"
        private val RANDOMIZED_TIMESTAMP = mapOf(PETAL to PETAL_RANDOMIZE)
    }
}
