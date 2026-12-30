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

import android.annotation.SuppressLint
import com.android.billingclient.api.Purchase
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.utils.CurrentTimeProvider
import com.duckduckgo.data.store.api.FakeSharedPreferencesProvider
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle.State
import com.duckduckgo.subscriptions.api.SubscriptionStatus
import com.duckduckgo.subscriptions.api.SubscriptionStatus.AUTO_RENEWABLE
import com.duckduckgo.subscriptions.api.SubscriptionStatus.EXPIRED
import com.duckduckgo.subscriptions.api.SubscriptionStatus.GRACE_PERIOD
import com.duckduckgo.subscriptions.api.SubscriptionStatus.INACTIVE
import com.duckduckgo.subscriptions.api.SubscriptionStatus.UNKNOWN
import com.duckduckgo.subscriptions.api.SubscriptionStatus.WAITING
import com.duckduckgo.subscriptions.impl.PurchaseSyncResult
import com.duckduckgo.subscriptions.impl.SubscriptionsFeature
import com.duckduckgo.subscriptions.impl.SubscriptionsManager
import com.duckduckgo.subscriptions.impl.billing.BillingConnect
import com.duckduckgo.subscriptions.impl.billing.LatestPurchaseLookup
import com.duckduckgo.subscriptions.impl.billing.LatestPurchaseResult
import com.duckduckgo.subscriptions.impl.billing.PlayBillingManager
import com.duckduckgo.subscriptions.impl.billing.PlaySubscription
import com.duckduckgo.subscriptions.impl.billing.PlaySubscriptionsResult
import com.duckduckgo.subscriptions.impl.failedpayment.FailedPaymentMessageEligibilityResult.Eligible
import com.duckduckgo.subscriptions.impl.failedpayment.FailedPaymentMessageEligibilityResult.Failure
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlin.time.Duration.Companion.hours

