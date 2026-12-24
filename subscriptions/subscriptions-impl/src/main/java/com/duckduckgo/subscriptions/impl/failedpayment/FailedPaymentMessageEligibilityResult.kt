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

sealed interface FailedPaymentMessageEligibilityResult {
    data class Eligible(val hasPaymentProblem: Boolean) : FailedPaymentMessageEligibilityResult

    sealed interface Failure : FailedPaymentMessageEligibilityResult {
        data object FeatureDisabled : Failure

        data object SettingsUnavailable : Failure

        data object BillingUnavailable : Failure

        data object NoPlaySubscription : Failure

        data object AccountHoldExcluded : Failure

        data object TooSoon : Failure

        data object OutsideSchedule : Failure
    }
}
