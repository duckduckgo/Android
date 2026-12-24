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

package com.duckduckgo.subscriptions.impl.billing

import android.app.Activity
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.InAppMessageParams
import com.android.billingclient.api.InAppMessageParams.InAppMessageCategoryId
import com.android.billingclient.api.InAppMessageResponseListener
import com.android.billingclient.api.InAppMessageResult
import com.android.billingclient.api.InAppMessageResult.InAppMessageResponseCode
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.subscriptions.impl.billing.BillingError.BILLING_CRASH_ERROR
import com.duckduckgo.subscriptions.impl.billing.BillingError.FEATURE_NOT_SUPPORTED
import com.duckduckgo.subscriptions.impl.billing.BillingError.SERVICE_DISCONNECTED
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.mockito.Mockito.RETURNS_SELF
import org.mockito.Mockito.mockStatic
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever

class RealBillingClientAdapterTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val activity: Activity = mock()
    private val billingClient: BillingClient = mock()
    private val responses = mutableListOf<InAppMessageResponse>()

    private val testee = RealBillingClientAdapter(
        context = mock(),
        coroutineDispatchers = coroutineRule.testDispatcherProvider,
    )

    @Test
    fun whenPlayAcceptsTheCallThenRequested() = runTest {
        givenConnected()
        givenPlayReturns(BillingResponseCode.OK)

        assertEquals(ShowInAppMessagesResult.Requested, showInAppMessages())
    }

    @Test
    fun whenPlayRejectsTheCallThenFailureWithItsError() = runTest {
        givenConnected()
        givenPlayReturns(BillingResponseCode.FEATURE_NOT_SUPPORTED)

        assertEquals(ShowInAppMessagesResult.Failure(billingError = FEATURE_NOT_SUPPORTED), showInAppMessages())
    }

    @Test
    fun whenPlayCallThrowsThenFailure() = runTest {
        givenConnected()
        whenever(billingClient.showInAppMessages(any(), any(), any())).thenThrow(IllegalStateException())

        assertEquals(ShowInAppMessagesResult.Failure(billingError = BILLING_CRASH_ERROR), showInAppMessages())
    }

    @Test
    fun whenClientNotReadyThenFailureWithoutCallingPlay() = runTest {
        givenConnected()
        whenever(billingClient.isReady).thenReturn(false)

        assertEquals(ShowInAppMessagesResult.Failure(billingError = SERVICE_DISCONNECTED), showInAppMessages())
        verify(billingClient, never()).showInAppMessages(any(), any(), any())
    }

    @Test
    fun whenPlayAnswersThatStatusWasUpdatedThenResponseHasPurchaseToken() = runTest {
        givenConnected()
        givenPlayReturns(BillingResponseCode.OK)
        showInAppMessages()

        whenPlayAnswers(InAppMessageResult(InAppMessageResponseCode.SUBSCRIPTION_STATUS_UPDATED, "token"))

        assertEquals(listOf(InAppMessageResponse.SubscriptionStatusUpdated(purchaseToken = "token")), responses)
    }

    @Test
    fun whenPlayAnswersThatNoActionIsNeededThenNoActionNeeded() = runTest {
        givenConnected()
        givenPlayReturns(BillingResponseCode.OK)
        showInAppMessages()

        whenPlayAnswers(InAppMessageResult(InAppMessageResponseCode.NO_ACTION_NEEDED, null))

        assertEquals(listOf(InAppMessageResponse.NoActionNeeded), responses)
    }

    @Test
    fun whenCallingPlayThenOnlyTransactionalMessagesAreRequested() = runTest {
        givenConnected()
        givenPlayReturns(BillingResponseCode.OK)
        val params: InAppMessageParams = mock()
        val paramsBuilder: InAppMessageParams.Builder = mock(defaultAnswer = RETURNS_SELF)
        doReturn(params).whenever(paramsBuilder).build()

        mockStatic(InAppMessageParams::class.java).use { inAppMessageParams ->
            inAppMessageParams.`when`<InAppMessageParams.Builder> { InAppMessageParams.newBuilder() }.thenReturn(paramsBuilder)
            showInAppMessages()
        }

        verify(paramsBuilder).addInAppMessageCategoryToShow(InAppMessageCategoryId.TRANSACTIONAL)
        verify(paramsBuilder).build()
        verifyNoMoreInteractions(paramsBuilder)
        verify(billingClient).showInAppMessages(eq(activity), eq(params), any())
    }

    private suspend fun givenConnected() {
        val clientBuilder: BillingClient.Builder = mock(defaultAnswer = RETURNS_SELF)
        doReturn(billingClient).whenever(clientBuilder).build()
        whenever(billingClient.isReady).thenReturn(true)
        whenever(billingClient.startConnection(any())).thenAnswer { invocation ->
            invocation.getArgument<BillingClientStateListener>(0).onBillingSetupFinished(billingResult(BillingResponseCode.OK))
        }

        mockStatic(BillingClient::class.java).use { billingClientStatic ->
            billingClientStatic.`when`<BillingClient.Builder> { BillingClient.newBuilder(any()) }.thenReturn(clientBuilder)
            testee.connect(purchasesListener = {}, disconnectionListener = {})
        }
    }

    private fun givenPlayReturns(responseCode: Int) {
        val result = billingResult(responseCode)
        whenever(billingClient.showInAppMessages(any(), any(), any())).thenReturn(result)
    }

    private fun whenPlayAnswers(result: InAppMessageResult) {
        val listener = argumentCaptor<InAppMessageResponseListener>()
        verify(billingClient).showInAppMessages(any(), any(), listener.capture())
        listener.firstValue.onInAppMessageResponse(result)
    }

    private suspend fun showInAppMessages(): ShowInAppMessagesResult {
        return testee.showInAppMessages(activity = activity, onResponse = { response -> responses.add(response) })
    }

    private fun billingResult(responseCode: Int): BillingResult = BillingResult.newBuilder().setResponseCode(responseCode).build()
}
