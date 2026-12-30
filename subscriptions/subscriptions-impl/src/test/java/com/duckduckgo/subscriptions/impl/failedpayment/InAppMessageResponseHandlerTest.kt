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

import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.data.store.api.FakeSharedPreferencesProvider
import com.duckduckgo.subscriptions.impl.SubscriptionsManager
import com.duckduckgo.subscriptions.impl.billing.InAppMessageResponse
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixelSender
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import java.time.LocalDate

class InAppMessageResponseHandlerTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val subscriptionsManager: SubscriptionsManager = mock()
    private val store = FailedPaymentMessageStore(FakeSharedPreferencesProvider())
    private val pixelSender: SubscriptionPixelSender = mock()

    private val testee = InAppMessageResponseHandler(
        appCoroutineScope = coroutineRule.testScope,
        subscriptionsManager = subscriptionsManager,
        store = store,
        pixelSender = pixelSender,
    )

    @Test
    fun whenStatusUpdatedWithTokenThenThatPurchaseSyncedOnce() = runTest {
        testee.onResponse(InAppMessageResponse.SubscriptionStatusUpdated(purchaseToken = "purchase token"))

        verify(subscriptionsManager).syncPurchase("purchase token")
    }

    @Test
    fun whenStatusUpdatedWithoutTokenThenNothingSynced() = runTest {
        testee.onResponse(InAppMessageResponse.SubscriptionStatusUpdated(purchaseToken = null))

        verify(subscriptionsManager, never()).syncPurchase(any())
    }

    @Test
    fun whenNoActionNeededThenNothingSynced() = runTest {
        testee.onResponse(InAppMessageResponse.NoActionNeeded)

        verify(subscriptionsManager, never()).syncPurchase(any())
    }

    @Test
    fun whenStatusUpdatedAfterPaymentProblemThenPaymentFixedReportedOnce() = runTest {
        givenPaymentProblemSeen()

        testee.onResponse(InAppMessageResponse.SubscriptionStatusUpdated(purchaseToken = "purchase token"))

        verify(pixelSender).reportPaymentFixedSuccess()
    }

    @Test
    fun whenStatusUpdatedWithoutTokenAfterPaymentProblemThenPaymentFixedReportedOnce() = runTest {
        givenPaymentProblemSeen()

        testee.onResponse(InAppMessageResponse.SubscriptionStatusUpdated(purchaseToken = null))

        verify(pixelSender).reportPaymentFixedSuccess()
    }

    @Test
    fun whenStatusUpdatedWithoutPaymentProblemThenPaymentFixedNotReported() = runTest {
        testee.onResponse(InAppMessageResponse.SubscriptionStatusUpdated(purchaseToken = "purchase token"))

        verify(pixelSender, never()).reportPaymentFixedSuccess()
    }

    @Test
    fun whenNoActionNeededAfterPaymentProblemThenPaymentFixedNotReported() = runTest {
        givenPaymentProblemSeen()

        testee.onResponse(InAppMessageResponse.NoActionNeeded)

        verify(pixelSender, never()).reportPaymentFixedSuccess()
    }

    private fun givenPaymentProblemSeen() {
        store.firstSeenDay = LocalDate.of(2026, 12, 29)
    }
}
