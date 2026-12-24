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
import com.duckduckgo.subscriptions.api.SubscriptionStatus
import com.duckduckgo.subscriptions.impl.SubscriptionsFeature
import com.duckduckgo.subscriptions.impl.SubscriptionsManager
import com.duckduckgo.subscriptions.impl.billing.LatestPurchaseResult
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

        val paymentState = paymentStateAfterSyncIfNeeded(playSubscriptions)
        if (paymentState == PaymentState.ACCOUNT_HOLD && !settings.includeAccountHold) return Failure.AccountHoldExcluded

        val today = currentTimeProvider.localDateTimeNow().toLocalDate()
        updateFirstSeenDay(
            paymentState = paymentState,
            gracePeriodDays = settings.gracePeriodDays,
            today = today,
        )
        return checkSchedule(
            settings = settings,
            paymentState = paymentState,
            today = today,
        )
    }

    private suspend fun paymentStateAfterSyncIfNeeded(playSubscriptions: List<PlaySubscription>): PaymentState {
        val paymentState = paymentStateOf(playSubscriptions)
        if (!shouldSyncPurchase(paymentState)) return paymentState

        val purchaseToken = latestPurchaseTokenOrNull() ?: return paymentState
        subscriptionsManager.syncPurchase(purchaseToken)
        return paymentStateOf(playSubscriptions)
    }

    private fun shouldSyncPurchase(paymentState: PaymentState): Boolean {
        val isStoredStatusOutdated = paymentState == PaymentState.STORED_STATUS_OUTDATED
        val hadPaymentProblem = store.firstSeenDay != null
        return isStoredStatusOutdated && hadPaymentProblem
    }

    private suspend fun latestPurchaseTokenOrNull(): String? {
        val result = playBillingManager.getLatestPurchase().result as? LatestPurchaseResult.Present
        return result?.purchase?.purchaseToken
    }

    private suspend fun paymentStateOf(playSubscriptions: List<PlaySubscription>): PaymentState {
        val isInAccountHold = playSubscriptions.any { subscription -> subscription.isSuspended }
        if (isInAccountHold) return PaymentState.ACCOUNT_HOLD

        return when (subscriptionsManager.subscriptionStatus()) {
            SubscriptionStatus.GRACE_PERIOD -> PaymentState.GRACE_PERIOD
            SubscriptionStatus.INACTIVE -> PaymentState.STORED_STATUS_OUTDATED
            else -> PaymentState.NO_PROBLEM
        }
    }

    private fun updateFirstSeenDay(
        paymentState: PaymentState,
        gracePeriodDays: Int,
        today: LocalDate,
    ) {
        when (paymentState) {
            PaymentState.ACCOUNT_HOLD -> saveFirstSeenDayIfMissing(today.minusDays(gracePeriodDays.toLong()))
            PaymentState.GRACE_PERIOD -> saveFirstSeenDayIfMissing(today)
            PaymentState.STORED_STATUS_OUTDATED -> Unit
            PaymentState.NO_PROBLEM -> store.clear()
        }
    }

    private fun checkSchedule(
        settings: FailedPaymentMessageSettings,
        paymentState: PaymentState,
        today: LocalDate,
    ): FailedPaymentMessageEligibilityResult {
        val hasPaymentProblem = paymentState == PaymentState.ACCOUNT_HOLD || paymentState == PaymentState.GRACE_PERIOD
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

    private enum class PaymentState {
        ACCOUNT_HOLD,
        GRACE_PERIOD,
        STORED_STATUS_OUTDATED,
        NO_PROBLEM,
    }
}