@SuppressLint("DenyListedApi")
class RealFailedPaymentMessageEligibilityTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val subscriptionsFeature: SubscriptionsFeature = FakeFeatureToggleFactory.create(SubscriptionsFeature::class.java)
    private val settingsProvider: FailedPaymentMessageSettingsProvider = mock()
    private val playBillingManager: PlayBillingManager = mock()
    private val subscriptionsManager: SubscriptionsManager = mock()
    private val store = FailedPaymentMessageStore(FakeSharedPreferencesProvider())
    private val timeProvider = FakeTimeProvider()
    private val latestPurchase: Purchase = mock { on { purchaseToken } doReturn "latest purchase token" }

    private val testee = RealFailedPaymentMessageEligibility(
        subscriptionsFeature = subscriptionsFeature,
        settingsProvider = settingsProvider,
        playBillingManager = playBillingManager,
        subscriptionsManager = subscriptionsManager,
        store = store,
        currentTimeProvider = timeProvider,
        dispatcherProvider = coroutineRule.testDispatcherProvider,
    )

    @Before
    fun setUp() = runTest {
        givenFeatureEnabled(true)
        givenIncludeAccountHold(true)
        givenActiveSubscription()
        givenLatestPurchase(LatestPurchaseResult.Present(latestPurchase))
        givenStatus(AUTO_RENEWABLE)
        givenSyncResult(PurchaseSyncResult.SYNCED)
    }

    @Test
    fun whenFeatureDisabledThenFeatureDisabledAndValuesCleared() = runTest {
        givenStoredValues()
        givenFeatureEnabled(false)

        assertEquals(Failure.FeatureDisabled, testee.checkEligibility())
        assertValuesCleared()
    }

    @Test
    fun whenSettingsNotAvailableThenSettingsUnavailableAndValuesKept() = runTest {
        givenStoredValues()
        whenever(settingsProvider.getSettings()).thenReturn(FailedPaymentMessageSettingsResult.Failure.InvalidSchedule)

        assertEquals(Failure.SettingsUnavailable, testee.checkEligibility())
        assertValuesKept()
    }

    @Test
    fun whenNoPlaySubscriptionThenNoPlaySubscriptionAndValuesCleared() = runTest {
        givenStoredValues()
        givenPlaySubscriptions()

        assertEquals(Failure.NoPlaySubscription, testee.checkEligibility())
        assertValuesCleared()
    }

    @Test
    fun whenBillingUnavailableThenBillingUnavailableAndValuesKept() = runTest {
        givenStoredValues()
        whenever(playBillingManager.getPlaySubscriptions()).thenReturn(PlaySubscriptionsResult.Unavailable)

        assertEquals(Failure.BillingUnavailable, testee.checkEligibility())
        assertValuesKept()
    }

    @Test
    fun whenAccountHoldExcludedAndSuspendedThenAccountHoldExcludedAndValuesKept() = runTest {
        givenStoredValues()
        givenIncludeAccountHold(false)
        givenSuspendedSubscription()

        assertEquals(Failure.AccountHoldExcluded, testee.checkEligibility())
        assertValuesKept()
    }

    @Test
    fun whenAccountHoldExcludedAndInGracePeriodThenEligible() = runTest {
        givenIncludeAccountHold(false)
        givenStatus(GRACE_PERIOD)

        assertEquals(Eligible(hasPaymentProblem = true), testee.checkEligibility())
    }

    @Test
    fun whenGracePeriodFirstSeenThenEligibleAndFirstSeenDayIsToday() = runTest {
        givenStatus(GRACE_PERIOD)

        assertEquals(Eligible(hasPaymentProblem = true), testee.checkEligibility())
        assertEquals(LocalDate.of(2026, 3, 10), store.firstSeenDay)
    }

    @Test
    fun whenAccountHoldFirstSeenThenEligibleAndFirstSeenDayIsGracePeriodDaysAgo() = runTest {
        givenSuspendedSubscription()

        assertEquals(Eligible(hasPaymentProblem = true), testee.checkEligibility())
        assertEquals(LocalDate.of(2026, 3, 7), store.firstSeenDay)
    }

    @Test
    fun whenSuspendedAndActiveSubscriptionsThenCountsAsAccountHold() = runTest {
        givenStatus(GRACE_PERIOD)
        givenPlaySubscriptions(PlaySubscription(isSuspended = false), PlaySubscription(isSuspended = true))

        assertEquals(Eligible(hasPaymentProblem = true), testee.checkEligibility())
        assertEquals(LocalDate.of(2026, 3, 7), store.firstSeenDay)
    }

    @Test
    fun whenGracePeriodBecomesAccountHoldThenFirstSeenDayIsNotOverwritten() = runTest {
        givenStatus(GRACE_PERIOD)
        testee.checkEligibility()

        timeProvider.now = LocalDateTime.of(2026, 3, 12, 12, 0)
        givenSuspendedSubscription()
        testee.checkEligibility()

        assertEquals(LocalDate.of(2026, 3, 10), store.firstSeenDay)
    }

    @Test
    fun whenSignedOutInAccountHoldAndRequestedOnDayFourThenNextRequestAllowedAfter72Hours() = runTest {
        givenStatus(UNKNOWN)
        givenSuspendedSubscription()
        requestMessage()

        timeProvider.now = LocalDateTime.of(2026, 3, 13, 11, 59)
        assertEquals(Failure.TooSoon, testee.checkEligibility())

        timeProvider.now = LocalDateTime.of(2026, 3, 13, 12, 0)
        assertEquals(Eligible(hasPaymentProblem = true), testee.checkEligibility())
    }

    @Test
    fun whenSignedOutWithActiveSubscriptionThenEligibleWithoutScheduleAndNothingSaved() = runTest {
        givenStatus(UNKNOWN)

        requestMessage()

        assertValuesCleared()
        assertEquals(Eligible(hasPaymentProblem = false), testee.checkEligibility())
    }

    @Test
    fun whenSignedInWithoutPaymentProblemThenEligibleWithoutScheduleAndNothingSaved() = runTest {
        requestMessage()

        assertValuesCleared()
        assertEquals(Eligible(hasPaymentProblem = false), testee.checkEligibility())
    }

    @Test
    fun whenDayOneAndLastRequest23HoursAgoThenTooSoon() = runTest {
        givenGracePeriodWith(firstSeenDay = LocalDate.of(2026, 3, 10), lastRequest = LocalDateTime.of(2026, 3, 9, 13, 0))

        assertEquals(Failure.TooSoon, testee.checkEligibility())
    }

    @Test
    fun whenDayOneAndLastRequest24HoursAgoThenEligible() = runTest {
        givenGracePeriodWith(firstSeenDay = LocalDate.of(2026, 3, 10), lastRequest = LocalDateTime.of(2026, 3, 9, 12, 0))

        assertEquals(Eligible(hasPaymentProblem = true), testee.checkEligibility())
    }

    @Test
    fun whenDayFourAndLastRequest71HoursAgoThenTooSoon() = runTest {
        givenGracePeriodWith(firstSeenDay = LocalDate.of(2026, 3, 7), lastRequest = LocalDateTime.of(2026, 3, 7, 13, 0))

        assertEquals(Failure.TooSoon, testee.checkEligibility())
    }

    @Test
    fun whenDayFourAndLastRequest72HoursAgoThenEligible() = runTest {
        givenGracePeriodWith(firstSeenDay = LocalDate.of(2026, 3, 7), lastRequest = LocalDateTime.of(2026, 3, 7, 12, 0))

        assertEquals(Eligible(hasPaymentProblem = true), testee.checkEligibility())
    }

    @Test
    fun whenDaySixtyThenEligible() = runTest {
        givenGracePeriodWith(firstSeenDay = LocalDate.of(2026, 1, 10), lastRequest = null)

        assertEquals(Eligible(hasPaymentProblem = true), testee.checkEligibility())
    }

    @Test
    fun whenDaySixtyOneThenOutsideSchedule() = runTest {
        givenGracePeriodWith(firstSeenDay = LocalDate.of(2026, 1, 9), lastRequest = null)

        assertEquals(Failure.OutsideSchedule, testee.checkEligibility())
    }

    @Test
    fun whenMidnightPassesThenNextDayOfScheduleStarts() = runTest {
        givenGracePeriodWith(firstSeenDay = LocalDate.of(2026, 3, 7), lastRequest = LocalDateTime.of(2026, 3, 8, 20, 0))

        timeProvider.now = LocalDateTime.of(2026, 3, 9, 23, 59)
        assertEquals(Eligible(hasPaymentProblem = true), testee.checkEligibility())

        timeProvider.now = LocalDateTime.of(2026, 3, 10, 0, 0)
        assertEquals(Failure.TooSoon, testee.checkEligibility())
    }

    @Test
    fun whenPaymentProblemGoneThenEligibleWithoutScheduleAndValuesCleared() = runTest {
        givenStoredValues()

        assertEquals(Eligible(hasPaymentProblem = false), testee.checkEligibility())
        assertValuesCleared()
    }

    @Test
    fun whenStatusInactiveAndNotSuspendedThenValuesKeptAndScheduleFollowed() = runTest {
        givenStoredValues()
        givenStatus(INACTIVE)

        assertEquals(Failure.TooSoon, testee.checkEligibility())
        assertValuesKept()

        timeProvider.now = LocalDateTime.of(2026, 3, 11, 11, 0)
        assertEquals(Eligible(hasPaymentProblem = false), testee.checkEligibility())
        assertValuesKept()
    }

    @Test
    fun whenPaymentFixedAndStatusInactiveThenLatestPurchaseSyncedAndValuesCleared() = runTest {
        givenStoredValues()
        givenStatus(INACTIVE)
        givenSyncChangesStatusTo(AUTO_RENEWABLE)

        assertEquals(Eligible(hasPaymentProblem = false), testee.checkEligibility())
        verify(subscriptionsManager).syncPurchase("latest purchase token")
        assertValuesCleared()
    }

    @Test
    fun whenPaymentFixedAndStatusAlreadyActiveThenLatestPurchaseSyncedOnceAndValuesCleared() = runTest {
        givenStoredValues()

        assertEquals(Eligible(hasPaymentProblem = false), testee.checkEligibility())
        assertValuesCleared()

        testee.checkEligibility()
        verify(subscriptionsManager).syncPurchase("latest purchase token")
    }

    @Test
    fun whenPaymentFixedAndPurchaseIsWaitingThenSyncedAndValuesCleared() = runTest {
        givenStoredValues()
        givenStatus(WAITING)
        givenSyncChangesStatusTo(AUTO_RENEWABLE)

        testee.checkEligibility()

        verify(subscriptionsManager).syncPurchase("latest purchase token")
        assertValuesCleared()
    }

    @Test
    fun whenStatusActiveAndSyncFailsThenValuesKeptAndSyncedAgainOnNextCheck() = runTest {
        givenStoredValues()
        givenSyncResult(PurchaseSyncResult.FAILED)

        assertEquals(Failure.TooSoon, testee.checkEligibility())
        assertValuesKept()

        givenSyncResult(PurchaseSyncResult.SYNCED)
        testee.checkEligibility()

        verify(subscriptionsManager, times(2)).syncPurchase("latest purchase token")
        assertValuesCleared()
    }

    @Test
    fun whenStatusInactiveAndSyncFailsThenSyncedAgainOnNextCheckWithoutWaiting() = runTest {
        givenStoredValues()
        givenStatus(INACTIVE)
        givenSyncResult(PurchaseSyncResult.FAILED)

        testee.checkEligibility()
        testee.checkEligibility()

        verify(subscriptionsManager, times(2)).syncPurchase("latest purchase token")
        assertValuesKept()
    }

    @Test
    fun whenSyncedButStatusIsExpiredThenValuesKept() = runTest {
        givenStoredValues()
        givenSyncChangesStatusTo(EXPIRED)

        testee.checkEligibility()

        assertValuesKept()
    }

    @Test
    fun whenStatusActiveAndAnotherSyncIsRunningThenValuesKept() = runTest {
        givenStoredValues()
        givenSyncResult(PurchaseSyncResult.ALREADY_RUNNING)

        testee.checkEligibility()

        assertValuesKept()
    }

    @Test
    fun whenStatusActiveAndPurchaseNotFoundWhileSyncingThenValuesKept() = runTest {
        givenStoredValues()
        givenSyncResult(PurchaseSyncResult.PURCHASE_NOT_FOUND)

        testee.checkEligibility()

        assertValuesKept()
    }

    @Test
    fun whenPurchaseIsNotOfThisAccountThenValuesClearedAndNotSyncedAgain() = runTest {
        givenStoredValues()
        givenStatus(INACTIVE)
        givenSyncResult(PurchaseSyncResult.NOT_THIS_ACCOUNT)

        testee.checkEligibility()
        assertValuesCleared()

        testee.checkEligibility()
        verify(subscriptionsManager).syncPurchase("latest purchase token")
    }

    @Test
    fun whenSyncedButStatusStillInactiveThenValuesKeptAndSyncedAgainAfterFiveMinutes() = runTest {
        givenStoredValues()
        givenStatus(INACTIVE)

        testee.checkEligibility()
        assertValuesKept()

        timeProvider.now = LocalDateTime.of(2026, 3, 10, 12, 4, 59)
        testee.checkEligibility()
        verify(subscriptionsManager).syncPurchase("latest purchase token")

        timeProvider.now = LocalDateTime.of(2026, 3, 10, 12, 5)
        testee.checkEligibility()
        verify(subscriptionsManager, times(2)).syncPurchase("latest purchase token")
    }

    @Test
    fun whenStatusBecomesActiveRightAfterSyncThenSyncedAgainWithoutWaiting() = runTest {
        givenStoredValues()
        givenStatus(INACTIVE)
        testee.checkEligibility()

        givenStatus(AUTO_RENEWABLE)
        testee.checkEligibility()

        verify(subscriptionsManager, times(2)).syncPurchase("latest purchase token")
        assertValuesCleared()
    }

    @Test
    fun whenSyncReturnsGracePeriodThenValuesKept() = runTest {
        givenStoredValues()
        givenStatus(INACTIVE)
        givenSyncChangesStatusTo(GRACE_PERIOD)

        testee.checkEligibility()

        assertValuesKept()
    }

    @Test
    fun whenNoPaymentProblemWasSeenThenNotSynced() = runTest {
        testee.checkEligibility()

        verifyNotSynced()
    }

    @Test
    fun whenStatusInactiveWithoutFirstSeenDayThenNotSynced() = runTest {
        givenStatus(INACTIVE)

        testee.checkEligibility()

        verifyNotSynced()
    }

    @Test
    fun whenStatusInactiveAndSuspendedThenNotSynced() = runTest {
        givenStoredValues()
        givenStatus(INACTIVE)
        givenSuspendedSubscription()

        testee.checkEligibility()

        verifyNotSynced()
    }

    @Test
    fun whenInGracePeriodThenNotSynced() = runTest {
        givenStoredValues()
        givenStatus(GRACE_PERIOD)

        testee.checkEligibility()

        verifyNotSynced()
    }

    @Test
    fun whenStatusInactiveAndNoLatestPurchaseThenNotSyncedAndValuesKept() = runTest {
        givenStoredValues()
        givenStatus(INACTIVE)
        givenLatestPurchase(LatestPurchaseResult.Absent)

        testee.checkEligibility()

        verifyNotSynced()
        assertValuesKept()
    }

    @Test
    fun whenStatusInactiveWithoutStoredValuesThenEligibleAndNoFirstSeenDaySaved() = runTest {
        givenStatus(INACTIVE)

        assertEquals(Eligible(hasPaymentProblem = false), testee.checkEligibility())
        assertNull(store.firstSeenDay)
    }

    @Test
    fun whenRequestRecordedWithPaymentProblemThenTimeSavedAndNextCheckTooSoon() = runTest {
        givenStatus(GRACE_PERIOD)

        requestMessage()

        assertEquals(NOON_MARCH_10_MILLIS, store.lastRequestTimeMillis)
        assertEquals(Failure.TooSoon, testee.checkEligibility())
    }

    private suspend fun requestMessage() {
        testee.recordRequest(testee.checkEligibility() as Eligible)
    }

    private fun givenFeatureEnabled(isEnabled: Boolean) {
        subscriptionsFeature.failedPaymentMessage().setRawStoredState(State(enable = isEnabled))
    }

    private fun givenIncludeAccountHold(includeAccountHold: Boolean) {
        val settings = FailedPaymentMessageSettings(
            includeAccountHold = includeAccountHold,
            gracePeriodDays = 3,
            schedule = AGREED_SCHEDULE,
        )
        whenever(settingsProvider.getSettings()).thenReturn(FailedPaymentMessageSettingsResult.Success(settings))
    }

    private suspend fun givenActiveSubscription() {
        givenPlaySubscriptions(PlaySubscription(isSuspended = false))
    }

    private suspend fun givenSuspendedSubscription() {
        givenPlaySubscriptions(PlaySubscription(isSuspended = true))
    }

    private suspend fun givenPlaySubscriptions(vararg subscriptions: PlaySubscription) {
        whenever(playBillingManager.getPlaySubscriptions()).thenReturn(PlaySubscriptionsResult.Success(subscriptions.toList()))
    }

    private suspend fun givenStatus(status: SubscriptionStatus) {
        whenever(subscriptionsManager.subscriptionStatus()).thenReturn(status)
    }

    private suspend fun givenLatestPurchase(result: LatestPurchaseResult) {
        val lookup = LatestPurchaseLookup(
            result = result,
            billingConnect = BillingConnect.ALREADY_CONNECTED,
        )
        whenever(playBillingManager.getLatestPurchase()).thenReturn(lookup)
    }

    private suspend fun givenSyncChangesStatusTo(status: SubscriptionStatus) {
        whenever(subscriptionsManager.syncPurchase(any())).doSuspendableAnswer {
            givenStatus(status)
            PurchaseSyncResult.SYNCED
        }
    }

    private suspend fun givenSyncResult(result: PurchaseSyncResult) {
        whenever(subscriptionsManager.syncPurchase(any())).thenReturn(result)
    }

    private suspend fun givenGracePeriodWith(firstSeenDay: LocalDate, lastRequest: LocalDateTime?) {
        givenStatus(GRACE_PERIOD)
        store.firstSeenDay = firstSeenDay
        store.lastRequestTimeMillis = lastRequest?.toMillis()
    }

    private fun givenStoredValues() {
        store.firstSeenDay = LocalDate.of(2026, 3, 9)
        store.lastRequestTimeMillis = LocalDateTime.of(2026, 3, 10, 11, 0).toMillis()
    }

    private suspend fun verifyNotSynced() {
        verify(subscriptionsManager, never()).syncPurchase(any())
    }

    private fun assertValuesKept() {
        assertEquals(LocalDate.of(2026, 3, 9), store.firstSeenDay)
        assertEquals(LocalDateTime.of(2026, 3, 10, 11, 0).toMillis(), store.lastRequestTimeMillis)
    }

    private fun assertValuesCleared() {
        assertNull(store.firstSeenDay)
        assertNull(store.lastRequestTimeMillis)
        assertNull(store.lastSyncTimeMillis)
    }

    private class FakeTimeProvider : CurrentTimeProvider {
        var now: LocalDateTime = LocalDateTime.of(2026, 3, 10, 12, 0)

        override fun elapsedRealtime(): Long = throw UnsupportedOperationException()
        override fun currentTimeMillis(): Long = now.toMillis()
        override fun localDateTimeNow(): LocalDateTime = now
    }

    private companion object {
        const val NOON_MARCH_10_MILLIS = 1_773_144_000_000L

        val AGREED_SCHEDULE = listOf(
            FailedPaymentMessageScheduleRange(
                days = 1..3,
                minInterval = 24.hours,
            ),
            FailedPaymentMessageScheduleRange(
                days = 4..16,
                minInterval = 72.hours,
            ),
            FailedPaymentMessageScheduleRange(
                days = 17..30,
                minInterval = 96.hours,
            ),
            FailedPaymentMessageScheduleRange(
                days = 31..60,
                minInterval = 120.hours,
            ),
        )

        fun LocalDateTime.toMillis(): Long = toInstant(ZoneOffset.UTC).toEpochMilli()
    }
}
