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

package com.duckduckgo.subscriptions.impl.failedpayment

import kotlin.time.Duration

sealed interface FailedPaymentMessageSettingsResult {
    data class Success(val settings: FailedPaymentMessageSettings) : FailedPaymentMessageSettingsResult

    sealed interface Failure : FailedPaymentMessageSettingsResult {
        data object NoSettings : Failure

        data object UnreadableSettings : Failure

        data object NoSchedule : Failure

        data object InvalidSchedule : Failure

        data object NoGracePeriodDays : Failure

        data object InvalidGracePeriodDays : Failure
    }
}

data class FailedPaymentMessageSettings(
    val includeAccountHold: Boolean,
    val gracePeriodDays: Int,
    val schedule: List<FailedPaymentMessageScheduleRange>,
) {
    fun minIntervalForDay(day: Int): Duration? {
        val range = schedule.firstOrNull { range -> day in range.days }
        return range?.minInterval
    }
}

data class FailedPaymentMessageScheduleRange(
    val days: IntRange,
    val minInterval: Duration,
)
