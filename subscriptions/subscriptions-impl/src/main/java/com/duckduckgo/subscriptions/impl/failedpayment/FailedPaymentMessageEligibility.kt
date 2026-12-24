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

import com.duckduckgo.common.utils.CurrentTimeProvider
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.subscriptions.api.SubscriptionStatus.GRACE_PERIOD
import com.duckduckgo.subscriptions.api.SubscriptionStatus.INACTIVE
import com.duckduckgo.subscriptions.impl.SubscriptionsFeature
import com.duckduckgo.subscriptions.impl.SubscriptionsManager
import com.duckduckgo.subscriptions.impl.billing.PlayBillingManager
import com.duckduckgo.subscriptions.impl.billing.PlaySubscription
import com.duckduckgo.subscriptions.impl.billing.PlaySubscriptionsResult
import com.duckduckgo.subscriptions.impl.failedpayment.FailedPaymentMessageEligibilityResult.Eligible
import com.duckduckgo.subscriptions.impl.failedpayment.FailedPaymentMessageEligibilityResult.Failure
import dev.zacsweers.metro.ContributesBinding
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

interface FailedPaymentMessageEligibility {
    suspend fun checkEligibility(): FailedPaymentMessageEligibilityResult

    suspend fun recordRequest(eligible: Eligible)
}

@ContributesBinding(AppScope::class)
class RealFailedPaymentMessageEligibility @Inject constructor(
    private val subscriptionsFeature: SubscriptionsFeature,
    private val settingsProvider: FailedPaymentMessageSettingsProvider,
    private val playBillingManager: PlayBillingManager,
    private val subscriptionsManager: SubscriptionsManager,
    private val store: FailedPaymentMessageStore,
    private val currentTimeProvider: CurrentTimeProvider,
    private val dispatcherProvider: DispatcherProvider,
) : FailedPaymentMessageEligibility {

    override suspend fun checkEligibility(): FailedPaymentMessageEligibilityResult = withContext(dispatcherProvider.io()) {
        decide()
    }

    override suspend fun recordRequest(eligible: Eligible) = withContext(dispatcherProvider.io()) {
        if (eligible.hasPaymentProblem) {
            store.lastRequestTimeMillis = currentTimeProvider.currentTimeMillis()
        }
    }

    private suspend fun decide(): FailedPaymentMessageEligibilityResult {
        val isFeatureEnabled = subscriptionsFeature.failedPaymentMessage().isEnabled()
        if (!isFeatureEnabled) {
            store.clear()
            return Failure.FeatureDisabled
        }

        val settings = settingsOrNull() ?: return Failure.SettingsUnavailable
        val playSubscriptions = playSubscriptionsOrNull() ?: return Failure.BillingUnavailable
        if (playSubscriptions.isEmpty()) {
            store.clear()
            return Failure.NoPlaySubscription
        }

        val isInAccountHold = playSubscriptions.any { subscription -> subscription.isSuspended }
        if (isInAccountHold && !settings.includeAccountHold) return Failure.AccountHoldExcluded

        val storedStatus = subscriptionsManager.subscriptionStatus()
        val isInGracePeriod = !isInAccountHold && storedStatus == GRACE_PERIOD
        val hasPaymentProblem = isInAccountHold || isInGracePeriod
        val isStoredStatusOutdated = !isInAccountHold && storedStatus == INACTIVE
        val today = currentTimeProvider.localDateTimeNow().toLocalDate()
        when {
            isInAccountHold -> saveFirstSeenDayIfMissing(today.minusDays(settings.gracePeriodDays.toLong()))
            isInGracePeriod -> saveFirstSeenDayIfMissing(today)
            !isStoredStatusOutdated -> store.clear()
        }

        val eligible = Eligible(hasPaymentProblem = hasPaymentProblem)
        val firstSeenDay = store.firstSeenDay ?: return eligible
        val dayNumber = dayNumber(firstSeenDay = firstSeenDay, today = today)
        val minInterval = settings.minIntervalForDay(dayNumber) ?: return Failure.OutsideSchedule
        if (!hasIntervalPassed(minInterval)) return Failure.TooSoon

        return eligible
    }

    private fun settingsOrNull(): FailedPaymentMessageSettings? {
        val result = settingsProvider.getSettings() as? FailedPaymentMessageSettingsResult.Success
        return result?.settings
    }

    private suspend fun playSubscriptionsOrNull(): List<PlaySubscription>? {
        val result = playBillingManager.getPlaySubscriptions() as? PlaySubscriptionsResult.Success
        return result?.subscriptions
    }

    private fun saveFirstSeenDayIfMissing(day: LocalDate) {
        if (store.firstSeenDay == null) {
            store.firstSeenDay = day
        }
    }

    private fun dayNumber(firstSeenDay: LocalDate, today: LocalDate): Int {
        val daysSinceFirstSeen = ChronoUnit.DAYS.between(firstSeenDay, today)
        return daysSinceFirstSeen.toInt() + 1
    }

    private fun hasIntervalPassed(minInterval: Duration): Boolean {
        val lastRequestTimeMillis = store.lastRequestTimeMillis ?: return true
        val timeSinceLastRequest = (currentTimeProvider.currentTimeMillis() - lastRequestTimeMillis).milliseconds
        return timeSinceLastRequest >= minInterval
    }
}
