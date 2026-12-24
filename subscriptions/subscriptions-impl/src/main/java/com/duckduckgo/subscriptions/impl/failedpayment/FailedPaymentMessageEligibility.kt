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
import com.duckduckgo.subscriptions.impl.PurchaseSyncResult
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
import kotlin.time.Duration.Companion.minutes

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

        val paymentState = paymentStateAfterSync(playSubscriptions)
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

    private suspend fun paymentStateAfterSync(playSubscriptions: List<PlaySubscription>): PaymentState {
        val paymentState = paymentStateOf(playSubscriptions)
        val hadPaymentProblem = store.firstSeenDay != null
        if (!hadPaymentProblem || paymentState.isPaymentProblem) return paymentState
        if (paymentState == PaymentState.SYNC_PENDING && !canSyncAgain()) return paymentState

        return when (syncLatestPurchase()) {
            PurchaseSyncResult.SYNCED -> {
                store.lastSyncTimeMillis = currentTimeProvider.currentTimeMillis()
                paymentStateOf(playSubscriptions)
            }
            PurchaseSyncResult.NOT_THIS_ACCOUNT -> PaymentState.NO_PROBLEM
            PurchaseSyncResult.PURCHASE_NOT_FOUND,
            PurchaseSyncResult.ALREADY_RUNNING,
            PurchaseSyncResult.FAILED,
            -> PaymentState.SYNC_PENDING
        }
    }

    private fun canSyncAgain(): Boolean {
        return hasIntervalPassed(since = store.lastSyncTimeMillis, minInterval = MIN_SYNC_INTERVAL)
    }

    private suspend fun syncLatestPurchase(): PurchaseSyncResult {
        val purchaseToken = latestPurchaseTokenOrNull() ?: return PurchaseSyncResult.PURCHASE_NOT_FOUND
        return subscriptionsManager.syncPurchase(purchaseToken)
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
            SubscriptionStatus.INACTIVE, SubscriptionStatus.EXPIRED -> PaymentState.SYNC_PENDING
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
            PaymentState.SYNC_PENDING -> Unit
            PaymentState.NO_PROBLEM -> store.clear()
        }
    }

    private fun checkSchedule(
        settings: FailedPaymentMessageSettings,
        paymentState: PaymentState,
        today: LocalDate,
    ): FailedPaymentMessageEligibilityResult {
        val eligible = Eligible(hasPaymentProblem = paymentState.isPaymentProblem)
        val firstSeenDay = store.firstSeenDay ?: return eligible
        val dayNumber = dayNumber(firstSeenDay = firstSeenDay, today = today)
        val minInterval = settings.minIntervalForDay(dayNumber) ?: return Failure.OutsideSchedule
        if (!hasIntervalPassed(since = store.lastRequestTimeMillis, minInterval = minInterval)) return Failure.TooSoon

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

    private fun hasIntervalPassed(since: Long?, minInterval: Duration): Boolean {
        if (since == null) return true

        val elapsed = (currentTimeProvider.currentTimeMillis() - since).milliseconds
        return elapsed >= minInterval
    }

    private enum class PaymentState(val isPaymentProblem: Boolean) {
        ACCOUNT_HOLD(isPaymentProblem = true),
        GRACE_PERIOD(isPaymentProblem = true),
        SYNC_PENDING(isPaymentProblem = false),
        NO_PROBLEM(isPaymentProblem = false),
    }

    private companion object {
        val MIN_SYNC_INTERVAL = 5.minutes
    }
}
