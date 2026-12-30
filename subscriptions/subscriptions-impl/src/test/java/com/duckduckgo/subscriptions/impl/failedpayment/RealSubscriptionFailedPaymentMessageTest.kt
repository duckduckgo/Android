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

import android.view.View
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.subscriptions.impl.SubscriptionsManager
import com.duckduckgo.subscriptions.impl.billing.BillingError.SERVICE_DISCONNECTED
import com.duckduckgo.subscriptions.impl.billing.InAppMessageResponse
import com.duckduckgo.subscriptions.impl.billing.PlayBillingManager
import com.duckduckgo.subscriptions.impl.billing.ShowInAppMessagesResult
import com.duckduckgo.subscriptions.impl.failedpayment.FailedPaymentMessageEligibilityResult.Eligible
import com.duckduckgo.subscriptions.impl.failedpayment.FailedPaymentMessageEligibilityResult.Failure
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class RealSubscriptionFailedPaymentMessageTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val contentView: View = mock()
    private val eligibility = FakeEligibility()
    private val playBillingManager: PlayBillingManager = mock()
    private val subscriptionsManager: SubscriptionsManager = mock()

    private val testee = RealSubscriptionFailedPaymentMessage(
        activity = mock { on { findViewById<View>(android.R.id.content) } doReturn contentView },
        eligibility = eligibility,
        playBillingManager = playBillingManager,
        responseHandler = InAppMessageResponseHandler(
            appCoroutineScope = coroutineRule.testScope,
            subscriptionsManager = subscriptionsManager,
            store = mock(),
            pixelSender = mock(),
        ),
        dispatcherProvider = coroutineRule.testDispatcherProvider,
    )

    @Before
    fun setUp() = runTest {
        givenWindowAttached(true)
        givenPlayReturns(ShowInAppMessagesResult.Requested)
    }

    @Test
    fun whenNotEligibleThenPlayNotCalledAndNothingRecorded() = runTest {
        eligibility.result = Failure.TooSoon

        testee.showInAppMessages()

        verifyPlayNotCalled()
        assertTrue(eligibility.recordedRequests.isEmpty())
    }

    @Test
    fun whenEligibleThenPlayCalledOnceAndThatRequestRecorded() = runTest {
        eligibility.result = Eligible(hasPaymentProblem = true)

        testee.showInAppMessages()

        verifyPlayCalledOnce()
        assertEquals(listOf(Eligible(hasPaymentProblem = true)), eligibility.recordedRequests)
    }

    @Test
    fun whenPlayAnswersThatStatusUpdatedThenThatPurchaseSynced() = runTest {
        testee.showInAppMessages()

        playResponseCallback().invoke(InAppMessageResponse.SubscriptionStatusUpdated(purchaseToken = "purchase token"))

        verify(subscriptionsManager).syncPurchase("purchase token")
    }

    @Test
    fun whenPlayCallFailsThenNothingRecorded() = runTest {
        givenPlayReturns(ShowInAppMessagesResult.Failure(billingError = SERVICE_DISCONNECTED))

        testee.showInAppMessages()

        verifyPlayCalledOnce()
        assertTrue(eligibility.recordedRequests.isEmpty())
    }

    @Test
    fun whenCancelledDuringEligibilityCheckThenPlayNotCalled() = runTest(coroutineRule.testDispatcher) {
        val checkFinished = CompletableDeferred<Unit>()
        eligibility.beforeResult = { checkFinished.await() }
        val job = launch { testee.showInAppMessages() }

        job.cancel()
        checkFinished.complete(Unit)
        job.join()

        verifyPlayNotCalled()
    }

    @Test
    fun whenCancelledDuringPlayCallThenRequestStillRecorded() = runTest(coroutineRule.testDispatcher) {
        whenever(playBillingManager.showInAppMessages(any(), any())).doSuspendableAnswer {
            currentCoroutineContext().cancel()
            ShowInAppMessagesResult.Requested
        }

        launch { testee.showInAppMessages() }.join()

        assertEquals(listOf(eligibility.result), eligibility.recordedRequests)
    }

    @Test
    fun whenWindowNotAttachedThenPlayCalledOnlyAfterItAttaches() = runTest(coroutineRule.testDispatcher) {
        givenWindowAttached(false)
        val job = launch { testee.showInAppMessages() }
        verifyPlayNotCalled()

        attachListener().onViewAttachedToWindow(contentView)
        job.join()

        verifyPlayCalledOnce()
    }

    @Test
    fun whenCancelledBeforeWindowAttachesThenPlayNotCalledAndListenerRemoved() = runTest(coroutineRule.testDispatcher) {
        givenWindowAttached(false)
        val job = launch { testee.showInAppMessages() }
        val attachListener = attachListener()

        job.cancel()
        attachListener.onViewAttachedToWindow(contentView)
        job.join()

        verifyPlayNotCalled()
        verify(contentView).removeOnAttachStateChangeListener(attachListener)
    }

    private fun givenWindowAttached(isAttached: Boolean) {
        whenever(contentView.isAttachedToWindow).thenReturn(isAttached)
    }

    private suspend fun givenPlayReturns(result: ShowInAppMessagesResult) {
        whenever(playBillingManager.showInAppMessages(any(), any())).thenReturn(result)
    }

    private fun attachListener(): View.OnAttachStateChangeListener {
        val listener = argumentCaptor<View.OnAttachStateChangeListener>()
        verify(contentView).addOnAttachStateChangeListener(listener.capture())
        return listener.firstValue
    }

    private suspend fun playResponseCallback(): (InAppMessageResponse) -> Unit {
        val onResponse = argumentCaptor<(InAppMessageResponse) -> Unit>()
        verify(playBillingManager).showInAppMessages(any(), onResponse.capture())
        return onResponse.firstValue
    }

    private suspend fun verifyPlayCalledOnce() {
        verify(playBillingManager).showInAppMessages(any(), any())
    }

    private suspend fun verifyPlayNotCalled() {
        verify(playBillingManager, never()).showInAppMessages(any(), any())
    }

    private class FakeEligibility : FailedPaymentMessageEligibility {
        var result: FailedPaymentMessageEligibilityResult = Eligible(hasPaymentProblem = true)
        var beforeResult: suspend () -> Unit = {}
        val recordedRequests = mutableListOf<Eligible>()

        override suspend fun checkEligibility(): FailedPaymentMessageEligibilityResult {
            beforeResult()
            return result
        }

        override suspend fun recordRequest(eligible: Eligible) {
            currentCoroutineContext().ensureActive()
            recordedRequests.add(eligible)
        }
    }
}
